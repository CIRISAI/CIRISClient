"""One screenshot per reachable screen, for people who redesign the UI.

WHY THIS IS NOT `run_platform`. The gate walks a handful of screens to prove the
client is drivable and honest; it ends on whatever surface the walk finished on
and takes ONE picture. A designer needs the opposite: every surface, each named,
each with the click-path that reached it, in a mode where the agent surfaces
actually exist. So this reuses the gate's driver and `nav_map`'s derived
hierarchy and does the breadth the gate deliberately does not.

AGENT MODE IS THE POINT. `ClientMode.NODE` hides Interact, Tools, Memory and the
agent settings — a third of the product. The backend here must therefore be a
configured agent (`cognitive_state` set, services > 0, setup complete), not the
bare `ciris-server` the nightly uses. Point `--api` at one; `--expect-mode`
fails loudly rather than quietly shooting the smaller product.

The output is a directory of PNGs plus `atlas.json`, which carries each screen's
nav chain so a viewer can rebuild the tree without re-deriving it.
"""

from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))

from testing.driver import TestAutomationServer  # noqa: E402
from testing.gate import nav_map  # noqa: E402

#: Where the app's automation server listens. Same port the gate drives.
TEST_PORT = 9091

#: The shell's own screens: Me's entries and More's rows, and an entry's list (CSD-149 §2.11). A chain passes
#: through them, so they are neither a card's screen nor flow-only. (The grid's were CircleTab and Instrument.)
SHELL = {"MePage", "MorePage"}


def flow_only() -> set[str]:
    """Screens the nav tree does not reach on ANY build: pre-login, wizards, leaves.

    DERIVED: (members of `sealed class Screen`) − (screens nav_map reaches on
    the agent build, the superset) − [SHELL] — the subtraction
    `packaging/check_csd_v3.py` does. This was a hand-written set, and it was
    dead code: the branch that read it sat inside a loop over nav_map's hops,
    and no member was ever a hop, so its `[FLOW]` line never printed. Its only
    live effect was the `flow_only` array in atlas.json — a coverage CLAIM that
    had come to list a `Manage` that does not exist and to miss `UserChat`.
    """
    return nav_map.screen_classes() - set(nav_map.hops_for(has_agent=True)) - SHELL


def refuse_if_port_taken() -> None:
    """A test server already answering on our port is ANOTHER app, so stop.

    The client binds :9091 for automation; a second instance loses the bind,
    logs `BindException: Address already in use`, and carries on with no test
    server of its own. The atlas then drives the FIRST app — a different build,
    parked on whatever screen it was left on — and reports its confusion as
    missing screens (a run that captured 19 of 49, every miss in the circle the
    stale client happened to be sitting in). The photographs are evidence, and
    evidence taken from an app you did not launch is worthless.
    """
    import urllib.request

    try:
        with urllib.request.urlopen(f"http://127.0.0.1:{TEST_PORT}/health", timeout=2) as r:
            answer = r.read(200).decode("utf-8", "replace").strip()
    except Exception:  # noqa: BLE001 — nothing there is exactly what we want
        return
    raise SystemExit(
        f"[refuse] something is already answering on :{TEST_PORT} — {answer}\n"
        "  That is another CIRIS client. This run would photograph IT, not the\n"
        "  jar you just named. Close it (or free the port) and run again."
    )


def launch(jar: Path, api: str, log: Path, xvfb: bool = True) -> subprocess.Popen:
    """The app, in test mode, pointed at a real agent."""
    env = dict(os.environ)
    env["CIRIS_TEST_MODE"] = "true"
    # CIRIS_NODE_URL IS THE ONLY NAME THAT REACHES THE CLIENT. Main.kt resolves
    # `CIRIS_NODE_URL ?: DEFAULT_LOCAL_NODE_URL` and says so in a comment: after
    # CIRISClient#48/#52, CIRIS_API_URL "no longer reaches this value at all".
    # Setting only CIRIS_API_URL leaves the app on :4243 — the log then reads
    #
    #     CIRIS_API_URL env: http://127.0.0.1:8000
    #     CIRISApiClient initialized with baseUrl=http://127.0.0.1:4243
    #
    # which is the whole bug in two lines. Both are set: the node URL is what
    # the client obeys, and the agent URL keeps anything reading it honest.
    env["CIRIS_NODE_URL"] = api
    env["CIRIS_API_URL"] = api
    cmd = ["java", "-jar", str(jar)]
    if xvfb:
        cmd = ["xvfb-run", "-a"] + cmd
    handle = log.open("wb")
    return subprocess.Popen(cmd, env=env, stdout=handle, stderr=subprocess.STDOUT)


