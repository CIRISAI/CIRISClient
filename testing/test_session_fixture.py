"""What is left of the session fixture: signing in to an owned node, and the with-AI choice that never shows its key.

The scripted wizard (`run_setup`, `setup_outcomes`) and its tests are gone: the card runner makes the first session
(ciris_harness.first_run). `log_in` stays because run_flows.sign_in calls it when the card run lands on Login.
Driven against a fake client on a fake clock.
"""

from __future__ import annotations

import pytest

from testing.driver import Element
from testing.gate import session_fixture as sf

KEY = "sk-ant-api03-" + "Qq7" * 20 + "-AA"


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


def test_the_choice_never_shows_its_key(monkeypatch):
    monkeypatch.setenv("QA_KEY", KEY)
    c = sf.LlmChoice.from_env("anthropic", "claude-sonnet-5-5", "QA_KEY")
    assert KEY not in repr(c) and KEY not in str(c)
    assert KEY not in c.scrub(f"the provider said no to {KEY}")
    monkeypatch.setenv("QA_KEY", " ")
    with pytest.raises(sf.SessionUnavailable, match=r"\$QA_KEY"):
        sf.LlmChoice.from_env("anthropic", "m", "QA_KEY")
