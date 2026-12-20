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
               nav_map's; CSD-149's destinations shell, or the old grid with CIRIS_VARIANT_SHELL=circles
  seed         what a journey starts from: task_seed.py's peer, contact, chat and group
  facts        what is true of the device (ciris_harness.facts): `device.on_device` from the app's /state
               `onDeviceModel`, so a phone plans a phone's first run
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
        return _mobile_screen()(base_url=base_url)
    return TestAutomationServer(base_url=base_url)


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
    """Reach a card's screen with the nav map the flows use (`nav_map.hops_for`: the destinations shell, or the old
    grid under CIRIS_VARIANT_SHELL=circles), the way case_flows does."""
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
    rather than guessed."""
    state = drv.state()
    out = {}
    for name, member in STATE_FACTS.items():
        if member not in state:
            continue
        value = state[member]
        if not isinstance(value, bool):
            raise ValueError(f"device {device}: GET /state `{member}` is {value!r}, not true or false")
        out[name] = value
    return out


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
    the presses that reach a screen from a place, both read by nav_map; and where the app stands, from its /state.

    WHICH SHELL. CSD-149's destinations shell, the app's default since CIRISClient#547 (nav_map.build_destinations,
    read from that card's §2.7 and §2.11), or, with CIRIS_VARIANT_SHELL=circles in the environment, the old grid a
    test-mode run can still ask for (nav_map.build, read from the client's own source). The engine asks this part
    `opening(has_agent)` and `hops(place, screen, has_agent, window)` and passes no variant, so the variant is read
    here, at each call, the way the harness gives it: `ab_variant: CIRIS_VARIANT_SHELL=circles` is exported on a leg
    that records the grid, and `CIRIS_VARIANT_SHELL=circles ciris-harness plan <journey>` plans the grid at a desk. A
    misspelt variant is an error (nav_map.variant), never the default.

    The app opens on Chats and `/state` says `destination: chats` with circle and tab empty, the opening named here,
    so a leg starts where its plan does. A hop through a tag CSD-149 §2.11 still marks proposed is a prediction until
    it is drawn.
    """

    def __init__(self, variant: str | None = None):
        self._variant = variant          # None: CIRIS_VARIANT_SHELL at each call

    def variant(self) -> str:
        from testing.gate import nav_map  # noqa: PLC0415
        return nav_map.variant(self._variant)

    def opening(self, has_agent: bool) -> dict:
        from testing.gate import nav_map  # noqa: PLC0415
        if self.variant() == nav_map.DESTINATIONS:
            return nav_map.opening_destinations()
        return nav_map.opening(has_agent)

    def hops(self, place: dict, screen: str, has_agent: bool, window: str, card: str | None = None):
        """`screen` is a screen, or a card (`CSD-094`): the screen its acts are on, which under the destinations shell
        is the page CSD-149 §2.11 draws it on (nav_map.card_screen). `card`, when the engine asks for one (a dial's
        role on a card, CIRISHarness#74), is answered for in place of its own screen."""
        from testing.gate import nav_map  # noqa: PLC0415
        screen = card or screen
        if self.variant() == nav_map.DESTINATIONS:
            got = nav_map.hops_destinations(place, screen, has_agent=has_agent)
            return None if got is None else got[0]
        screen = nav_map.target_screen(screen, nav_map.GRID)
        return nav_map.hops_from(place, screen, has_agent=has_agent, compact=window == "compact")

    @staticmethod
    def place(device: str, drv) -> dict:
        state = drv.state() or {}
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
                             username=run.get("username") or "qaadmin", password=run.get("password") or "QaAdmin!2345")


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
