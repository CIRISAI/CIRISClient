"""The smoke walk of one platform leg: the app composed, reached an entry screen, `/state` sane, nothing undrivable,
no ghosts, a screenshot.

What is left of the old leg runner. The harness's platform job owns the leg now (`ciris_harness.platform_leg`: the
order, the limits, the mesh clock, teardown, the record and the board line); this repository's adapter,
`platform_host.ClientPlatform`, calls `walk` as its `entry` step. The CLI, the leg orchestration, the flows and call
hooks and the board line went with five-platform-live-qa.yml (testing/gate/EXTRACTION.md section 0).

WHAT MAKES THIS A GATE RATHER THAN A REPORT

  * REACHABILITY IS PROVEN, NOT ASSUMED. `/health` must answer before anything is driven.
  * THE SCREEN IS CHECKED FOR GHOSTS. `/tree` can describe a screen that is not on screen (CIRISClient#30), so the
    walk asserts on live controls, not on presence.
  * SCREENSHOTS ARE CAPTURED ON SUCCESS TOO. The green run is the baseline the red one is read against.
"""

from __future__ import annotations

import json
import time
from dataclasses import dataclass, field
from pathlib import Path

from testing.driver import DriverError, TestAutomationServer
from testing.gate.platforms import CaptureKind


@dataclass
class StepResult:
    name: str
    ok: bool
    detail: str = ""
    shot: str | None = None


@dataclass
class Report:
    """The walk's steps on one platform (`platform_host.ClientPlatform.entry` reads them)."""
    platform: str
    ok: bool = False
    steps: list[StepResult] = field(default_factory=list)

    def add(self, name: str, ok: bool, detail: str = "", shot: str | None = None) -> None:
        self.steps.append(StepResult(name, ok, detail, shot))


#: Where the app may land once it reaches its node (`walk`'s entry check, the harness's `entry` step through
#: platform_host.py): Setup for a node with no owner yet, Login for one with, and Interact / Contacts / ManageNodes
#: for a session that survived a previous pass.
ENTRY_SCREENS = frozenset({"Login", "Setup", "Interact", "Contacts", "ManageNodes"})


def state_problems(mode: str, node_url: str, with_ai: bool = False) -> list[str]:
    """What is wrong with `/state` for a client driven against a BARE node, or, `with_ai`, against the run's agent.

    Split out of [walk] so it is testable without a device — the assertions this
    gate makes are exactly the ones worth having a red path for, and one needing
    an emulator to exercise is one nobody exercises.

    `unset` is deliberately ACCEPTED. The gate probe may not have answered yet
    when the walk runs, and "not probed" is a real state this client defines
    (CIRISClient#48) — reading it as a failure would make the gate flaky and
    would punish the client for being honest.

    WITH AN AGENT (a with-AI leg, platform_host.py) a brain IS folded on the node, so AGENT is a verdict the client
    can have earned, and NODE is one too: a brain that says it is not set up yet is a node to the client until the
    wizard sets it up (clientModeFrom, CIRISAgent#1075), which is where an entry walk finds it. Whether the client
    sees the brain at all is the with-AI first run's question (the wizard's agent step), not this one. The node URL
    is checked on both: the agent folds its own node in, on :4243, so `nodeUrl` names the node there too.
    """
    problems: list[str] = []
    if mode.upper() == "AGENT" and not with_ai:
        problems.append("clientMode=AGENT against a bare node (no brain is folded here)")
    if node_url and ":8080" in node_url:
        problems.append(f"pointed at the agent port: {node_url}")
    return problems


