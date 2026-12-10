"""What the engine drives through, as protocols, and the one place a host plugs its implementations in.

The engine (harness_config.ENGINE_MODULES) never imports a host module. It asks this module for what it needs:

  Screen         one running app's automation server: press, type, read what is drawn, say which screen it is on.
                 This repo's is `testing.driver.TestAutomationServer`.
  Navigator      reach a named screen on a Screen (this repo's walks `nav_map` with `run_flows.navigate`).
  NodeReader     read a node over its HTTP API: sign in, GET a route, observe links, sign out (post-conditions).
                 The default, `card_drive.HttpNodeReader`, speaks the CIRIS node's routes with the standard library.
  Executor       one device of a dial, as the coordinator sees it: hello, execute a step, stop. An app driven through
                 a Screen (`card_coordinator.LocalExecutor`), a device on another machine (`RemoteExecutor`), and a
                 device that is a bare HTTP API (`api_device.ApiDevice`) are all executors.
  Rendezvous     the coordinator's mailbox to remote workers (`card_coordinator.*Rendezvous`).
  ReachProvider  how a dial's nodes are started so that they reach each other (`card_reach`).
  PlatformHost   one app brought up on one runner: boot, install, node, launch, health, entry, teardown, in the
                 engine's order and limits (`platform_leg`). This repo's is `testing/gate/platform_host.py`.

A host registers its implementations with `register(...)`, from the module its manifest names as `adapters`
(this repo's is `testing/gate/host_adapters.py`). `host()` imports that module by name the first time it is asked,
so a consumer that never runs a UI device never needs a UI adapter, and a missing one fails by name.
"""

from __future__ import annotations

import importlib
from dataclasses import dataclass
from typing import Any, Callable, Iterable, Optional, Protocol, runtime_checkable

from ciris_harness import harness_config as hc


# ─── the protocols ───────────────────────────────────────────────────────────

@runtime_checkable
class Element(Protocol):
    """One thing drawn: its test tag, its text, and what a text input holds (None for anything else)."""
    test_tag: str
    text: Optional[str]
    input_value: Optional[str]


@runtime_checkable
class Screen(Protocol):
    def tree(self) -> Iterable[Element]: ...
    def click(self, tag: str) -> Any: ...
    def input(self, tag: str, text: str) -> Any: ...
    def scroll_to(self, tag: str, direction: str = "down") -> Any: ...
    def inject_file(self, name: str, media_type: str, data: bytes, target: str = "files") -> Any: ...
    def screen(self) -> str: ...
    def state(self) -> dict: ...


@runtime_checkable
class Navigator(Protocol):
    def __call__(self, drv: Screen, other: dict) -> Optional[str]:
        """Reach `other["screen"]`; None when there, else why not."""


@runtime_checkable
class NodeReader(Protocol):
    def login(self, node_url: str, username: str, password: str) -> Optional[str]: ...
    def get(self, url: str, token: Optional[str] = None) -> tuple: ...
    def call(self, method: str, url: str, token: Optional[str] = None, body: Optional[dict] = None) -> tuple: ...
    def direct_links(self, node_url: str, token: Optional[str] = None) -> Optional[int]: ...
    def sign_out(self, node_url: str, token: Optional[str]) -> dict: ...


@runtime_checkable
class Executor(Protocol):
    def hello(self, timeout: float) -> dict: ...
    def execute(self, step: Any, values: dict, op: str = "do") -> dict:
        """{"ok": True, "read": {...}} (op `do`), {"ok": True, "text": "..."} (op `text`), or {"ok": False, "failure"}."""
    def stop(self) -> None: ...


@runtime_checkable
class Rendezvous(Protocol):
    def put(self, key: str, doc: dict) -> None: ...
    def get(self, key: str, timeout: float = 0.0) -> Optional[dict]: ...


@runtime_checkable
class ReachProvider(Protocol):
    name: str
    def starts(self, devices: dict, home: str, base_port: int) -> list: ...


class HarnessFailure(RuntimeError):
    """The failure type when the host registers none: the run could not be established, and the message says why."""


# ─── the host's implementations ──────────────────────────────────────────────

@dataclass
class Host:
    name: str = "none"
    #: base URL -> a Screen (an app's automation server)
    screen: Optional[Callable[[str], Screen]] = None
    #: has_agent -> a Navigator
    navigator: Optional[Callable[[bool], Navigator]] = None
    #: what `first_run.establish` raises; a host's session fixture catches its own type
    failure: type = HarnessFailure
    #: None: the engine's own HTTP reader
    node_reader: Optional[NodeReader] = None
    #: (device, Screen, path) -> bool: a still of a device whose Screen has no `screenshot` (stills.py)
    still: Optional[Callable[[str, Any, str], bool]] = None
    #: platform name -> a platform_leg.PlatformHost (the platform job's bring-up, H11)
    platform: Optional[Callable[[str], Any]] = None


_HOST: Optional[Host] = None
_LOADED_FOR: Optional[str] = None


def register(name: str, **parts) -> Host:
    """A host's adapters module calls this once. Unknown parts are refused by name."""
    global _HOST
    unknown = set(parts) - {"screen", "navigator", "failure", "node_reader", "still", "platform"}
    if unknown:
        raise hc.HarnessError(f"harness_ports.register: unknown part(s) {sorted(unknown)}")
    _HOST = Host(name=name, **parts)
    return _HOST


def reset() -> None:
    """Forget the registered host (tests)."""
    global _HOST, _LOADED_FOR
    _HOST, _LOADED_FOR = None, None


def host(cfg: Optional[hc.HarnessConfig] = None) -> Host:
    """The registered host. The first time, with none registered, the configuration's `adapters` module is
    imported and its `register_host()` called (a module the interpreter already holds is not re-run, so the call
    is explicit)."""
    global _LOADED_FOR
    if _HOST is None and _LOADED_FOR is None:
        try:
            cfg = cfg or hc.current()
        except hc.HarnessError:
            cfg = None
        if cfg is not None and cfg.adapters:
            _LOADED_FOR = cfg.adapters
            mod = importlib.import_module(cfg.adapters)
            fn = getattr(mod, "register_host", None)
            if fn is None:
                raise hc.HarnessError(f"the adapters module {cfg.adapters} has no register_host()")
            fn()
    return _HOST or Host()


def need(part: str, cfg: Optional[hc.HarnessConfig] = None):
    """A part the run cannot do without (a Screen factory to drive an app); a HarnessError naming it when absent."""
    h = host(cfg)
    v = getattr(h, part)
    if v is None:
        raise hc.HarnessError(f"this run needs a `{part}` adapter, and the host `{h.name}` registers none "
                              "(the manifest's `adapters` module calls harness_ports.register)")
    return v


def failure_type(cfg: Optional[hc.HarnessConfig] = None) -> type:
    """The host's failure type, or HarnessFailure. Never raises: establishing a session must fail as itself."""
    try:
        return host(cfg).failure
    except Exception:  # noqa: BLE001 — an adapter that does not import still lets the run fail by name
        return HarnessFailure
