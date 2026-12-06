"""The two-node fixture's command building and bookkeeping — no node, no network.

What is pinned here is what a leg cannot afford to find out at 2am: that the
peer never lands on the leg's ports or home, that the claim targets the peer
and not the leg's node, that a `.exe` is found on Windows, that a value the
seeding did not produce is not handed to a flow, and that `down` really kills
and really deletes."""

from __future__ import annotations

import json
import subprocess
import sys
import time
from pathlib import Path

import pytest

from testing.gate import two_node as tn


def _spec(tmp_path: Path, **kw) -> tn.PeerSpec:
    return tn.PeerSpec(binary=tmp_path / "ciris-server", home=tmp_path / "home",
                       key_id="ciris-gate-peer-abc", **kw)


def test_the_peer_defaults_to_its_own_ports_never_the_legs():
    """4242/4243 are the leg's node (and the iOS app's embedded one); 8080 the agent."""
    s = tn.PeerSpec(binary=Path("b"), home=Path("h"), key_id="k")
    assert (s.port, s.port + 1) == (5242, 5243)
    assert not {4242, 4243, 8080} & {s.port, s.port + 1}
    assert s.read_url == "http://127.0.0.1:5243"


def test_config_sets_the_listen_addr_then_the_dial_set_offline_on_the_peers_home(tmp_path):
    s = _spec(tmp_path, bootstrap_peers=["127.0.0.1:4242"])
    listen, peers = s.config_commands()
    assert listen[:4] == [str(s.binary), "config", "set", "net.listen_addr"]
    assert json.loads(listen[4]) == "127.0.0.1:5242", "the value is JSON: a quoted string"
    assert json.loads(peers[4]) == ["127.0.0.1:4242"]
    for cmd in (listen, peers):
        assert cmd[cmd.index("--home") + 1] == str(tmp_path / "home")
        assert cmd[cmd.index("--key-id") + 1] == "ciris-gate-peer-abc"


def test_no_dial_set_means_no_second_config_call(tmp_path):
    assert len(_spec(tmp_path).config_commands()) == 1


def test_serve_takes_home_and_key_id_as_flags_never_env(tmp_path):
    """Server 0.5 reads no environment; CIRIS_HOME is the CLIENT's variable."""
    s = _spec(tmp_path)
    assert s.serve_command() == [str(s.binary), "--home", str(s.home), "--key-id", s.key_id, "--bootstrap", "none"]


def test_the_peer_dials_the_legs_node_and_no_public_host(tmp_path):
    """`--bootstrap` is the whole dial set: without it the node also dials the
    baked public hosts, and a test owner is announced with that link up."""
    cmd = _spec(tmp_path, bootstrap_peers=["127.0.0.1:4242"]).serve_command()
    assert cmd[cmd.index("--bootstrap") + 1] == "127.0.0.1:4242"


def test_identity_create_carries_no_label(tmp_path):
    """`claim` re-opens the signer under `<key-id>-user`; a label would mint a
    keyset the claim cannot find (the server harness's note)."""
    cmd = _spec(tmp_path).identity_command()
    assert cmd[1:5] == ["identity", "create", "--backend", "software"]
    assert "--label" not in cmd


def test_the_claim_targets_the_peers_read_api_at_self_scope(tmp_path):
    s = _spec(tmp_path, port=6242)
    cmd = s.claim_command("CIRIS-V1-CODE", "123456")
    assert cmd[cmd.index("--target-url") + 1] == "http://127.0.0.1:6243"
    assert cmd[cmd.index("--node-code") + 1] == "CIRIS-V1-CODE"
    assert cmd[cmd.index("--claim-pin") + 1] == "123456"
    assert cmd[cmd.index("--cohort-scope") + 1] == "self"


@pytest.mark.parametrize("url,want", [
    ("http://127.0.0.1:4243", "127.0.0.1:4242"),
    ("http://127.0.0.1:5143/", "127.0.0.1:5142"),
    ("http://localhost:4243", "127.0.0.1:4242"),  # bootstrap_peers parses a SocketAddr
])
def test_the_dial_target_is_one_port_below_the_read_api(url, want):
    assert tn.transport_of(url) == want


def test_a_url_without_a_port_is_refused_not_guessed():
    with pytest.raises(ValueError):
        tn.transport_of("http://127.0.0.1")


def test_the_windows_binary_is_found_by_its_exe(tmp_path):
    (tmp_path / "ciris-server.exe").write_bytes(b"")
    assert tn.resolve_binary(tmp_path / "ciris-server") == tmp_path / "ciris-server.exe"


def test_a_missing_binary_is_loud(tmp_path):
    with pytest.raises(tn.FixtureUnavailable, match="no ciris-server"):
        tn.resolve_binary(tmp_path / "ciris-server")


def test_key_ids_are_unique_per_run():
    assert len({tn.unique_key_id() for _ in range(50)}) == 50


def test_the_claims_session_and_owner_are_read_after_its_log_lines():
    out = "INFO something\nINFO more\n" + json.dumps(
        {"access_token": "tok", "identity_key_id": "peer-user-x", "other": 1}, indent=2)
    assert tn.parse_claim_output(out) == ("tok", "peer-user-x")


def test_a_claim_with_no_session_is_loud():
    with pytest.raises(tn.FixtureUnavailable, match="did not yield a session"):
        tn.parse_claim_output("ERROR claim refused: bad pin\n")


def test_values_hand_flows_only_what_the_seeding_produced():
    v = tn.FixtureValues(peer_key_id="p-user", peer_node_key_id="p-node", room_id="chat:pair:x",
                         message_attestation_id="att-1", message_text="hi")
    got = v.as_vars()
    assert got["PEER_KEY_ID"] == "p-user" and got["ROOM_ID"] == "chat:pair:x"
    assert "PEER_CONTACT_CODE" not in got, "empty is absent, so the flow says why"
    # Sent but not arrived: a local-only row must not look delivered.
    assert "MESSAGE_ATTESTATION_ID" not in got and "MESSAGE_TEXT" not in got
    v.message_arrived = True
    assert v.as_vars()["MESSAGE_ATTESTATION_ID"] == "att-1"


