"""packaging/release_tools.py: what it must refuse. The steps themselves were replayed on 0.7.1's own commits."""
from __future__ import annotations

import importlib.util
import json
import pathlib

import pytest

ROOT = pathlib.Path(__file__).resolve().parents[1]
_spec = importlib.util.spec_from_file_location("release_tools", ROOT / "packaging/release_tools.py")
T = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(T)


def test_a_sentence_that_differs_needs_a_reason():
    declared = {"a.old": ("h1", "why old"), "a.gone": ("h2", "why gone")}
    with pytest.raises(T.Stop, match="a.new"):
        T.divergence_rows(declared, {"a.old": "h1", "a.new": "h3"}, {})
    rows, notes = T.divergence_rows(declared, {"a.old": "h9", "a.new": "h3"}, {"a.new": "why new"})
    assert rows == ["a.new\th3\twhy new", "a.old\th9\twhy old"]
    assert any("a.old" in n and "changed" in n for n in notes) and "gone: a.gone" in notes


def test_only_a_leg_that_got_no_machine_is_rerun():
    def job(i, conclusion, steps):
        return {"databaseId": i, "name": f"leg{i}", "conclusion": conclusion, "steps": steps}
    jobs = [job(1, "cancelled", []), job(2, "failure", [{"name": "Gates"}]), job(3, "failure", []), job(4, "success", [{}])]
    said = "The job was not acquired by Runner of type hosted even after multiple attempts"
    assert T.legs_without_machine(jobs, {1: said, 2: said, 3: "something else"}) == (["leg1"], ["leg2", "leg3"])


def test_the_list_of_sums_only_grows():
    old = "aaa  one.whl\nbbb  two.whl\n"
    assert T.grown_list(old, {"two.whl": "ZZZ", "three.whl": "ccc"}) == old + "ccc  three.whl\n"
    assert T.grown_list(old.rstrip("\n"), {}) == old


def test_a_release_is_six_wheels():
    names = {f"ciris_client-1.2.3-py3-none-{w}" for w in T.WHEELS}
    assert T.wheels_missing(names, "1.2.3") == ["ciris_client-1.2.3-py3-none-any.whl", "ciris_client_wasm-1.2.3-py3-none-any.whl"]


def test_a_new_row_keeps_the_last_one_and_promises_no_publication():
    last = json.loads((ROOT / "compat/matrix.json").read_text(encoding="utf-8"))["rows"][-1]
    before = json.dumps(last)
    row = T.matrix_row(last, "99.0.0", "98.0.0", {"capabilities_added": ["x.new", last["capabilities"][0]], "notes": "n"}, 29, 7)
    assert json.dumps(last) == before
    assert row["capabilities"] == last["capabilities"] + ["x.new"]
    assert (row["published"], row["notes"], row["node_min_reason"]) == (None, "n", last["node_min_reason"])
    assert T.later("0.10.0", "0.9.9") and not T.later("0.9.9", "0.9.9")


def test_it_still_finds_what_it_edits_and_runs():
    """The anchors it relies on. When one of these fails, fix the tool in the same commit."""
    assert T.PIN_ROW.search((ROOT / T.VENDORING).read_text(encoding="utf-8"))
    assert (ROOT / T.GUARD).read_text(encoding="utf-8").count("KNOWN_UNLOCALIZED: Tuple[str, ...] = (\n") == 1
    version = (ROOT / "VERSION").read_text(encoding="utf-8").strip()
    assert (ROOT / "pyproject.toml").read_text(encoding="utf-8").count(f'web = ["ciris-client-wasm=={version}"]') == 1
    files = T.ci_test_files((ROOT / ".github/workflows/build.yml").read_text(encoding="utf-8"))
    assert "testing/test_release_tools.py" in files and all((ROOT / f).is_file() for f in files)
