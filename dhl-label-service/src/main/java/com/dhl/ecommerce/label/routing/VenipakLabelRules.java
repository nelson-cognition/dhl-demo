package com.dhl.ecommerce.label.routing;

import com.dhl.ecommerce.label.model.Label;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
class VenipakLabelRules implements LabelRules {

    private record DepotRange(int first, int last, String depot) {
        boolean contains(int prefix) {
            return first <= prefix && prefix <= last;
        }
    }

    private record PostcodeArea(int digits, List<DepotRange> ranges) {
        String depotFor(String postcode) {
            if (postcode.length() != digits || !DIGITS.matcher(postcode).matches()) {
                return MANUAL_DEPOT;
            }
            int prefix = Integer.parseInt(postcode.substring(0, 2));
            return ranges.stream()
                    .filter(range -> range.contains(prefix))
                    .map(DepotRange::depot)
                    .findFirst()
                    .orElse(MANUAL_DEPOT);
        }
    }

    private static final String MANUAL_DEPOT = "MAN";
    private static final Pattern COUNTRY_PREFIX = Pattern.compile("^[A-Z]{2}[- ]");
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    private static final Map<String, String> SERVICE_MARKS = Map.of(
            "courier", "K", "locker", "P", "express", "X");

    private static final Map<String, PostcodeArea> AREAS = Map.of(
            "LT", new PostcodeArea(5, List.of(
                    new DepotRange(0, 19, "VNO"),
                    new DepotRange(20, 39, "PNV"),
                    new DepotRange(40, 75, "KUN"),
                    new DepotRange(76, 89, "SQQ"),
                    new DepotRange(90, 99, "KLJ"))),
            "LV", new PostcodeArea(4, List.of(
                    new DepotRange(10, 29, "RIX"),
                    new DepotRange(30, 39, "LPX"),
                    new DepotRange(40, 49, "RIX"),
                    new DepotRange(50, 59, "DGP"))),
            "EE", new PostcodeArea(5, List.of(
                    new DepotRange(10, 49, "TLL"),
                    new DepotRange(50, 69, "TAY"),
                    new DepotRange(70, 79, "TLL"),
                    new DepotRange(80, 96, "EPU"))));

    @Override
    public String network() {
        return "VENIPAK";
    }

    @Override
    public Label label(String reference, JsonNode request) {
        String packNo = required(request, "pack_no");
        String postcode = required(request, "postcode");
        String country = required(request, "country");
        String service = required(request, "service");
        String mark = SERVICE_MARKS.get(service);
        if (mark == null) {
            throw new IllegalArgumentException("unknown service");
        }
        PostcodeArea area = AREAS.get(country);
        if (area == null) {
            throw new IllegalArgumentException("unknown country");
        }

        postcode = COUNTRY_PREFIX.matcher(postcode).replaceFirst("");
        String depot = area.depotFor(postcode);
        String tour = MANUAL_DEPOT.equals(depot) ? "00" : tour(postcode);
        return new Label(network(), packNo, packNo + checkDigit(packNo), depot,
                country + "-" + depot + "-" + tour, mark);
    }

    private static String required(JsonNode request, String field) {
        JsonNode value = request.path(field);
        if (!value.isValueNode() || value.isNull() || value.asText().isEmpty()) {
            throw new IllegalArgumentException(field + " is required");
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? "1" : "0";
        }
        if (value.isFloatingPointNumber() && Double.isFinite(value.doubleValue())) {
            return value.decimalValue().stripTrailingZeros().toPlainString();
        }
        return value.asText();
    }

    private static String tour(String postcode) {
        int lastTwo = Integer.parseInt(postcode.substring(postcode.length() - 2));
        return String.format(Locale.ROOT, "%02d", lastTwo % 12 + 1);
    }

    private static int checkDigit(String packNo) {
        int sum = 0;
        int weight = 3;
        for (int i = packNo.length() - 1; i >= 0; i--) {
            char digit = packNo.charAt(i);
            if (digit >= '0' && digit <= '9') {
                sum += (digit - '0') * weight;
                weight = 4 - weight;
            }
        }
        return (10 - sum % 10) % 10;
    }
}
