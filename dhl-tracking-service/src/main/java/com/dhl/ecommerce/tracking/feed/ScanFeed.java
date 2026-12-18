package com.dhl.ecommerce.tracking.feed;

import com.dhl.ecommerce.tracking.model.TrackingEvent;
import com.dhl.ecommerce.tracking.rules.DeliveryPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/** Reads the raw scans of one parcel network and turns them into tracking events. */
public interface ScanFeed {

    /** Network code used in the API path, for example {@code DHL}. */
    String network();

    List<TrackingEvent> read(JsonNode rawScans);

    /** Customer promises of this network. */
    default DeliveryPolicy policy() {
        return DeliveryPolicy.DHL;
    }
}
