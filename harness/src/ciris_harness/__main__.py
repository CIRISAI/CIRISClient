"""`ciris-harness` (and `python -m ciris_harness`): one entry for the engine's commands.

    ciris-harness plan new_id --mode node                      # the card runner (first_run): plan, run, dial, ...
    ciris-harness resolve --github-output "$GITHUB_OUTPUT"     # the reusable workflow's `resolve` job
    ciris-harness components server=pin agent=none             # components to exact identities
    ciris-harness mesh --kind platform --leg '{...}'           # a mesh-holding job's body, under the run's deadline
    ciris-harness teardown --work "$RUNNER_TEMP/harness"       # sign out, stop process groups, delete homes
    ciris-harness platform run --leg '{"platform": "ios"}'     # one platform leg through the host's bring-up (H11)
    ciris-harness retry-on-fetch -- ./gradlew assemble         # a build retried only when it failed to fetch
    ciris-harness verdict --merge records/ --github-output "$GITHUB_OUTPUT"
    ciris-harness --version

Anything that is not one of the tools below is the card runner's command line (`first_run.main`).
"""

from __future__ import annotations

import importlib
import sys

from ciris_harness import __version__

#: tool name -> the engine module whose main() it runs
TOOLS = {"resolve": "resolve", "components": "components", "mesh": "mesh", "teardown": "teardown",
         "verdict": "verdict", "platform": "platform_leg", "retry-on-fetch": "fetch_retry", "install": "install"}


def main(argv: list[str] | None = None) -> int:
    argv = list(sys.argv[1:] if argv is None else argv)
    if argv and argv[0] in ("-V", "--version"):
        print(f"ciris-harness {__version__}")
        return 0
    if argv and argv[0] in TOOLS:
        return importlib.import_module(f"ciris_harness.{TOOLS[argv[0]]}").main(argv[1:])
    return importlib.import_module("ciris_harness.first_run").main(argv)


if __name__ == "__main__":
    raise SystemExit(main())
