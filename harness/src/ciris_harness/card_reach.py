"""How the nodes of a dial reach each other: a REACHABILITY PROVIDER, and the manners of a test run.

    python3 -m ciris_harness.first_run reach --provider local --devices a,b,c,d,e --home /tmp/dial  # what to start

Two providers are built in, and a host may register more (`register_provider`, a `harness_ports.ReachProvider`:
a `name` and `starts(devices, home, base_port)`); a dial's `reach:` names one of `provider_names()`. CIRISEdge's
seeded in-process link layer is the worked example of a registered one (EXTRACTION.md).

  canonical  (the default) nodes start the way a shipped install starts, with NOTHING special for a test: no
             `--bootstrap`, so the dial set is the canonical seats of the genesis in force (CIRISServer
             src/compose.rs:754-767, persist Engine::canonical_bootstrap_hints engine.rs:7533-7553), and the
             direct-link facilitator is the first of them (src/mesh_runtime.rs:527-561), with punching on by
             default on desktop, Android and iOS (nothing in `direct_settings` reads the platform). Phones are never
             transport nodes (src/compose.rs:965-969) and still propose and accept direct links. Devices on three
             GitHub runners reach each other through the canonical and upgrade to a punched link where the NATs let
             them. Ruling relayed by the coordinator as Eric's (2026-12-10); see the report.
  local      every node on one machine: one extra ciris-server is the relay (a transport node, as the server's
             native harness uses its "canonical", harness/native/mesh.py:5-17) on loopback, and every node starts
             with `--bootstrap 127.0.0.1:<relay>` (src/lib.rs:682-695 with src/compose.rs:751-753: the override is
             the whole dial set, no canonical hints) and `CIRIS_DIRECT_LINK_FACILITATOR` naming the relay. Nothing
             leaves the machine. This is how the runner is developed and proven here.

WHO STARTS THE NODE. The desktop app starts its own as `ciris-server --home <home>` and nothing else
(client/shared/src/desktopMain/.../PythonRuntime.desktop.kt:433-435, :711-715): shipped, canonical. Android and iOS
start the agent runtime, whose node is served with no listen and no bootstrap (CIRISAgent node_fold.py:492): canonical
too (not verified against the exact shipped mobile revision). The five-platform workflow today starts the leg's node
itself with `--bootstrap none` (.github/actions/ciris-node/action.yml:137, guarded by testing/test_node_guard.py:86-93)
and points the app at it; `canonical` needs that one argument gone (outside this module; see the report), `local`
needs it to name the run's relay.

Alternatives not taken (one line, as asked): a private overlay network for the runners (Tailscale-style, needs an
account and a secret) and a CIRIS-owned public test relay (an `lnsd` or a server node with a non-production root).

MANNERS, because under `canonical` test devices join the real network:
  * every test device is named as a test: `qa-<run>-<platform>-<device>` (the YOU step's device label, and
    `POST /v1/self/occurrence/label`, self-scoped, 64 characters, src/self_devices.rs:17-22);
  * a run never opens more devices than its dial names (the coordinator refuses a plan that names a device with
    no executor, and the dial is the only source of devices);
  * every device says `visible:` in the dial; the default for a test device is NOT visible: relaying and punching
    do not read the announce (no check found; the person's own devices may go direct, edge
    store_port/persist.rs:2035-2040), and the add-device code does not need it (src/add_device.rs:514-540);
  * at the end of a run each device signs out (`POST /v1/auth/logout`, src/auth/session.rs:1358). Releasing a
    device (`POST /v1/self/nodes/{id}/release`) is HELD until a quorum of the person's devices lands it
    (src/device_release.rs:3-11), so a run that wants it must drive that quorum; this module does not.
  * what a run LEAVES on the network that no route removes: the person's key:record, each node's route and
    occurrence rows, the owner binding at federation scope when announced (no un-announce route exists), the
    revocation and withdrawal rows a cleanup writes (append-only), and sealed mail forwarders hold for up to
    7,200 s (edge wire/mailbox.rs:84-86). Whether a canonical ever drops them was not established.
"""

from __future__ import annotations

import json
import urllib.error
import urllib.request
from dataclasses import dataclass, field

PROVIDERS = ("canonical", "local")
#: The relay's ports under `local` (transport node; the facilitator answers on the same port over UDP, +1 observer).
LOCAL_RELAY_PORT = 4900


def test_name(run: str, platform: str, device: str) -> str:
    """The name a test device carries everywhere it can: marks the run, the platform and the dial's device."""
    return f"qa-{run}-{platform}-{device}"[:64]


@dataclass
class NodeStart:
    """How one device's node is started under a provider: arguments and environment, nothing hidden."""
    device: str
    args: list[str] = field(default_factory=list)
    env: dict[str, str] = field(default_factory=dict)
    note: str = ""


class ReachError(ValueError):
    pass


#: name -> a registered provider (not built in)
_REGISTERED: dict = {}


