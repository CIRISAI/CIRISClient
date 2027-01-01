"""Registry draft 8 as `packaging/check_csd5.py` holds it (CIRISConstitution v1.0-rc25, csd/CSD.md).

Draft 8 adds: the context key `platform`; the seven scopes a row is placed at, the Commons' three scopes being three;
a row addressed to one recipient; the effect `reask` with the held answer, stale and the `freshness` slot; a write's
listed `refusals:`; and the order of two instances, `before:` (L15, whose order on the drawn screen a runner holds).
Every rule is planted here on a small card tied to no Kotlin (`check_csd5.draft8_card`), and the seven breaks the
registry names in `model.breaks` are each switched on and seen to fail, as `--self-test` does.
"""
from __future__ import annotations

import copy
import json
import pathlib
import sys

import pytest

yaml = pytest.importorskip("yaml")

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "packaging"))

import check_csd5 as c  # noqa: E402

DRAFT8_BREAKS = ("addressed_as_self", "commons_one_scope", "freshness_kept", "pill_folds_commons",
                 "refusal_remedy_crossed", "reread_as_loading", "stale_unmarked")


@pytest.fixture(scope="module")
def reg() -> dict:
    return c.load_registry()


@pytest.fixture(autouse=True)
def _no_break_left_on():
    yield
    assert not c.BREAKS, "a test left a break switched on"
    c.BREAKS.clear()


def problems(blocks: dict, reg: dict) -> list[str]:
    """Every problem of a card: the static checks, every law in every reachable state, and what is never reached."""
    try:
        m = c.Model("CSD-000", copy.deepcopy(blocks), reg)
        ex = c.Explorer(m)
        ex.explore()
        return c.check_registry(reg) + m.problems + list(ex.violations) + ex.unreachable()
    except c.CardError as e:
        return [str(e)]


def planted(reg: dict, mutate) -> list[str]:
    b = c.draft8_card()
    mutate(b)
    return problems(b, reg)


def under(brk: str, fn):
    c.BREAKS.add(brk)
    try:
        return fn()
    finally:
        c.BREAKS.discard(brk)


def inst(b: dict, iid: str) -> dict:
    return next(i for i in b["view"]["instances"] + b["acts"]["acts"] if i["id"] == iid)


def one_step(b: dict, w: str) -> None:
    """The write behind its sheet, sent by its button in one step."""
    b["inputs"]["writes"][w]["confirm"] = False
    effects = inst(b, f"{w}_sheet")["confirm"]
    b["view"]["instances"] = [i for i in b["view"]["instances"] if i["id"] != f"{w}_sheet"]
    next(a for a in b["acts"]["acts"] if a["id"] == w)["effect"] = effects


def test_the_pinned_registry_is_draft_8_and_this_tool_reads_all_of_it(reg) -> None:
    assert reg["_meta"]["draft"] == 8
    assert c.check_registry(reg) == []
    assert set(DRAFT8_BREAKS) <= set(reg["model"]["breaks"]) and set(DRAFT8_BREAKS) == set(c.BREAKS_REFUSED)
    assert set(reg["model"]["effects"]) == set(c.EFFECTS)
    assert "L15" in reg["laws"] and reg["context"]["platform"] == ["android", "ios", "desktop", "web"]


def test_the_card_of_draft_8_is_clean(reg) -> None:
    assert problems(c.draft8_card(), reg) == []


# ── the registry itself ──────────────────────────────────────────────────────

@pytest.mark.parametrize("what, mutate, want", [
    ("L15 gone", lambda r: r["laws"].pop("L15"), "law L15 is missing"),
    ("no reask", lambda r: r["model"]["effects"].pop("reask"), "reask"),
    ("an effect this tool does not explore", lambda r: r["model"]["effects"].update({"poll": "on a timer"}), "poll"),
    ("no freshness slot", lambda r: r["primitives"]["StateBlock"]["slots"].remove("freshness"), "freshness"),
    ("a break gone", lambda r: r["model"]["breaks"].pop("freshness_kept"), "freshness_kept"),
    ("a law this tool does not know", lambda r: r["laws"].update({"L16": "a new law"}), "L16"),
])
def test_a_registry_this_tool_does_not_read_whole_fails(reg, what, mutate, want) -> None:
    r = copy.deepcopy(reg)
    mutate(r)
    got = c.check_registry(r)
    assert any(want in p for p in got), (what, got)


