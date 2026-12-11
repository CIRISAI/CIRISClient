"""ONE server version per QA run, from ONE place (CIRISClient#166).

    python3 -m testing.gate.server_version                       # the default
    python3 -m testing.gate.server_version --override v0.5.231   # a dispatch input
    python3 -m testing.gate.server_version --github-output "$GITHUB_OUTPUT"

WHAT A GREEN MATRIX USED TO MEAN. Run 39023854089 — the last all-green five
platform run before this module — drove the Linux and Android legs against
CIRISServer v0.5.228 and the macOS, iOS and Windows legs against v0.5.229,
because a release landed while the Linux leg was already running. Each leg
picked its own node: the Linux leg and build.yml's e2e tried `v$(cat VERSION)`
— the CLIENT's version, which leads the server's by design and so never named
a release — and fell back to "latest"; the macOS and Windows legs took "latest"
outright. "Latest" is a moving target, and three legs reading it at three
different minutes is three servers.

THE ONE PLACE. The version is resolved ONCE, in one job the legs `needs:`,
and every leg reads that job's output: the binary it downloads, the
`ciris-server==` the Android build installs, the `--node-version` on its board
line and in the gallery. The default is the compat pin — the CIRISServer
commit `client/VENDORING.md` §1 records this tree as merged against
(`packaging/check_vendoring.py --merged-ref CIRISServer`) — mapped to the
release tag that points at it. A `workflow_dispatch` input overrides it, for a
run against a named release.

THE PIN IS NOT ALWAYS A RELEASE. §1 may record a branch commit (it does at the
time of writing: `fix/client-copy-0.5.232`, the copy the next server release
carries). No release tag points at such a commit, so there is no binary to
download for it, and the run falls back to the latest release — SAYING SO, as a
`::warning::` on the run, so a green matrix against a fallback is never read as
a green matrix against the pin.

THE iOS SIMULATOR EMBEDS THE AGENT'S PIN. Its app carries CIRISAgent's
`requirements.txt` ciris-server, not the version resolved here; the leg records
both (`--embedded-node-version`) rather than letting the board claim the run's
version for a node it did not run.

Stdlib plus `gh` for the three GitHub reads; `resolve()` takes the reads as
values so the decision is unit-tested without a network.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Optional, Sequence

# THE DECISION IS THE ENGINE'S (ciris_harness.components, lifted from this file for the reusable workflow). What
# stays here is this repo's: where its pin is recorded (VENDORING.md §1), and the command line its workflow calls.
from ciris_harness import components as comp
from ciris_harness.components import (CANDIDATE_RE, INPUT, LATEST_FALLBACK, PIN, TAG_RE,  # noqa: F401
                                      Resolution, ResolveError)

REPO = Path(__file__).resolve().parents[2]
SERVER_REPO = comp.SERVER_REPO
#: Where this repo records the server it pins to, as the messages name it.
PIN_WHERE = "client/VENDORING.md §1"


def resolve(**kw) -> Resolution:
    """components.resolve_server, with this repo's pin named in its messages."""
    kw.setdefault("pin_where", PIN_WHERE)
    return comp.resolve_server(**kw)


# ── the three GitHub reads ──────────────────────────────────────────────────

def gh_tags() -> list[tuple[str, str]]:
    return comp.gh_tags(SERVER_REPO)


def gh_is_release(tag: str) -> bool:
    return comp.gh_is_release(SERVER_REPO, tag)


def gh_latest() -> str:
    return comp.gh_latest(SERVER_REPO)


def pinned() -> tuple[str, str]:
    """(label, sha) from VENDORING.md §1 — the same row `--merged-ref` reads."""
    # By path: the repo's `packaging/` directory is shadowed by the PyPI
    # `packaging` distribution on any interpreter that has pip.
    import importlib.util  # noqa: PLC0415
    spec = importlib.util.spec_from_file_location("check_vendoring", REPO / "packaging" / "check_vendoring.py")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod.merged_ref("CIRISServer")


def main(argv: Optional[Sequence[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--override", default="",
                    help="a release tag from the workflow_dispatch input; empty means the pin")
    ap.add_argument("--github-output", type=Path,
                    help="append version=/pypi=/source=/pin=/pin_label= here ($GITHUB_OUTPUT)")
    ap.add_argument("--json", action="store_true", help="print the resolution as JSON")
    args = ap.parse_args(argv)

    try:
        label, sha = ("", "")
        if not args.override.strip():
            label, sha = pinned()
        r = resolve(pin_sha=sha, pin_label=label, tags=gh_tags() if not args.override.strip() else (),
                    is_release=gh_is_release, latest=gh_latest, override=args.override)
    except ResolveError as e:
        print(f"::error::{e}", file=sys.stderr)
        return 1

    if r.warning:
        # stderr: the version is read from stdout by `$(…)` callers, and the
        # runner reads workflow commands from either stream.
        print(f"::warning::{r.warning}", file=sys.stderr)
    if args.github_output:
        with args.github_output.open("a", encoding="utf-8") as fh:
            for k, v in (("version", r.version), ("pypi", r.pypi), ("source", r.source),
                         ("pin", r.pin_sha), ("pin_label", r.pin_label),
                         ("candidate", "true" if r.candidate else "false")):
                fh.write(f"{k}={v}\n")
    if args.json:
        print(json.dumps({"version": r.version, "pypi": r.pypi, "source": r.source,
                          "pin": r.pin_sha, "pin_label": r.pin_label, "warning": r.warning,
                          "candidate": r.candidate}))
    else:
        print(r.version)
    return 0


if __name__ == "__main__":
    sys.exit(main())