def sign_in(drv: TestAutomationServer, user: str, password: str, settle: float) -> str:
    """Get past the login wall, because the nav tree lives behind it.

    The first atlas run photographed nothing at all: every nav tag timed out,
    twenty seconds each, because the app was sitting on `Screen.Login` the whole
    time and the sidebar does not exist there. A capture tool that cannot log in
    can only ever photograph the login screen.

    `btn_local_login` reveals the username/password form on a desktop build that
    also offers OAuth; on a build that shows the form outright the button is
    absent and the fields are already there, so its absence is not an error.
    """
    # The login form composes a beat after the mode settles; reading the tree
    # once, at that instant, saw an empty screen and reported "already signed
    # in" for a client that was sitting on Login. Wait for something to appear.
    tags: set[str] = set()
    for _ in range(60):
        tags = drv.tags()
        if tags & ({"btn_local_login", "input_username"} | nav_map.SIGNED_IN_TAGS):
            break
        time.sleep(1.0)
    if tags & nav_map.SIGNED_IN_TAGS:
        return "already signed in"
    if "btn_local_login" in tags:
        drv.click("btn_local_login")
        time.sleep(settle)
    if "input_username" not in drv.tags():
        return "no login form and no shell — the app is on " + (drv.screen() or "an unknown screen")
    drv.input("input_username", user)
    drv.input("input_password", password)
    drv.click("btn_login_submit")
    # The submit is a network round trip; the sidebar appears only after it.
    for _ in range(60):
        time.sleep(1.0)
        if drv.tags() & nav_map.SIGNED_IN_TAGS:
            return "signed in"
    return "submitted, but no nav surface appeared"


#: The scroll containers of the shell's own pages (DestinationsShell.kt): Me's and More's rows (`screen_me`,
#: `screen_more`) and an entry's list (`screen_<destination>_<entry>`). The rail holds five destinations and does
#: not scroll; the grid's rail (`shell_rail`) and its tab and instrument lists went with the grid.
SHELL_PAGES = ("screen_me", "screen_more")


def on_screen(drv: TestAutomationServer, tag: str) -> bool:
    """Has this tag real pixels?

    SIZE, NOT PRESENCE. A row below the rail's fold is composed and in the
    element map with a zero-size rect, so `tags()` reports it and a click on it
    is refused. Asking for width and height is the only question whose answer
    means "you may click this now".
    """
    el = drv.element(tag)
    return bool(el and el.width > 0 and el.height > 0)


def reach(drv: TestAutomationServer, tag: str, settle: float, tries: int = 16) -> None:
    """Bring `tag` into its shell page and click it.

    Rewinds the page to the top before scanning down, because a page keeps
    its position between screens and is often left at the bottom: a target
    ABOVE the viewport is never found by scrolling further down.
    """
    from testing.driver import DriverError

    # A long list (More › this device carries thirteen rows) has its own
    # scrollable, named for the page, and a row below ITS fold is reached by
    # scrolling that page. Try whatever shell page the tree is showing.
    def containers() -> list[str]:
        found: list[str] = []
        for t in drv.tags():
            if t.startswith(SHELL_PAGES) and t not in found:
                found.append(t)
        return found

    def nudge(direction: str, amount: int) -> bool:
        # "already at the bottom" comes back as a 404. That is an answer, not a
        # failure: stop going that way — but only once every container says so.
        moved = False
        for container in containers():
            try:
                drv.scroll_to(tag, direction, amount, container=container)
                moved = True
            except DriverError:
                continue
        return moved

    if on_screen(drv, tag):
        drv.click(tag)
        return
    for _ in range(12):
        if not nudge("up", 400):
            break
    for _ in range(tries):
        if on_screen(drv, tag):
            drv.click(tag)
            return
        if not nudge("down", 200):
            break
        time.sleep(settle / 3)
    drv.click(tag)  # let the app refuse it, so the reason reaches the report


