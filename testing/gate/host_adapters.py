"""CIRISClient's implementations of the harness ports (testing/gate/harness_ports.py). Not engine: this stays here.

The manifest (`ciris-harness.json`, member `adapters`) names this module; the engine imports it by that name the
first time it needs a host part and calls `register_host()`. Every import of this repo's QA code is here, inside
the function that needs it, so registering costs nothing and a part the run never uses is never imported.

  screen       testing.driver.TestAutomationServer: the app's automation server
  navigator    nav_map.build + run_flows.navigate through flow_helper.SyncFlowHelper, the way the flows reach a screen
  failure      session_fixture.SessionUnavailable: what run_flows.sign_in and the five-platform legs catch
  node_reader  the engine's own (card_drive.HttpNodeReader): the CIRIS node's routes need nothing of this repo's
"""

from __future__ import annotations

import asyncio

from testing.gate import harness_ports as ports


def screen(base_url: str):
    from testing.driver import TestAutomationServer  # noqa: PLC0415
    return TestAutomationServer(base_url=base_url)


def navigator(has_agent: bool = False):
    """Reach a card's screen with the nav map the flows use (`nav_map.build`), the way case_flows does."""
    def go(drv, other: dict):
        from testing.gate import nav_map, run_flows  # noqa: PLC0415
        from testing.gate.flow_helper import SyncFlowHelper  # noqa: PLC0415
        target = other.get("screen")
        hops = nav_map.build(has_agent=has_agent)
        if target not in hops:
            return f"the nav map has no way to {target}"
        return asyncio.run(run_flows.navigate(SyncFlowHelper(drv), target, hops[target]))
    return go


def _failure() -> type:
    from testing.gate.session_fixture import SessionUnavailable  # noqa: PLC0415
    return SessionUnavailable


def register_host() -> ports.Host:
    return ports.register("CIRISClient", screen=screen, navigator=navigator, failure=_failure())
