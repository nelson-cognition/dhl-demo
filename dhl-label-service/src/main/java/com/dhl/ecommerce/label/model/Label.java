package com.dhl.ecommerce.label.model;

/**
 * What is printed on the label of one parcel.
 *
 * @param depot       sorting depot the parcel is sent to
 * @param routingCode printed routing line; its format belongs to the network
 */
public record Label(
        String network,
        String reference,
        String barcode,
        String depot,
        String routingCode,
        String productCode) {
}
