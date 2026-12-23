"""
A driver for the client's own TestAutomationServer.

The SERVER side of this already lives in the client and is ours:
`client/desktopApp/.../testing/TestAutomationServer.kt` (desktop) and the
`TestAutomationServer.{android,ios}.kt` actuals. What did NOT live here was
anything that DRIVES it — that was `tools/test_desktop_wipe_setup.sh` in
CIRISAgent, 191 lines of `curl | grep` against five of the sixteen routes.
This is that driver, taken over and made a library.

Three things it does that the shell script could not:

1. **It fails loudly.** The shell script's `get_screen()` was
   `curl -s "$TEST_URL/screen"`, and `curl -s` on a dead server prints nothing
   and exits 0 — so a run against an app that never started read as a screen
   named "" and walked on. Every call here raises `DriverError` with the route,
   the status and the body.

2. **It waits on the right thing.** `wait_for_element` polls `/tree` for the
   element, not `sleep 2` and hope.

3. **It is stdlib-only.** No `requests`, so CI installs nothing to use it.

Route surface is TestAutomationServer.kt's sixteen; see `TestAutomationServer`
below for the ones we bind.
"""

from __future__ import annotations

import json
import os
import time
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from typing import Any


#: Substrings naming a field whose value is masked, and so cannot be read back.
#: Verifying one would fail on every correct run, which is worse than not
#: verifying: a check that cries wolf gets switched off, and then the fields it
#: WAS protecting go unchecked too.
_SECRET_MARKERS = ("password", "secret", "token", "api_key", "apikey")


def _looks_secret(test_tag: str) -> bool:
    t = test_tag.lower()
    return any(m in t for m in _SECRET_MARKERS)


# ── Setup's last question (CSD-150, CIRISClient#369) ──────────────────────────
#
# Where this device's node says to ask (a desktop, ciris-server 0.7.7 and later), setup puts one question after Apply and
# before the app opens: may other devices connect to this one directly. It covers the shell until it is answered. No plan
# knows of it, because the node decides whether it is drawn, and a run can meet it from anywhere: the end of a first run,
# a journey's start, a flow's sign-in. So it is answered HERE, in the one driver every run looks at the app through,
# whenever a look finds it. Always "Not now": a run must not ask anybody's router to open a port.

ROUTER_NOT_NOW = "btn_direct_connect_not_now"
#: The two controls that ask the real router: the question's "Allow" and the switch on This device. `click` refuses them.
ROUTER_OPENS = frozenset({"btn_direct_connect_allow", "btn_direct_connect_turn_on"})
#: Set to 1 for a run that means to, on a machine with no real router behind it (or one that may be asked).
ROUTER_ENV = "CIRIS_TEST_MAY_ASK_ROUTER"


class DriverError(RuntimeError):
    """A call to the automation server failed, or the app never answered."""


@dataclass
class Element:
    """One registered UI element, as `/tree` reports it."""

    test_tag: str
    x: int
    y: int
    width: int
    height: int
    text: str | None = None

    #: What automation can DO to this element, not merely see it. Served on
    #: every platform from 0.5.199; absent on older clients, where None means
    #: "this client cannot say" and must never be read as False.
    can_click: bool | None = None
    can_input: bool | None = None

    #: A text field's current value, from 0.5.200. `text` carries the same value
    #: for input elements (the client mirrors it there, because that is where
    #: drivers look) and a LABEL for display elements.
    input_value: str | None = None

    @property
    def is_ghost(self) -> bool:
        """Registered, but nothing can drive it — the CIRISClient#30 shape.

        An element that outlives the composable that registered it stays in
        `/tree` looking exactly like a live control. It was the whole of #30:
        the gate waited for `input_username`, matched the SETUP WIZARD's field
        still in the registry, and concluded a login form was up that had never
        composed.

        `canClick`/`canInput` are computed live from the handler and sink
        registries, so a stale entry reports both False while a live control
        reports one of them True. That makes a ghost detectable in one poll,
        where otherwise it takes a screenshot and a person.

        None (an older client that does not serve these) is NOT a ghost — it is
        an unknown, and calling it one would fail every pre-0.5.199 run.
        """
        return self.can_click is False and self.can_input is False

    @classmethod
    def from_json(cls, d: dict[str, Any]) -> "Element":
        return cls(
            test_tag=d.get("testTag") or d.get("test_tag") or "",
            x=int(d.get("x", 0)),
            y=int(d.get("y", 0)),
            width=int(d.get("width", 0)),
            height=int(d.get("height", 0)),
            text=d.get("text"),
            can_click=d.get("canClick"),
            can_input=d.get("canInput"),
            input_value=d.get("inputValue"),
        )


