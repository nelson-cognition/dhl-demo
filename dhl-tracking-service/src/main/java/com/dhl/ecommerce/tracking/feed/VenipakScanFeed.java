package com.dhl.ecommerce.tracking.feed;

import com.dhl.ecommerce.tracking.model.TrackingEvent;
import com.dhl.ecommerce.tracking.model.TrackingStatus;
import com.dhl.ecommerce.tracking.rules.NetworkPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Venipak's scan feed (LT, LV, EE): numeric status codes and local timestamps without offset.
 *
 * <pre>{"status_code": "20", "date": "2026-11-16 19:05:00", "terminal": "Kaunas", "country": "LT"}</pre>
 */
@Component
class VenipakScanFeed implements ScanFeed {

    /** All Venipak terminals report local time in this zone. */
    static final ZoneId ZONE = ZoneId.of("Europe/Vilnius");

    static final int MAX_DELIVERY_ATTEMPTS = 2;

    /** Locker parcels are held this many days, to the end of the last day in local time. */
    static final int LOCKER_DAYS = 5;

    static final NetworkPolicy POLICY = new NetworkPolicy(MAX_DELIVERY_ATTEMPTS, VenipakScanFeed::lockerDeadline);

    /** Agreed mapping, see parity/tracking/status-mapping.json. Code 99 (internal note) and unknown codes are not shown. */
    static final Map<String, TrackingStatus> STATUS = Map.ofEntries(
            Map.entry("01", TrackingStatus.LABEL_CREATED),
            Map.entry("10", TrackingStatus.COLLECTED),
            Map.entry("20", TrackingStatus.AT_HUB),
            Map.entry("30", TrackingStatus.IN_TRANSIT),
            Map.entry("50", TrackingStatus.OUT_FOR_DELIVERY),
            Map.entry("51", TrackingStatus.DELIVERY_ATTEMPTED),
            Map.entry("52", TrackingStatus.DELIVERY_REFUSED),
            Map.entry("53", TrackingStatus.EXCEPTION),
            Map.entry("60", TrackingStatus.AVAILABLE_FOR_PICKUP),
            Map.entry("61", TrackingStatus.RETURNING),
            Map.entry("70", TrackingStatus.DELIVERED),
            Map.entry("71", TrackingStatus.DELIVERED),
            Map.entry("80", TrackingStatus.RETURNING),
            Map.entry("81", TrackingStatus.RETURNED),
            Map.entry("90", TrackingStatus.EXCEPTION));

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    @Override
    public String network() {
        return "VENIPAK";
    }

    @Override
    public NetworkPolicy policy() {
        return POLICY;
    }

    @Override
    public List<TrackingEvent> read(JsonNode rawScans) {
        if (!rawScans.isArray()) {
            throw new IllegalArgumentException("Venipak scans must be a JSON array");
        }
        Set<String> seen = new HashSet<>();
        List<TrackingEvent> events = new ArrayList<>();
        for (JsonNode scan : rawScans) {
            String code = scan.path("status_code").asText("");
            TrackingStatus status = STATUS.get(code);
            if (status == null) {
                continue;
            }
            String date = scan.path("date").asText("");
            String terminal = scan.path("terminal").asText("");
            if (!seen.add(code + '|' + date + '|' + terminal)) {
                continue; // handheld uploaded the same scan twice
            }
            events.add(new TrackingEvent(status, timestamp(date), terminal, scan.path("country").asText(""), code));
        }
        return events;
    }

    private static Instant timestamp(String date) {
        try {
            // In the repeated hour when clocks go back, the legacy service reads the time as winter time.
            return LocalDateTime.parse(date, DATE).atZone(ZONE).withLaterOffsetAtOverlap().toInstant();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid Venipak scan date: " + date);
        }
    }

    private static Instant lockerDeadline(Instant placed) {
        return placed.atZone(ZONE).toLocalDate().plusDays(LOCKER_DAYS).atTime(LocalTime.of(23, 59, 59))
                .atZone(ZONE).toInstant();
    }
}
