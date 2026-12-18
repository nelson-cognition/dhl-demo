package com.dhl.ecommerce.rating.tariff;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.dhl.ecommerce.rating.model.Quote;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class DhlTariffTest {

    private final DhlTariff tariff = new DhlTariff();

    private static ObjectNode shipment(int weightGrams, int length, int width, int height) {
        return new ObjectMapper().createObjectNode()
                .put("weightGrams", weightGrams).put("lengthMm", length).put("widthMm", width).put("heightMm", height)
                .put("originCountry", "DE").put("destinationCountry", "DE");
    }

    @Test
    void chargesPerStartedKilo() {
        assertEquals(1000, tariff.quote("X", shipment(1000, 200, 100, 100)).billableWeightGrams());
        assertEquals(2000, tariff.quote("X", shipment(1001, 200, 100, 100)).billableWeightGrams());
    }

    @Test
    void volumetricWeightWinsForBulkyParcels() {
        // 60 x 40 x 40 cm = 96000 cm³ / 5000 = 19.2 kg
        Quote quote = tariff.quote("X", shipment(2000, 600, 400, 400));
        assertEquals(20000, quote.billableWeightGrams());
        assertEquals(1149, quote.baseCents());
    }

    @Test
    void crossBorderPriceAndFuelRoundedHalfUp() {
        // 899 x 6.5 % = 58.435
        Quote quote = tariff.quote("X", shipment(4200, 300, 200, 100).put("destinationCountry", "NL"));
        assertEquals(899, quote.baseCents());
        assertEquals(58, quote.fuelCents());
        assertEquals(957, quote.totalCents());
    }

    @Test
    void rejectsShipmentsOverTheWeightLimit() {
        assertThrows(IllegalArgumentException.class, () -> tariff.quote("X", shipment(31_501, 300, 200, 100)));
    }
}
