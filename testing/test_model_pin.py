"""The model pin (packaging/check_csd_model.py): what is pinned is byte for byte CIRISConstitution's at one commit,
and drift is "the pin is not the newest `v1.0-rc*` tag by creation date".

The tags here are a fixture: names, creation times and commits as `git for-each-ref` prints them, with the two
orders a name sort gets wrong (`v1.0-rc24-pre1` against a later `v1.0-rc24`, and `v1.0-rc9` against `v1.0-rc10`),
an annotated tag (its commit is the peeled object) and a lightweight one. The live listing is model-drift.yml's.
"""

from __future__ import annotations

import hashlib
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "packaging"))
import check_csd_model as m  # noqa: E402

C9, C10, C23, PRE1, C24, TAGOBJ = ("9" * 40, "a" * 40, "b" * 40, "c" * 40, "d" * 40, "e" * 40)
#: name, creation time, object, peeled object (empty for a lightweight tag); deliberately not in date order.
LISTING = "\n".join("\t".join(r) for r in (
    ("v1.0-rc24-pre1", "2000", TAGOBJ, PRE1),       # annotated: the commit is the peeled object
    ("v1.0-rc10", "1100", C10, ""),                 # lightweight
    ("v1.0-rc9", "1000", C9, ""),
    ("v1.0-rc23", "1900", C23, ""),
)) + "\n"
LATER = LISTING + "\t".join(("v1.0-rc24", "2100", C24, "")) + "\n"


def test_an_annotated_tag_names_its_commit_and_a_lightweight_one_itself():
    tags = {name: commit for name, _, commit in m.parse_tags(LISTING)}
    assert tags == {"v1.0-rc24-pre1": PRE1, "v1.0-rc10": C10, "v1.0-rc9": C9, "v1.0-rc23": C23}


def test_the_newest_tag_is_by_creation_date_and_a_pre_tag_counts():
    rc, why = m.drift(PRE1, m.parse_tags(LISTING))
    assert rc == 0 and "tag v1.0-rc24-pre1" in why and why.startswith("[OK]"), why


def test_a_later_tag_that_sorts_before_the_pin_by_name_is_drift_and_both_are_named():
    tags = m.parse_tags(LATER)
    assert sorted(t[0] for t in tags)[-1] == "v1.0-rc9", "the fixture's point: a name sort picks the oldest"
    assert "v1.0-rc24" < "v1.0-rc24-pre1"
    rc, why = m.drift(PRE1, tags)
    assert rc == 1 and "tag v1.0-rc24-pre1" in why and "that is v1.0-rc24 (" in why and f"--vendor {C24}" in why, why
    assert m.drift(C24, tags)[0] == 0


def test_rc10_is_newer_than_rc9_whatever_the_names_say():
    tags = [t for t in m.parse_tags(LISTING) if t[0] in ("v1.0-rc9", "v1.0-rc10")]
    assert m.drift(C10, tags)[0] == 0 and m.drift(C9, tags)[0] == 1


def test_a_pin_no_tag_names_is_drift_and_says_so():
    rc, why = m.drift("f" * 40, m.parse_tags(LISTING))
    assert rc == 1 and "which no v1.0-rc* tag names" in why, why


def test_no_tags_or_a_line_of_another_shape_is_an_error_not_a_pass():
    with pytest.raises(m.ModelError):
        m.drift(PRE1, [])
    with pytest.raises(m.ModelError):
        m.parse_tags("v1.0-rc24 2100\n")


def _pinned_tree(tmp_path: Path) -> Path:
    rows = [f"repo\t{m.REPO}", "commit\t" + "a" * 40]
    for name, (path, where) in m.FILES.items():
        (tmp_path / where).mkdir(parents=True, exist_ok=True)
        body = f"{name}: the pinned bytes\n".encode()
        (tmp_path / where / name).write_bytes(body)
        rows.append(f"file\t{name}\t{hashlib.sha256(body).hexdigest()}\t{path}")
    (tmp_path / m.MODEL_DIR / m.PIN).write_text("\n".join(rows) + "\n")
    return tmp_path


def test_the_registry_and_its_vectors_are_pinned_with_the_model():
    assert m.FILES["namespace_registry.json"] == ("manifests/namespace_registry.json", Path("client/ceg"))
    assert m.FILES["namespace_match_vectors.json"] == ("manifests/namespace_match_vectors.json", Path("client/ceg"))
    assert set(m.read_pin(ROOT)["files"]) == set(m.FILES)
    assert m.verify_pin(ROOT) == 0


@pytest.mark.parametrize("name", sorted(m.FILES))
def test_one_changed_byte_in_any_pinned_file_fails(tmp_path, name, capsys):
    d = _pinned_tree(tmp_path)
    assert m.verify_pin(d) == 0
    f = d / m.FILES[name][1] / name
    b = bytearray(f.read_bytes())
    b[-1] ^= 1
    f.write_bytes(bytes(b))
    capsys.readouterr()
    assert m.verify_pin(d) == 1
    assert name in capsys.readouterr().out
