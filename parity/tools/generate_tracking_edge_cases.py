#!/usr/bin/env python3
"""Generates tracking/edge-cases.json: hand-picked tracking edge cases with the result a customer must see.

Expected values follow venipak-tracking/docs/status-codes.md and docs/ECOM-4127.md, written out by hand
rather than computed, so they do not depend on either service. Rerun after editing a case:

    python3 parity/tools/generate_tracking_edge_cases.py

Each case has:
  expect   what the unified service must return: `http`, plus for 200 responses `status`, `statusSince`,
           `deliveryAttempts`, `returnToSender`, `pickupDeadline` (all UTC) and `eventCodes` (the source
           codes shown, in order). Omitted fields are not checked.
  parity   "identical": the legacy PHP service must show the same; "skip": not a Venipak request, or
           checked against the unified service only; or {"fields": [...], "reason": "VT-212: ..."}: the only
           fields allowed to differ from the legacy service, and why.
"""
import json
from pathlib import Path

VT212 = "VT-212: the legacy service counts every not-at-home scan; the unified service counts scans within " \
        "5 minutes as one delivery attempt (ECOM-4127)."


def s(code, date, terminal="Vilnius", country="LT"):
    return {"status_code": code, "date": date, "terminal": terminal, "country": country}


def ok(status, since, attempts=0, rts=False, deadline=None, codes=None):
    out = {"http": 200, "status": status, "statusSince": since, "deliveryAttempts": attempts,
           "returnToSender": rts, "pickupDeadline": deadline}
    if codes is not None:
        out["eventCodes"] = codes
    return out


CASES = []


def case(id, category, description, scans, expect, parity="identical", network="VENIPAK", pack_no=None):
    CASES.append({"id": id, "category": category, "description": description, "network": network,
                  "pack_no": pack_no or "V10000E%07d" % (900001 + len(CASES)), "scans": scans,
                  "expect": expect, "parity": parity})


# --- scan times: Europe/Vilnius local time, no offset ---------------------------------------------------
case("time-winter-offset", "time", "Winter scan is UTC+2.",
     [s("10", "2026-11-16 09:12:00", "Rīga", "LV")], ok("COLLECTED", "2026-11-16T07:12:00Z", codes=["10"]))
case("time-summer-offset", "time", "Summer scan is UTC+3.",
     [s("10", "2026-07-14 09:12:00", "Tallinn", "EE")], ok("COLLECTED", "2026-07-14T06:12:00Z", codes=["10"]))
case("time-local-midnight-is-previous-utc-day", "time", "01:00 local is 23:00 UTC on the previous day.",
     [s("10", "2026-11-17 01:00:00")], ok("COLLECTED", "2026-11-16T23:00:00Z"))
case("time-dst-spring-gap", "time",
     "03:30 on 2027-03-28 does not exist in Vilnius (clocks jump 03:00 -> 04:00); it is read as 04:30 summer time.",
     [s("10", "2027-03-28 02:30:00"), s("20", "2027-03-28 03:30:00")],
     ok("AT_HUB", "2027-03-28T01:30:00Z", codes=["10", "20"]))
case("time-dst-fall-overlap", "time",
     "03:30 on 2026-10-25 happens twice in Vilnius; the legacy service reads it as winter time (UTC+2).",
     [s("10", "2026-10-25 02:50:00"), s("20", "2026-10-25 03:30:00")],
     ok("AT_HUB", "2026-10-25T01:30:00Z", codes=["10", "20"]))
case("time-year-boundary-out-of-order", "time", "Scans uploaded out of order across New Year are sorted by time.",
     [s("30", "2027-01-01 00:00:30"), s("20", "2026-12-31 23:59:59")],
     ok("IN_TRANSIT", "2026-12-31T22:00:30Z", codes=["20", "30"]))
case("time-hour-24-rolls-over", "time",
     "Legacy accepts hour 24 and rolls over to 00:00 the next day; the unified service must do the same.",
     [s("20", "2026-11-16 24:00:00")], ok("AT_HUB", "2026-11-16T22:00:00Z"))
case("time-feb-30-rolls-over", "time", "Legacy accepts 2026-02-30 as 2026-03-02.",
     [s("20", "2026-02-30 10:00:00")], ok("AT_HUB", "2026-03-02T08:00:00Z"))
case("time-iso-format-rejected", "time", "A date with a T separator is not a Venipak scan date: 400.",
     [s("10", "2026-11-16T10:00:00")], {"http": 400})
