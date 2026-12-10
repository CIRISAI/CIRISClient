"""H1: manifest version 2. Cards are optional until a command plans them; the new flat members resolve as paths;
version 1 is still read exactly as before; every refusal names what it refuses (each shown red here)."""

from __future__ import annotations

import json
from pathlib import Path

import pytest

from ciris_harness import harness_config as hc
from ciris_harness import run_record as rr


def _write(tmp: Path, doc: dict) -> Path:
    p = tmp / hc.MANIFEST_NAME
    p.write_text(json.dumps(doc), encoding="utf-8")
    return p


@pytest.fixture()
def tree(tmp_path):
    for d in ("runs", "cards", "native", "formal", "catalog"):
        (tmp_path / d).mkdir()
    for f in ("bindings.json", "known_red.yaml", "incidents.json", "native/topology.py", "en.json", "ns.json",
              "transitions.json", "catalog/requirements.yaml", "ui_primitives.json", "check_csd5.py", "legs.yaml"):
        (tmp_path / f).write_text("{}", encoding="utf-8")
    return tmp_path


def test_a_version_2_manifest_without_cards_loads(tree):
    # The edge manifest from the requirements, verbatim: no cards, nothing vendored from the client.
    cfg = hc.HarnessConfig.resolve(manifest=_write(tree, {"harness": 2, "host": "CIRISEdge", "runs": "runs"}), env={})
    assert (cfg.host, cfg.version, cfg.cards, cfg.runs) == ("CIRISEdge", 2, None, tree / "runs")
    assert cfg.as_dict()["harness"] == 2 and "runs" in cfg.as_dict()


def test_every_version_2_member_resolves(tree):
    doc = {"harness": 2, "host": "CIRISServer", "runs": "runs", "topologies": "native/topology.py",
           "bindings": "bindings.json", "known_red": "known_red.yaml", "log_gate": "incidents.json",
           "baselines": "catalog", "strings": "en.json", "namespaces": "ns.json", "transitions": "transitions.json",
           "formal": "formal", "csd4_catalog": "catalog", "csd4_requirements": "catalog/requirements.yaml",
           "platform_legs": "legs.yaml"}
    assert set(doc) - {"harness", "host"} == set(hc.V2_MEMBERS)
    cfg = hc.HarnessConfig.resolve(manifest=_write(tree, doc), env={})
    for m in hc.V2_MEMBERS:
        assert getattr(cfg, m) == tree / doc[m], m
        assert cfg.origin[m] == "manifest"


def test_a_command_that_plans_cards_names_every_card_member_missing(tree):
    cfg = hc.HarnessConfig.resolve(manifest=_write(tree, {"harness": 2, "host": "h", "cards": "cards"}), env={})
    with pytest.raises(hc.HarnessError, match=r"plans cards .* does not set `registry`, `card_model` \(manifest .*"
                                              r"harness 2\)"):
        cfg.card_files("CSD-083")
    from ciris_harness import card_plan as cp
    with pytest.raises(hc.HarnessError, match="does not set `registry`, `card_model`"):
        cp.Journey(cfg=cfg)
    from ciris_harness import csd_engine
    with pytest.raises(hc.HarnessError, match="does not set `registry`, `card_model`"):
        csd_engine.gate_module(cfg)


def test_the_card_runner_says_so_instead_of_a_traceback(tree, capsys):
    from ciris_harness import first_run
    m = _write(tree, {"harness": 2, "host": "h"})
    try:
        assert first_run.main(["--manifest", str(m), "plan", "new_id"]) == 2
    finally:
        hc.use(None)
    err = capsys.readouterr().err
    assert "FAIL harness configuration: this command plans cards" in err and "`cards`, `registry`, `card_model`" in err


def test_version_1_is_still_read_and_still_requires_the_cards(tree):
    v1 = {"harness": 1, "host": "h", "cards": "cards", "registry": "ui_primitives.json", "card_model": "check_csd5.py"}
    cfg = hc.HarnessConfig.resolve(manifest=_write(tree, v1), env={})
    assert (cfg.version, cfg.cards) == (1, tree / "cards")
    with pytest.raises(hc.HarnessError, match="member `cards` is not given"):
        hc.HarnessConfig.resolve(manifest=_write(tree, {"harness": 1, "host": "h"}), env={})


def test_a_version_2_member_in_a_version_1_manifest_says_to_bump_it(tree):
    v1 = {"harness": 1, "host": "h", "cards": "cards", "registry": "ui_primitives.json",
          "card_model": "check_csd5.py", "runs": "runs"}
    with pytest.raises(hc.HarnessError, match=r"\['runs'\] are manifest version 2 members.*make it `harness: 2`"):
        hc.HarnessConfig.resolve(manifest=_write(tree, v1), env={})


@pytest.mark.parametrize("bad, want", [
    ({"harness": 3, "host": "h"}, r"`harness` is 1 or 2 .*not 3"),
    ({"harness": True, "host": "h"}, r"`harness` is 1 or 2 .*not True"),
    ({"host": "h"}, r"`harness` is 1 or 2 .*not None"),
    ({"harness": 2}, r"member `host` is not given"),
    ({"harness": 2, "host": "h", "run": "runs"}, r"unknown member\(s\) \['run'\]"),
    ({"harness": 2, "host": "h", "runs": "nope"}, r"member `runs` .* not a directory"),
    ({"harness": 2, "host": "h", "bindings": "runs"}, r"member `bindings` .* not a file"),
    ({"harness": 2, "host": "h", "topologies": "nope.py"}, r"member `topologies` .* does not exist"),
    ({"harness": 2, "host": "h", "runs": 7}, r"member `runs` .* is a non-empty string, not 7"),
    ({"harness": 2, "host": "h", "runs": ""}, r"member `runs` .* is a non-empty string"),
])
def test_every_refusal_is_named(tree, bad, want):
    with pytest.raises(hc.HarnessError, match=want):
        hc.HarnessConfig.resolve(manifest=_write(tree, bad), env={})


def test_the_environment_fills_a_version_2_member(tree):
    m = _write(tree, {"harness": 2, "host": "h"})
    cfg = hc.HarnessConfig.resolve(manifest=m, env={"CIRIS_HARNESS_RUNS": str(tree / "runs")})
    assert (cfg.runs, cfg.origin["runs"]) == (tree / "runs", "environment")


def test_a_record_of_a_run_without_a_registry_writes_no_registry_digest(tree):
    cfg = hc.HarnessConfig.resolve(manifest=_write(tree, {"harness": 2, "host": "h"}), env={})
    assert rr.digests(cfg, [], None)["registry"] == {}
