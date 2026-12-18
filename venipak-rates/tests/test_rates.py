# -*- coding: utf-8 -*-
# python3 -m unittest discover -s tests
import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

import rates


def shipment(**changes):
    s = {"shipment_id": "S1", "weight_g": 1200, "length_mm": 300, "width_mm": 200, "height_mm": 100,
         "from": "LT", "to": "LT"}
    s.update(changes)
    return s


class BillableWeight(unittest.TestCase):
    def test_actual_weight_in_half_kilo_steps(self):
        self.assertEqual(1.5, rates.billable_kg(1200, 300, 200, 100))
        self.assertEqual(1.5, rates.billable_kg(1500, 300, 200, 100))
        self.assertEqual(2.0, rates.billable_kg(1501, 300, 200, 100))

    def test_volumetric_weight_wins_for_bulky_parcels(self):
        # 60 x 40 x 40 cm = 96000 cm3 / 6000 = 16 kg
        self.assertEqual(16.0, rates.billable_kg(2000, 600, 400, 400))

    def test_dimensions_are_cut_to_whole_cm(self):
        # 609 x 409 x 409 mm is charged as 60 x 40 x 40 cm
        self.assertEqual(16.0, rates.billable_kg(2000, 609, 409, 409))


class Quote(unittest.TestCase):
    def test_domestic(self):
        q = rates.quote(shipment())
        self.assertEqual({"shipment_id": "S1", "billable_kg": 1.5, "base": "3.70", "fuel": "0.28",
                          "extras": "0.00", "total": "3.98", "currency": "EUR"}, q)

    def test_between_baltic_countries(self):
        q = rates.quote(shipment(to="EE"))
        self.assertEqual("5.15", q["base"])
        self.assertEqual("5.54", q["total"])

    def test_cod_and_remote(self):
        q = rates.quote(shipment(cod=True, remote=True))
        self.assertEqual("3.50", q["extras"])
        self.assertEqual("7.48", q["total"])

    def test_over_30_kg_is_rejected(self):
        with self.assertRaises(ValueError):
            rates.quote(shipment(weight_g=30001))

    def test_unknown_country_is_rejected(self):
        with self.assertRaises(ValueError):
            rates.quote(shipment(to="PL"))


if __name__ == "__main__":
    unittest.main()
