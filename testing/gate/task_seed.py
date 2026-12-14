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
    community      a room the leg's owner founds alone (`POST /v1/communities {name}`, CIRISServer
                   src/communities.rs `create_community`: 201 with `community_id`; nobody else is in it).

A seed that the node refuses is a `SeedFailed` with the node's own answer. What a seed made is returned as plain
values (`{name: value}`) a journey's `holds:` and `then:` name in braces; the owners' sessions are kept in memory
(`Seeded.sessions`) and written nowhere.
"""

from __future__ import annotations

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


def peer_contact(s: Seeded, args: dict, *, node_url: str, node_binary: Path, peer_work: Path, username: str,
                 password: str, log: Callable = print, wait: float = 90.0) -> None:
    from testing.gate import two_node as tn  # noqa: PLC0415
    name = str(args.get("name") or "").strip()
    fx = tn.TwoNodeFixture(Path(node_binary), Path(peer_work), node_url=node_url, username=username,
                           password=password, message=str(args.get("message") or ""))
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
        status, body = tn.http("PUT", f"{peer.url}/v1/self/name", peer.token, {"display_name": name})
        if not 200 <= status < 300:
            raise SeedFailed(f"peer_contact: PUT /v1/self/name on the peer answered {_refusal(status, body)}")
        started, got = time.monotonic(), None
        while True:
            status, body = tn.http("GET", f"{local.url}/v1/contacts", local.token)
            rows = body.get("contacts") if isinstance(body, dict) else None
            row = next((r for r in rows or [] if isinstance(r, dict) and r.get("key_id") == v.peer_key_id), None)
            got = (row or {}).get("display_name")
            if got == name:
                break
            if time.monotonic() - started >= wait:
                raise SeedFailed(f"peer_contact: the peer stated its name {name!r} and the leg's node's "
                                 f"GET /v1/contacts still lists the contact as {got!r} after {wait:.0f}s "
                                 f"(last answer {status})")
            time.sleep(2.0)
        s.values["peer_name"] = name
        log(f"  [seed] the leg's node lists the contact as {name!r} after {time.monotonic() - started:.0f}s")
    s.shown_by.append(("Contacts", f"contacts_row_{v.peer_key_id}", name))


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
    return out