@dataclass
class TestAutomationServer:
    """A live connection to one running client's automation server."""

    base_url: str = "http://127.0.0.1:9091"
    timeout: float = 10.0
    trace: list[str] = field(default_factory=list)
    #: Setup's router question is answered "Not now" whenever a look at the app finds it (above).
    answers_router_question: bool = True

    # ---- transport ----------------------------------------------------

    def _call(self, method: str, route: str, body: dict | None = None) -> Any:
        url = f"{self.base_url}{route}"
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(url, data=data, method=method)
        if data is not None:
            req.add_header("Content-Type", "application/json")
        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as r:
                raw = r.read().decode("utf-8", "replace")
        except urllib.error.HTTPError as e:
            detail = e.read().decode("utf-8", "replace")[:400]
            raise DriverError(f"{method} {route} -> HTTP {e.code}: {detail}") from None
        except (urllib.error.URLError, TimeoutError, OSError) as e:
            # This is the case `curl -s` swallowed: nothing is listening, which
            # means the app is not running. It is never a passing test.
            raise DriverError(f"{method} {route} -> no answer from {self.base_url}: {e}") from None
        self.trace.append(f"{method} {route}")
        if not raw.strip():
            return None
        try:
            parsed = json.loads(raw)
        except json.JSONDecodeError:
            return raw
        # A body that says it failed has failed, whatever the HTTP status: the
        # iOS server answered a failed /input with 200 until 0.5.225, and the
        # walk then "typed" into fields that took nothing.
        if isinstance(parsed, dict) and parsed.get("success") is False:
            raise DriverError(f"{method} {route} -> {parsed.get('error') or parsed}")
        return parsed

    # ---- reads --------------------------------------------------------

    def health(self) -> dict:
        return self._call("GET", "/health") or {}

    def screen(self) -> str:
        """The screen the app believes it is showing."""
        r = self._call("GET", "/screen")
        cur = str(r.get("screen") or r.get("currentScreen") or "") if isinstance(r, dict) else str(r or "")
        # A caller that waits for the app to leave Setup may never read the tree, and the question holds it there.
        if cur == "Setup" and self.answers_router_question:
            try:
                self.tree()
            except DriverError:
                pass  # a read mid-transition; the caller looks again
        return cur

    def state(self) -> dict:
        """
        The app's own account of its gates: screen, test mode, clientMode, node URL.

        Served by `/state`, added for this harness. The alternative was to infer
        node-vs-agent from which widgets are on screen, which asserts the layout
        rather than the gate and passes a client that draws agent affordances
        against a bare node.
        """
        r = self._call("GET", "/state")
        return r if isinstance(r, dict) else {}

    def client_mode(self) -> str:
        """`NODE`, `AGENT`, or `unset` while the probe is undetermined."""
        return str(self.state().get("clientMode") or "unset")

    def wait_for_client_mode(self, expected: str, timeout: float = 90.0) -> None:
        deadline = time.monotonic() + timeout
        seen: list[str] = []
        while time.monotonic() < deadline:
            cur = self.client_mode()
            if cur == expected:
                return
            if not seen or seen[-1] != cur:
                seen.append(cur)
            time.sleep(1.0)
        raise DriverError(
            f"clientMode never became {expected!r} within {timeout:.0f}s "
            f"(saw: {' -> '.join(seen) or '<nothing>'})"
        )

    def tree(self) -> list[Element]:
        r = self._call("GET", "/tree")
        raw = r.get("elements", []) if isinstance(r, dict) else (r or [])
        elements = [Element.from_json(e) for e in raw if isinstance(e, dict)]
        if self.answers_router_question and any(
                e.test_tag == ROUTER_NOT_NOW and e.can_click is not False for e in elements):
            try:
                self.click(ROUTER_NOT_NOW)
            except DriverError:
                pass  # it left, or is being saved, between the look and the press; the next look sees
        return elements

    def element(self, test_tag: str) -> Element | None:
        try:
            r = self._call("GET", f"/element/{test_tag}")
        except DriverError:
            return None
        return Element.from_json(r) if isinstance(r, dict) and r.get("testTag") else None

    def tags(self) -> set[str]:
        return {e.test_tag for e in self.tree()}

    # ---- writes -------------------------------------------------------

    def inject_file(self, filename: str, media_type: str, data: bytes, target: str = "chat") -> Any:
        """Hand `data` to a picker as if picked. CIRISClient#217.

        `target="chat"` (the default): the chat paperclip (`/inject-file` ->
        `InteractViewModel.addAttachment`, so it meets the same type, count
        and size gate a picked file does).
        `target="files"`: ARM the Files screen's add (CIRISClient#395); the next
        click on `btn_files_add` takes the file in place of opening the
        platform picker, and the upload is the screen's own. The app refuses
        it unless the add is drawn. The body for chat is unchanged, so an app
        from before the member still answers it."""
        import base64  # noqa: PLC0415

        body = {
            "filename": filename, "mediaType": media_type,
            "dataBase64": base64.b64encode(data).decode("ascii"), "sizeBytes": len(data),
        }
        if target != "chat":
            body["target"] = target
        return self._call("POST", "/inject-file", body)

    def click(self, test_tag: str) -> Any:
        """Click, and return the app's answer: `action` says whether a
        programmatic handler ran ("click") or desktop fell back to a
        coordinate click ("mouse-click"), which `click_refused` tells apart.

        Never the two that ask the real router for a port (ROUTER_OPENS), whoever plans it: a case, a flow, a walk."""
        if test_tag in ROUTER_OPENS and os.environ.get(ROUTER_ENV) != "1":
            raise DriverError(f"{test_tag} is not pressed: it asks this machine's real router to open a port (CSD-150). "
                              f"Set {ROUTER_ENV}=1 only where that is meant.")
        return self._call("POST", "/click", {"testTag": test_tag})

    def input(self, test_tag: str, text: str, clear_first: bool = True,
              verify: bool = True) -> None:
        """Type into a field, and confirm the field actually holds it.

        `success: true` used to mean the request was POSTED, not that anything
        changed (CIRISClient#31). From 0.5.200 the client acknowledges on apply,
        so this is belt and braces rather than the only defence -- but it is the
        half that keeps working against an OLDER client, and it is the half that
        catches a field applying something different from what was sent.

        A field that exposes no value is reported UNVERIFIABLE, not failed: on a
        client before 0.5.200 nothing exposed one, and failing there would make
        this driver unusable against exactly the versions worth reproducing
        against. A field that exposes a DIFFERENT value is the defect this
        exists to catch, and that raises.
        """
        self._call("POST", "/input", {"testTag": test_tag, "text": text, "clearFirst": clear_first})
        if verify and not _looks_secret(test_tag):
            self._verify_input_landed(test_tag, text)

    def _verify_input_landed(self, test_tag: str, expected: str, budget: float = 3.0) -> None:
        deadline = time.monotonic() + budget
        seen: str | None = None
        exposed = False
        while time.monotonic() < deadline:
            el = self.element(test_tag)
            if el is not None:
                value = el.input_value if el.input_value is not None else el.text
                if value is None:
                    # STRUCTURAL, NOT SLOW. A client that omits the value omits
                    # it however long we poll, so burning the budget per field
                    # buys nothing and costs real time on the slowest platform.
                    return
                exposed = True
                seen = value
                if seen == expected:
                    return
            time.sleep(0.1)
        if not exposed:
            return
        raise DriverError(
            f"/input on {test_tag!r} was acknowledged, but {budget:.0f}s later the field "
            f"holds {seen!r} rather than {expected!r} — the client reported success for "
            f"input it did not apply"
        )

    def navigate(self, screen: str) -> None:
        self._call("POST", "/navigate", {"screen": screen})

    def scroll_to(self, test_tag: str, direction: str = "down",
                  amount: int = 300, container: str | None = None) -> Any:
        """Move the screen's registered scrollable, so a click can land.

        `/click` REFUSES an element that is composed but off screen
        (CIRISClient#33) — a control the person cannot see is not a control the
        harness may drive. The remedy the app ships for that is `/scroll`, and
        this driver simply never had the method: `flow_helper.scroll_into_view`
        calls it inside a `catch AttributeError` and has therefore been quietly
        returning False on every client, for every flow, since it was written.

        The cost was measured on the nav rail, which registers a
        `rememberTestableScrollState` precisely so this would work: the screen
        atlas could reach 32 of 54 surfaces, and the 22 it missed were the ones
        sitting below the fold of a sidebar nothing could scroll.
        """
        body: dict[str, Any] = {
            "testTag": test_tag, "direction": direction, "amount": amount,
        }
        # `container` names WHICH scrollable to move. Without it the app guesses
        # — most-recent-that-can-move — and on a screen whose content scrolls
        # the guess is always the content, so the nav rail cannot be moved at
        # all from a detail screen.
        if container:
            body["container"] = container
        return self._call("POST", "/scroll", body)

    def act(self, action: str, **kw: Any) -> Any:
        return self._call("POST", "/act", {"action": action, **kw})

    def set_display_name(self, name: str) -> bool:
        """POST /display-name: the name the app SHOWS for its owner, test mode only (a blank name clears it). Never
        sent to the node; the CI label on the network record stays. True once the app answers with that name."""
        r = self._call("POST", "/display-name", {"name": name})
        return isinstance(r, dict) and r.get("success") is True and (r.get("text") or "") == name.strip()

    def screenshot(self, path: str) -> bool:
        """Ask the app to raise itself and capture. Returns False if it declined."""
        try:
            r = self._call("POST", "/screenshot", {"path": path})
        except DriverError:
            return False
        return bool(r.get("success", True)) if isinstance(r, dict) else True

    # ---- waits --------------------------------------------------------

    def wait_for_server(self, timeout: float = 90.0) -> None:
        """Block until the app's automation server answers at all."""
        deadline = time.monotonic() + timeout
        last = ""
        while time.monotonic() < deadline:
            try:
                self.health()
                return
            except DriverError as e:
                last = str(e)
                time.sleep(1.0)
        raise DriverError(f"automation server never came up within {timeout:.0f}s: {last}")

    def wait_for_ui(self, timeout: float = 120.0) -> int:
        """Block until the app has actually COMPOSED something. Returns the count.

        `wait_for_server` proves the automation SERVER answers. It is not the
        same fact as the app having a UI, and on desktop it is not even close:
        `Main.kt` starts the server before `application { Window { … } }`, so
        /health returns 200 in about half a second while the tree is still
        empty. Measured on the 0.5.217 jar, at the instant /health answered:

            /state       screen="unknown"  clientMode="unset"  nodeUrl=""
            /tree        0 elements
            /screenshot  503 — window not available

        A caller that walks at that moment asserts nothing: "everything tagged
        is drivable" and "no ghosts" are both trivially true of an empty tree.
        Returns 0 rather than raising, so the caller decides — the gate reports
        it as a failed step with a reason, which is more useful than an
        exception that loses the count.
        """
        deadline = time.monotonic() + timeout
        best = 0
        while time.monotonic() < deadline:
            try:
                best = len(self.tree())
                if best > 0:
                    return best
            except DriverError:
                pass
            time.sleep(0.5)
        return best

    def wait_for_element(self, test_tag: str, timeout: float = 60.0) -> Element:
        deadline = time.monotonic() + timeout
        seen: set[str] = set()
        last_error = ""
        while time.monotonic() < deadline:
            # A /tree read that fails mid-transition is not an answer: keep
            # asking until the deadline (Android, run 36910751218: csd_047's
            # wait gave up in 314 ms while the tag it waited for was composing).
            try:
                elements = self.tree()
            except DriverError as e:
                last_error = str(e)
                time.sleep(0.5)
                continue
            for e in elements:
                seen.add(e.test_tag)
                if e.test_tag == test_tag:
                    return e
            time.sleep(0.5)
        near = ", ".join(sorted(seen)[:25]) or "<nothing registered>"
        why = f"; last /tree error: {last_error}" if last_error else ""
        raise DriverError(
            f"element {test_tag!r} never appeared within {timeout:.0f}s "
            f"(screen={self.screen()!r}; registered: {near}{why})"
        )

    def wait_for_screen(self, screen: str, timeout: float = 90.0) -> None:
        deadline = time.monotonic() + timeout
        seen: list[str] = []
        while time.monotonic() < deadline:
            cur = self.screen()
            if cur == screen:
                return
            if not seen or seen[-1] != cur:
                seen.append(cur)
            time.sleep(0.5)
        raise DriverError(
            f"screen {screen!r} never reached within {timeout:.0f}s (saw: {' -> '.join(seen) or '<none>'})"
        )
