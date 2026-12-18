package com.dhl.ecommerce.tracking.model;

import java.time.Instant;

/**
 * One scan of a parcel.
 *
 * @param occurredAt always UTC; scan feeds convert network-local timestamps
 * @param sourceCode the network's own event code, kept for support and audit
 */
public record TrackingEvent(
        TrackingStatus status,
        Instant occurredAt,
        String location,
        String countryCode,
        String sourceCode) {
}
