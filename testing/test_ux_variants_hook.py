"""The app side of the harness's A/B arm B (`ab_variant: CIRIS_VARIANT_<NAME>=<value>`): each platform hands its
launch arguments to UxVariants.load behind its test-mode gate, and every /state reports them. Parsed with `re`, per
AGENTS.md; the behaviour is the Kotlin UxVariantsTest, and the launch side is test_platform_host.py."""

from __future__ import annotations

import re
from pathlib import Path

CLIENT = Path(__file__).resolve().parents[1] / "client"


def _read(rel: str) -> str:
    return (CLIENT / rel).read_text(encoding="utf-8")


def test_each_platform_loads_the_variants_only_where_test_mode_is_known():
    desk = _read("desktopApp/src/main/kotlin/ai/ciris/desktop/Main.kt")
    m = re.search(r"if \(TestAutomationServer\.isTestModeEnabled\(\)\) \{(.*?)\n    \} else", desk, re.S)
    assert m and "UxVariants.load(System.getenv(), testMode = true)" in m.group(1), "desktop: inside the test-mode branch"
    android = _read("androidApp/src/main/kotlin/ai/ciris/mobile/MainActivity.kt")
    assert re.search(r"UxVariants\.load\(.*?testMode = AndroidTestAutomationServer\.isTestModeEnabled\(\)", android, re.S)
    ios = _read("shared/src/iosMain/kotlin/ai/ciris/mobile/shared/testing/TestAutomationServer.ios.kt")
    # The branch's condition is the one gate since CIRISClient#473 (IosTestMode: the variable, on a simulator or
    # development-signed build only); it was the variable alone. Same branch, same meaning: the load is inside it,
    # and it is the only load in the file.
    m = re.search(r"if \(IosTestMode\.enabled\(\)\) \{(.*?)\n            \}", ios, re.S)
    assert m and "UxVariants.load(" in m.group(1), "iOS: inside startIfEnabled's test-mode branch"
    assert ios.count("UxVariants.load(") == 1, "iOS: a second load outside the test-mode branch"


def test_the_pretend_call_is_read_where_test_mode_is_known_and_nowhere_else():
    """A call drawn from figures (CSD-134 §2.8) never stands in a person's app: one host reads for it, in that same
    branch, and the reader itself takes nothing without test mode (PretendCallTest)."""
    desk = _read("desktopApp/src/main/kotlin/ai/ciris/desktop/Main.kt")
    m = re.search(r"if \(TestAutomationServer\.isTestModeEnabled\(\)\) \{(.*?)\n    \} else", desk, re.S)
    assert m and "PretendCall.load(System.getenv(), testMode = true)" in m.group(1), "desktop: inside the test-mode branch"
    loads = [p for p in CLIENT.glob("*/src/*[mM]ain*/**/*.kt") if "PretendCall.load(" in p.read_text(encoding="utf-8")]
    assert [p.name for p in loads] == ["Main.kt"] and desk.count("PretendCall.load(") == 1, loads


def test_every_state_reports_the_variants():
    shared = _read("shared/src/commonMain/kotlin/ai/ciris/mobile/shared/testing/TestAutomationHandler.kt")
    assert "variants = UxVariants.reported()" in shared, "Android and iOS answer /state through the shared handler"
    desk = _read("desktopApp/src/main/kotlin/ai/ciris/desktop/testing/TestAutomationServer.kt")
    assert "variants = ai.ciris.mobile.shared.testing.UxVariants.reported()" in desk, "desktop builds its own /state"


def test_the_demo_variant_is_known_and_absent_means_control():
    src = _read("shared/src/commonMain/kotlin/ai/ciris/mobile/shared/testing/UxVariants.kt")
    assert 'const val DEMO = "DEMO"' in src and 'const val CONTROL = "control"' in src
    assert re.search(r"if \(!testMode\) \{\s*values = emptyMap\(\)", src)
