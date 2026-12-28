"""The other person's app: a second desktop app on this machine, signed in on the peer's node, that plays its part.

A journey drives one app (ciris_harness.journey). A scene with two people needs the other one to do something: answer
the call, show a screen. The seed that makes that person (task_seed.peer_contact) starts this when it has an `app:`:

    app:
      leg:   {owner_name: "Maya Chen", camera: call_woman, microphone: silence}    # the app the engine drives
      media: {camera: call_man, microphone: silence, screen: cat_slideshow}        # this one
      does:                                      # in order, each a press in this app
        - {answer: {after_s: 2.5}}               # answers the ring, 2.5 s after it is drawn
        - {show_screen: {after_s: 4, for_s: 14}} # shares its screen 4 s after both are in the call, for 14 s
      hold:  {press: btn_call_leave, after_s: 10}
      film:  true

`camera`, `microphone` and `screen` are ids of marketing_media.json. The files are handed over with POST /inject-media,
in test mode, by path: both apps are on the machine that runs this.

`hold` is how the two sides keep time. The engine presses the leg's next control as soon as the screen allows it, and
its `pace` is one number for every step. So the leg's press named here waits until this app has done everything in
`does` and has had the other's picture for `after_s` seconds (`before_press`, called by the host's screen part). If this
app's part failed, that press fails with its words, so the run stops there and names the cause.

`film` records this app's window beside the leg's own clip, to `<capture dir>/other_side/<name>.mp4`, where the leg has
an ffmpeg (a leg that films installs one).

THE PERSON'S OWN APP AND NODE ARE NEVER TOUCHED. The app gets its own CIRIS_HOME and Java home, and a `ciris-server`
first on its PATH that refuses to start: an app whose node stopped would otherwise start the one it finds there.
"""

from __future__ import annotations

import os
import re
import shutil
import socket
import subprocess
import sys
import threading
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable, Optional

MEDIA_KINDS = ("camera", "microphone", "screen")
ACTS = {"answer": {"after_s"}, "show_screen": {"after_s", "for_s"}}
#: Seconds one step of the other person may take: the ring crossing, the picture arriving, the share starting.
STEP_S = 90.0
OTHER_PICTURE = r"media_call_video_.+"


class PartFailed(RuntimeError):
    """The other person's app could not do its part; the message says which and what the screen had."""


def check(app: dict) -> list[str]:
    """What is wrong with a seed's `app:`, without starting anything."""
    from testing.gate import marketing_media as mm  # noqa: PLC0415
    if not isinstance(app, dict):
        return [f"`app:` is a mapping, not {app!r}"]
    out = [f"`app:` has unknown member(s) {bad}" for bad in [sorted(set(app) - {"leg", "media", "does", "hold", "film"})] if bad]
    doc = mm.load()
    known = {i["id"] for i in [*doc["items"], *doc["made"]]}
    for where, m in (("leg", app.get("leg") or {}), ("media", app.get("media") or {})):
        allowed = {*MEDIA_KINDS, "owner_name"} if where == "leg" else set(MEDIA_KINDS)
        for k, v in m.items():
            if k not in allowed:
                out.append(f"`app.{where}` has no `{k}` (it has {sorted(allowed)})")
            elif k in MEDIA_KINDS and v not in known:
                out.append(f"`app.{where}.{k}`: marketing_media.json has no {v!r}")
    for act in app.get("does") or []:
        if not isinstance(act, dict) or len(act) != 1 or next(iter(act)) not in ACTS:
            out.append(f"`app.does`: {act!r} is one of {sorted(ACTS)}")
            continue
        name, args = next(iter(act.items()))
        if set(args or {}) - ACTS[name]:
            out.append(f"`app.does`: {name} takes {sorted(ACTS[name])}, not {sorted(args)}")
        if name == "show_screen" and "screen" not in (app.get("media") or {}):
            out.append("`app.does`: show_screen needs `app.media.screen`: without one the system's own picker opens")
    hold = app.get("hold")
    if hold is not None and set(hold) != {"press", "after_s"}:
        out.append("`app.hold` is {press: <tag>, after_s: <seconds>}")
    return out


