"""A first run that ends owned ends on the shell, not on Startup (client 0.6.19).

On Windows, macOS and Android the `end` still of a first run was taken on the startup screen ("LOADING SERVICES"):
the plan's last step is Apply's own act or the node's answer, and the app was still on its way to the shell. iOS, which
is quicker there, ended on Chats (CIRISAgent runs 50667551922 and 50675152654). The engine waits for a destination's
`ends_on:` before it takes the `end` still (ciris-harness first_run `_land`), so each destination that ends with the
app signed in names a tag the signed-in shell draws, under both shells.
"""
from __future__ import annotations

import re
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[1]
OVERLAY = ROOT / "testing/gate/case_overlays/destinations/first_run.yaml"
SHELL = ROOT / "client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/shell"
NAV = ROOT / "client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/nav/CirclesNav.kt"

#: The destinations that end with the app signed in on this device. `not_claimed` ends with no owner (Login).
SIGNED_IN = ("new_id", "new_id_with_agent", "add_device")


def _stop_tag() -> str:
    m = re.search(r'const val STOP_TAG = "([a-z_]+)"', NAV.read_text(encoding="utf-8"))
    assert m, "CirclesNav.STOP_TAG is not where this test reads it"
    return m.group(1)


def test_every_signed_in_first_run_ends_on_the_shell():
    dests = yaml.safe_load(OVERLAY.read_text(encoding="utf-8"))["destinations"]
    for name in SIGNED_IN:
        ends_on = dests[name].get("ends_on")
        assert ends_on, f"{name}: no `ends_on:`, so the `end` still is taken wherever the app is after the last step"
        assert ends_on["tag"] == _stop_tag(), f"{name}: ends on {ends_on['tag']!r}, not the shell's stop"
    assert "ends_on" not in dests["not_claimed"], "a first run with no owner does not land on the signed-in shell"


def test_the_tag_is_drawn_by_both_shells():
    """`destination_chats` is the destinations shell's alone; a leg under CIRIS_VARIANT_SHELL=circles would never land.
    The stop is in both shells' top bars, in every destination (CSD-145, CSD-149)."""
    for shell in ("DestinationsShell.kt", "CirclesShell.kt"):
        assert "CirclesNav.STOP_TAG" in (SHELL / shell).read_text(encoding="utf-8"), f"{shell} draws no stop"
