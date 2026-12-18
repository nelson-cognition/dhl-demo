package com.dhl.ecommerce.tracking.feed;

import com.dhl.ecommerce.tracking.model.TrackingEvent;
import com.dhl.ecommerce.tracking.model.TrackingStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * DHL eCommerce's own scan feed: two-letter event codes and ISO-8601 UTC timestamps.
 *
 * <pre>{"eventCode": "AR", "timestamp": "2026-11-16T17:05:00Z", "facility": "Leipzig", "country": "DE"}</pre>
 */
@Component
class DhlScanFeed implements ScanFeed {

    private static final Map<String, TrackingStatus> STATUS = Map.ofEntries(
            Map.entry("PA", TrackingStatus.LABEL_CREATED),
            Map.entry("PU", TrackingStatus.COLLECTED),
            Map.entry("AR", TrackingStatus.AT_HUB),
            Map.entry("DP", TrackingStatus.IN_TRANSIT),
            Map.entry("OD", TrackingStatus.OUT_FOR_DELIVERY),
            Map.entry("NH", TrackingStatus.DELIVERY_ATTEMPTED),
            Map.entry("RF", TrackingStatus.DELIVERY_REFUSED),
            Map.entry("LK", TrackingStatus.AVAILABLE_FOR_PICKUP),
            Map.entry("DL", TrackingStatus.DELIVERED),
            Map.entry("RS", TrackingStatus.RETURNING),
            Map.entry("RT", TrackingStatus.RETURNED),
            Map.entry("DM", TrackingStatus.EXCEPTION));

    @Override
    public String network() {
        return "DHL";
    }

    @Override
    public List<TrackingEvent> read(JsonNode rawScans) {
        List<TrackingEvent> events = new ArrayList<>();
        for (JsonNode scan : rawScans) {
            String code = scan.path("eventCode").asText();
            TrackingStatus status = STATUS.get(code);
            if (status == null) {
                throw new IllegalArgumentException("Unknown DHL event code: " + code);
            }
            events.add(new TrackingEvent(status, timestamp(scan),
                    scan.path("facility").asText(null), scan.path("country").asText(null), code));
        }
        return events;
    }

    private static Instant timestamp(JsonNode scan) {
        String value = scan.path("timestamp").asText();
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid DHL scan timestamp: " + value);
        }
    }
}
