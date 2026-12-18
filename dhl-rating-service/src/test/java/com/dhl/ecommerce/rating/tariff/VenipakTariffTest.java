package com.dhl.ecommerce.rating.tariff;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.dhl.ecommerce.rating.model.Quote;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class VenipakTariffTest {

    private final VenipakTariff tariff = new VenipakTariff();

    private static ObjectNode shipment(int weightGrams, int length, int width, int height) {
        return new ObjectMapper().createObjectNode()
                .put("shipment_id", "S1").put("weight_g", weightGrams)
                .put("length_mm", length).put("width_mm", width).put("height_mm", height)
                .put("from", "LT").put("to", "LT");
    }

    private static ObjectNode shipment() {
        return shipment(1200, 300, 200, 100);
    }

    @Test
    void chargesInHalfKiloSteps() {
        assertEquals(500, tariff.quote("X", shipment(1, 100, 100, 100)).billableWeightGrams());
        assertEquals(1500, tariff.quote("X", shipment(1200, 300, 200, 100)).billableWeightGrams());
        assertEquals(1500, tariff.quote("X", shipment(1500, 300, 200, 100)).billableWeightGrams());
        assertEquals(2000, tariff.quote("X", shipment(1501, 300, 200, 100)).billableWeightGrams());
    }

    @Test
    void volumetricWeightWinsForBulkyParcels() {
        // 60 x 40 x 40 cm = 96000 cm³ / 6000 = 16 kg
        Quote quote = tariff.quote("X", shipment(2000, 600, 400, 400));
        assertEquals(16000, quote.billableWeightGrams());
        assertEquals(875, quote.baseCents());
    }

    @Test
    void volumetricWeightIsRoundedUpToTheNextHalfKilo() {
        // 31 x 20 x 10 cm = 6200 cm³ / 6000 = 1.03 kg
        assertEquals(1500, tariff.quote("X", shipment(100, 310, 200, 100)).billableWeightGrams());
    }

    @Test
    void dimensionsAreCutToWholeCm() {
        // 609 x 409 x 409 mm is charged as 60 x 40 x 40 cm
        assertEquals(16000, tariff.quote("X", shipment(2000, 609, 409, 409)).billableWeightGrams());
    }

    @Test
    void domesticQuote() {
        // 370 x 7.5 % = 27.75
        assertEquals(new Quote("VENIPAK", "X", 1500, 370, 28, 0, 398, "EUR"), tariff.quote("X", shipment()));
    }

    @Test
    void priceBetweenBalticCountries() {
        Quote quote = tariff.quote("X", shipment().put("to", "EE"));
        assertEquals(515, quote.baseCents());
        assertEquals(554, quote.totalCents());
    }

    @Test
    void priceBandsIncludeTheirUpperWeight() {
        long[][] expected = {{500, 290, 410}, {501, 325, 450}, {1000, 325, 450}, {1001, 370, 515},
                {2000, 370, 515}, {2001, 445, 630}, {5000, 445, 630}, {5001, 590, 835}, {10000, 590, 835},
                {10001, 875, 1210}, {20000, 875, 1210}, {20001, 1260, 1745}, {30000, 1260, 1745}};
        for (long[] e : expected) {
            ObjectNode s = shipment((int) e[0], 100, 100, 100);
            assertEquals(e[1], tariff.quote("X", s).baseCents(), e[0] + " g domestic");
            assertEquals(e[2], tariff.quote("X", s.put("to", "LV")).baseCents(), e[0] + " g Baltic");
        }
    }

    @Test
    void cashOnDeliveryAndRemoteAddress() {
        assertEquals(150, tariff.quote("X", shipment().put("cod", true)).extrasCents());
        assertEquals(200, tariff.quote("X", shipment().put("remote", true)).extrasCents());
        Quote quote = tariff.quote("X", shipment().put("cod", true).put("remote", true));
        assertEquals(350, quote.extrasCents());
        assertEquals(748, quote.totalCents());
    }

    @Test
    void flagsSentAsNumberOrTextCountLikeInTheLegacyService() {
        assertEquals(150, tariff.quote("X", shipment().put("cod", 1)).extrasCents());
        assertEquals(150, tariff.quote("X", shipment().put("cod", "1")).extrasCents());
        assertEquals(200, tariff.quote("X", shipment().put("remote", "yes")).extrasCents());
        assertEquals(0, tariff.quote("X", shipment().put("cod", 0).put("remote", "")).extrasCents());
        assertEquals(0, tariff.quote("X", shipment().putNull("cod").put("remote", false)).extrasCents());
    }

    @Test
    void fuelSurchargeOnHalfACentIsRoundedUp() {
        // VR-87: 1260 x 7.5 % = 94.5, which venipak-rates rounded down to 94
        Quote quote = tariff.quote("X", shipment(25000, 300, 200, 100));
        assertEquals(1260, quote.baseCents());
        assertEquals(95, quote.fuelCents());
        assertEquals(1355, quote.totalCents());
    }

    @Test
    void rejectsShipmentsOver30Kg() {
        assertThrows(IllegalArgumentException.class, () -> tariff.quote("X", shipment(30_001, 300, 200, 100)));
        // 60 x 60 x 51 cm = 183600 cm³ / 6000 = 30.6 kg
        assertThrows(IllegalArgumentException.class, () -> tariff.quote("X", shipment(2000, 600, 600, 510)));
    }

    @Test
    void rejectsUnknownCountry() {
        assertThrows(IllegalArgumentException.class, () -> tariff.quote("X", shipment().put("to", "PL")));
    }

    @Test
    void rejectsMissingFieldAndNonPositiveWeight() {
        ObjectNode missing = shipment();
        missing.remove("height_mm");
        assertThrows(IllegalArgumentException.class, () -> tariff.quote("X", missing));
        assertThrows(IllegalArgumentException.class, () -> tariff.quote("X", shipment(0, 300, 200, 100)));
    }
}