def test_add_contact_falls_back_to_the_node_and_says_so(monkeypatch):
    """The owner key never crossed: the contact is the peer NODE, recorded."""
    calls = []

    def fake_http(method, url, token=None, body=None, timeout=0):
        calls.append((method, url, body))
        if url.endswith("/v1/federation/peers/peer-user"):
            return 404, {"error": "peer not found"}
        if url.endswith("/v1/contacts") and body == {"key_id": "peer-user"}:
            return 404, {"reason_id": "contacts.unknown_fed_id"}
        if url.endswith("/v1/contacts"):
            return 200, {"key_id": body["key_id"], "reachable_nodes": 0}
        return 500, {}

    monkeypatch.setattr(tn, "http", fake_http)
    # The node contact answers reachable_nodes=0 too; the bounded reachability
    # wait below runs on a fake clock, so this stays a millisecond test.
    monkeypatch.setattr(tn, "time", _Clock())
    host = tn.Party("local", "http://h", "t")
    guest = tn.Party("peer", "http://g", "t", owner_key_id="peer-user", node_key_id="peer-node")
    notes: list = []
    key, via = tn.add_contact(host, guest, wait=0, notes=notes, log=lambda m: None)
    assert (key, via) == ("peer-node", "node")
    assert any("via owner refused" in n for n in notes)


class _Clock:
    def __init__(self):
        self.t = 0.0

    def monotonic(self):
        return self.t

    def sleep(self, s):
        self.t += s


def _contacts_http(answers, posts):
    def fake_http(method, url, token=None, body=None, timeout=0):
        if url.endswith("/v1/federation/peers/peer-user"):
            return 200, {"key_id": "peer-user"}
        if url.endswith("/v1/contacts"):
            posts.append(body)
            n = answers.pop(0) if answers else 1
            return 200, {"key_id": body["key_id"], "reachable_nodes": n, "consent_prefixes": ["chat:"]}
        return 500, {}
    return fake_http


def test_add_contact_waits_for_the_binding_to_land_before_calling_it_reachable(monkeypatch):
    """CIRISServer#699: a contact added while `reachable_nodes=0` keys a room
    whose bodies read `not_granted` for good. The owner KEY crossing (what the
    fixture waited for) is earlier than the owner->node BINDING (what
    `reachable_nodes` counts); TOPOLOGY §2.5 defines `reachable(A, q)` by the
    POST itself, so the fixture re-asks until it is >= 1, bounded, and says
    how long it waited."""
    posts, notes, clock = [], [], _Clock()
    monkeypatch.setattr(tn, "http", _contacts_http([0, 0, 1], posts))
    monkeypatch.setattr(tn, "time", clock)
    host = tn.Party("local", "http://h", "t")
    guest = tn.Party("peer", "http://g", "t", owner_key_id="peer-user", node_key_id="peer-node")
    key, via = tn.add_contact(host, guest, wait=0, notes=notes, log=lambda m: None,
                              reachable_wait=60)
    assert (key, via) == ("peer-user", "owner")
    assert len(posts) == 3, "re-asked until the binding was held"
    assert any("reachable_nodes" in n and "TOPOLOGY" in n and "waited" in n for n in notes), notes


def test_add_contact_says_when_the_binding_never_lands(monkeypatch):
    posts, notes, clock = [], [], _Clock()
    monkeypatch.setattr(tn, "http", _contacts_http([0] * 50, posts))
    monkeypatch.setattr(tn, "time", clock)
    host = tn.Party("local", "http://h", "t")
    guest = tn.Party("peer", "http://g", "t", owner_key_id="peer-user", node_key_id="peer-node")
    key, via = tn.add_contact(host, guest, wait=0, notes=notes, log=lambda m: None,
                              reachable_wait=20)
    assert (key, via) == ("peer-user", "owner"), "unreachable is not a refusal"
    assert clock.t <= 30 and 2 <= len(posts) <= 8, "bounded"
    assert any("reachable_nodes=0" in n and "#699" in n for n in notes), notes


ROW = {"record": {"key_id": "b-node", "transit_kex_pair": "PAIR"}, "signature": "S"}


class _PeeringNode:
    """A fake pair of nodes for `peer(a, b)`: b's self-transport-destination
    answers `routes` in turn (status codes; 200 carries ROW), a's peering
    answers `transit` as `peer_transit_route`."""

    def __init__(self, routes, transit="admitted", local_route=200):
        self.routes, self.transit, self.local_route = list(routes), transit, local_route
        self.gets, self.peering = 0, None

    def __call__(self, method, url, token=None, body=None, timeout=0):
        if url == "http://a" + tn.TRANSPORT_ROUTE:
            return self.local_route, (ROW if self.local_route == 200 else {})
        if url == "http://b" + tn.TRANSPORT_ROUTE:
            self.gets += 1
            status = self.routes.pop(0) if len(self.routes) > 1 else self.routes[0]
            return status, (ROW if status == 200 else ({} if status == 404 else ""))
        if url == "http://a/v1/federation/peering":
            self.peering = body
            out = {"peer_key_id": body["peer_key_id"], "freshly_emitted": True}
            if self.transit is not None:
                out["peer_transit_route"] = self.transit
            return 200, out
        return 500, {}


def _pair():
    a = tn.Party("local", "http://a", "t", node_key_id="a-node")
    b = tn.Party("peer", "http://b", "t", node_key_id="b-node", record={"record": {"key_id": "b-node"}})
    return a, b


def test_peering_waits_out_a_204_then_hands_over_the_transport_row(monkeypatch):
    """CIRISServer#808: on 0.5.232 two directly peered nodes sealed no link
    (`link_seal_refused_no_pair`) because peering carried no transit pair. The
    row is fetched (204 = not published yet, retried) and sent verbatim."""
    clock, node = _Clock(), _PeeringNode([204, 204, 200])
    monkeypatch.setattr(tn, "http", node)
    monkeypatch.setattr(tn, "time", clock)
    a, b = _pair()
    notes: list = []
    tn.peer(a, b, log=lambda m: None, notes=notes)
    assert node.gets == 3
    assert node.peering["peer_transport_destination"] == ROW
    assert node.peering["peer_key_record"] == b.record and node.peering["peer_key_id"] == "b-node"
    assert notes == []


def test_a_204_that_never_ends_is_a_named_unavailable(monkeypatch):
    clock = _Clock()
    monkeypatch.setattr(tn, "http", _PeeringNode([204]))
    monkeypatch.setattr(tn, "time", clock)
    a, b = _pair()
    with pytest.raises(tn.FixtureUnavailable, match=r"still answered 204.*#808"):
        tn.peer(a, b, log=lambda m: None, route_wait=10)
    assert clock.t <= 12, "bounded"


def test_an_older_server_without_the_route_is_peered_as_before_with_a_note(monkeypatch):
    node = _PeeringNode([404], transit=None)
    monkeypatch.setattr(tn, "http", node)
    monkeypatch.setattr(tn, "time", _Clock())
    a, b = _pair()
    notes: list = []
    tn.peer(a, b, log=lambda m: None, notes=notes)
    assert "peer_transport_destination" not in node.peering
    assert set(node.peering) == {"peer_key_id", "peer_key_record", "attestation_prefixes"}
    assert any("#808" in n and "link_seal_refused_no_pair" in n for n in notes), notes