# ── L15: the order of two instances ──────────────────────────────────────────

@pytest.mark.parametrize("what, mutate, want", [
    ("names no instance", lambda b: inst(b, "newest").update({"before": "oldest"}), "names no instance of the card"),
    ("names itself", lambda b: inst(b, "newest").update({"before": "newest"}), "which is itself"),
    ("a circle", lambda b: inst(b, "older").update({"before": "newest"}), "runs in a circle"),
    ("never together", lambda b: inst(b, "older").update({"present": "feed = ok and feed.kind = nothing"}),
     "no reachable state draws the two together"),
])
def test_l15_what_a_checker_holds(reg, what, mutate, want) -> None:
    got = [p for p in planted(reg, mutate) if p.startswith("L15")]
    assert any(want in p for p in got), (what, got)


def test_l15_a_circle_of_three_is_found(reg) -> None:
    def three(b):
        b["view"]["instances"].insert(3, {"id": "oldest", "primitive": "FieldRow", "of": "feed",
                                          "present": "feed = ok and feed.kind = some", "before": "newest"})
        inst(b, "older")["before"] = "oldest"
    assert any("runs in a circle" in p for p in planted(reg, three))


def test_l15_an_id_two_instances_share_is_no_order(reg) -> None:
    def twice(b):
        b["acts"]["acts"].append({"id": "older", "present": "feed = ok", "effect": [{"drop": ["feed"]}]})
    assert any(p.startswith("L15") and "2 instances have that id" in p for p in planted(reg, twice))


def test_l15_the_order_is_exported_for_the_runner(reg) -> None:
    m = c.Model("CSD-000", c.draft8_card(), reg)
    ex = c.Explorer(m)
    j = json.loads(c.join_export(m, ex.explore()))
    assert [(o["first"]["id"], o["second"]["id"]) for o in j["order"]] == [("newest", "older")]
    assert j["order"][0]["first"]["tags"] and j["order"][0]["second"]["tags"]


# ── L6: the seven scopes, and a row addressed to one recipient ───────────────

def test_a_row_at_species_from_the_federations_surface_widens(reg) -> None:
    got = planted(reg, lambda b: one_step(b, "publish"))
    assert any(p.startswith("L6") and "`publish`" in p and "CC's table says true" in p for p in got), got


def test_a_row_at_federation_from_the_federations_surface_does_not_widen(reg) -> None:
    def same(b):
        b["inputs"]["writes"]["publish"]["row"]["scope"] = "federation"
    got = planted(reg, same)
    assert any(p.startswith("L6") and "`publish`" in p and "CC's table says false" in p for p in got), got


def test_a_surface_is_a_circle_and_never_a_scope_of_the_commons(reg) -> None:
    got = planted(reg, lambda b: b["inputs"]["writes"]["publish"].update({"entered_at": "species"}))
    assert any(p.startswith("L6") and "`species`" in p for p in got), got


def test_a_scope_that_is_none_of_the_seven_fails(reg) -> None:
    got = planted(reg, lambda b: b["inputs"]["writes"]["publish"]["row"].update({"scope": "planet"}))
    assert any(p.startswith("L6") and "`planet`" in p for p in got), got


def test_an_addressed_row_is_confirmed_even_entered_on_the_persons_own_surface(reg) -> None:
    got = planted(reg, lambda b: one_step(b, "tell"))
    assert any(p.startswith("L6") and "`tell`" in p and "CC's table says true" in p for p in got), got


