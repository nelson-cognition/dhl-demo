# venipak-labels

Venipak's label web service (Perl 5, core modules only).
It turns a parcel's address into what is printed on the label: barcode, sorting depot and delivery tour.

```bash
prove -l t                 # tests
perl bin/server.pl 8085    # run
```

```bash
curl -s -X POST localhost:8085/ws/label -d '{
  "pack_no": "V10242E0500493", "postcode": "LT-44280", "country": "LT", "service": "courier"}'
```

Depot table: [lib/Venipak/Depots.pm](lib/Venipak/Depots.pm). Known defects: [KNOWN_ISSUES.md](KNOWN_ISSUES.md).

## Rules

- Postcodes may carry a country prefix (`LT-44280`). Lithuania and Estonia have 5 digits, Latvia 4.
- The first two digits pick the sorting depot. The last two digits pick one of 12 tours per depot.
- A postcode that matches no depot goes to the manual sorting table (`MAN`, tour `00`).
- The barcode is the pack number plus a check digit (mod 10, weights 3 and 1 from the right, letters skipped).
- Service mark: `K` courier, `P` locker, `X` express.
