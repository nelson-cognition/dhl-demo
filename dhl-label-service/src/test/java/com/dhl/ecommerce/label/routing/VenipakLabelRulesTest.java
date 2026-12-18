package com.dhl.ecommerce.label.routing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.dhl.ecommerce.label.model.Label;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class VenipakLabelRulesTest {

    private static final String PACK_NO = "V10242E0500493";

    private final VenipakLabelRules rules = new VenipakLabelRules();

    private static ObjectNode request(String postcode, String country, String service) {
        return new ObjectMapper().createObjectNode()
                .put("pack_no", PACK_NO).put("postcode", postcode).put("country", country).put("service", service);
    }

    private Label label(String postcode, String country) {
        return rules.label(PACK_NO, request(postcode, country, "courier"));
    }

    @Test
    void buildsKaunasCourierLabel() {
        assertEquals(new Label("VENIPAK", PACK_NO, "V10242E05004938", "KUN", "LT-KUN-09", "K"),
                label("LT-44280", "LT"));
    }

    @ParameterizedTest
    @CsvSource({
            "44280, LT, LT-KUN-09",    // no country prefix
            "01103, LT, LT-VNO-04",    // leading zero
            "LV-1050, LV, LV-RIX-03",
            "51003, EE, EE-TAY-04",
            "LT-19999, LT, LT-VNO-04",
            "LT-20000, LT, LT-PNV-01",
            "LT-39911, LT, LT-PNV-12",
            "LT-75000, LT, LT-KUN-01",
            "LT-76000, LT, LT-SQQ-01",
            "LT-90000, LT, LT-KLJ-01",
            "LV-3000, LV, LV-LPX-01",
            "LV-4900, LV, LV-RIX-01",
            "LV-5900, LV, LV-DGP-01",
            "EE-49000, EE, EE-TLL-01",
            "EE-79000, EE, EE-TLL-01",
            "EE-96000, EE, EE-EPU-01",
    })
    void postcodePicksDepotAndTour(String postcode, String country, String route) {
        assertEquals(route, label(postcode, country).routingCode());
    }

    @ParameterizedTest
    @CsvSource({
            "LV-6001, LV",     // outside all depots
            "LV-0950, LV",
            "EE-97000, EE",
            "4428, LT",        // wrong length
            "LT-442800, LT",
            "LV-10500, LV",
            "LT-4428A, LT",    // not digits
            "LT44280, LT",
            "lt-44280, LT",
            "LT--44280, LT",
            "LT  44280, LT",
    })
    void unrecognisedPostcodeGoesToManualSorting(String postcode, String country) {
        Label label = label(postcode, country);
        assertEquals("MAN", label.depot());
        assertEquals(country + "-MAN-00", label.routingCode());
    }

    /** VL-33 is not carried over. */
    @ParameterizedTest
    @CsvSource({
            "LT 44280, LT-44280, LT",
            "LV 1050, LV-1050, LV",
            "EE 51003, EE-51003, EE",
    })
    void postcodeWithSpaceIsRoutedLikeOneWithDash(String withSpace, String withDash, String country) {
        assertEquals(label(withDash, country), label(withSpace, country));
        assertEquals(false, "MAN".equals(label(withSpace, country).depot()));
    }

    @Test
    void tourIsPrintedInAsciiDigitsInAnyLocale() {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.forLanguageTag("ar-SA-u-nu-arab"));
        try {
            assertEquals("LT-KUN-09", label("LT-44280", "LT").routingCode());
        } finally {
            Locale.setDefault(before);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "1050, LV-RIX-03",
            "1050.0, LV-RIX-03",
            "1.05e3, LV-RIX-03",
            "1050.5, LV-MAN-00",
    })
    void postcodeSentAsJsonNumberIsReadAsItsDigits(String json, String route) throws Exception {
        ObjectNode request = request("x", "LV", "courier");
        request.set("postcode", new ObjectMapper().readTree(json));
        assertEquals(route, rules.label(PACK_NO, request).routingCode());
    }

    @Test
    void serviceMarks() {
        assertEquals("K", rules.label(PACK_NO, request("LT-44280", "LT", "courier")).productCode());
        assertEquals("P", rules.label(PACK_NO, request("LT-44280", "LT", "locker")).productCode());
        assertEquals("X", rules.label(PACK_NO, request("LT-44280", "LT", "express")).productCode());
    }

    @Test
    void checkDigitSkipsLetters() {
        assertEquals(8, VenipakLabelRules.checkDigit("V10242E0500493"));
        assertEquals(9, VenipakLabelRules.checkDigit("V10000E0000000"));
        assertEquals(0, VenipakLabelRules.checkDigit("VE"));
    }

    @Test
    void rejectsUnknownServiceAndCountry() {
        assertEquals("unknown service", assertThrows(IllegalArgumentException.class,
                () -> rules.label(PACK_NO, request("LT-44280", "LT", "pallet"))).getMessage());
        assertEquals("unknown country", assertThrows(IllegalArgumentException.class,
                () -> label("44280", "PL")).getMessage());
    }

    @Test
    void rejectsMissingFields() {
        for (String field : new String[] {"pack_no", "postcode", "country", "service"}) {
            ObjectNode missing = request("LT-44280", "LT", "courier");
            missing.remove(field);
            assertEquals(field + " is required", assertThrows(IllegalArgumentException.class,
                    () -> rules.label(PACK_NO, missing)).getMessage());
            ObjectNode empty = request("LT-44280", "LT", "courier").put(field, "");
            assertThrows(IllegalArgumentException.class, () -> rules.label(PACK_NO, empty));
        }
    }

    @Test
    void rejectsPackNoThatDiffersFromThePath() {
        assertThrows(IllegalArgumentException.class,
                () -> rules.label("V10000E0000000", request("LT-44280", "LT", "courier")));
    }
}