def open_hop(drv: TestAutomationServer, hop: str, child: str, settle: float) -> bool:
    """Open `hop` until `child` exists, and correct the toggle if it shut it.

    Inferring a group's state from whether its children are in the tree is not
    enough. The check can read the tree mid-recomposition, conclude the group is
    shut, click it — and close a group that was open, after which the child
    never composes and the screen is reported unreachable. That is most of what
    the atlas was missing: `nav_epistemic_safety` "never appeared" on the screen
    immediately after a capture that had just used it.

    So this does not predict the toggle's state; it acts and then checks, and a
    hop that made things worse is simply clicked again.
    """
    for _ in range(3):
        # A circle or a tab is ALWAYS clicked: the seven tabs are on screen in
        # every circle, so "the child already exists" says nothing about which
        # circle is selected — the first shell atlas photographed other
        # circles' tabs for that reason. My things is a sheet, so it is opened
        # only when its instruments are not already showing.
        if not hop.startswith(("circle_", "tab_")) and child in drv.tags():
            return True
        control = hop
        try:
            drv.wait_for_element(control, timeout=6.0)
            reach(drv, control, settle)
        except Exception:  # noqa: BLE001
            return False
        for _ in range(8):
            time.sleep(settle / 2)
            if child in drv.tags():
                return True
    return child in drv.tags()


