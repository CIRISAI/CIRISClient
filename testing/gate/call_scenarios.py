"""Call scenarios on two real nodes: what a node SAYS when a call rings, is joined, drops and ends.

CSD-134's call check (`call_video.py`) was retired with the engine's extraction and nothing has driven a
call on a node since. This is the part of it that needs no app and no media: two nodes of the run's
server version on one machine, each claimed from its console, a keyed room between their owners
(`two_node.seed`), and a scripted owner on each node who joins, declines and leaves over the same routes
the app uses, reading the call socket and the ring stream (`call_wire.py`).

It answers "does the node say what the client's code is written against?" for the three things the
client reads there (CSD-134 §2.3, §2.4, "Ringing"):

    ring_answered         a ring arrives, the answer ends it `answered`, both sides get `leg_up`
    ring_declined         the decline ends it `declined`; the caller's socket hears who declined
    ring_caller_gives_up  the caller leaves first: the ring ends `cancelled`
    ring_timed_out        nobody answers: the ring ends `timeout` and the caller's call ends `no_answer`
    join_in_progress      a call opened with no ring: the other node's `GET /v1/communities` and its
                          event stream say it is live; pressing call joins THAT call; then `call_over`
    live_only_a_minute    0.7.1's limit, held so its end is noticed: 70 s into a call the other node's
                          list no longer says it is live, and pressing call still joins it
    link_drops            one node's process is stopped and continued: the other says `leg_down
                          {cause: link_closed}` and, on the way back, `leg_up` for the same node. A 0.7.1
                          node says `attendee_left {left: lost}` in between in some runs and not in others,
                          so the line also says what was done: which node was stopped, how long after its
                          leg came up, for how long, and which call of the room in this run it was
    both_press_call       both press call in the same instant, so the room has two calls: one gives way.
                          Its socket says `call_replaced {call_id: the other's}`, THEN `call_ended`, and
                          closes; its node is in no call for a moment and then in the other one by
                          itself; pressing call again answers `already_joined` with that call and a new
                          ticket, the socket opened with it says `ready`, and a share started again
                          there is heard by the other side (CSD-134 §2.5)

Three more are about what a node with per-device calls says (it lists `chat:call:devices`; CIRISServer 0.7.2,
CSD-134 §2.7). On a node that does not list it they are `not run`:

    let_in                a join waits to be let into the call: the opener's socket says `call_waiting`
                          then `call_started`; the one who joins says `call_waiting
                          {cause: call_waiting_to_be_let_in}` and then `call_started` and a leg, or, when
                          nobody lets it in, `call_ended {ended: not_let_in, reason_id: call.end.not_let_in}`
                          (FAILED, with what both sockets said)
    person_in_other_call  both press call at once: a socket says `member_in_other_call` naming the other
                          person's node while the room has two calls
    stale_build           the second node runs an OLDER build (`--peer-binary`): it joins the first node's
                          call, and the first node's socket says `member_must_update` for it

and it names what it cannot do, with the reason, instead of leaving it out:

    link_replaced         a node says `leg_down {cause: replaced}` when edge swaps a link; nothing here
                          makes it. The app's handling is `CallReconnectingTest` and `FrameTap`.
    second_call           needs a second keyed room between the two people; the fixture seeds one.
    second_device         needs a second node of the SAME person (`attendee_device_joined`,
                          `attendee_device_left`, `leg_down {member_linked}`). This fixture claims each node
                          for an owner of its own and has no step that adds a node to a person: that is the
                          add-a-device ceremony (CSD-147), which no script here drives.

    python3 -m testing.gate.call_scenarios --node-binary <ciris-server> --work <dir> [--only name,...]
    python3 -m testing.gate.call_scenarios --node-binary <new> --peer-binary <older> --work <dir> --only stale_build

Each node gets a key alias no install uses (`two_node.unique_key_id`), its own home under `--work` and
its own ports; this module never takes an alias from its caller. A run prints one line per scenario
(`ran`, `FAILED`, `not run`) with what it observed, writes `<work>/call_scenarios.json`, and exits 1
when a scenario that ran did not see what it names. "not run" is not a pass and is never counted as one.

Stdlib only. No session or ticket is printed or written.
"""

from __future__ import annotations

import argparse
import json
import os
import signal
import sys
import time
import threading
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional, Tuple

from testing.gate import call_wire as cw
from testing.gate import two_node as tn

#: The local pair's ports: beside neither the leg's node (4242/4243) nor the two-node peer (5242/5243).
PORT_A, PORT_B = 5442, 5452
#: A ring nobody answers ends after 45 s on the node (CIRISServer 0.5.255); the wait has room over it.
RING_TIMEOUT_WAIT = 75.0
#: How long a stopped node stays stopped. The other node said `link_closed` 15 s after the stop (0.7.1,
#: edge 47.4.4, 2026-12-17) and `attendee_left {left: lost}` 5 s after that.
STOP_SECONDS = 30.0
#: How long the node stays stopped after the other said `leg_down`: over edge's five seconds to `lost`
#: (`ATTENDEE_LOST_AFTER_MS`, edge 47.4), so a run with no `lost` is one where the node did not say it.
LOST_WAIT = 8.0
#: How long the client looks for the call its node joined instead (`CallSession.MOVE_READS` x
#: `MOVE_READ_EVERY_MS`): a node slower than this would be shown as a call that ended.
CLIENT_MOVE_BOUND = 10.0
#: How long a node that is not in a call lists it as live (CIRISServer 0.7.1 `LIVE_WINDOW_MS`).
LIVE_WINDOW_S = 60.0

