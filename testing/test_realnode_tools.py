"""The rounds on real nodes (testing/realnode/) are run by hand. This checks only that they parse, that the page names each,
that nothing of one computer or person is in them, and that none presses the two router tags or stores `enabled: true`."""
import ast
import os
import re
import subprocess
import sys
from pathlib import Path

import pytest

HERE = Path(__file__).resolve().parent / "realnode"
FILES = sorted(p for p in HERE.rglob("*") if p.is_file() and "__pycache__" not in p.parts)
PY = [p for p in FILES if p.suffix == ".py"]
SH = [p for p in FILES if p.suffix == ".sh"]
PRIVATE = re.compile(
    r"/Users/|/home/[a-z]|/private/(?:tmp|var)/|scratchpad"  # a computer's own paths
    r"|sha-256:[A-Za-z0-9_-]{20,}|\b[0-9a-f]{40,}\b"  # key ids, checksums, commits
    r"|\b(?:10|192\.168|172\.(?:1[6-9]|2\d|3[01]))(?:\.\d{1,3}){2,3}\b"  # a home network
)
ROUTER = re.compile(r"""(?:tap|click)\(\s*f?["'](?:btn_direct_connect_allow|btn_direct_connect_turn_on)|["']enabled["']\s*:\s*True""")


def test_there_are_tools_to_check():
    assert len(PY) > 25 and len(SH) >= 5


@pytest.mark.parametrize("path", PY, ids=lambda p: p.name)
def test_python_parses_and_says_what_it_is(path):
    assert ast.get_docstring(ast.parse(path.read_text(), str(path)))


@pytest.mark.parametrize("path", SH, ids=lambda p: p.name)
def test_shell_parses(path):
    done = subprocess.run(["bash", "-n", str(path)], capture_output=True, text=True)
    assert done.returncode == 0, done.stderr


@pytest.mark.parametrize("path", FILES, ids=lambda p: p.name)
def test_nothing_of_one_computer_and_no_router_press(path):
    text = path.read_text()
    assert not PRIVATE.search(text), PRIVATE.search(text)
    if path.suffix == ".py":
        assert not ROUTER.search(text), ROUTER.search(text)


def test_the_patterns_can_fail():
    assert PRIVATE.search("/Users/someone/x") and PRIVATE.search("ckt:sha-256:" + "a" * 43) and PRIVATE.search("192.168.1.4")
    assert ROUTER.search('a.tap("btn_direct_connect_allow")') and ROUTER.search('{"enabled": True}')


def test_the_page_names_every_script():
    page = (HERE / "README.md").read_text()
    assert [p.name for p in PY + SH if p.name not in page] == []


def test_the_rig_refuses_without_a_scratch_folder():
    env = {k: v for k, v in os.environ.items() if k != "REALNODE_ROOT"}
    done = subprocess.run([sys.executable, "-c", "import rig"], cwd=HERE, env=env, capture_output=True, text=True)
    assert done.returncode != 0 and "REALNODE_ROOT is not set" in done.stderr
