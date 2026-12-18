package com.dhl.ecommerce.tracking;

import com.dhl.ecommerce.tracking.feed.ScanFeed;
import com.dhl.ecommerce.tracking.model.TrackingView;
import com.dhl.ecommerce.tracking.rules.DeliveryRules;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class TrackingService {

    private final Map<String, ScanFeed> feeds;
    private final DeliveryRules rules;

    TrackingService(List<ScanFeed> feeds, DeliveryRules rules) {
        this.feeds = feeds.stream().collect(Collectors.toMap(ScanFeed::network, Function.identity()));
        this.rules = rules;
    }

    public Set<String> networks() {
        return new TreeSet<>(feeds.keySet());
    }

    public TrackingView track(String network, String reference, JsonNode rawScans) {
        ScanFeed feed = feeds.get(network.toUpperCase(Locale.ROOT));
        if (feed == null) {
            throw new UnsupportedNetworkException(network);
        }
        return rules.resolve(feed.network(), reference, feed.read(rawScans), feed.policy());
    }

    public static class UnsupportedNetworkException extends RuntimeException {
        UnsupportedNetworkException(String network) {
            super("Network " + network + " is not supported by the unified tracking service");
        }
    }
}
