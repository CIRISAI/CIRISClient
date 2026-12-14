"""A release build never enters test mode from outside the app (CIRISClient#473).

On a person's own phone the RELEASE app sent the grey-bar test pattern and a
440 Hz tone into a video call, and listened on 9091, because
`/data/local/tmp/ciris_test_mode` was on the device: a 0-byte file left months
earlier. `AndroidTestAutomationServer.isTestModeEnabled()` honoured it on every
build.

The decision itself is tested in Kotlin (`TestModeGateTest`, commonTest). What
that cannot see is the WIRING: an Android or iOS source that reads the file or
the variable beside the gate, a gate asked with this library's build type in
place of the running app's flag, or an automation server bound wider than
loopback. Those are facts about the source, so this reads the source, with
comments stripped first (a check that finds its own explanation passes on
nothing; see test_platform_automation_wiring.py).
"""

from __future__ import annotations

import pathlib
import re

import pytest

CLIENT = pathlib.Path(__file__).resolve().parents[1] / "client"
SHARED = CLIENT / "shared" / "src"

#: Where a switch outside the app must not be read except through the gate.
#: Desktop is not here on purpose: its environment variable is the local
#: user's own decision on their own machine, and stays.
GATED_TREES = ("shared/src/androidMain", "shared/src/iosMain", "shared/src/iosArm64Main",
               "shared/src/iosSimulatorArm64Main", "androidApp/src")

#: The names of the switches. Their only home is TestModeGate (commonMain).
SWITCH_NAMES = ("ciris_test_mode", "CIRIS_TEST_MODE")

ANDROID_SERVER = SHARED / "androidMain/kotlin/ai/ciris/mobile/shared/testing/TestAutomationServer.android.kt"
ANDROID_RUNNING_APP = SHARED / "androidMain/kotlin/ai/ciris/mobile/shared/testing/RunningApp.android.kt"
ANDROID_ACTUAL = SHARED / "androidMain/kotlin/ai/ciris/mobile/shared/platform/TestAutomation.android.kt"
IOS_SERVER = SHARED / "iosMain/kotlin/ai/ciris/mobile/shared/testing/TestAutomationServer.ios.kt"
IOS_MODE = SHARED / "iosMain/kotlin/ai/ciris/mobile/shared/testing/IosTestMode.kt"
IOS_ACTUAL = SHARED / "iosMain/kotlin/ai/ciris/mobile/shared/platform/TestAutomation.ios.kt"
DESKTOP_SERVER = CLIENT / "desktopApp/src/main/kotlin/ai/ciris/desktop/testing/TestAutomationServer.kt"
GATE = SHARED / "commonMain/kotlin/ai/ciris/mobile/shared/testing/TestModeGate.kt"


def code(text: str) -> str:
    """Kotlin with its comments removed (block, then line; `://` in a URL is not a comment)."""
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"(?<!:)//[^\n]*", "", text)


def read(path: pathlib.Path) -> str:
    return code(path.read_text(encoding="utf-8"))


def function_body(source: str, signature: str) -> str:
    """The text of one function, from its signature to the next `fun ` or the end."""
    start = source.find(signature)
    assert start >= 0, f"no `{signature}` in the source: the check is reading the wrong file"
    rest = source[start + len(signature):]
    end = re.search(r"\n\s*(?:(?:private|internal|actual|override)\s+)*fun\s", rest)
    return rest[: end.start()] if end else rest


def stray_switch_reads(trees: dict[str, str]) -> list[str]:
    """`path: name` for every switch name in code under the gated trees."""
    return [f"{path}: {name}" for path, text in sorted(trees.items()) for name in SWITCH_NAMES if name in code(text)]


def gated_sources() -> dict[str, str]:
    out = {}
    for tree in GATED_TREES:
        for path in (CLIENT / tree).rglob("*.kt"):
            out[str(path.relative_to(CLIENT))] = path.read_text(encoding="utf-8")
    assert out, "no Kotlin under the gated trees: the check is reading the wrong place"
    return out


def test_no_android_or_ios_source_reads_a_switch_beside_the_gate():
    assert stray_switch_reads(gated_sources()) == []


def test_the_gate_names_the_file_the_harness_arms():
    from testing.gate import bringup

    gate = read(GATE)
    assert f'ANDROID_SENTINEL = "{bringup.ANDROID_TEST_SENTINEL}"' in gate
    # Debuggable first, for everyone: the host's own force is no exception on a release build.
    assert "debuggable() && (hostForced || switches.any { it.isOn() })" in gate


def test_android_asks_the_running_app_not_the_library():
    body = function_body(read(ANDROID_SERVER), "fun isTestModeEnabled()")
    assert "TestModeGate.enabled(" in body
    assert "debuggable = RunningApp::isDebuggable" in body
    assert "hostForced = forceTestMode" in body
    # Nothing else decides: no file, no property and no second return in the function.
    for stray in ("File(", "getenv", "getProperty", "return true"):
        assert stray not in body, f"isTestModeEnabled() decides with `{stray}` beside the gate"

    running_app = read(ANDROID_RUNNING_APP)
    assert "ApplicationInfo.FLAG_DEBUGGABLE" in running_app
    assert "applicationInfo" in running_app
    # The library is one release AAR inside hosts of both kinds; its own build type says nothing.
    assert "BuildConfig" not in running_app
    # Unknown is not debuggable.
    assert "?: return false" in running_app


def remembered_yes_bypasses(body: str) -> bool:
    """`TestAutomationState.isEnabled` is a public var; an `isEnabled()` that returns on it answers beside the gate."""
    return re.search(r"if\s*\(\s*TestAutomationState\.isEnabled\s*\)\s*return\s+true", body) is not None


