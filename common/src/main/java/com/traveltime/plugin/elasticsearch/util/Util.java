package com.traveltime.plugin.elasticsearch.util;

import com.traveltime.sdk.dto.common.Coordinates;
import com.traveltime.sdk.dto.requests.proto.Country;
import com.traveltime.sdk.dto.requests.proto.RequestType;
import com.traveltime.sdk.dto.requests.proto.Transportation;
import lombok.val;
import org.apache.logging.log4j.Logger;

import java.security.AccessController;
import java.security.Permission;
import java.security.PrivilegedAction;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

public final class Util {
   private Util() {
      throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
   }

   /**
    * The modes a query can name. Not all of the SDK's: its driving and public transport mode has the same name as
    * public transport, "pt".
    * <p>
    * Nodes send each other a mode as its position here, so the order is SDK 2.0's enum, whose ordinal earlier
    * releases sent. A new mode goes at the end.
    */
   private static final List<Transportation> MODES = Arrays.asList(
      Transportation.Modes.PUBLIC_TRANSPORT,
      Transportation.Modes.WALKING_FERRY,
      Transportation.Modes.CYCLING_FERRY,
      Transportation.Modes.DRIVING_FERRY,
      Transportation.Modes.WALKING,
      Transportation.Modes.CYCLING,
      Transportation.Modes.DRIVING
   );

   public static Optional<Transportation> findModeByName(String name) {
      return MODES.stream().filter(it -> it.getType().getValue().equals(name)).findFirst();
   }

   /** What nodes send each other for a mode: its position in {@link #MODES}. */
   public static int modeIndex(Transportation mode) {
      return MODES.indexOf(mode);
   }

   public static Optional<Transportation> findModeByIndex(int index) {
      return index >= 0 && index < MODES.size() ? Optional.of(MODES.get(index)) : Optional.empty();
   }

   public static Optional<Country> findCountryByName(String name) {
      return Arrays.stream(Country.values()).filter(it -> it.getValue().equals(name)).findFirst();
   }

   public static Optional<RequestType> findRequestTypeByName(String name) {
      return Arrays.stream(RequestType.values()).filter(it -> it.name().equals(name)).findFirst();
   }

   public static boolean canUseDistance(Transportation mode) {
      return mode != Transportation.Modes.PUBLIC_TRANSPORT;
   }

   public static <A> A time(Logger logger, Supplier<A> expr) {
      val startTime = System.currentTimeMillis();
      val res = expr.get();
      val endTime = System.currentTimeMillis();
      val lastStack = Thread.currentThread().getStackTrace()[2].toString();
      val message = String.format("In %s took %d ms", lastStack, endTime - startTime);
      logger.info(message);
      return res;
   }

   public static <A> A elevate(PrivilegedAction<A> expr, Supplier<Permission> permissionSupplier) {
      val sm = System.getSecurityManager();
      if (sm != null) {
         sm.checkPermission(permissionSupplier.get());
      }
      return AccessController.doPrivileged(expr);
   }

   public static final short BITS = 32;

   private static final double LAT_SCALE = (0x1L << BITS) / 180.0D;
   private static final double LAT_DECODE = 1 / LAT_SCALE;
   private static final double LON_SCALE = (0x1L << BITS) / 360.0D;
   private static final double LON_DECODE = 1 / LON_SCALE;

   public static double decodeLatitude(int encoded) {
      return encoded * LAT_DECODE;
   }

   public static double decodeLongitude(int encoded) {
      return encoded * LON_DECODE;
   }

   public static Coordinates decode(long value) {
      double lat = decodeLatitude((int) (value >> 32));
      double lon = decodeLongitude((int) value);
      return new Coordinates(lat, lon);
   }
}