NOT_RUN: Dict[str, str] = {
    "link_replaced": "nothing on two idle nodes makes edge replace a link; the app's handling is held by "
                     "CallReconnectingTest and by a `leg_down {cause: replaced}` a FrameTap adds",
    "second_call": "needs a second keyed room between the two people; this fixture seeds one room",
    "second_device": "needs a second node of the same person (`attendee_device_joined|left`, `leg_down "
                     "{member_linked}`); this fixture claims each node for an owner of its own and has no step "
                     "that adds a node to a person (the add-a-device ceremony, CSD-147)",
}

#: Edge ends a join nobody let into the call's group after 20 s (`LET_IN_WITHIN`, edge 47.4.4); the wait has room over it.
LET_IN_WAIT = 32.0
NO_DEVICES = "the node does not list `chat:call:devices`: a 0.7.1 node has no call group to be let into and says none of this"


class NotRun(Exception):
    """A scenario found it does not apply to this node. The message says why. Not a pass."""


class Failed(AssertionError):
    """A scenario did not see what it names. The message says what was waited for and what arrived."""


@dataclass
class Side:
    """One person on one node: where the node answers, their session, their key in the room."""

    name: str
    url: str
    token: str = field(repr=False)
    pid: int = 0
    room_key: str = ""
    node: str = ""

    def http(self, method: str, path: str, body: Any = None) -> Tuple[int, Any]:
        return tn.http(method, self.url + path, self.token, body)

    def join(self, room: str, *, alert: Optional[str] = None, video: bool = False) -> Tuple[Dict[str, Any], cw.CallSocket]:
        body: Dict[str, Any] = {"video": video}
        if alert:
            body["alert"] = alert
        status, answer = self.http("POST", f"/v1/chat/{room}/call", body)
        if status != 200 or not isinstance(answer, dict) or not answer.get("frames_ticket"):
            raise Failed(f"{self.name}: POST call answered {status} {_short(answer)}")
        me = (answer.get("in_call") or {}).get("me") or {}
        self.room_key, self.node = me.get("room_key") or self.room_key, me.get("node") or self.node
        path = answer.get("frames_socket") or f"/v1/chat/{room}/call/frames"
        sock = cw.CallSocket(self.url.replace("http", "ws", 1) + path + "?ticket=" + answer["frames_ticket"], self.token)
        return answer, sock

    def leave(self, room: str) -> None:
        self.http("DELETE", f"/v1/chat/{room}/call")

    def joined_call(self, room: str) -> Optional[str]:
        """The id of the call this node is in, in this room (`GET …/call`, `joined.call_id`), or None."""
        status, body = self.http("GET", f"/v1/chat/{room}/call")
        joined = body.get("joined") if isinstance(body, dict) else None
        return joined.get("call_id") if status == 200 and isinstance(joined, dict) else None

    def share(self, room: str) -> Tuple[int, Any, Optional[cw.CallSocket]]:
        """Start a share and open its socket: the status, the answer, and the socket when one opened."""
        status, answer = self.http("POST", f"/v1/chat/{room}/call/share", {})
        if status != 200 or not isinstance(answer, dict) or not answer.get("frames_ticket"):
            return status, answer, None
        url = self.url.replace("http", "ws", 1) + f"/v1/chat/{room}/call/share/frames?ticket=" + answer["frames_ticket"]
        return status, answer, cw.CallSocket(url, self.token)

    def room_call(self, room: str) -> Optional[Dict[str, Any]]:
        """This room's `call` member on `GET /v1/communities`: what the room list knows of a live call."""
        status, body = self.http("GET", "/v1/communities")
        rows = body.get("communities") if isinstance(body, dict) else body
        row = next((r for r in rows or [] if isinstance(r, dict) and r.get("community_id") == room), None)
        if row is None:
            raise Failed(f"{self.name}: GET /v1/communities ({status}) does not list the room")
        self.room_key = row.get("my_key_id") or self.room_key
        return row.get("call")


def _short(o: Any, limit: int = 240) -> str:
    return json.dumps(redact(o))[:limit]


def redact(o: Any) -> Any:
    """Tickets and sessions never leave: a record keeps the shape and drops the value."""
    if isinstance(o, dict):
        return {k: ("<redacted>" if any(w in k for w in ("ticket", "token", "secret")) else redact(v)) for k, v in o.items()}
    if isinstance(o, list):
        return [redact(x) for x in o]
    return o


def brief(e: Dict[str, Any]) -> Dict[str, Any]:
    """One event as a record keeps it: its words, and the last six characters of each key."""
    keep = ("type", "event", "cause", "path", "up_for_ms", "ended", "left", "why", "member_linked", "state", "_at")
    out = {k: e[k] for k in keep if k in e}
    for k in ("node", "member"):
        if isinstance(e.get(k), str):
            out[k] = e[k][-6:]
    return out


def _until(what: str, read: Callable[[], Any], timeout: float, every: float = 1.0) -> Any:
    deadline, got = time.monotonic() + timeout, None
    while True:
        got = read()
        if got:
            return got
        if time.monotonic() >= deadline:
            raise Failed(f"waited {timeout:.0f}s for {what}")
        time.sleep(every)


def _need(sock: cw.CallSocket, what: str, pred: Callable[[Dict[str, Any]], bool], timeout: float) -> Dict[str, Any]:
    got = sock.wait(pred, timeout)
    if got is None:
        raise Failed(f"waited {timeout:.0f}s for {what} on the call socket; it said "
                     f"{[brief(e) for e in sock.seen() if e.get('type') not in ('connecting', 'video_allowed')][-8:]}")
    return got


