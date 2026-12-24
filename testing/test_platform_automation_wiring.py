"""Every mobile platform must actually START its automation server (CIRISClient#31).

`CIRISApp` calls `startTestAutomationServer()` on every non-desktop platform once
test mode is armed. That is an `expect fun`, so each target supplies an `actual`
— and Android's was:

    actual fun startTestAutomationServer() {
        // TODO: Android test automation server (Ktor CIO)
        // For now, no-op — Android uses adb + Espresso for UI testing
    }

The comment was out of date by an entire implementation:
`AndroidTestAutomationServer` is a complete Ktor CIO server with routes, a
readiness thread, an idempotent `start()` and a `stop()`. Only the call was
missing, and nothing failed loudly — a no-op `actual` compiles perfectly.

What it cost: the five-platform gate's Android leg installed the APK, armed the
sentinel, forwarded the port, launched the app, and then waited its full 120s for
a server nobody had started. The error it reported —

    GET /health -> Remote end closed connection without response

— is adb accepting on the HOST socket and finding nothing on the device, which
is precisely the confusion `bringup.py`'s invariant 3 exists to name. So the leg
could never pass, and the reason was a TODO rather than anything about the app.

Parsed with `re` rather than compiled, per AGENTS.md: a readiness check that
needs a build has already lost — and this one additionally needs an Android SDK,
which not every developer machine has (mine does not, which is why this file
exists instead of a compile).
"""

from __future__ import annotations

import pathlib
import re

import pytest

SHARED = pathlib.Path(__file__).resolve().parents[1] / "client" / "shared" / "src"

#: The mobile targets whose `actual` must start a server. Desktop is excluded on
#: purpose: it starts its own from `Main.kt` before Compose, which is why
#: `CIRISApp` guards the call with `!isDesktop()`.
PLATFORMS = {
    "androidMain": "AndroidTestAutomationServer",
    "iosMain": "IOSTestAutomationServer",
}


def _actual_body(source_set: str) -> str:
    """The body of `actual fun startTestAutomationServer()` for one target."""
    hits = list((SHARED / source_set).rglob("Platform.*.kt"))
    assert hits, f"no Platform actual file under {source_set}"
    for path in hits:
        text = path.read_text(encoding="utf-8")
        m = re.search(
            r"actual fun startTestAutomationServer\(\)\s*\{(.*?)\n\}",
            text,
            re.S,
        )
        if m:
            return m.group(1)
    pytest.fail(f"{source_set} declares no actual startTestAutomationServer()")


@pytest.mark.parametrize("source_set,server", sorted(PLATFORMS.items()))
def test_the_actual_starts_the_server_it_has(source_set, server):
    body = _actual_body(source_set)
    # COMMENTS STRIPPED FIRST. The stub's body was entirely comments naming the
    # server it did not start, so a substring match over the raw body would have
    # found the name and passed — the same trap that caught three checks today
    # (a version regex matching the comment explaining the version, a CIRIS_HOME
    # guard passing on a mention, and an XCFramework task guard finding the task
    # name in the paragraph about it).
    code = "\n".join(
        ln for ln in body.splitlines()
        if ln.strip() and not ln.strip().startswith("//")
    )
    assert f"{server}.startIfEnabled()" in code, (
        f"{source_set}'s actual does not start {server} — it compiles, and the "
        f"gate then waits its whole budget for a server nobody launched. Body:\n{code!r}"
    )


@pytest.mark.parametrize("source_set", sorted(PLATFORMS))
def test_the_actual_is_not_an_empty_stub(source_set):
    """A no-op `actual` is the failure mode: it satisfies the compiler and nothing else."""
    body = _actual_body(source_set)
    code = [
        ln for ln in body.splitlines()
        if ln.strip() and not ln.strip().startswith("//")
    ]
    assert code, f"{source_set}'s startTestAutomationServer() is a comment-only stub"


# ── The reconfigure hold must ask a LIVENESS endpoint (CIRISClient#52) ────────

CIRISAPP = SHARED / "commonMain" / "kotlin" / "ai" / "ciris" / "mobile" / "shared" / "CIRISApp.kt"


def _is_node_reachable_body() -> str:
    text = CIRISAPP.read_text(encoding="utf-8")
    m = re.search(
        r"private suspend fun isNodeReachable\(nodeBaseUrl: String\): Boolean \{(.*?)\n\}",
        text,
        re.S,
    )
    assert m, "isNodeReachable() not found — the hold's liveness probe moved"
    return "\n".join(
        ln for ln in m.group(1).splitlines()
        if ln.strip() and not ln.strip().startswith("//")
    )


