#!/usr/bin/env python3
"""Tracking regression and health check: one repeatable run that a scheduler can call.

    python3 parity/tracking_regression.py                       # build and start both services locally
    python3 parity/tracking_regression.py --no-start \\
        --unified-url https://tracking.example --legacy-url https://venipak.example
    python3 parity/tracking_regression.py --no-start --unified-url ... --no-legacy   # after PHP is retired

Three stages, written to report/tracking-regression/{index.html,summary.json}:
  health   legacy /ws/ping, unified /api/networks lists DHL and VENIPAK, a canary parcel answers in time.
  edge     every case in tracking/edge-cases.json returns what the customer must see, and matches the legacy
           service except for the fields the case allows (VT-212 only).
  corpus   the 500 recorded parcels in tracking/recorded.jsonl match the legacy service, or
           tracking/golden.jsonl (legacy answers saved by --write-golden) when the legacy service is gone.
           Differences must be listed in tracking/accepted-differences.json, as in run_parity.py.

Exit code: 0 pass, 1 regression (a check failed), 2 down (health failed; later stages are skipped).
Standard library only.
"""
import argparse
import html
import http.client
import json
import os
import statistics
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
sys.path.insert(0, str(HERE))
from run_parity import diff, tracking_legacy, tracking_unified, wait_for  # noqa: E402

DATA = HERE / "tracking"
VIEW_FIELDS = ["status", "statusSince", "deliveryAttempts", "returnToSender", "pickupDeadline"]


def request(url, body=None, timeout=10):
    """(HTTP status or None if unreachable, parsed JSON or None, milliseconds, error text)."""
    data = json.dumps(body, ensure_ascii=False).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json"})
    start = time.monotonic()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as response:
            code, raw = response.status, response.read()
    except urllib.error.HTTPError as e:
        code, raw = e.code, e.read()
    except (OSError, ValueError, http.client.HTTPException) as e:
        return None, None, (time.monotonic() - start) * 1000, str(e)
    ms = (time.monotonic() - start) * 1000
    try:
        return code, json.loads(raw), ms, ""
    except ValueError:
        return code, None, ms, "response is not JSON: " + raw[:120].decode(errors="replace")


def readable(convert, body):
    """(converted view, None), or (None, error) when the body lacks the fields convert needs."""
    try:
        return convert(body), None
    except (KeyError, TypeError, ValueError, AttributeError) as e:
        return None, f"response unreadable: {e!r}"


class Run:
    def __init__(self, legacy_url, unified_url, budget_ms):
        self.legacy_url, self.unified_url, self.budget_ms = legacy_url, unified_url, budget_ms
        self.checks = []  # dicts: stage, name, ok, detail
        self.latencies = []

    def check(self, stage, name, ok, detail=""):
        self.checks.append({"stage": stage, "name": name, "ok": bool(ok), "detail": detail})
        return ok

    def unified(self, network, reference, scans):
        url = f"{self.unified_url}/api/tracking/{urllib.parse.quote(network)}/{urllib.parse.quote(reference)}"
        code, body, ms, err = request(url, scans)
        if code is not None:
            self.latencies.append(ms)
        return code, body, ms, err

    def legacy(self, pack_no, scans):
        return request(f"{self.legacy_url}/ws/tracking", {"pack_no": pack_no, "scans": scans})


def health(run, canary):
    stage = "health"
    if run.legacy_url:
        code, body, ms, err = request(f"{run.legacy_url}/ws/ping")
        run.check(stage, "legacy /ws/ping answers", code == 200 and body == {"ok": True},
                  err or f"HTTP {code} {body} in {ms:.0f} ms")
    code, body, ms, err = request(f"{run.unified_url}/api/networks")
    run.check(stage, "unified /api/networks lists DHL and VENIPAK",
              code == 200 and isinstance(body, list) and {"DHL", "VENIPAK"} <= {n for n in body if isinstance(n, str)},
              err or f"HTTP {code} {body} in {ms:.0f} ms")
    code, body, ms, err = run.unified("VENIPAK", canary["pack_no"], canary["scans"])
    run.check(stage, f"canary parcel {canary['pack_no']} tracks", code == 200 and isinstance(body, dict) and "status" in body,
              err or f"HTTP {code}, {body.get('status') if isinstance(body, dict) else body}")
    run.check(stage, f"canary answers within {run.budget_ms} ms", code is not None and ms <= run.budget_ms,
              f"{ms:.0f} ms")


