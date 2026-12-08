package com.traveltime.plugin.elasticsearch;

import com.traveltime.plugin.elasticsearch.util.TransportationMode;
import com.traveltime.plugin.elasticsearch.util.Util;
import com.traveltime.sdk.TravelTimeSDK;
import com.traveltime.sdk.auth.TravelTimeCredentials;
import com.traveltime.sdk.dto.common.Coordinates;
import com.traveltime.sdk.dto.requests.TimeFilterFastProtoRequest;
import com.traveltime.sdk.dto.requests.proto.Country;
import com.traveltime.sdk.dto.requests.proto.RequestType;
import com.traveltime.sdk.dto.responses.TimeFilterFastProtoResponse;
import com.traveltime.sdk.dto.responses.errors.IOError;
import com.traveltime.sdk.dto.responses.errors.ResponseError;
import com.traveltime.sdk.dto.responses.errors.TravelTimeError;
import lombok.val;
import org.apache.commons.lang3.tuple.Pair;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.security.Permission;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.function.Supplier;

public class ProtoFetcher {
   private final TravelTimeSDK api;
   private final Supplier<Permission> permissionSupplier;

   private final Logger log = LogManager.getLogger();

   /**
    * Requests identify the plugin in their User-Agent, ahead of the SDK's own token:
    * {@code traveltime-elasticsearch-plugin/v0.2.38_9.6 TravelTime-Java-SDK/2.8.1}.
    */
   private static final String APP_NAME = "traveltime-elasticsearch-plugin";

   private void logError(TravelTimeError left) {
      if (left instanceof IOError) {
         val ioerr = (IOError) left;
         log.warn(ioerr.getMessage());
         log.warn(
            Arrays.stream(ioerr.getCause().getStackTrace())
               .map(StackTraceElement::toString)
               .reduce("", (a, b) -> a + "\n\t" + b)
         );
      } else if (left instanceof ResponseError) {
         val error = (ResponseError) left;
         log.warn(error.getDescription());
      }
   }

   public ProtoFetcher(URI uri, String id, String key, Supplier<Permission> permissionSupplier) {
      val auth = TravelTimeCredentials.builder().appId(id).apiKey(key).build();
      val builder = TravelTimeSDK.builder().baseProtoUri(uri).credentials(auth);
      this.permissionSupplier = permissionSupplier;
      api = Util.elevate(() -> builder.appInfo(APP_NAME, appVersion()).build(), permissionSupplier);
   }

   /**
    * What the plugin was built as: its version and the Elasticsearch version of its module, e.g. v0.2.38_9.6.
    * Both come from traveltime-build.properties, which the build puts in the module's jar; the running node is
    * never asked. A character a User-Agent token can't hold, as a tag could, becomes '-', so the SDK never
    * rejects it.
    */
   static String appVersion() {
      Properties build = new Properties();
      try (InputStream in = ProtoFetcher.class.getResourceAsStream("/traveltime-build.properties")) {
         if (in != null) build.load(in);
      } catch (IOException e) {
         // Report the versions as unknown.
      }
      String version = build.getProperty("plugin.version", "unknown") + "_" + build.getProperty("elasticsearch.version", "unknown");
      return version.replaceAll("[^!#$%&'*+.^_`|~0-9A-Za-z-]", "-");
   }

   public List<Integer> getTimes(Coordinates origin, List<Coordinates> destinations, int limit, TransportationMode mode, Country country, RequestType requestType) {
      if(destinations.isEmpty()) {
         return Collections.emptyList();
      }

      val fastProto =
         TimeFilterFastProtoRequest
            .builder()
            .country(country)
            .transportation(mode.getTransportation())
            .originCoordinate(origin)
            .destinationCoordinates(destinations)
            .travelTime(limit)
            .requestType(requestType)
            .build();


      log.info(String.format("Fetching %d destinations", destinations.size()));
      val result = Util.time(log, () -> Util.elevate(() -> api.sendProtoBatched(fastProto), permissionSupplier));

      return result.fold(
         err -> {
            logError(err);
            throw new RuntimeException(err.getMessage());
         },
         TimeFilterFastProtoResponse::getTravelTimes
      );
   }

   public Pair<List<Integer>, List<Integer>> getTimesAndDistances(Coordinates origin, List<Coordinates> destinations, int limit, TransportationMode mode, Country country, RequestType requestType) {
      if (destinations.isEmpty()) {
         return Pair.of(Collections.emptyList(), Collections.emptyList());
      }

      val fastProto =
         TimeFilterFastProtoRequest
            .builder()
            .country(country)
            .transportation(mode.getTransportation())
            .originCoordinate(origin)
            .destinationCoordinates(destinations)
            .travelTime(limit)
            .requestType(requestType)
            .withDistance(true)
            .build();


      log.info(String.format("Fetching %d destinations", destinations.size()));
      val result = Util.time(log, () -> Util.elevate(() -> api.sendProtoBatched(fastProto), permissionSupplier));

      return result.fold(
         err -> {
            logError(err);
            throw new RuntimeException(err.getMessage());
         },
         resp -> Pair.of(resp.getTravelTimes(), resp.getDistances())
      );
   }

}