def test_the_hold_probes_liveness_not_identity():
    """`/v1/identity` is a question about node STATE, not about whether it is up.

    Using it to end the post-setup hold trapped macOS for 180 polls while the
    supervisor's /health probe reported the same node healthy throughout.

    This guard exists because the unit test alone did not catch it: the
    EndpointAnsweringTest pins what `isEndpointAnswering` MEANS, and reverting
    `isNodeReachable` to `isLocalNodeUp` left the whole Kotlin suite green. A
    primitive's contract and its use at the one call site that matters are two
    different assertions, and only one of them was being made.
    """
    body = _is_node_reachable_body()
    assert "isEndpointAnswering" in body, (
        f"the hold's liveness probe does not ask a liveness endpoint: {body!r}"
    )
    assert "isLocalNodeUp" not in body, (
        "isLocalNodeUp asks /v1/identity — an identity aggregate, not liveness"
    )


def test_the_hold_takes_its_health_path_from_the_active_endpoint():
    """Not a literal. A node on a custom port and an agent build ask their own
    question, and #52's whole family is probes aimed at the wrong surface."""
    body = _is_node_reachable_body()
    assert "ActiveBackend.endpoint.healthPath" in body, (
        f"the health path is hardcoded rather than resolved: {body!r}"
    )


# ── The CSDs in this repo must validate against the pinned registry ──────────

CSD_DIR = pathlib.Path(__file__).resolve().parents[1] / "FSD" / "CSD"
STANDARD = pathlib.Path(__file__).resolve().parents[1] / "CSD.md"
REGISTRY = pathlib.Path(__file__).resolve().parents[1] / "client" / "ceg" / "namespace_registry.json"


@pytest.mark.parametrize(
    "doc", [STANDARD] + sorted(CSD_DIR.glob("CSD-*.md")), ids=lambda p: p.name
)
def test_every_csd_validates(doc):
    """A CSD that does not validate is a document, not a contract.

    The checker's own type vocabulary drifted from the standard's on its first
    run — `list[…]` is declared in §2.1.1 and was missing from the checker, so
    two correct CSDs failed. A checker disagreeing with the standard it enforces
    is the defect class it exists to catch, one level up.
    """
    import subprocess
    got = subprocess.run(
        ["python3", "packaging/check_csd_v3.py", str(doc), "--registry", str(REGISTRY)],
        capture_output=True, text=True,
        cwd=pathlib.Path(__file__).resolve().parents[1],
    )
    assert got.returncode == 0, got.stdout


#: Pages of a card that no walk of the driver opens, each with the reason. Nothing else may be missing there.
NO_WALK = {
    "LayerAgent": "nothing in the app opens it (CSD-050, CIRISClient#733)",
    "Setup": "a device that is set up never shows it; testing/gate/first_run.py goes through it on a new one",
    "Call": "it is there while a call is on, and a run has nobody to call",
}


#: Cards of what is built but is no page: they name no screen.
NOT_A_PAGE = {"CSD-145": "a sheet over any page", "CSD-146": "a notice on any page", "CSD-149": "the frame around every page"}


def test_every_csd_surface_is_reachable():
    """A CSD naming a surface nothing leads to cannot be tested at all.

    Resolved through the walks the case runs take (the shell's own from
    `nav_map`, the deeper ones from `case_overlays/reach.yaml`), so the CSD and
    the harness cannot disagree about where a screen lives. A card for a screen
    that isn't built has no `csd:surface` block.
    """
    from testing.gate import case_flows, nav_map
    walks = {*case_flows.deeper(nav_map.hops_for(has_agent=True)), *case_flows.signed_out(), *case_flows.started()}
    lost: dict[str, list[str]] = {}
    pageless: set[str] = set()
    drawn = 0
    for doc in sorted(CSD_DIR.glob("CSD-*.md")):
        text = doc.read_text(encoding="utf-8")
        m = re.search(r"```yaml csd:surface\n(.*?)```", text, re.S)
        if not m:
            if "```yaml csd:view" in text:
                pageless.add(doc.name[:7])
            continue
        drawn += 1
        screen = re.search(r"screen:\s*(\w+)", m.group(1)).group(1)
        if screen not in walks:
            lost.setdefault(screen, []).append(doc.name[:7])
    assert pageless == set(NOT_A_PAGE), f"cards of something built that name no screen: {sorted(pageless ^ set(NOT_A_PAGE))}"
    assert drawn > 60, f"only {drawn} cards name a screen: the reading is broken, not the cards"
    assert set(lost) == set(NO_WALK), f"no walk, and no reason given: { {s: c for s, c in lost.items() if s not in NO_WALK} }; a reason for a page that has a walk: {sorted(set(NO_WALK) - set(lost))}"


