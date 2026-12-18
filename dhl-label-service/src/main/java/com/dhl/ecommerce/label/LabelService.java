package com.dhl.ecommerce.label;

import com.dhl.ecommerce.label.model.Label;
import com.dhl.ecommerce.label.routing.LabelRules;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class LabelService {

    private final Map<String, LabelRules> rules;

    LabelService(List<LabelRules> rules) {
        this.rules = rules.stream().collect(Collectors.toMap(LabelRules::network, Function.identity()));
    }

    public Set<String> networks() {
        return new TreeSet<>(rules.keySet());
    }

    public Label label(String network, String reference, JsonNode rawRequest) {
        LabelRules networkRules = rules.get(network.toUpperCase());
        if (networkRules == null) {
            throw new UnsupportedNetworkException(network);
        }
        return networkRules.label(reference, rawRequest);
    }

    public static class UnsupportedNetworkException extends RuntimeException {
        UnsupportedNetworkException(String network) {
            super("Network " + network + " is not supported by the label service");
        }
    }
}
