package com.dhl.ecommerce.tracking.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.dhl.ecommerce.tracking.model.TrackingEvent;
import com.dhl.ecommerce.tracking.model.TrackingStatus;
import com.dhl.ecommerce.tracking.model.TrackingView;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class DeliveryRulesTest {

    private final DeliveryRules rules = new DeliveryRules();

    private static TrackingEvent event(TrackingStatus status, String at) {
        return new TrackingEvent(status, Instant.parse(at), "Leipzig", "DE", "XX");
    }

    private TrackingView resolve(TrackingEvent... events) {
        return rules.resolve("DHL", "JJD0001", List.of(events));
    }

    @Test
    void sortsScansAndDropsExactDuplicates() {
        TrackingView view = resolve(
                event(TrackingStatus.AT_HUB, "2026-11-16T17:00:00Z"),
                event(TrackingStatus.COLLECTED, "2026-11-16T09:00:00Z"),
                event(TrackingStatus.AT_HUB, "2026-11-16T17:00:00Z"));

        assertThat(view.events()).extracting(TrackingEvent::status)
                .containsExactly(TrackingStatus.COLLECTED, TrackingStatus.AT_HUB);
        assertThat(view.status()).isEqualTo(TrackingStatus.AT_HUB);
        assertThat(view.statusSince()).isEqualTo(Instant.parse("2026-11-16T17:00:00Z"));
    }

    @Test
    void returnsToSenderAfterThirdFailedAttempt() {
        TrackingView two = resolve(
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T10:00:00Z"),
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-18T10:00:00Z"));
        assertThat(two.status()).isEqualTo(TrackingStatus.DELIVERY_ATTEMPTED);
        assertThat(two.returnToSender()).isFalse();

        TrackingView three = resolve(
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T10:00:00Z"),
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-18T10:00:00Z"),
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-19T10:00:00Z"));
        assertThat(three.deliveryAttempts()).isEqualTo(3);
        assertThat(three.status()).isEqualTo(TrackingStatus.RETURNING);
        assertThat(three.returnToSender()).isTrue();
    }

    @Test
    void countsDoubleScanAsOneAttempt() {
        TrackingView view = resolve(
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T10:00:00Z"),
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T10:00:40Z"));

        assertThat(view.deliveryAttempts()).isEqualTo(1);
    }

    @Test
    void refusedParcelReturnsImmediately() {
        TrackingView view = resolve(event(TrackingStatus.DELIVERY_REFUSED, "2026-11-17T10:00:00Z"));

        assertThat(view.status()).isEqualTo(TrackingStatus.RETURNING);
        assertThat(view.returnToSender()).isTrue();
    }

    @Test
    void lockerParcelIsHeldSevenDays() {
        TrackingView view = resolve(event(TrackingStatus.AVAILABLE_FOR_PICKUP, "2026-11-17T10:00:00Z"));

        assertThat(view.pickupDeadline()).isEqualTo(Instant.parse("2026-11-24T10:00:00Z"));
    }

    @Test
    void venipakReturnsAfterTwoDistinctAttempts() {
        TrackingView view = rules.resolve("VENIPAK", "V1", List.of(
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T10:00:00Z"),
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T10:05:01Z")));

        assertThat(view.deliveryAttempts()).isEqualTo(2);
        assertThat(view.status()).isEqualTo(TrackingStatus.RETURNING);
        assertThat(view.statusSince()).isEqualTo(Instant.parse("2026-11-17T10:05:01Z"));
        assertThat(view.returnToSender()).isTrue();
    }

    @Test
    void venipakCountsScansFiveMinutesApartAsOneAttemptButKeepsBothEvents() {
        TrackingView view = rules.resolve("VENIPAK", "V1", List.of(
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T10:05:00Z"),
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T10:00:00Z")));

        assertThat(view.deliveryAttempts()).isEqualTo(1);
        assertThat(view.status()).isEqualTo(TrackingStatus.DELIVERY_ATTEMPTED);
        assertThat(view.returnToSender()).isFalse();
        assertThat(view.events()).hasSize(2);
    }

    @Test
    void venipakLockerDeadlineIsFiveLocalCalendarDaysToEndOfDayAcrossDstChange() {
        TrackingView view = rules.resolve("VENIPAK", "V1", List.of(
                event(TrackingStatus.AVAILABLE_FOR_PICKUP, "2026-10-22T07:15:00Z")));

        assertThat(view.pickupDeadline()).isEqualTo(Instant.parse("2026-10-27T21:59:59Z"));
    }
}
