#!/usr/bin/env python3
"""The marketing scene of the AI assistant at home: it is connected to Home Assistant, and then asked for the lamp.

    python3 -m testing.gate.film_assistant --agent-python <venv>/bin/python --jar <the jar> --out film [--model openrouter:<id>]

Linux, on a machine of its own (a CI runner): the simulated home of `ciris-harness smart-home` (Home Assistant in a
container, one lamp), the released assistant with its own node, the released app, and a browser beside it. The whole screen is filmed, so
a viewer sees the question and the lamp in one picture.

What a person does is done in the app and on Home Assistant's own sign-in page: nothing is connected behind the scenes.
Every request to the lamp is read back from Home Assistant itself, and a run whose lamp did not do it fails. When the
camera is off, the harness's own check asks the same assistant again (`smart-home.json`).

`--model mock:llm` (the default) rehearses with the assistant's test model, which is told the tool to use. Its answers are
scripted, so its clip is a rehearsal and never marketing. A provider's model reads its key from the environment
(ciris-harness with_ai.PROVIDER_SECRETS).
"""

from __future__ import annotations

import argparse
import json
import os
import re
import secrets
import shutil
import signal
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from typing import Callable, Optional, Sequence

from ciris_harness import smart_home
from ciris_harness.smart_home import LAMP, http

ROOT = Path(__file__).resolve().parents[2]
HA, NODE, AGENT = "http://127.0.0.1:8123", "http://127.0.0.1:4243", "http://127.0.0.1:8080"
APP_PORT = 9091
SCREEN, APP_W, APP_SCALE, PAGE_SCALE = (3200, 1800), 2000, 2, 2
OWNER = "maya"
#: What is asked: (name, the words a person types, what the test model is told, what the lamp must then say).
ASKS = [
    ("warm", "How warm is it in the living room?", "$tool ha_sensor_query entity_id=sensor.living_room_temperature", lambda x: True),
    ("on", "Please turn on the living room lamp.",
     f"$tool ha_device_control entity_id={LAMP} action=turn_on", lambda x: x["on"]),
    ("dim", "Can you dim it to about 30 percent?",
     f"$tool ha_device_control entity_id={LAMP} action=turn_on brightness=76",
     lambda x: x["on"] and smart_home.about(x["brightness"], 30)),
    ("off", "Thank you. You can turn it off now.",
     f"$tool ha_device_control entity_id={LAMP} action=turn_off", lambda x: not x["on"]),
]


class FilmFailed(RuntimeError):
    pass


def say(text: str) -> None:
    print(f"film: {text}", flush=True)


def until(what: str, ask: Callable, wait: float, every: float = 0.5):
    end = time.monotonic() + wait
    while True:
        got = ask()
        if got:
            return got
        if time.monotonic() >= end:
            raise FilmFailed(f"{what}: not after {wait:.0f} s")
        time.sleep(every)



