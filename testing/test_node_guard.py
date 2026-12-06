"""The node guard: ports free before a start, a mesh after it. No node, no network
except one loopback socket this test opens itself."""
from __future__ import annotations

import pathlib
import socket

from testing.gate import node_guard as ng

ROOT = pathlib.Path(__file__).resolve().parents[1]
NO_MESH_LINE = ('\x1b[2m2026-12-05T22:15:11.667652Z\x1b[0m \x1b[31mERROR\x1b[0m ciris_server::compose: mesh: host-side '
                'start step failed; the node runs without a mesh error="reticulum layer: link: layer failure: '
                'node start: I/O error: Address already in use (os error 98)"')


def test_the_no_mesh_line_is_found_and_its_colour_codes_dropped():
    said = ng.mesh_failure("INFO compose phase\n" + NO_MESH_LINE + "\nINFO read_api_bind\n")
    assert said.endswith('Address already in use (os error 98)"') and "\x1b" not in said


def test_a_log_with_a_mesh_says_nothing():
    assert ng.mesh_failure("INFO mesh started (edge 47) listen=Some(0.0.0.0:4242) bootstrap=0\n") == ""


def test_the_cli_fails_a_meshless_log_and_passes_a_meshed_one(tmp_path, capsys):
    bad, good = tmp_path / "bad.log", tmp_path / "good.log"
    bad.write_text(NO_MESH_LINE + "\n", encoding="utf-8")
    good.write_text("INFO mesh started (edge 47)\n", encoding="utf-8")
    assert ng.main(["mesh", "--log", str(bad)]) == 1
    assert "WITHOUT A MESH" in capsys.readouterr().err
    assert ng.main(["mesh", "--log", str(good)]) == 0


def test_a_log_that_cannot_be_read_is_not_a_pass(tmp_path, capsys):
    assert ng.main(["mesh", "--log", str(tmp_path / "absent.log")]) == 1
    assert "cannot be read" in capsys.readouterr().err


def test_a_listening_port_is_held_and_a_closed_one_is_free():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        s.listen(1)
        port = s.getsockname()[1]
        assert ng.port_held("127.0.0.1", port)
    assert not ng.port_held("127.0.0.1", port)


def test_the_wait_ends_when_the_ports_free_up_and_names_the_ones_that_do_not():
    t = [0.0]
    looks = {4242: 3, 4243: 0}      # 4242 is held for three looks, 4243 never

    def held(host, port):
        looks[port] -= 1
        return looks[port] >= 0

    assert ng.wait_ports_free("127.0.0.1", [4242, 4243], 60, held=held, clock=lambda: t[0],
                              sleep=lambda s: t.__setitem__(0, t[0] + s)) == []
    assert t[0] == 3.0
    assert ng.wait_ports_free("127.0.0.1", [4242, 4243], 5, held=lambda h, p: p == 4242, clock=lambda: t[0],
                              sleep=lambda s: t.__setitem__(0, t[0] + s)) == [4242]


def test_the_nodes_own_answer_decides_and_the_log_is_the_fallback():
    # ciris-server e06b8e71: /health carries `mesh`; the 0.6.0 wheel before it does not.
    assert ng.mesh_verdict({"status": "ok", "mesh": "up"}, NO_MESH_LINE) == ""
    down = ng.mesh_verdict({"status": "ok", "mesh": "down"}, NO_MESH_LINE)
    assert down.startswith('GET /health says mesh: "down"') and "Address already in use" in down
    assert ng.mesh_verdict({"status": "ok", "mesh": "down"}, "") == 'GET /health says mesh: "down"'
    assert "Address already in use" in ng.mesh_verdict({"status": "ok"}, NO_MESH_LINE)   # no member: the log
    assert "Address already in use" in ng.mesh_verdict(None, NO_MESH_LINE)                # no answer: the log
    assert ng.mesh_verdict({"status": "ok"}, "INFO mesh started\n") == ""
    assert ng.health_mesh({"mesh": "sideways"}) == ""  # a value nobody defined is not an answer


def test_the_mesh_cli_reads_health_when_given_a_url(tmp_path, monkeypatch, capsys):
    log = tmp_path / "node.log"; log.write_text("INFO read_api_bind\n", encoding="utf-8")
    monkeypatch.setattr(ng, "read_health", lambda url, timeout=5.0: {"mesh": "down"})
    assert ng.main(["mesh", "--log", str(log), "--health", "http://127.0.0.1:4243/health"]) == 1
    assert "WITHOUT A MESH" in capsys.readouterr().err
    monkeypatch.setattr(ng, "read_health", lambda url, timeout=5.0: {"mesh": "up"})
    assert ng.main(["mesh", "--log", str(log), "--health", "http://127.0.0.1:4243/health"]) == 0
    assert 'mesh: "up"' in capsys.readouterr().out


def test_the_node_action_waits_for_its_ports_dials_nobody_and_checks_its_mesh():
    """The composite action is shell, so what is pinned is that it asks the two
    questions through the guard, in order around the start, and starts the node
    with `--bootstrap none`."""
    body = (ROOT / ".github/actions/ciris-node/action.yml").read_text(encoding="utf-8")
    free = body.index('testing.gate.node_guard ports-free --port "$edge" --port "$read_port"')
    start = body.index('"$bin" --home "$home" --bootstrap none')
    # The port is a parameter and its default is the node's own: no --listen unless it is moved.
    assert 'edge="${CIRIS_NODE_EDGE_PORT:-4242}"' in body and 'default: "4242"' in body
    assert '[ "$edge" = "4242" ] || listen=(--listen "127.0.0.1:$edge")' in body
    mesh = body.index('testing.gate.node_guard mesh --log "$CIRIS_NODE_LOG" --health "$url"')
    assert free < start < mesh
    # The mesh question is asked on the path that reports the node as serving, before `exit 0`.
    assert mesh < body.index("exit 0", start)


def test_every_node_start_under_the_gate_names_its_dial_set():
    for name in ("two_node.py", "node_fixture.py"):
        assert '"--bootstrap"' in (ROOT / "testing/gate" / name).read_text(encoding="utf-8"), name
