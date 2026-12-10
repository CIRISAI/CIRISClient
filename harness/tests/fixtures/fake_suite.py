"""A fake consumer suite for the suite port's tests: writes a report in the format asked, with a planted bearer under
`nodes.<n>.token` (CIRISServer#977's shape) and the same value repeated in a free-text field, and records the
environment it ran with (the identity TTL, the suite's ports) beside the report.

    fake_suite.py --format native --verdict PASS --report R [--fixed] [--known-red] [--sleep S] [--exit N]
                  [--token T] [--server BIN] [--no-report] [--stdout-verdict]
"""

import argparse
import json
import os
import sys
import time
from pathlib import Path


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("target", nargs="?", default="all")
    ap.add_argument("--format", default="native")
    ap.add_argument("--verdict", default="PASS")
    ap.add_argument("--report", required=True)
    ap.add_argument("--token", default="eyJplanted0123456789")
    ap.add_argument("--fixed", action="store_true")
    ap.add_argument("--known-red", action="store_true")
    ap.add_argument("--include-known-red", action="store_true")
    ap.add_argument("--sleep", type=float, default=0)
    ap.add_argument("--exit", type=int, default=None)
    ap.add_argument("--server", default="")
    ap.add_argument("--no-report", action="store_true")
    ap.add_argument("--stdout-verdict", action="store_true")
    a = ap.parse_args()
    rep = Path(a.report)
    rep.parent.mkdir(parents=True, exist_ok=True)
    (rep.parent / "env.json").write_text(json.dumps({
        "ttl": os.environ.get("CIRIS_NODE_IDENTITY_TTL_S"), "lo": os.environ.get("HARNESS_SUITE_PORT_LO"),
        "target": a.target, "server": a.server, "include_known_red": a.include_known_red}), encoding="utf-8")
    print(f"fake suite: target {a.target}; Authorization: Bearer {a.token}", flush=True)
    if a.sleep:
        time.sleep(a.sleep)
    if a.stdout_verdict:
        print("═══ VERDICT " + json.dumps({"verdict": a.verdict, "why": "no 0.6 wheel to fold"}, indent=1))
        return 0
    if a.no_report:
        return a.exit or 0
    if a.format == "native":
        steps = [{"step": "boot:alice", "t": 0.1}]
        if a.verdict == "FAIL":
            steps.append({"step": "chat:NOT", "verdict": "FAIL", "means": "a message did not arrive"})
        if a.fixed:
            steps.append({"step": "roll:call@after-bob", "verdict": "FIXED", "issue": "CIRISServer#925"})
        known = [{"step": "contact:fed_id", "issue": "CIRISServer#920"}] if a.known_red else []
        doc = {"verb": a.target, "verdict": a.verdict, "failures": ["chat:NOT"] if a.verdict == "FAIL" else [],
               "known_red": known, "skipped": [], "steps": steps,
               "values": {"note": f"the owner session was {a.token}"},
               "nodes": {"alice": {"url": "http://127.0.0.1:4601", "token": a.token},
                         "bob": {"url": "http://127.0.0.1:4603", "token": a.token, "password": "hunter2-long"}}}
        if a.verdict == "BROKEN":
            doc["broken"] = {"stage": "claim", "error": "timed out waiting for alice /health"}
        rep.write_text(json.dumps(doc), encoding="utf-8")
    elif a.format == "agent":
        doc = {"results": {"auth::login": {"success": True, "status": "✅ PASS"},
                           "memory::recall": {"success": True, "status": "⏭️ SKIP"},
                           "auth::me": {"success": a.verdict == "PASS", "status": "✅ PASS" if a.verdict == "PASS"
                                        else "❌ FAIL", "error": None}},
               "summary": {}, "config": {"base_url": "x", "api_key": a.token},
               "incidents_gate": {"failed": a.verdict == "CANNOT", "unverifiable": a.verdict == "CANNOT", "lines": []}}
        rep.write_text(json.dumps(doc), encoding="utf-8")
    elif a.format == "junit":
        fail = "<failure message='boom'/>" if a.verdict == "FAIL" else ""
        rep.write_text(f"<testsuite><testcase classname='t' name='one'>{fail}</testcase>"
                       f"<testcase classname='t' name='two'><skipped/></testcase></testsuite>", encoding="utf-8")
    else:
        rep.write_text(json.dumps({"tests": [{"name": "a", "status": a.verdict.lower()}],
                                   "auth": {"Authorization": f"Bearer {a.token}"}}), encoding="utf-8")
    return a.exit if a.exit is not None else {"PASS": 0, "FAIL": 1, "BROKEN": 2}.get(a.verdict, 0)


if __name__ == "__main__":
    sys.exit(main())