def test_an_addressed_row_states_self(reg) -> None:
    got = planted(reg, lambda b: b["inputs"]["writes"]["tell"]["row"].update({"scope": "community"}))
    assert any("addressed to one recipient" in p and "`scope: self`" in p for p in got), got


def test_addressed_is_true_or_false(reg) -> None:
    got = planted(reg, lambda b: b["inputs"]["writes"]["tell"]["row"].update({"addressed": "yes"}))
    assert any("`row.addressed:` must be true or false" in p for p in got), got


@pytest.mark.parametrize("brk, write", [("commons_one_scope", "publish"), ("addressed_as_self", "tell")])
def test_the_scope_breaks_are_refused(reg, brk, write) -> None:
    """With the break on, the clean card's confirmed write reads as one that does not widen: the two readings differ."""
    got = under(brk, lambda: problems(c.draft8_card(), reg))
    assert any(p.startswith("L6") and f"`{write}`" in p and "CC's table says false" in p for p in got), got


def test_a_scope_pill_names_each_scope_by_its_own_name() -> None:
    assert [c.pill(s) for s in c.SCOPES] == list(c.SCOPES) and len(c.SCOPES) == 7
    assert set(c.COMMONS) == {"species", "biosphere", "federation"}
    with pytest.raises(c.CardError):
        c.pill("planet")
    folded = under("pill_folds_commons", lambda: [c.pill(s) for s in c.SCOPES])
    assert folded != list(c.SCOPES) and folded.count("federation") == 3


# ── L3: a read asked again ───────────────────────────────────────────────────

def test_a_read_asked_again_keeps_what_it_holds_and_goes_stale_unanswered(reg) -> None:
    m = c.Model("CSD-000", c.draft8_card(), reg)
    ex = c.Explorer(m)
    block = m.instances[0]
    s = ex.initial({"platform": "desktop"})
    s = ex.apply({"ask": "feed"}, s)[0]
    s = next(t for label, t in ex.successors(s) if label == "feed answered (kind=some)")
    assert ex.draw(s, block) == (["populated"], False)
    s = ex.apply({"reask": "feed"}, s)[0]
    assert ex.draw(s, block) == (["populated"], False) and ex.again(s, "feed")
    stale = next(t for label, t in ex.successors(s) if label == "feed, asked again, gets no answer")
    assert ex.draw(stale, block) == (["populated"], True)
    fresh = next(t for label, t in ex.successors(ex.apply({"reask": "feed"}, stale)[0])
                 if label == "feed, asked again, answered (kind=nothing)")
    assert ex.draw(fresh, block) == (["empty"], False)
    assert ex.draw(ex.apply({"drop": ["feed"]}, stale)[0], block) == (["idle"], False)
    assert ex.draw(ex.apply({"ask": "feed"}, stale)[0], block) == (["loading"], False)


def test_a_failed_read_asked_again_stays_an_error(reg) -> None:
    m = c.Model("CSD-000", c.draft8_card(), reg)
    ex = c.Explorer(m)
    block = m.instances[0]
    s = ex.apply({"ask": "feed"}, ex.initial({"platform": "ios"}))[0]
    s = next(t for label, t in ex.successors(s) if label == "feed fails")
    s = ex.apply({"reask": "feed"}, s)[0]
    assert ex.draw(s, block) == (["error"], False)
    s = next(t for label, t in ex.successors(s) if label == "feed, asked again, gets no answer")
    assert ex.draw(s, block) == (["error"], False)


def test_the_explorer_draws_what_cc_reads_over_every_sequence_of_six(reg) -> None:
    assert c.reread_disagreements(reg) == []


@pytest.mark.parametrize("brk", ["reread_as_loading", "stale_unmarked", "freshness_kept"])
def test_the_reread_breaks_are_refused(reg, brk) -> None:
    assert under(brk, lambda: c.reread_disagreements(reg)), brk