def _listed(side: "Side", room: str, other: "Side") -> Optional[bool]:
    """Whether `side`'s node still lists `other`'s node among the attendees of the call it is in
    (`GET /v1/chat/{room}/call`, `joined.attendees`); None when the node is in no call or says nothing."""
    status, body = side.http("GET", f"/v1/chat/{room}/call")
    joined = body.get("joined") if isinstance(body, dict) else None
    if status != 200 or not isinstance(joined, dict) or "attendees" not in joined:
        return None
    said = json.dumps(joined.get("attendees"))
    return bool(other.node and other.node in said) or bool(other.room_key and other.room_key in said)


def _ring_end(stream: cw.RingStream, room: str, why: str, timeout: float, after: int = 0) -> Dict[str, Any]:
    got = stream.wait("call_ring_ended", lambda d: isinstance(d, dict) and d.get("room") == room, timeout, after)
    if got is None:
        raise Failed(f"waited {timeout:.0f}s for call_ring_ended; the stream said "
                     f"{[(e['event'], (e['data'] or {}).get('why')) for e in stream.seen()[after:]]}")
    said = (got["data"] or {}).get("why")
    if said != why:
        raise Failed(f"the ring ended `{said}`, not `{why}`")
    return got


class Scenarios:
    """The scenarios, each a method that returns what it observed in a sentence, or raises [Failed].
    `a` always opens and always leaves last: a call its opener left empty is over for that node, so the
    next scenario's call is a new one (a call left while others were in it is rejoined for ten minutes)."""

    def __init__(self, a: Side, b: Side, room: str, devices: bool = False, versions: Tuple[str, str] = ("", "")) -> None:
        self.a, self.b, self.room = a, b, room
        #: The node lists the feature `chat:call:devices` (each device of a person joins by itself).
        self.devices = devices
        #: The two nodes' versions (`GET /health`); they differ only in a `--peer-binary` run.
        self.versions = versions
        self.sa = cw.RingStream(a.url, a.token)
        self.sb = cw.RingStream(b.url, b.token)
        self._open: List[cw.CallSocket] = []
        #: The call ids this run has seen in the room, in order. What a node says of a dropped link was
        #: not the same in the room's first call as in a later one (0.7.1; see `link_drops`).
        self.calls: List[str] = []

    def _join(self, side: Side, **kw: Any) -> Tuple[Dict[str, Any], cw.CallSocket]:
        answer, sock = side.join(self.room, **kw)
        self._open.append(sock)
        call = str(answer.get("call_id") or "")
        if call and call not in self.calls:
            self.calls.append(call)
        return answer, sock

    def settle(self) -> None:
        """Both out of the call, sockets closed, and the room no longer live on either node."""
        for side in (self.b, self.a):
            side.leave(self.room)
        for s in self._open:
            s.close()
        self._open = []
        _until("the room to stop being live on both nodes",
               lambda: not any((s.room_call(self.room) or {}).get("joined_here") for s in (self.a, self.b)), 30.0)
        time.sleep(2.0)

    def close(self) -> None:
        self.sa.close()
        self.sb.close()

    # ── ringing ──────────────────────────────────────────────────────────────

    def _ring(self) -> Tuple[Dict[str, Any], cw.CallSocket, int, Dict[str, Any]]:
        mark = self.sb.mark()
        answer, sock = self._join(self.a, alert="ring")
        ring = self.sb.wait("call_ringing", lambda d: isinstance(d, dict) and d.get("room") == self.room, 45.0, mark)
        if ring is None:
            raise Failed("the callee's event stream had no call_ringing 45s after the caller opened with alert=ring "
                         f"(it said {[e['event'] for e in self.sb.seen()[mark:]]})")
        if (ring["data"] or {}).get("call_id") != answer.get("call_id"):
            raise Failed("the ring names another call id than the caller's join answer")
        return answer, sock, mark, ring

    def ring_answered(self) -> str:
        answer, sock_a, mark, ring = self._ring()
        theirs, sock_b = self._join(self.b)
        if theirs.get("call_id") != answer.get("call_id"):
            raise Failed("the answer joined another call id than the one that rang")
        _ring_end(self.sb, self.room, "answered", 20.0, mark)
        up_a = _need(sock_a, "leg_up for the callee's node", lambda e: e.get("type") == "leg_up" and e.get("node") == self.b.node, 30.0)
        up_b = _need(sock_b, "leg_up for the caller's node", lambda e: e.get("type") == "leg_up" and e.get("node") == self.a.node, 30.0)
        return (f"the ring arrived; it ended `answered`; leg_up both ways (paths {up_a.get('path')}, {up_b.get('path')}); "
                f"leg_up names member: {up_a.get('member') == self.b.room_key}")

    def ring_declined(self) -> str:
        _, sock_a, mark, _ = self._ring()
        status, body = self.b.http("POST", f"/v1/chat/{self.room}/call/decline", {"reason": "declined"})
        if status != 200:
            raise Failed(f"decline answered {status} {_short(body)}")
        _ring_end(self.sb, self.room, "declined", 20.0, mark)
        heard = sock_a.wait(lambda e: e.get("type") == "ringing" and "declined" in json.dumps(e), 20.0)
        return f"decline answered 200 {_short(body, 80)}; ring ended `declined`; the caller's socket heard it: {heard is not None}"

    def ring_caller_gives_up(self) -> str:
        _, _, mark, _ = self._ring()
        self.a.leave(self.room)
        _ring_end(self.sb, self.room, "cancelled", 30.0, mark)
        return "the caller left before an answer; the ring ended `cancelled`"

    def ring_timed_out(self) -> str:
        _, sock_a, mark, ring = self._ring()
        ended = _ring_end(self.sb, self.room, "timeout", RING_TIMEOUT_WAIT, mark)
        over = _need(sock_a, "call_ended on the caller's socket", lambda e: e.get("type") == "call_ended", 30.0)
        return (f"the ring ended `timeout` {ended['_at'] - ring['_at']:.0f}s after it began; the caller's call "
                f"ended `{over.get('ended')}`")

    # ── a call already in progress ───────────────────────────────────────────

    def join_in_progress(self) -> str:
        mark = self.sb.mark()
        answer, sock_a = self._join(self.a, alert="open")
        started = time.monotonic()
        listed = _until("the other node's GET /v1/communities to say the room's call is live",
                        lambda: (self.b.room_call(self.room) or {}).get("live") and self.b.room_call(self.room), 30.0)
        listed_s = time.monotonic() - started
        if listed.get("joined_here") is not False or listed.get("opened_by") != self.a.room_key:
            raise Failed(f"the list says {_short(listed)}: expected joined_here false and opened_by the opener's room key")
        if any(e["event"] == "call_ringing" for e in self.sb.seen()[mark:]):
            raise Failed("a call opened with alert=open rang the other node")
        # The stream says a room's state when it CHANGES between the node's reads (every 5 s), so a call opened
        # within seconds of another that ended may bring no new `call_live`: what is asked is that the stream's
        # last word on the room is "live".
        live = _until("the other node's stream to say the room has a live call", lambda: self._stream_says_live(self.sb), 30.0)
        theirs, sock_b = self._join(self.b)
        if theirs.get("call_id") != answer.get("call_id"):
            raise Failed("pressing call in a room with a live call opened a second call")
        _need(sock_a, "attendee_joined for the joiner", lambda e: e.get("type") == "attendee_joined" and e.get("member") == self.b.room_key, 30.0)
        if (self.b.room_call(self.room) or {}).get("joined_here") is not True:
            raise Failed("after joining, the joiner's list does not say joined_here")
        self.b.leave(self.room)
        self.a.leave(self.room)
        _until("the stream to say call_over after both left", lambda: self._stream_says_live(self.sb) is None, 45.0)
        return (f"listed live after {listed_s:.0f}s (people: {listed.get('people')!r}); call_live on the stream "
                f"(people: {live.get('people')!r}); the join took the same call id; call_over after both left")

    def _stream_says_live(self, stream: cw.RingStream) -> Optional[Dict[str, Any]]:
        """The data of the stream's last `call_live` for the room, or None when its last word is `call_over` or
        it has said neither."""
        last = next((e for e in reversed(stream.seen()) if e["event"] in ("call_live", "call_over")
                     and isinstance(e["data"], dict) and e["data"].get("room") == self.room), None)
        return last["data"] if last and last["event"] == "call_live" else None

    def live_only_a_minute(self) -> str:
        """What a 0.7.1 node does, which CSD-134 §2.3 writes as pending (CIRISServer#1019): a node that is not in
        a call lists it as live for the 60 s after it opened. This FAILS on a node that keeps a call listed for
        as long as it lasts; that day the card's table and the client's "for that minute" are corrected, and this
        scenario is deleted."""
        if self.devices:
            raise NotRun("the node lists `chat:call:devices`: it is not a 0.7.1 node, and what it lists is its own")
        answer, _ = self._join(self.a, alert="open")
        _until("the other node's list to say the call is live", lambda: (self.b.room_call(self.room) or {}).get("live"), 30.0)
        time.sleep(LIVE_WINDOW_S + 10.0)
        listed = self.b.room_call(self.room)
        if listed is not None and listed.get("live"):
            raise Failed(f"{LIVE_WINDOW_S + 10:.0f}s into the call the other node still lists it as live ({_short(listed)}): "
                         "this node keeps a call listed, so CSD-134 2.3's `pending (CIRISServer#1019)` row is out of date")
        over = self._stream_says_live(self.sb) is None
        theirs, _ = self._join(self.b)
        if theirs.get("call_id") != answer.get("call_id"):
            raise Failed("the call was no longer listed, and pressing call opened a second call instead of joining it")
        return (f"{LIVE_WINDOW_S + 10:.0f}s in, the list says call: {listed!r} and the stream said call_over: {over}, "
                "while the call goes on; pressing call still joined the same call id")

    # ── a link that drops ────────────────────────────────────────────────────

    def link_drops(self) -> str:
        if not self.b.pid or not hasattr(signal, "SIGSTOP"):
            raise Failed("this scenario stops the second node's process; no pid, or no SIGSTOP on this platform")
        answer, sock_a = self._join(self.a, alert="open")
        # The second node joins once it lists the call, as a person pressing Join on the bar does. Pressing call
        # before that opens a second call in the room, which then gives way (`both_press_call`): another
        # scenario than a link that drops.
        _until("the second node's list to say the call is live", lambda: (self.b.room_call(self.room) or {}).get("live"), 30.0)
        self._join(self.b)
        first_up = _need(sock_a, "leg_up before the drop", lambda e: e.get("type") == "leg_up" and e.get("node") == self.b.node, 30.0)
        nth = self.calls.index(str(answer.get("call_id"))) + 1 if answer.get("call_id") in self.calls else len(self.calls)
        before = len(sock_a.seen())
        os.kill(self.b.pid, signal.SIGSTOP)
        stopped = time.monotonic()
        stopped_after_up = sock_a.now() - first_up["_at"]
        try:
            down = sock_a.wait(lambda e: e.get("type") == "leg_down" and e.get("node") == self.b.node and e in sock_a.seen()[before:],
                               STOP_SECONDS + 15.0)
            down_after = time.monotonic() - stopped
            waited = time.monotonic()
            while time.monotonic() - waited < LOST_WAIT:  # edge says `lost` 5 s after the link went, when it says it
                time.sleep(0.5)
        finally:
            os.kill(self.b.pid, signal.SIGCONT)
        stopped_for = time.monotonic() - stopped
        if down is None:
            raise Failed(f"no leg_down for the stopped node in {STOP_SECONDS + 15:.0f}s; the socket said "
                         f"{[brief(e) for e in sock_a.seen()[before:]]}")
        if down.get("cause") != "link_closed":
            raise Failed(f"the stopped node's leg went down with cause `{down.get('cause')}`, not `link_closed`")
        at = sock_a.seen().index(down)
        up = sock_a.wait(lambda e: e.get("type") == "leg_up" and e.get("node") == self.b.node and e in sock_a.seen()[at:], 60.0)
        if up is None:
            raise Failed(f"no leg_up for the node after it continued; the socket said {[brief(e) for e in sock_a.seen()[at:]]}")
        after = [e for e in sock_a.seen()[at:]]
        lost = next((e for e in after if e.get("type") == "attendee_left" and e.get("left") == "lost"), None)
        if lost is not None and after.index(lost) > after.index(up):
            lost = None  # after the link was back: not this drop's
        stranded = any(e.get("type") == "stranded" for e in after[:after.index(up)])
        rejoined = any(e.get("type") == "attendee_joined" for e in after[after.index(up):])
        listed = _listed(self.a, self.room, self.b)
        said = (f"attendee_left lost {lost['_at'] - down['_at']:.0f}s after leg_down (stranded with it: {stranded})" if lost is not None
                else f"no attendee_left lost in the {LOST_WAIT:.0f}s the node stayed stopped after leg_down")
        return (f"leg_down cause=link_closed (up_for_ms {down.get('up_for_ms')}, member named: {down.get('member') == self.b.room_key}, "
                f"member_linked: {down.get('member_linked')!r}); {said}; "
                f"leg_up path={up.get('path')} {up['_at'] - down['_at']:.0f}s after leg_down; attendee_joined after it: {rejoined}; "
                f"the stopped node still on the first node's attendee list afterwards: {listed}. "
                f"What was done: the JOINER's node was stopped {stopped_after_up:.0f}s after its leg came up, leg_down came "
                f"{down_after:.0f}s into the stop, the stop lasted {stopped_for:.0f}s, and this was call {nth} of the room in this run")


    # ── two calls in one room ────────────────────────────────────────────────

    def both_press_call(self) -> str:
        """Both press call at once. The room then has two calls and one gives way to the other: what the
        node of the call that gave way says, in which order, and that the call it joins instead can be
        heard on a socket opened again at the same address. This is the order `CallSession` is written
        against (`CallReplacedTest`)."""
        got: Dict[str, Any] = {}

        def press(side: Side) -> None:
            try:
                got[side.name] = self._join(side)
            except (Failed, cw.WireError, OSError) as e:
                got[side.name] = e

        threads = [threading.Thread(target=press, args=(side,), daemon=True) for side in (self.a, self.b)]
        for t in threads:
            t.start()
        for t in threads:
            t.join(60.0)
        for side in (self.a, self.b):
            if not isinstance(got.get(side.name), tuple):
                raise Failed(f"{side.name}: pressing call did not join: {got.get(side.name)!r}"[:300])
        (ans_a, sock_a), (ans_b, sock_b) = got[self.a.name], got[self.b.name]
        if ans_a.get("call_id") == ans_b.get("call_id"):
            raise NotRun("both presses landed in ONE call (one node listed the other's call before it opened its own), "
                         "so nothing gave way in this run; run it again")
        # A share on each side, since which call gives way is the nodes' to decide. Whether a share can be
        # started at all here is reported, not required: the order below does not depend on it.
        shares: Dict[str, Tuple[int, Any, Optional[cw.CallSocket]]] = {side.name: side.share(self.room) for side in (self.a, self.b)}
        for _, _, sock in shares.values():
            if sock is not None:
                self._open.append(sock)

        def replaced(sock: cw.CallSocket) -> Optional[Dict[str, Any]]:
            return next((e for e in sock.seen() if e.get("type") == "call_replaced"), None)

        _until("one of the two calls to give way (`call_replaced` on its socket)",
               lambda: replaced(sock_a) or replaced(sock_b), 30.0, every=0.1)
        time.sleep(0.5)
        if replaced(sock_a) and replaced(sock_b):
            # Seen once on 0.7.1 (2026-12-18). Where the two nodes are a while later is what a person is left with.
            whys = (replaced(sock_a) or {}).get("why"), (replaced(sock_b) or {}).get("why")
            time.sleep(CLIENT_MOVE_BOUND + 2.0)
            now_a, now_b = self.a.joined_call(self.room), self.b.joined_call(self.room)
            where = ("in ONE call again" if now_a and now_a == now_b else
                     "in NO call, either of them" if not now_a and not now_b else
                     f"apart (a in {'a call' if now_a else 'none'}, b in {'a call' if now_b else 'none'}; "
                     f"each in the call the other opened: {now_a == ans_b.get('call_id') and now_b == ans_a.get('call_id')})")
            raise Failed(f"BOTH calls were told to give way (why: {whys[0]}, {whys[1]}); {CLIENT_MOVE_BOUND + 2:.0f}s later the two nodes are {where}")
        gave, stayed = ((self.a, sock_a, ans_a), (self.b, sock_b, ans_b)) if replaced(sock_a) else ((self.b, sock_b, ans_b), (self.a, sock_a, ans_a))
        (lose, lose_sock, lose_ans), (keep, keep_sock, keep_ans) = gave, stayed
        said = replaced(lose_sock) or {}
        if said.get("call_id") != keep_ans.get("call_id"):
            raise Failed("`call_replaced.call_id` is not the id of the call that stays (the other side's)")
        ended = _need(lose_sock, "call_ended after call_replaced", lambda e: e.get("type") == "call_ended", 15.0)
        seen = lose_sock.seen()
        if seen.index(said) > seen.index(ended):
            raise Failed("`call_ended` came BEFORE `call_replaced`: a client would have shown the call as over")
        if ended.get("ended") not in ("hung_up", "replaced"):
            raise Failed(f"the call that gave way ended `{ended.get('ended')}`, neither `hung_up` (0.7.1) nor `replaced`")
        _until("the old socket to close", lambda: lose_sock.closed, 15.0, every=0.1)
        gone = time.monotonic()
        none_seen = lose.joined_call(self.room) is None
        _until("the node that gave way to be in the call that stays, by itself",
               lambda: lose.joined_call(self.room) == keep_ans.get("call_id"), CLIENT_MOVE_BOUND, every=0.1)
        took = time.monotonic() - gone
        # What the client does next: the same join again, and the frames socket at the same address.
        status, again = lose.http("POST", f"/v1/chat/{self.room}/call", {"video": False})
        if status != 200 or not isinstance(again, dict):
            raise Failed(f"pressing call again on the node that moved answered {status} {_short(again)}")
        if again.get("already_joined") is not True or again.get("call_id") != keep_ans.get("call_id"):
            raise Failed(f"the second join did not answer `already_joined` with the call that stays: {_short(again)}")
        if not again.get("frames_ticket"):
            raise Failed("the second join carries no frames ticket, so no socket can be opened on the call")
        path = again.get("frames_socket") or f"/v1/chat/{self.room}/call/frames"
        sock2 = cw.CallSocket(lose.url.replace("http", "ws", 1) + path + "?ticket=" + again["frames_ticket"], lose.token)
        self._open.append(sock2)
        _need(sock2, "ready on the socket opened again", lambda e: e.get("type") == "ready", 20.0)
        up = _need(keep_sock, "leg_up on the side that stayed, for the node that moved",
                   lambda e: e.get("type") == "leg_up" and e.get("node") == lose.node, 30.0)
        if keep_sock.closed or any(e.get("type") in ("call_ended", "call_replaced") for e in keep_sock.seen()):
            raise Failed("the call that stays was ended or replaced too")
        # The share of the call that gave way: what became of its socket, and whether it starts again.
        st0, _, share0 = shares[lose.name]
        if share0 is None:
            share_said = f"no share could be started before the calls met ({st0}), so its move was not seen"
        else:
            old_open = share0.closed is None
            st1, ans1, share1 = lose.share(self.room)
            if share1 is None:
                raise Failed(f"a share could not be started again in the call that stays: {st1} {_short(ans1)}")
            self._open.append(share1)
            _need(share1, "ready on the new share socket", lambda e: e.get("type") == "ready", 15.0)
            heard = keep_sock.wait(lambda e: e.get("type") == "stream_added" and e.get("kind") == "share"
                                   and e.get("stream_id") == ans1.get("stream_id"), 15.0)
            if heard is None:
                raise Failed("the side that stayed heard no `stream_added {kind: share}` for the share started again")
            share_said = (f"the old share socket was left {'open' if old_open else 'closed (' + str(share0.closed) + ')'} by the node; "
                          f"a share started again answered 200 with a new stream and the other side heard it")
        first = [e.get("type") for e in sock2.seen()[:8]]
        return (f"two calls; {lose.name}'s gave way: call_replaced {{call_id: the other's, why: {said.get('why')}}} "
                f"{said['_at']:.1f}s after its join, then call_ended {{ended: {ended.get('ended')}, reason_id: {ended.get('reason_id')}}}, "
                f"then the close ({lose_sock.closed}); the node was in no call just after: {none_seen}, and in the other "
                f"{took:.1f}s after the close; the join again answered already_joined with that call and a new stream "
                f"({again.get('stream_id') != lose_ans.get('stream_id')}); the socket opened again said {first}; "
                f"the side that stayed got leg_up path={up.get('path')}; {share_said}")

    # ── a node with per-device calls (`chat:call:devices`; CSD-134 §2.7) ─────────────────────────

    def let_in(self) -> str:
        """A join on a node with per-device calls waits to be let into the call's group. What each socket
        says, in order, is what the client's "Waiting to be let into the call…" and its end are written
        against (`CallPerDeviceTest`)."""
        if not self.devices:
            raise NotRun(NO_DEVICES)
        _, sock_a = self._join(self.a, alert="open")
        _until("the second node's list to say the call is live", lambda: (self.b.room_call(self.room) or {}).get("live"), 30.0)
        _, sock_b = self._join(self.b)

        def first(sock: cw.CallSocket, type_: str) -> Optional[Dict[str, Any]]:
            return next((e for e in sock.seen() if e.get("type") == type_), None)

        end = sock_b.wait(lambda e: e.get("type") in ("call_started", "call_ended"), LET_IN_WAIT)
        wa, sa, wb = first(sock_a, "call_waiting"), first(sock_a, "call_started"), first(sock_b, "call_waiting")
        opener = (f"the opener said call_waiting {{cause: {wa.get('cause')}}} and call_started {sa['_at'] - wa['_at']:.1f}s later"
                  if wa and sa else f"the opener said call_waiting: {wa is not None}, call_started: {sa is not None}")
        waited = f"call_waiting {{cause: {wb.get('cause')}}}" if wb else "no call_waiting"
        stranded = first(sock_b, "stranded")
        strand = f"; `stranded` {stranded['_at']:.0f}s in" if stranded else ""
        if end is None:
            raise Failed(f"{opener}; the one who joined said {waited}{strand} and neither call_started nor call_ended in "
                         f"{LET_IN_WAIT:.0f}s; it said {[brief(e) for e in sock_b.seen()]}")
        if end.get("type") == "call_ended":
            ends = [e for e in sock_b.seen() if e.get("type") == "call_ended"]
            raise Failed(f"the one who joined was NOT LET IN: {waited}{strand}, then call_ended {{ended: {end.get('ended')}, "
                         f"reason_id: {end.get('reason_id')}}} {end['_at']:.0f}s after its join ({len(ends)} call_ended frame(s)); "
                         f"no leg_up on either socket: {not first(sock_a, 'leg_up') and not first(sock_b, 'leg_up')}; {opener}; "
                         f"the opener then said {[e.get('type') for e in sock_a.seen() if e['_at'] > (sa or wa or {'_at': 0})['_at']][:8]}")
        up = _need(sock_a, "leg_up for the node that was let in", lambda e: e.get("type") == "leg_up" and e.get("node") == self.b.node, 30.0)
        sound = sock_b.wait(lambda e: e.get("type") == "first_sound", 3.0)
        return (f"{opener}; the one who joined said {waited}, then call_started {end['_at']:.1f}s after its join; "
                f"leg_up path={up.get('path')} on the opener's socket; first_sound said (no media is sent here): {sound is not None}")

    def person_in_other_call(self) -> str:
        """Both press call at once, so each person is in another call of the room for a moment. A node with
        per-device calls says so on the call's socket (`member_in_other_call`), which the client draws as
        "<name> is in another call."."""
        if not self.devices:
            raise NotRun(NO_DEVICES)
        got: Dict[str, Any] = {}

        def press(side: Side) -> None:
            try:
                got[side.name] = self._join(side)
            except (Failed, cw.WireError, OSError) as e:
                got[side.name] = e

        threads = [threading.Thread(target=press, args=(side,), daemon=True) for side in (self.a, self.b)]
        for t in threads:
            t.start()
        for t in threads:
            t.join(60.0)
        for side in (self.a, self.b):
            if not isinstance(got.get(side.name), tuple):
                raise Failed(f"{side.name}: pressing call did not join: {got.get(side.name)!r}"[:300])
        (ans_a, sock_a), (ans_b, sock_b) = got[self.a.name], got[self.b.name]
        if ans_a.get("call_id") == ans_b.get("call_id"):
            raise NotRun("both presses landed in ONE call, so nobody was in another one in this run; run it again")

        def said(sock: cw.CallSocket) -> Optional[Dict[str, Any]]:
            return next((e for e in sock.seen() if e.get("type") == "member_in_other_call"), None)

        try:
            _until("`member_in_other_call` on one of the two sockets", lambda: said(sock_a) or said(sock_b), 20.0, every=0.1)
        except Failed:
            raise Failed("two calls in the room and neither socket said `member_in_other_call`; they said "
                         f"{[e.get('type') for e in sock_a.seen()]} and {[e.get('type') for e in sock_b.seen()]}") from None
        out = []
        for me, other, sock in ((self.a, self.b, sock_a), (self.b, self.a, sock_b)):
            e = said(sock)
            if e is None:
                out.append(f"{me.name}'s socket did not say it")
                continue
            if e.get("node") != other.node:
                raise Failed(f"{me.name}'s `member_in_other_call` names a node that is not the other person's")
            out.append(f"{me.name}'s socket said it {e['_at']:.1f}s after its join (node: the other's; member is their room key: "
                       f"{e.get('member') == other.room_key}; member null: {e.get('member') is None})")
        time.sleep(4.0)
        after = {side.name: [e.get("type") for e in sock.seen() if e.get("type") in ("call_replaced", "call_ended", "attendee_joined", "leg_up")]
                 for side, sock in ((self.a, sock_a), (self.b, sock_b))}
        return f"two calls in the room; {'; '.join(out)}; in the 4s after, the sockets said {after}"

    def stale_build(self) -> str:
        """The second node runs an older build than the first. It joins the first node's call; the first node
        cannot let it into the call's group and says who has to update (`member_must_update`)."""
        if not self.devices:
            raise NotRun(NO_DEVICES)
        if self.versions[0] == self.versions[1]:
            raise NotRun(f"both nodes run one build ({self.versions[0] or '?'}): run it with --peer-binary <an older ciris-server> "
                         "--only stale_build")
        _, sock_a = self._join(self.a, alert="open")
        listed = True
        try:
            _until("the older node's list to say the call is live", lambda: (self.b.room_call(self.room) or {}).get("live"), 30.0)
        except Failed:
            listed = False
        joined = "it joined"
        sock_b: Optional[cw.CallSocket] = None
        try:
            _, sock_b = self._join(self.b)
        except Failed as e:
            joined = f"its join was refused ({str(e)[:120]})"
        said = sock_a.wait(lambda e: e.get("type") == "member_must_update", LET_IN_WAIT)
        theirs = [e.get("type") for e in sock_b.seen()] if sock_b is not None else []
        if said is None:
            raise Failed(f"the newer node ({self.versions[0]}) said no `member_must_update` in {LET_IN_WAIT:.0f}s for a node on "
                         f"{self.versions[1]} (the older node listed the call: {listed}; {joined}); its socket said "
                         f"{[e.get('type') for e in sock_a.seen()]}; the older node's said {theirs}")
        if said.get("node") != self.b.node:
            raise Failed("`member_must_update` names a node that is not the older one")
        return (f"a {self.versions[1]} node in a {self.versions[0]} node's call ({joined}): the newer node said member_must_update "
                f"{said['_at']:.1f}s after it opened (node: the older one's; member is their room key: {said.get('member') == self.b.room_key}; "
                f"member null: {said.get('member') is None}); the older node's socket said {theirs[:10]}")


