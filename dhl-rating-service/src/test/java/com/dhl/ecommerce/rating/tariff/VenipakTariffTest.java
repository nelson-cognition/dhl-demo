package com.dhl.ecommerce.rating.tariff;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.dhl.ecommerce.rating.model.Quote;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class VenipakTariffTest {

    private final VenipakTariff tariff = new VenipakTariff();

    private static ObjectNode shipment(int weightGrams, int length, int width, int height) {
        return new ObjectMapper().createObjectNode()
                .put("shipment_id", "S1").put("weight_g", weightGrams)
                .put("length_mm", length).put("width_mm", width).put("height_mm", height)
                .put("from", "LT").put("to", "LT");
    }

    @Test
    void chargesPerStartedHalfKilo() {
        assertEquals(1500, tariff.quote("S1", shipment(1200, 300, 200, 100)).billableWeightGrams());
        assertEquals(1500, tariff.quote("S1", shipment(1500, 300, 200, 100)).billableWeightGrams());
        assertEquals(2000, tariff.quote("S1", shipment(1501, 300, 200, 100)).billableWeightGrams());
    }

    @Test
    void usesWholeCentimetresBeforeCalculatingVolumetricWeight() {
        assertEquals(16000, tariff.quote("S1", shipment(2000, 609, 409, 409)).billableWeightGrams());
        assertEquals(16500, tariff.quote("S1", shipment(2000, 610, 409, 409)).billableWeightGrams());
    }

    @ParameterizedTest
    @CsvSource({
            "500,   290,  410",
            "1000,  325,  450",
            "2000,  370,  515",
            "5000,  445,  630",
            "10000, 590,  835",
            "20000, 875,  1210",
            "30000, 1260, 1745",
    })
    void usesDomesticAndBalticPrices(int grams, int domestic, int baltic) {
        assertEquals(domestic, tariff.quote("S1", shipment(grams, 100, 100, 100)).baseCents());
        assertEquals(baltic, tariff.quote("S1", shipment(grams, 100, 100, 100).put("to", "LV")).baseCents());
    }

    @Test
    void roundsFuelHalfUpInsteadOfRepeatingVr87() {
        Quote quote = tariff.quote("S1", shipment(20_001, 300, 200, 100));
        assertEquals(1260, quote.baseCents());
        assertEquals(95, quote.fuelCents());
        assertEquals(1355, quote.totalCents());
    }

    @Test
    void addsCashOnDeliveryAndRemoteFees() {
        ObjectNode shipment = shipment(1200, 300, 200, 100);
        assertEquals(0, tariff.quote("S1", shipment).extrasCents());
        assertEquals(200, tariff.quote("S1", shipment.put("remote", true)).extrasCents());
        Quote quote = tariff.quote("S1", shipment.put("cod", true));
        assertEquals(350, quote.extrasCents());
        assertEquals(748, quote.totalCents());
    }

    @Test
    void acceptsLegacyTruthValuesForOptionalFlags() {
        ObjectNode shipment = shipment(1200, 300, 200, 100).put("cod", 1).put("remote", "");
        assertEquals(150, tariff.quote("S1", shipment).extrasCents());
    }

    @Test
    void rejectsActualOrVolumetricWeightAboveThirtyKilos() {
        assertThrows(IllegalArgumentException.class, () -> tariff.quote("S1", shipment(30001, 300, 200, 100)));
        assertThrows(IllegalArgumentException.class, () -> tariff.quote("S1", shipment(1200, 610, 600, 500)));
    }

    @Test
    void rejectsUnknownCountriesAndNonPositiveWeight() {
        assertThrows(IllegalArgumentException.class, () -> tariff.quote("S1", shipment(1200, 300, 200, 100)
                .put("to", "PL")));
        assertThrows(IllegalArgumentException.class, () -> tariff.quote("S1", shipment(0, 300, 200, 100)));
    }
}
