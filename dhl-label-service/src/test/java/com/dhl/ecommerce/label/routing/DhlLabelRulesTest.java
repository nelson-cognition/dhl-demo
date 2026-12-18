package com.dhl.ecommerce.label.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.dhl.ecommerce.label.model.Label;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class DhlLabelRulesTest {

    private final DhlLabelRules rules = new DhlLabelRules();

    private static ObjectNode request(String postalCode, String product) {
        return new ObjectMapper().createObjectNode()
                .put("postalCode", postalCode).put("country", "DE").put("product", product);
    }

    @Test
    void firstDigitPicksTheDepot() {
        assertEquals("LEJ", rules.label("X", request("04109", "PARCEL")).depot());
        assertEquals("MUC", rules.label("X", request("80331", "PARCEL")).depot());
    }

    @Test
    void routingCodeCarriesPostalCodeAndProduct() {
        Label label = rules.label("JJD1", request("53113", "PACKSTATION"));
        assertEquals("DE.53113.PST", label.routingCode());
        assertEquals("PST", label.productCode());
        assertEquals("JJD1", label.barcode());
    }

    @Test
    void rejectsUnknownProduct() {
        assertThrows(IllegalArgumentException.class, () -> rules.label("X", request("04109", "PALLET")));
    }
}
