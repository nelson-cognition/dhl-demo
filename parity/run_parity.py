#!/usr/bin/env python3
"""Replays recorded Venipak requests through a legacy Venipak service and the DHL service
that replaces it, compares what a customer would see, and writes report/<service>/index.html.

    python3 parity/run_parity.py tracking
    python3 parity/run_parity.py rates
    python3 parity/run_parity.py labels

Exit code is 0 only when every record is identical or covered by <service>/accepted-differences.json.
Standard library only.
"""
import argparse
import html
import json
import subprocess
import sys
import time
import urllib.error
import urllib.request
from collections import OrderedDict
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
STATUS = json.loads((HERE / "tracking" / "status-mapping.json").read_text())


def call(url, body=None):
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request, timeout=10) as response:
            return response.status, json.loads(response.read())
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read())
        except ValueError:
            return e.code, {}


def wait_for(url, name, process):
    for _ in range(120):
        if process.poll() is not None:
            sys.exit(f"{name} exited during startup")
        try:
            urllib.request.urlopen(url, timeout=1)
            return
        except OSError:
            time.sleep(0.5)
    sys.exit(f"{name} did not start at {url}")


def utc(value):
    if value is None:
        return None
    return datetime.fromisoformat(value.replace("Z", "+00:00")).astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def tracking_legacy(r):
    """The legacy response in the unified service's terms."""
    return OrderedDict(
        status=STATUS[r["state"]],
        statusSince=utc(r["state_since"]),
        deliveryAttempts=r["attempts"],
        returnToSender=r["return_to_sender"],
        pickupDeadline=utc(r["pickup_until"]),
        events=[OrderedDict(status=STATUS[h["code"]], occurredAt=utc(h["time"]), location=h["terminal"],
                            countryCode=h["country"], sourceCode=h["code"]) for h in r["history"]])


def tracking_unified(r):
    return OrderedDict(
        status=r["status"],
        statusSince=utc(r["statusSince"]),
        deliveryAttempts=r["deliveryAttempts"],
        returnToSender=r["returnToSender"],
        pickupDeadline=utc(r["pickupDeadline"]),
        events=[OrderedDict(status=e["status"], occurredAt=utc(e["occurredAt"]), location=e["location"],
                            countryCode=e["countryCode"], sourceCode=e["sourceCode"]) for e in r["events"]])


def cents(amount):
    euros, _, fraction = amount.partition(".")
    return int(euros) * 100 + int(fraction)


def rates_legacy(r):
    return OrderedDict(
        billableWeightGrams=round(r["billable_kg"] * 1000),
        baseCents=cents(r["base"]),
        fuelCents=cents(r["fuel"]),
        extrasCents=cents(r["extras"]),
        totalCents=cents(r["total"]),
        currency=r["currency"])


def labels_legacy(r):
    return OrderedDict(barcode=r["barcode"], depot=r["depot"], routingCode=r["route"], productCode=r["service_mark"])


def same_fields(fields):
    return lambda r: OrderedDict((f, r[f]) for f in fields)


SERVICES = {
    "tracking": dict(
        noun="parcels", id="pack_no", compared="status, status time, delivery attempts, return to sender, "
                                               "pickup deadline and every event",
        legacy=dict(dir="venipak-tracking", language="PHP", port=8081, path="/ws/tracking",
                    start=lambda port: ["php", "-S", f"127.0.0.1:{port}", "-t", "public", "public/index.php"]),
        unified=dict(dir="dhl-tracking-service", port=8080,
                     path=lambda r: f"/api/tracking/VENIPAK/{r['pack_no']}", body=lambda r: r["scans"]),
        legacy_view=tracking_legacy, unified_view=tracking_unified),
    "rates": dict(
        noun="shipments", id="shipment_id", compared="billable weight, base price, fuel surcharge, extras, "
                                                     "total and currency",
        legacy=dict(dir="venipak-rates", language="Python", port=8083, path="/ws/quote",
                    start=lambda port: ["python3", "server.py", str(port)]),
        unified=dict(dir="dhl-rating-service", port=8082,
                     path=lambda r: f"/api/quotes/VENIPAK/{r['shipment_id']}", body=lambda r: r),
        legacy_view=rates_legacy,
        unified_view=same_fields(["billableWeightGrams", "baseCents", "fuelCents", "extrasCents", "totalCents",
                                  "currency"])),
    "labels": dict(
        noun="labels", id="pack_no", compared="barcode, depot, routing code and product code",
        legacy=dict(dir="venipak-labels", language="Perl", port=8085, path="/ws/label",
                    start=lambda port: ["perl", "bin/server.pl", str(port)]),
        unified=dict(dir="dhl-label-service", port=8084,
                     path=lambda r: f"/api/labels/VENIPAK/{r['pack_no']}", body=lambda r: r),
        legacy_view=labels_legacy,
        unified_view=same_fields(["barcode", "depot", "routingCode", "productCode"])),
}


