"""Run a build command, and run it again ONLY when it failed to fetch something.

    ciris-harness retry-on-fetch -- ./gradlew :desktopApp:packageUberJarForCurrentOS --console=plain
    ciris-harness retry-on-fetch --cwd client --attempts 3 -- ./gradlew assembleDebug

Lifted from CIRISClient's packaging/gradle_retry.sh, which exists because five-platform run 48599190684 lost its
Linux and Android leg in 25 seconds: the Chaquopy plugin "was not found in any of the following sources" (Google, the
plugin portal, Maven Central). That is a repository not answering, not a missing plugin. The rule it keeps:

  * a COMPILE ERROR IS NEVER RETRIED. Only output that names a fetch failure (FETCH_PATTERNS) is, at most
    `attempts - 1` times more, with a growing pause (20 s, 40 s);
  * every retry is SAID OUT LOUD (`::warning::` with the line that matched), so a flaky repository stays visible
    instead of being absorbed;
  * the command's own exit code is the result: the last attempt's, unchanged.

Nothing here knows Gradle: the patterns are the ones a JVM build tool, pip or a download prints when the network
fails, and a consumer adds its own with `--pattern`. The command is an argv, never a shell line, so nothing a caller
passes is interpreted by a shell.
"""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
import time
from dataclasses import dataclass, field
from typing import Callable, Optional, Sequence

#: Output that means "the network did not answer", never "the code is wrong" (packaging/gradle_retry.sh's list).
FETCH_PATTERNS = (
    r"was not found in any of the following sources",
    r"[Cc]ould not resolve",
    r"[Cc]ould not GET",
    r"[Cc]ould not HEAD",
    r"Read timed out",
    r"Connection (reset|refused|timed out)",
    r"Received status code 5[0-9][0-9]",
    r"Unable to load Maven meta-data",
    r"PKIX path",
    r"Remote host terminated the handshake",
)
ATTEMPTS = 3
#: seconds to wait before attempt n+1 is n * PAUSE_S
PAUSE_S = 20


@dataclass
class Attempt:
    n: int
    rc: int
    matched: str = ""


@dataclass
class Outcome:
    rc: int
    attempts: list = field(default_factory=list)

    @property
    def retried(self) -> int:
        return len(self.attempts) - 1


def fetch_failure(output: str, patterns: Sequence[str] = FETCH_PATTERNS) -> str:
    """The first line of `output` that names a fetch failure, or "" (a compile error, a test failure, a crash)."""
    rx = re.compile("|".join(f"(?:{p})" for p in patterns))
    for line in output.splitlines():
        if rx.search(line):
            return line.strip()[:200]
    return ""


def _stream(cmd: Sequence[str], cwd: Optional[str], out) -> tuple[int, str]:
    """Run `cmd`, echoing every line as it comes (the job log is the build's log), and return (rc, output)."""
    try:
        p = subprocess.Popen(list(cmd), cwd=cwd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                             encoding="utf-8", errors="replace", bufsize=1)
    except (FileNotFoundError, NotADirectoryError, PermissionError) as e:
        msg = f"{cmd[0]}: cannot run ({e})"
        print(msg, file=out, flush=True)
        return 127, msg
    lines = []
    assert p.stdout is not None
    for line in p.stdout:
        lines.append(line)
        out.write(line)
    out.flush()
    return p.wait(), "".join(lines)


def run(cmd: Sequence[str], cwd: Optional[str] = None, attempts: int = ATTEMPTS,
        patterns: Sequence[str] = FETCH_PATTERNS, runner: Callable = _stream,
        sleep: Callable[[float], None] = time.sleep, out=None) -> Outcome:
    """Run `cmd` until it passes, fails for a reason that is not a fetch, or has had `attempts` tries."""
    if not cmd:
        raise ValueError("retry-on-fetch: no command")
    out = out or sys.stdout
    result = Outcome(rc=1)
    for n in range(1, attempts + 1):
        rc, output = runner(cmd, cwd, out)
        matched = fetch_failure(output, patterns) if rc != 0 else ""
        result.attempts.append(Attempt(n, rc, matched))
        result.rc = rc
        if rc == 0 or not matched or n == attempts:
            return result
        print(f"::warning::{cmd[0]} could not fetch a dependency (attempt {n} of {attempts}): {matched}",
              file=out, flush=True)
        sleep(n * PAUSE_S)
    return result


def main(argv: Optional[list] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--cwd")
    ap.add_argument("--attempts", type=int, default=ATTEMPTS)
    ap.add_argument("--pattern", action="append", default=[], help="another regex that means a fetch failed")
    ap.add_argument("cmd", nargs=argparse.REMAINDER, help="-- then the command")
    args = ap.parse_args(argv)
    cmd = args.cmd[1:] if args.cmd[:1] == ["--"] else args.cmd
    if not cmd:
        ap.error("give the command after --")
    if args.attempts < 1:
        ap.error("--attempts is at least 1")
    return run(cmd, args.cwd, args.attempts, FETCH_PATTERNS + tuple(args.pattern)).rc


if __name__ == "__main__":
    raise SystemExit(main())