# ── A disabled control a flow clicks must be disabled to `/click` too (#69) ───
#
# Windows, run 36600766576 (2026-09-29), csd_068 `fips_and_a_path`: the
# "Confirm your YubiKey…" banner was on screen before anything had been
# submitted. The flow's second step had clicked `btn_provision_holder_submit`
# while it was greyed out, and the click RAN `provision()`: the Button passed
# `enabled = canProvision` but its `testableClickable` did not, so the
# automation handler stayed registered — CIRISClient#69's shape, which
# `bindClickHandler` exists to close and which every call site has to opt into.
#
# Linux and macOS passed the same step by accident: the runner had scrolled
# down to reach the submit, the banner composed above the fold with a clipped,
# zero-size bounds, and the geometry-based `absent:` read it as gone. Windows'
# shorter window scrolled back up for the checkbox and the banner was there.
#
# Pinned for the tags flows CLICK (a flow asserting "a disabled submit does
# nothing" is asserting exactly this), parsed with `re`, per AGENTS.md.

FLOWS_DIR = pathlib.Path(__file__).resolve().parents[1] / "testing" / "flows"
COMMON = SHARED / "commonMain" / "kotlin"
BUTTONS = re.compile(
    r"\b(?:Button|OutlinedButton|TextButton|FilledTonalButton|ElevatedButton|IconButton|FilledIconButton)\("
)


def _flow_click_targets() -> set[str]:
    """Every literal tag a shipped flow clicks (`${...}` tags cannot be grepped),
    including `click_refused:` — the control a flow asserts is disabled is the
    one whose handler most needs to follow `enabled`. A remark after the tag
    is allowed, as YAML allows it."""
    tags: set[str] = set()
    for flow in FLOWS_DIR.glob("*.yaml"):
        for tag in re.findall(r"^\s*-\s*click(?:_refused)?:\s*\"?([A-Za-z0-9_]+)\"?\s*(?:#.*)?$", flow.read_text(encoding="utf-8"), re.M):
            tags.add(tag)
    return tags


def _args_of(src: str, open_paren: int) -> str:
    """The text inside the parentheses that open at `open_paren`."""
    depth = 0
    for i in range(open_paren, len(src)):
        if src[i] == "(":
            depth += 1
        elif src[i] == ")":
            depth -= 1
            if depth == 0:
                return src[open_paren + 1:i]
    return src[open_paren + 1:]


def _top_level(text: str) -> str:
    """`text` with nested braces and parentheses blanked, so a Button's own
    `enabled =` is found and a lambda's or a nested call's is not."""
    out, depth = [], 0
    for ch in text:
        if ch in "({":
            depth += 1
        elif ch in ")}":
            depth -= 1
        elif depth == 0:
            out.append(ch)
    return "".join(out)


def _buttons_that_do_not_disable_their_click_handler() -> dict[str, str]:
    """tag -> file:line for every Button whose `enabled =` is not mirrored into
    its `testableClickable(...)`, restricted to the tags flows click."""
    wanted = _flow_click_targets()
    found: dict[str, str] = {}
    for path in sorted(COMMON.rglob("*.kt")):
        src = path.read_text(encoding="utf-8")
        for m in BUTTONS.finditer(src):
            args = _args_of(src, m.end() - 1)
            if not re.search(r"(?:^|,)\s*enabled\s*=", _top_level(args), re.M):
                continue
            tc = re.search(r"testableClickable\(", args)
            if not tc:
                continue
            tc_args = _args_of(args, tc.end() - 1)
            tag = re.search(r'"([A-Za-z0-9_]+)"', tc_args)
            if not tag or tag.group(1) not in wanted:
                continue
            if re.search(r"\benabled\s*=", _top_level(tc_args)):
                continue
            line = src[:m.start()].count("\n") + 1
            found[tag.group(1)] = f"{path.relative_to(SHARED)}:{line}"
    return found


