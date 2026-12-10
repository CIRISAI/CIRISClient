#!/usr/bin/env python3
"""`.github/workflows/harness.yml` is a generated copy of `harness/.github/workflows/harness.yml`, byte for byte.

    python3 packaging/check_harness_copy.py            # exit 1 on drift, naming the first line that differs
    python3 packaging/check_harness_copy.py --write    # regenerate the copy from the source

WHY THERE IS A COPY. CIRISClient is the reusable harness workflow's first caller
(.github/workflows/harness-five-platform.yml). CIRISHarness does not exist as a repository yet, so the workflow's
source lives in this tree under harness/, and GitHub runs a reusable workflow only from a repository's
`.github/workflows/`: `uses: ./harness/.github/workflows/harness.yml` is refused. So the caller uses
`./.github/workflows/harness.yml`, and this check keeps that file identical to the source. A hand edit of the copy
is drift, and so is an edit of the source that was not regenerated: either one would run a workflow nobody reviewed
as the harness's.

WHEN TO DELETE IT: when CIRISHarness is public. Then the caller uses CIRISAI/CIRISHarness/.github/workflows/harness.yml
@<tag>, and the copy, this check and testing/test_harness_caller.py's copy tests are deleted in the same commit.

Standard library only, like the other checks under packaging/ that run before anything is installed.
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "harness" / ".github" / "workflows" / "harness.yml"
COPY = ROOT / ".github" / "workflows" / "harness.yml"


def _rel(p: Path) -> str:
    return str(p.relative_to(ROOT)) if ROOT in p.parents else str(p)


def drift(source: Path = SOURCE, copy: Path = COPY) -> str:
    """"" when the copy is the source byte for byte; else a sentence naming the first difference."""
    if not source.is_file():
        return f"the source {source} does not exist"
    if not copy.is_file():
        return f"the copy {copy} does not exist; run: python3 packaging/check_harness_copy.py --write"
    a, b = source.read_bytes(), copy.read_bytes()
    if a == b:
        return ""
    la, lb = a.decode("utf-8", "replace").splitlines(), b.decode("utf-8", "replace").splitlines()
    for i in range(max(len(la), len(lb))):
        x = la[i] if i < len(la) else "<end of file>"
        y = lb[i] if i < len(lb) else "<end of file>"
        if x != y:
            return (f"{_rel(copy)} differs from {_rel(source)} at line {i + 1}:\n  source: {x[:160]}\n"
                    f"  copy:   {y[:160]}\n"
                    "Edit harness/.github/workflows/harness.yml only, then run: "
                    "python3 packaging/check_harness_copy.py --write")
    return "the copy differs from the source in its line endings or final newline"


def main(argv: list | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--write", action="store_true", help="regenerate the copy from the source")
    args = ap.parse_args(argv)
    if args.write:
        COPY.write_bytes(SOURCE.read_bytes())
        print(f"wrote {COPY.relative_to(ROOT)} from {SOURCE.relative_to(ROOT)}")
        return 0
    why = drift()
    if why:
        print(f"FAIL {why}", file=sys.stderr)
        return 1
    print(f"ok: {COPY.relative_to(ROOT)} is {SOURCE.relative_to(ROOT)}, byte for byte")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
