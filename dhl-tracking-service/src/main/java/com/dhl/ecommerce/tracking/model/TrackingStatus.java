package com.dhl.ecommerce.tracking.model;

/** Customer-facing parcel statuses, shared by every network the service tracks. */
public enum TrackingStatus {
    LABEL_CREATED,
    COLLECTED,
    AT_HUB,
    IN_TRANSIT,
    OUT_FOR_DELIVERY,
    DELIVERY_ATTEMPTED,
    DELIVERY_REFUSED,
    AVAILABLE_FOR_PICKUP,
    DELIVERED,
    RETURNING,
    RETURNED,
    EXCEPTION;

    public boolean isFailedAttempt() {
        return this == DELIVERY_ATTEMPTED || this == DELIVERY_REFUSED;
    }
}
