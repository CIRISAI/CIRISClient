"""Where the card runner finds what it runs: one configuration object, and no implicit repo root.

    cfg = HarnessConfig.resolve()                         # the manifest found from the working directory up
    cfg = HarnessConfig.resolve(manifest="ciris-harness.json", cards="FSD/CSD")   # an argument beats the manifest

A consuming repository commits `ciris-harness.json` at its root (CIRISClient's is the worked example). Every member is
resolved, in order, from: an explicit argument, the manifest, then the environment (`CIRIS_HARNESS_<MEMBER>`, upper
case). Paths in the manifest are relative to the manifest's directory; paths from an argument or the environment
are relative to the working directory. The manifest is found from `manifest=`, else `$CIRIS_HARNESS_MANIFEST`, else
the first `ciris-harness.json` in the working directory or one of its parents (as git finds `.git`); nothing is ever
derived from where this file sits.

The manifest is validated strictly: an unknown member, a member of the wrong type, or a path that does not exist
fails loudly by name, because a misspelt key that is silently ignored is a run against the wrong cards.

TWO VERSIONS. `"harness": 1` is read exactly as before: `host`, `cards`, `registry` and `card_model` are required,
and only the version-1 members are known. `"harness": 2` requires only `host`: the card members are needed only by
a command that plans cards (`need_cards()`, which names every one missing), so a consumer with no cards (the
server's suites, edge, RATCHET) loads a configuration without vendoring the client's. Version 2 adds the flat path
members in `V2_MEMBERS`; naming one in a version-1 manifest fails by name and says to bump the version.

THE ENGINE. `ENGINE_MODULES` below is the `ciris_harness` package, module for module. The layering tests
(the package's tests/test_layering.py, and CIRISClient's testing/test_harness_layering.py) hold each of them to
imports of the standard library, PyYAML and each other, and the package to exactly this list.
"""

from __future__ import annotations

import json
import os
import subprocess
from dataclasses import dataclass, field
from pathlib import Path

#: The engine: these modules are the `ciris_harness` package, and nothing else is.
ENGINE_MODULES = (
    "harness_config",     # this file: the configuration, the manifest, the engine list
    "harness_ports",      # the protocols the engine drives through, and the registry hosts plug into
    "csd_engine",         # the card loader and the state explorer, the only door to check_csd5
    "card_plan",          # the planner over the explorer
    "card_drive",         # the driver of one device
    "card_dial",          # dials: several devices
    "card_coordinator",   # one coordinator, executors, rendezvous
    "card_reach",         # reachability providers
    "case_proxy",         # fault injection in front of a node
    "api_device",         # a device that is a bare HTTP API, not an app
    "run_record",         # the seeded, replayable run record
    "first_run",          # the CLI, and the five-platform entry `establish`
    "components",         # components to exact identities (server, agent, client, edge), for the record
    "run_spec",           # the versioned run spec: a dial, extended (display names, stills)
    "capped",             # the cap: mesh time clamped to 60, the mesh clock and watchdog, identity TTL, job timeout
    "resolve",            # the reusable workflow's `resolve` job
    "mesh",               # the bodies of the `gate`, `mesh` and `platform` jobs, each writing a record
    "teardown",           # the `if: always()` teardown: sign out, stop process groups, delete homes
    "verdict",            # the `verdict` job: merge records into one of the four statuses
    "stills",             # stills at named moments, through the Screen seam, with a manifest beside the record
    "platform_leg",       # the platform port: one app up on one runner, in the engine's order and limits (H11)
    "fetch_retry",        # retry-on-fetch: a build retried only when it failed to fetch (packaging/gradle_retry.sh)
    "suite",              # the suite port: a consumer's command run against the pinned components, its report ingested
    "install",            # the resolved components installed on a runner (venvs), checked against the decision
    "native",             # the native provider: ciris-server nodes on loopback from a topology; ports; the schedule
    "roll",               # mode roll: the long jump (a from-version's home booted by the to-version)
    "peer_churn",         # the seat_peer_memory case: throwaway peers against one seat, its heap read (CIRISEdge#1117)
)
#: The package the engine modules live in.
ENGINE_PACKAGE = "ciris_harness"

