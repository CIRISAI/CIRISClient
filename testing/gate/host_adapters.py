"""CIRISClient's implementations of the harness ports (ciris_harness.harness_ports). Not engine: this stays here.

The manifest (`ciris-harness.json`, member `adapters`) names this module; the engine imports it by that name the
first time it needs a host part and calls `register_host()`. Every import of this repo's QA code is here, inside
the function that needs it, so registering costs nothing and a part the run never uses is never imported.

  screen       testing.driver.TestAutomationServer: the app's automation server. On an Android or iOS leg
               (HARNESS_PLATFORM) it is one with no `screenshot`: those apps serve no /screenshot, so the
               engine's stills take the `still` part below instead of a POST that would only be refused
  still        capture_parts.still: desktop the app's own readback, Android `adb exec-out screencap`, iOS
               `simctl io screenshot`
  display_name the app's POST /display-name (TestAutomationServer.set_display_name): what the app SHOWS for its
               owner, in test mode only; never sent to the node, and the CI label on the network record stays
  record       capture_parts.record: desktop the readback at a fixed rate into ffmpeg, Android `screenrecord` in
               180 s segments, iOS `simctl io recordVideo`
  navigator    nav_map.hops_for + run_flows.navigate through flow_helper.SyncFlowHelper, the way the flows reach a screen
  failure      session_fixture.SessionUnavailable: what run_flows.sign_in and the five-platform legs catch
  node_reader  the engine's own (card_drive.HttpNodeReader): the CIRIS node's routes need nothing of this repo's
  platform     platform_host.ClientPlatform: the five platform legs (bringup.py's plans, run_platform.walk) behind
               the engine's platform port (ciris_harness.platform_leg), for the reusable workflow's platform job
  shell        a journey's shell (ciris_harness.journey): where a signed-in app opens and the presses to a screen,
               nav_map's, from CSD-149's destinations shell, the one shell
  seed         what a journey starts from: task_seed.py's peer, contact, chat and group
  facts        what is true of the device (ciris_harness.facts): `device.on_device` from the app's /state
               `onDeviceModel`, so a phone plans a phone's first run; and, on a with-AI run, the provider answer the
               run's model asks for (`ai_answers`, from HARNESS_MODEL)
  pins()       what `pin` means here for the reusable workflow's `resolve` (ciris_harness.resolve.host_pins): the
               server commit client/VENDORING.md §1 records, and this tree's own commit for the client
"""

from __future__ import annotations

import asyncio
import os

from ciris_harness import harness_ports as ports


def screen(base_url: str):
    from testing.driver import TestAutomationServer  # noqa: PLC0415
    from testing.gate import capture_parts  # noqa: PLC0415
    if capture_parts.platform_of() in ("android", "ios"):
        return _in_scene(_mobile_screen())(base_url=base_url)
    return _in_scene(TestAutomationServer)(base_url=base_url)


def _in_scene(cls):
    """`cls` whose presses wait for the other person of a scene, when the run's seed put one on stage
    (two_apps.before_press: the call is not hung up while they are still showing something). No one there: no wait."""
    class Screen(cls):
        def click(self, test_tag: str):
            from testing.gate import two_apps  # noqa: PLC0415
            two_apps.before_press(test_tag)
            return super().click(test_tag)

        def input(self, test_tag: str, *a, **kw):
            from testing.gate import two_apps  # noqa: PLC0415
            two_apps.before_press(test_tag)
            return super().input(test_tag, *a, **kw)
    Screen.__name__ = cls.__name__
    return Screen


def _mobile_screen():
    """TestAutomationServer without `screenshot`: the mobile apps have no /screenshot route, and the engine's
    Camera takes a Screen's own screenshot when it has one (stills.Camera._capture), else the host's `still`."""
    from dataclasses import dataclass  # noqa: PLC0415
    from testing.driver import TestAutomationServer  # noqa: PLC0415

    @dataclass
    class MobileScreen(TestAutomationServer):
        screenshot = None  # type: ignore[assignment]

    return MobileScreen


def still(device: str, drv, path: str) -> bool:
    from testing.gate import capture_parts  # noqa: PLC0415
    return capture_parts.still(device, drv, path)


