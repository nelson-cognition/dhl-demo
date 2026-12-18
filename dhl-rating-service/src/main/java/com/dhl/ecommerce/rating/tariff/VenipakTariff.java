package com.dhl.ecommerce.rating.tariff;

import com.dhl.ecommerce.rating.model.Quote;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Venipak's price list 2026, migrated from the retired venipak-rates service (ECOM-4128).
 *
 * <pre>{"shipment_id": "VS26000001", "weight_g": 1200, "length_mm": 300, "width_mm": 200, "height_mm": 100,
 *  "from": "LT", "to": "EE", "cod": true, "remote": false}</pre>
 */
@Component
class VenipakTariff implements Tariff {

    private static final Set<String> COUNTRIES = Set.of("LT", "LV", "EE");
    private static final String[] REQUIRED =
            {"shipment_id", "weight_g", "length_mm", "width_mm", "height_mm", "from", "to"};

    /** Volumetric weight: cm³ / 6000 = kg. */
    private static final long VOLUME_DIVISOR = 6000;
    /** Charged in steps of half a kilo. */
    private static final long STEP_GRAMS = 500;
    private static final int MAX_WEIGHT_KG = 30;
    private static final BigDecimal FUEL_PERCENT = new BigDecimal("7.5");
    private static final long COD_FEE_CENTS = 150;
    /** Islands and the Curonian Spit. */
    private static final long REMOTE_FEE_CENTS = 200;

    /** Up to grams, price inside one country, price between Baltic countries (cents). */
    private static final long[][] BANDS = {
            {500, 290, 410},
            {1_000, 325, 450},
            {2_000, 370, 515},
            {5_000, 445, 630},
            {10_000, 590, 835},
            {20_000, 875, 1210},
            {30_000, 1260, 1745},
    };

    @Override
    public String network() {
        return "VENIPAK";
    }

    @Override
    public Quote quote(String reference, JsonNode s) {
        for (String field : REQUIRED) {
            if (!s.hasNonNull(field)) {
                throw new IllegalArgumentException(field + " is required");
            }
        }
        String from = s.get("from").asText();
        String to = s.get("to").asText();
        if (!COUNTRIES.contains(from) || !COUNTRIES.contains(to)) {
            throw new IllegalArgumentException("unknown country");
        }
        long weight = whole(s, "weight_g");
        if (weight <= 0) {
            throw new IllegalArgumentException("weight_g must be positive");
        }

        int billable = billableGrams(weight, whole(s, "length_mm"), whole(s, "width_mm"), whole(s, "height_mm"));
        long base = base(billable, from.equals(to));
        // Rounded half up to the cent, as the price list terms say (venipak-rates rounded 0.945 down: VR-87).
        long fuel = BigDecimal.valueOf(base).multiply(FUEL_PERCENT)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValueExact();
        long extras = (flag(s, "cod") ? COD_FEE_CENTS : 0) + (flag(s, "remote") ? REMOTE_FEE_CENTS : 0);
        return Quote.of(network(), reference, billable, base, fuel, extras);
    }

    static int billableGrams(long weightGrams, long lengthMm, long widthMm, long heightMm) {
        // the scanner tunnel reports mm, the price list is in whole cm
        long volumeCm3 = Math.floorDiv(lengthMm, 10) * Math.floorDiv(widthMm, 10) * Math.floorDiv(heightMm, 10);
        // cm³ / divisor = kg, so cm³ * 1000 / divisor = g; each rounded up to the next half kilo
        long volumetricSteps = ceilDiv(volumeCm3 * 1000, VOLUME_DIVISOR * STEP_GRAMS);
        long steps = Math.max(ceilDiv(weightGrams, STEP_GRAMS), volumetricSteps);
        if (steps * STEP_GRAMS > MAX_WEIGHT_KG * 1000L) {
            throw new IllegalArgumentException("shipment over " + MAX_WEIGHT_KG + " kg");
        }
        return (int) (steps * STEP_GRAMS);
    }

    /** Venipak clients also send flags as 1 or "1"; anything venipak-rates treated as set counts. */
    private static boolean flag(JsonNode shipment, String field) {
        JsonNode value = shipment.path(field);
        if (value.isBoolean()) {
            return value.booleanValue();
        }
        if (value.isNumber()) {
            return value.decimalValue().signum() != 0;
        }
        if (value.isTextual()) {
            return !value.textValue().isEmpty();
        }
        return value.isContainerNode() && !value.isEmpty();
    }

    private static long ceilDiv(long a, long b) {
        return -Math.floorDiv(-a, b);
    }

    private static long base(int billableGrams, boolean domestic) {
        for (long[] band : BANDS) {
            if (billableGrams <= band[0]) {
                return domestic ? band[1] : band[2];
            }
        }
        throw new IllegalArgumentException("shipment over " + MAX_WEIGHT_KG + " kg");
    }

    private static long whole(JsonNode shipment, String field) {
        JsonNode value = shipment.get(field);
        if (!value.isIntegralNumber() || !value.canConvertToLong()) {
            throw new IllegalArgumentException(field + " must be a whole number");
        }
        return value.asLong();
    }
}