case("time-missing-seconds-rejected", "time", "A date without seconds is rejected: 400.",
     [s("10", "2026-11-16 10:00")], {"http": 400})
case("time-missing-date-rejected", "time", "A known scan without a date is rejected: 400.",
     [{"status_code": "10", "terminal": "Vilnius", "country": "LT"}], {"http": 400})

# --- locker hold: 5 days, to 23:59:59 local on the last day ---------------------------------------------
case("locker-hold-basic", "locker", "Placed 2026-11-17: held to 2026-11-22 23:59:59 local.",
     [s("60", "2026-11-17 10:15:00", "Locker Akropolis")],
     ok("AVAILABLE_FOR_PICKUP", "2026-11-17T08:15:00Z", deadline="2026-11-22T21:59:59Z"))
case("locker-hold-after-local-midnight", "locker",
     "Placed 00:30 local (still the previous day in UTC): the 5 days count from the local date.",
     [s("60", "2026-11-18 00:30:00", "Locker Ozas")],
     ok("AVAILABLE_FOR_PICKUP", "2026-11-17T22:30:00Z", deadline="2026-11-23T21:59:59Z"))
case("locker-hold-last-second-of-day", "locker", "Placed at 23:59:59 local: still counts from that day.",
     [s("60", "2026-11-17 23:59:59", "Locker Mega")],
     ok("AVAILABLE_FOR_PICKUP", "2026-11-17T21:59:59Z", deadline="2026-11-22T21:59:59Z"))
case("locker-hold-across-fall-dst", "locker", "Placed in summer time, deadline in winter time.",
     [s("60", "2026-10-22 10:15:00", "Locker Akropolis")],
     ok("AVAILABLE_FOR_PICKUP", "2026-10-22T07:15:00Z", deadline="2026-10-27T21:59:59Z"))
case("locker-hold-across-spring-dst", "locker", "Placed in winter time, deadline in summer time.",
     [s("60", "2027-03-25 12:00:00", "Locker Alfa", "LV")],
     ok("AVAILABLE_FOR_PICKUP", "2027-03-25T10:00:00Z", deadline="2027-03-30T20:59:59Z"))
case("locker-hold-across-new-year", "locker", "Placed 2026-12-29: held to 2027-01-03.",
     [s("60", "2026-12-29 15:00:00", "Locker Ülemiste", "EE")],
     ok("AVAILABLE_FOR_PICKUP", "2026-12-29T13:00:00Z", deadline="2027-01-03T21:59:59Z"))
case("locker-hold-across-leap-day", "locker", "Placed 2028-02-26: Feb 29 counts, held to 2028-03-02.",
     [s("60", "2028-02-26 09:00:00", "Locker Spice", "LV")],
     ok("AVAILABLE_FOR_PICKUP", "2028-02-26T07:00:00Z", deadline="2028-03-02T21:59:59Z"))
case("locker-re-placed", "locker", "A parcel placed in a locker again: the deadline counts from the last placement.",
     [s("60", "2026-11-17 10:00:00", "Locker Mega"), s("60", "2026-11-19 16:00:00", "Locker Ozas")],
     ok("AVAILABLE_FOR_PICKUP", "2026-11-19T14:00:00Z", deadline="2026-11-24T21:59:59Z"))
case("locker-collected", "locker", "Collected from the locker: delivered, no deadline.",
     [s("60", "2026-11-17 10:00:00", "Locker Mega"), s("71", "2026-11-18 18:20:00", "Locker Mega")],
     ok("DELIVERED", "2026-11-18T16:20:00Z", codes=["60", "71"]))
case("locker-expired", "locker", "Not collected from the locker: returning to the sender, no deadline.",
     [s("60", "2026-11-17 10:00:00", "Locker Mega"), s("61", "2026-11-23 07:10:00", "Locker Mega")],
     ok("RETURNING", "2026-11-23T05:10:00Z", rts=True))

# --- delivery attempts: Venipak returns after the 2nd failed delivery ----------------------------------
case("attempt-one-failed", "attempts", "One not-at-home: still in delivery.",
     [s("50", "2026-11-17 08:00:00"), s("51", "2026-11-17 11:30:00")],
     ok("DELIVERY_ATTEMPTED", "2026-11-17T09:30:00Z", attempts=1))
