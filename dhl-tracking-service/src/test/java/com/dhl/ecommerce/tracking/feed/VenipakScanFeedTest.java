package com.dhl.ecommerce.tracking.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dhl.ecommerce.tracking.model.TrackingEvent;
import com.dhl.ecommerce.tracking.model.TrackingStatus;
import com.dhl.ecommerce.tracking.rules.DeliveryPolicy;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class VenipakScanFeedTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final VenipakScanFeed feed = new VenipakScanFeed();

    private static String scan(String code, String date, String terminal, String country) {
        return "{\"status_code\": \"%s\", \"date\": \"%s\", \"terminal\": \"%s\", \"country\": \"%s\"}"
                .formatted(code, date, terminal, country);
    }

    private List<TrackingEvent> read(String... scans) throws Exception {
        return feed.read(JSON.readTree("[" + String.join(",", scans) + "]"));
    }

    @Test
    void usesVenipakPromises() {
        assertThat(feed.network()).isEqualTo("VENIPAK");
        assertThat(feed.policy()).isSameAs(DeliveryPolicy.VENIPAK);
    }

    @Test
    void statusCodesMatchTheAgreedMapping() throws Exception {
        Map<String, String> agreed = JSON.readValue(
                Path.of("..", "parity", "tracking", "status-mapping.json").toFile(), new TypeReference<>() { });

        assertThat(VenipakScanFeed.STATUS.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().name()))).isEqualTo(agreed);
    }

    @Test
    void readsScanAsRecorded() throws Exception {
        List<TrackingEvent> events = read(scan("51", "2026-11-16 13:40:00", "Rīga", "LV"));

        assertThat(events).containsExactly(new TrackingEvent(TrackingStatus.DELIVERY_ATTEMPTED,
                Instant.parse("2026-11-16T11:40:00Z"), "Rīga", "LV", "51"));
    }

    @Test
    void convertsLocalVilniusTimeToUtc() throws Exception {
        assertThat(read(scan("10", "2026-07-14 09:12:00", "Vilnius", "LT")).get(0).occurredAt())
                .isEqualTo(Instant.parse("2026-07-14T06:12:00Z"));
        assertThat(read(scan("10", "2026-11-16 09:12:00", "Vilnius", "LT")).get(0).occurredAt())
                .isEqualTo(Instant.parse("2026-11-16T07:12:00Z"));
    }

    @Test
    void readsRepeatedHourOfClockChangeAsWinterTime() throws Exception {
        assertThat(read(scan("20", "2026-10-25 02:59:59", "Vilnius", "LT")).get(0).occurredAt())
                .isEqualTo(Instant.parse("2026-10-24T23:59:59Z"));
        assertThat(read(scan("20", "2026-10-25 03:25:00", "Vilnius", "LT")).get(0).occurredAt())
                .isEqualTo(Instant.parse("2026-10-25T01:25:00Z"));
    }

    @Test
    void dropsInternalNotesAndUnknownCodes() throws Exception {
        List<TrackingEvent> events = read(
                scan("10", "2026-11-16 13:40:00", "Vilnius", "LT"),
                scan("99", "2026-11-16 14:00:00", "Vilnius", "LT"),
                scan("47", "not a date", "Vilnius", "LT"));

        assertThat(events).extracting(TrackingEvent::sourceCode).containsExactly("10");
    }

    @Test
    void readsScanUploadedTwiceOnce() throws Exception {
        List<TrackingEvent> events = read(
                scan("20", "2026-11-16 19:05:00", "Kaunas", "LT"),
                scan("20", "2026-11-16 19:05:00", "Kaunas", ""),
                scan("20", "2026-11-16 19:05:00", "Vilnius", "LT"),
                scan("20", "2026-11-16 19:05:40", "Kaunas", "LT"));

        assertThat(events).hasSize(3);
        assertThat(events.get(0).countryCode()).isEqualTo("LT");
    }

    @Test
    void rejectsBadScanDate() {
        assertThatThrownBy(() -> read(scan("10", "2026-11-16T13:40:00Z", "Vilnius", "LT")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
