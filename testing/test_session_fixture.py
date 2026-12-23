"""What is left of the session fixture: signing in to an owned node.

The scripted wizard (`run_setup`, `setup_outcomes`) and its tests are gone: the card runner makes the first session
(ciris_harness.first_run). `log_in` stays because run_flows.sign_in calls it when the card run lands on Login.
Driven against a fake client on a fake clock.
"""

from __future__ import annotations

import pytest

from testing.driver import Element
from testing.gate import session_fixture as sf

class _Clock:
    def __init__(self):
        self.t = 0.0

    def monotonic(self):
        return self.t

    def sleep(self, s):
        self.t += s


def _el(tag, text=None, can_click=True):
    return Element(test_tag=tag, x=0, y=0, width=10, height=10, text=text, can_click=can_click)


class _OwnedLogin:
    """A client that has judged the node OWNED: `btn_local_login` reveals the
    login FORM (LoginScreen: `if (isFirstRun) onLocalLogin() else
    showLoginForm`), never the wizard, and no `txt_owner_hint` composes
    (the node serves no owner hint). The Android leg's shape, run
    36600766576."""

    def __init__(self):
        self.form = False
        self.clicks: list[str] = []
        self.inputs: dict[str, str] = {}

    def screen(self):
        return "Login"

    def tree(self):
        if self.form:
            return [_el(t) for t in ("input_username", "input_password", "btn_login_submit")]
        return [_el("btn_local_login")]

    def click(self, tag):
        self.clicks.append(tag)
        if tag == "btn_local_login":
            self.form = True

    def input(self, tag, text):
        self.inputs[tag] = text

    def state(self):
        return {"screen": "Login", "clientMode": "NODE", "nodeUrl": "http://127.0.0.1:4243"}


def test_a_refused_sign_in_says_which_side_was_wrong(monkeypatch):
    """The Android leg's actual state: the node has NO owner (its own
    /v1/setup/status says setup_required=true) and the client offered a
    password form anyway. The fixture names the client's first-run check,
    not its credentials."""
    monkeypatch.setattr(sf, "time", _Clock())
    monkeypatch.setattr(sf, "_node_setup_required", lambda url: True)
    w = _OwnedLogin()
    w.form = True
    with pytest.raises(sf.SessionUnavailable) as e:
        sf.log_in(w, "qaadmin", "QaAdmin!2345", timeout=10)
    msg = str(e.value)
    assert "setup_required=true" in msg and "first-run check is wrong" in msg, msg
    assert "127.0.0.1:4243" in msg

    monkeypatch.setattr(sf, "_node_setup_required", lambda url: False)
    with pytest.raises(sf.SessionUnavailable) as e:
        sf.log_in(w, "qaadmin", "QaAdmin!2345", timeout=10)
    assert "has an owner, and these are not its credentials" in str(e.value)


class _AskingApp:
    """An app whose setup has ended and which asks about the router before it opens (CSD-150), or does not ask."""

    def __init__(self, asks: bool):
        self.asks, self.clicks = asks, []

    def screen(self):
        return "Setup" if self.asks else "CommunityChats"

    def state(self):
        return {"screen": self.screen(), "destination": "" if self.asks else "chats"}

    def tags(self):
        return {"btn_direct_connect_not_now", "btn_direct_connect_allow"} if self.asks else {"screen_community_chats"}

    def click(self, tag):
        self.clicks.append(tag)
        self.asks = False


def test_the_router_question_is_answered_not_now_and_nothing_else_is_pressed():
    app = _AskingApp(asks=True)
    assert sf.answer_router_question(app)
    assert app.clicks == ["btn_direct_connect_not_now"]
    assert not sf.answer_router_question(app), "once it is answered there is nothing to press"
    assert app.clicks == ["btn_direct_connect_not_now"]


def test_a_journey_waiting_for_the_shell_answers_it():
    from testing.gate.host_adapters import _Shell

    app = _AskingApp(asks=True)
    assert _Shell.place("desktop", app)["screen"] == "Setup"
    assert app.clicks == ["btn_direct_connect_not_now"]
    assert _Shell.place("desktop", app)["destination"] == "chats"


def test_signing_in_goes_past_it(monkeypatch):
    from ciris_harness import first_run
    from testing.gate import run_flows

    monkeypatch.setattr(first_run, "establish", lambda *a, **k: None)
    monkeypatch.setattr(run_flows.time, "sleep", lambda s: None)
    app = _AskingApp(asks=True)
    assert run_flows.sign_in(app, "u", "p") == "CommunityChats"
    assert app.clicks == ["btn_direct_connect_not_now"]
