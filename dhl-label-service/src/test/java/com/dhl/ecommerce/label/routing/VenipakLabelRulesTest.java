package com.dhl.ecommerce.label.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.dhl.ecommerce.label.model.Label;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class VenipakLabelRulesTest {

    private static final String PACK_NO = "V10242E0500493";
    private final VenipakLabelRules rules = new VenipakLabelRules();
    private final ObjectMapper mapper = new ObjectMapper();

    private ObjectNode request(String country, String postcode, String service) {
        return mapper.createObjectNode().put("pack_no", PACK_NO).put("country", country)
                .put("postcode", postcode).put("service", service);
    }

    @Test
    void keepsVenipakBarcodeAndRoutingFormat() {
        Label label = rules.label(PACK_NO, request("LT", "LT-44280", "courier"));
        assertEquals(new Label("VENIPAK", PACK_NO, "V10242E05004938", "KUN", "LT-KUN-09", "K"), label);
    }

    @ParameterizedTest
    @CsvSource({
        "LT, 01103, LT-VNO-04", "LT, 19999, LT-VNO-04", "LT, 20000, LT-PNV-01",
        "LT, 39999, LT-PNV-04", "LT, 40000, LT-KUN-01", "LT, 75999, LT-KUN-04",
        "LT, 76000, LT-SQQ-01", "LT, 89999, LT-SQQ-04", "LT, 90000, LT-KLJ-01",
        "LV, 0999, LV-MAN-00", "LV, 1050, LV-RIX-03", "LV, 2999, LV-RIX-04",
        "LV, 3000, LV-LPX-01", "LV, 3999, LV-LPX-04", "LV, 4000, LV-RIX-01",
        "LV, 4999, LV-RIX-04", "LV, 5000, LV-DGP-01", "LV, 5999, LV-DGP-04",
        "LV, 6000, LV-MAN-00", "EE, 09999, EE-MAN-00", "EE, 10000, EE-TLL-01",
        "EE, 49999, EE-TLL-04", "EE, 51003, EE-TAY-04", "EE, 69999, EE-TAY-04",
        "EE, 70000, EE-TLL-01", "EE, 79999, EE-TLL-04", "EE, 80000, EE-EPU-01",
        "EE, 96999, EE-EPU-04", "EE, 97000, EE-MAN-00"
    })
    void choosesDepotByCountryAndPrefixAndTourByLastTwoDigits(String country, String postcode, String route) {
        assertEquals(route, rules.label(PACK_NO, request(country, postcode, "courier")).routingCode());
    }

    @ParameterizedTest
    @CsvSource({"LT, 44280, LT-KUN-09", "LV, 1050, LV-RIX-03", "EE, 80011, EE-EPU-12"})
    void spaceAfterPrefixRoutesLikeDash(String country, String postcode, String route) {
        Label dashed = rules.label(PACK_NO, request(country, country + "-" + postcode, "express"));
        assertEquals(route, dashed.routingCode());
        assertEquals(dashed, rules.label(PACK_NO, request(country, country + " " + postcode, "express")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"4428", "442801", "4428A", "lt-44280", "LT  44280", "LT\t44280"})
    void sendsUnrecognizedPostcodesToManualSorting(String postcode) {
        assertEquals("LT-MAN-00", rules.label(PACK_NO, request("LT", postcode, "courier")).routingCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1050", "1050.0", "1.05e3"})
    void acceptsNumericPostcodeLikePerl(String postcode) throws Exception {
        ObjectNode request = request("LV", "1050", "courier");
        request.set("postcode", mapper.readTree(postcode));
        assertEquals("LV-RIX-03", rules.label(PACK_NO, request).routingCode());
    }

    @ParameterizedTest
    @CsvSource({"courier, K", "locker, P", "express, X"})
    void printsVenipakServiceMark(String service, String mark) {
        assertEquals(mark, rules.label(PACK_NO, request("LT", "44280", service)).productCode());
    }

    @ParameterizedTest
    @CsvSource({"V10000E0000000, V10000E00000009", "12, 123", "1A2, 1A23", "ABC, ABC0"})
    void alternatesBarcodeWeightsOnlyAcrossDigits(String packNo, String barcode) {
        ObjectNode request = request("LT", "44280", "courier").put("pack_no", packNo);
        assertEquals(barcode, rules.label(packNo, request).barcode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"pack_no", "postcode", "country", "service"})
    void requiresEachRawField(String field) {
        ObjectNode request = request("LT", "44280", "courier");
        request.remove(field);
        assertEquals(field + " is required",
                assertThrows(IllegalArgumentException.class, () -> rules.label(PACK_NO, request)).getMessage());
    }

    @ParameterizedTest
    @CsvSource({"PL, courier, unknown country", "LT, pallet, unknown service"})
    void rejectsUnknownCountriesAndServices(String country, String service, String message) {
        ObjectNode request = request(country, "44280", service);
        assertEquals(message,
                assertThrows(IllegalArgumentException.class, () -> rules.label(PACK_NO, request)).getMessage());
    }
}