def test_an_admitted_route_peers_cleanly(monkeypatch):
    node = _PeeringNode([200], transit="admitted")
    monkeypatch.setattr(tn, "http", node)
    monkeypatch.setattr(tn, "time", _Clock())
    a, b = _pair()
    said: list = []
    tn.peer(a, b, log=said.append, notes=[])
    assert any("transit_route=admitted" in m for m in said), said


@pytest.mark.parametrize("transit", ["refused: the row is not signed by b-node", "absent", None])
def test_a_route_not_admitted_when_one_was_sent_is_a_named_failure(monkeypatch, transit):
    """`refused: …`, `absent` (the row was dropped), or no answer at all (a
    server that ignored the field) — each would leave a fixture that seals no
    link and exchanges nothing, so each fails by name."""
    monkeypatch.setattr(tn, "http", _PeeringNode([200], transit=transit))
    monkeypatch.setattr(tn, "time", _Clock())
    a, b = _pair()
    with pytest.raises(tn.FixtureUnavailable, match=r"peer_transit_route=.*#808"):
        tn.peer(a, b, log=lambda m: None, notes=[])


def test_a_local_node_older_than_808_is_peered_with_a_note(monkeypatch):
    """The iOS leg: its embedded node is the Agent's pin (0.5.232, no
    self-transport-destination route) and ignores the row a 0.5.233 peer
    hands it. That is the older-server case seen from the other side —
    noted, not a failure (gate run 39774629469: 3 flows cannot-start)."""
    node = _PeeringNode([200], transit=None, local_route=404)
    monkeypatch.setattr(tn, "http", node)
    monkeypatch.setattr(tn, "time", _Clock())
    a, b = _pair()
    notes: list = []
    tn.peer(a, b, log=lambda m: None, notes=notes)
    assert any("local is older than CIRISServer#808" in n for n in notes), notes


class _PendingNode:
    """A fake leg's node on ciris-server 0.5.232: the owner key has not crossed
    (404 `contacts.unknown_fed_id`); the contact CODE answers 202
    `contacts.awaiting_key_body` — the key body is being pulled from the mesh
    and the contact lands ON ITS OWN (src/contacts_chat.rs pending_contacts) —
    until `lands_at` on the fake clock, after which the row is in
    GET /v1/contacts and the POST answers 201. `lands_at=None`: it never lands."""

    def __init__(self, clock, lands_at):
        self.clock, self.lands_at = clock, lands_at
        self.posts, self.gets = [], 0

    @property
    def landed(self):
        return self.lands_at is not None and self.clock.t >= self.lands_at

    def __call__(self, method, url, token=None, body=None, timeout=0):
        if url.endswith("/v1/federation/peers/peer-user"):
            return 404, {"error": "peer not found"}
        if url.endswith("/v1/contacts") and method == "GET":
            self.gets += 1
            rows = [{"key_id": "peer-user", "contact": True}] if self.landed else []
            return 200, {"contacts": rows, "total": len(rows)}
        if url.endswith("/v1/contacts"):
            self.posts.append(body)
            if body == {"key_id": "peer-user"}:
                return 404, {"reason_id": "contacts.unknown_fed_id"}
            if body == {"key_id": "CODE"}:
                if self.landed:
                    return 201, {"key_id": "peer-user", "reachable_nodes": 1}
                return 202, {"reason_id": "contacts.awaiting_key_body", "key_id": "peer-user",
                             "fed_id": "peer-user", "converges_on_its_own": True}
            return 200, {"key_id": body["key_id"], "reachable_nodes": 0}
        return 500, {}


def test_a_pending_code_contact_is_waited_for_until_it_lands(monkeypatch):
    """ciris-server 0.5.232 (release gate run 39706713027, all three node-only
    legs): `POST /v1/contacts {code}` answered 202 `contacts.awaiting_key_body`
    and the fixture took the 202 as an added contact, opened the pair room at
    once, and got 403 `chat.not_a_contact`. A 202 is "not yet": the fixture
    waits, bounded, for the row to appear in GET /v1/contacts."""
    clock = _Clock()
    node = _PendingNode(clock, lands_at=20)
    monkeypatch.setattr(tn, "http", node)
    monkeypatch.setattr(tn, "time", clock)
    host = tn.Party("local", "http://h", "t")
    guest = tn.Party("peer", "http://g", "t", owner_key_id="peer-user", node_key_id="peer-node")
    notes: list = []
    key, via = tn.add_contact(host, guest, wait=0, notes=notes, code="CODE", log=lambda m: None,
                              reachable_wait=0, land_wait=60)
    assert (key, via) == ("peer-user", "code")
    assert node.landed, f"returned at t={clock.t}s, before the contact landed (t=20s)"
    assert clock.t <= 30, "and not long after it did"
    assert any("contacts.awaiting_key_body" in n and "landed" in n for n in notes), notes


def test_a_pending_code_contact_that_never_lands_is_named_not_chatted_with(monkeypatch):
    """Never lands within `land_wait`: the fixture says so BY NAME and falls to
    the next way in (the peer node, said so) — it never hands back a key the
    node will answer `chat.not_a_contact` for."""
    clock = _Clock()
    node = _PendingNode(clock, lands_at=None)
    monkeypatch.setattr(tn, "http", node)
    monkeypatch.setattr(tn, "time", clock)
    host = tn.Party("local", "http://h", "t")
    guest = tn.Party("peer", "http://g", "t", owner_key_id="peer-user", node_key_id="peer-node")
    notes: list = []
    key, via = tn.add_contact(host, guest, wait=0, notes=notes, code="CODE", log=lambda m: None,
                              reachable_wait=0, land_wait=60)
    assert (key, via) == ("peer-node", "node")
    assert 60 <= clock.t <= 70, "bounded by land_wait"
    assert any("contacts.awaiting_key_body" in n and "never landed" in n for n in notes), notes


def test_a_contact_that_never_lands_anywhere_is_a_named_unavailable(monkeypatch):
    clock = _Clock()

    def pending_only(method, url, token=None, body=None, timeout=0):
        if url.endswith("/v1/contacts") and method == "GET":
            return 200, {"contacts": [], "total": 0}
        if url.endswith("/v1/contacts"):
            return 202, {"reason_id": "contacts.awaiting_key_body", "key_id": body["key_id"],
                         "converges_on_its_own": True}
        return 404, {}

    monkeypatch.setattr(tn, "http", pending_only)
    monkeypatch.setattr(tn, "time", clock)
    host = tn.Party("local", "http://h", "t")
    guest = tn.Party("peer", "http://g", "t", node_key_id="peer-node")
    with pytest.raises(tn.FixtureUnavailable, match="contacts.awaiting_key_body"):
        tn.add_contact(host, guest, wait=0, notes=[], log=lambda m: None, reachable_wait=0, land_wait=30)


