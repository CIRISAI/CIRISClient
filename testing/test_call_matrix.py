"""The call matrix's runner: its cell list is the Kotlin test's, its board hides nothing, its ports are asked for."""
import re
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
    assert [call_matrix.SETUP] + found == [n for n, _ in call_matrix.CELLS]


def test_an_unknown_cell_is_refused_and_not_skipped():
    with pytest.raises(SystemExit) as e:
        call_matrix.pick("audio_only,no_such_cell")
    assert "no_such_cell" in str(e.value)
    # The call itself is always the first row: without it no cell means anything.
    assert call_matrix.pick("echo, audio_only") == ["call_setup", "audio_only", "echo"]
    assert call_matrix.pick(None) == [n for n, _ in call_matrix.CELLS]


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
