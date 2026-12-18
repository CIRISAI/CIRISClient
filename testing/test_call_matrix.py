"""The call matrix's runner: its cell list is the Kotlin test's, its board hides nothing, its ports are asked for, and
the manifest's `call_matrix` member, which the engine's `ciris-harness call-matrix` runs, is the same matrix."""
import re
import shlex
import socket
from pathlib import Path

import pytest

from testing.gate import call_matrix

ROOT = Path(__file__).resolve().parent.parent
KOTLIN = ROOT / "client/shared/src/desktopTest/kotlin/ai/ciris/mobile/shared/calls/media/CallMatrixTest.kt"


def kotlin_cells():
    text = KOTLIN.read_text(encoding="utf-8")
    body = text[text.index("private fun cells()"):text.index("private fun f1(")]
    return re.findall(r'(?:Cell|video)\(\s*"([a-z0-9_]+)"', body)


def test_the_runner_and_the_test_name_the_same_cells_in_the_same_order():
    found = kotlin_cells()
    assert len(found) >= 10, f"the cell names were not found in {KOTLIN.name}: {found}"
    # The first and the last row are the test's own (the call, and "of the calls made again, how many connected").
    assert [call_matrix.SETUP] + found + [call_matrix.AGAIN] == [n for n, _ in call_matrix.CELLS]


def test_an_unknown_cell_is_refused_and_not_skipped():
    with pytest.raises(SystemExit) as e:
        call_matrix.pick("audio_only,no_such_cell")
    assert "no_such_cell" in str(e.value)
    # The call itself is always the first row: without it no cell means anything.
    assert call_matrix.pick("echo, audio_only") == ["call_setup", "audio_only", "echo"]
    assert call_matrix.pick(None) == [n for n, _ in call_matrix.CELLS if n != call_matrix.AGAIN]
    # `call_again` is a row of a call-per-cell run and of no other, and is never asked for by name.
    assert call_matrix.pick(None, per_cell=True) == [n for n, _ in call_matrix.CELLS]
    assert call_matrix.pick("echo", per_cell=True) == ["call_setup", "echo", "call_again"]
    with pytest.raises(SystemExit):
        call_matrix.pick("call_again", per_cell=True)


def test_a_cell_asked_for_with_no_result_is_a_failure():
    text, bad = call_matrix.board([], ["audio_only"], "0.7.1")
    assert bad == 1 and "FAILED   audio_only: asked for, and the run gave no result" in text


def test_a_cell_not_asked_for_is_not_run_and_never_a_pass():
    ran = {"name": "audio_only", "status": "ran", "seconds": 4.2, "measured": {"A heard": "100 frames"}}
    text, bad = call_matrix.board([ran], ["audio_only"], "0.7.1")
    assert bad == 0
    assert "ran      audio_only (4 s)" in text and "A heard: 100 frames" in text
    assert "not run  echo: not asked for in this run" in text
    for name, why in call_matrix.NOT_RUN:
        assert f"not run  {name}: {why}" in text


def test_a_failed_cell_says_what_failed():
    failed = {"name": "echo", "status": "failed", "seconds": 45.0, "failure": "waited 45 s for the second [echo] line",
              "measured": {}}
    text, bad = call_matrix.board([failed], ["echo"], "0.7.1")
    assert bad == 1 and "what failed: waited 45 s for the second [echo] line" in text


def test_a_node_gets_two_free_ports_in_a_row():
    port = call_matrix.free_port_pair()
    with socket.socket() as a, socket.socket() as b:
        a.bind(("127.0.0.1", port))
        b.bind(("127.0.0.1", port + 1))


BASE = ["--node-binary", "ciris-server", "--work", "w"]


def test_one_call_is_the_default_and_a_call_per_cell_is_a_flag():
    args = call_matrix.parse(BASE)
    assert args.call_per_cell is False and args.wait_between_calls == 0.0
    args = call_matrix.parse(BASE + ["--call-per-cell"])
    assert args.call_per_cell is True and args.wait_between_calls == 0.0
    args = call_matrix.parse(BASE + ["--call-per-cell", "--wait-between-calls", "20"])
    assert args.call_per_cell is True and args.wait_between_calls == 20.0
    assert call_matrix.parse(BASE + ["--wait-between-calls", "2.5", "--call-per-cell"]).wait_between_calls == 2.5


