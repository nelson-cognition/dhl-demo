#!/usr/bin/env python3
"""Replays recorded Venipak parcels through the legacy PHP service and the unified
DHL service, compares what a customer would see, and writes report/index.html.

    python3 parity/run_parity.py

Exit code is 0 only when every parcel is identical or covered by accepted-differences.json.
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
STATUS = json.loads((HERE / "status-mapping.json").read_text())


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


def legacy_view(r):
    """The legacy response in the unified service's terms."""
    return OrderedDict(
        status=STATUS[r["state"]],
        statusSince=utc(r["state_since"]),
        deliveryAttempts=r["attempts"],
        returnToSender=r["return_to_sender"],
        pickupDeadline=utc(r["pickup_until"]),
        events=[OrderedDict(status=STATUS[h["code"]], occurredAt=utc(h["time"]), location=h["terminal"],
                            countryCode=h["country"], sourceCode=h["code"]) for h in r["history"]])


def unified_view(r):
    return OrderedDict(
        status=r["status"],
        statusSince=utc(r["statusSince"]),
        deliveryAttempts=r["deliveryAttempts"],
        returnToSender=r["returnToSender"],
        pickupDeadline=utc(r["pickupDeadline"]),
        events=[OrderedDict(status=e["status"], occurredAt=utc(e["occurredAt"]), location=e["location"],
                            countryCode=e["countryCode"], sourceCode=e["sourceCode"]) for e in r["events"]])


def diff(legacy, unified):
    """List of (field, legacy value, unified value)."""
    out = [(f, legacy[f], unified[f]) for f in legacy if f != "events" and legacy[f] != unified[f]]
    le, ue = legacy["events"], unified["events"]
    if len(le) != len(ue):
        out.append(("events.count", len(le), len(ue)))
    else:
        for i, (a, b) in enumerate(zip(le, ue)):
            for f in a:
                if a[f] != b[f]:
                    out.append((f"events.{f}", f"#{i + 1} {a[f]}", f"#{i + 1} {b[f]}"))
    return out


def replay(parcels, legacy_url, unified_url):
    results = []
    for parcel in parcels:
        pack_no = parcel["pack_no"]
        code, body = call(f"{legacy_url}/ws/tracking", parcel)
        if code != 200:
            sys.exit(f"legacy service failed for {pack_no}: {code} {body}")
        legacy = legacy_view(body)
        code, body = call(f"{unified_url}/api/tracking/VENIPAK/{pack_no}", parcel["scans"])
        if code != 200:
            message = body.get("message") or body.get("error") or "no message"
            results.append((pack_no, legacy, None, [("unified service error", "", f"HTTP {code}: {message}")]))
        else:
            unified = unified_view(body)
            results.append((pack_no, legacy, unified, diff(legacy, unified)))
    return results


def is_accepted(result, accepted):
    """A parcel's differences are accepted only if every differing field is covered by its entry."""
    pack_no, _, _, diffs = result
    entry = accepted.get(pack_no)
    return entry is not None and all(field in entry["fields"] for field, _, _ in diffs)


def write_report(results, accepted, path):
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
        rows.append(f'<h3>{e(key)} <span class="n">{len(items)} parcels</span></h3>')
        rows.append("<table><tr><th>Parcel</th><th>Field</th><th>Legacy (Venipak PHP)</th>"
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
<html lang="en"><head><meta charset="utf-8"><title>Venipak tracking parity report</title>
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
<h1>Venipak tracking parity report</h1>
<p class="sub">{total} recorded parcels replayed through venipak-tracking (PHP) and dhl-tracking-service (Java).
Compared: status, status time, delivery attempts, return to sender, pickup deadline and every event.
Generated {datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")}.</p>
<p class="verdict {verdict}">{verdict}</p>
<div class="summary">
<div><b>{total}</b>parcels replayed</div>
<div><b>{identical}</b>identical</div>
<div><b>{len(explained)}</b>differ, accepted</div>
<div><b>{len(unexplained)}</b>differ, unexplained</div>
</div>
<h2>Unexplained differences</h2>
{''.join(rows) if rows else '<p class="sub">None.</p>'}
<h2>Accepted differences</h2>
{'<table><tr><th>Parcel</th><th>Field</th><th>Legacy (Venipak PHP)</th><th>Unified (DHL Java)</th><th>Reason</th></tr>' + ''.join(accepted_rows) + '</table>' if accepted_rows else '<p class="sub">None.</p>'}
</body></html>
"""
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(page, encoding="utf-8")
    summary = {"total": total, "identical": identical, "accepted": len(explained), "unexplained": len(unexplained)}
    (path.parent / "summary.json").write_text(json.dumps(summary, indent=2) + "\n")
    return summary


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--recorded", default=str(HERE / "recorded" / "venipak-parcels.jsonl"))
    parser.add_argument("--legacy-port", type=int, default=8081)
    parser.add_argument("--unified-port", type=int, default=8080)
    parser.add_argument("--no-start", action="store_true", help="use services that are already running")
    args = parser.parse_args()

    legacy_url = f"http://127.0.0.1:{args.legacy_port}"
    unified_url = f"http://127.0.0.1:{args.unified_port}"
    parcels = [json.loads(line) for line in Path(args.recorded).read_text(encoding="utf-8").splitlines() if line]
    if not parcels:
        sys.exit(f"No recorded parcels in {args.recorded}")
    accepted = {}
    for entry in json.loads((HERE / "accepted-differences.json").read_text()):
        for pack_no in entry["parcels"]:
            accepted[pack_no] = entry

    processes = []
    try:
        if not args.no_start:
            jar = ROOT / "dhl-tracking-service" / "target" / "dhl-tracking-service.jar"
            print("Building dhl-tracking-service ...")
            subprocess.run(["./mvnw", "-q", "-B", "-DskipTests", "package"],
                           cwd=ROOT / "dhl-tracking-service", check=True)
            log = open(HERE / "report" / "services.log", "w") if (HERE / "report").exists() else subprocess.DEVNULL
            processes.append(subprocess.Popen(
                ["php", "-S", f"127.0.0.1:{args.legacy_port}", "-t", "public", "public/index.php"],
                cwd=ROOT / "venipak-tracking", stdout=log, stderr=log))
            processes.append(subprocess.Popen(
                ["java", "-jar", str(jar), f"--server.port={args.unified_port}"], stdout=log, stderr=log))
            wait_for(f"{legacy_url}/ws/ping", "venipak-tracking", processes[0])
            wait_for(f"{unified_url}/api/networks", "dhl-tracking-service", processes[1])
        print(f"Replaying {len(parcels)} parcels ...")
        results = replay(parcels, legacy_url, unified_url)
    finally:
        for process in processes:
            process.terminate()

    report = HERE / "report" / "index.html"
    summary = write_report(results, accepted, report)
    print(f"{summary['identical']} identical, {summary['accepted']} accepted differences, "
          f"{summary['unexplained']} unexplained differences")
    print(f"Report: {report}")
    sys.exit(1 if summary["unexplained"] else 0)


if __name__ == "__main__":
    main()
