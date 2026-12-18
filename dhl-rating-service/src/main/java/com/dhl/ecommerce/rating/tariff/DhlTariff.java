package com.dhl.ecommerce.rating.tariff;

import com.dhl.ecommerce.rating.model.Quote;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * DHL eCommerce's own tariff.
 *
 * <pre>{"weightGrams": 1200, "lengthMm": 300, "widthMm": 200, "heightMm": 100,
 *  "originCountry": "DE", "destinationCountry": "DE", "cashOnDelivery": false}</pre>
 */
@Component
class DhlTariff implements Tariff {

    /** Volumetric weight: cm³ / 5000 = kg. */
    private static final long VOLUME_DIVISOR = 5000;
    private static final int MAX_WEIGHT_GRAMS = 31_500;
    private static final BigDecimal FUEL_PERCENT = new BigDecimal("6.5");
    private static final long COD_FEE_CENTS = 200;

    /** Up to kg, domestic price, cross-border price (cents). */
    private static final long[][] BANDS = {
            {1, 349, 599},
            {2, 399, 679},
            {5, 549, 899},
            {10, 749, 1299},
            {20, 1149, 1899},
            {32, 1649, 2599},
    };

    @Override
    public String network() {
        return "DHL";
    }

    @Override
    public Quote quote(String reference, JsonNode s) {
        int weight = required(s, "weightGrams");
        long volumeMm3 = (long) required(s, "lengthMm") * required(s, "widthMm") * required(s, "heightMm");
        // mm³ / 1000 = cm³; cm³ / divisor = kg; kg * 1000 = g
        long volumetricGrams = volumeMm3 / VOLUME_DIVISOR;
        long grams = Math.max(weight, volumetricGrams);
        if (grams > MAX_WEIGHT_GRAMS) {
            throw new IllegalArgumentException("Shipment over 31.5 kg");
        }
        // charged per started kilo
        int billable = (int) ((grams + 999) / 1000 * 1000);
        boolean domestic = s.path("originCountry").asText().equals(s.path("destinationCountry").asText());

        long base = base(billable, domestic);
        long fuel = BigDecimal.valueOf(base).multiply(FUEL_PERCENT)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValueExact();
        long extras = s.path("cashOnDelivery").asBoolean(false) ? COD_FEE_CENTS : 0;
        return Quote.of(network(), reference, billable, base, fuel, extras);
    }

    private static long base(int billableGrams, boolean domestic) {
        for (long[] band : BANDS) {
            if (billableGrams <= band[0] * 1000) {
                return domestic ? band[1] : band[2];
            }
        }
        throw new IllegalArgumentException("Shipment over 31.5 kg");
    }

    private static int required(JsonNode shipment, String field) {
        JsonNode value = shipment.path(field);
        if (!value.isInt() || value.asInt() <= 0) {
            throw new IllegalArgumentException(field + " must be a positive whole number");
        }
        return value.asInt();
    }
}
