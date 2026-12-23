"""A second ciris-server beside the leg's node, seeded to CIRISServer's chat scenario.

    # stand a peer up next to a node the client already claimed, seed it, print the values
    python3 -m testing.gate.two_node up --binary node/ciris-server \\
        --node-url http://127.0.0.1:4243 --username qaadmin --password 'QaAdmin!2345' \\
        --work "$RUNNER_TEMP/peer" --values peer.json
    # tear it down — kill the process, delete its home — even after a failed run
    python3 -m testing.gate.two_node down --work "$RUNNER_TEMP/peer"

PORTED FROM CIRISServer `harness/mesh-repro/` (`scenarios/chat.sh`,
`chat_drive.py`, `node_boot.sh`), WITHOUT DOCKER. That harness runs every node in
a container on one compose bridge, which only the Linux leg can host: macOS
runners have no Docker, Windows runners run Windows containers, and neither the
Android emulator nor the iOS simulator can see a compose network. So the peer
here is a NATIVE PROCESS on the leg's host, from the same `ciris-server` binary
the leg already downloaded, and everything the server harness did in a
container's shell is done here in stdlib Python — which is the only thing all
three runner images share.

WHAT IS THE SAME AS THE SERVER HARNESS, and why each piece is kept:

  * `config set net.listen_addr` / `net.bootstrap_peers` OFFLINE, before the
    first boot (node_boot.sh). Both are boot-structural signed config rows; set
    over HTTP after boot they would not be read until a restart. There is no
    port flag, so this is also how the peer gets its own ports.
  * `identity create` then `claim --cohort-scope self` on the node's own
    console, with the one-time PIN read from `<home>/claim_pin` — the harness
    standing in for an operator at the console. The claim answers the owner
    session and the owner's fed-ID, so no password round-trip is needed.
  * `POST /v1/federation/announce` right after the claim. Setup-complete binds
    the owner at `cohort_scope: self`, which no peer may hold; without the
    announce neither node can place the other in a room's audience and every
    chat row is withheld (measured 2026-09-03 in the server harness: 15
    withheld, 0 delivered). Loopback-only, which is fine: the fixture runs on
    the host both nodes serve on.
  * `POST /v1/federation/peering` both ways with the operator's prefix set,
    handing over each node's `self-key-record` AND, on a server that serves it,
    its `self-transport-destination` (CIRISServer#808, 0.5.233): under the
    sealed transport (0.5.232) a link seals only to a transit pair the dialer
    holds, and with no canonical the peering request is the only way it gets
    there. A server without the route (404) is peered as before, with a note.
  * The owner key crosses by replication, waited for and RECORDED; the room is
    opened by both sides and the message is sent only once the room is keyed.
  * The owner→node BINDING is waited for too, and it is a different, later
    thing than the key. CIRISServer `FSD/TOPOLOGY.md` (chore/adopt-edge-v33)
    §2.5 defines the relation this fixture must realise before the room:
    `reachable(A, q) >= n` — "`POST /v1/contacts` on A for q reports
    `reachable_nodes >= n` (q's owner→node binding held on A at federation
    scope); the gate CIRISServer#699 needs" — and §3 rule 5 says it needs one
    of q's nodes `announced: true`, which the announce above is. A contact
    added while `reachable_nodes=0` keys a pair room whose bodies read
    `not_granted` for good (#699: reproduced 3/3, fixed-by-ordering 2/2); the
    2026-09-29 matrix logged exactly `reachable_nodes=0` on both sides, then
    `awaiting_peer` for the whole 150 s. So [add_contact] re-asks the POST —
    the route TOPOLOGY names as the predicate; no read route answers it —
    until the count is >= 1, bounded, and records what it waited on and for
    how long. The two direct peers also satisfy §2.3: scoped content (chat
    bodies) reaches DIRECTLY-ATTACHED peers only (CC 5.4.6), and the peer
    dials the leg's node.

WHAT IS DIFFERENT, and why:

  * No canonical. The server harness needs one as the dial target and as the
    non-member its `dark` stage interrogates; this fixture seeds state for a
    CLIENT to render, so the peer dials the leg's node directly.
  * No `test-anchor` routes. `test-blessed-self-record` / `test-admit-peer` are
    compiled only into the harness build (`#[cfg(feature = "test-anchor")]`);
    the released binary a leg downloads does not serve them. Peering uses the
    production `GET /v1/federation/self-key-record` instead, and a peer whose
    owner key never replicates is added by its NODE key — recorded as
    `contact_via: node`, never passed off as the person.
  * The leg's own node is claimed by the CLIENT (session_fixture drives the
    wizard). The fixture signs in to it with the same credentials
    (`POST /v1/auth/login`) rather than claiming it a second time.

REACHABILITY PER LEG. The fixture talks to both nodes from the leg's host; the
client under test talks only to ITS node, and never needs to reach the peer:

  * Linux / macOS / Windows desktop — the leg's node is the host's
    127.0.0.1:4243; the peer is 127.0.0.1:5243.
  * Android emulator — the client reaches the host's node through
    `adb reverse tcp:4243` (bringup.py). The emulator never dials the peer; if a
    flow ever needs it to, it is `adb reverse tcp:5243` (or 10.0.2.2:5243).
  * iOS simulator — the app embeds its own node on 4242/4243 of the loopback it
    SHARES with the host, so from here it is still 127.0.0.1:4243, and the peer
    on 5242/5243 does not collide with it.

The two NODES talk to each other on host loopback, which is what peering needs.

ISOLATION (the one-home rule). The peer gets its own `--home` under the work
directory, a unique `--key-id`, and ports 5242/5243. It never touches the
leg's node's home, a developer's ~/ciris, or 4242/4243/8080. `down` kills the
process by the pidfile it wrote and deletes the home, and `TwoNodeFixture` is a
context manager so the flow runner tears it down in a `finally`.

EDITION 2 (ciris-server 0.6). Which of the two seedings runs is decided by the
`edition` member of `GET /v1/federation/conformance` on BOTH nodes — 2 on 0.6,
absent on 0.5 — and never by a version string. Booting, the offline config and
the console claim are the same on both. What differs, each measured against a
0.6.0 node (server ce008520, 2026-12-05) and none of it changing the 0.5 path:

  * `self-key-record` is `{format: "edition2:key:record", key_id,
    statement_hex}`; the node key is its `key_id`. Key ids are
    `urn:ietf:params:oauth:ckt:sha-256:<b64url43>`.
  * NO `POST /v1/federation/peering`. The route still takes a 0.5
    `SignedKeyRecord` (400 "missing field `record`" for the edition-2 record)
    and the node serves none; `self-transport-destination` answers 204. The
    link is a dial: the peer's own (`net.bootstrap_peers`), or, with
    `--bootstrap none`, the dial hints a contact code carries. "Am I linked
    to this node now" is read from the LIST at `GET /v1/federation/peers`
    (the node's key among `peers[].key_id`): `GET /v1/federation/peers/{key}`
    answers allegiance facts about a key and says nothing about a link
    (CIRISServer, on ebed33ab). Waited for and noted, not assumed.
  * A contact is added BY CONTACT CODE, each way: `GET /v1/self/contact-code`
    on one node, `POST /v1/contacts {key_id: <code>}` on the other. The row is
    held under the PERSON (`kind: user`); a bare fed ID answers 404
    `contacts.unknown_fed_id` by design. There is no `reachable_nodes` to wait
    on and `GET /v1/contacts/requests` answers 503.
  * The pair room is FOUNDED AND INVITED, not derived. The PEER founds it
    (`POST /v1/chat {key_id}`), the leg's node holds the invitation at
    `GET /v1/self/invites` and accepts it; both are waited for until each
    lists the room with two members, BEFORE the message is sent (a reader
    seated after a message may never open its body). When the invitation does
    not leave without an `introduction` (`invitation_refused`,
    CIRISServer#921) the node's refusal is recorded in `notes` and the open is
    asked again with the invitee's own `GET /v1/self/device-rows` — the same
    hand-over the server's `harness/native` does. The peer founds because
    only the founder's side reads the room as a pair chat on this build, and
    the peer was the caller in the call check (call_video.py, retired).
  * The message must OPEN on the leg's node: a row whose `body` is null is
    not an arrival, and the fixture is unavailable naming the row's
    `unopened_reason`.

WHAT IT DOES NOT GUARANTEE. Cross-node chat delivery depends on the server's
replication plane; the fixture waits a bounded time for the message to cross and
REPORTS whether it did (`message_arrived`). A flow that names
`${MESSAGE_ATTESTATION_ID}` when it did not cross fails naming the reason — it is
not given a value that would make a local-only row look delivered.
"""

from __future__ import annotations

import argparse
import atexit
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Any, Callable, Dict, List, Optional, Tuple

from testing.gate.console import utf8_console

from testing.gate.node_env import node_env
from testing.gate.node_guard import NO_MESH, mesh_failure, mesh_verdict, port_held, wait_ports_free  # noqa: F401

