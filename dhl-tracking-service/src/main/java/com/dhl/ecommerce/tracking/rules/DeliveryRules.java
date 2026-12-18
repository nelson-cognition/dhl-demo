package com.dhl.ecommerce.tracking.rules;

import com.dhl.ecommerce.tracking.model.TrackingEvent;
import com.dhl.ecommerce.tracking.model.TrackingStatus;
import com.dhl.ecommerce.tracking.model.TrackingView;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.stereotype.Component;

/** Derives the customer-facing state of a parcel from its scans. */
@Component
public class DeliveryRules {

    /** Scans by the same courier this close together are one attempt, not two. */
    static final Duration SAME_ATTEMPT_WINDOW = Duration.ofMinutes(5);

    public TrackingView resolve(String network, String reference, List<TrackingEvent> scans) {
        return resolve(network, reference, scans, DeliveryPolicy.DHL);
    }

    public TrackingView resolve(String network, String reference, List<TrackingEvent> scans,
                                DeliveryPolicy policy) {
        if (scans.isEmpty()) {
            throw new IllegalArgumentException("No scans for parcel " + reference);
        }
        List<TrackingEvent> events = new ArrayList<>(new LinkedHashSet<>(scans));
        events.sort(Comparator.comparing(TrackingEvent::occurredAt));

        int attempts = countAttempts(events);
        TrackingEvent last = events.get(events.size() - 1);
        TrackingStatus status = last.status();
        if (status == TrackingStatus.DELIVERY_REFUSED
                || (status == TrackingStatus.DELIVERY_ATTEMPTED && attempts >= policy.maxDeliveryAttempts())) {
            status = TrackingStatus.RETURNING;
        }
        boolean returnToSender = status == TrackingStatus.RETURNING || status == TrackingStatus.RETURNED;
        Instant pickupDeadline = status == TrackingStatus.AVAILABLE_FOR_PICKUP
                ? policy.pickupDeadline().apply(last.occurredAt())
                : null;

        return new TrackingView(network, reference, status, last.occurredAt(), attempts, returnToSender,
                pickupDeadline, List.copyOf(events));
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