def diff(legacy, unified):
    """List of (field, legacy value, unified value)."""
    out = [(f, legacy[f], unified[f]) for f in legacy if f != "events" and legacy[f] != unified[f]]
    le, ue = legacy.get("events", []), unified.get("events", [])
    if len(le) != len(ue):
        out.append(("events.count", len(le), len(ue)))
    else:
        for i, (a, b) in enumerate(zip(le, ue)):
            for f in a:
                if a[f] != b[f]:
                    out.append((f"events.{f}", f"#{i + 1} {a[f]}", f"#{i + 1} {b[f]}"))
    return out


def replay(service, records, legacy_url, unified_url):
    results = []
    for record in records:
        key = record[service["id"]]
        code, body = call(legacy_url + service["legacy"]["path"], record)
        if code != 200:
            sys.exit(f"legacy service failed for {key}: {code} {body}")
        legacy = service["legacy_view"](body)
        code, body = call(unified_url + service["unified"]["path"](record), service["unified"]["body"](record))
        if code != 200:
            message = body.get("message") or body.get("error") or "no message"
            results.append((key, legacy, None, [("unified service error", "", f"HTTP {code}: {message}")]))
        else:
            unified = service["unified_view"](body)
            results.append((key, legacy, unified, diff(legacy, unified)))
    return results


def is_accepted(result, accepted):
    """A record's differences are accepted only if every differing field is covered by its entry."""
    pack_no, _, _, diffs = result
    entry = accepted.get(pack_no)
    return entry is not None and all(field in entry["fields"] for field, _, _ in diffs)


def write_report(name, service, results, accepted, path):
    noun, legacy, unified = service["noun"], service["legacy"], service["unified"]
    legacy_title = f"Legacy (Venipak {legacy['language']})"
    total = len(results)
    differing = [r for r in results if r[3]]
    explained = [r for r in differing if is_accepted(r, accepted)]
    unexplained = [r for r in differing if not is_accepted(r, accepted)]
    identical = total - len(differing)
    e = lambda v: html.escape("" if v is None else json.dumps(v) if isinstance(v, bool) else str(v))

    groups = OrderedDict()
    for pack_no, _, _, diffs in unexplained:
        key = ", ".join(sorted({d[0] for d in diffs}))
        groups.setdefault(key, []).append((pack_no, diffs))

    rows = []
    for key, items in sorted(groups.items(), key=lambda kv: -len(kv[1])):
        rows.append(f'<h3>{e(key)} <span class="n">{len(items)} {noun}</span></h3>')
        rows.append(f"<table><tr><th>Record</th><th>Field</th><th>{legacy_title}</th>"
                    "<th>Unified (DHL Java)</th></tr>")
        for pack_no, diffs in items[:5]:
            for i, (field, a, b) in enumerate(diffs):
                rows.append(f"<tr><td>{e(pack_no) if i == 0 else ''}</td><td>{e(field)}</td>"
                            f"<td>{e(a)}</td><td>{e(b)}</td></tr>")
        rows.append("</table>")
        if len(items) > 5:
            rows.append(f'<p class="more">and {len(items) - 5} more</p>')

    accepted_rows = []
    for pack_no, _, _, diffs in explained:
        entry = accepted[pack_no]
        for i, (field, a, b) in enumerate(diffs):
            accepted_rows.append(
                f"<tr><td>{e(pack_no) if i == 0 else ''}</td><td>{e(field)}</td><td>{e(a)}</td><td>{e(b)}</td>"
                f"<td>{e(entry['id'] + ': ' + entry['reason']) if i == 0 else ''}</td></tr>")

    verdict = "PASS" if not unexplained else "FAIL"
    page = f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><title>Venipak {name} parity report</title>
