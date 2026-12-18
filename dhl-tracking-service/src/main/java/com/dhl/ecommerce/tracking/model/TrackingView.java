package com.dhl.ecommerce.tracking.model;

import java.time.Instant;
import java.util.List;

/**
 * What a customer or service agent sees for one parcel.
 *
 * @param pickupDeadline set only while the parcel waits in a locker or parcel shop
 */
public record TrackingView(
        String network,
        String reference,
        TrackingStatus status,
        Instant statusSince,
        int deliveryAttempts,
        boolean returnToSender,
        Instant pickupDeadline,
        List<TrackingEvent> events) {
}
