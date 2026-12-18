package com.dhl.ecommerce.rating.tariff;

import com.dhl.ecommerce.rating.model.Quote;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Venipak's 2026 tariff. Dimensions are measured in mm and truncated to whole cm before pricing. */
@Component
class VenipakTariff implements Tariff {

    private static final Set<String> COUNTRIES = Set.of("LT", "LV", "EE");
    private static final int STEP_GRAMS = 500;
    private static final BigDecimal VOLUME_DIVISOR = BigDecimal.valueOf(6000);
    private static final BigDecimal MAX_WEIGHT_GRAMS = BigDecimal.valueOf(30_000);
    private static final BigDecimal FUEL_RATE = new BigDecimal("0.075");
    private static final long COD_FEE_CENTS = 150;
    private static final long REMOTE_FEE_CENTS = 200;

    /** Up to grams, domestic price, Baltic cross-border price (cents). */
    private static final int[][] BANDS = {
            {500, 290, 410},
            {1000, 325, 450},
            {2000, 370, 515},
            {5000, 445, 630},
            {10000, 590, 835},
            {20000, 875, 1210},
            {30000, 1260, 1745},
    };

    @Override
    public String network() {
        return "VENIPAK";
    }

    @Override
    public Quote quote(String reference, JsonNode shipment) {
        for (String field : List.of("shipment_id", "weight_g", "length_mm", "width_mm", "height_mm", "from", "to")) {
            if (!shipment.has(field)) {
                throw new IllegalArgumentException(field + " is required");
            }
        }
        String origin = shipment.path("from").asText();
        String destination = shipment.path("to").asText();
        if (!COUNTRIES.contains(origin) || !COUNTRIES.contains(destination)) {
            throw new IllegalArgumentException("unknown country");
        }

        BigDecimal weight = number(shipment, "weight_g");
        if (weight.signum() <= 0) {
            throw new IllegalArgumentException("weight_g must be positive");
        }
        BigDecimal volumeCm3 = wholeCm(shipment, "length_mm")
                .multiply(wholeCm(shipment, "width_mm"))
                .multiply(wholeCm(shipment, "height_mm"));
        BigDecimal volumetricGrams = volumeCm3.movePointRight(3).divide(VOLUME_DIVISOR, 0, RoundingMode.CEILING);
        BigDecimal grams = weight.max(volumetricGrams);
        if (grams.compareTo(MAX_WEIGHT_GRAMS) > 0) {
            throw new IllegalArgumentException("shipment over 30 kg");
        }
        int billable = grams.divide(BigDecimal.valueOf(STEP_GRAMS), 0, RoundingMode.CEILING).intValueExact()
                * STEP_GRAMS;
        long base = base(billable, origin.equals(destination));
        long fuel = BigDecimal.valueOf(base).multiply(FUEL_RATE).setScale(0, RoundingMode.HALF_UP).longValueExact();
        long extras = (isTruthy(shipment.path("cod")) ? COD_FEE_CENTS : 0)
                + (isTruthy(shipment.path("remote")) ? REMOTE_FEE_CENTS : 0);
        return Quote.of(network(), reference, billable, base, fuel, extras);
    }

    private static int base(int billableGrams, boolean domestic) {
        for (int[] band : BANDS) {
            if (billableGrams <= band[0]) {
                return domestic ? band[1] : band[2];
            }
        }
        throw new IllegalArgumentException("shipment over 30 kg");
    }

    private static BigDecimal wholeCm(JsonNode shipment, String field) {
        return number(shipment, field).movePointLeft(1).setScale(0, RoundingMode.FLOOR);
    }

    private static BigDecimal number(JsonNode shipment, String field) {
        JsonNode value = shipment.path(field);
        if (value.isNumber()) {
            return value.decimalValue();
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? BigDecimal.ONE : BigDecimal.ZERO;
        }
        throw new IllegalArgumentException(field + " must be a number");
    }

    private static boolean isTruthy(JsonNode value) {
        return switch (value.getNodeType()) {
            case BOOLEAN -> value.booleanValue();
            case NUMBER -> value.decimalValue().signum() != 0;
            case STRING -> !value.textValue().isEmpty();
            case ARRAY, OBJECT -> !value.isEmpty();
            default -> false;
        };
    }
}
