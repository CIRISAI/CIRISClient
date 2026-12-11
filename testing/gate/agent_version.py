"""ONE agent version per with-AI QA run, from ONE place (CIRISClient#166's rule, for the brain).

    python3 -m testing.gate.agent_version                          # the latest CIRISAgent release
    python3 -m testing.gate.agent_version --override 2.16.2        # a dispatch input
    python3 -m testing.gate.agent_version --github-output "$GITHUB_OUTPUT" --json

WHY A SECOND RESOLVER. The release gate for a client is "an enhanced
five-platform run that uses the LATEST agent". `pip install ciris-agent` with no
pin would let every with-AI leg read PyPI at its own minute — the same moving
target `server_version.py` exists to stop for the node (run 39023854089: two
servers in one green matrix). So the version is decided once, in the `server`
job, and every with-AI leg installs exactly `ciris-agent==<pypi>`.

WHAT "LATEST" MEANS. CIRISAgent's latest GitHub release (`v2.16.2-stable`) —
not PyPI's newest upload, which can be a build the agent has not released — and
it must EXIST on PyPI under the release's version (`2.16.2`), or there is
nothing to install and the run fails here, in seconds, rather than on three
runners after their builds.

THE AGENT BRINGS ITS OWN NODE. `ciris-agent` depends on an exact
`ciris-server==` (2.16.2 → 0.5.229) and folds that node into its own process —
it binds :4243 itself, so a with-AI leg starts no standalone node. That pin is
read from the release's PyPI metadata and printed on the board beside the run's
server version, exactly as the iOS leg prints the node it embeds: neither is
claimed for the other.

Stdlib plus `gh` for the one GitHub read; `resolve()` takes the reads as values
so the decision is unit-tested without a network.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Optional, Sequence

# THE DECISION IS THE ENGINE'S (ciris_harness.components, lifted from this file for the reusable workflow). What
# stays here is the command line this repo's workflow calls, with its output names.
from ciris_harness import components as comp
from ciris_harness.components import AgentResolution, ResolveError, server_pin  # noqa: F401

AGENT_REPO = comp.AGENT_REPO
PYPI_NAME = comp.AGENT_PYPI
VERSION_RE = comp.AGENT_VERSION_RE
SERVER_PIN_RE = comp.SERVER_PIN_RE
INPUT, LATEST = comp.AGENT_INPUT, comp.AGENT_LATEST
pypi_version = comp.agent_pypi_version
resolve = comp.resolve_agent


# ── the two reads ───────────────────────────────────────────────────────────

def gh_latest() -> str:
    return comp.gh_latest(AGENT_REPO)


def pypi_info(version: str) -> Optional[dict]:
    doc = comp.pypi_release(PYPI_NAME, version)
    return None if doc is None else (doc.get("info") or {})


def main(argv: Optional[Sequence[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--override", default="",
                    help="the workflow_dispatch `agent_version` input; empty means the latest release")
    ap.add_argument("--github-output", type=Path,
                    help="append agent_tag=/agent_pypi=/agent_server=/agent_source= here ($GITHUB_OUTPUT)")
    ap.add_argument("--json", action="store_true")
    args = ap.parse_args(argv)
    try:
        r = resolve(override=args.override, latest=gh_latest, pypi_meta=pypi_info)
    except ResolveError as e:
        print(f"::error::{e}", file=sys.stderr)
        return 1
    if args.github_output:
        with args.github_output.open("a", encoding="utf-8") as fh:
            for k, v in (("agent_tag", r.tag), ("agent_pypi", r.pypi),
                         ("agent_server", r.server), ("agent_source", r.source)):
                fh.write(f"{k}={v}\n")
    if args.json:
        print(json.dumps({"tag": r.tag, "pypi": r.pypi, "server": r.server, "source": r.source}))
    else:
        print(r.pypi)
    return 0


if __name__ == "__main__":
    sys.exit(main())