def locate(device: str, drv, tag: str) -> list:
    """A still's mask by test tag (CIRISHarness#83), on the desktop app: [{x, y, w, h}] in fractions of the still.

    The desktop's `/tree` gives each element in SCREEN coordinates (the window's content origin added, so a mouse
    click lands; TestAutomationServer.registerElement), and `/screenshot` is the content area alone, so the engine's
    own reading of the tree (x, y in the still's pixels) would put every mask off by the window's position. The tree
    also says where the content area is (`content`: its origin in the tree's coordinates and its size in the
    screenshot's pixels), and this subtracts it. A client that predates `content` gets no rectangles: the mask finds
    nothing and the manifest says so. Registered on a desktop leg only; on Android and iOS the tree's bounds are the
    window's, which is the whole screen the still is (edge-to-edge), and the engine reads them itself."""
    from ciris_harness import stills  # noqa: PLC0415
    if drv is None:
        return []
    doc = drv._call("GET", "/tree")
    frame = doc.get("content") if isinstance(doc, dict) else None
    if not frame or not frame.get("width") or not frame.get("height"):
        return []
    ox, oy, fw, fh = (float(frame[k]) for k in ("x", "y", "width", "height"))
    out = []
    for e in doc.get("elements") or []:
        if not isinstance(e, dict) or not stills.tag_matches(tag, e.get("testTag") or e.get("test_tag")):
            continue
        w, h = float(e.get("width") or 0), float(e.get("height") or 0)
        if w > 0 and h > 0:
            out.append({"x": (float(e.get("x") or 0) - ox) / fw, "y": (float(e.get("y") or 0) - oy) / fh,
                        "w": w / fw, "h": h / fh})
    return out


def record(device: str, drv, path: str):
    from testing.gate import capture_parts  # noqa: PLC0415
    return capture_parts.record(device, drv, path)


def navigator(has_agent: bool = False):
    """Reach a card's screen with the nav map the flows use (`nav_map.hops_for`, the destinations shell), the way
    case_flows does."""
    def go(drv, other: dict):
        from testing.gate import nav_map, run_flows  # noqa: PLC0415
        from testing.gate.flow_helper import SyncFlowHelper  # noqa: PLC0415
        target = other.get("screen")
        hops = nav_map.hops_for(has_agent=has_agent)
        if target not in hops:
            return f"the nav map has no way to {target}"
        return asyncio.run(run_flows.navigate(SyncFlowHelper(drv), target, hops[target]))
    return go


#: The device facts the app reports on its test server's GET /state, by the card input each answers.
STATE_FACTS = {"device.on_device": "onDeviceModel"}


def facts(device: str, drv) -> dict:
    """What is true of the device and not chosen by the person (ciris_harness.facts): CSD-083's `device.on_device`,
    whether this device runs a model itself. The app knows it and reports it on GET /state as `onDeviceModel`
    (TestAutomationHandler.handleState -> onDeviceModelOffered(); in every app since v0.6.10). The engine asks once,
    after the app is up and before it plans, and the answer sits under the spec's and the command line's.

    Without it every plan was a desktop's (the overlay's default, `device: {on_device: false}`), and a phone leg that
    planned `new_id_with_agent` picked `agent_provider.local`, which a phone does not draw (local iOS leg,
    2026-12-14: "step 17 ... opt_setup_agent_provider.local"). A /state without the member (an app older than
    v0.6.10) says nothing, so the default stands, as before; a value that is not true or false is refused by name
    rather than guessed.

    On a with-AI run it also says which provider the run's model asks for (`ai_answers`, from HARNESS_MODEL, which the
    reusable workflow and local_ios set), because the engine hands the plan the model as texts only; a provider the
    app's form cannot reach raises here, so the run fails before any step, naming it."""
    state = drv.state()
    # The provider answer is Your agent's, which a node client never draws (CSD-083 `mode = node`): the app's probed mode
    # (`clientMode`, NODE or AGENT, "unset" while it probes) says which it is, unless the leg does (HARNESS_CARD_MODE).
    # The leg's word wins: an app that has only just started can still say NODE beside an assistant, and the plan then
    # lost the provider and chose a server of the person's own (the film of 2026-12-28, one run in two).
    mode = os.environ.get("HARNESS_CARD_MODE", "").strip().lower() or str(state.get("clientMode") or "").lower()
    node = mode == "node"
    out = {} if node else ai_answers(os.environ.get("HARNESS_MODEL", ""))
    for name, member in STATE_FACTS.items():
        if member not in state:
            continue
        value = state[member]
        if not isinstance(value, bool):
            raise ValueError(f"device {device}: GET /state `{member}` is {value!r}, not true or false")
        out[name] = value
    return out