def compare_expect(view, raw, expect):
    """List of 'field: expected X, got Y' for the unified response."""
    problems = [f"{f}: expected {expect[f]!r}, got {view[f]!r}" for f in VIEW_FIELDS
                if f in expect and view[f] != expect[f]]
    if "eventCodes" in expect:
        codes = [e["sourceCode"] for e in raw["events"]]
        if codes != expect["eventCodes"]:
            problems.append(f"eventCodes: expected {expect['eventCodes']}, got {codes}")
    return problems


def edge(run, cases):
    stage = "edge"
    for c in cases:
        name = f"{c['id']}: {c['description']}"
        expect, problems = c["expect"], []
        code, body, ms, err = run.unified(c["network"], c["pack_no"], c["scans"])
        view = None
        if code != expect["http"]:
            problems.append(f"unified HTTP: expected {expect['http']}, got {code} {err or body}")
        elif code == 200:
            try:
                view = tracking_unified(body)
                problems += ["unified " + p for p in compare_expect(view, body, expect)]
            except (KeyError, TypeError, ValueError) as e:
                problems.append(f"unified response unreadable: {e!r}")
        if code is not None and ms > run.budget_ms:
            problems.append(f"unified took {ms:.0f} ms (budget {run.budget_ms} ms)")

        parity = c["parity"]
        if run.legacy_url and parity != "skip":
            allowed = set() if parity == "identical" else set(parity["fields"])
            lcode, lbody, _, lerr = run.legacy(c["pack_no"], c["scans"])
            if lcode != expect["http"]:
                problems.append(f"legacy HTTP: expected {expect['http']}, got {lcode} {lerr or lbody}")
            elif lcode == 200 and view is not None:
                lview, lproblem = readable(tracking_legacy, lbody)
                differing = [] if lproblem else diff(lview, view)
                extra = [d for d in differing if d[0] not in allowed]
                problems += [f"differs from legacy in {f}: legacy {a!r}, unified {b!r}" for f, a, b in extra]
                if lproblem:
                    problems.append("legacy " + lproblem)
                elif allowed and not differing:
                    problems.append("expected a VT-212 difference from legacy, found none "
                                    "(legacy fixed? then set parity to identical)")
        run.check(stage, name, not problems, "; ".join(problems) or "ok")


def corpus(run, records, golden, accepted):
    stage = "corpus"
    identical = explained = 0
    for r in records:
        if run.legacy_url:
            lcode, lbody, _, lerr = run.legacy(r["pack_no"], r["scans"])
            if lcode != 200:
                run.check(stage, r["pack_no"], False, f"legacy HTTP {lcode} {lerr or lbody}")
                continue
            expected, problem = readable(tracking_legacy, lbody)
            if problem:
                run.check(stage, r["pack_no"], False, "legacy " + problem)
                continue
        else:
            expected = golden.get(r["pack_no"])
            if expected is None:
                run.check(stage, r["pack_no"], False, "no golden answer; rerun --write-golden")
                continue
        code, body, _, err = run.unified("VENIPAK", r["pack_no"], r["scans"])
        if code != 200:
            run.check(stage, r["pack_no"], False, f"unified HTTP {code} {err or body}")
            continue
        actual, problem = readable(tracking_unified, body)
        if problem:
            run.check(stage, r["pack_no"], False, "unified " + problem)
            continue
        differing = diff(expected, actual)
        entry = accepted.get(r["pack_no"])
        if not differing:
            identical += 1
        elif entry and all(f in entry["fields"] for f, _, _ in differing):
            explained += 1
        else:
            run.check(stage, r["pack_no"], False,
                      "; ".join(f"{f}: legacy {a!r}, unified {b!r}" for f, a, b in differing))
    run.check(stage, f"{len(records)} recorded parcels match ({identical} identical, {explained} accepted)",
              identical + explained == len(records),
              f"{len(records) - identical - explained} differ without an accepted reason")