MANIFEST_NAME = "ciris-harness.json"
#: The manifest versions this engine reads; the last is the current one.
MANIFEST_VERSIONS = (1, 2)
MANIFEST_VERSION = MANIFEST_VERSIONS[-1]
ENV_PREFIX = "CIRIS_HARNESS_"

#: member -> kind. `file`/`dir` members must be one; `path` must exist as either; `module` is a dotted import name;
#: `str` is free text.
MEMBERS: dict[str, str] = {
    "host": "str",                # a name for the host repository, written into every run record
    "cards": "dir",               # the card directory (one CSD-NNN-*.md per screen)
    "registry": "file",           # ui_primitives.json, vendored from CIRISConstitution
    "card_model": "file",         # the module that holds the card loader and the explorer (check_csd5.py)
    "overlays": "dir",            # case overlays
    "destinations": "file",       # the destinations overlay (named ends and their post-conditions)
    "cases": "file",              # the generated cases (check_csd5.py --cases)
    "dials": "dir",               # dial files
    "source_root": "dir",         # the source tree the tag scan reads
    "adapters": "module",         # the host's adapters: imported by name, registers against harness_ports
    # version 2
    "runs": "dir",                # run specs (`harness_run: 1`), found by name by the workflow's `spec` input
    "topologies": "path",         # the consumer's topologies (a file, or a directory of them)
    "bindings": "file",           # routes for api devices (api_device), per instance
    "known_red": "file",          # steps or scenarios marked known red
    "log_gate": "file",           # the log gate's expected incidents and deny patterns
    "baselines": "path",          # the gate's baselines
    "strings": "file",            # the English strings the card model reads `reason:` keys from
    "namespaces": "file",         # CIRISConstitution's namespace registry
    "transitions": "file",        # CIRISConstitution's transitions.json
    "formal": "dir",              # generated TLA+ modules
    "csd4_catalog": "dir",        # the CSD/4 topology catalogue
    "csd4_requirements": "file",  # the CSD/4 requirements
    "platform_legs": "file",      # the platform legs: per platform, the build command and limits (platform_leg.py)
}
#: Members a manifest of each version knows.
V1_MEMBERS = ("host", "cards", "registry", "card_model", "overlays", "destinations", "cases", "dials", "source_root",
              "adapters")
V2_MEMBERS = tuple(m for m in MEMBERS if m not in V1_MEMBERS)
#: Members required by each version (version 2: the card members only when a command plans cards).
REQUIRED = {1: ("host", "cards", "registry", "card_model"), 2: ("host",)}
#: What a command that plans cards needs.
CARD_MEMBERS = ("cards", "registry", "card_model")
#: Members of the manifest that are not configuration.
META = {"harness", "$comment"}


class HarnessError(ValueError):
    """The configuration is incomplete or wrong; the message names the member and where it came from."""


