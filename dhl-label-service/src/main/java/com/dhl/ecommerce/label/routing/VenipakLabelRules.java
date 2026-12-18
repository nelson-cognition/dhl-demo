package com.dhl.ecommerce.label.routing;

import com.dhl.ecommerce.label.model.Label;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Venipak's label rules for Lithuania, Latvia and Estonia, migrated from {@code venipak-labels}.
 *
 * <pre>{"pack_no": "V10242E0500493", "postcode": "LT-44280", "country": "LT", "service": "courier"}</pre>
 */
@Component
class VenipakLabelRules implements LabelRules {

    private static final Map<String, String> SERVICE_MARKS = Map.of(
            "courier", "K",
            "locker", "P",
            "express", "X");

    /** Manual sorting table at the Vilnius hub. */
    private static final String MANUAL_DEPOT = "MAN";
    private static final String MANUAL_TOUR = "00";
    private static final int TOURS_PER_DEPOT = 12;

    /** {@code LT-44280} or {@code LT 44280}; the legacy service only knew the dash (VL-33). */
    private static final Pattern COUNTRY_PREFIX = Pattern.compile("^[A-Z]{2}[- ]");
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    @Override
    public String network() {
        return "VENIPAK";
    }

    @Override
    public Label label(String reference, JsonNode request) {
        String packNo = required(request, "pack_no");
        String rawPostcode = required(request, "postcode");
        String country = required(request, "country");
        String service = required(request, "service");
        if (!packNo.equals(reference)) {
            throw new IllegalArgumentException("pack_no does not match " + reference);
        }
        String mark = SERVICE_MARKS.get(service);
        if (mark == null) {
            throw new IllegalArgumentException("unknown service");
        }
        int digits = VenipakDepots.digits(country)
                .orElseThrow(() -> new IllegalArgumentException("unknown country"));

        String postcode = COUNTRY_PREFIX.matcher(rawPostcode).replaceFirst("");
        Optional<String> known = DIGITS.matcher(postcode).matches() && postcode.length() == digits
                ? VenipakDepots.lookup(country, postcode)
                : Optional.empty();
        String depot = known.orElse(MANUAL_DEPOT);
        String tour = known.isPresent() ? tour(postcode) : MANUAL_TOUR;

        return new Label(network(), packNo, packNo + checkDigit(packNo), depot,
                country + "-" + depot + "-" + tour, mark);
    }

    private static String required(JsonNode request, String field) {
        JsonNode value = request.path(field);
        if (!value.isValueNode() || value.isNull() || value.asText().isEmpty()) {
            throw new IllegalArgumentException(field + " is required");
        }
        return value.isNumber() ? numberText(value.decimalValue()) : value.asText();
    }

    /** A whole number reads the same however the JSON writes it: 1050, 1050.0 and 1.05e3 are all "1050". */
    private static String numberText(BigDecimal number) {
        BigDecimal stripped = number.stripTrailingZeros();
        return stripped.scale() <= 0 ? stripped.toBigInteger().toString() : stripped.toPlainString();
    }

    /** One of 12 tours per depot, by the last two digits of the postcode. */
    private static String tour(String postcode) {
        int lastTwo = Integer.parseInt(postcode.substring(postcode.length() - 2));
        return String.format(Locale.ROOT, "%02d", lastTwo % TOURS_PER_DEPOT + 1);
    }

    /** Mod 10 with weights 3 1 3 1 ... from the right; letters are skipped. */
    static int checkDigit(String packNo) {
        int sum = 0;
        boolean weightThree = true;
        for (int i = packNo.length() - 1; i >= 0; i--) {
            char c = packNo.charAt(i);
            if (c < '0' || c > '9') {
                continue;
            }
            sum += (c - '0') * (weightThree ? 3 : 1);
            weightThree = !weightThree;
        }
        return (10 - sum % 10) % 10;
    }
}
