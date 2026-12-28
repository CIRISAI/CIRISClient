"""Film a group on one machine's desktop: four people, each with a node and an app of their own, in one private group.

    python3 -m testing.gate.film_group --node-binary <ciris-server> --jar <the desktop jar> --out <dir>
    CIRIS_CLIP_FPS=15 python3 -m testing.gate.film_group --scene call --node-binary ... --jar ... --out <dir>

Two scenes, both by default, on one set of nodes:

    chat    the group's chat: the others write, one sends a photograph, the person writes back
    call    a video call of the four from that chat: it rings with the others, they answer, one shows a screen,
            the person hangs up. Four is the most a group's call takes.

A journey (film_local.py) drives one app and its seed knows one other person, so this is a script of its own. Everything
filmed is a press in the app, as in two_apps.py; only what the OTHERS write comes over their own nodes' routes. The
people are the ones of `CAST`: invented names, stock footage by its id in marketing_media.json, silent microphones.

It leaves `<out>/<scene>-<person>.mp4` with a contact sheet beside each, and the nodes' and apps' logs. The nodes dial
nobody but each other, their key ids are minted for the run, and every home is deleted at the end.
"""

from __future__ import annotations

import argparse
import os
import re
import shutil
import sys
import tempfile
import threading
import time
from pathlib import Path
from typing import Callable, Optional, Sequence

from testing.gate import film_local as fl
from testing.gate import task_seed, two_apps
from testing.gate import two_node as tn

GROUP = "Weekend hike"
#: name, camera. The first is the person whose app the scene is about.
CAST = (("Maya Chen", "call_woman"), ("Sam Rivera", "call_man"),
        ("Ben Carter", "call_man_smiling"), ("Ana Torres", "call_woman_waving"))
PASSWORD = "QaFilm!2345"
SCREEN = "hike_slideshow"
#: Written before the film, then while it runs: (who, seconds before it, text or a photograph of the manifest).
BEFORE = ((1, "Weather looks good for Saturday."), (3, "I can drive. Room for three."))
LIVE = ((2, 2.5, "This is where I want to go:"), (2, 0.5, {"photo": "hike_valley"}), (3, 4.0, "Oh wow. Yes."))
REPLY = "I'm in. Leaving at eight?"
LAST = (1, 2.0, "Eight works. I'll bring coffee.")
WAIT_S = 120.0


class GroupFailed(fl.FilmFailed):
    """A step of the group did not happen; the message names it."""


def until(what: str, ask: Callable, wait: float = WAIT_S, every: float = 1.0):
    end = time.monotonic() + wait
    while True:
        got = ask()
        if got:
            return got
        if time.monotonic() >= end:
            raise GroupFailed(f"{what}: not after {wait:.0f} s")
        time.sleep(every)


class Person:
    def __init__(self, name: str, camera: str, binary: Path, jar: Path, work: Path, dial: list):
        from testing.gate.call_matrix import free_port_pair  # noqa: PLC0415
        self.name, self.camera, self.first = name, camera, name.split()[0]
        self.user = self.first.lower()
        spec = tn.PeerSpec(binary=binary, home=work / self.user / "node" / "home", key_id=tn.unique_key_id("ciris-film"),
                           port=free_port_pair(), bootstrap_peers=list(dial), owner_username=self.user, owner_password=PASSWORD)
        self.node = tn.PeerNode(spec, work / self.user / "node")
        self.app = two_apps.DesktopApp(jar, spec.read_url, work / self.user / "app")
        self.party: Optional[tn.Party] = None
        self.stage: Optional[two_apps.OtherPerson] = None

    @property
    def drv(self):
        return self.stage.drv

    def up(self) -> None:
        self.node.start()
        p = self.node.claim()
        p.name = self.first
        tn.announce(p)
        tn.owner_of(p)
        self.party = p

    def ask(self, method: str, path: str, body=None, timeout: float = 60.0):
        return tn.http(method, f"{self.party.url}{path}", self.party.token, body, timeout=timeout)

    def must(self, method: str, path: str, body=None) -> dict:
        status, got = self.ask(method, path, body)
        if not 200 <= status < 300:
            raise GroupFailed(f"{self.first}: {method} {path} answered {tn._refusal(status, got)}")  # noqa: SLF001
        return got if isinstance(got, dict) else {}

    def say(self, room: str, what) -> None:
        """A line, or a photograph, over this person's own node."""
        if isinstance(what, str):
            self.must("POST", f"/v1/chat/{room}/messages", {"body": what})
            return
        import base64  # noqa: PLC0415
        from testing.gate import marketing_media  # noqa: PLC0415
        photo = what["photo"]
        data = marketing_media.prepare([photo])[photo].read_bytes()
        self.must("POST", f"/v1/chat/{room}/files", {"name": f"{photo.rpartition('_')[2]}.jpg", "format": "image/jpeg",
                                                    "data_base64": base64.b64encode(data).decode("ascii")})

    def sign_in(self, log: Callable) -> None:
        self.stage = two_apps.OtherPerson(self.app, self.name, log=log)
        self.stage.log_in(self.user, PASSWORD, {"camera": self.camera, "microphone": "silence", "screen": SCREEN})

    def tap(self, pattern: str) -> None:
        self.stage.press(pattern)

    def down(self) -> None:
        for part in ((self.stage.down if self.stage else self.app.down), self.node.stop):
            try:
                part()
            except Exception as e:  # noqa: BLE001 - teardown never hides the scene's own failure
                print(f"film: {self.first}: teardown: {type(e).__name__}: {e}", flush=True)


