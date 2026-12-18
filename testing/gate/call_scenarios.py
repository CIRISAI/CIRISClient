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

and it names what it cannot do, with the reason, instead of leaving it out:

    link_replaced         a node says `leg_down {cause: replaced}` when edge swaps a link; nothing here
                          makes it. The app's handling is `CallReconnectingTest` and `FrameTap`.
    second_call           needs a second keyed room between the two people; the fixture seeds one.
    second_device         needs a second node of the SAME person; a node that lists `chat:call:devices`
                          is the one that promises that join (CIRISServer#1019), and 0.7.1 does not.

    python3 -m testing.gate.call_scenarios --node-binary <ciris-server> --work <dir> [--only name,...]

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
    "second_device": "needs a second node of the same person, and a node that lists `chat:call:devices` "
                     "(CIRISServer#1019); 0.7.1 lists `chat:call` and `chat:call:ring` only",
}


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

    def __init__(self, a: Side, b: Side, room: str, devices: bool = False) -> None:
        self.a, self.b, self.room = a, b, room
        #: The node lists the feature `chat:call:devices` (each device of a person joins by itself).
        self.devices = devices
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
            raise Failed("BOTH calls were told to give way: the room would be left with none")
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


ORDER = ["ring_answered", "ring_declined", "ring_caller_gives_up", "join_in_progress", "link_drops", "both_press_call",
         "ring_timed_out", "live_only_a_minute"]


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

    def __init__(self, binary: Path, work: Path) -> None:
        self.work = Path(work)
        self.nodes: List[tn.PeerNode] = []
        self.binary = tn.resolve_binary(Path(binary))

    def up(self) -> Tuple[Side, Side, str]:
        first = tn.PeerNode(tn.PeerSpec(binary=self.binary, home=self.work / "a" / "home",
                                        key_id=tn.unique_key_id("ciris-call-a"), port=PORT_A), self.work / "a")
        self.nodes.append(first)
        first.start()
        pa = first.claim()
        pa.name = "local"
        second = tn.PeerNode(tn.PeerSpec(binary=self.binary, home=self.work / "b" / "home",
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
    args = ap.parse_args(argv)
    names = [n for n in args.only.split(",") if n] or ORDER + sorted(NOT_RUN)
    unknown = [n for n in names if n not in ORDER and n not in NOT_RUN]
    if unknown:
        print(f"no such scenario: {unknown}; there are {ORDER + sorted(NOT_RUN)}", file=sys.stderr)
        return 2
    args.work.mkdir(parents=True, exist_ok=True)
    pair = Pair(args.node_binary, args.work)
    results: List[Result] = []
    version = ""
    try:
        a, b, room = pair.up()
        status, health = tn.http("GET", a.url + "/health")
        version = str((health or {}).get("version") or "") if isinstance(health, dict) else ""
        status, conf = a.http("GET", "/v1/federation/conformance")
        features = sorted(f for f in (conf.get("features") or []) if "call" in str(f)) if isinstance(conf, dict) else []
        print(f"two nodes up (server {version or '?'}; call features {features}); room {room[-8:]}")
        sc = Scenarios(a, b, room, devices="chat:call:devices" in features)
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