def test_down_kills_the_peer_by_its_pidfile_and_deletes_its_home(tmp_path):
    """The `if: always()` path: another process, only the work dir to go on."""
    home = tmp_path / "home"
    (home / "identity").mkdir(parents=True)
    proc = subprocess.Popen([sys.executable, "-c", "import time; time.sleep(120)"],
                            start_new_session=True)
    try:
        (tmp_path / "peer.pid").write_text(f"{proc.pid}\n{home}\n", encoding="utf-8")
        said = tn.down(tmp_path)
        assert str(proc.pid) in said
        deadline = time.monotonic() + 10
        while proc.poll() is None and time.monotonic() < deadline:
            time.sleep(0.1)
        assert proc.poll() is not None, "the peer is still running"
        assert not home.exists(), "the peer's home was left behind"
        assert not (tmp_path / "peer.pid").exists()
    finally:
        if proc.poll() is None:
            proc.kill()


def test_down_with_nothing_running_is_a_no_op(tmp_path):
    assert "nothing" in tn.down(tmp_path)


def test_the_client_claimed_owner_is_read_off_the_announce_bundle(monkeypatch):
    """The wizard's user is `qaadmin`, not `root:<fed-ID>`; the announce bundle
    names the owner key whoever claimed."""
    monkeypatch.setattr(tn, "http", lambda *a, **k: (200, {"username": "qaadmin"}))
    p = tn.Party("local", "http://h", "t", announce={"bundle": [
        {"role": "node_key", "key_id": "n"}, {"role": "owner_key", "key_id": "o-user"}]})
    tn.owner_of(p)
    assert p.owner_key_id == "o-user"


def test_a_console_root_owner_is_read_off_its_username(monkeypatch):
    monkeypatch.setattr(tn, "http", lambda *a, **k: (200, {"username": "root:o-user-2"}))
    p = tn.Party("local", "http://h", "t")
    tn.owner_of(p)
    assert p.owner_key_id == "o-user-2"


def test_standalone_up_leaves_the_peer_running(monkeypatch, tmp_path):
    """`python -m testing.gate.two_node up` must not kill the peer on exit (Codex, #130)."""
    import atexit
    from testing.gate import two_node

    stopped = []

    class FakeNode:
        def __init__(self, spec, work): pass
        def start(self): pass
        def claim(self): return object()
        def stop(self, keep_home=False): stopped.append(True)

    registered = []
    monkeypatch.setattr(two_node, "PeerNode", FakeNode)
    monkeypatch.setattr(two_node, "resolve_binary", lambda b: b)
    monkeypatch.setattr(two_node, "login", lambda *a, **k: "tok")
    monkeypatch.setattr(two_node, "seed", lambda *a, **k: two_node.FixtureValues(peer_key_id="p"))
    monkeypatch.setattr(atexit, "register", lambda f: registered.append(f))
    monkeypatch.setattr(atexit, "unregister", lambda f: registered.remove(f))
    rc = two_node.main(["up", "--binary", str(tmp_path / "ciris-server"), "--work", str(tmp_path)])
    assert rc == 0
    assert registered == [], "the exit cleanup is still armed after a standalone up"
    for f in registered: f()
    assert stopped == []


# ── edition 2 (ciris-server 0.6): bodies as a 0.6.0 node answered them ───────

URN = "urn:ietf:params:oauth:ckt:sha-256:"
E2_RECORD = {"format": "edition2:key:record", "key_id": URN + "peer-node", "statement_hex": "d2845901"}
ROOM = "group-4fYN"


@pytest.mark.parametrize("status,body,want", [
    (200, {"profiles": ["CCP"], "features": ["chat:call"], "edition": 2}, 2),
    (200, {"profiles": ["CCP"], "features": ["chat:call"]}, 0),  # every 0.5.x node: no member
    (404, {"error": "not found"}, 0),
])
def test_the_edition_is_the_conformance_member_and_its_absence_is_0_5(status, body, want):
    assert tn.parse_edition("peer", status, body) == want


@pytest.mark.parametrize("status,body", [(0, {"transport_error": "refused"}), (503, "busy"),
                                         (200, {"edition": "2"}), (200, {"edition": True})])
def test_an_edition_that_cannot_be_read_is_loud_not_a_guess_at_0_5(status, body):
    with pytest.raises(tn.FixtureUnavailable, match="conformance"):
        tn.parse_edition("peer", status, body)


def test_the_edition_is_never_read_from_a_version_string(monkeypatch):
    """A 0.6 version beside no `edition` member is a 0.5 wire; the member decides."""
    asked = []

    def fake_http(method, url, token=None, body=None, timeout=0):
        asked.append(url)
        return 200, {"version": "0.6.0", "server_version": "v0.6.0"}

    monkeypatch.setattr(tn, "http", fake_http)
    assert tn.edition_of(tn.Party("peer", "http://b", "t")) == 0
    assert asked == ["http://b/v1/federation/conformance"]


def test_two_nodes_of_different_editions_are_not_seeded_together(monkeypatch):
    monkeypatch.setattr(tn, "http", lambda m, url, *a, **k:
                        (200, {"edition": 2} if url.startswith("http://b") else {}))
    with pytest.raises(tn.FixtureUnavailable, match="different editions"):
        tn.common_edition(tn.Party("local", "http://a", "t"), tn.Party("peer", "http://b", "t"))


def test_an_edition_with_no_seeding_is_said_not_walked_as_0_5(monkeypatch):
    monkeypatch.setattr(tn, "http", lambda *a, **k: (200, {"edition": 3}))
    with pytest.raises(tn.FixtureUnavailable, match="edition 3"):
        tn.common_edition(tn.Party("local", "http://a", "t"), tn.Party("peer", "http://b", "t"))


def test_the_node_key_is_read_from_either_record_shape():
    assert tn.record_key_id({"record": {"key_id": "b-node"}, "signature": "S"}) == "b-node"
    assert tn.record_key_id(E2_RECORD) == URN + "peer-node"


@pytest.mark.parametrize("rec", [
    {"format": "edition2:key:record", "key_id": URN + "x"},                      # no statement
    {"format": "edition9:key:record", "key_id": URN + "x", "statement_hex": "d2"},  # not a format we know
    {"key_id": URN + "x"}, "not json", None,
])
def test_a_record_in_neither_shape_names_no_key(rec):
    assert tn.record_key_id(rec) == ""


def test_self_record_takes_the_edition_2_record(monkeypatch):
    """The 0.6 dry run stopped here: FixtureUnavailable on a 200 edition2:key:record."""
    monkeypatch.setattr(tn, "http", lambda *a, **k: (200, E2_RECORD))
    p = tn.Party("peer", "http://b", "t")
    tn.self_record(p)
    assert p.node_key_id == URN + "peer-node" and p.record == E2_RECORD