ORDER = ["ring_answered", "ring_declined", "ring_caller_gives_up", "join_in_progress", "link_drops", "both_press_call",
         "let_in", "person_in_other_call", "stale_build", "ring_timed_out", "live_only_a_minute"]


@dataclass
class Result:
    name: str
    status: str  # ran | FAILED | not run
    detail: str
    seconds: float = 0.0


def run(sc: Scenarios, names: List[str], log: Callable[[str], None] = print) -> List[Result]:
    out: List[Result] = []
    for name in names:
        if name in NOT_RUN:
            out.append(Result(name, "not run", NOT_RUN[name]))
        else:
            started = time.monotonic()
            try:
                out.append(Result(name, "ran", getattr(sc, name)(), time.monotonic() - started))
            except NotRun as e:
                out.append(Result(name, "not run", str(e)))
            except (Failed, cw.WireError) as e:
                out.append(Result(name, "FAILED", str(e), time.monotonic() - started))
            try:
                sc.settle()
            except Failed as e:
                out.append(Result(f"{name} (settling)", "FAILED", str(e)))
        r = out[-1]
        log(f"  {r.status:8} {r.name:22} {r.seconds:5.0f}s  {r.detail}")
    return out


class Pair:
    """Two nodes of one binary on this machine, each claimed from its console, with a keyed room between
    their owners. `down()` stops both and deletes their homes, whatever happened."""

    def __init__(self, binary: Path, work: Path, peer_binary: Optional[Path] = None) -> None:
        self.work = Path(work)
        self.nodes: List[tn.PeerNode] = []
        self.binary = tn.resolve_binary(Path(binary))
        #: The second node's build, when it is not the first's (`stale_build`).
        self.peer_binary = tn.resolve_binary(Path(peer_binary)) if peer_binary else self.binary

    def up(self) -> Tuple[Side, Side, str]:
        first = tn.PeerNode(tn.PeerSpec(binary=self.binary, home=self.work / "a" / "home",
                                        key_id=tn.unique_key_id("ciris-call-a"), port=PORT_A), self.work / "a")
        self.nodes.append(first)
        first.start()
        pa = first.claim()
        pa.name = "local"
        second = tn.PeerNode(tn.PeerSpec(binary=self.peer_binary, home=self.work / "b" / "home",
                                         key_id=tn.unique_key_id("ciris-call-b"), port=PORT_B,
                                         bootstrap_peers=[tn.transport_of(pa.url)]), self.work / "b")
        self.nodes.append(second)
        second.start()
        pb = second.claim()
        v = tn.seed(pa, pb)
        pid = second.proc.pid if second.proc else 0
        return Side("a", pa.url, pa.token), Side("b", pb.url, pb.token, pid=pid), v.room_id

    def down(self) -> None:
        for n in self.nodes:
            try:
                if n.proc is not None and hasattr(signal, "SIGCONT"):
                    os.kill(n.proc.pid, signal.SIGCONT)  # a stopped process ignores the terminate that follows
            except OSError:
                pass
            n.stop()
        self.nodes = []


