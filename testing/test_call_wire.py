"""The call socket reader, the ring stream parser and the frame tap, with no node: a fake one on a real socket.

What is pinned: a frame is read whatever sizes its bytes arrive in; the tap adds an armed frame at a frame
boundary and changes nothing the node sent; it adds frames to the call socket only; a record of a run keeps
no ticket; and a scenario that cannot run is listed as not run, never as ran."""

from __future__ import annotations

import base64
import hashlib
import json
import socket
import threading
import time

import pytest

from testing.gate import call_scenarios as cs
from testing.gate import call_wire as cw


def test_a_frame_is_read_whatever_sizes_its_bytes_arrive_in():
    frames = (cw.encode_frame(cw.OP_TEXT, b'{"type":"leg_up"}') + cw.encode_frame(cw.OP_BINARY, bytes(300))
              + cw.encode_frame(cw.OP_TEXT, b"x" * 70000, mask=b"\x01\x02\x03\x04"))
    for step in (1, 7, 4096, len(frames)):
        r, got = cw.FrameReader(), []
        for i in range(0, len(frames), step):
            got += r.feed(frames[i:i + step])
        assert [(f.opcode, len(f.payload)) for f in got] == [(cw.OP_TEXT, 17), (cw.OP_BINARY, 300), (cw.OP_TEXT, 70000)]
        assert got[2].payload == b"x" * 70000, "a masked frame is unmasked"
        assert b"".join(f.raw for f in got) == frames, "raw is the wire's bytes, so a tunnel forwards what it read"


def test_the_ring_stream_reads_named_events_and_drops_keep_alives():
    lines = [": keep-alive", "", "event: call_live", 'data: {"room":"r","people":null}', "",
             "event: call_over", 'data: {"room":"r"}', ""]
    assert cw.parse_sse(lines) == [("call_live", {"room": "r", "people": None}), ("call_over", {"room": "r"})]


@pytest.mark.parametrize("path,tapped", [
    ("/v1/chat/group-abc/call/frames?ticket=t", True),
    ("/v1/chat/group-abc/call/frames", True),
    ("/v1/chat/group-abc/call/share/frames", False),
    ("/v1/chat/group-abc/call", False),
    ("/v1/calls/events", False),
])
def test_only_the_call_socket_is_tapped(path, tapped):
    assert cw.is_call_socket(path) is tapped


def test_an_armed_frame_needs_a_type():
    with pytest.raises(ValueError):
        cw.TapState().arm({"node": "n"})