#: The flow-level key a flow sets to ask for this fixture (`fixture: two_node`).
FIXTURE = "two_node"

#: The peer's transport port; its read API is the next port, by the node's own
#: convention (the leg's node is 4242 / 4243). NOT 4242/4243: the leg's node,
#: and on iOS the app's embedded node, hold those.
PEER_PORT = 5242

#: The leg's node, as the client under test sees it on every leg (module doc).
DEFAULT_NODE_URL = "http://127.0.0.1:4243"

#: What each node consents to replicate to the other — the server harness's
#: `PEER_PREFIXES`, verbatim. `self:delegates_to:` carries the owner-bindings,
#: without which neither side can resolve who speaks for whom beyond one hop.
PEER_PREFIXES = ["capacity:", "chat:", "self:delegates_to:", "trace:"]

#: The message the peer sends. Distinct per run so a stale row cannot pass.
DEFAULT_MESSAGE = "two-node fixture: hello from the peer"

HTTP_TIMEOUT = 30.0


class FixtureUnavailable(RuntimeError):
    """The fixture could not be stood up. Raised, never swallowed into a skip."""


# ── command building (pure; unit-tested) ────────────────────────────────────


class NeverSeated(FixtureUnavailable):
    """Both nodes took every step of the pair room and one of them still does
    not list it. SERVER FINDING, first measured on ciris-server 0.6.0 wheel
    ce008520 (5 of 16 seedings, 2026-12-05): the founder logs the widening, the
    invitee logs the proposal accepted and the binding opened, and the invitee
    never lists the room. Nothing a client can do heals it - not waiting, a
    message from the founder, a second accept (404 `membership.invite_not_found`),
    or the founder opening again (`already_member`).

    NOT RETRIED. A person who hits this has a dead chat, so the leg fails on
    the first occurrence, by this name. The peer's home and log are KEPT
    (`home.never-seated`, `peer.never-seated.log`): the server reads them."""


def resolve_binary(path: Path) -> Path:
    """The binary as given, or with `.exe` — Windows legs extract ciris-server.exe,
    every other leg has no suffix (the same rule the retired ciris-node action used)."""
    path = Path(path)
    if path.is_file():
        return path
    exe = path.with_name(path.name + ".exe")
    if exe.is_file():
        return exe
    raise FixtureUnavailable(f"no ciris-server at {path} (or {exe.name})")


def unique_key_id(prefix: str = "ciris-gate-peer") -> str:
    """A key id no other node on this host uses. The identity lands in
    `<home>/identity/` under this alias, so two runs never share one."""
    return f"{prefix}-{uuid.uuid4().hex[:8]}"


def transport_of(read_url: str) -> str:
    """`http://127.0.0.1:4243` -> `127.0.0.1:4242`: a node's transport is one port
    below its read API. `net.bootstrap_peers` parses a SocketAddr, so this must
    be an IP and a port — a hostname is skipped with a warning and dials nothing
    (the server harness's docker-compose.chat.yml header)."""
    m = re.match(r"^https?://([^/:]+):(\d+)/?$", read_url.strip())
    if not m:
        raise ValueError(f"not a node read-API url with an explicit port: {read_url!r}")
    host = "127.0.0.1" if m.group(1) == "localhost" else m.group(1)
    return f"{host}:{int(m.group(2)) - 1}"


@dataclass
class PeerSpec:
    """Everything that decides the peer's command lines."""

    binary: Path
    home: Path
    key_id: str
    port: int = PEER_PORT
    host: str = "127.0.0.1"
    bootstrap_peers: List[str] = field(default_factory=list)
    #: A name and a password for the owner, so an app can sign in on this node (two_apps.py). Blank: a console-only owner.
    owner_username: str = ""
    owner_password: str = field(default="", repr=False)

    @property
    def listen_addr(self) -> str:
        return f"{self.host}:{self.port}"

    @property
    def read_url(self) -> str:
        return f"http://{self.host}:{self.port + 1}"

    def _node(self) -> List[str]:
        return ["--home", str(self.home), "--key-id", self.key_id]

    def config_commands(self) -> List[List[str]]:
        """The offline `config set` calls, in order. The value is JSON (the CLI
        parses it), so the address is a quoted JSON string."""
        cmds = [[str(self.binary), "config", "set", "net.listen_addr",
                 json.dumps(self.listen_addr), *self._node()]]
        if self.bootstrap_peers:
            cmds.append([str(self.binary), "config", "set", "net.bootstrap_peers",
                         json.dumps(self.bootstrap_peers), *self._node(),
                         "--reason", "client gate two-node fixture"])
        return cmds

    def serve_command(self) -> List[str]:
        """`--bootstrap` IS the node's whole dial set (0.6 rev 5): the leg's node
        and nothing else, or `none`. Without it a node dials the baked public
        bootstrap hosts as well (measured 2026-12-05: `bootstrap=3`, connected to
        108.61.242.236:4242), and the fixture then announces a test owner at
        federation scope with that link up. A test node talks to test nodes."""
        return [str(self.binary), *self._node(), "--bootstrap", ",".join(self.bootstrap_peers) or "none"]

    def identity_command(self) -> List[str]:
        # NO --label: `claim` re-opens the signer under the conventional alias
        # (`<key-id>-user`), so a label would mint a keyset the claim cannot find.
        return [str(self.binary), "identity", "create", "--backend", "software", *self._node()]

    def claim_command(self, node_code: str, claim_pin: str) -> List[str]:
        return [str(self.binary), "claim", "--backend", "software", *self._node(),
                "--node-code", node_code, "--claim-pin", claim_pin,
                "--cohort-scope", "self", "--target-url", self.read_url,
                *(["--owner-username", self.owner_username, "--owner-password", self.owner_password]
                  if self.owner_username else [])]


def parse_claim_output(text: str) -> Tuple[str, str]:
    """(access_token, owner fed-ID) from `ciris-server claim`'s stdout, which is
    log lines followed by one JSON object. Raises if either is missing."""
    start = text.find("\n{")
    blob = text[start + 1:] if start >= 0 else (text if text.lstrip().startswith("{") else "")
    try:
        body = json.loads(blob.strip()) if blob.strip() else {}
    except ValueError:
        body = {}
    token, owner = body.get("access_token") or "", body.get("identity_key_id") or ""
    if not token or not owner:
        raise FixtureUnavailable(f"claim did not yield a session: {text.strip()[-300:]!r}")
    return token, owner


# ── HTTP ────────────────────────────────────────────────────────────────────


def http(method: str, url: str, token: Optional[str] = None, body: Any = None,
         timeout: float = HTTP_TIMEOUT) -> Tuple[int, Any]:
    """One call -> (status, parsed-or-raw body). Never raises on an HTTP status:
    a refusal is data here. A transport failure is status 0."""
    data, headers = None, {}
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw, status = resp.read().decode(), resp.status
    except urllib.error.HTTPError as e:
        raw, status = e.read().decode(errors="replace"), e.code
    except Exception as e:  # noqa: BLE001 — transport failure is an outcome
        return 0, {"transport_error": f"{type(e).__name__}: {e}"}
    try:
        return status, json.loads(raw)
    except ValueError:
        return status, raw


def _ok(status: int) -> bool:
    return 200 <= status < 300


def wait_healthy(read_url: str, timeout: float, proc: Optional[subprocess.Popen] = None,
                 log: Optional[Path] = None) -> None:
    """`/health` on the read API answers only once the node serves (CIRISServer#548)."""
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        # A DEAD PROCESS IS NOT A SLOW ONE (node_fixture.py).
        if proc is not None and proc.poll() is not None:
            raise FixtureUnavailable(f"the peer exited with {proc.returncode} before serving; see {log}")
        status, _ = http("GET", f"{read_url}/health", timeout=3)
        if status == 200:
            return
        time.sleep(1.0)
    raise FixtureUnavailable(f"the peer never served {read_url}/health within {timeout:.0f}s; see {log}")


# ── the peer process ────────────────────────────────────────────────────────


@dataclass
class Party:
    """One node as the seeding sees it: where it answers and who owns it."""

    name: str
    url: str
    token: str
    owner_key_id: str = ""
    node_key_id: str = ""
    record: Any = None
    announce: Dict[str, Any] = field(default_factory=dict)