def test_the_reference_reading_is_ccs() -> None:
    """`read_truth` on the sequences CC's text states in words (CSD/5 section 5, L3)."""
    a, r, ok, no, d = ("ask", None), ("reask", None), ("answer", "some"), ("fail", None), ("drop", None)
    assert c.read_truth([]) == ("idle", False)
    assert c.read_truth([r]) == ("loading", False)                       # from idle a reask is an ask
    assert c.read_truth([a, ok, r]) == ("populated", False)              # never `loading` over a held answer
    assert c.read_truth([a, ok, r, no]) == ("populated", True)           # stale
    assert c.read_truth([a, ok, r, no, r, ok]) == ("populated", False)   # until a re-read is answered
    assert c.read_truth([a, ok, r, no, d]) == ("idle", False)            # or the answer is let go
    assert c.read_truth([a, no, r]) == ("error", False)                  # a failed read stays failed
    assert c.read_truth([a, ok, a]) == ("loading", False)                # an ask drops what was held


def test_loading_drawn_over_a_held_answer_fails(reg) -> None:
    def busy(b):
        b["inputs"]["local"]["busy"] = {"type": "bool"}
        inst(b, "refresh")["effect"] = [{"set": {"busy": True}}, {"reask": "feed"}]
        b["view"]["instances"][0]["states"]["loading"] = "feed = pending or busy"
    got = planted(reg, busy)
    assert any(p.startswith("L3") and "reread_as_loading" in p for p in got) \
        or any(p.startswith("L2") for p in got), got
    assert any(p.startswith("L3") and "shows `loading` while the read `feed` is" in p for p in got), got


def test_a_stale_answer_drawn_with_no_state_block_fails(reg) -> None:
    got = planted(reg, lambda b: b["view"]["instances"][0].update({"present": "feed != ok or feed.kind = nothing"}))
    assert any(p.startswith("L3") and "stale_unmarked" in p and "newest" in p for p in got), got


def test_a_reask_that_never_asks_again_fails(reg) -> None:
    got = planted(reg, lambda b: inst(b, "refresh").update({"present": "feed = pending"}))
    assert any(p.startswith("L9") and "never asked again" in p for p in got), got
    assert any(p.startswith("L9") and "never draws `freshness`" in p for p in got), got


def test_only_a_read_asked_again_has_a_freshness_tag(reg) -> None:
    m = c.Model("CSD-000", c.draft8_card(), reg)
    assert m.reasked == {"feed"} and "state_selftest_feed__freshness" in m.all_tags()
    b = c.draft8_card()
    b["acts"]["acts"] = [a for a in b["acts"]["acts"] if a["id"] != "refresh"]
    m2 = c.Model("CSD-000", b, reg)
    assert m2.reasked == set() and not any(t.endswith("__freshness") for t in m2.all_tags())
    assert not any("?" in n for n in m2.slots) and any(n == "feed?stale" for n in m.slots)


def test_a_reask_of_something_that_is_no_read_fails(reg) -> None:
    got = planted(reg, lambda b: inst(b, "refresh").update({"effect": [{"reask": "body"}]}))
    assert any("asks `body`, which is not a read" in p for p in got), got


# ── L3: the refusals a write lists ───────────────────────────────────────────

def _join(b: dict) -> dict:
    return inst(b, "join")["effect"][0]


@pytest.mark.parametrize("what, mutate, want", [
    ("a plain list", lambda b: _join(b).update({"on_refused": [{"set": {"said": "other"}}]}), "found a list"),
    ("a missing id", lambda b: _join(b)["on_refused"].pop("room.taken"), "exactly one entry per listed id"),
    ("an extra id", lambda b: _join(b)["on_refused"].update({"room.closed": []}), "room.closed"),
    ("no `other`", lambda b: _join(b)["on_refused"].pop("other"), "exactly one entry per listed id"),
    ("a mapping with no list", lambda b: b["inputs"]["writes"]["join"].pop("refusals"),
     "is a mapping and it lists no `refusals:`"),
    ("`other` listed", lambda b: b["inputs"]["writes"]["join"].update({"refusals": ["room.full", "other"]}),
     "must be a list of reason ids"),
    ("an id listed twice", lambda b: b["inputs"]["writes"]["join"].update({"refusals": ["room.full", "room.full"]}),
     "must be a list of reason ids"),
    ("no answer drawn as a listed refusal", lambda b: _join(b).update({"on_fail": [{"set": {"said": "full"}}]}),
     "exactly as it draws the refusal `room.full`"),
    ("no answer drawn as `other`", lambda b: _join(b).update({"on_fail": [{"set": {"said": "other"}}]}),
     "exactly as it draws the refusal `other`"),
])
def test_the_shape_of_listed_refusals(reg, what, mutate, want) -> None:
    got = [p for p in planted(reg, mutate) if p.startswith("L3")]
    assert any(want in p for p in got), (what, got)