def befriend(people: list, log: Callable) -> None:
    """Everybody is everybody's contact, by contact code."""
    notes: list = []
    codes = [tn.contact_code(p.party, WAIT_S) for p in people]
    for a in people:
        for b, code in zip(people, codes):
            if a is not b:
                tn.add_contact_by_code(a.party, b.party, code, WAIT_S, notes, lambda *_: None)
    log("film: all four are each other's contacts")


def named(people: list, log: Callable) -> None:
    """Everybody says their name, in the group: a name is a row in each room the person is in by then."""
    for p in people:
        p.must("PUT", "/v1/self/name", {"display_name": p.name})
    for a in people:
        want = {b.name for b in people if b is not a}
        until(f"{a.first}'s contacts say {sorted(want)}", lambda: want <= {
            c.get("display_name") for c in a.ask("GET", "/v1/contacts")[1].get("contacts", [])}, every=2.0)
    log("film: all four know each other by name")


def found(people: list, log: Callable) -> str:
    """The first makes the group and invites; the others accept, and the ones already in let the next one in."""
    maya, others = people[0], people[1:]
    room = str(maya.must("POST", "/v1/communities", {"name": GROUP})["community_id"])

    def count(p) -> int:
        return int(tn.room_row(p.ask("GET", "/v1/communities")[1], room).get("member_count") or 0)
    inside = [maya]
    for p in others:
        maya.must("POST", f"/v1/communities/{room}/members", {"key_id": p.party.owner_key_id})
        proposal = until(f"{p.first} has the invitation",
                         lambda: tn.invite_for(p.ask("GET", "/v1/self/invites")[1], room))
        p.must("POST", f"/v1/self/invites/{proposal}/accept", {})
        n = len(inside) + 1

        def seated() -> bool:
            for q in inside:            # a second yes, where the group's rule asks for one
                for row in q.ask("GET", f"/v1/chat/{room}/pending")[1].get("pending", []):
                    if row.get("may_voice") and not row.get("voiced"):
                        q.ask("POST", f"/v1/chat/{room}/pending/{row['row']}/voice")
            return all(count(q) >= n for q in [*inside, p])
        until(f"{p.first} is in the group", seated)
        inside.append(p)
        log(f"film: {p.first} is in the group ({n} people)")
    return room


def reads(p: Person, room: str, text: str) -> bool:
    got = p.ask("GET", f"/v1/chat/{room}/messages")[1]
    return any(m.get("body") == text for m in (got.get("messages", []) if isinstance(got, dict) else []))


def typed(p: Person, tag: str, text: str) -> None:
    """The words, as they are typed."""
    step = 2
    for i in range(step, len(text) + step, step):
        p.drv.input(tag, text[:i], verify=False)
        time.sleep(0.05)


def filmed(p: Person, out: Path, scene: str):
    from testing.gate import capture_parts  # noqa: PLC0415
    path = out / f"{scene}-{p.user}.mp4"
    return path, capture_parts.record(p.name, p.drv, str(path), platform="desktop")


def cut(clips: list, log: Callable) -> None:
    for path, rec in clips:
        if not rec.stop():
            raise GroupFailed(f"{path.name} was not made: {getattr(rec, 'notes', '')}")
        log(f"film: {path.name} {getattr(rec, 'notes', '') or ''}")


def scene_chat(people: list, room: str, out: Path, log: Callable) -> None:
    maya = people[0]
    clips = [filmed(maya, out, "chat")]
    try:
        time.sleep(2.5)
        maya.tap(rf"btn_community_chats_open_room\.{re.escape(room)}")
        maya.stage.wait("btn_chat_call")
        for who, after, what in LIVE:
            time.sleep(after)
            people[who].say(room, what)
        maya.stage.wait(r"media_chat_picture\..+")
        time.sleep(3.5)
        typed(maya, "input_chat_body", REPLY)
        time.sleep(1.0)
        maya.tap("btn_chat_send")
        time.sleep(LAST[1])
        people[LAST[0]].say(room, LAST[2])
        until("the last line is drawn", lambda: any(LAST[2] in (e.text or "") for e in maya.drv.tree()), 60, 0.3)
        time.sleep(4.0)
    finally:
        cut(clips, log)