class Scene:
    def __init__(self, python: Path, jar: Path, out: Path, model: str, fresh: float = smart_home.FRESH_S):
        self.python, self.jar, self.out, self.model = python, jar, out.resolve(), model
        self.fresh = fresh
        # Outside what is uploaded: the assistant keeps its AI provider's key in its home.
        self.work = Path(tempfile.mkdtemp(prefix="film-assistant-"))
        self.procs: list = []
        self.home, self.page, self.play, self.context, self.recorder = smart_home.Home(self.work), None, None, None, None
        self.marks: list = []
        self.asked = self.work / "asked-to-open"
        self.password = "aA1!" + secrets.token_urlsafe(12)      # never a dash first: a command line would read an option

    # ── the stage ──
    def start(self, name: str, argv: list, env: Optional[dict] = None) -> subprocess.Popen:
        fh = (self.out / f"{name}.log").open("wb")
        p = subprocess.Popen([str(a) for a in argv], stdout=fh, stderr=subprocess.STDOUT, env=env or dict(os.environ), start_new_session=True)
        self.procs.append((name, p))
        return p

    def screen_up(self) -> None:
        self.start("xvfb", ["Xvfb", ":77", "-screen", "0", f"{SCREEN[0]}x{SCREEN[1]}x24", "-nolisten", "tcp"])
        os.environ["DISPLAY"] = ":77"
        until("the screen", lambda: Path("/tmp/.X11-unix/X77").exists(), 20)
        # The app asks the system to open the sign-in page. Here that is this scene's own browser window.
        shims = self.work / "bin"
        shims.mkdir(parents=True)
        (shims / "xdg-open").write_text(f'#!/bin/sh\nprintf "%s" "$1" > "{self.asked}.new" && mv "{self.asked}.new" "{self.asked}"\n', encoding="utf-8")
        (shims / "xdg-open").chmod(0o755)
        apps = Path.home() / ".local/share/applications"
        apps.mkdir(parents=True, exist_ok=True)
        (apps / "film-browser.desktop").write_text(f"[Desktop Entry]\nType=Application\nName=Film\nExec={shims}/xdg-open %u\n"
                                                   "MimeType=x-scheme-handler/http;x-scheme-handler/https;\n", encoding="utf-8")
        (apps / "mimeapps.list").write_text("[Default Applications]\nx-scheme-handler/http=film-browser.desktop\n"
                                            "x-scheme-handler/https=film-browser.desktop\n", encoding="utf-8")
        os.environ["PATH"] = f"{shims}{os.pathsep}{os.environ['PATH']}"

    def assistant_up(self) -> None:
        mock = self.model.startswith("mock")
        env = {k: v for k, v in os.environ.items() if not k.endswith("_API_KEY")}      # the key is typed in the app, by a person
        env.update(CIRIS_HOME=str(self.work / "home"), CIRIS_DEVICE_CLASS="laptop", CIRIS_TRACE_RUN_KIND="qa",
                   CIRIS_NODE_IDENTITY_TTL_S="7200", PYTHONUNBUFFERED="1", **({"CIRIS_MOCK_LLM": "true"} if mock else {}))
        (self.work / "home").mkdir(parents=True)
        self.start("agent", [self.python, "-m", "ciris_engine.cli", "--adapter", "api", "--port", "8080", *(["--mock-llm"] if mock else [])], env)

        def ready():
            d = http("GET", f"{AGENT}/v1/system/health")[1]
            return (d.get("data") or d).get("initialization_complete")
        until("the assistant", ready, 300, 2)
        until("its node", lambda: http("GET", f"{NODE}/health")[0] == 200, 60, 1)

    def app_up(self) -> None:
        from testing.driver import TestAutomationServer  # noqa: PLC0415
        env = {k: v for k, v in os.environ.items() if not k.endswith("_API_KEY")}
        env.update(CIRIS_HOME=str(self.work / "home"), CIRIS_TEST_MODE="true", CIRIS_TEST_PORT=str(APP_PORT), CIRIS_DEVICE_CLASS="laptop")
        self.start("app", ["java", f"-Duser.home={self.work / 'java-home'}", "-Duser.language=en",
                           f"-Dsun.java2d.uiScale={APP_SCALE}", "-jar", self.jar], env)
        self.drv = TestAutomationServer(base_url=f"http://127.0.0.1:{APP_PORT}", timeout=20.0)
        self.drv.wait_for_server(150)
        self.drv.wait_for_ui(150)

    def first_run(self) -> None:
        """Setup, as a person does it, unfilmed: `marketing_first_run` films it."""
        from ciris_harness import with_ai  # noqa: PLC0415
        argv = [shutil.which("ciris-harness") or "ciris-harness", "run", "new_id_with_agent", "--mode", "agent",
                "--test-url", f"http://127.0.0.1:{APP_PORT}", "--node-url", NODE, "--agent-url", AGENT, "--username", OWNER,
                "--password", self.password, *with_ai.text_argv(self.model), "--timeout", "150", "--no-display-name",
                "--record", str(self.out / "first-run.json")]
        with (self.out / "first-run.log").open("wb") as fh:
            rc = subprocess.run(argv, cwd=ROOT, stdout=fh, stderr=subprocess.STDOUT, timeout=900,
                                env={**os.environ, "HARNESS_MODEL": self.model, "HARNESS_CARD_MODE": "agent", "PYTHONPATH": str(ROOT)}).returncode
        if rc:
            raise FilmFailed(f"the first run ended {rc}: {(self.out / 'first-run.log').read_text(errors='replace', encoding='utf-8')[-1500:]}")
        if self.has("btn_direct_connect_not_now"):
            self.drv.click("btn_direct_connect_not_now")
        until("the app after setup", lambda: self.has("destination_more"), 90)
        self.drv.set_display_name("Maya Chen")
        say("the first run is done")

    def browser_up(self) -> None:
        from playwright.sync_api import sync_playwright  # noqa: PLC0415
        self.play = sync_playwright().start()
        prefs = self.work / "browser" / "Default"
        prefs.mkdir(parents=True)       # no "Save password?" over the lamp
        (prefs / "Preferences").write_text(json.dumps({"credentials_enable_service": False,
                                                       "profile": {"password_manager_enabled": False, "password_manager_leak_detection": False}}), encoding="utf-8")
        w = SCREEN[0] - APP_W
        self.context = self.play.chromium.launch_persistent_context(
            str(self.work / "browser"), channel="chrome", chromium_sandbox=True, headless=False, no_viewport=True, color_scheme="light", ignore_default_args=["--enable-automation"],
            args=[f"--app={HA}/manifest.json", f"--window-position={int(APP_W / PAGE_SCALE)},0",
                  f"--window-size={int(w / PAGE_SCALE)},{int(SCREEN[1] / PAGE_SCALE)}", f"--force-device-scale-factor={PAGE_SCALE}",
                  "--disable-features=Translate", "--password-store=basic"])
        self.page = self.context.pages[0]
        t = self.home.tokens
        self.page.evaluate("t => localStorage.setItem('hassTokens', JSON.stringify(t))",
                           {**t, "hassUrl": HA, "clientId": f"{HA}/", "expires": int((time.time() + t["expires_in"]) * 1000)})
        self.show_home()

    def show_home(self) -> None:
        self.page.goto(f"{HA}/our-home/living-room")
        self.page.get_by_text("Living room lamp").first.wait_for(timeout=60000)

    def lay_out(self) -> None:
        """The app on the left, the browser on the right, edge to edge."""
        for p in self.procs:
            if p[0] == "app":
                pid = p[1].pid
        ids = until("the app's window", lambda: subprocess.run(["xdotool", "search", "--onlyvisible", "--pid", str(pid)],
                                                               capture_output=True, text=True).stdout.split(), 30)
        sizes = {}
        for i in ids:
            g = dict(x.split("=", 1) for x in subprocess.run(["xdotool", "getwindowgeometry", "--shell", i], capture_output=True, text=True).stdout.split() if "=" in x)
            sizes[i] = int(g.get("WIDTH", 0)) * int(g.get("HEIGHT", 0))
        i = max(sizes, key=sizes.get)
        subprocess.run(["xdotool", "windowmove", i, "0", "0", "windowsize", i, str(APP_W), str(SCREEN[1])], check=True)
        subprocess.run(["xdotool", "mousemove", str(SCREEN[0] - 1), str(SCREEN[1] - 1)], check=False)
        time.sleep(3)

    # ── the camera ──
    def film(self) -> None:
        self.recorder = self.start("ffmpeg", ["ffmpeg", "-y", "-f", "x11grab", "-draw_mouse", "0", "-framerate", "15", "-video_size",
                                              f"{SCREEN[0]}x{SCREEN[1]}", "-i", ":77", "-c:v", "libx264", "-preset", "ultrafast", "-crf", "14",
                                              "-pix_fmt", "yuv420p", self.out / "assistant-lamp.mkv"])
        self.began = time.monotonic()
        time.sleep(2)

    def mark(self, name: str, **more) -> None:
        at = round(time.monotonic() - getattr(self, "began", time.monotonic()), 1)
        self.marks.append({"at": at, "mark": name, **more})
        say(f"{at:6.1f} s {name} {more or ''}")

    def still(self, name: str) -> None:
        subprocess.run(["ffmpeg", "-y", "-v", "error", "-f", "x11grab", "-video_size", f"{SCREEN[0]}x{SCREEN[1]}", "-i", ":77",
                        "-frames:v", "1", str(self.out / f"{name}.png")], check=False)

    # ── the hands ──
    def has(self, pattern: str) -> list:
        return [e for e in self.drv.tree() if re.fullmatch(pattern, e.test_tag)]

    def tap(self, pattern: str, wait: float = 60, hold: float = 1.3) -> str:
        tag = until(f"{pattern} in the app", lambda: self.has(pattern), wait)[0].test_tag
        time.sleep(hold)
        self.drv.click(tag)
        return tag

    def wheel_to(self, tag: str) -> None:
        """Down a list with the mouse's wheel, as a person does: a row is drawn only once it is near. The list has another
        order at every start. The pointer is out of the picture again before anything is pressed."""
        subprocess.run(["xdotool", "mousemove", str(APP_W // 2), str(SCREEN[1] // 2)], check=True)
        for _ in range(80):
            row = self.has(tag)
            if row and row[0].y * APP_SCALE < SCREEN[1] * 0.7:
                break
            subprocess.run(["xdotool", "click", "5"], check=True)
            time.sleep(0.25)
        self.still("list")
        subprocess.run(["xdotool", "mousemove", str(SCREEN[0] - 1), str(SCREEN[1] - 1)], check=True)

    def connect(self) -> None:
        self.mark("connect")
        for t in ("destination_more", "nav_more_agent", "nav_epistemic_adapters", "btn_add_menu", "btn_add_adapter"):
            self.tap(t)
        until("the list of what can be added", lambda: self.has("state_adapters_types__populated"), 60)
        time.sleep(1.5)
        self.wheel_to("item_adapter_type_home_assistant")
        self.tap("item_adapter_type_home_assistant")
        # Found on the network by itself, or typed.
        until("the wizard's first step", lambda: self.has(r"item_discovered_.+") or self.has("input_manual_url"), 60)
        time.sleep(3)
        found = self.has(r"item_discovered_.+")
        self.mark("found", by_itself=bool(found))
        if found:
            self.tap(re.escape(found[0].test_tag))
        else:
            self.drv.input("input_manual_url", HA)
            self.tap("btn_submit_manual_url")
        self.asked.unlink(missing_ok=True)
        self.tap("btn_oauth_sign_in")
        url = until("the sign-in page asked for", lambda: self.asked.exists() and self.asked.read_text(encoding="utf-8"), 60)
        self.mark("sign in")
        self.sign_in(url)
        time.sleep(2.5)
        self.show_home()
        self.steps()
        self.mark("connected")
        until("the adapter in the list", lambda: self.has(r"chip_adapters_adapter_state\.home_assistant.*"), 60)
        time.sleep(4)

    def sign_in(self, url: str) -> None:
        """Home Assistant's own page, by hand: the name, the password, Log in."""
        self.page.goto(url)
        name = self.page.locator('input[name="username"]')
        name.wait_for(timeout=60000)
        time.sleep(2)
        name.press_sequentially(OWNER, delay=110)
        self.page.locator('input[name="password"]').press_sequentially(self.home.password, delay=70)
        time.sleep(0.8)
        self.page.locator('input[name="password"]').press("Enter")
        self.page.get_by_text("Connected!").wait_for(timeout=60000)
        self.mark("signed in")

    def steps(self) -> None:
        """The wizard's later steps, whatever they are, until it is finished."""
        end = time.monotonic() + 180
        while time.monotonic() < end:
            for t in ("btn_adapters_finish", "btn_wizard_confirm", "btn_adapters_choose_next", "btn_adapters_submit_form"):
                if any(getattr(e, "enabled", True) is not False for e in self.has(t)):
                    time.sleep(2)
                    self.drv.click(t)
                    self.mark("step", pressed=t)
                    time.sleep(2)
                    break
            else:
                if not self.has("card_adapters_wizard"):
                    return
                time.sleep(0.5)
        raise FilmFailed("the wizard never finished")

    def ask(self, name: str, words: str, told: str, done: Callable) -> None:
        def answers():
            return {e.test_tag: e.text for e in self.drv.tree() if e.text and re.fullmatch(r"msg_agent_\d+", e.test_tag)}
        said = set(answers().values())
        self.drv.input("input_message", told if self.model.startswith("mock") else words)
        time.sleep(1.5)
        self.mark(f"ask {name}")
        self.drv.click("btn_send")
        until(f"the lamp after '{words}'", lambda: (lamp := self.home.lamp()) and done(lamp), 300)
        lamp = self.home.lamp()
        self.mark(f"lamp {name}", **lamp)
        try:        # the test model always answers with the same words, so there is nothing new to wait for
            got = until("the answer", lambda: [t for t in answers().values() if t not in said], 10 if self.model.startswith("mock") else 240)
            self.mark(f"answer {name}", text=got[-1][:600])
            if name == "warm" and not self.model.startswith("mock") and "20.5" not in got[-1]:
                raise FilmFailed("the assistant did not say what the thermometer says")
        except FilmFailed:
            self.mark(f"no answer seen {name}")
        (self.out / f"tree-{name}.json").write_text(json.dumps([{"tag": e.test_tag, "text": e.text} for e in self.drv.tree()], indent=1), encoding="utf-8")
        time.sleep(5)

    def run(self) -> None:
        self.screen_up()
        self.home.up()
        say(f"Home Assistant is up; the lamp is {self.home.lamp()}")
        self.assistant_up()
        self.app_up()
        self.first_run()
        self.browser_up()
        self.lay_out()
        self.still("before")
        self.film()
        self.connect()
        self.tap("destination_chats")
        self.tap(r"btn_community_chats_open_agent.*")
        until("the chat with the assistant", lambda: self.has("input_message"), 60)
        time.sleep(2)
        for a in ASKS:
            self.ask(*a)
        self.mark("end")
        time.sleep(3)
        self.stop_filming()
        self.check()

    def check(self) -> None:
        """The harness's own check, off camera and over the assistant's API."""
        chat = smart_home.Assistant(AGENT, OWNER, self.password)
        rec = smart_home.check(self.home, chat, mock=self.model.startswith("mock"), fresh=self.fresh)
        (self.out / "smart-home.json").write_text(json.dumps(rec, indent=1), encoding="utf-8")
        self.trial(chat)
        for row in rec["asks"]:
            say(f"check {row['ask']}: {row['verdict']}, {row['detail']}; it said: {row['said'][:200]}")
        if rec["verdict"] != "pass":
            raise FilmFailed(f"the clip is filmed, and the harness's check says {rec['verdict']}")

    def trial(self, chat) -> None:
        """Trial only: several percents in a row, for the lamp and for a speaker. Home Assistant is the witness."""
        h, rows, told = self.home, [], []
        bad = re.compile(r"unable|no effect|not support|could ?n.t|can.?t|cannot|fail|did ?n.t|was ?n.t", re.I)
        speaker = "media_player.living_room_speaker"

        def level():
            v = (h.state(speaker).get("attributes") or {}).get("volume_level")
            return None if v is None else round(float(v) * 100)

        def lamp():
            v = h.lamp()
            return round((v.get("brightness") or 0) * 100 / 255) if v.get("on") else 0

        def loud(x):
            h.call("media_player/volume_set", {"entity_id": speaker, "volume_level": x})
        asks = [] if self.model.startswith("mock") else [("lamp", 30, "Can you dim the living room lamp to about 30 percent?"),
                ("lamp", 45, "Set the living room lamp to 45 percent, please."),
                ("lamp", 20, "The lamp is too bright. 20 percent, please."),
                ("lamp", 65, "Please set the living room lamp to 65 percent brightness."),
                ("lamp", 30, "Can you dim it to about 30 percent?"),
                ("lamp", 10, "Dim the living room lamp to 10 percent.")]
        speaker_asks = [
                ("speaker", 35, "Please set the volume of the living room speaker to 35 percent."),
                ("speaker", 15, "Can you turn the living room speaker down to 15 percent?")]
        def percents(asks):
            for what, pct, words in asks:
                now = lamp if what == "lamp" else level
                h.set_lamp(200) if what == "lamp" else loud(0.8)
                until("the start", lambda: now() in (78, 80), 15)
                t = time.monotonic()
                try:
                    got = chat.ask(words, 180)
                except smart_home.HomeError as e:
                    got = {"text": f"ERROR {e}", "outcome": "error"}
                smart_home.wait_for(lambda: abs((now() or 0) - pct) <= 3, 10)
                ok = abs((now() or 0) - pct) <= 3
                rows.append(ok)
                told.append(not bad.search(got['text']))
                say(f"trial {what} {pct}: {'pass' if ok else 'FAIL'}, it is at {now()}, {time.monotonic() - t:.0f} s, {got['outcome']}, {'told right' if told[-1] else 'TOLD A FAILURE'}; it said: {got['text'][:220]}")

        percents(asks)
        say(f"trial lamp: {sum(rows)} of {len(rows)} right")
        say(f"trial speaker: {h.state(speaker)}")
        loud(0.6)
        until("the speaker at 60", lambda: level() == 60, 15)
        loud(0.8)
        until("the speaker at 80", lambda: level() == 80, 15)
        for want in (True, False):
            h.call("media_player/volume_mute", {"entity_id": speaker, "is_volume_muted": want})
            until(f"the speaker muted: {want}", lambda: (h.state(speaker).get("attributes") or {}).get("is_volume_muted") is want, 15)
        if self.model.startswith("mock"):
            return
        percents(speaker_asks)
        for want, words in ((True, "Please mute the living room speaker."), (False, "You can unmute the living room speaker again.")):
            def muted():
                return bool((h.state(speaker).get("attributes") or {}).get("is_volume_muted"))
            try:
                got = chat.ask(words, 180)
            except smart_home.HomeError as e:
                got = {"text": f"ERROR {e}", "outcome": "error"}
            smart_home.wait_for(lambda: muted() == want, 10)
            rows.append(muted() == want)
            told.append(not bad.search(got['text']))
            say(f"trial muted {want}: {'pass' if rows[-1] else 'FAIL'}, muted is {muted()}, {got['outcome']}, {'told right' if told[-1] else 'TOLD A FAILURE'}; it said: {got['text'][:220]}")
        stat, blind = "climate.living_room_thermostat", "cover.living_room_blind"

        def target():
            return (h.state(stat).get("attributes") or {}).get("temperature")

        def closed():
            return h.state(blind).get("state") == "closed"

        def one(name, words, right):
            try:
                got = chat.ask(words, 180)
            except smart_home.HomeError as e:
                got = {"text": f"ERROR {e}", "outcome": "error"}
            smart_home.wait_for(right, 10)
            rows.append(bool(right()))
            told.append(not bad.search(got['text']))
            say(f"trial {name}: {'pass' if rows[-1] else 'FAIL'}, {got['outcome']}, {'told right' if told[-1] else 'TOLD A FAILURE'}; it said: {got['text'][:220]}")
        try:
            say(f"trial thermostat: {h.state(stat)}")
            h.call("climate/set_temperature", {"entity_id": stat, "temperature": 19})
            until("the thermostat at 19", lambda: target() == 19, 15)
            one("thermostat 21", "Please set the living room thermostat to 21 degrees.", lambda: target() == 21)
            one("thermostat 21 again", "Set the living room thermostat to 21 degrees.", lambda: target() == 21)
        except Exception as e:  # noqa: BLE001  a trial: the next part still runs
            say(f"trial thermostat: not run, {type(e).__name__}: {str(e)[:200]}")
        try:
            say(f"trial blind: {h.state(blind)}")
            h.call("cover/open_cover", {"entity_id": blind})
            until("the blind open", lambda: h.state(blind).get("state") == "open", 15)
            one("blind closed", "Please close the living room blind.", closed)
            one("blind closed again", "Close the living room blind.", closed)
        except Exception as e:  # noqa: BLE001
            say(f"trial blind: not run, {type(e).__name__}: {str(e)[:200]}")
        say(f"trial: {sum(rows)} of {len(rows)} right in the home, {sum(told)} of {len(told)} told without a failure")

    def stop_filming(self) -> None:
        if self.recorder and self.recorder.poll() is None:
            self.recorder.send_signal(signal.SIGINT)
            try:
                self.recorder.wait(30)
            except subprocess.TimeoutExpired:
                pass

    def down(self) -> None:
        self.stop_filming()
        (self.out / "marks.json").write_text(json.dumps({"model": self.model, "marks": self.marks}, indent=1), encoding="utf-8")
        (self.out / "home-assistant.log").write_text(self.home.log(), encoding="utf-8")
        for close in (self.context and self.context.close, self.play and self.play.stop, self.home.down):
            try:
                close and close()
            except Exception as e:  # noqa: BLE001 — a teardown never hides the scene's own failure
                say(f"teardown: {type(e).__name__}")
        for _, p in reversed(self.procs):
            if p.poll() is None:
                try:
                    os.killpg(p.pid, signal.SIGTERM)
                    p.wait(20)
                except (OSError, subprocess.TimeoutExpired):
                    p.kill()
        for logs in (self.work / "home").glob("logs/*.log"):
            if not logs.is_symlink():
                shutil.copy(logs, self.out / f"agent-{logs.name}")
        shutil.rmtree(self.work, ignore_errors=True)
        hide = [v for k, v in os.environ.items() if k.endswith("_API_KEY") and v] + [self.password, *self.home.secrets()]
        for f in [*self.out.glob("*.log"), *self.out.glob("*.json")]:
            text = f.read_text(errors="replace", encoding="utf-8")
            for v in hide:
                text = text.replace(v, "[redacted]")
            f.write_text(text, encoding="utf-8")


def main(argv: Optional[Sequence[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--agent-python", type=Path, required=True, help="the python ciris-agent is installed for")
    ap.add_argument("--jar", type=Path, required=True)
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--model", default="mock:llm")
    ap.add_argument("--fresh", type=float, default=smart_home.FRESH_S, help="the check: how old, in seconds, an answer may be")
    args = ap.parse_args(argv)
    if not sys.platform.startswith("linux"):
        ap.error("Linux only: the screen is Xvfb's, and Home Assistant is a container on the host's network")
    args.out.mkdir(parents=True, exist_ok=True)
    scene = Scene(args.agent_python, args.jar, args.out, args.model, args.fresh)
    rc = 0
    try:
        scene.run()
    except Exception as e:  # noqa: BLE001 — said, with a picture, and the run is red
        say(f"FAILED: {type(e).__name__}: {e}")
        if scene.recorder or args.model.startswith("mock"):      # setup has the key in a field
            scene.still("failed")
        try:
            say("the app had: " + " ".join(sorted(x.test_tag for x in scene.drv.tree()))[:3000])
        except Exception:  # noqa: BLE001
            pass
        rc = 1
    finally:
        scene.down()
    return rc


if __name__ == "__main__":
    raise SystemExit(main())
