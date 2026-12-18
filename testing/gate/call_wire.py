"""What a call says on the wire, read by a test: the call socket and the ring stream, stdlib only.

A call scenario (testing/gate/call_scenarios.py) has to hear what the app hears: the text frames of
`WS /v1/chat/{room}/call/frames` and the events of `GET /v1/calls/events` (CSD-134 §3). Neither is a
request with one answer, so `two_node.http` cannot read them. This module is the two readers, and the
tap that sits between an app and its node on the call socket.

    CallSocket   a WebSocket client (RFC 6455): opens with the join answer's single-use ticket, keeps
                 every text frame it is sent (parsed, with the second it arrived), counts binary ones,
                 answers pings. It sends no media: a scenario is about the call's events.
    RingStream   the SSE reader: every event, by name, with its data.
    FrameTap     a WebSocket tunnel with one addition: text frames a scenario ARMS are written to the
                 app as if the node had sent them. It is how a link that drops, or one that is
                 replaced, is put in front of an app: a real node says `leg_down` only when a network
                 fails. Everything else passes through untouched, both ways.

WHY THE TAP IS HERE AND NOT IN THE CASE PROXY. `ciris_harness.case_proxy` answers ONE armed HTTP route
and tunnels WebSockets untouched; arming one is refused, because "no answer" on a socket that upgrades
is not a read outcome a card models. A frame added to a live socket is a different thing from an
answer replaced, and it is this repo's (CSD-134's frames), so it lives with the host and not in the
engine. The tap never answers a request itself and never changes or drops a frame of the node's.

Nothing here logs a ticket or a session: `seen` holds frame bodies only, and a URL is recorded
without its query.
"""

from __future__ import annotations

import base64
import hashlib
import json
import os
import select
import socket
import struct
import threading
import time
import urllib.request
from dataclasses import dataclass, field
from typing import Any, Callable, Dict, List, Optional, Tuple
from urllib.parse import urlsplit

WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
OP_TEXT, OP_BINARY, OP_CLOSE, OP_PING, OP_PONG = 0x1, 0x2, 0x8, 0x9, 0xA


class WireError(RuntimeError):
    """The socket or the stream could not be opened or read; the message says which and how."""


# ── RFC 6455 frames ─────────────────────────────────────────────────────────


def encode_frame(opcode: int, payload: bytes, mask: Optional[bytes] = None) -> bytes:
    """One final frame. `mask` (4 bytes) is what a CLIENT must send; a server sends none."""
    head = bytes([0x80 | (opcode & 0x0F)])
    n, m = len(payload), 0x80 if mask else 0
    if n < 126:
        head += bytes([m | n])
    elif n < 1 << 16:
        head += bytes([m | 126]) + struct.pack(">H", n)
    else:
        head += bytes([m | 127]) + struct.pack(">Q", n)
    if not mask:
        return head + payload
    if len(mask) != 4:
        raise ValueError("a mask is four bytes")
    return head + mask + bytes(b ^ mask[i % 4] for i, b in enumerate(payload))


@dataclass
class Frame:
    fin: bool
    opcode: int
    payload: bytes
    #: The frame exactly as it was on the wire, so a tunnel can forward what it read.
    raw: bytes = b""


class FrameReader:
    """Frames out of a byte stream, whatever sizes the bytes arrive in."""

    def __init__(self) -> None:
        self._buf = b""

    def feed(self, data: bytes) -> List[Frame]:
        self._buf += data
        out: List[Frame] = []
        while True:
            f = self._one()
            if f is None:
                return out
            out.append(f)

    def _one(self) -> Optional[Frame]:
        b = self._buf
        if len(b) < 2:
            return None
        n, at = b[1] & 0x7F, 2
        if n == 126:
            if len(b) < 4:
                return None
            n, at = struct.unpack(">H", b[2:4])[0], 4
        elif n == 127:
            if len(b) < 10:
                return None
            n, at = struct.unpack(">Q", b[2:10])[0], 10
        masked = bool(b[1] & 0x80)
        if len(b) < at + (4 if masked else 0) + n:
            return None
        mask = b[at:at + 4] if masked else b""
        at += len(mask)
        body = b[at:at + n]
        if masked:
            body = bytes(x ^ mask[i % 4] for i, x in enumerate(body))
        self._buf = b[at + n:]
        return Frame(bool(b[0] & 0x80), b[0] & 0x0F, body, b[:at + n])


