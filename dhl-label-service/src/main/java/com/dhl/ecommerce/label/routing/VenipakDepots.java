package com.dhl.ecommerce.label.routing;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Venipak's sorting depots by postcode, as in {@code venipak-labels/lib/Venipak/Depots.pm}. */
final class VenipakDepots {

    /** Depot for postcodes whose first two digits are within {@code from} and {@code to}. */
    private record Range(int from, int to, String depot) {
    }

    private static final Map<String, List<Range>> RANGES = Map.of(
            "LT", List.of(
                    new Range(0, 19, "VNO"),    // Vilnius
                    new Range(20, 39, "PNV"),   // Panevezys
                    new Range(40, 75, "KUN"),   // Kaunas
                    new Range(76, 89, "SQQ"),   // Siauliai
                    new Range(90, 99, "KLJ")),  // Klaipeda
            "LV", List.of(
                    new Range(10, 29, "RIX"),   // Riga
                    new Range(30, 39, "LPX"),   // Liepaja
                    new Range(40, 49, "RIX"),
                    new Range(50, 59, "DGP")),  // Daugavpils
            "EE", List.of(
                    new Range(10, 49, "TLL"),   // Tallinn
                    new Range(50, 69, "TAY"),   // Tartu
                    new Range(70, 79, "TLL"),
                    new Range(80, 96, "EPU"))); // Parnu

    private static final Map<String, Integer> DIGITS = Map.of("LT", 5, "LV", 4, "EE", 5);

    private VenipakDepots() {
    }

    /** Postcode length of a country, empty if Venipak does not serve it. */
    static Optional<Integer> digits(String country) {
        return Optional.ofNullable(DIGITS.get(country));
    }

    /** Depot of a postcode that consists of digits only, empty if no depot covers it. */
    static Optional<String> lookup(String country, String postcode) {
        int prefix = Integer.parseInt(postcode.substring(0, 2));
        return RANGES.getOrDefault(country, List.of()).stream()
                .filter(r -> prefix >= r.from() && prefix <= r.to())
                .map(Range::depot)
                .findFirst();
    }
}
