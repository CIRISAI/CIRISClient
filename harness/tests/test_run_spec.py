"""The run spec: versioned, strict, a dial extended. Display names (Eric, 2026-12-10) are validated and reported
`unimplemented` with their reason; stills name a device the spec has. Every refusal planted red."""

from __future__ import annotations

import pytest

from ciris_harness import run_spec as rs

BASE = {"harness_run": 1, "run": "nightly", "devices": {"a": {"platform": "api", "destination": "new_id"},
                                                       "b": {"platform": "linux", "destination": "new_id"}}}


def spec(**kw):
    d = {**BASE, **kw}
    return {k: v for k, v in d.items() if v is not None}


def test_a_spec_with_every_key_the_requirements_name_is_admitted():
    doc = spec(says="x", components={"server": "build:.", "client": "none"}, topology="pair", reach="local",
               nodes={}, suites={}, faults={}, model={}, log_gate={}, budget={}, known_red="k.yaml",
               duration_minutes=20, schedule=[], repeat=2, content={}, media={}, pace={}, capture={}, ab={})
    assert rs.validate(doc) is doc
    assert "faults" in rs.unused(doc) and "components" not in rs.unused(doc) and "suites" not in rs.unused(doc)


def test_display_names_are_recorded_and_unimplemented_with_their_reason():
    doc = spec(devices={"m": {"platform": "macos", "destination": "new_id", "display_name": "Maya Okafor"}})
    rs.validate(doc)
    got = rs.display_names(doc)
    assert got == {"m": {"display_name": "Maya Okafor", "status": "unimplemented", "why": rs.DISPLAY_NAME_UNIMPLEMENTED}}
    assert "test label" in rs.DISPLAY_NAME_UNIMPLEMENTED


@pytest.mark.parametrize("name, want", [
    ("", "display_name is a non-empty string"),
    (7, "display_name is a non-empty string"),
    ("x" * 65, "at most 64 characters"),
    ("Maya\nOkafor", "control character"),
    ("qa-run-macos-m", "looks like a test label"),
    ("QA-Maya", "looks like a test label"),
])
def test_a_bad_display_name_is_named(name, want):
    with pytest.raises(rs.SpecError, match=want):
        rs.validate(spec(devices={"m": {"platform": "macos", "display_name": name}}))


def test_stills_name_a_device_and_a_step():
    rs.validate(spec(stills=[{"name": "code_shown", "device": "a", "after": 7}, {"name": "done", "device": "b"}]))


@pytest.mark.parametrize("doc, want", [
    ({"run": "x"}, r"`harness_run` is 1 .*not None"),
    ({**BASE, "harness_run": 2}, r"`harness_run` is 1 .*not 2"),
    ({**BASE, "stils": []}, r"unknown key\(s\) \['stils'\]"),
    ({**BASE, "dial": "d"}, r"exactly one of `run`, `dial`, `scene`"),
    ({**BASE, "run": "Night Run"}, r"`run` is a lower-case id"),
    ({**BASE, "components": {"gpu": "pin"}}, r"`components` maps"),
    ({**BASE, "components": {"server": 7}}, r"components.server is a string"),
    ({**BASE, "schedule": {"at": "t+1m"}}, r"`schedule` is a list"),
    ({**BASE, "devices": {"A": {}}}, r"device `A`: a device id is a lower-case id"),
    ({**BASE, "devices": {"a": {"colour": "red"}}}, r"device `a`: unknown member\(s\) \['colour'\]"),
    ({**BASE, "stills": [{"name": "x", "device": "z"}]}, r"device 'z' is not one of the spec's devices"),
    ({**BASE, "stills": [{"name": "X", "device": "a"}]}, r"`name` is a lower-case id"),
    ({**BASE, "stills": [{"name": "x", "device": "a", "after": 0}]}, r"`after` is a step number"),
    ({**BASE, "stills": [{"name": "x", "device": "a"}, {"name": "x", "device": "a"}]}, r"named twice"),
    ({**BASE, "stills": [{"name": "x", "device": "a", "when": 1}]}, r"unknown member\(s\) \['when'\]"),
    ([1], "a run spec is a mapping"),
])
def test_every_refusal_is_named(doc, want):
    with pytest.raises(rs.SpecError, match=want):
        rs.validate(doc)


def test_found_by_path_or_by_name_in_the_runs_directory(tmp_path):
    runs = tmp_path / "runs"
    runs.mkdir()
    (runs / "nightly.yaml").write_text("harness_run: 1\nrun: nightly\n", encoding="utf-8")
    assert rs.find("nightly", runs, tmp_path) == runs / "nightly.yaml"
    assert rs.find("runs/nightly.yaml", None, tmp_path) == tmp_path / "runs/nightly.yaml"
    assert rs.load(runs / "nightly.yaml")["run"] == "nightly"
    with pytest.raises(rs.SpecError, match="no run 'weekly' in"):
        rs.find("weekly", runs, tmp_path)
    with pytest.raises(rs.SpecError, match="the manifest has no `runs` directory"):
        rs.find("weekly", None, tmp_path)
    (runs / "bad.yaml").write_text("harness_run: [", encoding="utf-8")
    with pytest.raises(rs.SpecError, match="not YAML"):
        rs.load(runs / "bad.yaml")
