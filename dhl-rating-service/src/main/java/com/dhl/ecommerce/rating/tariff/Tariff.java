package com.dhl.ecommerce.rating.tariff;

import com.dhl.ecommerce.rating.model.Quote;
import com.fasterxml.jackson.databind.JsonNode;

/** Prices the shipments of one parcel network from the raw shipment data of that network. */
public interface Tariff {

    /** Network code used in the API path, for example {@code DHL}. */
    String network();

    Quote quote(String reference, JsonNode rawShipment);
}
