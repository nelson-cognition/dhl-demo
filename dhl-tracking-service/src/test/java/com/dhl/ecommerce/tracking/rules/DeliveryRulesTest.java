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

    private TrackingView resolveVenipak(TrackingEvent... events) {
        return rules.resolve("VENIPAK", "V10054E0519340", List.of(events), DeliveryPolicy.VENIPAK);
    }

    @Test
    void venipakReturnsToSenderAfterSecondFailedAttempt() {
        TrackingView one = resolveVenipak(event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T09:30:00Z"));
        assertThat(one.status()).isEqualTo(TrackingStatus.DELIVERY_ATTEMPTED);
        assertThat(one.returnToSender()).isFalse();

        TrackingView two = resolveVenipak(
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T09:30:00Z"),
                event(TrackingStatus.OUT_FOR_DELIVERY, "2026-11-18T06:00:00Z"),
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-18T10:10:00Z"));
        assertThat(two.deliveryAttempts()).isEqualTo(2);
        assertThat(two.status()).isEqualTo(TrackingStatus.RETURNING);
        assertThat(two.returnToSender()).isTrue();
        assertThat(two.statusSince()).isEqualTo(Instant.parse("2026-11-18T10:10:00Z"));
    }

    @Test
    void venipakDoubleScanIsOneAttemptAndDoesNotReturnParcel() {
        TrackingView view = resolveVenipak(
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T10:00:00Z"),
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T10:00:40Z"));

        assertThat(view.deliveryAttempts()).isEqualTo(1);
        assertThat(view.status()).isEqualTo(TrackingStatus.DELIVERY_ATTEMPTED);
        assertThat(view.returnToSender()).isFalse();
    }

    @Test
    void venipakDeliveredOnSecondTryIsNotReturned() {
        TrackingView view = resolveVenipak(
                event(TrackingStatus.DELIVERY_ATTEMPTED, "2026-11-17T09:30:00Z"),
                event(TrackingStatus.DELIVERED, "2026-11-18T10:10:00Z"));

        assertThat(view.deliveryAttempts()).isEqualTo(1);
        assertThat(view.status()).isEqualTo(TrackingStatus.DELIVERED);
        assertThat(view.returnToSender()).isFalse();
    }

    @Test
    void venipakLockerParcelIsHeldFiveDaysToEndOfLocalDay() {
        TrackingView winter = resolveVenipak(event(TrackingStatus.AVAILABLE_FOR_PICKUP, "2026-11-17T08:15:00Z"));
        assertThat(winter.pickupDeadline()).isEqualTo(Instant.parse("2026-11-22T21:59:59Z"));

        TrackingView acrossClockChange =
                resolveVenipak(event(TrackingStatus.AVAILABLE_FOR_PICKUP, "2026-10-22T07:15:00Z"));
        assertThat(acrossClockChange.pickupDeadline()).isEqualTo(Instant.parse("2026-10-27T21:59:59Z"));

        // 23:30 UTC is already the next day in Vilnius
        TrackingView lateEvening = resolveVenipak(event(TrackingStatus.AVAILABLE_FOR_PICKUP, "2026-11-17T23:30:00Z"));
        assertThat(lateEvening.pickupDeadline()).isEqualTo(Instant.parse("2026-11-23T21:59:59Z"));
    }

    @Test
    void venipakCollectedLockerParcelHasNoDeadline() {
        TrackingView view = resolveVenipak(
                event(TrackingStatus.AVAILABLE_FOR_PICKUP, "2026-11-17T08:15:00Z"),
                event(TrackingStatus.DELIVERED, "2026-11-18T16:00:00Z"));

        assertThat(view.pickupDeadline()).isNull();
    }
}