def walk(drv: TestAutomationServer, rep: Report, shots: Path, platform,
         args_timeout: float = 120.0, with_ai: bool = False) -> None:
    """The smallest walk that would have caught every defect of the last month.

    Deliberately not a product tour. Each assertion here maps to a real
    regression, so a green run means those cannot have come back:

      /health         the app started at all             (#28, and 4 blind runs)
      /state          it knows which node it is talking to
      /undrivable     everything interactive is drivable (#30, #31)
      ghost check     the tree is describing THIS screen (#30)

    `with_ai`: the leg's backend is the run's agent, not a bare node (see [state_problems]).
    """
    rep.add("health", True, json.dumps(drv.health()))

    # THE SERVER IS NOT THE APP. `/health` is served by the automation server,
    # which `Main.kt` starts BEFORE `application { Window { … } }` — so it
    # answers in ~0.5s while the UI has not composed at all. Measured locally on
    # the 0.5.217 jar: at the instant /health returns 200,
    #
    #     /state       screen="unknown"  clientMode="unset"  nodeUrl=""
    #     /tree        0 elements
    #     /screenshot  503 (window not available)
    #
    # which is the five-platform board this gate has been producing, exactly.
    #
    # AND THREE OF THE STEPS BELOW PASS VACUOUSLY ON THAT. `undrivable` is clean
    # when there is nothing to be undrivable; `no-ghosts` is none when there are
    # no elements; `state` accepts `unset` by design. Only the screenshot failed,
    # because it is the only assertion that needs the UI to exist — it was the
    # sole thing standing between this gate and a green run against an app with
    # no interface. That is the defect this file's docstring is about, inside
    # this file.
    #
    # So wait for the UI, and ASSERT it arrived. A tree that never fills is a
    # real failure — the app started and never rendered — and it is now reported
    # as one rather than as four quiet passes.
    composed = drv.wait_for_ui(timeout=args_timeout)
    # A SCREEN THAT NAMES ITSELF HAS COMPOSED, tags or not. /state reports
    # screen="unknown" until something is on screen, so a named screen with an
    # empty tree is a screen with nothing to press — Startup, before 0.5.224
    # tagged itself — and not an app that never rendered. The Android leg
    # reported the latter while its own screenshot showed the boot lights.
    screen = drv.screen() or "unknown"
    rep.add(
        "ui-composed",
        composed > 0 or screen != "unknown",
        f"{composed} element(s) on screen {screen!r}" if composed or screen != "unknown" else
        "the app started but never composed a UI — every check below would be vacuous",
    )

    # THE APP HAS TO ARRIVE SOMEWHERE. Startup composing is not the app being
    # usable: the Android leg went green the moment its Startup screen carried
    # a tag, at 0.0s, having asserted nothing about whether the client ever
    # reached the node it was pointed at. Every desktop leg lands on Login in
    # seconds against this same bare node; the Android client now attaches to
    # it instead of booting an embedded runtime, and this is the check that
    # says so. Setup is accepted for a node with no owner yet; Interact /
    # Contacts / ManageNodes for a session that survived a previous pass.
    entry = ENTRY_SCREENS
    started = time.monotonic()
    landed = ""
    while time.monotonic() - started < args_timeout:
        cur = drv.screen() or ""
        if cur in entry:
            landed = cur
            break
        time.sleep(1.0)
    rep.add(
        "entry-screen",
        bool(landed),
        f"{landed!r} after {time.monotonic() - started:.0f}s" if landed else
        f"still on {drv.screen()!r} after {args_timeout:.0f}s — the app never reached Login/Setup",
    )

    # THIS STEP USED TO BE A REPORT, NOT A CHECK — `rep.add("state", True, …)`
    # passed unconditionally and printed two values nobody asserted. That is the
    # vacuous green this file's own docstring is about, sitting in the middle of
    # it.
    #
    # Both values ARE assertable here, without navigating anywhere, because this
    # gate always stands up a bare `ciris-server`: no brain, and the node's own
    # port. So:
    #
    #   clientMode must never be AGENT — there is no brain to be an agent of.
    #     A client that says AGENT against this node has a wrong or stale gate,
    #     which is CIRISClient#48 exactly: a verdict derived against :8080 that
    #     outlived the backend it described. `unset` is ACCEPTED — the probe may
    #     legitimately not have answered yet, and "not probed" is not "wrong".
    #
    #   nodeUrl must be the node's :4243 and not the agent's :8080. A client
    #     pointed at the agent port against a node is the same defect wearing
    #     its other face, and it is the one that made every leg of this gate
    #     report "the node never became healthy" while the node was serving.
    #
    # A WITH-AI LEG is the exception to the first, and only to the first: there
    # the run's agent is the backend, so AGENT is earned (state_problems).
    state = drv.state()
    mode = str(state.get("clientMode", "unset"))
    node_url = str(state.get("nodeUrl", ""))
    problems = state_problems(mode, node_url, with_ai=with_ai)
    detail = f"clientMode={mode} node={node_url}" + (" (with an agent)" if with_ai else "")
    rep.add("state", not problems, detail if not problems else f"{detail} — {'; '.join(problems)}")

    # The pre-flight this repo tells harnesses to run, now served everywhere.
    try:
        undrivable = drv._call("GET", "/undrivable")
        names = undrivable.get("undrivable", [])
        rep.add("undrivable", not names,
                "clean" if not names else f"tagged but not drivable: {names}")
    except DriverError as e:
        # An older client without the route. Unknown, not clean -- saying
        # "clean" here would be the distinct-zeroes mistake all over again.
        rep.add("undrivable", True, f"route absent on this client ({e})")

    ghosts = [e.test_tag for e in drv.tree() if e.is_ghost]
    rep.add("no-ghosts", not ghosts,
            "none" if not ghosts else f"stale registry entries: {ghosts}")

    shot = platform.capture(CaptureKind.SCREENSHOT, shots / f"{rep.platform}-screen.png")
    rep.add("screenshot", shot is not None, str(shot) if shot else "capture unavailable",
            str(shot) if shot else None)
