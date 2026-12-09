package com.traveltime.plugin.elasticsearch.query;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import com.traveltime.plugin.elasticsearch.util.Util;
import com.traveltime.sdk.dto.requests.proto.Country;
import com.traveltime.sdk.dto.requests.proto.RequestType;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.elasticsearch.common.bytes.BytesReference;
import org.elasticsearch.common.geo.GeoPoint;
import org.elasticsearch.common.io.stream.BytesStreamOutput;
import org.elasticsearch.common.io.stream.StreamInput;
import org.junit.jupiter.api.Test;

/**
 * Nodes send each other queries through Elasticsearch's streams, and in a rolling upgrade some of
 * them still run the last release. So a query must be written in the last release's format and read
 * back unchanged. Every module runs this test against its own Elasticsearch.
 */
class TraveltimeQueryBuilderStreamTest {
  /** The modes in the order of SDK 2.0's enum, whose ordinal the last release sent. */
  private static final List<String> SDK_2_0_MODES =
      Arrays.asList(
          "pt", "walking+ferry", "cycling+ferry", "driving+ferry", "walking", "cycling", "driving");

  @Test
  void writesQueriesAsTheLastReleaseDidAndReadsThemBack() throws IOException {
    List<String> modes = new ArrayList<>(SDK_2_0_MODES);
    modes.add(null);
    for (String mode : modes) {
      for (RequestType requestType :
          Arrays.asList(null, RequestType.ONE_TO_MANY, RequestType.MANY_TO_ONE)) {
        String c = "mode " + mode + ", requestType " + requestType;
        byte[] written = write(query(mode, requestType));
        assertArrayEquals(asTheLastReleaseWrote(mode, requestType), written, c);
        assertArrayEquals(written, write(new TraveltimeQueryBuilder(StreamInput.wrap(written))), c);
      }
    }
  }

  private static TraveltimeQueryBuilder query(String mode, RequestType requestType) {
    TraveltimeQueryBuilder query = new TraveltimeQueryBuilder();
    query.boost(2);
    query.queryName("q");
    query.setField("location");
    query.setOrigin(new GeoPoint(51.5, -0.12));
    query.setLimit(900);
    query.setMode(mode == null ? null : Util.findModeByName(mode).get());
    query.setCountry(new Country.Custom("uk"));
    query.setRequestType(requestType);
    query.setOutput("time");
    query.setDistanceOutput("distance");
    return query;
  }

  private static byte[] write(TraveltimeQueryBuilder query) throws IOException {
    BytesStreamOutput out = new BytesStreamOutput();
    query.writeTo(out);
    return BytesReference.toBytes(out.bytes());
  }

  /** The same query as {@link #query}, written by hand in the last release's format. */
  private static byte[] asTheLastReleaseWrote(String mode, RequestType requestType)
      throws IOException {
    BytesStreamOutput out = new BytesStreamOutput();
    out.writeFloat(2);
    out.writeOptionalString("q");
    out.writeString("location");
    out.writeGeoPoint(new GeoPoint(51.5, -0.12));
    out.writeInt(900);
    writeOptionalOrdinal(out, mode == null ? null : SDK_2_0_MODES.indexOf(mode));
    out.writeOptionalString("uk");
    writeOptionalOrdinal(out, requestType == null ? null : requestType.ordinal());
    out.writeBoolean(false); // no prefilter
    out.writeString("time");
    out.writeString("distance");
    return BytesReference.toBytes(out.bytes());
  }

  /** What writeOptionalEnum writes, which not every module's Elasticsearch has. */
  private static void writeOptionalOrdinal(BytesStreamOutput out, Integer ordinal)
      throws IOException {
    out.writeBoolean(ordinal != null);
    if (ordinal != null) out.writeVInt(ordinal);
  }
}
