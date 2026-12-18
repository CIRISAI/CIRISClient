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
        #: Cleared, the node stops taking what it is sent: a node busy for a moment.
        self.reading = threading.Event()
        self.reading.set()
        threading.Thread(target=self._accept, daemon=True).start()

    def _accept(self) -> None:
        while True:
            try:
                c, _ = self.srv.accept()
            except OSError:
                return
            head = b""
            try:
                while b"\r\n\r\n" not in head:
                    chunk = c.recv(65536)
                    if not chunk:
                        break
                    head += chunk
            except OSError:
                pass
            if b"\r\n\r\n" not in head:
                c.close()
                continue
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
                self.reading.wait()
                data = c.recv(65536)
                if not data:
                    return
                self.got += data
        except OSError:
            return

    def say(self, o: dict) -> None:
        self.conn.sendall(cw.encode_frame(cw.OP_TEXT, json.dumps(o).encode()))

    def raw(self, data: bytes) -> None:
        self.conn.sendall(data)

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


def _wait(cond, seconds: float = 5.0) -> bool:
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if cond():
            return True
        time.sleep(0.02)
    return cond()


class _RawApp:
    """An app as bytes: the handshake written in the pieces a test chooses, and every frame it is sent."""

    def __init__(self, tap, pieces) -> None:
        self.sock = socket.create_connection(("127.0.0.1", tap.port), timeout=5)
        for piece in pieces:
            self.sock.sendall(piece)
            time.sleep(0.15)
        got = b""
        while b"\r\n\r\n" not in got:
            got += self.sock.recv(4096)
        head, _, rest = got.partition(b"\r\n\r\n")
        assert b" 101 " in head.split(b"\r\n", 1)[0] + b" "
        self.frames = []
        self._reader = cw.FrameReader()
        self.frames += self._reader.feed(rest)
        self.sock.settimeout(0.2)
        threading.Thread(target=self._run, daemon=True).start()

    def _run(self) -> None:
        while True:
            try:
                data = self.sock.recv(65536)
            except socket.timeout:
                continue
            except OSError:
                return
            if not data:
                return
            self.frames += self._reader.feed(data)

    def shapes(self):
        return [(f.fin, f.opcode, f.payload) for f in list(self.frames)]


_REQUEST = (b"GET /v1/chat/group-r/call/frames?ticket=single-use HTTP/1.1\r\n", b"Host: 127.0.0.1\r\nUpgrade: websocket\r\n",
            b"Connection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n")


def test_a_handshake_that_arrives_in_pieces_is_still_the_call_socket(tapped):
    """PR #516 review: the request line arrived alone, the connection was taken for a plain request, and
    an armed frame was never added."""
    node, tap = tapped
    app = _RawApp(tap, _REQUEST)
    assert _wait(lambda: node.conn is not None)
    assert node.requests[-1].startswith("GET /v1/chat/group-r/call/frames?ticket=single-use "), "the request passes as sent"
    assert tap.state.sockets == 1, "a request split across reads is the call socket all the same"
    tap.arm({"type": "leg_down", "node": "node-b", "cause": "replaced"})
    assert _wait(lambda: len(app.frames) == 1)
    assert json.loads(app.frames[0].payload)["cause"] == "replaced"


def test_a_request_with_no_end_is_never_tapped_and_never_kept_whole():
    """The head is read to its blank line and no further than the cap: a client that never ends it is
    piped as it is, and its bytes are not held without limit."""
    node = _FakeNode()
    tap = cw.FrameTap(f"http://127.0.0.1:{node.port}")
    try:
        s = socket.create_connection(("127.0.0.1", tap.port), timeout=5)
        s.sendall(b"GET /v1/chat/group-r/call/frames HTTP/1.1\r\nUpgrade: websocket\r\nX: " + b"a" * (cw.MAX_HEAD + 10))
        time.sleep(0.4)
        assert tap.state.sockets == 0
        s.close()
    finally:
        tap.stop(), node.close()


def test_an_armed_frame_is_on_the_record_before_it_is_on_the_wire(tapped, monkeypatch):
    """A reader that has the frame looks at `injected` and must find it (CIRISHarness#67, 1)."""
    node, tap = tapped
    app = cw.CallSocket(tap.url.replace("http", "ws", 1) + "/v1/chat/group-r/call/frames", "session")
    assert _wait(lambda: node.conn is not None)
    at_write = []
    real = cw.encode_frame

    def spy(opcode, payload, mask=None):
        if mask is None and b"leg_down" in payload:
            at_write.append([e["type"] for e in tap.state.injected])
        return real(opcode, payload, mask)

    monkeypatch.setattr(cw, "encode_frame", spy)
    tap.arm({"type": "leg_down", "node": "node-b", "cause": "link_closed"})
    assert app.wait(lambda e: e.get("type") == "leg_down", 5)
    assert at_write == [["leg_down"]], "recorded when the bytes were made, not after they were sent"
    app.close()