@dataclass(frozen=True)
class HarnessConfig:
    host: str
    cards: Path | None = None
    registry: Path | None = None
    card_model: Path | None = None
    overlays: Path | None = None
    destinations: Path | None = None
    cases: Path | None = None
    dials: Path | None = None
    source_root: Path | None = None
    adapters: str | None = None
    runs: Path | None = None
    topologies: Path | None = None
    bindings: Path | None = None
    known_red: Path | None = None
    log_gate: Path | None = None
    baselines: Path | None = None
    strings: Path | None = None
    namespaces: Path | None = None
    transitions: Path | None = None
    formal: Path | None = None
    csd4_catalog: Path | None = None
    csd4_requirements: Path | None = None
    platform_legs: Path | None = None
    manifest: Path | None = None
    #: the manifest version the configuration was read as (the current one when there is no manifest)
    version: int = MANIFEST_VERSION
    #: member -> "argument" | "manifest" | "environment": where each value came from, for the run record
    origin: dict = field(default_factory=dict, compare=False, hash=False)

    # ── resolving ────────────────────────────────────────────────────────────

    @classmethod
    def resolve(cls, manifest: str | Path | None = None, env: dict | None = None, cwd: str | Path | None = None,
                search: bool = True, **given) -> "HarnessConfig":
        """Arguments first, then the manifest, then the environment. `search=False`: no manifest unless named."""
        env = dict(os.environ if env is None else env)
        cwd = Path(cwd) if cwd is not None else Path.cwd()
        unknown = set(given) - set(MEMBERS)
        if unknown:
            raise HarnessError(f"unknown harness argument(s) {sorted(unknown)}; the members are {sorted(MEMBERS)}")
        mpath = cls._find_manifest(manifest, env, cwd, search)
        doc = load_manifest(mpath) if mpath is not None else {}
        version = doc.get("harness", MANIFEST_VERSION)
        values: dict = {}
        origin: dict = {}
        for name, kind in MEMBERS.items():
            required = name in REQUIRED[version]
            if given.get(name) is not None:
                values[name], origin[name] = _value(name, kind, given[name], cwd, "argument"), "argument"
            elif name in doc:
                values[name], origin[name] = _value(name, kind, doc[name], mpath.parent, f"manifest {mpath}"), "manifest"
            elif env.get(ENV_PREFIX + name.upper()):
                values[name] = _value(name, kind, env[ENV_PREFIX + name.upper()], cwd, f"${ENV_PREFIX}{name.upper()}")
                origin[name] = "environment"
            elif required:
                where = f"the manifest {mpath}" if mpath is not None else f"any manifest (no {MANIFEST_NAME} from {cwd} up)"
                raise HarnessError(f"harness member `{name}` is not given: no argument, not in {where}, "
                                   f"and ${ENV_PREFIX}{name.upper()} is unset")
        return cls(manifest=mpath, origin=origin, version=version, **values)

    @staticmethod
    def _find_manifest(manifest, env: dict, cwd: Path, search: bool) -> Path | None:
        if manifest is not None:
            p = Path(manifest)
            p = p if p.is_absolute() else cwd / p
            if not p.is_file():
                raise HarnessError(f"the harness manifest {p} does not exist")
            return p.resolve()
        if env.get(ENV_PREFIX + "MANIFEST"):
            p = Path(env[ENV_PREFIX + "MANIFEST"])
            p = p if p.is_absolute() else cwd / p
            if not p.is_file():
                raise HarnessError(f"${ENV_PREFIX}MANIFEST names {p}, which does not exist")
            return p.resolve()
        if not search:
            return None
        for d in (cwd.resolve(), *cwd.resolve().parents):
            if (d / MANIFEST_NAME).is_file():
                return d / MANIFEST_NAME
        return None

    # ── what the runner asks of it ───────────────────────────────────────────

    def need(self, name: str) -> Path:
        """An optional path member the caller cannot do without; a HarnessError naming it when it is not set."""
        v = getattr(self, name)
        if v is None:
            raise HarnessError(f"this run needs the harness member `{name}`, and the configuration does not set it "
                               f"(manifest {self.manifest or 'none'})")
        return v

    def need_cards(self) -> None:
        """A command that plans cards needs the card members; a HarnessError naming every one that is not set."""
        missing = [m for m in CARD_MEMBERS if getattr(self, m) is None]
        if missing:
            want = ", ".join(f"`{m}`" for m in CARD_MEMBERS)
            unset = ", ".join(f"`{m}`" for m in missing)
            raise HarnessError(f"this command plans cards and needs the harness members {want}; the configuration "
                               f"does not set {unset} (manifest {self.manifest or 'none'}, harness {self.version})")

    def card_files(self, card_id: str) -> list[Path]:
        self.need_cards()
        return sorted(self.cards.glob(f"{card_id}-*.md"))

    def as_dict(self) -> dict:
        """The configuration in effect, as the run record writes it (paths relative to the manifest's directory)."""
        base = self.manifest.parent if self.manifest is not None else None

        def rel(p):
            if not isinstance(p, Path):
                return p
            if base is not None:
                try:
                    return p.resolve().relative_to(base.resolve()).as_posix()
                except ValueError:
                    pass
            return p.as_posix()
        # Version-1 members always (a record cut before version 2 compares like with like); later ones when set.
        out = {k: rel(getattr(self, k)) for k in MEMBERS if k in V1_MEMBERS or getattr(self, k) is not None}
        out["manifest"] = self.manifest.as_posix() if self.manifest is not None else None
        out["harness"] = self.version
        out["origin"] = dict(self.origin)
        return out

    def describe(self) -> str:
        """`git describe` of the tree the manifest sits in (the consumer's version a record names), or `unknown`."""
        where = self.manifest.parent if self.manifest is not None else Path.cwd()
        try:
            r = subprocess.run(["git", "describe", "--tags", "--always", "--dirty"], cwd=str(where),
                               capture_output=True, text=True, timeout=10, encoding="utf-8")
        except (OSError, subprocess.SubprocessError):
            return "unknown"
        return r.stdout.strip() or "unknown"


