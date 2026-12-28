"""What a task starts from: the state a journey's `seed:` names, made over the node's own routes.

A journey that `needs: owned` (ciris_harness.journey; the host's `seed` part in host_adapters.py calls this) starts on a signed-in app whose node already holds the
other person. Each seed here is one named piece of that state, made the way an install makes it: through routes
the node serves, as the owner of the node that calls them. Nothing is written into a node's home.

    peer_contact   a second node on this host with its own owner (two_node.TwoNodeFixture, the same binary the
                   leg runs), each person a contact of the other by contact code, their two-person chat founded
                   by the peer and accepted by the leg's owner, and one message from the peer that opened on the
                   leg's node. Then the peer states its name (`PUT /v1/self/name`, CIRISServer src/names.rs: a
                   `chat:name:v1` row into each room the person is in), and the leg's node is read until it
                   lists the contact under that name (`GET /v1/contacts` `display_name`).
                   With `app:`, that person also has an app: a second desktop app signed in on the peer's node, which
                   answers a call and shows a screen as the scene says (two_apps.py). `app.leg` is what the app the
                   engine drives is given: its camera and microphone, and the owner's name as the other person's
                   app reads it (stated on the leg's node only where that node dials nobody).
                   With `photos: [ids]`, that person sends those photographs of marketing_media.json into the chat
                   after the message (`POST /v1/chat/{room}/files`), and the leg's node is read until it makes a
                   copy of each. The leg's person looks through them before they write (two_apps.Look).
    community      a room the leg's owner founds alone (`POST /v1/communities {name}`, CIRISServer
                   src/communities.rs `create_community`: 201 with `community_id`; nobody else is in it).

A seed that the node refuses is a `SeedFailed` with the node's own answer. What a seed made is returned as plain
values (`{name: value}`) a journey's `holds:` and `then:` name in braces; the owners' sessions are kept in memory
(`Seeded.sessions`) and written nowhere.
"""

from __future__ import annotations

import os
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Callable, Dict, Optional


class SeedFailed(RuntimeError):
    """A seed could not be made; the message names the route and the node's answer."""


@dataclass
class Seeded:
    """What the seeds made. `values` go into the record; `sessions` (host -> (url, token)) never do."""

    values: Dict[str, str] = field(default_factory=dict)
    sessions: Dict[str, tuple] = field(default_factory=dict)
    #: (screen, tag, text) the app draws once it has read the seeded state: the runner waits for it before it
    #: films. `text` is what the tag must say ("" for any): a row drawn before the person had a name is not it.
    shown_by: list = field(default_factory=list)
    notes: list = field(default_factory=list)
    _down: list = field(default_factory=list, repr=False)

    def down(self) -> None:
        while self._down:
            try:
                self._down.pop()()
            except Exception as e:  # noqa: BLE001 — teardown never hides the run's own verdict
                self.notes.append(f"teardown: {type(e).__name__}: {e}")


def _refusal(status: int, body: Any) -> str:
    return f"{status}: {str(body)[:300]}"


def _state_name(by, name: str, listed_on, key_id: str, who: str, wait: float, log: Callable) -> None:
    """`by`'s owner states `name` (`PUT /v1/self/name`), and `listed_on`'s contacts are read until they say it."""
    from testing.gate import two_node as tn  # noqa: PLC0415
    status, body = tn.http("PUT", f"{by.url}/v1/self/name", by.token, {"display_name": name})
    if not 200 <= status < 300:
        raise SeedFailed(f"peer_contact: PUT /v1/self/name on {who} answered {_refusal(status, body)}")
    started, got = time.monotonic(), None
    while True:
        status, body = tn.http("GET", f"{listed_on.url}/v1/contacts", listed_on.token)
        rows = body.get("contacts") if isinstance(body, dict) else None
        row = next((r for r in rows or [] if isinstance(r, dict) and r.get("key_id") == key_id), None)
        got = (row or {}).get("display_name")
        if got == name:
            break
        if time.monotonic() - started >= wait:
            raise SeedFailed(f"peer_contact: {who} stated its name {name!r} and the other node's "
                             f"GET /v1/contacts still lists the contact as {got!r} after {wait:.0f}s "
                             f"(last answer {status})")
        time.sleep(2.0)
    log(f"  [seed] the other node lists {who}'s owner as {name!r} after {time.monotonic() - started:.0f}s")


#: The other person's sign-in on their own node, which this run makes and deletes.
PEER_OWNER = ("sam", "QaPeer!2345")