class PeerNode:
    """The second node: configured offline, booted, claimed, announced."""

    def __init__(self, spec: PeerSpec, work: Path) -> None:
        self.spec = spec
        self.work = Path(work)
        self.log = self.work / "peer.log"
        self.pidfile = self.work / "peer.pid"
        self.proc: Optional[subprocess.Popen] = None
        self._log_handle = None

    def _run(self, cmd: List[str], what: str, timeout: float = 120.0) -> str:
        # The node's environment, for the console calls too: `identity create`
        # and `claim` sign the owner's key and binding in their own process.
        got = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout, env=node_env())
        said = ["***" if self.spec.owner_password and a == self.spec.owner_password else a for a in cmd]
        with self.log.open("a", encoding="utf-8") as fh:
            fh.write(f"\n$ {' '.join(said)}\n{got.stdout}\n{got.stderr}\n")
        if got.returncode:
            raise FixtureUnavailable(f"{what} exited {got.returncode}: {got.stderr.strip()[-300:]}")
        return got.stdout

    def start(self, timeout: float = 120.0) -> None:
        self.work.mkdir(parents=True, exist_ok=True)
        self.spec.home.mkdir(parents=True, exist_ok=True)
        status, _ = http("GET", f"{self.spec.read_url}/health", timeout=2)
        if status:
            raise FixtureUnavailable(
                f"something already answers on {self.spec.read_url} — refusing to start a "
                f"second node on its ports")
        # The read API was checked above; the transport port is the one a dying
        # node holds longest, and a node that cannot bind it boots without a mesh.
        # (testing/gate/node_guard.py). The read port too: /health refused is not "free".
        busy = wait_ports_free(self.spec.host, [self.spec.port, self.spec.port + 1], 30.0,
                               held=port_held, clock=time.monotonic, sleep=time.sleep)
        if busy:
            raise FixtureUnavailable(
                f"something still listens on the peer's port(s) {busy} on {self.spec.host} "
                f"after 30s - a node started now would run without a mesh")
        for cmd in self.spec.config_commands():
            self._run(cmd, f"config set {cmd[3]}")
        self._log_handle = self.log.open("ab")
        kwargs: Dict[str, Any] = {}
        if os.name == "nt":
            kwargs["creationflags"] = subprocess.CREATE_NEW_PROCESS_GROUP  # type: ignore[attr-defined]
        else:
            kwargs["start_new_session"] = True
        self.proc = subprocess.Popen(self.spec.serve_command(), stdout=self._log_handle,
                                     stderr=subprocess.STDOUT, env=node_env(), **kwargs)
        self.pidfile.write_text(f"{self.proc.pid}\n{self.spec.home}\n", encoding="utf-8")
        wait_healthy(self.spec.read_url, timeout, self.proc, self.log)
        # Healthy is not meshed: the mesh starts (or fails) before the read API binds.
        # The node's own answer where it gives one (`/health` `mesh`), its log line where it does not.
        said = mesh_verdict(http("GET", f"{self.spec.read_url}/health", timeout=5)[1],
                            self.log.read_text(encoding="utf-8", errors="replace"))
        if said:
            raise FixtureUnavailable(f"the peer started without a mesh and can never seat a room; "
                                     f"its log ({self.log}) says: {said[-300:]}")

    def claim(self, pin_timeout: float = 90.0) -> Party:
        """The console claim, as the server harness does it on each container."""
        pin_file = self.spec.home / "claim_pin"
        deadline = time.monotonic() + pin_timeout
        while not pin_file.is_file() and time.monotonic() < deadline:
            time.sleep(1.0)
        if not pin_file.is_file():
            raise FixtureUnavailable(f"no claim PIN at {pin_file} — the peer never armed first-run setup")
        pin = pin_file.read_text(encoding="utf-8").strip()
        status, body = http("GET", f"{self.spec.read_url}/v1/federation/node-code")
        code = body.get("code") if isinstance(body, dict) else None
        if not code:
            raise FixtureUnavailable(f"GET /v1/federation/node-code on the peer answered {status}: {body!r}")
        self._run(self.spec.identity_command(), "identity create")
        token, owner = parse_claim_output(self._run(self.spec.claim_command(code, pin), "claim"))
        return Party("peer", self.spec.read_url, token, owner_key_id=owner)

    def stop(self, keep_home: bool = False) -> None:
        if self.proc is not None:
            _terminate(self.proc.pid, self.proc)
            self.proc = None
        if self._log_handle is not None:
            self._log_handle.close()
            self._log_handle = None
        self.pidfile.unlink(missing_ok=True)
        if not keep_home:
            shutil.rmtree(self.spec.home, ignore_errors=True)


def _terminate(pid: int, proc: Optional[subprocess.Popen] = None, grace: float = 10.0) -> None:
    """TERM, wait, KILL. By pid so `down` can do it from another process."""
    try:
        if os.name == "nt":
            subprocess.run(["taskkill", "/PID", str(pid), "/T", "/F"], capture_output=True)
        else:
            os.kill(pid, signal.SIGTERM)
    except (ProcessLookupError, PermissionError, OSError):
        return
    deadline = time.monotonic() + grace
    while time.monotonic() < deadline:
        if proc is not None:
            if proc.poll() is not None:
                return
        elif not _alive(pid):
            return
        time.sleep(0.3)
    try:
        if os.name != "nt":
            os.kill(pid, signal.SIGKILL)
        if proc is not None:
            proc.wait(timeout=5)
    except (ProcessLookupError, OSError, subprocess.TimeoutExpired):
        pass


def _alive(pid: int) -> bool:
    if os.name == "nt":
        got = subprocess.run(["tasklist", "/FI", f"PID eq {pid}"], capture_output=True, text=True)
        return str(pid) in got.stdout
    try:
        os.kill(pid, 0)
    except (ProcessLookupError, PermissionError):
        return False
    try:  # a zombie of ours still answers kill(0); reap it
        done, _ = os.waitpid(pid, os.WNOHANG)
        return done == 0
    except ChildProcessError:
        return True


def down(work: Path) -> str:
    """Kill the peer a previous `up` left, by its pidfile, and delete its home."""
    pidfile = Path(work) / "peer.pid"
    if not pidfile.is_file():
        return "no peer pidfile — nothing running from this work dir"
    lines = pidfile.read_text(encoding="utf-8").splitlines()
    pid, home = int(lines[0]), (Path(lines[1]) if len(lines) > 1 else None)
    _terminate(pid)
    pidfile.unlink(missing_ok=True)
    if home is not None:
        shutil.rmtree(home, ignore_errors=True)
    return f"stopped pid {pid}, removed {home}"


# ── seeding: the chat scenario, over HTTP ───────────────────────────────────


@dataclass
class FixtureValues:
    """What the seeding produced, for flows to name as `${NAME}`.

    Empty strings mean "not produced"; `notes` says why, and the substitution
    quotes it when a flow names a value that is empty."""

    peer_url: str = ""
    peer_node_key_id: str = ""
    peer_owner_key_id: str = ""
    #: The key the leg's node holds the contact under — the person when their
    #: key crossed, else the peer node (`contact_via`). The row tags are built
    #: from THIS (`contacts_row_<key>`, `btn_receipt_<key>`).
    peer_key_id: str = ""
    #: `owner` / `code` / `node` on 0.5; always `code` on edition 2, where the
    #: code resolves to the person.
    contact_via: str = ""
    peer_contact_code: str = ""
    local_owner_key_id: str = ""
    local_node_key_id: str = ""
    room_id: str = ""
    message_text: str = ""
    message_attestation_id: str = ""
    message_arrived: bool = False
    #: The key the PEER's node holds the leg's owner under (the reverse contact),
    #: for a second client on the peer (the retired call check, call_video.py).
    local_key_on_peer: str = ""
    notes: List[str] = field(default_factory=list)

    def as_vars(self) -> Dict[str, str]:
        """`${NAME}` -> value. Only non-empty values: an absent key is what lets
        the substitution say WHY a value is missing instead of typing ''."""
        out = {
            "PEER_URL": self.peer_url,
            "PEER_KEY_ID": self.peer_key_id,
            "PEER_NODE_KEY_ID": self.peer_node_key_id,
            "PEER_OWNER_KEY_ID": self.peer_owner_key_id,
            "PEER_CONTACT_CODE": self.peer_contact_code,
            "LOCAL_OWNER_KEY_ID": self.local_owner_key_id,
            "LOCAL_NODE_KEY_ID": self.local_node_key_id,
            "ROOM_ID": self.room_id,
            "MESSAGE_TEXT": self.message_text if self.message_arrived else "",
            "MESSAGE_ATTESTATION_ID": self.message_attestation_id if self.message_arrived else "",
        }
        return {k: v for k, v in out.items() if v}


Log = Callable[[str], None]


def _say(msg: str) -> None:
    print(f"  [two-node] {msg}", flush=True)


def login(url: str, username: str, password: str) -> str:
    status, body = http("POST", f"{url}/v1/auth/login", body={"username": username, "password": password})
    token = body.get("access_token") if isinstance(body, dict) else None
    if not token:
        raise FixtureUnavailable(f"POST {url}/v1/auth/login answered {status}: {str(body)[:200]}")
    return token


def announce(party: Party, log: Log = _say) -> None:
    status, body = http("POST", f"{party.url}/v1/federation/announce", party.token, {})
    party.announce = {"status": status, **(body if isinstance(body, dict) else {"detail": str(body)[:200]})}
    roles = [f"{r.get('role')}:{r.get('key_id')}" for r in party.announce.get("bundle") or []]
    log(f"announce {party.name}: {status} discoverable={party.announce.get('federation_discoverable')} "
        f"bundle={roles}")


