"""retry-on-fetch (lifted from CIRISClient packaging/gradle_retry.sh): a fetch failure is retried, at most twice more,
each retry said; a compile error is never retried; the last attempt's exit code is the result. Run against fakes and
against real processes."""

from __future__ import annotations

import io
import sys

import pytest

from ciris_harness import fetch_retry as fr

FETCH = "Plugin [id: 'com.chaquo.python'] was not found in any of the following sources:"
COMPILE = "e: file:///client/shared/src/Main.kt:12:5 Unresolved reference: nope"


def runner(script):
    """A fake process: each call takes the next (rc, output) from `script`."""
    calls = []

    def go(cmd, cwd, out):
        calls.append((list(cmd), cwd))
        return script[len(calls) - 1]
    go.calls = calls
    return go


def test_a_fetch_failure_is_retried_and_said_out_loud():
    r, out, sleeps = runner([(1, f"> {FETCH}\n"), (0, "BUILD SUCCESSFUL")]), io.StringIO(), []
    res = fr.run(["./gradlew", "x"], "client", runner=r, sleep=sleeps.append, out=out)
    assert res.rc == 0 and res.retried == 1 and [a.n for a in res.attempts] == [1, 2]
    assert sleeps == [fr.PAUSE_S] and r.calls[0] == (["./gradlew", "x"], "client")
    assert "::warning::./gradlew could not fetch a dependency (attempt 1 of 3)" in out.getvalue()
    assert FETCH[:40] in out.getvalue()


def test_a_compile_error_is_never_retried():
    r, sleeps = runner([(1, COMPILE)]), []
    res = fr.run(["./gradlew", "x"], runner=r, sleep=sleeps.append, out=io.StringIO())
    assert res.rc == 1 and res.retried == 0 and sleeps == [] and len(r.calls) == 1


def test_three_fetch_failures_end_with_the_last_exit_code():
    r, sleeps = runner([(1, FETCH), (1, "Could not GET 'https://x'"), (7, "Read timed out")]), []
    res = fr.run(["b"], runner=r, sleep=sleeps.append, out=io.StringIO())
    assert res.rc == 7 and len(r.calls) == 3 and sleeps == [20, 40]


def test_a_success_that_mentions_a_fetch_is_not_retried():
    r = runner([(0, "Could not resolve x, used a cached copy")])
    assert fr.run(["b"], runner=r, sleep=lambda s: None, out=io.StringIO()).retried == 0


@pytest.mark.parametrize("line, want", [
    (FETCH, True), ("Could not resolve all files for configuration", True), ("Connection reset by peer", True),
    ("Received status code 503 from server", True), ("PKIX path building failed", True),
    (COMPILE, False), ("Execution failed for task ':shared:compileKotlin'", False), ("BUILD FAILED", False),
])
def test_what_counts_as_a_fetch_failure(line, want):
    assert bool(fr.fetch_failure("noise\n" + line + "\nmore")) is want


def test_against_real_processes():
    out = io.StringIO()
    code = f"print({FETCH!r}); raise SystemExit(2)"
    res = fr.run([sys.executable, "-c", code], sleep=lambda s: None, out=out)
    assert res.rc == 2 and len(res.attempts) == 3 and out.getvalue().count("::warning::") == 2
    res = fr.run([sys.executable, "-c", f"print({COMPILE!r}); raise SystemExit(1)"], sleep=lambda s: None,
                 out=io.StringIO())
    assert res.rc == 1 and len(res.attempts) == 1
    assert fr.run(["/no/such/gradlew"], sleep=lambda s: None, out=io.StringIO()).rc == 127


def test_the_command_line(capsys):
    assert fr.main(["--", sys.executable, "-c", "print('ok')"]) == 0
    assert fr.main(["--attempts", "1", "--pattern", "flaky mirror", "--", sys.executable, "-c",
                    "print('flaky mirror'); raise SystemExit(4)"]) == 4
    with pytest.raises(SystemExit):
        fr.main([])
