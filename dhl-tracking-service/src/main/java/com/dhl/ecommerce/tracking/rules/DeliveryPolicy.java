package com.dhl.ecommerce.tracking.rules;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.function.UnaryOperator;

/**
 * The customer promises of one parcel network.
 *
 * @param maxDeliveryAttempts a parcel goes back to the sender after this many failed delivery attempts
 * @param pickupDeadline how long a parcel waits in a locker or parcel shop, from the time it was placed there
 */
public record DeliveryPolicy(int maxDeliveryAttempts, UnaryOperator<Instant> pickupDeadline) {

    /** 3 attempts; 7 days in a locker, to the minute. */
    public static final DeliveryPolicy DHL = new DeliveryPolicy(3, placed -> placed.plus(Duration.ofDays(7)));

    /** 2 attempts; 5 days in a locker, until the end of the last day in local time. */
    public static final DeliveryPolicy VENIPAK = new DeliveryPolicy(2,
            placed -> placed.atZone(ZoneId.of("Europe/Vilnius")).toLocalDate().plusDays(5)
                    .atTime(LocalTime.of(23, 59, 59)).atZone(ZoneId.of("Europe/Vilnius")).toInstant());
}