case("attempt-two-failed-days-apart", "attempts", "Two not-at-home scans on different days: return starts.",
     [s("51", "2026-11-17 11:30:00"), s("50", "2026-11-18 08:00:00"), s("51", "2026-11-18 12:10:00")],
     ok("RETURNING", "2026-11-18T10:10:00Z", attempts=2, rts=True))
case("attempt-two-failed-then-returned", "attempts", "Return scans after the 2nd attempt: returned.",
     [s("51", "2026-11-17 11:30:00"), s("51", "2026-11-18 12:10:00"), s("80", "2026-11-19 08:00:00"),
      s("81", "2026-11-20 09:00:00", "Kaunas")],
     ok("RETURNED", "2026-11-20T07:00:00Z", attempts=2, rts=True))
case("attempt-refused", "attempts", "Refused by the recipient: returns at once.",
     [s("50", "2026-11-17 08:00:00"), s("52", "2026-11-17 10:00:00")],
     ok("RETURNING", "2026-11-17T08:00:00Z", attempts=1, rts=True))
case("attempt-wrong-address-not-counted", "attempts", "Address incorrect is not a delivery attempt.",
     [s("53", "2026-11-17 10:00:00")], ok("EXCEPTION", "2026-11-17T08:00:00Z", attempts=0))
case("attempt-delivered-second-try", "attempts", "Delivered after one failed attempt.",
     [s("51", "2026-11-17 11:30:00"), s("50", "2026-11-18 08:00:00"), s("70", "2026-11-18 12:10:00")],
     ok("DELIVERED", "2026-11-18T10:10:00Z", attempts=1))
case("attempt-manual-return-after-one", "attempts", "Return scan after a single attempt: returning, 1 attempt.",
     [s("51", "2026-11-17 11:30:00"), s("80", "2026-11-18 08:00:00")],
     ok("RETURNING", "2026-11-18T06:00:00Z", attempts=1, rts=True))
case("attempt-window-across-dst-overlap", "attempts",
     "02:58 summer time and 03:01 (read as winter time) are 63 minutes apart: two attempts.",
     [s("51", "2026-10-25 02:58:00"), s("51", "2026-10-25 03:01:00")],
     ok("RETURNING", "2026-10-25T01:01:00Z", attempts=2, rts=True))

# --- VT-212: double scans within 5 minutes are one attempt ---------------------------------------------
case("vt212-double-scan-20s", "vt-212", "Courier presses not-at-home twice, 20 s apart: one attempt, no return.",
     [s("50", "2026-11-17 08:00:00"), s("51", "2026-11-17 11:30:00"), s("51", "2026-11-17 11:30:20")],
     ok("DELIVERY_ATTEMPTED", "2026-11-17T09:30:20Z", attempts=1, codes=["50", "51", "51"]),
     parity={"fields": ["status", "deliveryAttempts", "returnToSender"], "reason": VT212})
case("vt212-exactly-5-minutes", "vt-212", "Two scans exactly 5 minutes apart are within the window: one attempt.",
     [s("51", "2026-11-17 11:30:00"), s("51", "2026-11-17 11:35:00")],
     ok("DELIVERY_ATTEMPTED", "2026-11-17T09:35:00Z", attempts=1),
     parity={"fields": ["status", "deliveryAttempts", "returnToSender"], "reason": VT212})
case("vt212-5-minutes-1-second", "vt-212", "5 min 1 s apart is outside the window: two attempts, return.",
     [s("51", "2026-11-17 11:30:00"), s("51", "2026-11-17 11:35:01")],
     ok("RETURNING", "2026-11-17T09:35:01Z", attempts=2, rts=True))
case("vt212-chained-scans", "vt-212",
     "Three scans 4 minutes apart (8 minutes end to end): each is within 5 minutes of the one before, so one "
     "attempt, as the DHL rule counts today.",
     [s("51", "2026-11-17 11:30:00"), s("51", "2026-11-17 11:34:00"), s("51", "2026-11-17 11:38:00")],
     ok("DELIVERY_ATTEMPTED", "2026-11-17T09:38:00Z", attempts=1),
     parity={"fields": ["status", "deliveryAttempts", "returnToSender"], "reason": VT212})
case("vt212-double-scan-then-second-visit", "vt-212", "Double scan, then a real second visit next day: return.",
     [s("51", "2026-11-17 11:30:00"), s("51", "2026-11-17 11:30:20"), s("50", "2026-11-18 08:00:00"),
      s("51", "2026-11-18 12:00:00")],
     ok("RETURNING", "2026-11-18T10:00:00Z", attempts=2, rts=True),
     parity={"fields": ["deliveryAttempts"], "reason": VT212})
