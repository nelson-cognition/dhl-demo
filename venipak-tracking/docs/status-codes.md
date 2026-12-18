# Venipak scan status codes

Scans are stored as recorded by terminals, courier handhelds and lockers.
`date` is local time (`Europe/Vilnius`, the same for LT, LV and EE) with no offset.

| Code | Meaning | Shown to customer | Counts as failed delivery |
|------|---------|-------------------|---------------------------|
| 01 | Shipment registered | yes | |
| 10 | Picked up from sender | yes | |
| 20 | Arrived at terminal | yes | |
| 30 | Left terminal | yes | |
| 50 | Out for delivery | yes | |
| 51 | Recipient not at home | yes | yes |
| 52 | Refused by recipient | yes | yes, parcel returns at once |
| 53 | Address incorrect | yes | no |
| 60 | Placed in locker | yes | |
| 61 | Not collected from locker | yes | |
| 70 | Delivered | yes | |
| 71 | Collected from locker | yes | |
| 80 | Returning to sender | yes | |
| 81 | Returned to sender | yes | |
| 90 | Damaged | yes | |
| 99 | Internal note | no | |

Any other code is ignored.

## Rules

- A parcel returns to the sender after the 2nd failed delivery.
- A locker parcel is held 5 days, until 23:59:59 local time on the last day.
- A scan uploaded twice (same code, date and terminal) is shown once.