def _handshake(url: str, token: Optional[str], timeout: float) -> Tuple[socket.socket, bytes]:
    u = urlsplit(url)
    host, port = u.hostname or "127.0.0.1", u.port or 80
    path = (u.path or "/") + (f"?{u.query}" if u.query else "")
    key = base64.b64encode(os.urandom(16)).decode()
    lines = [f"GET {path} HTTP/1.1", f"Host: {host}:{port}", "Upgrade: websocket", "Connection: Upgrade",
             f"Sec-WebSocket-Key: {key}", "Sec-WebSocket-Version: 13"]
    if token:
        lines.append(f"Authorization: Bearer {token}")
    s = socket.create_connection((host, port), timeout=timeout)
    s.sendall(("\r\n".join(lines) + "\r\n\r\n").encode())
    got = b""
    while b"\r\n\r\n" not in got:
        chunk = s.recv(4096)
        if not chunk:
            break
        got += chunk
    head, _, rest = got.partition(b"\r\n\r\n")
    status = head.split(b"\r\n", 1)[0].decode(errors="replace")
    if " 101 " not in status + " ":
        s.close()
        raise WireError(f"the socket at {u.path} did not upgrade: {status!r}")
    want = base64.b64encode(hashlib.sha1((key + WS_GUID).encode()).digest())
    if want not in head:
        s.close()
        raise WireError(f"the socket at {u.path} answered 101 without this request's accept key")
    return s, rest


class CallSocket:
    """One side's call socket. `events` is every text frame, parsed, in order; each with `_at` seconds."""

    def __init__(self, url: str, token: Optional[str] = None, timeout: float = 15.0) -> None:
        self.path = urlsplit(url).path
        self._sock, rest = _handshake(url, token, timeout)
        self._sock.settimeout(1.0)
        self._reader = FrameReader()
        self._lock = threading.Lock()
        self.events: List[Dict[str, Any]] = []
        self.binary = 0
        self.closed: Optional[str] = None
        self._t0 = time.monotonic()
        self._stop = False
        self._take(self._reader.feed(rest))
        self._thread = threading.Thread(target=self._run, name="call-socket", daemon=True)
        self._thread.start()

    def _take(self, frames: List[Frame]) -> None:
        for f in frames:
            if f.opcode == OP_TEXT:
                try:
                    o = json.loads(f.payload.decode())
                except ValueError:
                    o = {"type": "_unreadable", "raw": f.payload[:200].decode(errors="replace")}
                if isinstance(o, dict):
                    o["_at"] = round(time.monotonic() - self._t0, 2)
                    with self._lock:
                        self.events.append(o)
            elif f.opcode == OP_BINARY:
                self.binary += 1
            elif f.opcode == OP_PING:
                self._send(OP_PONG, f.payload)
            elif f.opcode == OP_CLOSE:
                reason = f.payload[2:].decode(errors="replace") if len(f.payload) > 2 else ""
                self.closed = reason or "closed"
                self._stop = True

    def _send(self, opcode: int, payload: bytes) -> None:
        try:
            self._sock.sendall(encode_frame(opcode, payload, os.urandom(4)))
        except OSError:
            pass

    def _run(self) -> None:
        while not self._stop:
            try:
                data = self._sock.recv(65536)
            except socket.timeout:
                continue
            except OSError:
                break
            if not data:
                self.closed = self.closed or "eof"
                break
            self._take(self._reader.feed(data))

    def now(self) -> float:
        """Seconds since this socket was opened: the clock every event's `_at` is on."""
        return time.monotonic() - self._t0

    def seen(self, type_: Optional[str] = None) -> List[Dict[str, Any]]:
        with self._lock:
            return [e for e in self.events if type_ is None or e.get("type") == type_]

    def wait(self, pred: Callable[[Dict[str, Any]], bool], timeout: float) -> Optional[Dict[str, Any]]:
        """The first frame `pred` accepts, among those already here or arriving within `timeout`."""
        deadline = time.monotonic() + timeout
        while True:
            for e in self.seen():
                if pred(e):
                    return e
            if time.monotonic() >= deadline or self.closed:
                return next((e for e in self.seen() if pred(e)), None)
            time.sleep(0.1)

    def close(self) -> None:
        self._stop = True
        self._send(OP_CLOSE, struct.pack(">H", 1000))
        try:
            self._sock.close()
        except OSError:
            pass