def test_a_contact_code_must_include_a_device():
    assert tn.code_reaches({"code": "CIRIS-V4-AQA6", "included_nodes": [{"key_id": URN + "n", "dial_hints": 1}]})
    assert not tn.code_reaches({"code": "CIRIS-V4-AQA6", "included_nodes": [], "available_nodes": []})
    assert tn.contact_code_of({"code": "CIRIS-V4-AQA6", "format": "fedcode-e2"}) == "CIRIS-V4-AQA6"
    assert tn.contact_code_of("nope") == ""


def test_a_code_that_never_includes_a_device_is_a_named_unavailable(monkeypatch):
    """A node running without a mesh serves a code that reaches nobody; pasted
    into the other node it answers 400 contacts.code_names_no_node."""
    monkeypatch.setattr(tn, "time", _Clock())
    monkeypatch.setattr(tn, "http", lambda *a, **k: (200, {
        "code": "CIRIS-V4-AQA6", "included_nodes": [], "available_nodes": [],
        "nodes_without_transport": [], "reachable_without_directory": False}))
    with pytest.raises(tn.FixtureUnavailable, match="includes no device after 60s"):
        tn.contact_code(tn.Party("local", "http://a", "t"), wait=60)


class _E2Contacts:
    """POST /v1/contacts by code on a 0.6 node; `lands` is whether GET lists the row."""

    def __init__(self, answer=(200, None), lands=True):
        self.status, self.body = answer
        self.lands, self.posts = lands, []

    def __call__(self, method, url, token=None, body=None, timeout=0):
        if url.endswith("/v1/contacts") and method == "POST":
            self.posts.append(body)
            return self.status, self.body if self.body is not None else {
                "contact": True, "kind": "user", "key_id": URN + "peer-user", "identity": URN + "peer-user",
                "freshly_added": True, "device_rows_addressed": False,
                "device_rows_not_addressed_reason": "contacts.addressed_rows_await_persist",
                "nodes": [{"dial_hints": 1, "node": URN + "peer-node"}]}
        if url.endswith("/v1/contacts"):
            rows = [{"contact": True, "kind": "user", "key_id": URN + "peer-user"}] if self.lands else []
            return 200, {"contacts": rows, "total": len(rows)}
        return 500, {}


def _e2_pair():
    return (tn.Party("local", "http://a", "ta", owner_key_id=URN + "local-user", node_key_id=URN + "local-node"),
            tn.Party("peer", "http://b", "tb", owner_key_id=URN + "peer-user", node_key_id=URN + "peer-node"))


def test_an_edition_2_contact_is_added_by_code_and_held_under_the_person(monkeypatch):
    node = _E2Contacts()
    monkeypatch.setattr(tn, "http", node)
    local, remote = _e2_pair()
    notes: list = []
    key = tn.add_contact_by_code(local, remote, "CIRIS-V4-AQA6", 60, notes, log=lambda m: None)
    assert key == URN + "peer-user"
    assert node.posts == [{"key_id": "CIRIS-V4-AQA6"}], "the code and nothing else: no bare fed ID, no node key"
    assert notes == []


def test_an_edition_2_contact_refusal_carries_the_nodes_answer(monkeypatch):
    monkeypatch.setattr(tn, "http", _E2Contacts(answer=(400, {
        "reason_id": "contacts.code_names_no_node", "error": "That code names no device to reach them on."})))
    local, remote = _e2_pair()
    with pytest.raises(tn.FixtureUnavailable, match="400 contacts.code_names_no_node: That code names no device"):
        tn.add_contact_by_code(remote, local, "CIRIS-V4-AQA6", 60, [], log=lambda m: None)


def test_an_edition_2_contact_that_is_answered_and_not_held_is_not_chatted_with(monkeypatch):
    monkeypatch.setattr(tn, "http", _E2Contacts(lands=False))
    monkeypatch.setattr(tn, "time", _Clock())
    local, remote = _e2_pair()
    with pytest.raises(tn.FixtureUnavailable, match="not a row of GET /v1/contacts after 60s"):
        tn.add_contact_by_code(local, remote, "CIRIS-V4-AQA6", 60, [], log=lambda m: None)


REFUSED = {"already_member": False, "community_id": ROOM, "freshly_created": True, "invitation_id": None,
           "invitation_refused": {"reason_id": "membership.invitee_has_no_binding_key",
                                  "error": "no live device occurrence of the invitee held here carries a "
                                           "room_binding_xwing_pubkey (0 introduction row(s))"}}
INVITED = {"already_member": False, "community_id": ROOM, "freshly_created": False,
           "invitation_id": "7248bbbe", "invitation_refused": None}


class _E2Chat:
    """The founder's POST /v1/chat: `plain` without an introduction, `introduced` with one."""

    def __init__(self, plain, introduced=None, rows=(200, {"key_id": URN + "local-user", "rows_hex": ["d284", "d285"]})):
        self.plain, self.introduced, self.rows, self.posts = plain, introduced, rows, []

    def __call__(self, method, url, token=None, body=None, timeout=0):
        if url == "http://b/v1/chat":
            self.posts.append(body)
            return 200, (self.introduced if "introduction" in body else self.plain)
        if url == "http://a/v1/self/device-rows":
            return self.rows
        return 500, {}


def _peers_list(listed):
    """A node whose `GET /v1/federation/peers` list is `listed(url)`; the by-key route is never right."""
    def http(method, url, token=None, body=None, timeout=0):
        assert url.endswith("/v1/federation/peers"), f"the link test asked {url}, not the list"
        return listed(url)
    return http


def test_linked_is_read_from_the_peers_list_not_the_by_key_route(monkeypatch):
    """CIRISServer on ebed33ab: the by-key route answers allegiance facts about a key; the LIST says who is linked."""
    local, remote = _e2_pair()
    monkeypatch.setattr(tn, "http", _peers_list(lambda url: (200, {"peers": [{"key_id": remote.node_key_id}], "total": 1})))
    notes: list = []
    assert tn.await_linked(local, remote, 0, notes, log=lambda m: None) is True and notes == []


def test_not_in_the_peers_list_is_noted_as_no_link_yet_and_named_again_after_the_codes(monkeypatch):
    local, remote = _e2_pair()
    monkeypatch.setattr(tn, "http", _peers_list(lambda url: (200, {"peers": [{"key_id": "someone-else"}], "total": 1})))
    notes: list = []
    assert tn.await_linked(local, remote, 0, notes, log=lambda m: None) is False
    assert "before the contact codes" in notes[0] and "GET /v1/federation/peers after" in notes[0]
    assert "peers/{" not in notes[0] and "has not reached" not in notes[0]
    tn.note_linked_after_codes(local, remote, notes, log=lambda m: None)
    assert "STILL does not list" in notes[1]
    monkeypatch.setattr(tn, "http", _peers_list(lambda url: (200, {"peers": [{"key_id": remote.node_key_id}]})))
    tn.note_linked_after_codes(local, remote, notes, log=lambda m: None)
    assert "local lists peer's node key at GET /v1/federation/peers" in notes[2]


