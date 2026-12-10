"""Where the card runner finds what it runs: one configuration object, and no implicit repo root.

    cfg = HarnessConfig.resolve()                         # the manifest found from the working directory up
    cfg = HarnessConfig.resolve(manifest="ciris-harness.json", cards="FSD/CSD")   # an argument beats the manifest

A consuming repository commits `ciris-harness.json` at its root (this repo's is the worked example). Every member is
resolved, in order, from: an explicit argument, the manifest, then the environment (`CIRIS_HARNESS_<MEMBER>`, upper
case). Paths in the manifest are relative to the manifest's directory; paths from an argument or the environment
are relative to the working directory. The manifest is found from `manifest=`, else `$CIRIS_HARNESS_MANIFEST`, else
the first `ciris-harness.json` in the working directory or one of its parents (as git finds `.git`); nothing is ever
derived from where this file sits.

The manifest is validated strictly: an unknown member, a member of the wrong type, or a path that does not exist
fails loudly by name, because a misspelt key that is silently ignored is a run against the wrong cards.

THE ENGINE. `ENGINE_MODULES` below is the list of modules that move to CIRISHarness (EXTRACTION.md). The layering
test (`testing/test_harness_layering.py`) holds each of them to imports of the standard library, PyYAML and each
other; a module not on the list is this repository's and stays.
"""

from __future__ import annotations

import json
import os
import subprocess
from dataclasses import dataclass, field
from pathlib import Path

#: The engine: these modules are the future `ciris_harness` package, and nothing else is.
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
)
#: The package the engine modules live in, here. In CIRISHarness it is `ciris_harness`.
ENGINE_PACKAGE = "ciris_harness"

MANIFEST_NAME = "ciris-harness.json"
MANIFEST_VERSION = 1
ENV_PREFIX = "CIRIS_HARNESS_"

#: member -> (kind, required). `path`/`dir` members must exist; `module` is a dotted import name; `str` is free text.
MEMBERS: dict[str, tuple[str, bool]] = {
    "host": ("str", True),            # a name for the host repository, written into every run record
    "cards": ("dir", True),           # the card directory (one CSD-NNN-*.md per screen)
    "registry": ("file", True),       # ui_primitives.json, vendored from CIRISConstitution
    "card_model": ("file", True),     # the module that holds the card loader and the explorer (check_csd5.py)
    "overlays": ("dir", False),       # case overlays
    "destinations": ("file", False),  # the destinations overlay (named ends and their post-conditions)
    "cases": ("file", False),         # the generated cases (check_csd5.py --cases)
    "dials": ("dir", False),          # dial files
    "source_root": ("dir", False),    # the source tree the tag scan reads
    "adapters": ("module", False),    # the host's adapters: imported by name, registers against harness_ports
}
#: Members of the manifest that are not configuration.
META = {"harness", "$comment"}


class HarnessError(ValueError):
    """The configuration is incomplete or wrong; the message names the member and where it came from."""


@dataclass(frozen=True)
class HarnessConfig:
    host: str
    cards: Path
    registry: Path
    card_model: Path
    overlays: Path | None = None
    destinations: Path | None = None
    cases: Path | None = None
    dials: Path | None = None
    source_root: Path | None = None
    adapters: str | None = None
    manifest: Path | None = None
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
        values: dict = {}
        origin: dict = {}
        for name, (kind, required) in MEMBERS.items():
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
        return cls(manifest=mpath, origin=origin, **values)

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

    def card_files(self, card_id: str) -> list[Path]:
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
        out = {k: rel(getattr(self, k)) for k in MEMBERS}
        out["manifest"] = self.manifest.as_posix() if self.manifest is not None else None
        out["origin"] = dict(self.origin)
        return out

    def describe(self) -> str:
        """`git describe` of the tree the manifest sits in (the harness version a record names), or `unknown`."""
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
    if doc.get("harness") != MANIFEST_VERSION:
        raise HarnessError(f"{path}: `harness` is {MANIFEST_VERSION} (the manifest version this engine reads), "
                           f"not {doc.get('harness')!r}")
    unknown = set(doc) - set(MEMBERS) - META
    if unknown:
        raise HarnessError(f"{path}: unknown member(s) {sorted(unknown)}; a manifest has {sorted(set(MEMBERS) | META)}")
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
