package com.traveltime.plugin.elasticsearch.util;

import com.traveltime.sdk.dto.requests.proto.Transportation;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * The transportation modes a query accepts, by the names the query and the {@code traveltime.default.mode}
 * setting use.
 *
 * <p>Up to SDK 2.0 this was the SDK's own {@code Transportation.Modes} enum. Since SDK 2.1 that is a class of
 * {@link Transportation} constants, and the SDK's new enum of modes has a different order. Nodes send a mode to
 * each other by its position in the enum, so the order here must stay as it is: a mixed-version cluster during
 * an upgrade would otherwise read one mode as another. Add new modes at the end only.
 */
@Getter
@AllArgsConstructor
public enum TransportationMode {
   PUBLIC_TRANSPORT("pt", Transportation.Modes.PUBLIC_TRANSPORT),
   WALKING_FERRY("walking+ferry", Transportation.Modes.WALKING_FERRY),
   CYCLING_FERRY("cycling+ferry", Transportation.Modes.CYCLING_FERRY),
   DRIVING_FERRY("driving+ferry", Transportation.Modes.DRIVING_FERRY),
   WALKING("walking", Transportation.Modes.WALKING),
   CYCLING("cycling", Transportation.Modes.CYCLING),
   DRIVING("driving", Transportation.Modes.DRIVING);

   /** The name a query uses for the mode. */
   private final String value;

   /** The SDK's transportation for requests in this mode. */
   private final Transportation transportation;
}
