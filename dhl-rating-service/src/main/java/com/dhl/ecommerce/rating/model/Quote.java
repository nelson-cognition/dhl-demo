package com.dhl.ecommerce.rating.model;

/**
 * The price charged to the sender of one shipment. Amounts are in cents, without VAT.
 *
 * @param extrasCents surcharges other than fuel, for example cash on delivery
 */
public record Quote(
        String network,
        String reference,
        int billableWeightGrams,
        long baseCents,
        long fuelCents,
        long extrasCents,
        long totalCents,
        String currency) {

    public static Quote of(String network, String reference, int billableWeightGrams,
                           long baseCents, long fuelCents, long extrasCents) {
        return new Quote(network, reference, billableWeightGrams, baseCents, fuelCents, extrasCents,
                baseCents + fuelCents + extrasCents, "EUR");
    }
}