def test_each_listed_refusal_is_its_own_branch(reg) -> None:
    m = c.Model("CSD-000", c.draft8_card(), reg)
    ex = c.Explorer(m)
    s = ex.initial({"platform": "web"})
    issue = next(i for i in m.instances if i["id"] == "join")["effect"][0]
    said = {t[ex.ix["said"]] for t in ex.apply(issue, s)}
    assert said == {"done", "full", "taken", "other", "failed"}


def test_a_refusal_takes_the_entry_of_its_own_reason() -> None:
    assert c.refusal_entry([], "room.full") == "refused"
    assert c.refusal_entry(["room.full", "room.taken"], "room.taken") == "room.taken"
    assert c.refusal_entry(["room.full", "room.taken"], "room.closed") == "other"
    assert c.refusal_entry(["room.full", "room.taken"], None) == "other"
    assert under("refusal_remedy_crossed", lambda: c.refusal_entry(["room.full", "room.taken"], "room.taken")) == "room.full"


def test_the_break_that_crosses_refusals_is_refused(reg) -> None:
    got = under("refusal_remedy_crossed", lambda: problems(c.draft8_card(), reg))
    assert any(p.startswith("L9") and ("said_taken" in p or "said_other" in p) for p in got), got


def test_the_cases_of_a_write_that_lists_refusals(reg) -> None:
    ids = {x["id"] for x in c.derive_cases(c.Model("CSD-000", c.draft8_card(), reg))}
    assert {"CSD-000 join=refused:room.full", "CSD-000 join=refused:room.taken", "CSD-000 join=refused:other"} <= ids
    assert "CSD-000 join=refused" not in ids and "CSD-000 join=failed" in ids
    assert "CSD-000 tell=refused" in ids                       # a write that lists none keeps its one case


# ── the context key `platform` ───────────────────────────────────────────────

def test_platform_is_context_with_the_registrys_values(reg) -> None:
    got = planted(reg, lambda b: inst(b, "on_a_computer").update({"present": "platform = watch"}))
    assert any(p.startswith("L8") and "`platform`" in p for p in got), got


# ── every break of the draft is named by a failure here ──────────────────────

def test_every_break_of_draft_8_is_refused_by_this_tool(reg) -> None:
    clean = problems(c.draft8_card(), reg)
    assert clean == []
    seen = {
        "commons_one_scope": under("commons_one_scope", lambda: problems(c.draft8_card(), reg)),
        "addressed_as_self": under("addressed_as_self", lambda: problems(c.draft8_card(), reg)),
        "pill_folds_commons": under("pill_folds_commons", lambda: [s for s in c.SCOPES if c.pill(s) != s]),
        "reread_as_loading": under("reread_as_loading", lambda: problems(c.draft8_card(), reg)),
        "stale_unmarked": under("stale_unmarked", lambda: problems(c.draft8_card(), reg)),
        "freshness_kept": under("freshness_kept", lambda: c.reread_disagreements(reg)),
        "refusal_remedy_crossed": under("refusal_remedy_crossed", lambda: problems(c.draft8_card(), reg)),
    }
    assert set(seen) == set(DRAFT8_BREAKS)
    assert all(seen.values()), {k: bool(v) for k, v in seen.items()}
