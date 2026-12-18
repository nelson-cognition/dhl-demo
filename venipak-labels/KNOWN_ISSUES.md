# Known issues

## VL-33 Postcode written with a space goes to manual sorting

Some web shops send the postcode with a space instead of a dash (`LV 1050`,
`LT 44280`). The prefix is then not removed, the postcode is not recognised and
the parcel is routed to the manual sorting table in Vilnius, which costs a day.

Open since 2024. The hub re-labels these by hand.