def free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def media_paths(given: dict) -> dict[str, Path]:
    """{kind: the file} for the ids a side names, fetched and converted where the cache has none."""
    from testing.gate import marketing_media as mm  # noqa: PLC0415
    ids = {k: v for k, v in given.items() if k in MEDIA_KINDS}
    ready = mm.prepare(sorted(set(ids.values()))) if ids else {}
    return {k: ready[v] for k, v in ids.items()}


def give_media(drv, given: dict) -> None:
    for kind, path in media_paths(given).items():
        drv._call("POST", "/inject-media", {"kind": kind, "path": str(path)})  # noqa: SLF001 — raises on a refusal


class DesktopApp:
    """One desktop app in test mode, on a node that already runs, with a home and a Java home of its own."""

    def __init__(self, jar: Path, node_url: str, work: Path, port: Optional[int] = None):
        self.jar, self.node_url, self.work = Path(jar), node_url.rstrip("/"), Path(work)
        self.port = port or 0          # chosen in `up`: a port free now may be a node's by then
        self.log = self.work / "app.log"
        self.proc: Optional[subprocess.Popen] = None

    @property
    def test_url(self) -> str:
        return f"http://127.0.0.1:{self.port}"

    def env(self) -> dict:
        shims = self.work / "bin"
        shims.mkdir(parents=True, exist_ok=True)
        shim = shims / "ciris-server"
        shim.write_text("#!/bin/sh\necho 'refused: this test app starts no node of its own' >&2\nexit 1\n", encoding="utf-8")
        shim.chmod(0o755)
        env = {k: v for k, v in os.environ.items() if not k.startswith("CIRIS_") or k.startswith("CIRIS_VARIANT_")}
        env.update(CIRIS_HOME=str(self.work / "home"), CIRIS_TEST_MODE="true", CIRIS_TEST_PORT=str(self.port),
                   CIRIS_NODE_URL=self.node_url, CIRIS_DEVICE_CLASS="laptop",
                   PATH=f"{shims}{os.pathsep}{env.get('PATH', '')}")
        return env

    def command(self) -> list[str]:
        # CIRIS_FILM_SCALE=2: every point is drawn as four pixels, so the window is filmed at 2400 x 1600 (docs/filming.md).
        scale = os.environ.get("CIRIS_FILM_SCALE", "").strip()
        cmd = ["java", f"-Duser.home={self.work / 'java-home'}", "-Duser.language=en",
               *([f"-Dsun.java2d.uiScale={float(scale):g}"] if scale else []), "-jar", str(self.jar)]
        if sys.platform.startswith("linux") and not os.environ.get("DISPLAY") and shutil.which("xvfb-run"):
            cmd = ["xvfb-run", "-a", "-s", "-screen 0 2560x1700x24", *cmd]      # room for the window at twice its size
        return cmd

    def up(self, timeout: float = 150.0):
        from testing.driver import DriverError, TestAutomationServer  # noqa: PLC0415
        for d in ("home", "java-home"):
            (self.work / d).mkdir(parents=True, exist_ok=True)
        self.port = self.port or free_port()
        kw: dict = {"start_new_session": True} if os.name == "posix" else {}
        with self.log.open("ab") as fh:
            self.proc = subprocess.Popen(self.command(), stdout=fh, stderr=subprocess.STDOUT, env=self.env(),
                                         cwd=str(self.work), **kw)
        drv = TestAutomationServer(base_url=self.test_url, timeout=20.0)
        try:
            drv.wait_for_server(timeout)
            drv.wait_for_ui(timeout)
        except DriverError as e:
            tail = self.log.read_text(encoding="utf-8", errors="replace")[-600:]
            self.down()
            raise PartFailed(f"the app never came up at {self.test_url}: {e}; its log ends: {tail}") from None
        return drv

    def down(self) -> None:
        from testing.gate.two_node import _terminate  # noqa: PLC0415
        if self.proc is not None:
            _terminate(self.proc.pid, self.proc)
            self.proc = None