# ── the ring stream ─────────────────────────────────────────────────────────


def parse_sse(lines: List[str]) -> List[Tuple[str, Any]]:
    """`(event name, data)` for each event in `lines`. Comment lines (`:`) are keep-alives and are dropped."""
    out, name, data = [], "", []
    for line in lines + [""]:
        if line == "":
            if data:
                raw = "\n".join(data)
                try:
                    out.append((name or "message", json.loads(raw)))
                except ValueError:
                    out.append((name or "message", raw))
            name, data = "", []
        elif line.startswith(":"):
            continue
        elif line.startswith("event:"):
            name = line[6:].strip()
        elif line.startswith("data:"):
            data.append(line[5:].strip())
    return out


class RingStream:
    """`GET /v1/calls/events` held open. `events` is `{"event": name, "data": ..., "_at": seconds}` in order."""

    def __init__(self, base_url: str, token: str, timeout: float = 15.0) -> None:
        req = urllib.request.Request(f"{base_url.rstrip('/')}/v1/calls/events",
                                     headers={"Authorization": f"Bearer {token}", "Accept": "text/event-stream"})
        try:
            self._resp = urllib.request.urlopen(req, timeout=timeout)
        except Exception as e:  # noqa: BLE001 - the caller reports it as the scenario's failure
            raise WireError(f"GET /v1/calls/events did not open: {type(e).__name__}: {e}") from None
        self._lock = threading.Lock()
        self.events: List[Dict[str, Any]] = []
        self._t0 = time.monotonic()
        self._stop = False
        # A quiet stream is not a dead one: the node's keep-alive is every 15 s.
        try:
            self._resp.fp.raw._sock.settimeout(60.0)  # type: ignore[union-attr]
        except Exception:  # noqa: BLE001
            pass
        self._thread = threading.Thread(target=self._run, name="ring-stream", daemon=True)
        self._thread.start()

    def _run(self) -> None:
        block: List[str] = []
        try:
            for raw in self._resp:
                if self._stop:
                    return
                line = raw.decode(errors="replace").rstrip("\r\n")
                if line:
                    block.append(line)
                    continue
                for name, data in parse_sse(block):
                    with self._lock:
                        self.events.append({"event": name, "data": data, "_at": round(time.monotonic() - self._t0, 2)})
                block = []
        except Exception:  # noqa: BLE001 - a closed stream ends the reader; `events` is what arrived
            return

    def seen(self, name: Optional[str] = None) -> List[Dict[str, Any]]:
        with self._lock:
            return [e for e in self.events if name is None or e["event"] == name]

    def wait(self, name: str, pred: Callable[[Any], bool] = lambda _d: True, timeout: float = 30.0,
             after: int = 0) -> Optional[Dict[str, Any]]:
        """The first `name` event from index `after` on whose data `pred` accepts, within `timeout`."""
        deadline = time.monotonic() + timeout
        while True:
            with self._lock:
                got = next((e for e in self.events[after:] if e["event"] == name and pred(e["data"])), None)
            if got or time.monotonic() >= deadline:
                return got
            time.sleep(0.1)

    def mark(self) -> int:
        with self._lock:
            return len(self.events)

    def close(self) -> None:
        self._stop = True
        try:
            self._resp.close()
        except Exception:  # noqa: BLE001
            pass


