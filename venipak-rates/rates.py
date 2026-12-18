# -*- coding: utf-8 -*-
"""Venipak shipping price calculation."""
import math

import pricelist

COUNTRIES = ("LT", "LV", "EE")


def billable_kg(weight_g, length_mm, width_mm, height_mm):
    # the scanner tunnel reports mm, the price list is in whole cm
    volume_cm3 = (length_mm // 10) * (width_mm // 10) * (height_mm // 10)
    volumetric = volume_cm3 / pricelist.VOLUME_DIVISOR
    kg = max(weight_g / 1000, volumetric)
    # charged in steps of half a kilo
    return math.ceil(kg * 2) / 2


def base_price(kg, domestic):
    for up_to, inside, baltic in pricelist.BANDS:
        if kg <= up_to:
            return inside if domestic else baltic
    raise ValueError("shipment over %d kg" % pricelist.MAX_WEIGHT_KG)


def quote(shipment):
    for field in ("shipment_id", "weight_g", "length_mm", "width_mm", "height_mm", "from", "to"):
        if field not in shipment:
            raise ValueError("%s is required" % field)
    if shipment["from"] not in COUNTRIES or shipment["to"] not in COUNTRIES:
        raise ValueError("unknown country")
    if shipment["weight_g"] <= 0:
        raise ValueError("weight_g must be positive")

    kg = billable_kg(shipment["weight_g"], shipment["length_mm"], shipment["width_mm"], shipment["height_mm"])
    base = base_price(kg, shipment["from"] == shipment["to"])
    fuel = round(base * pricelist.FUEL_PERCENT / 100, 2)
    extras = 0
    if shipment.get("cod"):
        extras += pricelist.COD_FEE
    if shipment.get("remote"):
        extras += pricelist.REMOTE_FEE

    return {
        "shipment_id": shipment["shipment_id"],
        "billable_kg": kg,
        "base": "%.2f" % base,
        "fuel": "%.2f" % fuel,
        "extras": "%.2f" % extras,
        "total": "%.2f" % (base + fuel + extras),
        "currency": "EUR",
    }
