#!/usr/bin/env python3
"""Generates the fictional recorded Venipak label requests in labels/recorded.jsonl.

The output is committed; rerun only to change the data set. Fixed seed, so reruns are identical.
"""
import json
import random
from pathlib import Path

rng = random.Random(4129)
# (country, first two digits from, to, number of digits)
AREAS = ([("LT", 1, 14, 5)] * 5 + [("LT", 20, 99, 5)] * 6 + [("LV", 10, 59, 4)] * 5 + [("EE", 10, 96, 5)] * 4)
SERVICES = ["courier"] * 6 + ["locker"] * 3 + ["express"]

out = Path(__file__).resolve().parent.parent / "labels" / "recorded.jsonl"
with out.open("w", encoding="utf-8") as f:
    for n in range(500):
        country, lo, hi, digits = rng.choice(AREAS)
        postcode = "%02d" % rng.randint(lo, hi) + "".join(rng.choice("0123456789") for _ in range(digits - 2))
        style = rng.random()
        if n in (58, 203, 344, 419, 481):   # web shops that write the postcode with a space
            postcode = f"{country} {postcode}"
        elif n in (97, 260):                # typed one digit short
            postcode = postcode[:-1]
        elif style < 0.55:
            postcode = f"{country}-{postcode}"
        request = {"pack_no": "V%05dE%07d" % (rng.randint(10000, 10999), 700000 + n), "postcode": postcode,
                   "country": country, "service": rng.choice(SERVICES)}
        f.write(json.dumps(request) + "\n")
print(f"Wrote {out}")