def test_androids_actual_goes_through_the_server_s_one_answer():
    body = function_body(read(ANDROID_ACTUAL), "actual fun isEnabled()")
    assert "AndroidTestAutomationServer.isTestModeEnabled()" in body
    assert not remembered_yes_bypasses(body)
    # The remembered yes is the host's force, asked through the gate.
    server = function_body(read(ANDROID_SERVER), "fun isTestModeEnabled()")
    assert "hostForced = forceTestMode || TestAutomationState.isEnabled" in server


def test_ios_honours_the_variable_on_a_simulator_or_development_build_only():
    mode = read(IOS_MODE)
    assert "fun debuggable(): Boolean = builtForSimulator || developmentSigned" in mode
    assert "TestModeGate.enabled(hostForced = TestAutomationState.isEnabled, debuggable = ::debuggable" in mode
    assert "TestModeGate.provisionAllowsDebugging(" in mode
    # The simulator answer is the compiler target's, never the environment's.
    assert "SIMULATOR" not in mode
    targets = {
        "iosArm64Main": "false",
        "iosSimulatorArm64Main": "true",
    }
    for source_set, answer in targets.items():
        actual = read(SHARED / source_set / "kotlin/ai/ciris/mobile/shared/testing/BuiltForSimulator.kt")
        assert f"internal actual val builtForSimulator: Boolean = {answer}" in actual

    actual = function_body(read(IOS_ACTUAL), "actual fun isEnabled()")
    assert "IosTestMode.enabled()" in actual
    assert not remembered_yes_bypasses(actual)
    start = function_body(read(IOS_SERVER), "fun startIfEnabled()")
    # The server and the A/B variants live inside the one test-mode branch (test_ux_variants_hook.py finds the same).
    branch = re.search(r"if \(IosTestMode\.enabled\(\)\) \{(.*?)\n\s*\} else \{(.*)", start, re.S)
    assert branch, "startIfEnabled has no `if (IosTestMode.enabled()) { ... } else { ... }`"
    for inside in ("IOSTestAutomationServer(port)", "UxVariants.load("):
        assert inside in branch.group(1), f"{inside} is not inside the test-mode branch"
        assert inside not in branch.group(2), f"{inside} is also outside the test-mode branch"


#: What each server's bind must say, and what it must not.
BINDS = {
    "android": (ANDROID_SERVER, 'embeddedServer(CIO, port = port, host = "127.0.0.1")'),
    "desktop": (DESKTOP_SERVER, 'embeddedServer(CIO, port = port, host = "127.0.0.1")'),
    "ios": (IOS_SERVER, "addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK.toUInt())"),
}
WIDE = ("0.0.0.0", "INADDR_ANY", '"::"', "in6addr_any")


def bind_problems(source: str, loopback: str) -> list[str]:
    source = code(source)
    found = [] if loopback in source else [f"does not bind loopback (`{loopback}`)"]
    found += [f"names a wide address: {w}" for w in WIDE if w in source]
    if len(re.findall(r"embeddedServer\(", source)) > 1 or len(re.findall(r"\bbind\(", source)) > 1:
        found.append("binds more than once")
    return found


@pytest.mark.parametrize("platform", sorted(BINDS))
def test_the_automation_server_binds_loopback_only(platform):
    path, loopback = BINDS[platform]
    assert bind_problems(path.read_text(encoding="utf-8"), loopback) == []


def test_wasm_has_no_test_mode_and_no_server():
    actual = read(SHARED / "wasmJsMain/kotlin/ai/ciris/mobile/shared/platform/TestAutomation.wasmJs.kt")
    assert "actual fun isEnabled(): Boolean = false" in actual


# ── The checks go red on the defects they are for ───────────────────────────

def test_the_stray_read_check_fails_on_the_old_android_code():
    old = '''
    fun isTestModeEnabled(): Boolean {
        if (forceTestMode) return true
        if (java.io.File("/data/local/tmp/ciris_test_mode").exists()) return true
        return System.getenv("CIRIS_TEST_MODE")?.lowercase() in listOf("true", "1", "yes")
    }
    '''
    found = stray_switch_reads({"shared/src/androidMain/Old.kt": old})
    assert found == ["shared/src/androidMain/Old.kt: ciris_test_mode", "shared/src/androidMain/Old.kt: CIRIS_TEST_MODE"]


def test_the_remembered_yes_check_fails_on_the_old_actual():
    old = """
        if (TestAutomationState.isEnabled) return true
        val enabled = AndroidTestAutomationServer.isTestModeEnabled()
        if (enabled) TestAutomationState.isEnabled = true
        return enabled
    """
    assert remembered_yes_bypasses(old)
    assert not remembered_yes_bypasses("if (enabled) TestAutomationState.isEnabled = true\nreturn enabled")


def test_the_stray_read_check_ignores_a_comment_that_names_a_switch():
    assert stray_switch_reads({"a.kt": "// CIRIS_TEST_MODE is read by the gate\n/* ciris_test_mode */\nval x = 1\n"}) == []


def test_the_bind_check_fails_on_a_wide_bind():
    _, loopback = BINDS["android"]
    wide = 'server = embeddedServer(CIO, port = port, host = "0.0.0.0") {}'
    found = bind_problems(wide, loopback)
    assert any("does not bind loopback" in f for f in found)
    assert any("0.0.0.0" in f for f in found)
    assert bind_problems("addr.sin_addr.s_addr = htonl(INADDR_ANY.toUInt())", BINDS["ios"][1])
