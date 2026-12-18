package com.dhl.ecommerce.tracking.rules;

import java.time.Duration;
import java.time.Instant;
import java.util.function.UnaryOperator;

/**
 * The customer promises of one parcel network.
 *
 * @param maxDeliveryAttempts a parcel goes back to the sender after this many failed delivery attempts
 * @param pickupDeadline      until when a parcel placed in a locker or parcel shop at the given time is held
 */
public record NetworkPolicy(int maxDeliveryAttempts, UnaryOperator<Instant> pickupDeadline) {

    /** DHL eCommerce: three attempts, seven days in a locker to the minute. */
    public static final NetworkPolicy DHL = new NetworkPolicy(3, placed -> placed.plus(Duration.ofDays(7)));
}