#: The `format` an edition-2 node's self-key-record names (0.6).
EDITION2_RECORD = "edition2:key:record"


def record_key_id(rec: Any) -> str:
    """The node key a self-key-record names, in either shape, or "" when it is
    neither. 0.5: `{record: {key_id, …}, …}` (a SignedKeyRecord). Edition 2:
    `{format: "edition2:key:record", key_id, statement_hex}` — the statement is
    the signed thing, so a record without it is not one."""
    if not isinstance(rec, dict):
        return ""
    inner = rec.get("record")
    if isinstance(inner, dict):
        return str(inner.get("key_id") or "")
    if rec.get("format") == EDITION2_RECORD and rec.get("statement_hex"):
        return str(rec.get("key_id") or "")
    return ""


def self_record(party: Party) -> None:
    status, rec = http("GET", f"{party.url}/v1/federation/self-key-record")
    key = record_key_id(rec) if _ok(status) else ""
    if not key:
        raise FixtureUnavailable(f"{party.name}: GET /v1/federation/self-key-record answered {status}: {str(rec)[:200]}")
    party.record, party.node_key_id = rec, key


def parse_edition(name: str, status: int, body: Any) -> int:
    """The wire edition a node's `GET /v1/federation/conformance` declares: its
    `edition` member (2 on ciris-server 0.6), or 0 when the member is absent,
    which is every 0.5.x node. Read from this member and nowhere else — never
    from a version string. An answer that cannot be read is a named
    unavailable, not a guess at 0.5."""
    if status == 404:
        return 0  # a node older than the conformance route declares no edition
    if status != 200 or not isinstance(body, dict):
        raise FixtureUnavailable(f"{name}: GET /v1/federation/conformance answered {status}: "
                                 f"{str(body)[:200]} - its edition cannot be read")
    ed = body.get("edition")
    if ed is None:
        return 0
    if isinstance(ed, bool) or not isinstance(ed, int):
        raise FixtureUnavailable(f"{name}: GET /v1/federation/conformance names edition {ed!r}, not a number")
    return ed


def edition_of(party: Party) -> int:
    status, body = http("GET", f"{party.url}/v1/federation/conformance", party.token)
    return parse_edition(party.name, status, body)


def common_edition(local: Party, remote: Party) -> int:
    """The one edition both nodes declare. Two editions do not share a wire, and
    an edition this fixture has no seeding for is said, not walked as 0.5."""
    here, there = edition_of(local), edition_of(remote)
    if here != there:
        raise FixtureUnavailable(
            f"the two nodes declare different editions (local {here or 'none (0.5)'}, peer "
            f"{there or 'none (0.5)'}): an edition-2 node and a 0.5 node cannot be seeded into one room")
    if here not in (0, 2):
        raise FixtureUnavailable(f"both nodes declare edition {here}; this fixture seeds 0.5 (no edition) "
                                 f"and edition 2 only")
    return here


def owner_of(party: Party) -> None:
    """The owner's fed-ID for a node the CLIENT claimed (the fixture's own claim
    already knows it): the announce bundle's `owner_key` row, else a console
    ROOT's `root:<fed-ID>` username from `/v1/auth/me`."""
    if party.owner_key_id:
        return
    # The announce names the bundle a peer walks: owner_key, node_key,
    # owner_binding. It is the node's own statement of who owns it.
    for row in party.announce.get("bundle") or []:
        if row.get("role") == "owner_key" and row.get("key_id"):
            party.owner_key_id = row["key_id"]
            return
    _, me = http("GET", f"{party.url}/v1/auth/me", party.token)
    # A console-claimed ROOT is `root:<fed-ID>` (wa id `wa-root-<fed-ID>`).
    name = str(me.get("username") or "") if isinstance(me, dict) else ""
    if name.startswith("root:"):
        party.owner_key_id = name.removeprefix("root:")


#: CIRISServer#808: the route a node serves its own signed transport row on.
TRANSPORT_ROUTE = "/v1/federation/self-transport-destination"


def transport_destination(party: Party, route_wait: float = 30.0) -> Optional[Any]:
    """`party`'s signed `transport_destination` row WITH its transit pair, as
    `GET /v1/federation/self-transport-destination` serves it (unauthenticated,
    like self-key-record; CIRISServer#808, ciris-server 0.5.233).

    Under the sealed transport (0.5.232, CC 5.3.3.5 E1) a node seals a link only
    to a pair it holds for the dialed node, and peering carried only the key
    record — so two directly peered nodes, with no canonical to relay the row,
    exchanged nothing (`link_seal_refused_no_pair`). The row is handed over in
    the peering request instead.

    204 = edge has not published the row yet (seconds after boot): re-asked,
    bounded by `route_wait`. 404 = a server older than the route: None, and the
    caller peers as before. Anything else is a named refusal."""
    url = f"{party.url}{TRANSPORT_ROUTE}"
    started = time.monotonic()
    while True:
        status, body = http("GET", url)
        if status == 200 and body:
            return body
        if status == 404:
            return None
        if status != 204:
            raise FixtureUnavailable(f"{party.name}: GET {TRANSPORT_ROUTE} answered {status}: {str(body)[:200]}")
        if time.monotonic() - started >= route_wait:
            raise FixtureUnavailable(
                f"{party.name}: GET {TRANSPORT_ROUTE} still answered 204 after {route_wait:.0f}s - its "
                f"signed route row with the transit pair was never published, so no peer can seal a "
                f"link to it (CIRISServer#808)")
        time.sleep(2.0)


def _predates_808(party: Party) -> bool:
    """Is `party` a server older than CIRISServer#808 — one with no
    self-transport-destination route at all (404)?"""
    status, _ = http("GET", f"{party.url}{TRANSPORT_ROUTE}")
    return status == 404


def peer(a: Party, b: Party, log: Log = _say, notes: Optional[List[str]] = None,
         route_wait: float = 30.0) -> None:
    """`a` consents to replicate to `b`, handing over `b`'s key record and — on
    a server that serves it (CIRISServer#808) — `b`'s signed transport row, so
    `a` can seal a link to `b` with no canonical. The answer's
    `peer_transit_route` must be `admitted` when a row was sent; `absent` or
    `refused: …` is a named failure, never a fixture that silently exchanges
    nothing."""
    row = transport_destination(b, route_wait)
    req: Dict[str, Any] = {"peer_key_id": b.node_key_id, "peer_key_record": b.record,
                           "attestation_prefixes": PEER_PREFIXES}
    if row is not None:
        req["peer_transport_destination"] = row
    status, body = http("POST", f"{a.url}/v1/federation/peering", a.token, req)
    if not _ok(status) or not isinstance(body, dict):
        raise FixtureUnavailable(f"peering {a.name}->{b.name} answered {status}: {str(body)[:300]}")
    route = body.get("peer_transit_route")
    if row is not None and "peer_transit_route" not in body and _predates_808(a):
        # The PEER serves its row but THIS node is older than #808 and ignored
        # the field: the iOS leg's embedded node is the Agent's pin (0.5.232)
        # while the run's peer is 0.5.233 (gate run 39774629469, 3 flows
        # cannot-start since the 0.5.233 pin). The same degraded peering as an
        # older PEER, said the same way — not a failure of the client.
        row = None
        msg = (f"peering {a.name}->{b.name}: {a.name} is older than CIRISServer#808 (0.5.233; no "
               f"{TRANSPORT_ROUTE}) and ignored {b.name}'s transport row. On 0.5.232 two directly "
               f"peered nodes cannot seal a link (link_seal_refused_no_pair), so nothing will cross")
        if notes is not None:
            notes.append(msg)
        log(msg)
    elif row is None:
        msg = (f"peering {a.name}->{b.name} without {b.name}'s transport row: {b.name} serves no "
               f"{TRANSPORT_ROUTE} (a server older than CIRISServer#808, 0.5.233). On 0.5.232 two "
               f"directly peered nodes cannot seal a link (link_seal_refused_no_pair), so nothing "
               f"will cross")
        if notes is not None:
            notes.append(msg)
        log(msg)
    elif route != "admitted":
        raise FixtureUnavailable(
            f"peering {a.name}->{b.name}: the node did not admit {b.name}'s transport row "
            f"(peer_transit_route={route!r}); without it no link to {b.name} can be sealed "
            f"(CIRISServer#808)")
    log(f"peering {a.name}->{b.name}: fresh={body.get('freshly_emitted')} transit_route={route}")


def knows(host: Party, key_id: str) -> bool:
    status, _ = http("GET", f"{host.url}/v1/federation/peers/{key_id}", host.token)
    return status == 200


def _reachable(body: Any) -> int:
    try:
        return int((body or {}).get("reachable_nodes") or 0)
    except (TypeError, ValueError, AttributeError):
        return 0


