package com.traveltime.plugin.elasticsearch.query;

import com.traveltime.plugin.elasticsearch.util.TransportationMode;
import com.traveltime.sdk.dto.common.Coordinates;
import com.traveltime.sdk.dto.requests.proto.Country;
import com.traveltime.sdk.dto.requests.proto.RequestType;
import lombok.Data;
import lombok.With;

@Data
public class TraveltimeQueryParameters {
   private final String field;
   private final Coordinates origin;
   private final int limit;
   @With private final TransportationMode mode;
   @With private final Country country;
   @With private final RequestType requestType;
   @With private final boolean includeDistance;
}