# ── the tap: an app's call socket, with frames a scenario adds ───────────────


#: A request head longer than this is not read to its end: the connection is piped as it is.
MAX_HEAD = 64 * 1024


@dataclass
class TapState:
    """What a scenario armed, and what the tap did. One call socket at a time is what a device has."""

    queue: List[bytes] = field(default_factory=list)
    injected: List[Dict[str, Any]] = field(default_factory=list)
    sockets: int = 0
    lock: threading.Lock = field(default_factory=threading.Lock)

    def arm(self, frame: Dict[str, Any]) -> None:
        if not isinstance(frame, dict) or not isinstance(frame.get("type"), str):
            raise ValueError("an armed frame is a JSON object with a `type`")
        with self.lock:
            self.queue.append(json.dumps(frame).encode())

    def begin(self) -> Optional[Tuple[bytes, Dict[str, Any]]]:
        """The next armed frame, put on the record as it is taken: whoever reads the frame off the
        socket finds it in `injected`. `undo` takes it back when it could not be written."""
        with self.lock:
            if not self.queue:
                return None
            body = self.queue.pop(0)
            entry = json.loads(body)
            self.injected.append(entry)
            return body, entry

    def undo(self, body: bytes, entry: Dict[str, Any]) -> None:
        """Not written after all: off the record (that entry, not one equal to it) and armed again, first."""
        with self.lock:
            for i in range(len(self.injected) - 1, -1, -1):
                if self.injected[i] is entry:
                    del self.injected[i]
                    break
            self.queue.insert(0, body)


def is_call_socket(path: str) -> bool:
    """`/v1/chat/{room}/call/frames`, the one socket the tap adds frames to (not the share's)."""
    parts = path.split("?", 1)[0].strip("/").split("/")
    return len(parts) == 5 and parts[:2] == ["v1", "chat"] and parts[3:] == ["call", "frames"]


def is_call_upgrade(head: bytes) -> bool:
    """Whether a WHOLE request head (through its blank line) asks to upgrade to the call socket."""
    lines = head.split(b"\r\n\r\n", 1)[0].split(b"\r\n")
    request = lines[0].decode(errors="replace").split(" ")
    if len(request) < 2 or not is_call_socket(request[1]):
        return False
    for line in lines[1:]:
        name, _, value = line.partition(b":")
        if name.strip().lower() == b"upgrade" and b"websocket" in value.lower():
            return True
    return False