def scene_call(people: list, room: str, out: Path, log: Callable, share_s: float, sides: int = 2) -> None:
    maya, others = people[0], people[1:]
    for p in people:
        if "btn_chat_call" not in p.drv.tags():
            p.tap(rf"btn_community_chats_open_room\.{re.escape(room)}")
            p.stage.wait("btn_chat_call")
    clips = [filmed(p, out, "call") for p in people[:sides]]
    failed: list = []
    pictures = re.compile(r"media_call_video_.+")

    def answers(p: Person, after: float) -> None:
        try:
            p.stage.wait(r"btn_call_answer_.+")
            time.sleep(after)
            # Once somebody has answered, the ring of a group's call may have become the call's "Join" in the chat.
            tag = p.stage.wait(r"btn_call_answer_.+|btn_call_notice_join_.+|btn_call_live_join")
            p.drv.click(tag)
            if "_join" in tag and p.stage.wait(r"btn_call_video|btn_call_leave") == "btn_call_video":
                p.drv.click("btn_call_video")
        except Exception as e:  # noqa: BLE001 - said by the scene, below
            failed.append(f"{p.first}: {e}")

    def sees(p: Person, n: int) -> bool:
        if failed:
            raise GroupFailed("; ".join(failed))
        return sum(bool(pictures.fullmatch(t)) for t in p.drv.tags()) >= n
    try:
        time.sleep(2.0)
        maya.tap("btn_chat_call")
        time.sleep(1.5)
        maya.tap("btn_call_video")
        waits = [threading.Thread(target=answers, args=(p, 2.0 + 1.5 * i), daemon=True) for i, p in enumerate(others)]
        for t in waits:
            t.start()
        for p in people[:sides]:
            until(f"{p.first} sees the three others", lambda: sees(p, 3), WAIT_S, 0.5)
        log("film: all four see each other")
        time.sleep(12.0)
        if share_s > 0:
            ben = people[2]
            ben.tap("btn_call_share")
            ben.tap("btn_call_share_pick_supplied_screen")
            ben.stage.wait("btn_call_share_stop")
            time.sleep(share_s)
            ben.tap("btn_call_share_stop")
            time.sleep(5.0)
        maya.tap("btn_call_leave")
        time.sleep(3.0)
    finally:
        cut(clips, log)


def film(binary: Path, jar: Path, out: Path, scenes: Sequence[str], share_s: float, *, sides: int = 2, keep: bool = False) -> int:
    from testing.gate import marketing_media  # noqa: PLC0415
    out = Path(out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    ffmpeg = marketing_media.ffmpeg_exe()
    os.environ.update(CIRIS_FFMPEG=ffmpeg, HARNESS_FFMPEG=ffmpeg)
    marketing_media.prepare([*(c for _, c in CAST), "silence", SCREEN, *(w[2]["photo"] for w in LIVE if isinstance(w[2], dict))])
    work, held = Path(tempfile.mkdtemp(prefix="ciris-film-")), fl.lock()
    binary, people, t0 = tn.resolve_binary(Path(binary)), [], time.monotonic()

    def log(line: str) -> None:
        print(f"{time.monotonic() - t0:6.1f}  {line}", flush=True)
    try:
        for name, camera in CAST:
            people.append(Person(name, camera, binary, Path(jar).resolve(), work,
                                 [people[0].node.spec.listen_addr] if people else []))
            people[-1].up()
        log("film: four nodes, dialling nobody but each other")
        befriend(people, log)
        room = found(people, log)
        named(people, log)
        for who, text in BEFORE:
            people[who].say(room, text)
            until(f"{text!r} is at everybody's", lambda: all(reads(p, room, text) for p in people))
        for p in people:
            p.sign_in(log)
        log("film: four apps, signed in")
        if "chat" in scenes:
            scene_chat(people, room, out, log)
        if "call" in scenes:
            scene_call(people, room, out, log, share_s, sides)
        log("film: done")
    except (tn.FixtureUnavailable, two_apps.PartFailed, task_seed.SeedFailed) as e:
        raise GroupFailed(str(e)) from None
    finally:
        for p in reversed(people):
            for part, src in (("node", p.node.log), ("app", p.app.log)):
                if src.is_file():
                    shutil.copyfile(src, out / f"{p.user}-{part}.log")
            p.down()
        if keep:
            print(f"film: the homes are kept under {work}")
        else:
            shutil.rmtree(work, ignore_errors=True)
        for clip in sorted(out.glob("*.mp4")):
            print(f"film: {clip} (sheet: {fl.sheet(clip, ffmpeg)})")
        held.close()
    return 0


def main(argv: Optional[Sequence[str]] = None) -> int:
    p = argparse.ArgumentParser(prog="film_group", description=__doc__.splitlines()[0])
    p.add_argument("--node-binary", required=True, type=Path)
    p.add_argument("--jar", required=True, type=Path)
    p.add_argument("--out", required=True, type=Path)
    p.add_argument("--scene", choices=("chat", "call"), action="append", help="default: both")
    p.add_argument("--share-s", type=float, default=12.0, help="seconds one of them shows a screen in the call; 0: nobody")
    p.add_argument("--sides", type=int, choices=(1, 2, 3, 4), default=2, help="how many people's windows the call is filmed on")
    p.add_argument("--keep", action="store_true", help="keep the homes")
    a = p.parse_args(argv)
    try:
        return film(a.node_binary, a.jar, a.out, a.scene or ("chat", "call"), a.share_s, sides=a.sides, keep=a.keep)
    except fl.FilmFailed as e:
        print(f"film: FAILED: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