@dataclass
class OtherPerson:
    """The other person at their app: signed in, in the chat, doing `does` in a thread of its own."""

    app: DesktopApp
    name: str
    does: list = field(default_factory=list)
    hold: Optional[dict] = None
    log: Callable = print
    step_s: float = STEP_S
    sleep: Callable = time.sleep
    drv: object = None
    #: The leg's app, for the one thing its person does before the film (`seen_in_people`).
    leg: object = None
    failure: str = ""
    notes: list = field(default_factory=list)
    _done: threading.Event = field(default_factory=threading.Event, repr=False)
    _stop: threading.Event = field(default_factory=threading.Event, repr=False)
    _recorder: object = None

    def log_in(self, username: str, password: str, media: dict) -> None:
        """The app up, signed in, named, and given what its camera, microphone and screen play."""
        from testing.driver import DriverError  # noqa: PLC0415
        from testing.gate import session_fixture  # noqa: PLC0415
        self.drv = self.app.up()
        try:
            self.wait("btn_local_login|input_username")       # the app opens on Startup, which is no place to sign in
            session_fixture.log_in(self.drv, username, password)
            if not self.drv.set_display_name(self.name):
                raise PartFailed(f"the app did not take the name {self.name!r}")
            give_media(self.drv, media)
        except (DriverError, session_fixture.SessionUnavailable) as e:
            raise PartFailed(f"{self.name}'s app: {e}") from None

    def sign_in(self, username: str, password: str, room: str, media: dict) -> None:
        from testing.driver import DriverError  # noqa: PLC0415
        self.log_in(username, password, media)
        try:
            self.press(rf"btn_community_chats_open_pair\.{re.escape(room)}")
            self.wait("btn_chat_call")
        except DriverError as e:
            raise PartFailed(f"{self.name}'s app: {e}") from None

    def seen_in_people(self, key_id: str) -> None:
        """The leg's person looks at People and comes back to Chats, before the film. The app read its contacts when it
        opened, before this person was one, and reads them again on that page; without it the call's tile says a
        piece of their key and not their name."""
        end = time.monotonic() + self.step_s
        self.leg.click("destination_people")
        while not any(e.test_tag == f"contacts_row_{key_id}" and self.name in (e.text or "") for e in self.leg.tree()):
            if time.monotonic() >= end:
                raise PartFailed(f"the leg's app never listed {self.name} in People")
            self.sleep(0.5)
        self.leg.click("destination_chats")
        self.sleep(1.5)

    # ── one look, one press ──────────────────────────────────────────────

    def wait(self, pattern: str, seconds: Optional[float] = None) -> str:
        """The first tag on this app's screen that is `pattern`, waited for."""
        from testing.driver import DriverError  # noqa: PLC0415
        end, tags = time.monotonic() + (seconds or self.step_s), []
        while not self._stop.is_set():
            try:
                tags = sorted(self.drv.tags())
            except DriverError:         # between two screens
                tags = []
            hit = next((t for t in tags if re.fullmatch(pattern, t)), None)
            if hit:
                return hit
            if time.monotonic() >= end:
                raise PartFailed(f"{self.name}'s app never drew {pattern}; it had {tags[:40]}")
            self.sleep(0.3)
        raise PartFailed("the scene was stopped")

    def press(self, pattern: str) -> None:
        self.drv.click(self.wait(pattern))

    # ── the part ─────────────────────────────────────────────────────────

    def answer(self, after_s: float = 2.0) -> None:
        tag = self.wait(r"btn_call_answer_.+")
        self.sleep(after_s)
        self.drv.click(tag)
        self.wait(OTHER_PICTURE)
        self.log(f"  [scene] {self.name} answered and sees the other person")

    def show_screen(self, after_s: float = 3.0, for_s: float = 12.0) -> None:
        """Camera off, the screen shown, camera on again just before it ends. With both on, the shared screen is drawn under the camera's
        picture, below the fold of a window this size, and scrolling to it cuts the person off at the neck."""
        self.wait(OTHER_PICTURE)
        self.sleep(after_s)
        self.press("btn_call_camera")
        self.press("btn_call_share")
        self.press("btn_call_share_pick_supplied_screen")
        self.wait("btn_call_share_stop")
        self.log(f"  [scene] {self.name} is showing a screen")
        self.sleep(for_s)
        self.press("btn_call_camera")           # first, so his picture is there when the screen goes
        self.sleep(1.5)
        self.press("btn_call_share_stop")

    def play(self) -> None:
        def run() -> None:
            try:
                for act in self.does:
                    name, args = next(iter(act.items()))
                    getattr(self, name)(**(args or {}))
            except Exception as e:  # noqa: BLE001 — said by the press that waits for this part
                self.failure = f"{type(e).__name__}: {e}"
                self.log(f"  [scene] {self.name}'s part stopped: {self.failure}")
            finally:
                self._done.set()
        threading.Thread(target=run, name="ciris-other-person", daemon=True).start()

    def before_press(self, tag: str) -> None:
        """The leg is about to press `tag`: when it is the one `hold` names, wait for this person's part, then hold."""
        if not self.hold or tag != self.hold["press"]:
            return
        total = sum(float(v) for a in self.does for v in (next(iter(a.values())) or {}).values())
        if not self._done.wait(total + self.step_s * max(1, len(self.does))):
            raise PartFailed(f"{self.name} had not finished when the scene needed {tag}")
        if self.failure:
            raise PartFailed(f"{self.name}'s part failed, so {tag} was not pressed: {self.failure}")
        self.sleep(float(self.hold["after_s"]))

    # ── the camera ───────────────────────────────────────────────────────

    def film(self, path: Path) -> None:
        from testing.gate import capture_parts  # noqa: PLC0415
        path.parent.mkdir(parents=True, exist_ok=True)
        self._recorder = capture_parts.record(self.name, self.drv, str(path), platform="desktop")
        self.notes.append(f"{self.name}'s window is filmed to {path}")

    def down(self) -> None:
        self._stop.set()
        try:
            if self._recorder is not None:
                if not self._recorder.stop():
                    self.notes.append(f"{self.name}'s clip was not made: {getattr(self._recorder, 'notes', '')}")
                self._recorder = None
        finally:
            if self in ON_STAGE:
                ON_STAGE.remove(self)
            self.app.down()