@pytest.mark.parametrize("argv", [
    ["--wait-between-calls", "20"],                       # one call has no "between"
    ["--call-per-cell", "--wait-between-calls", "-1"],    # not a time
    ["--call-per-cell", "--wait-between-calls", "soon"],  # not a number
    ["--call-per-cell", "--wait-between-calls"],          # no value
])
def test_a_wait_that_means_nothing_is_refused_not_ignored(argv, capsys):
    with pytest.raises(SystemExit) as e:
        call_matrix.parse(BASE + argv)
    assert e.value.code == 2
    assert "--wait-between-calls" in capsys.readouterr().err


def test_the_test_is_told_which_way_to_run_and_never_handed_the_rows_it_makes_itself():
    rows = call_matrix.pick("audio_only,echo", per_cell=True)
    spec = call_matrix.matrix_spec({"url": "a"}, {"url": "b"}, "room", rows, Path("r.json"), per_cell=True, wait_between=20)
    assert spec["cells"] == ["audio_only", "echo"]
    assert spec["call_per_cell"] is True and spec["wait_between_calls_s"] == 20.0
    spec = call_matrix.matrix_spec({"url": "a"}, {"url": "b"}, "room", call_matrix.pick(None), Path("r.json"))
    assert spec["call_per_cell"] is False and spec["wait_between_calls_s"] == 0.0
    assert "call_setup" not in spec["cells"] and "call_again" not in spec["cells"] and len(spec["cells"]) >= 10


def test_the_board_says_which_way_it_ran_and_call_again_is_not_run_in_one_call():
    setup = {"name": "call_setup", "status": "ran", "seconds": 0.5, "measured": {}}
    ran = {"name": "audio_only", "status": "ran", "seconds": 4.2, "measured": {}}
    text, bad = call_matrix.board([setup, ran], call_matrix.pick("audio_only"), "0.7.1")
    assert bad == 0 and "every cell in one call" in text
    assert "not run  call_again: every cell was run in one call" in text
    again = {"name": "call_again", "status": "failed", "seconds": 90.0,
             "failure": "1 of 1 calls made 0 s after the call before did not connect", "measured": {}}
    rows = call_matrix.pick("audio_only", per_cell=True)
    text, bad = call_matrix.board([setup, ran, again], rows, "0.7.1", per_cell=True, wait_between=20)
    assert bad == 1 and "a call per cell, each made 20 s after the leaves of the call before" in text
    assert "FAILED   call_again" in text and "did not connect" in text
    # Asked for (a call-per-cell run always asks) and no result is a failure, as for any row.
    text, bad = call_matrix.board([setup, ran], rows, "0.7.1", per_cell=True)
    assert bad == 1 and "FAILED   call_again: asked for, and the run gave no result" in text


def test_the_gradle_run_takes_the_lock_this_machine_has(tmp_path):
    assert call_matrix.gradle_command(None)[0] == "./gradlew"
    locked = call_matrix.gradle_command(tmp_path / "lock")
    assert Path(locked[0]).name in ("lockf", "flock") and locked[1] == str(tmp_path / "lock") and locked[2] == "./gradlew"


def test_the_manifest_member_is_this_runners_matrix():
    """`call_matrix` in ciris-harness.json is the matrix `ciris-harness call-matrix` runs (CIRISHarness 0.12.0), read
    here by the installed engine, which refuses a wrong member by name. Until CIRISClient#528 step 3 deletes this
    runner, the two are one matrix: the same command in the same tree, the same variable, the same cells in the same
    order with the same words, the same two rows of the command's own, and the same rows not run."""
    from ciris_harness import harness_config as hc

    member = hc.HarnessConfig.resolve(manifest=ROOT / "ciris-harness.json", search=False).call_matrix
    assert member is not None, "ciris-harness.json has no `call_matrix` member"
    assert shlex.split(member["cmd"]) == call_matrix.gradle_command(None)
    assert (ROOT / member["cwd"]).resolve() == call_matrix.parse(BASE).client.resolve()
    assert f'System.getenv("{member["spec_env"]}")' in KOTLIN.read_text(encoding="utf-8")
    assert [(c["name"], c["what"]) for c in member["cells"]] == list(call_matrix.CELLS)
    assert (member["setup"], member["again"]) == (call_matrix.SETUP, call_matrix.AGAIN)
    assert [(r["name"], r["why"]) for r in member["not_run"]] == list(call_matrix.NOT_RUN)
    # The member has no key for the command's environment, so the board's heading names it (CIRISClient#528). When
    # CIRISHarness#76 gives the member a key that refuses the run before any node starts, ANDROID_HOME moves there.
    assert "ANDROID_HOME" in member["title"]
