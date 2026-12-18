package com.dhl.ecommerce.rating;

import com.dhl.ecommerce.rating.model.Quote;
import com.dhl.ecommerce.rating.tariff.Tariff;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class RatingService {

    private final Map<String, Tariff> tariffs;

    RatingService(List<Tariff> tariffs) {
        this.tariffs = tariffs.stream().collect(Collectors.toMap(Tariff::network, Function.identity()));
    }

    public Set<String> networks() {
        return new TreeSet<>(tariffs.keySet());
    }

    public Quote quote(String network, String reference, JsonNode rawShipment) {
        Tariff tariff = tariffs.get(network.toUpperCase());
        if (tariff == null) {
            throw new UnsupportedNetworkException(network);
        }
        return tariff.quote(reference, rawShipment);
    }

    public static class UnsupportedNetworkException extends RuntimeException {
        UnsupportedNetworkException(String network) {
            super("Network " + network + " is not supported by the rating service");
        }
    }
}