def holds_contact(host: Party, key_id: str) -> bool:
    """Is `key_id` a row in `host`'s GET /v1/contacts — the list `POST /v1/chat`
    checks before it answers 403 `chat.not_a_contact`."""
    status, body = http("GET", f"{host.url}/v1/contacts", host.token)
    rows = body.get("contacts") if _ok(status) and isinstance(body, dict) else None
    return any(isinstance(r, dict) and r.get("key_id") == key_id for r in rows or [])


def await_landed(host: Party, guest: Party, key: str, body: Dict[str, Any], via: str,
                 land_wait: float, notes: List[str], log: Log = _say) -> Optional[Tuple[int, Any]]:
    """A 202 from `POST /v1/contacts` is NOT an added contact. On ciris-server
    0.5.232 a contact code whose key body this node does not hold yet answers 202
    `contacts.awaiting_key_body` with `converges_on_its_own: true`: the body is
    pulled from the mesh and the server's own pending pass (every 10 s) completes
    the contact when it arrives — CIRISServer src/contacts_chat.rs
    `add_contact_for_owner` (the 202) and `pending_contacts::pass`. Until then
    `POST /v1/chat` answers 403 `chat.not_a_contact`, which is what the 0.5.230
    release gate hit on every node-only leg.

    So: poll GET /v1/contacts for the row every 5 s, re-asking the (idempotent)
    POST once it is there, for up to `land_wait`. Returns that POST's (status,
    body), or None — with the reason named in `notes` — if it never landed."""
    pending = str(body.get("key_id") or key)
    reason = str(body.get("reason_id") or "202")
    started, looks = time.monotonic(), 0
    while time.monotonic() - started < land_wait:
        time.sleep(5.0)
        looks += 1
        if holds_contact(host, pending):
            notes.append(f"contact {host.name}->{guest.name} via {via} answered 202 {reason}; it "
                         f"landed after {time.monotonic() - started:.0f}s ({pending} in GET "
                         f"/v1/contacts, looked {looks}x)")
            log(notes[-1])
            # Re-ask once it is held: the add now answers as a held contact,
            # with the `reachable_nodes` the binding wait reads.
            status, again = http("POST", f"{host.url}/v1/contacts", host.token, {"key_id": key})
            return status, {**(again if isinstance(again, dict) else {}), "key_id": pending}
    notes.append(f"contact {host.name}->{guest.name} via {via} answered 202 {reason} and never "
                 f"landed in {land_wait:.0f}s ({pending} not in GET /v1/contacts, looked {looks}x) "
                 f"- a room with it would answer 403 chat.not_a_contact")
    log(notes[-1])
    return None


def add_contact(host: Party, guest: Party, wait: float, notes: List[str],
                code: str = "", log: Log = _say, reachable_wait: float = 120.0,
                land_wait: float = 60.0) -> Tuple[str, str]:
    """(key the contact is held under, how). The person if their key crossed;
    their contact code if the node serves one; else their NODE, said so.

    Then the BINDING: the add answers `reachable_nodes`, and 0 means the
    guest's owner→node binding is not yet held on `host` at federation scope
    (module doc, TOPOLOGY §2.5). The POST is idempotent (a standing grant is
    `freshly_emitted: false`), so it is re-asked every 5 s for up to
    `reachable_wait` until the count is >= 1; what was waited on, and for how
    long, goes in `notes`. Unreachable is still not a refusal: the contact
    stands, and the note says the room may key without a grant (#699).

    A 202 that is NOT yet a row in GET /v1/contacts (0.5.232's
    `contacts.awaiting_key_body` for a contact code) is waited for, bounded by
    `land_wait` ([await_landed]); one that never lands is named in `notes` and
    the next way in is tried, so the key handed back is always one the node
    holds as a contact — never one `POST /v1/chat` answers 403 for."""
    deadline = time.monotonic() + wait
    while guest.owner_key_id and not knows(host, guest.owner_key_id) and time.monotonic() < deadline:
        time.sleep(5.0)
    tries: List[Tuple[str, str]] = []
    if guest.owner_key_id:
        tries.append((guest.owner_key_id, "owner"))
    if code:
        tries.append((code, "code"))
    tries.append((guest.node_key_id, "node"))
    for key, via in tries:
        status, body = http("POST", f"{host.url}/v1/contacts", host.token, {"key_id": key})
        if status == 202 and isinstance(body, dict) and not holds_contact(host, str(body.get("key_id") or key)):
            # Accepted, not added (0.5.232: `contacts.awaiting_key_body`).
            landed = await_landed(host, guest, key, body, via, land_wait, notes, log)
            if landed is None:
                continue
            status, body = landed
        if _ok(status) and isinstance(body, dict):
            log(f"contact {host.name}->{guest.name} via {via}: {status} key={body.get('key_id')} "
                f"reachable_nodes={body.get('reachable_nodes')} prefixes={body.get('consent_prefixes')}")
            held = str(body.get("key_id") or key)
            reachable = _reachable(body)
            if reachable == 0 and reachable_wait > 0:
                started, asks = time.monotonic(), 1
                while reachable == 0 and time.monotonic() - started < reachable_wait:
                    time.sleep(5.0)
                    again, body = http("POST", f"{host.url}/v1/contacts", host.token, {"key_id": key})
                    asks += 1
                    reachable = _reachable(body) if _ok(again) and isinstance(body, dict) else 0
                waited = time.monotonic() - started
                if reachable >= 1:
                    notes.append(
                        f"waited {waited:.0f}s (POST /v1/contacts asked {asks}x) for {guest.name}'s "
                        f"owner\u2192node binding to be held on {host.name}: reachable_nodes={reachable} "
                        f"(FSD/TOPOLOGY.md \u00a72.5 `reachable`; a room opened before it keys with "
                        f"bodies `not_granted`, CIRISServer#699)")
                else:
                    notes.append(
                        f"{guest.name} is still reachable_nodes=0 on {host.name} after {waited:.0f}s "
                        f"({asks} asks) \u2014 their owner\u2192node binding never crossed; the pair room "
                        f"opened next may key with bodies `not_granted` (CIRISServer#699)")
                log(notes[-1])
            return held, via
        reason = body.get("reason_id") if isinstance(body, dict) else body
        notes.append(f"contact {host.name}->{guest.name} via {via} refused: {status} {str(reason)[:120]}")
        log(notes[-1])
    raise FixtureUnavailable(f"{host.name} could not add {guest.name} as a contact: {notes[-3:]}")


def room_state(party: Party, cid: str) -> Dict[str, Any]:
    status, body = http("GET", f"{party.url}/v1/chat/{cid}/messages", party.token)
    if not isinstance(body, dict):
        return {"status": status, "ready": False, "messages": []}
    msgs = body.get("messages") or []
    ready = body.get("ready")
    if ready is None and status == 200:
        ready = not any(m.get("kind") == "system" for m in msgs)
    notes = [m.get("message_id") for m in msgs if m.get("kind") == "system"]
    return {"status": status, "ready": bool(ready), "messages": msgs,
            "state": notes[0] if notes else None, "reason_id": body.get("reason_id")}


def open_room(party: Party, with_key: str) -> str:
    status, body = http("POST", f"{party.url}/v1/chat", party.token, {"key_id": with_key})
    cid = body.get("community_id") if isinstance(body, dict) else None
    if not cid:
        raise FixtureUnavailable(f"POST /v1/chat on {party.name} answered {status}: {str(body)[:200]}")
    return cid


# ── seeding on edition 2 (ciris-server 0.6; module doc "EDITION 2") ─────────


def _refusal(status: int, body: Any, limit: int = 400) -> str:
    """A node's answer, for a failure: status, reason_id when it names one, and the text."""
    if isinstance(body, dict):
        reason = body.get("reason_id")
        text = body.get("error") or body.get("message") or json.dumps(body)
        return f"{status}{f' {reason}' if reason else ''}: {str(text)[:limit]}"
    return f"{status}: {str(body)[:limit]}"


def lists_peer(host: Party, node_key_id: str) -> Optional[bool]:
    """Is `node_key_id` in the LIST at `GET /v1/federation/peers` on `host`? That
    list is where a node says who it is linked to; the by-key route answers
    allegiance facts about a key and is not a link test. None when the list
    could not be read (no 200, or no `peers` list in the answer)."""
    status, body = http("GET", f"{host.url}/v1/federation/peers", host.token)
    peers = body.get("peers") if isinstance(body, dict) else None
    if status != 200 or not isinstance(peers, list):
        return None
    return any(isinstance(p, dict) and p.get("key_id") == node_key_id for p in peers)


