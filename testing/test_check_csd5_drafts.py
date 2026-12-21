"""`packaging/check_csd5_drafts.py`: the walk of a whole-card CSD/5 draft.

A card whose screen is not built cannot be gated by `check_csd5.py` (its tie to the code is the tags its Kotlin
draws), so its three blocks sit under `yaml csd5-draft:inputs|view|acts` fences. The walker promotes them in a
temporary copy and runs the gate's own Model and Explorer on it. These tests hold the rules of that reading: each
planted break is refused by name, a draft is never read as an adoption, and a card named that is not a draft fails
instead of passing on nothing.
"""
from __future__ import annotations

import pathlib
import sys

import pytest

yaml = pytest.importorskip("yaml")

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "packaging"))

import check_csd5  # noqa: E402
import check_csd5_drafts as drafts  # noqa: E402


@pytest.fixture(scope="module")
def reg() -> dict:
    return check_csd5.load_registry()


def _walk(tmp_path: pathlib.Path, text: str, reg: dict):
    card = tmp_path / "CSD-000-planted.md"
    card.write_text(text, encoding="utf-8")
    return drafts.walk(card, reg)


def test_every_planted_break_goes_red() -> None:
    assert drafts.self_test() == 0


def test_the_planted_draft_walks_clean_and_says_what_it_did_not_check(tmp_path, reg) -> None:
    probs, shape, facts = _walk(tmp_path, drafts._GOOD, reg)
    assert probs == []
    assert shape.startswith("CSD-000 draft (zz_planted): 13 states") and "5 instances" in shape
    # A write with no route is allowed in a draft (an unbuilt screen calls nothing) and is counted, never hidden.
    assert facts["writes_without_via"] == ["nudge"] and "1 write(s) with no client route (nudge)" in shape
    assert facts["kotlin"] == []


def test_a_plain_draft_fence_is_not_a_whole_card_draft(tmp_path) -> None:
    """`yaml csd5-draft` with no suffix is a gated card's partial draft (CSD5_GUIDE, "A block that cannot pass
    yet"); the walker must not read it, or every such card would be asked for three fences it does not owe."""
    card = tmp_path / "CSD-000-planted.md"
    card.write_text("# a card\n\n```yaml csd5-draft\nnote: a part that cannot pass yet\n```\n", encoding="utf-8")
    assert not drafts.is_whole_draft(card)


def test_a_card_named_that_is_not_a_draft_fails(tmp_path, capsys) -> None:
    card = tmp_path / "CSD-000-planted.md"
    card.write_text("# a card with no draft\n", encoding="utf-8")
    assert drafts.run([card]) == 1
    assert "nothing was walked" in capsys.readouterr().out


def test_a_draft_is_not_a_gated_card(tmp_path, reg) -> None:
    """The literal gated fence beside the draft fences is refused: a card is one or the other, so a draft can never
    be counted as CSD/5 by the roster, and a gated card can never hide a block from the gate."""
    probs, _, _ = _walk(tmp_path, drafts._GOOD + "\n```yaml csd:view\nkotlin: []\ninstances: []\n```\n", reg)
    assert len(probs) == 1 and "one or the other" in probs[0]


def test_a_malformed_draft_is_a_problem_and_not_a_crash(tmp_path, reg) -> None:
    broken = drafts._GOOD.replace("rows: {type: bool, facet: data}", "rows: bool")
    probs, _, _ = _walk(tmp_path, broken, reg)
    assert probs, "a draft the Model cannot read must be reported"


def test_the_tree_s_drafts_are_the_cards_with_the_three_fences() -> None:
    """Every card `draft_cards()` finds carries all three fences and no gated block. The walk itself is the gate's
    (`check_csd5_drafts.py` in packaging/gates.sh and the csd5 job); this holds the selection."""
    for card in drafts.draft_cards():
        text = card.read_text(encoding="utf-8")
        names = drafts.FENCE.findall(text)
        assert {"inputs", "view", "acts"} <= set(names), card.name
        assert not drafts.GATED.search(text), card.name