def register_provider(provider) -> None:
    """Add a reachability provider (a `harness_ports.ReachProvider`). A built-in name cannot be taken."""
    name = getattr(provider, "name", None)
    if not isinstance(name, str) or not name or name in PROVIDERS:
        raise ReachError(f"a registered provider has its own name (not one of {PROVIDERS}), not {name!r}")
    if not callable(getattr(provider, "starts", None)):
        raise ReachError(f"provider {name}: has no starts(devices, home, base_port)")
    _REGISTERED[name] = provider


def unregister_provider(name: str) -> None:
    _REGISTERED.pop(name, None)


def provider_names() -> tuple:
    return PROVIDERS + tuple(sorted(_REGISTERED))


def starts(provider: str, devices: dict[str, dict], home: str = "/tmp/dial", base_port: int = 4910) -> list[NodeStart]:
    """The node starts for a dial's devices under `provider`. `devices` is {name: {platform}}."""
    if provider in _REGISTERED:
        out = list(_REGISTERED[provider].starts(devices, home, base_port))
        if not all(isinstance(n, NodeStart) for n in out):
            raise ReachError(f"provider {provider}: starts() returns NodeStart items")
        return out
    if provider not in PROVIDERS:
        raise ReachError(f"provider is one of {provider_names()}, not {provider!r}")
    out = []
    if provider == "local":
        relay = NodeStart("relay", ["--home", f"{home}/relay", "--listen", f"127.0.0.1:{LOCAL_RELAY_PORT}",
                                    "--bootstrap", "none"],
                          note="the run's own transport node: dials no one (`--bootstrap none`), every node dials it")
        out.append(relay)
    for i, (name, spec) in enumerate(sorted(devices.items())):
        if provider == "canonical":
            out.append(NodeStart(name, ["--home", f"{home}/{name}"],
                                 note="as shipped: no --bootstrap, the canonical seats are the dial set and the first "
                                      "is the facilitator"))
            continue
        port = base_port + 2 * i
        host = "10.0.2.2" if spec.get("platform") == "android" else "127.0.0.1"
        out.append(NodeStart(name, ["--home", f"{home}/{name}", "--listen", f"127.0.0.1:{port}",
                                    "--bootstrap", f"{host}:{LOCAL_RELAY_PORT}"],
                             {"CIRIS_DIRECT_LINK_FACILITATOR": f"{host}:{LOCAL_RELAY_PORT}"},
                             note="the Android emulator reaches the host's loopback as 10.0.2.2" if host != "127.0.0.1" else ""))
    guard(provider, out)
    return out


def guard(provider: str, nodes: list[NodeStart]) -> None:
    """Under `local`, a node without an explicit `--bootstrap` would dial the canonical seats (compose.rs:754-767):
    refused. Under `canonical`, a node WITH one is not started as shipped: refused too."""
    for n in nodes:
        has = "--bootstrap" in n.args
        if provider == "local" and not has:
            raise ReachError(f"{n.device}: under `local` every node names its --bootstrap; without it it dials the canonical")
        if provider == "canonical" and has:
            raise ReachError(f"{n.device}: under `canonical` a node starts as shipped, with no --bootstrap")


def call(method: str, url: str, token: str | None = None, body: dict | None = None, timeout: float = 10.0):
    """(status, JSON body) of one node route; (None, why) when nothing answered."""
    req = urllib.request.Request(url, method=method, data=json.dumps(body).encode() if body is not None else None,
                                 headers={"Content-Type": "application/json",
                                          **({"Authorization": f"Bearer {token}"} if token else {})})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            raw = r.read()
            return r.status, (json.loads(raw) if raw.strip() else None)
    except urllib.error.HTTPError as e:
        return e.code, None
    except (urllib.error.URLError, TimeoutError, OSError) as e:
        return None, str(e)


def label_device(node_url: str, token: str, name: str) -> dict:
    """Mark this device as a test on the person's own devices (`device:label:v1`)."""
    status, doc = call("POST", f"{node_url.rstrip('/')}/v1/self/occurrence/label", token, {"label": name})
    return {"label": name, "status": status}


def direct_links(node_url: str, token: str | None = None) -> int | None:
    """An OBSERVATION, never a verdict: the node's count of direct links (GET /v1/federation/metrics,
    data.host.direct_links, src/federation_surface.rs:216-227). No route says per peer whether a link is relayed or
    direct; the per-link truth is in the node's log ("direct link ESTABLISHED" / "stays on the relay",
    src/mesh_runtime.rs:566-595)."""
    status, doc = call("GET", f"{node_url.rstrip('/')}/v1/federation/metrics", token)
    if status != 200 or not isinstance(doc, dict):
        return None
    host = ((doc.get("data") or doc).get("host") or {})
    v = host.get("direct_links")
    return v if isinstance(v, int) else None


def sign_out(node_url: str, token: str | None) -> dict:
    status, _ = call("POST", f"{node_url.rstrip('/')}/v1/auth/logout", token, {})
    return {"signed_out": status is not None and status < 400, "status": status}
