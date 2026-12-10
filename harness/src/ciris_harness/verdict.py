"""The `verdict` job: every job's record merged into one, with one of four statuses and no partial credit.

    ciris-harness verdict --merge records/ --out run-record.json --github-output "$GITHUB_OUTPUT"

Four statuses go out (CIRISGrace's gate rules): `pass`, `fail`, `unimplemented`, `error`. The worst wins, in the
order error > fail > unimplemented > pass: an `unimplemented` job is never a pass, and a run with no record at all
is `error` (nothing ran, or nothing said what it did). A record states `verdict`, or the card runner's `ok`.
The merged record is redacted by key as well as by value before it is written (a node's report carries bearer
tokens), and its sha256 is an output, so a caller can name exactly the record it got.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path
from typing import Optional

from ciris_harness import run_record as rr

STATUSES = ("pass", "fail", "unimplemented", "error")
#: worst first
ORDER = ("error", "fail", "unimplemented", "pass")
ARTIFACT = "harness-record"
#: Keys whose values are secrets wherever they appear in an ingested record.
SECRET_KEYS = ("token", "bearer", "password", "api_key", "authorization", "secret")


def status_of(doc: dict) -> tuple[str, str]:
    v = doc.get("verdict")
    if v in STATUSES:
        return v, str(doc.get("failure") or "")
    if v is not None:
        return "error", f"verdict {v!r} is not one of {list(STATUSES)}"
    if "ok" in doc:
        return ("pass", "") if doc["ok"] else ("fail", str(doc.get("failure") or ""))
    return "error", "the record states no verdict"


def worst(statuses) -> str:
    s = set(statuses)
    if not s:
        return "error"
    return next(x for x in ORDER if x in s)


def redact_keys(value):
    if isinstance(value, dict):
        return {k: (rr.REDACTED if any(x in str(k).lower() for x in SECRET_KEYS) and isinstance(v, str) and v
                    else redact_keys(v)) for k, v in value.items()}
    if isinstance(value, list):
        return [redact_keys(x) for x in value]
    return value


def merge(records: Path) -> dict:
    rows, docs = [], {}
    for p in sorted(Path(records).rglob("*.json")):
        try:
            doc = json.loads(p.read_text(encoding="utf-8"))
        except (OSError, ValueError) as e:
            rows.append({"file": p.as_posix(), "verdict": "error", "why": f"unreadable: {e}"})
            continue
        if not isinstance(doc, dict):
            rows.append({"file": p.as_posix(), "verdict": "error", "why": "not a JSON object"})
            continue
        st, why = status_of(doc)
        rel = p.relative_to(records).as_posix()
        rows.append({"file": rel, "command": doc.get("command"), "verdict": st, "why": why})
        docs[rel] = doc
    verdict = worst(r["verdict"] for r in rows)
    comps = next((d.get("components") for d in docs.values() if d.get("components")), None)
    meshes = {k: d["mesh"] for k, d in docs.items() if isinstance(d.get("mesh"), dict)}
    why = "no record was written by any job" if not rows else "; ".join(
        f"{r['file']}: {r['verdict']} ({r['why']})" for r in rows if r["verdict"] != "pass" and r["why"])
    return redact_keys({"verdict": verdict, "why": why, "jobs": rows, "components": comps, "mesh": meshes,
                        "records": docs})


def main(argv: Optional[list] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--merge", required=True, help="the directory of job records")
    ap.add_argument("--out", default="run-record.json")
    ap.add_argument("--github-output", type=Path)
    ap.add_argument("--summary", type=Path)
    args = ap.parse_args(argv)
    doc = merge(Path(args.merge))
    data = (json.dumps(doc, indent=1, sort_keys=True, default=str) + "\n").encode("utf-8")
    Path(args.out).write_bytes(data)
    sha = hashlib.sha256(data).hexdigest()
    if args.github_output:
        with args.github_output.open("a", encoding="utf-8") as fh:
            fh.write(f"verdict={doc['verdict']}\nrecord={ARTIFACT}\nsha={sha}\nknown_red=[]\n")
    line = f"verdict: {doc['verdict']}" + (f" ({doc['why']})" if doc["why"] else "")
    for k, m in doc["mesh"].items():
        line += f"\n- {k}: mesh held {m.get('held_s')} s of a {m.get('cap_s')} s cap"
    if args.summary:
        with args.summary.open("a", encoding="utf-8") as fh:
            fh.write("## harness: verdict\n\n" + line + "\n")
    print(line, file=sys.stderr if doc["verdict"] != "pass" else sys.stdout)
    return 0 if doc["verdict"] == "pass" else 1


if __name__ == "__main__":
    raise SystemExit(main())