class _FakeNode:
    """A node as far as the tap can tell: it answers `GET /health`, upgrades the call socket, sends what a
    test tells it to and keeps what it is sent."""

    def __init__(self) -> None:
        self.srv = socket.socket()
        self.srv.bind(("127.0.0.1", 0))
        self.srv.listen(8)
        self.port = self.srv.getsockname()[1]
        self.conn = None
        self.got = b""
        self.requests = []
        threading.Thread(target=self._accept, daemon=True).start()

    def _accept(self) -> None:
        while True:
            try:
                c, _ = self.srv.accept()
            except OSError:
                return
            head = b""
            while b"\r\n\r\n" not in head:
                head += c.recv(4096)
            self.requests.append(head.split(b"\r\n", 1)[0].decode())
            if b"Upgrade: websocket" not in head:
                c.sendall(b'HTTP/1.1 200 OK\r\nContent-Length: 15\r\nConnection: close\r\n\r\n{"status":"ok"}')
                c.close()
                continue
            key = next(line.split(b": ", 1)[1] for line in head.split(b"\r\n") if line.lower().startswith(b"sec-websocket-key"))
            accept = base64.b64encode(hashlib.sha1(key + cw.WS_GUID.encode()).digest())
            c.sendall(b"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                      b"Sec-WebSocket-Accept: " + accept + b"\r\n\r\n")
            self.conn = c
            threading.Thread(target=self._read, args=(c,), daemon=True).start()

    def _read(self, c: socket.socket) -> None:
        try:
            while True:
                data = c.recv(4096)
                if not data:
                    return
                self.got += data
        except OSError:
            return

    def say(self, o: dict) -> None:
        self.conn.sendall(cw.encode_frame(cw.OP_TEXT, json.dumps(o).encode()))

    def close(self) -> None:
        self.srv.close()


@pytest.fixture()
def tapped():
    node = _FakeNode()
    tap = cw.FrameTap(f"http://127.0.0.1:{node.port}")
    yield node, tap
    tap.stop()
    node.close()


def test_the_tap_adds_an_armed_frame_between_the_nodes_own_and_changes_none(tapped):
    node, tap = tapped
    app = cw.CallSocket(tap.url.replace("http", "ws", 1) + "/v1/chat/group-r/call/frames?ticket=single-use", "session")
    deadline = time.monotonic() + 5
    while node.conn is None and time.monotonic() < deadline:
        time.sleep(0.02)
    assert node.requests[-1].startswith("GET /v1/chat/group-r/call/frames?ticket=single-use "), "the request passes as sent"
    node.say({"type": "ready"})
    assert app.wait(lambda e: e.get("type") == "ready", 5)
    tap.arm({"type": "leg_down", "node": "node-b", "cause": "link_closed", "up_for_ms": 9})
    assert app.wait(lambda e: e.get("type") == "leg_down", 5), "armed with the socket idle, the frame still goes"
    node.say({"type": "in_call", "people": []})
    tap.arm({"type": "leg_up", "node": "node-b", "path": "direct"})
    assert app.wait(lambda e: e.get("type") == "leg_up", 5)
    types = [e["type"] for e in app.seen()]
    assert types == ["ready", "leg_down", "in_call", "leg_up"]
    assert [e["type"] for e in tap.state.injected] == ["leg_down", "leg_up"]
    assert tap.state.sockets == 1
    app.close()


def test_what_the_app_sends_reaches_the_node_untouched(tapped):
    node, tap = tapped
    app = cw.CallSocket(tap.url.replace("http", "ws", 1) + "/v1/chat/group-r/call/frames", "session")
    deadline = time.monotonic() + 5
    while node.conn is None and time.monotonic() < deadline:
        time.sleep(0.02)
    sent = cw.encode_frame(cw.OP_BINARY, b"\x01\x02media", mask=b"abcd")
    app._sock.sendall(sent)
    deadline = time.monotonic() + 5
    while sent not in node.got and time.monotonic() < deadline:
        time.sleep(0.02)
    assert sent in node.got
    app.close()


def test_a_plain_request_passes_through_and_is_not_counted_as_a_call_socket(tapped):
    node, tap = tapped
    import urllib.request
    with urllib.request.urlopen(tap.url + "/health", timeout=5) as r:
        assert json.loads(r.read()) == {"status": "ok"}
    tap.arm({"type": "leg_down", "node": "n", "cause": "link_closed"})
    assert tap.state.sockets == 0 and tap.state.injected == [], "an armed frame waits for a call socket"


def test_a_record_keeps_no_ticket_or_session():
    kept = cs.redact({"frames_ticket": "abc", "call_id": "c", "in": [{"access_token": "t", "node": "n"}]})
    assert kept == {"frames_ticket": "<redacted>", "call_id": "c", "in": [{"access_token": "<redacted>", "node": "n"}]}


def test_a_scenario_that_cannot_run_is_listed_as_not_run_and_never_as_ran():
    assert set(cs.NOT_RUN) == {"link_replaced", "second_call", "second_device"}
    assert not set(cs.NOT_RUN) & set(cs.ORDER)
    results = cs.run(object(), sorted(cs.NOT_RUN), log=lambda _l: None)  # no node is touched for these
    assert [(r.name, r.status) for r in results] == [(n, "not run") for n in sorted(cs.NOT_RUN)]
    for name in cs.ORDER:
        assert callable(getattr(cs.Scenarios, name)), name


def test_a_scenario_that_does_not_apply_to_the_node_is_not_run():
    class Fake:
        def live_only_a_minute(self):
            raise cs.NotRun("the node lists `chat:call:devices`")

        def settle(self):
            pass

    results = cs.run(Fake(), ["live_only_a_minute"], log=lambda _l: None)
    assert [(r.name, r.status) for r in results] == [("live_only_a_minute", "not run")]


def test_a_failed_scenario_is_failed_and_the_run_goes_on():
    class Fake:
        settled = 0

        def ring_answered(self):
            raise cs.Failed("the ring ended `timeout`, not `answered`")

        def ring_declined(self):
            return "declined"

        def settle(self):
            Fake.settled += 1

    results = cs.run(Fake(), ["ring_answered", "ring_declined"], log=lambda _l: None)
    assert [(r.name, r.status) for r in results] == [("ring_answered", "FAILED"), ("ring_declined", "ran")]
    assert "not `answered`" in results[0].detail and Fake.settled == 2