def write_golden(legacy_url, records, path):
    lines = []
    for r in records:
        code, body, _, err = request(f"{legacy_url}/ws/tracking", r)
        if code != 200:
            sys.exit(f"legacy service failed for {r['pack_no']}: {code} {err or body}; {path} left unchanged")
        lines.append(json.dumps({"pack_no": r["pack_no"], "view": tracking_legacy(body)}, ensure_ascii=False) + "\n")
    tmp = path.with_suffix(".tmp")
    tmp.write_text("".join(lines), encoding="utf-8")
    os.replace(tmp, path)
    print(f"Wrote {len(records)} legacy answers to {path}")


def git_sha():
    try:
        return subprocess.run(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, capture_output=True,
                              text=True, check=True).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        return os.environ.get("GITHUB_SHA", "")[:7]


def write_report(run, verdict, out):
    lat = sorted(run.latencies)
    summary = {
        "verdict": verdict,
        "generatedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "commit": git_sha(),
        "unifiedUrl": run.unified_url,
        "legacyUrl": run.legacy_url,
        "stages": {},
        "latencyMs": {"requests": len(lat),
                      "p50": round(statistics.median(lat)) if lat else None,
                      "p95": round(lat[int(len(lat) * 0.95) - 1]) if len(lat) >= 20 else None,
                      "max": round(lat[-1]) if lat else None},
        "failures": [c for c in run.checks if not c["ok"]],
    }
    for c in run.checks:
        s = summary["stages"].setdefault(c["stage"], {"passed": 0, "failed": 0})
        s["passed" if c["ok"] else "failed"] += 1
    out.mkdir(parents=True, exist_ok=True)
    (out / "summary.json").write_text(json.dumps(summary, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    e = html.escape
    rows = "".join(f'<tr class="{"ok" if c["ok"] else "bad"}"><td>{e(c["stage"])}</td>'
                   f'<td>{"pass" if c["ok"] else "FAIL"}</td><td>{e(c["name"])}</td><td>{e(c["detail"])}</td></tr>'
                   for c in sorted(run.checks, key=lambda c: c["ok"]) if c["stage"] != "corpus" or not c["ok"]
                   or c["name"][0].isdigit())
    stages = " &middot; ".join(f"{e(k)}: {v['passed']} passed, {v['failed']} failed"
                               for k, v in summary["stages"].items())
    l = summary["latencyMs"]
    page = f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><title>Tracking regression and health check</title>
<style>
body {{ font: 14px/1.5 -apple-system, "Segoe UI", Helvetica, Arial, sans-serif; color: #1f2328; max-width: 1100px; margin: 32px auto; padding: 0 24px; }}
h1 {{ font-size: 22px; margin: 0 0 4px; }} .sub {{ color: #656d76; }} .verdict {{ font-weight: 600; font-size: 18px; }}
.PASS {{ color: #1a7f37; }} .REGRESSION, .DOWN {{ color: #cf222e; }}
table {{ border-collapse: collapse; width: 100%; font-size: 13px; margin-top: 16px; }}
th, td {{ text-align: left; padding: 5px 10px; border-bottom: 1px solid #eaeef2; vertical-align: top; }}
th {{ color: #656d76; }} tr.bad td {{ background: #ffebe9; }} td:last-child {{ font-family: ui-monospace, Menlo, monospace; font-size: 12px; }}
</style></head><body>
<h1>Tracking regression and health check</h1>
<p class="sub">Unified {e(run.unified_url)}; legacy {e(run.legacy_url or "not used (golden answers)")}.
Commit {e(summary["commit"])}. Generated {summary["generatedAt"]}.</p>
<p class="verdict {verdict}">{verdict}</p>
<p>{stages}<br>Latency over {l["requests"]} unified requests: p50 {l["p50"]} ms, p95 {l["p95"]} ms, max {l["max"]} ms.</p>
<table><tr><th>Stage</th><th>Result</th><th>Check</th><th>Detail</th></tr>{rows}</table>
</body></html>
"""
    (out / "index.html").write_text(page, encoding="utf-8")
    return summary


def start_services(legacy_port, unified_port, log_dir, processes):
    """Start both services, adding each to processes as it starts so the caller can stop them on failure."""
    print("Building dhl-tracking-service ...")
    subprocess.run(["./mvnw", "-q", "-B", "-DskipTests", "package"], cwd=ROOT / "dhl-tracking-service", check=True)
    log = open(log_dir / "services.log", "w")
    legacy = subprocess.Popen(["php", "-S", f"127.0.0.1:{legacy_port}", "-t", "public", "public/index.php"],
                              cwd=ROOT / "venipak-tracking", stdout=log, stderr=log)
    processes.append(legacy)
    unified = subprocess.Popen(["java", "-jar", str(ROOT / "dhl-tracking-service/target/dhl-tracking-service.jar"),
                                f"--server.port={unified_port}"], stdout=log, stderr=log)
    processes.append(unified)
    wait_for(f"http://127.0.0.1:{legacy_port}/ws/ping", "venipak-tracking", legacy)
    wait_for(f"http://127.0.0.1:{unified_port}/api/networks", "dhl-tracking-service", unified)


def load_jsonl(path):
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line]


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0],
                                     formatter_class=argparse.RawDescriptionHelpFormatter, epilog=__doc__)
    parser.add_argument("--unified-url", default="http://127.0.0.1:8080")
    parser.add_argument("--legacy-url", default="http://127.0.0.1:8081")
    parser.add_argument("--no-legacy", action="store_true",
                        help="the PHP service is retired: compare the corpus with tracking/golden.jsonl")
    parser.add_argument("--no-start", action="store_true", help="use services that are already running")
    parser.add_argument("--skip-corpus", action="store_true", help="health and edge cases only (fast)")
    parser.add_argument("--latency-budget-ms", type=int, default=2000)
    parser.add_argument("--write-golden", action="store_true",
                        help="save the legacy answers for the recorded parcels to tracking/golden.jsonl and exit")
    parser.add_argument("--out", default=str(HERE / "report" / "tracking-regression"))
    args = parser.parse_args()

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    legacy_url = None if args.no_legacy else args.legacy_url.rstrip("/")
    unified_url = args.unified_url.rstrip("/")
    records = load_jsonl(DATA / "recorded.jsonl")
    cases = json.loads((DATA / "edge-cases.json").read_text(encoding="utf-8"))
    accepted = {k: entry for entry in json.loads((DATA / "accepted-differences.json").read_text())
                for k in entry["records"]}
    golden_path = DATA / "golden.jsonl"

    processes = []
    try:
        if not args.no_start:
            ports = [urllib.parse.urlparse(u).port for u in (args.legacy_url, unified_url)]
            start_services(ports[0], ports[1], out, processes)
        if args.write_golden:
            write_golden(args.legacy_url.rstrip("/"), records, golden_path)
            return
        golden = {g["pack_no"]: g["view"] for g in load_jsonl(golden_path)} if golden_path.exists() else {}

        run = Run(legacy_url, unified_url, args.latency_budget_ms)
        health(run, records[0])
        if any(not c["ok"] for c in run.checks):
            verdict = "DOWN"
        else:
            edge(run, cases)
            if not args.skip_corpus:
                corpus(run, records, golden, accepted)
            verdict = "REGRESSION" if any(not c["ok"] for c in run.checks) else "PASS"
    finally:
        for p in processes:
            p.terminate()

    summary = write_report(run, verdict, out)
    print(f"{verdict}: " + "; ".join(f"{k} {v['passed']} passed, {v['failed']} failed"
                                     for k, v in summary["stages"].items()))
    for f in summary["failures"]:
        print(f"  FAIL [{f['stage']}] {f['name']}\n       {f['detail']}")
    print(f"Report: {out / 'index.html'}")
    sys.exit({"PASS": 0, "REGRESSION": 1, "DOWN": 2}[verdict])


if __name__ == "__main__":
    main()