def _on_stage(s: Seeded, name: str, app: dict, run: dict, fx, peer_work: Path, wait: float, log: Callable) -> None:
    """The other person's app, up and in the chat, its part begun, and the leg's app given its camera and microphone."""
    from testing.driver import DriverError, TestAutomationServer  # noqa: PLC0415
    from testing.gate import capture_parts, marketing_media, two_apps  # noqa: PLC0415
    v, leg = fx.values, app.get("leg") or {}
    try:
        legs_app = TestAutomationServer(base_url=run.get("test_url") or "http://127.0.0.1:9091", timeout=20.0)
        two_apps.give_media(legs_app, leg)
        if leg.get("owner_name"):
            if run.get("node_reach") == "none":
                _state_name(fx.local, str(leg["owner_name"]), fx.peer, v.local_owner_key_id, "the leg's node", wait, log)
            else:
                s.notes.append(f"the leg's owner is not named {leg['owner_name']!r} on its node, which can reach the "
                               "public network: the other person's app shows the test label")
        jar = run.get("app_jar") or ""
        if not Path(jar).is_file():
            raise SeedFailed(f"peer_contact: `app:` needs a desktop app for the other person and this leg names none "
                             f"(its values' app_jar is {jar!r})")
        person = two_apps.OtherPerson(two_apps.DesktopApp(Path(jar), fx.peer.url, Path(peer_work) / "app"), name,
                                      list(app.get("does") or []), app.get("hold"), leg=legs_app, log=log)
        s._down.append(person.down)
        person.seen_in_people(v.peer_key_id)
        person.sign_in(*PEER_OWNER, v.room_id, app.get("media") or {})
        # CIRIS_FILM_ONE_SIDE: a machine too small to film two windows and code two videos films the leg's own app only.
        if (app.get("film") and not os.environ.get("CIRIS_FILM_ONE_SIDE", "").strip()
                and run.get("capture_dir") and capture_parts.find_tool("ffmpeg")):
            person.film(Path(run["capture_dir"]) / "other_side" / f"{name.split()[0].lower()}.mp4")
        person.notes = s.notes = [*s.notes, *person.notes]
    except (two_apps.PartFailed, marketing_media.MediaError, DriverError) as e:
        raise SeedFailed(f"peer_contact: `app:`: {e}") from None
    two_apps.ON_STAGE.append(person)
    person.play()


def _photos(s: Seeded, ids: list, fx, test_url: str, wait: float, log: Callable) -> None:
    """The other person sends `ids` one straight after the other, so the chat draws them as one block (CSD-091 2.6)."""
    import base64  # noqa: PLC0415
    from testing.driver import TestAutomationServer  # noqa: PLC0415
    from testing.gate import marketing_media, two_apps, two_node as tn  # noqa: PLC0415
    try:
        ready = marketing_media.prepare(ids)
    except marketing_media.MediaError as e:
        raise SeedFailed(f"peer_contact: `photos:`: {e}") from None
    room, bodies = fx.values.room_id, {i: base64.b64encode(ready[i].read_bytes()).decode("ascii") for i in ids}
    for i in ids:
        status, body = tn.http("POST", f"{fx.peer.url}/v1/chat/{room}/files", fx.peer.token,
                               {"name": f"{i.rpartition('_')[2]}.jpg", "format": "image/jpeg", "data_base64": bodies[i]}, timeout=60.0)
        if not 200 <= status < 300:
            raise SeedFailed(f"peer_contact: sending {i} answered {_refusal(status, body)}")
    started, last = time.monotonic(), ""
    while True:
        status, body = tn.http("GET", f"{fx.local.url}/v1/chat/{room}/files", fx.local.token)
        rows = [r for r in (body.get("files") if isinstance(body, dict) else None) or [] if isinstance(r, dict)]
        here = 0
        for r in rows:
            st, _ = tn.http("GET", f"{fx.local.url}/v1/chat/{room}/files/{r.get('attestation_id')}/rendition?size=info",
                            fx.local.token)
            here += 200 <= st < 300
        last = f"{len(rows)} listed, {here} with a copy (the list answered {_refusal(status, body)[:160]})"
        if here >= len(ids):
            break
        if time.monotonic() - started >= wait:
            raise SeedFailed(f"peer_contact: {len(ids)} photographs were sent and after {wait:.0f}s the leg's node has {last}")
        time.sleep(2.0)
    log(f"  [seed] {len(ids)} photographs are on the leg's node after {time.monotonic() - started:.0f}s")
    look = two_apps.Look(TestAutomationServer(base_url=test_url or "http://127.0.0.1:9091", timeout=20.0), len(ids), log=log)
    two_apps.ON_STAGE.append(look)
    s._down.append(look.down)