def main(argv: Optional[List[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--node-binary", required=True, type=Path)
    ap.add_argument("--work", required=True, type=Path)
    ap.add_argument("--only", default="", help="comma-separated scenario names; default: all, then the ones not run")
    ap.add_argument("--peer-binary", type=Path, default=None,
                    help="another ciris-server build for the second node (`stale_build`); default: the same one")
    args = ap.parse_args(argv)
    names = [n for n in args.only.split(",") if n] or ORDER + sorted(NOT_RUN)
    unknown = [n for n in names if n not in ORDER and n not in NOT_RUN]
    if unknown:
        print(f"no such scenario: {unknown}; there are {ORDER + sorted(NOT_RUN)}", file=sys.stderr)
        return 2
    args.work.mkdir(parents=True, exist_ok=True)
    pair = Pair(args.node_binary, args.work, args.peer_binary)
    results: List[Result] = []
    version = ""
    try:
        a, b, room = pair.up()
        status, health = tn.http("GET", a.url + "/health")
        version = str((health or {}).get("version") or "") if isinstance(health, dict) else ""
        _, peer_health = tn.http("GET", b.url + "/health")
        peer_version = str((peer_health or {}).get("version") or "") if isinstance(peer_health, dict) else ""
        status, conf = a.http("GET", "/v1/federation/conformance")
        features = sorted(f for f in (conf.get("features") or []) if "call" in str(f)) if isinstance(conf, dict) else []
        other = "" if peer_version == version else f", the second node {peer_version or '?'}"
        print(f"two nodes up (server {version or '?'}{other}; call features {features}); room {room[-8:]}")
        sc = Scenarios(a, b, room, devices="chat:call:devices" in features, versions=(version, peer_version))
        try:
            results = run(sc, names)
        finally:
            sc.close()
    except tn.FixtureUnavailable as e:
        print(f"the two nodes did not come up: {e}", file=sys.stderr)
        results.append(Result("fixture", "FAILED", str(e)))
    finally:
        pair.down()
    (args.work / "call_scenarios.json").write_text(
        json.dumps({"server": version, "results": [asdict(r) for r in results]}, indent=1), encoding="utf-8")
    ran, failed, skipped = (sum(r.status == s for r in results) for s in ("ran", "FAILED", "not run"))
    print(f"call scenarios: {ran} ran, {failed} failed, {skipped} not run")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