def await_linked(a: Party, b: Party, wait: float, notes: List[str], log: Log = _say) -> bool:
    """Does `a` list `b`'s node key at `GET /v1/federation/peers`? On edition 2
    nothing is handed over by `POST /v1/federation/peering`; a link comes from
    a dial. Waited for, bounded, and NOTED when the key never shows. Before the
    contact codes are exchanged that is the expected state of a node started
    with `--bootstrap none` (the code carries the dial hints), so this is a
    diagnosis for what follows, not a refusal."""
    started = time.monotonic()
    while True:
        listed = lists_peer(a, b.node_key_id)
        if listed:
            log(f"link {a.name}->{b.name}: {a.name} lists {b.name}'s node key at GET "
                f"/v1/federation/peers after {time.monotonic() - started:.0f}s")
            return True
        if time.monotonic() - started >= wait:
            how = ("the list could not be read" if listed is None else
                   f"{a.name} does not list {b.name}'s node key {b.node_key_id}")
            notes.append(f"before the contact codes: {how} at GET /v1/federation/peers after "
                         f"{wait:.0f}s - no link between the two nodes yet (expected with "
                         f"--bootstrap none, where the contact code carries the dial hints)")
            log(notes[-1])
            return False
        time.sleep(2.0)


def note_linked_after_codes(a: Party, b: Party, notes: List[str], log: Log = _say) -> None:
    """After the codes and the seating, for a pair that was not linked before
    them: say whether the list holds the other node's key now."""
    listed = lists_peer(a, b.node_key_id)
    notes.append(f"after the contact codes and the seating: {a.name} "
                 + ("lists" if listed else "could not read the list for" if listed is None else "STILL does not list")
                 + f" {b.name}'s node key at GET /v1/federation/peers")
    log(notes[-1])


def contact_code_of(body: Any) -> str:
    """The code in a `GET /v1/self/contact-code` answer ("" when there is none)."""
    if not isinstance(body, dict):
        return ""
    return str(body.get("code") or body.get("contact_code") or "")


def code_reaches(body: Any) -> bool:
    """Does an edition-2 contact-code answer include a device to reach the
    person on (`included_nodes`)? A code that includes none is refused by the
    node it is pasted into (400 `contacts.code_names_no_node`)."""
    return bool(isinstance(body, dict) and body.get("included_nodes"))


def contact_code(party: Party, wait: float = 60.0) -> str:
    """`party`'s own contact code, once it includes a device. On edition 2 the
    code is the ONLY way in to a contact, so a node that serves none - or one
    whose code reaches no device after `wait` (its announce has not landed, or
    it runs without a mesh) - is a named unavailable carrying its answer."""
    started = time.monotonic()
    while True:
        status, body = http("GET", f"{party.url}/v1/self/contact-code", party.token)
        code = contact_code_of(body) if _ok(status) else ""
        if code and code_reaches(body):
            return code
        if not _ok(status):
            raise FixtureUnavailable(f"{party.name}: GET /v1/self/contact-code answered {_refusal(status, body)} - "
                                     f"on edition 2 a contact is added by contact code and by nothing else")
        if time.monotonic() - started >= wait:
            seen = {k: body.get(k) for k in ("available_nodes", "nodes_without_transport",
                                             "reachable_without_directory")} if isinstance(body, dict) else body
            raise FixtureUnavailable(
                f"{party.name}: GET /v1/self/contact-code includes no device after {wait:.0f}s "
                f"({'a code' if code else 'no code'}; {json.dumps(seen)[:300]}) - a contact added with it "
                f"answers 400 contacts.code_names_no_node. Its node has no announced device with a "
                f"transport: check its log for a mesh that did not start")
        time.sleep(3.0)


def add_contact_by_code(host: Party, guest: Party, code: str, land_wait: float,
                        notes: List[str], log: Log = _say) -> str:
    """`host` adds `guest` by `guest`'s contact code and the key the row is held
    under is handed back — the PERSON on edition 2 (`kind: user`). The row is
    then looked for in GET /v1/contacts (bounded by `land_wait`): an answer that
    is not a held contact is never handed to `POST /v1/chat`. A refusal is a
    named unavailable carrying the node's answer; there is no other way in."""
    status, body = http("POST", f"{host.url}/v1/contacts", host.token, {"key_id": code})
    held = str(body.get("key_id") or "") if _ok(status) and isinstance(body, dict) else ""
    if not held:
        raise FixtureUnavailable(f"contact {host.name}->{guest.name} by contact code: POST /v1/contacts "
                                 f"answered {_refusal(status, body)}")
    log(f"contact {host.name}->{guest.name} by code: {status} key={held} kind={body.get('kind')} "
        f"fresh={body.get('freshly_added')} device_rows_addressed={body.get('device_rows_addressed')} "
        f"({body.get('device_rows_not_addressed_reason')})")
    if guest.owner_key_id and held != guest.owner_key_id:
        notes.append(f"{guest.name}'s contact code resolved on {host.name} to {held} (kind "
                     f"{body.get('kind')}), not to its owner {guest.owner_key_id}")
        log(notes[-1])
    started = time.monotonic()
    while not holds_contact(host, held):
        if time.monotonic() - started >= land_wait:
            raise FixtureUnavailable(f"contact {host.name}->{guest.name} by contact code answered {status} "
                                     f"for {held}, and {held} is not a row of GET /v1/contacts after "
                                     f"{land_wait:.0f}s")
        time.sleep(3.0)
    return held


def invite_for(body: Any, room: str) -> str:
    """The proposal to accept for `room` in a `GET /v1/self/invites` answer, or
    "". A superseded proposal is not one."""
    for inv in (body.get("invites") if isinstance(body, dict) else None) or []:
        if isinstance(inv, dict) and inv.get("group_id") == room and not inv.get("superseded"):
            return str(inv.get("proposal_id") or "")
    return ""


def room_row(body: Any, room: str) -> Dict[str, Any]:
    """`room`'s row in a `GET /v1/communities` answer, or {}."""
    for row in (body.get("communities") if isinstance(body, dict) else None) or []:
        if isinstance(row, dict) and row.get("community_id") == room:
            return row
    return {}


def seated(party: Party, room: str) -> Dict[str, Any]:
    """`room` as `party`'s node lists it, when it lists it with both people in
    it; else {}. One member is a founder alone with an invitation out."""
    status, body = http("GET", f"{party.url}/v1/communities", party.token)
    row = room_row(body, room) if _ok(status) else {}
    try:
        return row if int(row.get("member_count") or 0) >= 2 else {}
    except (TypeError, ValueError):
        return {}


def found_pair_room(founder: Party, invitee: Party, invitee_key: str,
                    notes: List[str], log: Log = _say) -> str:
    """`founder` opens the pair room with `invitee_key` and an invitation leaves.

    Asked first WITHOUT an introduction, which is what a client does. When the
    node answers a room but `invitation_id: null` with `invitation_refused`
    (CIRISServer#921: it holds no binding key of the invitee's devices), the
    refusal is recorded and the open is asked again with the invitee's own
    signed device rows (`GET /v1/self/device-rows`) as the `introduction` — the
    founder's second ask lands on the same room. No invitation after that is a
    named unavailable with the node's answer."""
    status, body = http("POST", f"{founder.url}/v1/chat", founder.token, {"key_id": invitee_key})
    room = str(body.get("community_id") or "") if isinstance(body, dict) else ""
    if not room:
        raise FixtureUnavailable(f"POST /v1/chat on {founder.name} answered {_refusal(status, body)}")
    if body.get("invitation_id") or body.get("already_member"):
        # WHICH PATH, ON THE BOARD: the first run on a new wheel shows whether #921 is closed there.
        notes.append(f"invitation path: POST /v1/chat on {founder.name} with NO introduction left the "
                     f"invitation ({'invitation_id set' if body.get('invitation_id') else 'already_member'}); "
                     f"CIRISServer#921 is closed on this node")
        log(notes[-1])
        return room
    refused = body.get("invitation_refused")
    said = _refusal(status, refused) if refused else f"{status}: invitation_id null and no invitation_refused"
    notes.append(f"invitation path: INTRODUCTION FALLBACK. POST /v1/chat on {founder.name} with no introduction founded {room} and invited "
                 f"nobody ({said}); asked again with {invitee.name}'s GET /v1/self/device-rows as the "
                 f"introduction (CIRISServer#921)")
    log(notes[-1])
    status, rows = http("GET", f"{invitee.url}/v1/self/device-rows", invitee.token)
    rows_hex = rows.get("rows_hex") if _ok(status) and isinstance(rows, dict) else None
    if not rows_hex:
        raise FixtureUnavailable(f"{invitee.name}: GET /v1/self/device-rows answered {_refusal(status, rows, 200)} "
                                 f"- no introduction to hand {founder.name}, and without one: {said}")
    status, body = http("POST", f"{founder.url}/v1/chat", founder.token,
                        {"key_id": invitee_key, "introduction": rows_hex})
    again = str(body.get("community_id") or "") if isinstance(body, dict) else ""
    if not again or not body.get("invitation_id"):
        answer = _refusal(status, body.get("invitation_refused") or body) if isinstance(body, dict) \
            else _refusal(status, body)
        raise FixtureUnavailable(f"POST /v1/chat on {founder.name} with {invitee.name}'s {len(rows_hex)} device "
                                 f"row(s) as the introduction still invited nobody: {answer}")
    if again != room:
        notes.append(f"the introduced open on {founder.name} answered a different room ({again}) than "
                     f"the first ({room}); the fixture uses the invited one")
        log(notes[-1])
    log(f"room {again}: founded by {founder.name}, invitation {body.get('invitation_id')} (introduced)")
    return again


