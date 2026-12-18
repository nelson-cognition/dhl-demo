package com.dhl.ecommerce.label.routing;

import com.dhl.ecommerce.label.model.Label;
import com.fasterxml.jackson.databind.JsonNode;

/** Builds the labels of one parcel network from the raw label request of that network. */
public interface LabelRules {

    /** Network code used in the API path, for example {@code DHL}. */
    String network();

    Label label(String reference, JsonNode rawRequest);
}
