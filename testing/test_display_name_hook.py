"""The app side of the harness's `display_name` part: POST /display-name on all three automation servers, through
the one shared handler that asks test mode itself. Parsed with `re`, per AGENTS.md; the behaviour (test mode only,
never what reaches the node) is the Kotlin test TestDisplayNameTest, and the part through the engine is
test_harness_stills.py."""

from __future__ import annotations

import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "client"
SERVERS = {
    "desktop": ROOT / "desktopApp/src/main/kotlin/ai/ciris/desktop/testing/TestAutomationServer.kt",
    "android": ROOT / "shared/src/androidMain/kotlin/ai/ciris/mobile/shared/testing/TestAutomationServer.android.kt",
    "ios": ROOT / "shared/src/iosMain/kotlin/ai/ciris/mobile/shared/testing/TestAutomationServer.ios.kt",
}
SHARED = ROOT / "shared/src/commonMain/kotlin/ai/ciris/mobile/shared"


def test_every_server_routes_display_name_to_the_shared_handler():
    for name, path in SERVERS.items():
        text = path.read_text(encoding="utf-8")
        assert re.search(r'"/display-name"', text), name
        assert "handleDisplayName(" in text, f"{name} answers /display-name without the shared handler"


def test_the_handler_and_the_override_ask_test_mode_themselves():
    handler = (SHARED / "testing/TestAutomationHandler.kt").read_text(encoding="utf-8")
    body = re.search(r"fun handleDisplayName\((.*?)\n    \}", handler, re.S)
    assert body and "TestAutomation.isEnabled()" in body.group(1) and "TestDisplayName.apply(" in body.group(1)
    over = (SHARED / "testing/TestDisplayName.kt").read_text(encoding="utf-8")
    assert 'if (!testMode) return "not_test_mode' in over
    assert re.search(r"fun shown\(.*?\)[^=]*=\s*\n?\s*if \(testMode\)", over, re.S)


def test_nothing_that_reaches_the_node_reads_the_override():
    """OwnNameSync PUTs `ownOf`; the rename's draft and PUT are the view model's. None may read TestDisplayName."""
    for rel in ("ceg/OwnNameSync.kt", "viewmodels/OwnIdentityViewModel.kt", "viewmodels/SetupViewModel.kt"):
        assert "TestDisplayName" not in (SHARED / rel).read_text(encoding="utf-8"), rel
    fmt = (SHARED / "ceg/Formatters.kt").read_text(encoding="utf-8")
    assert re.search(r"fun ownOf\(keyId: String\): String\? = own\[keyId\]\n", fmt), "ownOf must stay the stored name"
    for p in SHARED.rglob("*.kt"):
        if "TestDisplayName.apply(" in p.read_text(encoding="utf-8"):
            assert p.name in ("TestAutomationHandler.kt", "TestDisplayName.kt"), p