def capture(drv: TestAutomationServer, shots: Path, hops: dict[str, list[str]],
            settle: float) -> list[dict]:
    """Walk to every screen and photograph it.

    Each screen is approached from scratch rather than from wherever the last
    one left us: a chain starts at a group in the sidebar, and a screen that
    covered the sidebar would otherwise poison every screen after it.
    """
    # WALK THE SIDEBAR IN ITS OWN ORDER. Alphabetical order jumps between
    # groups on every screen, so each hop re-toggles a group and re-scrolls the
    # rail, and a tag that is not composed cannot be clicked: an alphabetical
    # pass captured 28 of 54. Grouping by chain keeps the rail still — every
    # screen under one group is visited while that group is open.
    results: list[dict] = []
    ordered = sorted(hops.items(), key=lambda kv: (kv[1][:-1], kv[0]))
    for screen, chain in ordered:
        entry ={"screen": screen, "chain": chain, "ok": False,
                 "shot": None, "detail": "", "tags": 0, "resolved": ""}
        try:
            # A PICTURE IS NOT A NAVIGATION. The first run of this tool wrote
            # `Accord.png` showing the Interact screen: the sidebar click never
            # landed (the target sits below the fold and this driver has no
            # /scroll), and the screenshot was taken anyway. Fifty-six files all
            # showing the home screen, each labelled as a different surface, is
            # worse than no atlas — a designer would redesign from it.
            #
            # So the screen the app REPORTS is what decides `ok`. If it did not
            # move, this says so and keeps no picture.
            before = drv.screen()
            # A hop is clicked only when what it should reveal is not already
            # reachable: the circle and the tab are idempotent, but My things is
            # a sheet and clicking it twice would close it.
            for i, tag in enumerate(chain):
                nxt = chain[i + 1] if i + 1 < len(chain) else None
                if nxt is None:
                    drv.wait_for_element(tag, timeout=6.0)
                    reach(drv, tag, settle)
                    time.sleep(settle)
                elif not open_hop(drv, tag, nxt, settle):
                    raise RuntimeError(f"{tag} would not reveal {nxt}")
            time.sleep(settle)
            after = drv.screen()
            # THE RAIL MOVES UNDER THE CLICK. Opening a subtree re-lays the
            # sidebar, and a click resolved against the old layout lands on the
            # neighbouring row — "landed on ManageNodes, not Contacts". Once the
            # rail has settled the same click goes to the right place, so a
            # single honest retry beats widening every timeout.
            if after.lower() != screen.lower():
                time.sleep(settle * 2)
                try:
                    reach(drv, chain[-1], settle)
                    time.sleep(settle)
                    after = drv.screen()
                except Exception:  # noqa: BLE001
                    pass
            entry["resolved"] = after
            if after.lower() != screen.lower():
                entry["detail"] = f"landed on {after}, not {screen}"
            else:
                shot = shots / f"{screen}.png"
                drv.screenshot(str(shot.resolve()))
                entry.update(ok=shot.exists(), shot=shot.name,
                             tags=len(drv.tags()), detail=after)
        except Exception as exc:  # noqa: BLE001
            entry["detail"] = f"{type(exc).__name__}: {exc}"[:160]
        results.append(entry)
        print(f"  [{'OK ' if entry['ok'] else 'MISS'}] {screen:28s} {entry['detail'][:70]}")
    return results


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--jar", required=True, type=Path)
    ap.add_argument("--api", default="http://127.0.0.1:8000",
                    help="a CONFIGURED agent, not a bare node")
    ap.add_argument("--out", default=Path("atlas"), type=Path)
    ap.add_argument("--expect-mode", default="AGENT")
    ap.add_argument("--settle", type=float, default=1.2,
                    help="seconds to let a surface finish composing")
    ap.add_argument("--no-xvfb", action="store_true")
    ap.add_argument("--user", default="", help="local account to sign in as")
    ap.add_argument("--password", default="")
    args = ap.parse_args()

    shots = args.out / "shots"
    shots.mkdir(parents=True, exist_ok=True)
    refuse_if_port_taken()
    proc = launch(args.jar, args.api, args.out / "app.log", xvfb=not args.no_xvfb)

    try:
        drv = TestAutomationServer(f"http://127.0.0.1:{TEST_PORT}")
        drv.wait_for_server(timeout=180.0)
        drv.wait_for_ui(timeout=180.0)
        # THE MODE IS PROBED, NOT KNOWN AT STARTUP. Asking the instant the UI
        # composes returns "unset" — the client has not yet heard back from the
        # backend — so wait for the answer rather than reading the silence as
        # a verdict.
        if args.expect_mode:
            try:
                drv.wait_for_client_mode(args.expect_mode, timeout=180.0)
            except Exception as exc:  # noqa: BLE001
                print(f"mode never settled: {exc}", file=sys.stderr)
        mode = drv.client_mode()
        print(f"client mode: {mode}")
        if args.expect_mode and mode != args.expect_mode:
            print(f"REFUSING: wanted {args.expect_mode}, got {mode}. The agent "
                  f"surfaces are absent in {mode} and the atlas would be a "
                  f"picture of the smaller product.", file=sys.stderr)
            return 2

        if args.user:
            print(f"login: {sign_in(drv, args.user, args.password, args.settle)}")

        # The node build is a subset: an agent-only surface is not a miss on a
        # node capture, it is absent by design.
        hops = nav_map.hops_for(has_agent=(mode == "AGENT"))
        print(f"{len(hops)} screens in the nav tree ({mode})")
        results = capture(drv, shots, hops, args.settle)

        manifest = {
            "captured_at": time.strftime("%Y-%m-%d %H:%M UTC", time.gmtime()),
            "mode": mode,
            "api": args.api,
            "jar": args.jar.name,
            "captured": sum(1 for r in results if r["ok"]),
            "total": len(results),
            "flow_only": sorted(flow_only()),
            "screens": results,
        }
        (args.out / "atlas.json").write_text(json.dumps(manifest, indent=2), encoding="utf-8")
        print(f"\n{manifest['captured']}/{manifest['total']} captured -> {args.out}")
        return 0 if manifest["captured"] else 1
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=20)
        except subprocess.TimeoutExpired:
            proc.kill()


if __name__ == "__main__":
    raise SystemExit(main())
