# Known issues

## VR-87 Fuel surcharge one cent too low

The fuel surcharge is calculated with floating point numbers. When it lands exactly
on half a cent (domestic 20-30 kg: 12.60 x 7.5 % = 0.945) it is rounded down to 0.94
instead of up to 0.95, as the price list terms say.

Open since 2023. Finance corrects the invoices by hand at month end.
