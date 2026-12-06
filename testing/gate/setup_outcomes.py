"""The setup wizard's COMPLETE screen, graded step by step.

WHY. On a 0.6 (edition 2) node two day-one steps went wrong -- trace consent called a
canonical-servers route, and the age step POSTed `/v1/self/age`, which 0.6 does not mount
(a bare 404) -- and the live sign-off passed, because it graded SCREEN PROGRESSION (the app
reached Interact), not each step's outcome. COMPLETE says how every follow-up step ended, in
`txt_setup_note_<step>` (SetupScreen.kt, `SetupStepNote`): its text is `done` for a step that
did, otherwise the node's reason id or the outcome kind (`refused`, `not_served`, `failed`,
`not_granted`, ...). A step that needs no note draws no tag.

So the run FAILS unless every note present reads as done / recorded / granted, or is listed in
`EXPECTED` for the node's edition below. `not_served` (a bare 404) is never expected: a route the
server does not mount is a defect, not an outcome (check_csd5's unmounted-route rule, and
packaging/check_server_routes.py, say the same from the card and the route list).

The edition comes from CIRIS_NODE_EDITION (1 or 2). Unset means UNKNOWN, and unknown expects
nothing: it is the strictest reading, not a free pass.
"""
from __future__ import annotations

import os

STEPS = ("mint", "age", "announce", "trace", "capture", "anchor", "analysis")
NOTE_PREFIX = "txt_setup_note_"
OK_TEXTS = frozenset({"done", "recorded", "granted"})

#: edition -> step -> the note texts a run on that edition may legitimately end in. Every entry
#: cites the card that says so; an entry nobody can cite is a defect being excused.
EXPECTED: dict[int, dict[str, frozenset[str]]] = {
    1: {},
    # The age step had an allowance here (501 `self.age_awaits_persist`) until ciris-server
    # e06b8e71 / persist 62.0.5 made `POST /v1/self/age` real (200 {stated, row, scope: "self"}).
    # Seen on that wheel: POST {band} -> 200, GET -> 200 {band, of, source}.
    2: {},
}


class SetupOutcomeError(AssertionError):
    """A setup step ended in an outcome nobody declared. A failure, never a skip."""


def node_edition() -> int | None:
    v = os.environ.get("CIRIS_NODE_EDITION", "").strip()
    if v in ("1", "2"):
        return int(v)
    if v:
        raise SetupOutcomeError(f"CIRIS_NODE_EDITION={v!r}: expected 1 or 2")
    return None


def read_notes(tree) -> dict[str, str]:
    """{step: note text} for every `txt_setup_note_<step>` on screen."""
    out = {}
    for e in tree:
        tag = getattr(e, "test_tag", "")
        if tag.startswith(NOTE_PREFIX):
            out[tag[len(NOTE_PREFIX):]] = (getattr(e, "text", None) or "").strip()
    return out


def check_step_outcomes(tree, edition: int | None, expected=None) -> dict[str, str]:
    """Raise SetupOutcomeError unless every note is ok or expected for `edition`. Returns the notes."""
    table = (EXPECTED if expected is None else expected).get(edition, {}) if edition else {}
    notes = read_notes(tree)
    bad = []
    for step, text in sorted(notes.items()):
        if step not in STEPS:
            bad.append(f"{step}: an unknown setup note ({text!r}); the table knows {STEPS}")
        elif text.lower() in OK_TEXTS or text in table.get(step, frozenset()):
            continue
        else:
            bad.append(f"{step}: {text or '(no text)'!r}")
    if bad:
        raise SetupOutcomeError(
            f"setup reached COMPLETE with step outcome(s) nobody expected on edition "
            f"{edition if edition else 'unknown (set CIRIS_NODE_EDITION)'}: " + "; ".join(bad)
            + ". Reaching the next screen is not the same as the step working.")
    return notes