def test_a_peers_list_that_cannot_be_read_is_not_called_unlinked(monkeypatch):
    local, remote = _e2_pair()
    monkeypatch.setattr(tn, "http", _peers_list(lambda url: (503, {"error": "x"})))
    notes: list = []
    assert tn.lists_peer(local, remote.node_key_id) is None
    assert tn.await_linked(local, remote, 0, notes, log=lambda m: None) is False
    assert "the list could not be read" in notes[0]


def test_an_invitation_that_leaves_on_its_own_needs_no_introduction(monkeypatch):
    node = _E2Chat(plain=INVITED)
    monkeypatch.setattr(tn, "http", node)
    local, remote = _e2_pair()
    notes: list = []
    assert tn.found_pair_room(remote, local, URN + "local-user", notes, log=lambda m: None) == ROOM
    assert node.posts == [{"key_id": URN + "local-user"}]
    # The path taken is on the board either way: this one says #921 is closed on the node.
    assert len(notes) == 1 and notes[0].startswith("invitation path: POST /v1/chat on peer with NO introduction")


def test_a_refused_invitation_is_recorded_then_introduced_with_the_invitees_device_rows(monkeypatch):
    """CIRISServer#921 as server ce008520 answers it: a room, and nobody invited."""
    node = _E2Chat(plain=REFUSED, introduced=INVITED)
    monkeypatch.setattr(tn, "http", node)
    local, remote = _e2_pair()
    notes: list = []
    assert tn.found_pair_room(remote, local, URN + "local-user", notes, log=lambda m: None) == ROOM
    assert node.posts[1] == {"key_id": URN + "local-user", "introduction": ["d284", "d285"]}
    assert len(notes) == 1 and "membership.invitee_has_no_binding_key" in notes[0] and "#921" in notes[0]


def test_no_invitation_even_when_introduced_is_a_named_unavailable(monkeypatch):
    monkeypatch.setattr(tn, "http", _E2Chat(plain=REFUSED, introduced=REFUSED))
    local, remote = _e2_pair()
    with pytest.raises(tn.FixtureUnavailable, match="still invited nobody: 200 membership.invitee_has_no_binding_key"):
        tn.found_pair_room(remote, local, URN + "local-user", [], log=lambda m: None)


def test_no_device_rows_to_introduce_with_is_a_named_unavailable(monkeypatch):
    monkeypatch.setattr(tn, "http", _E2Chat(plain=REFUSED, rows=(404, {"reason_id": "self.no_device_rows"})))
    local, remote = _e2_pair()
    with pytest.raises(tn.FixtureUnavailable, match="device-rows answered 404 self.no_device_rows"):
        tn.found_pair_room(remote, local, URN + "local-user", [], log=lambda m: None)


INVITES = {"contact_requests": [], "invites": [
    {"group_id": "group-other", "proposal_id": "group-other", "superseded": False},
    {"group_id": ROOM, "proposal_id": "old", "superseded": True},
    {"group_id": ROOM, "proposal_id": ROOM, "is_pair_room": True, "superseded": False}]}


def test_the_invitation_to_accept_is_this_rooms_live_one():
    assert tn.invite_for(INVITES, ROOM) == ROOM
    assert tn.invite_for({"invites": []}, ROOM) == ""
    assert tn.invite_for({"error": "x"}, ROOM) == ""


def test_a_room_row_is_found_by_its_id():
    body = {"communities": [{"community_id": "group-x", "member_count": 2}, {"community_id": ROOM, "member_count": 1}]}
    assert tn.room_row(body, ROOM)["member_count"] == 1
    assert tn.room_row(body, "group-none") == {}


class _E2Seat:
    """Both nodes' GET /v1/communities and the invitee's inbox. The invitee's
    row appears, and both count two, `after` polls past the accept."""

    def __init__(self, after=2, accept=(200, {"state": "accepted", "awaiting": "the group's widening"}), invites=True):
        self.after, self.accept, self.invites = after, accept, invites
        self.accepted, self.polls = [], 0

    def __call__(self, method, url, token=None, body=None, timeout=0):
        if url.endswith("/v1/self/invites"):
            assert url.startswith("http://a"), "only the invitee's inbox is read"
            return 200, (INVITES if self.invites and not self.accepted else {"invites": []})
        if "/v1/self/invites/" in url:
            self.accepted.append(url)
            return self.accept
        if url.endswith("/v1/communities"):
            if url.startswith("http://a"):
                self.polls += 1
            both = bool(self.accepted) and self.polls > self.after
            if url.startswith("http://a") and not both:
                return 200, {"communities": []}
            return 200, {"communities": [{"community_id": ROOM, "member_count": 2 if both else 1,
                                          "is_pair_room": url.startswith("http://b")}]}
        return 500, {}


def test_the_invitee_accepts_once_and_both_are_waited_for(monkeypatch):
    node = _E2Seat()
    monkeypatch.setattr(tn, "http", node)
    monkeypatch.setattr(tn, "time", _Clock())
    local, remote = _e2_pair()
    row = tn.seat_both(remote, local, ROOM, 150, log=lambda m: None)
    assert node.accepted == [f"http://a/v1/self/invites/{ROOM}/accept"], "accepted once, on the invitee"
    assert row["member_count"] == 2 and row["is_pair_room"] is False


def test_a_room_that_never_seats_both_is_a_named_unavailable(monkeypatch):
    monkeypatch.setattr(tn, "http", _E2Seat(after=10**9))
    monkeypatch.setattr(tn, "time", _Clock())
    local, remote = _e2_pair()
    with pytest.raises(tn.FixtureUnavailable, match="never seated both people within 150s.*accepted"):
        tn.seat_both(remote, local, ROOM, 150, log=lambda m: None)


def test_an_invitation_that_never_arrives_is_said_so(monkeypatch):
    monkeypatch.setattr(tn, "http", _E2Seat(invites=False))
    monkeypatch.setattr(tn, "time", _Clock())
    local, remote = _e2_pair()
    with pytest.raises(tn.FixtureUnavailable, match="no invitation at GET /v1/self/invites"):
        tn.seat_both(remote, local, ROOM, 150, log=lambda m: None)