class FrameTap:
    """Listens on `listen`; every connection is piped to `upstream`. On the call socket, frames armed
    with `arm()` are written to the app between the node's own MESSAGES: never inside a frame, never
    between the fragments of a message, and never after the node's Close.

    Each socket's waiting belongs to one thread. Neither socket carries a timeout once the request
    is read: the tap waits for the node with `select`, so the thread that carries the app's bytes to
    the node writes to a socket nobody put a deadline on.

    Not handled: TLS (the tap speaks plain HTTP to a loopback node). With `permessage-deflate`
    negotiated an added frame goes uncompressed with RSV1 clear, which is a message the extension
    allows (RFC 7692, 6); the handshake is passed as sent and not edited."""

    def __init__(self, upstream: str, listen: int = 0, bind: str = "127.0.0.1") -> None:
        u = urlsplit(upstream)
        self._up = (u.hostname or "127.0.0.1", u.port or 80)
        self.state = TapState()
        self._srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        self._srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self._srv.bind((bind, listen))
        self._srv.listen(64)
        self.port = self._srv.getsockname()[1]
        self.url = f"http://{bind}:{self.port}"
        self._stop = False
        threading.Thread(target=self._accept, name="frame-tap", daemon=True).start()

    def arm(self, frame: Dict[str, Any]) -> None:
        self.state.arm(frame)

    def _accept(self) -> None:
        while not self._stop:
            try:
                client, _ = self._srv.accept()
            except OSError:
                return
            threading.Thread(target=self._serve, args=(client,), daemon=True).start()

    def _serve(self, client: socket.socket) -> None:
        try:
            node = socket.create_connection(self._up, timeout=15)
        except OSError:
            client.close()
            return
        # The whole request head before deciding what the connection is: a request line that
        # arrives alone says nothing yet about an upgrade.
        head = b""
        client.settimeout(15)
        try:
            while b"\r\n\r\n" not in head and len(head) <= MAX_HEAD:
                chunk = client.recv(65536)
                if not chunk:
                    break
                head += chunk
        except OSError:
            pass
        tapped = b"\r\n\r\n" in head and is_call_upgrade(head)
        client.settimeout(None)
        node.settimeout(None)
        try:
            node.sendall(head)
        except OSError:
            client.close(), node.close()
            return
        if tapped:
            with self.state.lock:
                self.state.sockets += 1
        up = threading.Thread(target=_pipe, args=(client, node), daemon=True)
        up.start()
        if tapped:
            self._down_tapped(node, client)
        else:
            _pipe(node, client)

    def _read(self, node: socket.socket) -> Optional[bytes]:
        """What the node sent, `b""` when it closed, None when it said nothing for a moment."""
        ready, _, _ = select.select([node], [], [], 0.2)
        return node.recv(65536) if ready else None

    def _inject(self, client: socket.socket) -> None:
        """Every armed frame, each recorded before its bytes are made and written."""
        while True:
            taken = self.state.begin()
            if taken is None:
                return
            body, entry = taken
            try:
                client.sendall(encode_frame(OP_TEXT, body))
            except OSError:
                self.state.undo(body, entry)
                raise

    def _down_tapped(self, node: socket.socket, client: socket.socket) -> None:
        """Node to app. The HTTP answer passes as it is; after it, whole frames only, each forwarded
        as the bytes that were read."""
        head = b""
        try:
            while b"\r\n\r\n" not in head:
                chunk = self._read(node)
                if chunk is None:
                    if self._stop:
                        return
                    continue
                if not chunk:
                    return
                head += chunk
            answer, _, rest = head.partition(b"\r\n\r\n")
            client.sendall(answer + b"\r\n\r\n")
            if b" 101 " not in answer.split(b"\r\n", 1)[0] + b" ":
                client.sendall(rest)
                _pipe(node, client)
                return
            reader = FrameReader()
            pending = reader.feed(rest)
            in_message = False  # a data message has begun and its final fragment has not come
            closed = False      # the node's Close has been forwarded
            while not self._stop:
                for f in pending:
                    client.sendall(f.raw)
                    if f.opcode == OP_CLOSE:
                        closed = True
                    elif f.opcode < 0x8:
                        # Text, binary or a continuation: the message is whole at the frame with FIN.
                        in_message = not f.fin
                if not in_message and not closed:
                    self._inject(client)
                data = self._read(node)
                if data is None:
                    pending = []
                    continue
                if not data:
                    return
                pending = reader.feed(data)
        except (OSError, ValueError):
            return
        finally:
            for s in (node, client):
                try:
                    s.close()
                except OSError:
                    pass

    def stop(self) -> None:
        self._stop = True
        try:
            self._srv.close()
        except OSError:
            pass


def _pipe(a: socket.socket, b: socket.socket) -> None:
    """`a` to `b` until `a` ends. It reads `a` and waits on nothing else, and sets no timeout."""
    try:
        while True:
            data = a.recv(65536)
            if not data:
                break
            b.sendall(data)
    except OSError:
        pass
    finally:
        for s in (a, b):
            try:
                s.shutdown(socket.SHUT_RDWR)
            except OSError:
                pass
