# -*- coding: utf-8 -*-
# Venipak price list 2026 (EUR, without VAT)

# volumetric weight: cm3 / VOLUME_DIVISOR = kg
VOLUME_DIVISOR = 6000

MAX_WEIGHT_KG = 30

# (up to kg, price inside one country, price between Baltic countries)
BANDS = [
    (0.5, 2.90, 4.10),
    (1, 3.25, 4.50),
    (2, 3.70, 5.15),
    (5, 4.45, 6.30),
    (10, 5.90, 8.35),
    (20, 8.75, 12.10),
    (30, 12.60, 17.45),
]

FUEL_PERCENT = 7.5

COD_FEE = 1.50      # cash on delivery
REMOTE_FEE = 2.00   # islands and the Curonian Spit
