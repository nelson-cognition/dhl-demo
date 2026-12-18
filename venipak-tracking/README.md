# venipak-tracking

Venipak's parcel tracking web service (PHP 8, no framework, no dependencies).
It turns the raw scans of a parcel into the state shown to customers.

```bash
php tests/run.php                              # tests
php -S 127.0.0.1:8081 -t public public/index.php   # run
```

```bash
curl -s -X POST localhost:8081/ws/tracking -d '{
  "pack_no": "V10054E0519340",
  "scans": [
    {"status_code": "10", "date": "2026-11-16 13:40:00", "terminal": "Vilnius", "country": "LT"},
    {"status_code": "70", "date": "2026-11-17 11:52:00", "terminal": "Kaunas", "country": "LT"}
  ]}'
```

Status codes and rules: [docs/status-codes.md](docs/status-codes.md). Known defects: [KNOWN_ISSUES.md](KNOWN_ISSUES.md).
