"""Sign in to a node whose owner already exists, and the failure type every session path raises.

The first session is made by the card runner (`ciris_harness.first_run.establish`, from CSD-083/082 and CSD-147);
the scripted wizard that used to live here (`run_setup`, `setup_outcomes`, `CIRIS_FIRST_RUN=script`) is gone: it
drove the old wizard's tags, which the first-run rebuild removed. What stays is what the harness's ports and the
flows suite call:

  SessionUnavailable   the host's failure type (host_adapters.register_host, `failure`): raised, never swallowed
  log_in               run_flows.sign_in, when the card run lands on Login (an owned node), and the flows' re-sign-in
"""

from __future__ import annotations

import time

from testing.driver import ROUTER_NOT_NOW, DriverError, TestAutomationServer

class SessionUnavailable(RuntimeError):
    """No session could be established. Raised, never swallowed into a skip."""


def _tags(drv: TestAutomationServer) -> set[str]:
    return {e.test_tag for e in drv.tree()}


#: How a platform refuses a click on a disabled control: every platform from
#: 0.5.225 (DisabledControls, HTTP 409), and iOS/Android before it (HTTP 404).
DISABLED_ANSWERS = ("is disabled", "No click handler")


def log_in(drv: TestAutomationServer, username: str, password: str,
           timeout: float = 90.0) -> str:
    """Sign in and return the screen the client lands on (at once, when the
    wizard already signed the owner in)."""
    if drv.screen() not in ("Login", "Setup"):
        return drv.screen()
    if "btn_local_login" in _tags(drv):
        drv.click("btn_local_login")
        time.sleep(1.5)
    for tag, value in (("input_username", username), ("input_password", password)):
        try:
            drv.input(tag, value)
        except DriverError as e:
            raise SessionUnavailable(f"login: {tag} would not accept input ({e})") from e
    # The submit refuses while either field is blank (its handler is disabled
    # with the button, CIRISClient#69); on iOS the typed values reach the
    # ViewModel a beat late. "Not yet" is retried, bounded, like Next.
    for attempt in range(10):
        try:
            drv.click("btn_login_submit")
            break
        except DriverError as e:
            if attempt == 9 or not any(w in str(e) for w in DISABLED_ANSWERS):
                raise SessionUnavailable(f"login: btn_login_submit stayed disabled ({e})") from e
            time.sleep(1.0)

    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        screen = drv.screen()
        if screen != "Login":
            return screen
        time.sleep(1.5)
    raise SessionUnavailable(f"still on Login after {timeout:.0f}s{_why_login_failed(drv)}")


def answer_router_question(drv) -> bool:
    """Look, and "Not now" is pressed if setup is asking about the router. True when it was asking. Never "Allow": a run
    must not ask anybody's router for a port.

    The driver does this by itself whenever a look at the app finds the question (testing/driver.py says when and why);
    this is for a caller that must look now, because it reads only the app's /state."""
    try:
        if ROUTER_NOT_NOW not in drv.tags():
            return False
        if not getattr(drv, "answers_router_question", False):   # else that look pressed it
            drv.click(ROUTER_NOT_NOW)
    except Exception:  # noqa: BLE001 — the app may leave between the look and the press; the caller looks again
        return False
    return True


def _node_setup_required(node_url: str) -> bool | None:
    """The NODE's own first-run predicate (`GET /v1/setup/status`), or None
    when it cannot be read. Best effort: this is a diagnosis, never a gate."""
    import json  # noqa: PLC0415
    import urllib.request  # noqa: PLC0415
    try:
        with urllib.request.urlopen(f"{node_url.rstrip('/')}/v1/setup/status", timeout=5) as r:
            body = json.loads(r.read().decode("utf-8", "replace"))
    except Exception:  # noqa: BLE001 — unreadable is "cannot say"
        return None
    data = body.get("data", body) if isinstance(body, dict) else {}
    value = data.get("setup_required") if isinstance(data, dict) else None
    return value if isinstance(value, bool) else None


def _why_login_failed(drv: TestAutomationServer) -> str:
    """Which side was wrong when the client's login form refused the fixture's
    owner: the node (it has an owner and these are not its credentials) or
    the client (the node says setup is required — it has NO owner — and the
    client offered a password form instead of the wizard). Read off the
    node's own predicate, from the node URL the client reports in `/state`."""
    try:
        node_url = str(drv.state().get("nodeUrl") or "")
    except Exception:  # noqa: BLE001 — an older client serves no /state
        node_url = ""
    if not node_url:
        return ""
    required = _node_setup_required(node_url)
    if required is True:
        return (f"; the node at {node_url} says setup_required=true (it has no owner), yet the "
                f"client offered a login form instead of the wizard: the client's first-run "
                f"check is wrong, not these credentials (CIRISApp.checkFirstRunStatus, NODE-only branch)")
    if required is False:
        return f"; the node at {node_url} has an owner, and these are not its credentials"
    return f"; the node at {node_url} could not say whether it has an owner"