<style>
body {{ font: 14px/1.5 -apple-system, "Segoe UI", Helvetica, Arial, sans-serif; color: #1f2328; max-width: 1040px; margin: 32px auto; padding: 0 24px; }}
h1 {{ font-size: 22px; margin: 0 0 4px; }} h2 {{ font-size: 16px; margin: 32px 0 8px; border-bottom: 1px solid #d0d7de; padding-bottom: 6px; }}
h3 {{ font-size: 14px; margin: 20px 0 6px; }} .n, .sub, .more {{ color: #656d76; font-weight: normal; }}
.summary {{ display: flex; gap: 40px; margin: 20px 0; }} .summary div {{ font-size: 13px; color: #656d76; }}
.summary b {{ display: block; font-size: 28px; color: #1f2328; font-weight: 600; }}
.verdict {{ font-weight: 600; }} .PASS {{ color: #1a7f37; }} .FAIL {{ color: #cf222e; }}
table {{ border-collapse: collapse; width: 100%; font-size: 13px; }} th, td {{ text-align: left; padding: 5px 10px; border-bottom: 1px solid #eaeef2; vertical-align: top; }}
th {{ color: #656d76; font-weight: 600; }} td {{ font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; }}
</style></head><body>
<h1>Venipak {name} parity report</h1>
<p class="sub">{total} recorded {noun} replayed through {legacy['dir']} ({legacy['language']}) and {unified['dir']} (Java).
Compared: {service['compared']}.
Generated {datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")}.</p>
<p class="verdict {verdict}">{verdict}</p>
<div class="summary">
<div><b>{total}</b>{noun} replayed</div>
<div><b>{identical}</b>identical</div>
<div><b>{len(explained)}</b>differ, accepted</div>
<div><b>{len(unexplained)}</b>differ, unexplained</div>
</div>
<h2>Unexplained differences</h2>
{''.join(rows) if rows else '<p class="sub">None.</p>'}
<h2>Accepted differences</h2>
{f'<table><tr><th>Record</th><th>Field</th><th>{legacy_title}</th><th>Unified (DHL Java)</th><th>Reason</th></tr>' + ''.join(accepted_rows) + '</table>' if accepted_rows else '<p class="sub">None.</p>'}
</body></html>
"""
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(page, encoding="utf-8")
    summary = {"total": total, "identical": identical, "accepted": len(explained), "unexplained": len(unexplained)}
    (path.parent / "summary.json").write_text(json.dumps(summary, indent=2) + "\n")
    return summary


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("service", choices=sorted(SERVICES))
    parser.add_argument("--recorded", help="default: <service>/recorded.jsonl")
    parser.add_argument("--legacy-port", type=int)
    parser.add_argument("--unified-port", type=int)
    parser.add_argument("--no-start", action="store_true", help="use services that are already running")
    args = parser.parse_args()

    service = SERVICES[args.service]
    legacy, unified = service["legacy"], service["unified"]
    legacy_port = args.legacy_port or legacy["port"]
    unified_port = args.unified_port or unified["port"]
    legacy_url = f"http://127.0.0.1:{legacy_port}"
    unified_url = f"http://127.0.0.1:{unified_port}"
    recorded = Path(args.recorded or HERE / args.service / "recorded.jsonl")
    records = [json.loads(line) for line in recorded.read_text(encoding="utf-8").splitlines() if line]
    if not records:
        sys.exit(f"No recorded {service['noun']} in {recorded}")
    accepted = {}
    for entry in json.loads((HERE / args.service / "accepted-differences.json").read_text()):
        for key in entry["records"]:
            accepted[key] = entry

    report = HERE / "report" / args.service / "index.html"
    report.parent.mkdir(parents=True, exist_ok=True)
    processes = []
    try:
        if not args.no_start:
            jar = ROOT / unified["dir"] / "target" / f"{unified['dir']}.jar"
            print(f"Building {unified['dir']} ...")
            subprocess.run(["./mvnw", "-q", "-B", "-DskipTests", "package"], cwd=ROOT / unified["dir"], check=True)
            log = open(report.parent / "services.log", "w")
            processes.append(subprocess.Popen(legacy["start"](legacy_port), cwd=ROOT / legacy["dir"],
                                              stdout=log, stderr=log))
            processes.append(subprocess.Popen(
                ["java", "-jar", str(jar), f"--server.port={unified_port}"], stdout=log, stderr=log))
            wait_for(f"{legacy_url}/ws/ping", legacy["dir"], processes[0])
            wait_for(f"{unified_url}/api/networks", unified["dir"], processes[1])
        print(f"Replaying {len(records)} {service['noun']} ...")
        results = replay(service, records, legacy_url, unified_url)
    finally:
        for process in processes:
            process.terminate()

    summary = write_report(args.service, service, results, accepted, report)
    print(f"{summary['identical']} identical, {summary['accepted']} accepted differences, "
          f"{summary['unexplained']} unexplained differences")
    print(f"Report: {report}")
    sys.exit(1 if summary["unexplained"] else 0)


if __name__ == "__main__":
    main()