def test_the_probe_sees_the_flows_click_targets():
    """A parser that finds nothing where the construct plainly exists must fail loudly."""
    tags = _flow_click_targets()
    # `btn_contacts_add_submit` since 2026-12-05: csd_068 no longer clicks
    # `btn_provision_holder_submit`, because a 0.6 node is not offered that form.
    assert "btn_contacts_add_submit" in tags and "btn_nav_back" in tags, tags


def test_a_button_a_flow_clicks_disables_its_click_handler_with_itself():
    offenders = _buttons_that_do_not_disable_their_click_handler()
    assert not offenders, (
        "a Button's `enabled =` must be passed to its testableClickable too, or "
        "`/click` presses what the person cannot (CIRISClient#69): "
        + ", ".join(f"{t} at {where}" for t, where in sorted(offenders.items()))
    )


# ── A disabled control's handler is REMOVED, not silenced ─────────────────────
#
# iOS, run 36733112700, csd_005 `a_node_code_is_refused_by_name`: the flow typed
# a node code and clicked Add. The click answered success, no request was ever
# made (no `[addContact] POST` in the app log), and no refusal composed.
# `CirisButton` registered its handler unconditionally as
# `{ if (enabled) onClick() }`: the click landed before the frame that applied
# the typed key, the handler still held `enabled = false`, did nothing, and
# said it had clicked. A guard INSIDE the handler turns "disabled" into a silent
# success; the handler has to follow `enabled` (bindClickHandler) so `/tree`
# says canClick=false and `/click` says "is disabled".

_SILENT_GUARD = re.compile(r"testableWithHandler\(([^)]*)\)\s*\{\s*if\s*\(")


def _handlers_that_silently_ignore_a_click() -> list[str]:
    found = []
    for path in sorted(COMMON.rglob("*.kt")):
        src = path.read_text(encoding="utf-8")
        for m in _SILENT_GUARD.finditer(src):
            if "enabled" in m.group(1):
                continue  # the guard is belt-and-braces behind a bound handler
            found.append(f"{path.relative_to(SHARED)}:{src[:m.start()].count(chr(10)) + 1}")
    return found


def test_the_silent_guard_probe_sees_the_construct():
    """Red path: the probe finds the shape it exists to find."""
    src = 'Modifier.testableWithHandler(tag) { if (enabled) onClick() }'
    assert _SILENT_GUARD.search(src)
    assert not _SILENT_GUARD.search('Modifier.testableWithHandler(tag, enabled = enabled) { onClick() }')


def test_no_click_handler_silently_ignores_a_click_while_disabled():
    offenders = _handlers_that_silently_ignore_a_click()
    assert not offenders, (
        "a handler guarded by `{ if (...) }` answers /click with success while "
        "doing nothing; pass `enabled =` to testableWithHandler instead: "
        + ", ".join(offenders)
    )


# ── A light is a line of THIS launch (CSD-080 section 2.2) ───────────────────
#
# Both phones kept the last launch's count where the next one looks for its own:
# Android's log holds the lines of the process before, and nobody removed the
# file in which the AI assistant counts its services for the iPhone. A start drew
# lights before its runtime had printed anything, and an iPhone without an AI
# assistant drew ten of twenty-two at every launch. Neither host runs here, so
# the lines that keep two launches apart are held at the source.

ANDROID_HOST = SHARED.parents[1] / "androidApp" / "src" / "main" / "kotlin" / "ai" / "ciris" / "mobile" / "MainActivity.kt"
IOS_HOST = SHARED.parents[1] / "iosApp" / "iosApp" / "PythonBridge.swift"
IOS_COUNT = "ciris/service_status.json"


def test_android_counts_only_the_lines_of_its_own_process():
    src = ANDROID_HOST.read_text(encoding="utf-8")
    readers = re.findall(r'exec\(arrayOf\("logcat", ([^)]*)\)\)', src)
    assert readers, "MainActivity no longer reads the log (did the reader move?)"
    assert 'val own = "--pid=${android.os.Process.myPid()}"' in src
    assert all(args.startswith("own, ") for args in readers), f"a reader takes every process's lines: {readers}"


def test_the_iphones_runtime_starts_without_the_last_launchs_count():
    reader = (SHARED / "iosMain" / "kotlin" / "ai" / "ciris" / "mobile" / "shared" / "platform" / "PythonRuntime.ios.kt")
    assert f"/Documents/{IOS_COUNT}" in reader.read_text(encoding="utf-8"), "the count is read from another file now"
    src = IOS_HOST.read_text(encoding="utf-8")
    start = src[src.index("static func startRuntime()"):]
    removed = re.search(r'removeItem\(at: \w+\.appendingPathComponent\("' + re.escape(IOS_COUNT) + r'"\)\)', start)
    assert removed and removed.start() < start.index("runtimeThread?.start()"), (
        "the runtime starts beside the count of the launch before, and the start draws it as its own"
    )