def load_manifest(path: Path) -> dict:
    """The manifest, validated: a JSON object, `harness` the version this engine reads, no member it does not know."""
    try:
        doc = json.loads(Path(path).read_text(encoding="utf-8"))
    except json.JSONDecodeError as e:
        raise HarnessError(f"{path}: not JSON ({e})") from None
    if not isinstance(doc, dict):
        raise HarnessError(f"{path}: a harness manifest is a JSON object")
    v = doc.get("harness")
    if isinstance(v, bool) or v not in MANIFEST_VERSIONS:
        known = " or ".join(str(x) for x in MANIFEST_VERSIONS)
        raise HarnessError(f"{path}: `harness` is {known} (the manifest versions this engine reads), not {v!r}")
    unknown = set(doc) - set(MEMBERS) - META
    if unknown:
        raise HarnessError(f"{path}: unknown member(s) {sorted(unknown)}; a manifest has {sorted(set(MEMBERS) | META)}")
    later = sorted(set(doc) & set(V2_MEMBERS)) if v == 1 else []
    if later:
        raise HarnessError(f"{path}: member(s) {later} are manifest version 2 members, and this manifest says "
                           "`harness: 1`; make it `harness: 2`")
    return doc


def _value(name: str, kind: str, raw, base: Path, where: str):
    if not isinstance(raw, (str, Path)) or not str(raw):
        raise HarnessError(f"harness member `{name}` ({where}) is a non-empty string, not {raw!r}")
    if kind == "str":
        return str(raw)
    if kind == "module":
        if not all(part.isidentifier() for part in str(raw).split(".")):
            raise HarnessError(f"harness member `{name}` ({where}) is a dotted module name, not {raw!r}")
        return str(raw)
    p = Path(raw)
    p = p if p.is_absolute() else base / p
    if kind == "dir" and not p.is_dir():
        raise HarnessError(f"harness member `{name}` ({where}) names {p}, which is not a directory")
    if kind == "file" and not p.is_file():
        raise HarnessError(f"harness member `{name}` ({where}) names {p}, which is not a file")
    if kind == "path" and not p.exists():
        raise HarnessError(f"harness member `{name}` ({where}) names {p}, which does not exist")
    return p


# ─── the configuration in effect ─────────────────────────────────────────────

_CURRENT: HarnessConfig | None = None


def current() -> HarnessConfig:
    """The configuration a run uses when none is passed: `use()`'s, else resolved once from the working directory."""
    global _CURRENT
    if _CURRENT is None:
        _CURRENT = HarnessConfig.resolve()
    return _CURRENT


def use(cfg: HarnessConfig | None) -> HarnessConfig | None:
    """Make `cfg` the configuration in effect (None: resolve again on next use). Returns the one it replaced."""
    global _CURRENT
    old, _CURRENT = _CURRENT, cfg
    return old