def test_a_frame_that_could_not_be_written_is_off_the_record_and_waits_for_the_next_call_socket(tapped):
    node, tap = tapped

    class Gone:
        def sendall(self, data):
            raise BrokenPipeError()

    tap.arm({"type": "leg_down", "node": "node-b", "cause": "link_closed"})
    with pytest.raises(OSError):
        tap._inject(Gone())
    assert tap.state.injected == [], "nothing is claimed that did not go"
    app = cw.CallSocket(tap.url.replace("http", "ws", 1) + "/v1/chat/group-r/call/frames", "session")
    assert app.wait(lambda e: e.get("type") == "leg_down", 5), "it is still armed, for the next call socket"
    assert [e["type"] for e in tap.state.injected] == ["leg_down"]
    app.close()


def test_an_armed_frame_goes_on_an_idle_socket_after_traffic_both_ways(tapped):
    """CIRISHarness#67, 3: armed after the app and the node have both spoken, with the node silent since."""
    node, tap = tapped
    app = cw.CallSocket(tap.url.replace("http", "ws", 1) + "/v1/chat/group-r/call/frames", "session")
    assert _wait(lambda: node.conn is not None)
    sent = cw.encode_frame(cw.OP_BINARY, b"media", mask=b"abcd")
    app._sock.sendall(sent)
    assert _wait(lambda: sent in node.got)
    node.say({"type": "ready"})
    assert app.wait(lambda e: e.get("type") == "ready", 5)
    app._sock.sendall(sent)
    time.sleep(0.5)
    tap.arm({"type": "leg_down", "node": "node-b", "cause": "replaced"})
    assert app.wait(lambda e: e.get("type") == "leg_down", 2), "the node said nothing more, and the frame still went"
    app.close()


def test_a_node_slow_to_read_does_not_cost_the_app_its_socket(tapped):
    """One thread owns each socket's waiting. The node-side socket had a 0.2 s timeout for the tap's
    own reads, and the thread carrying the app's media to the node wrote under it: a node that did not
    read for longer than that ended the call socket."""
    node, tap = tapped
    app = cw.CallSocket(tap.url.replace("http", "ws", 1) + "/v1/chat/group-r/call/frames", "session")
    assert _wait(lambda: node.conn is not None)
    node.reading.clear()
    frame = cw.encode_frame(cw.OP_BINARY, b"m" * 60000, mask=b"abcd")
    total = 200 * len(frame)

    def media():
        try:
            for _ in range(200):
                app._sock.sendall(frame)
        except OSError:
            pass

    app._sock.settimeout(20)
    sender = threading.Thread(target=media, daemon=True)
    sender.start()
    time.sleep(1.5)
    node.reading.set()
    sender.join(20)
    assert _wait(lambda: len(node.got) >= total, 20), f"the node got {len(node.got)} of {total} bytes"
    app._sock.settimeout(1.0)
    node.say({"type": "ready"})
    assert app.wait(lambda e: e.get("type") == "ready", 5), "and the socket is still the call's"
    app.close()


def test_an_armed_frame_waits_for_the_end_of_a_message_sent_in_fragments(tapped):
    """A data message may not come inside another one (RFC 6455, 5.4): a client may close on it. A ping
    between the fragments is the node's own and passes."""
    node, tap = tapped
    app = _RawApp(tap, [b"".join(_REQUEST)])
    assert _wait(lambda: node.conn is not None)
    node.raw(bytes([0x01, 3]) + b"abc")
    assert _wait(lambda: len(app.frames) == 1)
    tap.arm({"type": "leg_down", "node": "node-b", "cause": "replaced"})
    time.sleep(0.6)
    assert app.shapes() == [(False, cw.OP_TEXT, b"abc")], "nothing is added inside the message"
    assert tap.state.injected == []
    node.raw(cw.encode_frame(cw.OP_PING, b"p"))
    assert _wait(lambda: len(app.frames) == 2)
    time.sleep(0.4)
    assert len(app.frames) == 2, "a control frame does not end the message"
    node.raw(bytes([0x80, 3]) + b"def")
    assert _wait(lambda: len(app.frames) == 4)
    shapes = app.shapes()
    assert shapes[:3] == [(False, cw.OP_TEXT, b"abc"), (True, cw.OP_PING, b"p"), (True, 0x0, b"def")]
    assert json.loads(shapes[3][2])["type"] == "leg_down", "added once the message was whole"
    assert [f.raw for f in app.frames[:3]] == [bytes([0x01, 3]) + b"abc", cw.encode_frame(cw.OP_PING, b"p"), bytes([0x80, 3]) + b"def"]


def test_nothing_is_added_after_the_node_closed_the_socket(tapped):
    node, tap = tapped
    app = _RawApp(tap, [b"".join(_REQUEST)])
    assert _wait(lambda: node.conn is not None)
    node.raw(cw.encode_frame(cw.OP_CLOSE, b"\x03\xe8bye"))
    assert _wait(lambda: len(app.frames) == 1)
    tap.arm({"type": "leg_down", "node": "node-b", "cause": "replaced"})
    time.sleep(0.6)
    assert [f.opcode for f in app.frames] == [cw.OP_CLOSE]
    assert tap.state.injected == [], "a frame after the Close is one no node could have sent"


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
