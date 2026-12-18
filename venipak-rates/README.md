# venipak-rates

Venipak's shipping price web service (Python 3, standard library only).
It turns the measured weight and size of a shipment into the price charged to the sender.

```bash
python3 -m unittest discover -s tests   # tests
python3 server.py 8083                  # run
```

```bash
curl -s -X POST localhost:8083/ws/quote -d '{
  "shipment_id": "VS26000001", "weight_g": 1200,
  "length_mm": 300, "width_mm": 200, "height_mm": 100,
  "from": "LT", "to": "EE", "cod": true, "remote": false}'
```

Price list: [pricelist.py](pricelist.py). Known defects: [KNOWN_ISSUES.md](KNOWN_ISSUES.md).

## Rules

- Volumetric weight is cm³ / 6000. Sizes arrive in mm and are cut to whole cm first.
- The heavier of actual and volumetric weight is charged, in steps of 0.5 kg. Nothing over 30 kg.
- One price inside a country, another between Baltic countries.
- Fuel surcharge is 7.5 % of the base price, rounded half up to the cent.
- Cash on delivery adds 1.50, a remote address (islands, Curonian Spit) adds 2.00.