case("vt212-not-home-then-refused", "vt-212", "Not-at-home then refused 20 s later: one attempt, returns (refused).",
     [s("51", "2026-11-17 10:00:00"), s("52", "2026-11-17 10:00:20")],
     ok("RETURNING", "2026-11-17T08:00:20Z", attempts=1, rts=True),
     parity={"fields": ["deliveryAttempts"], "reason": VT212})
case("vt212-double-scan-then-delivered", "vt-212", "Double scan, then delivered next day.",
     [s("51", "2026-11-17 11:30:00"), s("51", "2026-11-17 11:30:30"), s("70", "2026-11-18 12:00:00")],
     ok("DELIVERED", "2026-11-18T10:00:00Z", attempts=1),
     parity={"fields": ["deliveryAttempts"], "reason": VT212})

# --- scan history: dedup, filtering, odd input ----------------------------------------------------------
case("history-duplicate-upload", "history", "The same scan uploaded twice is shown once.",
     [s("10", "2026-11-16 13:40:00"), s("20", "2026-11-16 19:05:00"), s("20", "2026-11-16 19:05:00")],
     ok("AT_HUB", "2026-11-16T17:05:00Z", codes=["10", "20"]))
case("history-duplicate-differs-only-in-country", "history",
     "Dedup key is code, date and terminal: a re-upload with another country is still one scan.",
     [s("20", "2026-11-16 19:05:00", "Rīga", "LV"), s("20", "2026-11-16 19:05:00", "Rīga", "LT")],
     ok("AT_HUB", "2026-11-16T17:05:00Z", codes=["20"]))
case("history-same-time-other-terminal", "history", "Same code and time at two terminals: both shown.",
     [s("20", "2026-11-16 19:05:00", "Vilnius"), s("20", "2026-11-16 19:05:00", "Kaunas")],
     ok("AT_HUB", "2026-11-16T17:05:00Z", codes=["20", "20"]))
case("history-same-timestamp-keeps-upload-order", "history",
     "Two different scans with the same time keep upload order; the last uploaded is the status.",
     [s("30", "2026-11-16 20:00:00"), s("20", "2026-11-16 20:00:00")],
     ok("AT_HUB", "2026-11-16T18:00:00Z", codes=["30", "20"]))
case("history-internal-and-unknown-dropped", "history", "Internal note 99, unknown codes and empty codes are hidden.",
     [s("10", "2026-11-16 13:40:00"), s("99", "2026-11-16 14:00:00"), s("47", "2026-11-16 15:00:00"),
      s("", "2026-11-16 16:00:00"), {"date": "2026-11-16 17:00:00", "terminal": "Vilnius"},
      s("20", "2026-11-16 19:05:00")],
     ok("AT_HUB", "2026-11-16T17:05:00Z", codes=["10", "20"]))
case("history-numeric-status-codes", "history",
     "Numeric codes are read as text: 51 and 70 are known; 1 is not \"01\" and is dropped.",
     [s(1, "2026-11-16 09:00:00"), s(51, "2026-11-17 11:30:00"), s(70, "2026-11-18 12:00:00")],
     ok("DELIVERED", "2026-11-18T10:00:00Z", attempts=1, codes=["51", "70"]))
case("history-padded-code-dropped", "history", "A code with spaces is not a known code and is dropped.",
     [s("10", "2026-11-16 13:40:00"), s(" 70", "2026-11-16 18:00:00")],
     ok("COLLECTED", "2026-11-16T11:40:00Z", codes=["10"]))
case("history-missing-terminal-and-country", "history", "Missing or null terminal and country show as empty.",
     [{"status_code": "10", "date": "2026-11-16 13:40:00"},
      {"status_code": "20", "date": "2026-11-16 19:05:00", "terminal": None, "country": None}],
     ok("AT_HUB", "2026-11-16T17:05:00Z", codes=["10", "20"]))
case("history-unicode-terminals", "history", "Baltic terminal names pass through unchanged.",
     [s("20", "2026-11-16 19:05:00", "Klaipėda"), s("30", "2026-11-16 20:00:00", "Liepāja", "LV"),
      s("20", "2026-11-17 06:00:00", "Pärnu", "EE")],
     ok("AT_HUB", "2026-11-17T04:00:00Z", codes=["20", "30", "20"]))