def seat_both(founder: Party, invitee: Party, room: str, wait: float, log: Log = _say,
              accept_settle: float = 0.0) -> Dict[str, Any]:
    """The invitation is accepted on `invitee` (`POST /v1/self/invites/{id}/accept`)
    once its node holds it, and BOTH nodes are waited for until each lists
    `room` with two members. Hands back the invitee's row. Bounded by `wait`;
    what each side showed when it ran out is the failure."""
    started, accepted, last = time.monotonic(), "", "no invitation at GET /v1/self/invites"
    while True:
        theirs = seated(invitee, room)
        if theirs and seated(founder, room):
            log(f"room {room}: both seated after {time.monotonic() - started:.0f}s"
                f"{'' if accepted else ' (no invitation to accept: already a member)'}")
            return theirs
        if not accepted:
            status, body = http("GET", f"{invitee.url}/v1/self/invites", invitee.token)
            proposal = invite_for(body, room) if _ok(status) else ""
            if not _ok(status):
                last = f"GET /v1/self/invites answered {_refusal(status, body, 200)}"
            if proposal:
                if accept_settle > 0:
                    time.sleep(accept_settle)
                status, body = http("POST", f"{invitee.url}/v1/self/invites/{proposal}/accept",
                                    invitee.token, {})
                if not _ok(status):
                    raise FixtureUnavailable(f"{invitee.name}: POST /v1/self/invites/{proposal}/accept "
                                             f"answered {_refusal(status, body)}")
                accepted = proposal
                state = body.get("state") if isinstance(body, dict) else None
                last = f"accepted (state {state}, awaiting {body.get('awaiting') if isinstance(body, dict) else None})"
                log(f"room {room}: {invitee.name} accepted the invitation after "
                    f"{time.monotonic() - started:.0f}s: {last}")
        if time.monotonic() - started >= wait:
            raise NeverSeated(
                f"the pair room {room} never seated both people within {wait:.0f}s: {invitee.name} "
                f"{'lists it with two members' if theirs else 'does not list it with two members'} "
                f"({last}); {founder.name} "
                f"{'lists' if seated(founder, room) else 'does not list'} it with two members")
        time.sleep(3.0)


def read_of(messages: Any, attestation_id: str) -> Tuple[bool, str, str]:
    """(is the row there, its body, its unopened_reason) for one message in a
    `GET /v1/chat/{room}/messages` list. On edition 2 a row can be there with
    `body: null` and an `unopened_reason`: held, and not readable here."""
    for m in messages or []:
        if isinstance(m, dict) and m.get("attestation_id") == attestation_id:
            return True, str(m.get("body") or ""), str(m.get("unopened_reason") or "")
    return False, "", ""


def seed_edition2(local: Party, remote: Party, v: FixtureValues, *, message: str,
                  owner_wait: float, ready_wait: float, arrive_wait: float, land_wait: float,
                  send_wait: float = 60.0, log: Log = _say) -> FixtureValues:
    """The same scenario on an edition-2 node (module doc "EDITION 2"): both
    announced; linked by the peer's dial; each person adds the other by contact
    code; the PEER founds the pair room and the leg's node accepts; both are
    seated before the peer speaks; the message must OPEN on the leg's node.

    Unlike the 0.5 seeding, a step the node refuses here is a
    FixtureUnavailable carrying the node's answer rather than a half-seeded
    value set: every later step depends on the one before it."""
    for p in (remote, local):
        announce(p, log)
        if not _ok(int(p.announce.get("status") or 0)):
            v.notes.append(f"announce on {p.name} answered {_refusal(int(p.announce.get('status') or 0), p.announce)}")
            log(v.notes[-1])
        self_record(p)
        if not (isinstance(p.record, dict) and p.record.get("format") == EDITION2_RECORD):
            raise FixtureUnavailable(f"{p.name} declares edition 2 and its self-key-record is not an "
                                     f"{EDITION2_RECORD}: {str(p.record)[:160]}")
    owner_of(local)
    owner_of(remote)
    v.local_owner_key_id, v.local_node_key_id = local.owner_key_id, local.node_key_id
    v.peer_owner_key_id, v.peer_node_key_id = remote.owner_key_id, remote.node_key_id
    log(f"edition 2. local node={local.node_key_id} owner={local.owner_key_id or '?'}; "
        f"peer node={remote.node_key_id} owner={remote.owner_key_id or '?'}")
    link_wait = min(owner_wait, 30.0)
    unlinked = [(a, b) for a, b in ((local, remote), (remote, local))
                if not await_linked(a, b, link_wait, v.notes, log)]

    v.peer_contact_code = contact_code(remote, land_wait)
    v.peer_key_id = add_contact_by_code(local, remote, v.peer_contact_code, land_wait, v.notes, log)
    v.contact_via = "code"
    v.local_key_on_peer = add_contact_by_code(remote, local, contact_code(local, land_wait), land_wait, v.notes, log)

    v.room_id = found_pair_room(remote, local, v.local_key_on_peer, v.notes, log)
    row = seat_both(remote, local, v.room_id, ready_wait, log)
    for a, b in unlinked:
        note_linked_after_codes(a, b, v.notes, log)
    if not row.get("is_pair_room") or not row.get("chat_with"):
        v.notes.append(f"the leg's node lists the room it was invited to as is_pair_room="
                       f"{row.get('is_pair_room')!r} chat_with={row.get('chat_with')!r}: only the "
                       f"founder's side (the peer) reads it as a pair chat on this node")
        log(v.notes[-1])

    started, status, body = time.monotonic(), 0, None
    while not v.message_attestation_id:
        status, body = http("POST", f"{remote.url}/v1/chat/{v.room_id}/messages", remote.token, {"body": message})
        v.message_attestation_id = str(body.get("attestation_id") or "") if _ok(status) and isinstance(body, dict) else ""
        if not v.message_attestation_id:
            if time.monotonic() - started >= send_wait:
                raise FixtureUnavailable(f"the peer's POST /v1/chat/{v.room_id}/messages answered "
                                         f"{_refusal(status, body)} for {send_wait:.0f}s")
            time.sleep(3.0)
    log(f"peer sent {v.message_attestation_id}")

    started, there, why = time.monotonic(), False, ""
    while True:
        there, text, why = read_of(room_state(local, v.room_id)["messages"], v.message_attestation_id)
        if text == message:
            v.message_arrived = True
            log(f"the message OPENED on the leg's node after {time.monotonic() - started:.0f}s")
            return v
        if time.monotonic() - started >= arrive_wait:
            break
        time.sleep(3.0)
    if not there:
        raise FixtureUnavailable(f"the peer's message {v.message_attestation_id} is not in the leg's node's "
                                 f"GET /v1/chat/{v.room_id}/messages after {arrive_wait:.0f}s: it did not cross")
    raise FixtureUnavailable(f"the peer's message {v.message_attestation_id} reached the leg's node and did "
                             f"not open there in {arrive_wait:.0f}s: body is "
                             f"{'another text' if text else 'null'}, unopened_reason={why or 'none given'}")


