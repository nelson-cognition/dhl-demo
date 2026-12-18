package com.dhl.ecommerce.tracking.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dhl.ecommerce.tracking.model.TrackingEvent;
import com.dhl.ecommerce.tracking.model.TrackingStatus;
import com.dhl.ecommerce.tracking.model.TrackingView;
import com.dhl.ecommerce.tracking.rules.DeliveryRules;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class VenipakScanFeedTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final VenipakScanFeed feed = new VenipakScanFeed();
    private final DeliveryRules rules = new DeliveryRules();

    private static String scan(String code, String date) {
        return scan(code, date, "Vilnius");
    }

    private static String scan(String code, String date, String terminal) {
        return "{\"status_code\": \"%s\", \"date\": \"%s\", \"terminal\": \"%s\", \"country\": \"LT\"}"
                .formatted(code, date, terminal);
    }

    private TrackingView track(String... scans) throws Exception {
        ArrayNode raw = (ArrayNode) JSON.readTree("[" + String.join(",", scans) + "]");
        return rules.resolve(feed.network(), "V1", feed.read(raw), feed.policy());
    }

    @Test
    void statusMappingIsTheAgreedOne() throws Exception {
        Map<String, String> agreed = JSON.readValue(
                Path.of("..", "parity", "tracking", "status-mapping.json").toFile(), new TypeReference<>() { });

        assertThat(VenipakScanFeed.STATUS).hasSameSizeAs(agreed);
        agreed.forEach((code, status) ->
                assertThat(VenipakScanFeed.STATUS).containsEntry(code, TrackingStatus.valueOf(status)));
    }

    @Test
    void convertsLocalTimeToUtcInSummerAndWinter() throws Exception {
        assertThat(track(scan("10", "2026-07-14 09:12:00")).statusSince())
                .isEqualTo(Instant.parse("2026-07-14T06:12:00Z"));
        assertThat(track(scan("10", "2026-11-16 09:12:00")).statusSince())
                .isEqualTo(Instant.parse("2026-11-16T07:12:00Z"));
    }

    @Test
    void readsRepeatedHourOfClockChangeAsWinterTime() throws Exception {
        assertThat(track(scan("10", "2026-10-25 02:59:59")).statusSince())
                .isEqualTo(Instant.parse("2026-10-24T23:59:59Z"));
        assertThat(track(scan("10", "2026-10-25 03:25:00")).statusSince())
                .isEqualTo(Instant.parse("2026-10-25T01:25:00Z"));
    }

    @Test
    void movesSkippedHourOfClockChangeForward() throws Exception {
        assertThat(track(scan("10", "2026-03-29 03:30:00")).statusSince())
                .isEqualTo(Instant.parse("2026-03-29T01:30:00Z"));
    }

    @Test
    void sortsHistoryAndDropsRepeatedInternalAndUnknownScans() throws Exception {
        TrackingView view = track(
                scan("20", "2026-11-16 19:05:00"),
                scan("10", "2026-11-16 13:40:00"),
                scan("99", "2026-11-16 14:00:00"),
                scan("20", "2026-11-16 19:05:00"),
                scan("47", "2026-11-16 20:00:00"));

        assertThat(view.events()).extracting(TrackingEvent::sourceCode).containsExactly("10", "20");
        assertThat(view.status()).isEqualTo(TrackingStatus.AT_HUB);
        TrackingEvent first = view.events().get(0);
        assertThat(first.location()).isEqualTo("Vilnius");
        assertThat(first.countryCode()).isEqualTo("LT");
    }

    @Test
    void sameScanAtAnotherTerminalIsKept() throws Exception {
        TrackingView view = track(
                scan("20", "2026-11-16 19:05:00", "Vilnius"),
                scan("20", "2026-11-16 19:05:00", "Kaunas"));

        assertThat(view.events()).hasSize(2);
    }

    @Test
    void skipsUnknownCodesBeforeReadingTheirDate() throws Exception {
        TrackingView view = track(scan("10", "2026-11-16 13:40:00"), scan("99", "not a date"));

        assertThat(view.events()).hasSize(1);
    }

    @Test
    void rejectsBadDateAndParcelWithoutCustomerScans() {
        assertThatThrownBy(() -> track(scan("10", "16/11/2026 09:12")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> track(scan("99", "2026-11-16 14:00:00")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> feed.read(JSON.readTree("{\"scans\": []}")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void oneFailedDeliveryKeepsParcelInDelivery() throws Exception {
        TrackingView view = track(scan("50", "2026-11-17 08:00:00"), scan("51", "2026-11-17 11:30:00"));

        assertThat(view.status()).isEqualTo(TrackingStatus.DELIVERY_ATTEMPTED);
        assertThat(view.deliveryAttempts()).isEqualTo(1);
        assertThat(view.returnToSender()).isFalse();
    }

    @Test
    void returnsToSenderAfterSecondFailedDelivery() throws Exception {
        TrackingView view = track(
                scan("51", "2026-11-17 11:30:00"),
                scan("50", "2026-11-18 08:00:00"),
                scan("51", "2026-11-18 12:10:00"));

        assertThat(view.status()).isEqualTo(TrackingStatus.RETURNING);
        assertThat(view.deliveryAttempts()).isEqualTo(2);
        assertThat(view.returnToSender()).isTrue();
        assertThat(view.statusSince()).isEqualTo(Instant.parse("2026-11-18T10:10:00Z"));
    }

    /** Defect VT-212 of the legacy service is not carried over. */
    @Test
    void doubleScanIsOneDeliveryAttempt() throws Exception {
        TrackingView view = track(
                scan("50", "2026-11-17 08:00:00"),
                scan("51", "2026-11-17 11:30:00"),
                scan("51", "2026-11-17 11:30:40"));

        assertThat(view.deliveryAttempts()).isEqualTo(1);
        assertThat(view.status()).isEqualTo(TrackingStatus.DELIVERY_ATTEMPTED);
        assertThat(view.returnToSender()).isFalse();
        assertThat(view.events()).hasSize(3);
    }

    @Test
    void scansMoreThanFiveMinutesApartAreTwoAttempts() throws Exception {
        TrackingView view = track(scan("51", "2026-11-17 11:30:00"), scan("51", "2026-11-17 11:35:01"));

        assertThat(view.deliveryAttempts()).isEqualTo(2);
        assertThat(view.status()).isEqualTo(TrackingStatus.RETURNING);
    }

    @Test
    void refusedParcelReturnsAtOnce() throws Exception {
        TrackingView view = track(scan("50", "2026-11-17 08:00:00"), scan("52", "2026-11-17 10:00:00"));

        assertThat(view.status()).isEqualTo(TrackingStatus.RETURNING);
        assertThat(view.deliveryAttempts()).isEqualTo(1);
        assertThat(view.returnToSender()).isTrue();
    }

    @Test
    void wrongAddressIsNotADeliveryAttempt() throws Exception {
        TrackingView view = track(scan("53", "2026-11-17 10:00:00"));

        assertThat(view.status()).isEqualTo(TrackingStatus.EXCEPTION);
        assertThat(view.deliveryAttempts()).isZero();
    }

    @Test
    void deliveredOnSecondTry() throws Exception {
        TrackingView view = track(
                scan("51", "2026-11-17 11:30:00"),
                scan("50", "2026-11-18 08:00:00"),
                scan("70", "2026-11-18 12:10:00"));

        assertThat(view.status()).isEqualTo(TrackingStatus.DELIVERED);
        assertThat(view.deliveryAttempts()).isEqualTo(1);
        assertThat(view.returnToSender()).isFalse();
    }

    @Test
    void lockerParcelIsHeldFiveDaysToEndOfLocalDay() throws Exception {
        TrackingView view = track(scan("60", "2026-11-17 10:15:00", "Locker Akropolis"));

        assertThat(view.status()).isEqualTo(TrackingStatus.AVAILABLE_FOR_PICKUP);
        assertThat(view.pickupDeadline()).isEqualTo(Instant.parse("2026-11-22T21:59:59Z"));
    }

    @Test
    void lockerDeadlineAcrossClockChange() throws Exception {
        TrackingView view = track(scan("60", "2026-10-22 10:15:00", "Locker Akropolis"));

        assertThat(view.pickupDeadline()).isEqualTo(Instant.parse("2026-10-27T21:59:59Z"));
    }

    @Test
    void lockerScanJustAfterLocalMidnightCountsFromTheLocalDay() throws Exception {
        TrackingView view = track(scan("60", "2026-11-17 00:30:00", "Locker Akropolis"));

        assertThat(view.pickupDeadline()).isEqualTo(Instant.parse("2026-11-22T21:59:59Z"));
    }

    @Test
    void collectedLockerParcelIsDeliveredWithoutDeadline() throws Exception {
        TrackingView view = track(scan("60", "2026-11-17 10:15:00"), scan("71", "2026-11-18 18:00:00"));

        assertThat(view.status()).isEqualTo(TrackingStatus.DELIVERED);
        assertThat(view.pickupDeadline()).isNull();
    }

    @Test
    void uncollectedLockerParcelReturns() throws Exception {
        TrackingView view = track(scan("60", "2026-11-17 10:15:00"), scan("61", "2026-11-23 07:00:00"));

        assertThat(view.status()).isEqualTo(TrackingStatus.RETURNING);
        assertThat(view.returnToSender()).isTrue();
        assertThat(view.pickupDeadline()).isNull();
    }
}