# ── A start that has ended is over (CSD-080 sections 2.2 and 2.3) ────────────
#
# Android's service calls main() and learns that it returned. It left `serverStarted` set, so the next start command, the
# supervisor's or a person's Retry, found the runtime "already started": it started nothing and said that nothing had
# ended. And the counts of the ended start, which are the process's, came back as the next start's lights.

ANDROID_SERVICE = ANDROID_HOST.with_name("PythonRuntimeService.kt")


def _start_command() -> str:
    src = ANDROID_SERVICE.read_text(encoding="utf-8")
    assert re.search(r"if \(serverStarted\) \{\s*Log[^\n]*\s*return\s*\}", src), "startServer has no such guard any more: reread these tests"
    return _block(src, src.index("{", src.index("override fun onStartCommand(")))


def test_a_start_command_starts_a_runtime_that_has_ended():
    start = _start_command()
    again = start.find("if (mainEnded) serverStarted = false")
    assert 0 <= again < start.index("mainEnded = false"), "the next start command takes a runtime that has ended for a started one"


def test_what_a_start_counted_ends_with_it():
    start = _start_command()
    over = _block(start, start.index("{", start.index("finally")))
    ended = _block(over, over.index("{", over.index("if (mainEnded)"))) if "if (mainEnded)" in over else ""
    for let_go in ("PythonRuntime.resetPrepCount()", "PythonRuntime.resetServiceCount()"):
        assert let_go in ended, f"{let_go}: a Retry draws the lights of the start that has ended"
    assert over.index(ended) < over.index("startUnderWay.set(false)"), "the end can be heard of before the counts are gone"
    # The log is read a moment later than it is written: the last lines of the ended start count for nobody.
    reader = ANDROID_HOST.read_text(encoding="utf-8")
    late = reader.find("if (PythonRuntimeService.endedWhy() != null) continue")
    assert reader.index("PythonRuntime.forwardLogLine(line)") < late < reader.index("PythonRuntime.updateServiceCount("), (
        "a line of the ended start is counted after its counts were let go"
    )


# ── A node that ANSWERS is not a node that is OWNED (Android leg) ────────────
#
# Run 36600766576: the Android leg's node was fresh (the desktop leg's seeded
# node had been stopped, as the workflow intends), and the client's first-run
# check answered "setup complete" the moment the node answered `/health` — the
# #48 shortcut, written for the run-without-AI hand-off, where the node HAD been
# claimed. Login rendered with isFirstRun=false, "Local login" opened a password
# form for an owner that did not exist, and the session fixture called it "did
# not reach Setup".
#
# The check is one question with four answers now (`FirstRunCheck.kt`), proved
# where it runs (`FirstRunCheckTest`, `SignInWireTest`). Pinned at the source: it
# decides on the node's two stores and never on the node answering, and the
# launch has no check of its own beside it.

FIRST_RUN_CHECK = CIRISAPP.parent / "viewmodels" / "FirstRunCheck.kt"


def _block(src: str, open_brace: int) -> str:
    depth = 0
    for i in range(open_brace, len(src)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return src[open_brace:i + 1]
    return src[open_brace:]


def test_the_first_run_check_asks_both_stores_of_the_node_before_it_says_first_run():
    src = FIRST_RUN_CHECK.read_text(encoding="utf-8")
    body = _block(src, src.index("{", src.index("suspend fun askOwnerOnce(")))
    first_run = body.index("OwnerAnswer.FirstRun")
    for store in ("reads.setupRequired()", "reads.owner()"):
        assert 0 <= body.find(store) < first_run, f"a first run is said before {store} was asked"
    for shortcut in ("isNodeReachable(", "getNodeHealth(", "/health"):
        assert shortcut not in src, f"{shortcut}: a node that answers was once taken for one that has an owner"


def test_the_launch_asks_that_check_and_nothing_of_its_own():
    src = CIRISAPP.read_text(encoding="utf-8")
    assert re.search(r"= askOwner\(NodeOwnerReads\(", src), "the launch does not ask FirstRunCheck.kt whether this device has an owner"
    assert ".getOwnedNodes(" not in src, "the launch reads who owns the node itself, beside FirstRunCheck.kt"