def peer_contact(s: Seeded, args: dict, *, node_url: str, node_binary: Path, peer_work: Path, username: str,
                 password: str, log: Callable = print, wait: float = 90.0, run: Optional[dict] = None) -> None:
    from testing.gate import two_node as tn  # noqa: PLC0415
    name = str(args.get("name") or "").strip()
    fx = tn.TwoNodeFixture(Path(node_binary), Path(peer_work), node_url=node_url, username=username,
                           password=password, message=str(args.get("message") or ""),
                           owner=PEER_OWNER if args.get("app") else ("", ""))
    s._down.append(fx.down)
    try:
        fx.up()
    except tn.FixtureUnavailable as e:
        raise SeedFailed(f"peer_contact: {e}") from None
    v, local, peer = fx.values, fx.local, fx.peer
    s.sessions.update(node=(local.url, local.token), peer=(peer.url, peer.token))
    s.values.update(peer_url=v.peer_url, peer_key_id=v.peer_key_id, room_id=v.room_id,
                    peer_message=v.message_text, owner_key_id=v.local_owner_key_id)
    s.notes += list(v.notes)
    if name:
        _state_name(peer, name, local, v.peer_key_id, "the peer", wait, log)
        s.values["peer_name"] = name
    s.shown_by.append(("Contacts", f"contacts_row_{v.peer_key_id}", name))
    if args.get("photos"):
        _photos(s, list(args["photos"]), fx, str((run or {}).get("test_url") or ""), wait, log)
    if args.get("app"):
        _on_stage(s, name or "the other person", dict(args["app"]), dict(run or {}), fx, Path(peer_work), wait, log)


def community(s: Seeded, args: dict, *, node_url: str, username: str, password: str, log: Callable = print,
              **_: Any) -> None:
    from testing.gate import two_node as tn  # noqa: PLC0415
    name = str(args.get("name") or "").strip()
    if not name:
        raise SeedFailed("community: the seed names the room (`name:`)")
    url, token = s.sessions.get("node") or (node_url.rstrip("/"), tn.login(node_url.rstrip("/"), username, password))
    s.sessions.setdefault("node", (url, token))
    status, body = tn.http("POST", f"{url}/v1/communities", token, {"name": name})
    cid = body.get("community_id") if isinstance(body, dict) else None
    if not 200 <= status < 300 or not cid:
        raise SeedFailed(f"community: POST /v1/communities answered {_refusal(status, body)}")
    s.values.update(community_id=str(cid), community_name=name)
    log(f"  [seed] the leg's owner founded {name!r}: {cid}")


SEEDS: Dict[str, Callable] = {"peer_contact": peer_contact, "community": community}


def run(seeds: list, **kw: Any) -> Seeded:
    """Make every seed of a journey, in order. `seeds` is its `seed:` list: a name, or `{name: {args}}`."""
    s = Seeded()
    for item in seeds or []:
        name, args = (item, {}) if isinstance(item, str) else next(iter(item.items()))
        if name not in SEEDS:
            raise SeedFailed(f"`seed:` names {name!r}, which is none of {sorted(SEEDS)}")
        try:
            SEEDS[name](s, dict(args or {}), **kw)
        except SeedFailed:
            s.down()
            raise
    return s


def check(seeds: Optional[list]) -> list[str]:
    """What is wrong with a journey's `seed:` (an unknown name, a malformed item), without making anything."""
    out = []
    for item in seeds or []:
        if isinstance(item, str):
            name = item
        elif isinstance(item, dict) and len(item) == 1:
            name = next(iter(item))
        else:
            out.append(f"`seed:` item {item!r} is a name or one `{{name: {{...}}}}`")
            continue
        if name not in SEEDS:
            out.append(f"`seed:` names {name!r}, which is none of {sorted(SEEDS)}")
        elif name == "peer_contact" and isinstance(item, dict) and "app" in (item[name] or {}):
            from testing.gate import two_apps  # noqa: PLC0415
            out += [f"peer_contact: {p}" for p in two_apps.check(item[name]["app"])]
        if name == "peer_contact" and isinstance(item, dict) and "photos" in (item[name] or {}):
            from testing.gate import marketing_media  # noqa: PLC0415
            photos = item[name]["photos"]
            known = {i["id"] for i in marketing_media.load()["items"] if i["convert"].get("to") == "jpeg"}
            if not isinstance(photos, list) or not photos or set(map(str, photos)) - known:
                out.append(f"peer_contact: `photos:` is a list of {sorted(known)}, not {photos!r}")
    return out