def test_a_refused_accept_carries_the_nodes_answer(monkeypatch):
    monkeypatch.setattr(tn, "http", _E2Seat(accept=(409, {"reason_id": "membership.proposal_closed", "error": "closed"})))
    monkeypatch.setattr(tn, "time", _Clock())
    local, remote = _e2_pair()
    with pytest.raises(tn.FixtureUnavailable, match="accept answered 409 membership.proposal_closed"):
        tn.seat_both(remote, local, ROOM, 150, log=lambda m: None)


def test_a_row_with_no_body_is_held_not_read():
    msgs = [{"attestation_id": "att-0", "body": "earlier", "unopened_reason": None},
            {"attestation_id": "att-1", "body": None, "unopened_reason": "malformed_body", "dimension": "chat:message:v1"}]
    assert tn.read_of(msgs, "att-1") == (True, "", "malformed_body")
    assert tn.read_of(msgs, "att-0") == (True, "earlier", "")
    assert tn.read_of(msgs, "att-9") == (False, "", "")
    assert tn.read_of(None, "att-1") == (False, "", "")


class _E2Mesh:
    """Two 0.6 nodes end to end for `seed`: `message` is the row the leg's node
    serves for what the peer sent (None: it never crosses)."""

    def __init__(self, message):
        self.message, self.calls = message, []
        self.contacts = {"http://a": [], "http://b": []}
        self.accepted = False
        self.linked = True

    def __call__(self, method, url, token=None, body=None, timeout=0):
        host, path = url[:8], url[8:]
        me, other = ("local", "peer") if host == "http://a" else ("peer", "local")
        self.calls.append((method, host, path))
        if path == "/v1/federation/conformance":
            return 200, {"features": ["chat:call"], "edition": 2}
        if path == "/v1/federation/announce":
            return 200, {"bundle": [{"role": "owner_key", "key_id": URN + f"{me}-user"}]}
        if path == "/v1/federation/self-key-record":
            return 200, {**E2_RECORD, "key_id": URN + f"{me}-node"}
        if path == "/v1/federation/peers":
            # The LIST is the link test; the by-key route is not asked on edition 2.
            return 200, {"peers": [{"key_id": URN + f"{other}-node"}] if self.linked else [], "total": int(self.linked)}
        assert not path.startswith("/v1/federation/peers/"), "the by-key route is not a link test"
        if path == "/v1/self/contact-code":
            return 200, {"code": f"CIRIS-V4-{me.upper()}", "format": "fedcode-e2", "included_nodes": [{"dial_hints": 1}]}
        if path == "/v1/contacts" and method == "POST":
            assert body == {"key_id": f"CIRIS-V4-{other.upper()}"}
            self.contacts[host].append({"key_id": URN + f"{other}-user", "kind": "user"})
            return 200, {"contact": True, "kind": "user", "key_id": URN + f"{other}-user"}
        if path == "/v1/contacts":
            return 200, {"contacts": self.contacts[host]}
        if path == "/v1/chat":
            assert host == "http://b", "the PEER founds the room"
            return 200, INVITED
        if path == "/v1/self/invites":
            return 200, ({"invites": []} if self.accepted else INVITES)
        if path == f"/v1/self/invites/{ROOM}/accept":
            self.accepted = True
            return 200, {"state": "accepted"}
        if path == "/v1/communities":
            n = 2 if self.accepted else 1
            return 200, {"communities": [{"community_id": ROOM, "member_count": n, "is_pair_room": True,
                                          "chat_with": URN + f"{other}-user"}] if (self.accepted or me == "peer") else []}
        if path == f"/v1/chat/{ROOM}/messages" and method == "POST":
            assert self.accepted, "the peer spoke before both were seated"
            return 200, {"attestation_id": "att-1"}
        if path == f"/v1/chat/{ROOM}/messages":
            return 200, {"ready": True, "messages": [self.message] if self.message else []}
        return 500, {"error": f"unexpected {method} {path}"}


def _seed_e2(monkeypatch, message):
    mesh = _E2Mesh(message)
    monkeypatch.setattr(tn, "http", mesh)
    monkeypatch.setattr(tn, "time", _Clock())
    v = tn.seed(tn.Party("local", "http://a", "ta"), tn.Party("peer", "http://b", "tb"),
                message="hello", log=lambda m: None)
    return mesh, v


def test_edition_2_seeds_by_code_invitation_and_a_message_that_opens(monkeypatch):
    mesh, v = _seed_e2(monkeypatch, {"attestation_id": "att-1", "body": "hello", "unopened_reason": None})
    assert v.message_arrived and v.room_id == ROOM and v.contact_via == "code"
    assert (v.peer_key_id, v.local_key_on_peer) == (URN + "peer-user", URN + "local-user")
    assert (v.peer_node_key_id, v.local_node_key_id) == (URN + "peer-node", URN + "local-node")
    assert v.as_vars()["MESSAGE_ATTESTATION_ID"] == "att-1" and v.as_vars()["PEER_KEY_ID"] == URN + "peer-user"
    paths = [p for _, _, p in mesh.calls]
    assert "/v1/federation/peering" not in paths, "0.6 peering takes a 0.5 record the node no longer serves"
    assert "/v1/federation/self-transport-destination" not in paths
    assert "/v1/contacts/requests" not in paths, "503 contacts.store_unavailable on 0.6"


def test_edition_2_a_message_that_does_not_open_fails_with_its_unopened_reason(monkeypatch):
    with pytest.raises(tn.FixtureUnavailable, match="did not open there in 120s: body is null, "
                                                    "unopened_reason=malformed_body"):
        _seed_e2(monkeypatch, {"attestation_id": "att-1", "body": None, "unopened_reason": "malformed_body"})


def test_edition_2_a_message_that_never_crosses_is_said_so(monkeypatch):
    with pytest.raises(tn.FixtureUnavailable, match="is not in the leg's node's GET .* it did not cross"):
        _seed_e2(monkeypatch, None)


def test_a_0_5_pair_is_still_seeded_the_0_5_way(monkeypatch):
    """No `edition` member: announce, self-key-record with `record`, PEERING —
    the first calls of the seeding this file has always pinned."""
    calls = []

    def fake_http(method, url, token=None, body=None, timeout=0):
        host, path = url[:8], url[8:]
        calls.append((method, host, path))
        if path == "/v1/federation/conformance":
            return 200, {"features": ["chat:call"]}
        if path == "/v1/federation/announce":
            return 200, {"bundle": [{"role": "owner_key", "key_id": "o-" + host[-1]}]}
        if path == "/v1/federation/self-key-record":
            return 200, {"record": {"key_id": "n-" + host[-1]}, "signature": "S"}
        if path == tn.TRANSPORT_ROUTE:
            return 200, ROW
        if path == "/v1/federation/peering":
            raise RuntimeError("far enough")
        return 500, {}

    monkeypatch.setattr(tn, "http", fake_http)
    with pytest.raises(RuntimeError, match="far enough"):
        tn.seed(tn.Party("local", "http://a", "ta"), tn.Party("peer", "http://b", "tb"), log=lambda m: None)
    assert ("POST", "http://a", "/v1/federation/peering") in calls
    assert not any(p == "/v1/self/invites" for _, _, p in calls)


