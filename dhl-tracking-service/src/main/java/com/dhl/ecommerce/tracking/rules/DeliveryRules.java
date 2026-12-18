package com.dhl.ecommerce.tracking.rules;

import com.dhl.ecommerce.tracking.feed.VenipakScanFeed;
import com.dhl.ecommerce.tracking.model.TrackingEvent;
import com.dhl.ecommerce.tracking.model.TrackingStatus;
import com.dhl.ecommerce.tracking.model.TrackingView;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.stereotype.Component;

/** Derives the customer-facing state of a parcel from its scans. */
@Component
public class DeliveryRules {

    /** A parcel goes back to the sender after this many failed delivery attempts. */
    static final int MAX_DELIVERY_ATTEMPTS = 3;

    /** Scans by the same courier this close together are one attempt, not two. */
    static final Duration SAME_ATTEMPT_WINDOW = Duration.ofMinutes(5);

    /** How long a parcel waits in a locker or parcel shop. */
    static final Duration PICKUP_HOLD = Duration.ofDays(7);

    private static final int VENIPAK_MAX_DELIVERY_ATTEMPTS = 2;
    private static final int VENIPAK_PICKUP_DAYS = 5;

    public TrackingView resolve(String network, String reference, List<TrackingEvent> scans) {
        if (scans.isEmpty()) {
            throw new IllegalArgumentException("No scans for parcel " + reference);
        }
        boolean venipak = "VENIPAK".equals(network);
        List<TrackingEvent> events = venipak ? new ArrayList<>(scans) : new ArrayList<>(new LinkedHashSet<>(scans));
        events.sort(Comparator.comparing(TrackingEvent::occurredAt));

        int attempts = countAttempts(events);
        TrackingEvent last = events.get(events.size() - 1);
        TrackingStatus status = last.status();
        int maxAttempts = venipak ? VENIPAK_MAX_DELIVERY_ATTEMPTS : MAX_DELIVERY_ATTEMPTS;
        if (status == TrackingStatus.DELIVERY_REFUSED
                || (status == TrackingStatus.DELIVERY_ATTEMPTED && attempts >= maxAttempts)) {
            status = TrackingStatus.RETURNING;
        }
        boolean returnToSender = status == TrackingStatus.RETURNING || status == TrackingStatus.RETURNED;
        Instant pickupDeadline = status == TrackingStatus.AVAILABLE_FOR_PICKUP
                ? pickupDeadline(last.occurredAt(), venipak)
                : null;

        return new TrackingView(network, reference, status, last.occurredAt(), attempts, returnToSender,
                pickupDeadline, List.copyOf(events));
    }

    private static Instant pickupDeadline(Instant placedAt, boolean venipak) {
        if (!venipak) {
            return placedAt.plus(PICKUP_HOLD);
        }
        return placedAt.atZone(VenipakScanFeed.SCAN_ZONE).toLocalDate().plusDays(VENIPAK_PICKUP_DAYS)
                .atTime(LocalTime.of(23, 59, 59)).atZone(VenipakScanFeed.SCAN_ZONE).toInstant();
    }

    private static int countAttempts(List<TrackingEvent> events) {
        int attempts = 0;
        Instant lastAttempt = null;
        for (TrackingEvent event : events) {
            if (!event.status().isFailedAttempt()) {
                continue;
            }
            if (lastAttempt == null
                    || Duration.between(lastAttempt, event.occurredAt()).compareTo(SAME_ATTEMPT_WINDOW) > 0) {
                attempts++;
            }
            lastAttempt = event.occurredAt();
        }
        return attempts;
    }
}