#: The providers a with-AI run can reach through CSD-083's "Another provider" (`other_provider`, the agent's `other`): an
#: OpenAI-compatible endpoint, by its address. CIRISAgent's validate-llm (release/3.1.0) sends `other` with an address to
#: its OpenAI-compatible call at that address; `openrouter` was checked live there (valid, under 1 s). The address the
#: plan types is the run's `base_url` text (ciris-harness gives it for openrouter, deepinfra and the mock; a local run
#: gives it with `--text base_url=...`).
OTHER_PROVIDER_ENDPOINTS = {
    "openai": "https://api.openai.com/v1",
    "openrouter": "https://openrouter.ai/api/v1",
    "deepinfra": "https://api.deepinfra.com/v1/openai",
}
#: Providers the app's form cannot reach: validate-llm calls them by their own SDK, never at a typed address, and the
#: rows the app draws for them are not in CSD-083's model (its `csd:code_gaps`, `named-provider-rows-not-modelled`).
NOT_REACHABLE = {"anthropic": "validate-llm calls Anthropic by its own API, not at an OpenAI-compatible address",
                 "google": "validate-llm calls Google AI by its own route, not at a typed address"}


def ai_answers(model: str) -> dict:
    """The CSD-083 answers a with-AI run's model asks for (`<provider>:<model id>`, the reusable workflow's `model`).

    `mock` and `mock:<name>` ask nothing: the plan takes the device's own way (a desktop's server, a phone's provider
    with a key), and the mock model answers whatever the form wrote. A provider of OTHER_PROVIDER_ENDPOINTS is reached
    through "Another provider" (`provider: other_provider`), its address, key and model typed. Any other provider has
    no way in through this app's form, and the run fails before any step (the engine records the part's error), by
    name, never by picking something else: the AI step stopping on a provider nobody asked for is what CIRISAgent's
    0.7.0 runs did (OpenAI on phones, a local server on desktops)."""
    provider, _, mid = str(model or "").strip().partition(":")
    if provider in ("", "mock"):
        return {}
    if provider in OTHER_PROVIDER_ENDPOINTS:
        if not mid:
            raise ValueError(f"model {model!r}: name the model after the provider (`{provider}:<model id>`)")
        return {"provider": "other_provider"}
    why = NOT_REACHABLE.get(provider, "no OpenAI-compatible address is known for it")
    raise ValueError(f"model {model!r}: provider {provider!r} cannot be reached through the app's \"Another provider\" "
                     f"form ({why}); the providers that can: {', '.join(sorted(OTHER_PROVIDER_ENDPOINTS))}")


def _failure() -> type:
    from testing.gate.session_fixture import SessionUnavailable  # noqa: PLC0415
    return SessionUnavailable


def platform(name: str):
    """The platform part: one leg of this repo's app (testing/gate/platform_host.py), imported when a leg asks."""
    from testing.gate import platform_host  # noqa: PLC0415
    return platform_host.factory(name)


def display_name(device: str, drv, name: str) -> bool:
    """A marketing scene's name for `device`, applied in the app (test mode). The engine records an exception as an
    `error` with its words (capture.apply_display_names)."""
    return drv.set_display_name(name)


