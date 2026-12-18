package com.dhl.ecommerce.tracking.feed;

import com.dhl.ecommerce.tracking.model.TrackingEvent;
import com.dhl.ecommerce.tracking.model.TrackingStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class VenipakScanFeed implements ScanFeed {

    public static final ZoneId SCAN_ZONE = ZoneId.of("Europe/Vilnius");
    private static final DateTimeFormatter SCAN_DATE = new DateTimeFormatterBuilder()
            .parseLenient().appendPattern("uuuu-MM-dd HH:mm:ss").toFormatter()
            .withResolverStyle(ResolverStyle.LENIENT);

    // See parity/tracking/status-mapping.json.
    private static final Map<String, TrackingStatus> STATUS = Map.ofEntries(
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

    @Override
    public String network() {
        return "VENIPAK";
    }

    @Override
    public List<TrackingEvent> read(JsonNode rawScans) {
        if (!rawScans.isArray()) {
            throw new IllegalArgumentException("Venipak scans must be an array");
        }
        List<TrackingEvent> events = new ArrayList<>();
        Set<ScanKey> seen = new HashSet<>();
        for (JsonNode scan : rawScans) {
            JsonNode rawCode = scan.path("status_code");
            String code = rawCode.isNumber() && rawCode.canConvertToExactIntegral()
                    ? rawCode.bigIntegerValue().toString() : rawCode.asText();
            TrackingStatus status = STATUS.get(code);
            if (status == null) {
                continue;
            }
            String date = scan.path("date").asText();
            String terminal = scan.path("terminal").asText("");
            if (seen.add(new ScanKey(code, date, terminal))) {
                events.add(new TrackingEvent(status, timestamp(date), terminal, scan.path("country").asText(""), code));
            }
        }
        return events;
    }

    private static Instant timestamp(String date) {
        try {
            // Like PHP, use the later offset when a Vilnius wall time occurs twice.
            return LocalDateTime.parse(date, SCAN_DATE).atZone(SCAN_ZONE)
                    .withLaterOffsetAtOverlap().toInstant();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid Venipak scan date: " + date);
        }
    }

    private record ScanKey(String code, String date, String terminal) {}
}
