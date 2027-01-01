"""`member:` on a `csd:shows` row (CSD/5 section 3.5, CIRISConstitution#293), as packaging/check_csd_v3.py holds it.

The row names one member of a row of its family. The name must be one CIRISConstitution types for that row: a member
every row's envelope carries, or one the family's own rule carries. Both lists are pinned with the model
(packaging/model/row_members.json, written by `check_csd_model.py --vendor`). Each refusal is planted here.
"""
from __future__ import annotations

import json
import pathlib
import sys

import pytest

ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "packaging"))
import check_csd_model  # noqa: E402
import check_csd_v3  # noqa: E402

REGISTRY = ROOT / "client" / "ceg" / "namespace_registry.json"


@pytest.fixture(scope="module")
def reg() -> dict:
    return check_csd_v3.load_registry(REGISTRY)


@pytest.fixture(scope="module")
def theirs() -> tuple[str, str]:
    """(a family with a member of its own, that member), read from the pinned file and not written here."""
    envelope, own = check_csd_v3.row_members()
    fam = next(f for f in sorted(own) if own[f] - envelope and "{" not in f and "*" not in f)
    return fam, sorted(own[fam] - envelope)[0]


def _card(tmp_path: pathlib.Path, ceg: str, member: str | None, sha: str) -> pathlib.Path:
    row = f'  - ceg: "{ceg}"\n' + (f"    member: {member}\n" if member is not None else "")
    doc = tmp_path / "CSD-900-a-card.md"
    doc.write_text(
        "# CSD-900\n\n```yaml csd:stage\nstage: envisioned\n```\n\n```yaml csd:shows\n"
        f"registry_sha256: {sha}\nfields:\n{row}    use: display-only\n    type: string\n    example: x\n```\n",
        encoding="utf-8")
    return doc


def test_the_pinned_members_are_what_the_checker_reads() -> None:
    envelope, own = check_csd_v3.row_members()
    assert (envelope, own) == check_csd_model.load_members(ROOT)
    assert "cohort_scope" in envelope and sum(bool(v) for v in own.values()) >= 5


def test_a_member_of_the_envelope_and_a_member_of_the_family_pass(tmp_path, reg, theirs) -> None:
    fam, its_own = theirs
    assert check_csd_v3.check(_card(tmp_path, fam, "cohort_scope", reg["sha256"]), reg) == []
    assert check_csd_v3.check(_card(tmp_path, fam, its_own, reg["sha256"]), reg) == []
    assert check_csd_v3.check(_card(tmp_path, fam, None, reg["sha256"]), reg) == []


def test_a_member_the_family_does_not_carry_fails(tmp_path, reg, theirs) -> None:
    fam, _ = theirs
    problems = check_csd_v3.check(_card(tmp_path, fam, "no_such_member", reg["sha256"]), reg)
    assert any("carries no member `no_such_member`" in p for p in problems), problems


def test_a_member_of_another_family_fails(tmp_path, reg, theirs) -> None:
    fam, its_own = theirs
    envelope, own = check_csd_v3.row_members()
    other = next(f for f in sorted(own) if f != fam and its_own not in own[f] and "{" not in f and "*" not in f)
    problems = check_csd_v3.check(_card(tmp_path, other, its_own, reg["sha256"]), reg)
    assert any(f"carries no member `{its_own}`" in p for p in problems), problems


def test_a_member_beside_the_private_use_prefix_fails(tmp_path, reg) -> None:
    problems = check_csd_v3.check(_card(tmp_path, reg["private"] + "thing", "cohort_scope", reg["sha256"]), reg)
    assert any("beside the private-use prefix" in p for p in problems), problems


def test_a_member_that_is_no_name_fails(tmp_path, reg, theirs) -> None:
    problems = check_csd_v3.check(_card(tmp_path, theirs[0], "[a, b]", reg["sha256"]), reg)
    assert any("it names one member" in p for p in problems), problems


def test_a_members_file_that_parses_to_nothing_is_an_error_not_a_pass(tmp_path) -> None:
    empty = tmp_path / "row_members.json"
    empty.write_text(json.dumps({"envelope": [], "families": {}}), encoding="utf-8")
    with pytest.raises(SystemExit):
        check_csd_v3.row_members(empty)


def test_the_derivation_fails_on_sources_it_cannot_read() -> None:
    with pytest.raises(check_csd_model.ModelError):
        check_csd_model.derive_members(b"no envelope here\n", json.dumps({"rows": []}).encode())


def test_the_derivation_reads_the_envelope_and_each_familys_own() -> None:
    cddl = ("attestation-envelope = {\n" + "".join(f'  ? "m{c}": tstr,\n' for c in "abcde") + "}\n").replace(
        '"ma"', '"cohort_scope"').encode()
    rows = [{"family": f"fam:{i}", "body": {"value": {"members": [{"member": f"own_{i}"}]}}} for i in range(5)]
    rows.append({"family": "fam:prose", "body": {"value": "a sentence, no members"}})
    doc = json.loads(check_csd_model.derive_members(cddl, json.dumps({"rows": rows}).encode()))
    assert "cohort_scope" in doc["envelope"] and len(doc["envelope"]) == 5
    assert doc["families"]["fam:3"] == ["own_3"] and doc["families"]["fam:prose"] == []
    assert set(doc["_meta"]["sources"]) == set(check_csd_model.MEMBER_SOURCES)