def seed(local: Party, remote: Party, *, message: str = DEFAULT_MESSAGE,
         owner_wait: float = 90.0, ready_wait: float = 150.0, arrive_wait: float = 120.0,
         reachable_wait: float = 120.0, land_wait: float = 60.0, log: Log = _say) -> FixtureValues:
    """The chat scenario between the leg's node (`local`) and the peer (`remote`).

    Both announced; peered both ways; each owner adds the other and WAITS for
    the other to be reachable from it (TOPOLOGY §2.5 `reachable`, #699 — see
    the module doc); both open the pair room; the PEER speaks once the room is
    keyed; the arrival on the leg's node is waited for and recorded.

    That is the 0.5 seeding. Two nodes that declare `edition: 2` are seeded by
    [seed_edition2] instead."""
    v = FixtureValues(peer_url=remote.url, message_text=message)
    # Which seeding: the nodes' own `edition` (2 on 0.6, absent on 0.5).
    if common_edition(local, remote) == 2:
        return seed_edition2(local, remote, v, message=message, owner_wait=owner_wait,
                             ready_wait=ready_wait, arrive_wait=arrive_wait, land_wait=land_wait, log=log)
    for p in (remote, local):
        announce(p, log)
        self_record(p)
    owner_of(local)
    # A peer claimed by a CLIENT (the retired call_video.py) has no console claim to say who owns it.
    owner_of(remote)
    v.local_owner_key_id, v.local_node_key_id = local.owner_key_id, local.node_key_id
    v.peer_owner_key_id, v.peer_node_key_id = remote.owner_key_id, remote.node_key_id
    log(f"local node={local.node_key_id} owner={local.owner_key_id or '?'}; "
        f"peer node={remote.node_key_id} owner={remote.owner_key_id}")
    peer(local, remote, log, v.notes)
    peer(remote, local, log, v.notes)

    status, body = http("GET", f"{remote.url}/v1/self/contact-code", remote.token)
    if _ok(status) and isinstance(body, dict):
        v.peer_contact_code = str(body.get("code") or body.get("contact_code") or "")
    else:
        v.notes.append(f"the peer serves no contact code (GET /v1/self/contact-code: {status}) — "
                       f"it ships in ciris-server 0.5.218 (CIRISServer#673)")

    v.peer_key_id, v.contact_via = add_contact(local, remote, owner_wait, v.notes, v.peer_contact_code, log,
                                               reachable_wait=reachable_wait, land_wait=land_wait)
    back_key, back_via = add_contact(remote, local, owner_wait, v.notes, "", log,
                                     reachable_wait=reachable_wait, land_wait=land_wait)
    v.local_key_on_peer = back_key
    if v.contact_via != "owner":
        v.notes.append(f"the peer's owner key never reached the leg's node within {owner_wait:.0f}s; "
                       f"the contact is held under the peer NODE ({v.peer_key_id})")

    # Both sides open the pair room. It is derived, not invited: each node
    # computes the same id from the two keys (pair_community_key_id).
    cid_remote = open_room(remote, back_key)
    v.room_id = open_room(local, v.peer_key_id)
    if cid_remote != v.room_id:
        v.notes.append(f"the two nodes derived different rooms: peer {cid_remote}, local {v.room_id}")
        log(v.notes[-1])
        return v
    log(f"room {v.room_id}")

    deadline = time.monotonic() + ready_wait
    hs = room_state(remote, cid_remote)
    while not hs["ready"] and time.monotonic() < deadline:
        time.sleep(10.0)
        hs = room_state(remote, cid_remote)
    if not hs["ready"]:
        v.notes.append(f"the room never keyed on the peer within {ready_wait:.0f}s "
                       f"(state={hs['state']} reason={hs['reason_id']}) — the other side's "
                       f"KeyPackage did not cross")
        log(v.notes[-1])
        return v

    status, body = http("POST", f"{remote.url}/v1/chat/{cid_remote}/messages", remote.token, {"body": message})
    v.message_attestation_id = str(body.get("attestation_id") or "") if isinstance(body, dict) else ""
    if not v.message_attestation_id:
        v.notes.append(f"the peer's send answered {status}: {str(body)[:200]}")
        log(v.notes[-1])
        return v
    log(f"peer sent {v.message_attestation_id}")

    deadline = time.monotonic() + arrive_wait
    while time.monotonic() < deadline:
        for m in room_state(local, v.room_id)["messages"]:
            if m.get("attestation_id") == v.message_attestation_id and m.get("body"):
                v.message_arrived = True
                log("the message ARRIVED on the leg's node")
                return v
        time.sleep(10.0)
    v.notes.append(f"the peer's message {v.message_attestation_id} did not arrive on the leg's node "
                   f"within {arrive_wait:.0f}s")
    log(v.notes[-1])
    return v


# ── the fixture the runner holds ────────────────────────────────────────────


class TwoNodeFixture:
    """Stand the peer up beside `node_url`, seed, hand back `${NAME}` values.

    A context manager: `__exit__` kills the peer and deletes its home whatever
    happened inside, which is how a failed flow still cleans up."""

    def __init__(self, binary: Path, work: Path, *, node_url: str = DEFAULT_NODE_URL,
                 username: str = "qaadmin", password: str = "QaAdmin!2345",
                 local_token: str = "", port: int = PEER_PORT, key_id: str = "",
                 message: str = "", keep_home: bool = False, owner: Tuple[str, str] = ("", ""),
                 **waits: float) -> None:
        self.work = Path(work)
        self.node_url = node_url.rstrip("/")
        self.username, self.password, self.local_token = username, password, local_token
        self.message = message or f"{DEFAULT_MESSAGE} ({uuid.uuid4().hex[:6]})"
        self.keep_home, self.waits = keep_home, waits
        self.spec = PeerSpec(binary=Path(binary), home=self.work / "home",
                             key_id=key_id or unique_key_id(), port=port,
                             bootstrap_peers=[transport_of(self.node_url)],
                             owner_username=owner[0], owner_password=owner[1])
        self.node: Optional[PeerNode] = None
        self.values: Optional[FixtureValues] = None
        #: The two nodes as the seeding saw them (URL and owner session), for a caller that seeds more over the
        #: same routes (task_seed.py names the peer, founds a room). In memory only: a session is never written.
        self.local: Optional[Party] = None
        self.peer: Optional[Party] = None

    def up(self) -> Dict[str, str]:
        self.spec.binary = resolve_binary(self.spec.binary)
        # CLEAN UP EVEN WHEN KILLED. The runner's `finally` covers a failed
        # flow; a job timeout or a cancelled step sends SIGTERM, which skips
        # `finally` unless it is turned into an exit. The peer runs in its own
        # session, so nothing else would reap it. (The workflow also runs
        # `two_node down` under `if: always()` for a SIGKILL.)
        atexit.register(self.down)
        if threading.current_thread() is threading.main_thread() and hasattr(signal, "SIGTERM"):
            signal.signal(signal.SIGTERM, lambda *_: sys.exit(143))
        token = self.local_token or login(self.node_url, self.username, self.password)
        local = Party("local", self.node_url, token)
        self.node = PeerNode(self.spec, self.work)
        _say(f"peer {self.spec.key_id} on {self.spec.listen_addr} (read {self.spec.read_url}), "
             f"home {self.spec.home}, dialling {self.spec.bootstrap_peers}")
        self.node.start()
        remote = self.node.claim()
        self.local, self.peer = local, remote
        try:
            self.values = seed(local, remote, message=self.message, **self.waits)
        except NeverSeated:
            # KEPT, NOT CLEANED, AND NOT TRIED AGAIN (NeverSeated). The room id is
            # in the message; the leg's own node log is the runner's to keep.
            self.node.stop(keep_home=True)
            if self.node.log.exists():
                self.node.log.replace(self.work / "peer.never-seated.log")
            if self.spec.home.exists():
                self.spec.home.replace(self.work / "home.never-seated")
            self.node = None
            raise
        (self.work / "values.json").write_text(json.dumps(asdict(self.values), indent=2), encoding="utf-8")
        return self.values.as_vars()

    def detach(self) -> None:
        """Hand the running peer to a later `two_node down`: drop the exit and
        SIGTERM cleanup `up` installed, so a standalone `up` that returns does
        not kill the peer it was asked to leave running (Codex, PR #130)."""
        atexit.unregister(self.down)
        if threading.current_thread() is threading.main_thread() and hasattr(signal, "SIGTERM"):
            signal.signal(signal.SIGTERM, signal.SIG_DFL)
        self.node = None

    def down(self) -> None:
        if self.node is not None:
            self.node.stop(keep_home=self.keep_home)
            self.node = None

    def __enter__(self) -> "TwoNodeFixture":
        return self

    def __exit__(self, *exc: Any) -> None:
        self.down()


def main(argv: Optional[List[str]] = None) -> int:
    utf8_console()
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    u = sub.add_parser("up", help="start, claim, peer and seed; leave the peer running")
    u.add_argument("--binary", type=Path, required=True)
    u.add_argument("--work", type=Path, required=True, help="the peer's home and log live here")
    u.add_argument("--node-url", default=DEFAULT_NODE_URL)
    u.add_argument("--username", default="qaadmin")
    u.add_argument("--password", default="QaAdmin!2345")
    u.add_argument("--token", default="", help="an owner session for the leg's node, instead of logging in")
    u.add_argument("--port", type=int, default=PEER_PORT)
    u.add_argument("--values", type=Path, help="write the ${NAME} values here as JSON")
    d = sub.add_parser("down", help="kill the peer and delete its home")
    d.add_argument("--work", type=Path, required=True)
    args = ap.parse_args(argv)

    if args.cmd == "down":
        print(down(args.work))
        return 0
    fx = TwoNodeFixture(args.binary, args.work, node_url=args.node_url, username=args.username,
                        password=args.password, local_token=args.token, port=args.port)
    try:
        values = fx.up()
    except FixtureUnavailable as e:
        print(f"::error::two-node fixture: {e}", file=sys.stderr)
        fx.down()
        return 1
    if args.values:
        args.values.write_text(json.dumps(values, indent=2), encoding="utf-8")
    print(json.dumps({"vars": values, "notes": fx.values.notes if fx.values else []}, indent=2))
    # `up` means "leave the peer running": the in-process runner keeps its
    # cleanup, the standalone command hands the peer to `two_node down`.
    fx.detach()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