NO_MESH_LINE = ('\x1b[2m2026-12-05T22:15:11.667652Z\x1b[0m \x1b[31mERROR\x1b[0m ciris_server::compose: mesh: host-side start '
                'step failed; the node runs without a mesh error="reticulum layer: link: layer failure: node start: '
                'I/O error: Address already in use (os error 98)"')


def test_a_node_that_says_it_runs_without_a_mesh_is_found_in_its_log():
    said = tn.mesh_failure("INFO compose phase\n" + NO_MESH_LINE + "\nINFO read_api_bind\n")
    assert "Address already in use" in said and "\x1b" not in said
    assert tn.mesh_failure("INFO mesh started (edge 47) listen=Some(127.0.0.1:5242)\n") == ""


def _peer_node(tmp_path, monkeypatch, log_text, held=(), health=None):
    node = tn.PeerNode(_spec(tmp_path), tmp_path / "work")
    held = list(held)
    started = []

    class FakeProc:
        pid = 4242424

    def fake_popen(cmd, stdout=None, **kw):
        stdout.write(log_text.encode()); stdout.flush()
        started.append(True)
        return FakeProc()

    # Nothing answers before the start; after it, /health answers `health` (None: no body, as before).
    monkeypatch.setattr(tn, "http", lambda *a, **k: (200, health) if started and health is not None else (0, {}))
    monkeypatch.setattr(tn, "port_held", lambda h, p: bool(held and held.pop(0)))
    monkeypatch.setattr(tn, "time", _Clock())
    monkeypatch.setattr(tn.PeerNode, "_run", lambda self, cmd, what, timeout=0: "")
    monkeypatch.setattr(tn.subprocess, "Popen", fake_popen)
    monkeypatch.setattr(tn, "wait_healthy", lambda *a, **k: None)
    return node


def test_a_peer_that_boots_without_a_mesh_is_a_named_unavailable(tmp_path, monkeypatch):
    node = _peer_node(tmp_path, monkeypatch, NO_MESH_LINE + "\n")
    with pytest.raises(tn.FixtureUnavailable, match="started without a mesh.*Address already in use"):
        node.start()


def test_a_peer_with_a_mesh_starts(tmp_path, monkeypatch):
    node = _peer_node(tmp_path, monkeypatch, "INFO mesh started (edge 47)\n", held=[True, False, False, False])
    node.start()  # waited out a transport port held for two looks


def test_health_saying_mesh_down_is_a_named_unavailable_without_any_log_line(tmp_path, monkeypatch):
    node = _peer_node(tmp_path, monkeypatch, "INFO read_api_bind\n", health={"status": "ok", "mesh": "down"})
    with pytest.raises(tn.FixtureUnavailable, match='started without a mesh.*GET /health says mesh: "down"'):
        node.start()


def test_health_saying_mesh_up_outranks_an_old_log_line(tmp_path, monkeypatch):
    # The log is appended to across restarts: a line from an earlier boot is not this boot's verdict.
    node = _peer_node(tmp_path, monkeypatch, NO_MESH_LINE + "\n", health={"status": "ok", "mesh": "up"})
    node.start()


def test_a_transport_port_that_stays_held_is_refused_before_boot(tmp_path, monkeypatch):
    node = _peer_node(tmp_path, monkeypatch, "", held=[True] * 100)
    with pytest.raises(tn.FixtureUnavailable, match=r"still listens on the peer's port\(s\) \[5242, 5243\]"):
        node.start()


# ── a peer the server never seats is thrown away, counted, and said ─────────


def _retry_rig(monkeypatch, tmp_path, outcomes):
    """A TwoNodeFixture whose `seed` answers `outcomes` in order; returns what it started."""
    import atexit
    seen = {"keys": [], "stopped": 0}

    class FakeNode:
        def __init__(self, spec, work):
            self.log = tmp_path / "peer.log"
            seen["keys"].append(spec.key_id)
        def start(self): self.log.write_text("log", encoding="utf-8")
        def claim(self): return object()
        def stop(self, keep_home=False):
            seen["stopped"] += 1
            seen.setdefault("kept", []).append(keep_home)

    def seed(*a, **k):
        got = outcomes.pop(0)
        if isinstance(got, Exception):
            raise got
        return got

    monkeypatch.setattr(tn, "PeerNode", FakeNode)
    monkeypatch.setattr(tn, "resolve_binary", lambda b: b)
    monkeypatch.setattr(tn, "login", lambda *a, **k: "tok")
    monkeypatch.setattr(tn, "seed", seed)
    monkeypatch.setattr(atexit, "register", lambda f: None)
    return tn.TwoNodeFixture(tmp_path / "ciris-server", tmp_path), seen


def test_a_peer_never_seated_fails_the_fixture_at_once_and_is_kept(monkeypatch, tmp_path):
    """Not retried: a person who hits this has a dead chat. The peer's home and log stay for the server."""
    fx, seen = _retry_rig(monkeypatch, tmp_path, [
        tn.NeverSeated("the pair room group-x never seated both people within 150s"),
        tn.FixtureValues(peer_key_id="p")])
    (tmp_path / "home").mkdir()
    with pytest.raises(tn.NeverSeated, match="group-x never seated"):
        fx.up()
    assert len(seen["keys"]) == 1, "a second peer was stood up"
    assert seen["kept"] == [True], "the never-seated peer's home was deleted"
    assert (tmp_path / "peer.never-seated.log").exists() and (tmp_path / "home.never-seated").is_dir()


def test_any_other_refusal_fails_the_same_way_without_a_second_peer(monkeypatch, tmp_path):
    fx, seen = _retry_rig(monkeypatch, tmp_path, [tn.FixtureUnavailable("POST /v1/contacts answered 400"),
                                                  tn.FixtureValues(peer_key_id="p")])
    with pytest.raises(tn.FixtureUnavailable, match="answered 400"):
        fx.up()
    assert len(seen["keys"]) == 1


def test_the_seating_timeout_is_the_named_failure(monkeypatch):
    monkeypatch.setattr(tn, "seated", lambda party, room: {})
    monkeypatch.setattr(tn, "http", lambda *a, **k: (200, {"invites": []}))
    monkeypatch.setattr(tn.time, "sleep", lambda s: None)
    with pytest.raises(tn.NeverSeated, match="never seated both people"):
        tn.seat_both(tn.Party("peer", "http://b", "tb"), tn.Party("local", "http://a", "ta"), "group-x",
                     wait=0.0, log=lambda m: None)
