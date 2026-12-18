#!/usr/bin/env python3
"""Generates the fictional recorded Venipak shipments in rates/recorded.jsonl.

The output is committed; rerun only to change the data set. Fixed seed, so reruns are identical.
"""
import json
import random
from pathlib import Path

rng = random.Random(4128)
COUNTRIES = ["LT"] * 6 + ["LV"] * 3 + ["EE"] * 2
# (weight range g, longest side range mm)
SIZES = [((150, 900), (150, 350))] * 5 + [((900, 4800), (250, 600))] * 4 + [((4800, 19000), (300, 900))] * 2

out = Path(__file__).resolve().parent.parent / "rates" / "recorded.jsonl"
with out.open("w", encoding="utf-8") as f:
    for n in range(500):
        (w_lo, w_hi), (l_lo, l_hi) = rng.choice(SIZES)
        origin = rng.choice(COUNTRIES)
        dest = origin if rng.random() < 0.7 else rng.choice(COUNTRIES)
        length = rng.randint(l_lo, l_hi)
        shipment = {
            "shipment_id": "VS26%06d" % (410000 + n),
            "weight_g": rng.randint(w_lo, w_hi),
            "length_mm": length,
            "width_mm": rng.randint(100, max(101, int(length * 0.8))),
            "height_mm": rng.randint(30, max(31, int(length * 0.5))),
            "from": origin,
            "to": dest,
            "cod": rng.random() < 0.12,
            "remote": rng.random() < 0.04,
        }
        if n in (137, 291, 402, 466):  # heavy domestic pallet-size parcels
            shipment.update(weight_g=rng.randint(21000, 29500), length_mm=rng.randint(600, 800),
                            width_mm=400, height_mm=300, to=origin)
        f.write(json.dumps(shipment) + "\n")
print(f"Wrote {out}")