class _Shell:
    """How a person moves about the shell, for a journey (ciris_harness.journey): where a signed-in app opens, and
    the presses that reach a screen from a place, both read by nav_map from CSD-149's §2.7 and §2.11; and where the
    app stands, from its /state. The engine asks `opening(has_agent)` and `hops(place, screen, has_agent, window)`.

    ONE SHELL. The destinations shell is the only one since CIRISClient#547's phase 2 deleted the grid of circles and
    tabs. Arm A of CIRISClient#385's A/B planned that grid here under CIRIS_VARIANT_SHELL=circles; its recordings are
    in docs/ux-baseline/, and a variant given now plans nothing different.

    The app opens on Chats and `/state` says `destination: chats` with circle and tab empty, the opening named here,
    so a leg starts where its plan does. A hop through a tag CSD-149 §2.11 still marks proposed is a prediction until
    it is drawn.
    """

    def opening(self, has_agent: bool) -> dict:
        from testing.gate import nav_map  # noqa: PLC0415
        return nav_map.opening(has_agent)

    def hops(self, place: dict, screen: str, has_agent: bool, window: str, card: str | None = None):
        """`screen` is a screen, or a card (`CSD-094`): the screen its acts are on, the page CSD-149 §2.11 draws it on
        (nav_map.card_screen). `card`, when the engine asks for one (a dial's role on a card, CIRISHarness#74), is
        answered for in place of its own screen. On a phone (`window == "compact"`) a chat puts the bar away, and the
        plan presses the back arrow first."""
        from testing.gate import nav_map  # noqa: PLC0415
        return nav_map.hops_from(place, card or screen, has_agent=has_agent, compact=window == "compact")

    @staticmethod
    def place(device: str, drv) -> dict:
        state = drv.state() or {}
        # The engine asks this until the app stands where it opens (journey.settle_place). Between Apply and there, setup
        # may ask one question the plan cannot know of, because the node decides (CSD-150): answered "Not now".
        if str(state.get("screen") or "") == "Setup":
            from testing.gate import session_fixture  # noqa: PLC0415
            session_fixture.answer_router_question(drv)
        return {"screen": str(state.get("screen") or ""), "circle": str(state.get("circle") or ""),
                "tab": str(state.get("tab") or ""), "destination": str(state.get("destination") or "")}


class _Seed:
    """What a journey starts from (testing/gate/task_seed.py): a peer who is a contact, a room the person founded.
    `run` is the leg's values: its node, the node binary a peer runs, and the work directory the peer's home goes
    under."""

    @staticmethod
    def check(seeds: list) -> list:
        from testing.gate import task_seed  # noqa: PLC0415
        return task_seed.check(seeds)

    @staticmethod
    def make(seeds: list, run: dict):
        from pathlib import Path  # noqa: PLC0415
        from testing.gate import task_seed  # noqa: PLC0415
        binary = run.get("node_binary") or os.environ.get("CIRIS_NODE_BINARY") or ""
        work = Path(run.get("work") or os.environ.get("RUNNER_TEMP") or "/tmp") / "two-node"
        return task_seed.run(seeds, node_url=run.get("node_url") or "http://127.0.0.1:4243",
                             node_binary=Path(binary) if binary else None, peer_work=work,
                             username=run.get("username") or "qaadmin", password=run.get("password") or "QaAdmin!2345",
                             run=run)


def register_host() -> ports.Host:
    from testing.gate import capture_parts  # noqa: PLC0415
    desktop = capture_parts.platform_of() not in ("android", "ios")
    return ports.register("CIRISClient", screen=screen, navigator=navigator, failure=_failure(), platform=platform,
                          still=still, record=record, display_name=display_name, shell=_Shell(), seed=_Seed(),
                          facts=facts, locate=locate if desktop else None)


def pins() -> dict:
    """{component: (label, commit)}: the server pin VENDORING.md §1 records (the one server_version.py resolves),
    and the client this tree is (its VERSION and the commit the workflow checked out)."""
    from pathlib import Path  # noqa: PLC0415
    from testing.gate import server_version  # noqa: PLC0415
    label, sha = server_version.pinned()
    out = {"server": (label, sha)}
    if os.environ.get("GITHUB_SHA"):
        version = (Path(__file__).resolve().parents[2] / "VERSION").read_text(encoding="utf-8").strip()
        out["client"] = (version, os.environ["GITHUB_SHA"])
    return out
