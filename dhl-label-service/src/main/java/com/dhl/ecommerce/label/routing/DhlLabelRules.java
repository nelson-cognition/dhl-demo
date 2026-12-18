package com.dhl.ecommerce.label.routing;

import com.dhl.ecommerce.label.model.Label;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * DHL eCommerce's own label rules for Germany.
 *
 * <pre>{"postalCode": "04109", "country": "DE", "product": "PARCEL"}</pre>
 */
@Component
class DhlLabelRules implements LabelRules {

    /** Depot by the first digit of the postal code. */
    private static final String[] DEPOTS = {"LEJ", "BER", "HAM", "HAJ", "DUS", "CGN", "FRA", "STR", "MUC", "NUE"};

    private static final Map<String, String> PRODUCT_CODES = Map.of(
            "PARCEL", "PAK",
            "EXPRESS", "EXP",
            "PACKSTATION", "PST");

    @Override
    public String network() {
        return "DHL";
    }

    @Override
    public Label label(String reference, JsonNode request) {
        String postalCode = request.path("postalCode").asText();
        if (!postalCode.matches("\\d{5}")) {
            throw new IllegalArgumentException("Invalid German postal code: " + postalCode);
        }
        String product = PRODUCT_CODES.get(request.path("product").asText());
        if (product == null) {
            throw new IllegalArgumentException("Unknown DHL product: " + request.path("product").asText());
        }
        String depot = DEPOTS[postalCode.charAt(0) - '0'];
        // DHL references already end in a check digit
        return new Label(network(), reference, reference, depot, "DE." + postalCode + "." + product, product);
    }
}