case("history-late-upload-before-delivery", "history",
     "An earlier scan uploaded after the delivery does not change the delivered status.",
     [s("70", "2026-11-18 12:00:00"), s("50", "2026-11-18 08:00:00")],
     ok("DELIVERED", "2026-11-18T10:00:00Z", codes=["50", "70"]))
long_scans = []
for day in range(1, 29):
    for hour, code in ((6, "20"), (20, "30")):
        long_scans.append(s(code, "2026-11-%02d %02d:00:00" % (day, hour), "Kaunas"))
long_scans.append(s("70", "2026-11-29 12:00:00"))
case("history-long", "history", "A parcel with 57 scans over a month (budget: answer within the latency limit).",
     long_scans, ok("DELIVERED", "2026-11-29T10:00:00Z"))

# --- invalid requests -----------------------------------------------------------------------------------
case("invalid-empty-scans", "invalid", "No scans: 400.", [], {"http": 400})
case("invalid-only-hidden-scans", "invalid", "Only internal and unknown scans: nothing to show, 400.",
     [s("99", "2026-11-16 14:00:00"), s("47", "2026-11-16 15:00:00")], {"http": 400})

# --- unified service only -------------------------------------------------------------------------------
case("network-lowercase-path", "network", "The network in the path is case-insensitive.",
     [s("10", "2026-11-16 09:12:00")], ok("COLLECTED", "2026-11-16T07:12:00Z"), parity="skip", network="venipak")
case("network-unknown", "network", "A network without a scan feed: 422.",
     [s("10", "2026-11-16 09:12:00")], {"http": 422}, parity="skip", network="POSTNORD")
case("dhl-two-attempts-no-return", "dhl", "DHL parcels keep their own promise: no return after 2 attempts.",
     [{"eventCode": "NH", "timestamp": "2026-11-17T10:00:00Z", "facility": "Berlin", "country": "DE"},
      {"eventCode": "NH", "timestamp": "2026-11-18T10:00:00Z", "facility": "Berlin", "country": "DE"}],
     ok("DELIVERY_ATTEMPTED", "2026-11-18T10:00:00Z", attempts=2), parity="skip", network="DHL",
     pack_no="JJD000390007882301")
case("dhl-three-attempts-return", "dhl", "DHL parcels return after the 3rd attempt.",
     [{"eventCode": "NH", "timestamp": "2026-11-17T10:00:00Z", "facility": "Berlin", "country": "DE"},
      {"eventCode": "NH", "timestamp": "2026-11-18T10:00:00Z", "facility": "Berlin", "country": "DE"},
      {"eventCode": "NH", "timestamp": "2026-11-19T10:00:00Z", "facility": "Berlin", "country": "DE"}],
     ok("RETURNING", "2026-11-19T10:00:00Z", attempts=3, rts=True), parity="skip", network="DHL",
     pack_no="JJD000390007882302")
case("dhl-locker-7-days-to-the-minute", "dhl", "DHL locker hold is 7 days to the minute.",
     [{"eventCode": "LK", "timestamp": "2026-11-17T10:15:00Z", "facility": "Packstation 101", "country": "DE"}],
     ok("AVAILABLE_FOR_PICKUP", "2026-11-17T10:15:00Z", deadline="2026-11-24T10:15:00Z"), parity="skip",
     network="DHL", pack_no="JJD000390007882303")
case("dhl-duplicate-event-shown-once", "dhl", "An identical DHL event sent twice is shown once.",
     [{"eventCode": "AR", "timestamp": "2026-11-16T17:05:00Z", "facility": "Leipzig", "country": "DE"},
      {"eventCode": "AR", "timestamp": "2026-11-16T17:05:00Z", "facility": "Leipzig", "country": "DE"}],
     ok("AT_HUB", "2026-11-16T17:05:00Z", codes=["AR"]), parity="skip", network="DHL",
     pack_no="JJD000390007882304")
case("dhl-unknown-code-rejected", "dhl", "An unknown DHL event code is rejected: 400.",
     [{"eventCode": "??", "timestamp": "2026-11-16T09:12:00Z"}], {"http": 400}, parity="skip", network="DHL",
     pack_no="JJD000390007882305")

ids = [c["id"] for c in CASES]
assert len(ids) == len(set(ids)), "duplicate case id"
out = Path(__file__).resolve().parent.parent / "tracking" / "edge-cases.json"
out.write_text(json.dumps(CASES, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
print(f"{len(CASES)} edge cases -> {out}")