@dataclass
class Look:
    """The leg's own person looks through the photographs of the chat before they write: the first one whole, and where
    the app has a button for it (a computer) the next ones, then back to the chat. Presses of the leg's app that no
    card's plan has: CSD-091's model holds a photo's place and not one that is open whole (`photo`, `picture_whole`)."""

    leg: object
    photos: int
    before: str = "input_chat_body"
    first_s: float = 2.5
    each_s: float = 2.2
    log: Callable = print
    sleep: Callable = time.sleep
    step_s: float = STEP_S
    done: bool = False

    def _tags(self) -> list[str]:
        from testing.driver import DriverError  # noqa: PLC0415
        try:
            return sorted(self.leg.tags())
        except DriverError:                 # between two screens
            return []

    def _until(self, says: str, ready: Callable) -> list[str]:
        end, tags = time.monotonic() + self.step_s, []
        while True:
            tags = self._tags()
            if ready(tags):
                return tags
            if time.monotonic() >= end:
                raise PartFailed(f"the leg's app never drew {says}; it had {tags[:40]}")
            self.sleep(0.3)

    def before_press(self, tag: str) -> None:
        if self.done or tag != self.before:
            return
        self.done = True
        drawn = r"media_chat_picture\..+"
        self._until(f"{self.photos} photographs",
                    lambda t: sum(bool(re.fullmatch(drawn, x)) for x in t) >= self.photos)
        self.sleep(self.first_s)
        # In the chat's order: from the first one, "next" goes through them all.
        first = min((e for e in self.leg.tree() if re.fullmatch(drawn, e.test_tag)), key=lambda e: (e.y, e.x))
        self.leg.click(first.test_tag)
        self._until("the photograph whole", lambda t: any(x.startswith("media_chat_picture_whole.") for x in t))
        self.sleep(self.each_s)
        for _ in range(self.photos - 1):
            if "btn_chat_picture_next" not in self._tags():
                break
            self.leg.click("btn_chat_picture_next")
            self.sleep(self.each_s)
        self.leg.click("btn_chat_picture_close")
        self._until("the chat again", lambda t: not any(x.startswith("media_chat_picture_whole.") for x in t))
        self.sleep(1.0)
        self.log("  [scene] the leg's person looked through the photographs")

    def down(self) -> None:
        if self in ON_STAGE:
            ON_STAGE.remove(self)


#: Who is on stage in this run. The host's screen part asks them before each press and each typing of the leg's app.
ON_STAGE: list = []


def before_press(tag: str) -> None:
    for person in list(ON_STAGE):
        person.before_press(tag)
