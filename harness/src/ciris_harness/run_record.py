"""One JSON record per run, seeded and replayable: what was run, from which cards, with what result.

    python3 -m ciris_harness.first_run run new_id --record out.json ...
    python3 -m ciris_harness.first_run replay out.json            # re-plan from the record; red if the plan moved

Every `run`, `dial run`, `cover` and `chaos` writes one (`--record PATH`; default `harness-records/<command>-<UTC
time>.json` under the working directory). It holds the engine's version (`engine_version`: the installed
`ciris-harness` distribution's, from importlib.metadata, else `git describe` of the tree the package sits in), the
consumer's (`git describe` of the tree the manifest is in), every component's identity (`components`; inside
the reusable workflow, from `$HARNESS_COMPONENTS`), the configuration in effect, a sha256 of every card file the plan read, of the registry, of the overlay and
of the dial, the request (destination or dial, answers, origin, context, seed), the plan, every driven step with
its time, every answer armed on the case proxy, the node's post-condition reads, and the verdict. Secrets are
replaced by value, never by key (`redact`), as `first_run.write_record` always did.

REPLAY. `replay` reads a record, re-plans the same request against the cards as they are now, and fails BEFORE
driving anything when the plan differs, naming which card, overlay or dial digest moved and the first step that
differs. A plan that is the same is the precondition for re-driving it (`replay --test-url ...`). This is
RATCHET's discipline (cases by digest, the engine by commit) applied to the card runner.
"""

from __future__ import annotations

import hashlib
import json
import re
import subprocess
import time
from importlib import metadata
from pathlib import Path
from urllib.parse import unquote, urlparse

from ciris_harness import __version__
from ciris_harness import components as comp
from ciris_harness import harness_config as hc

#: The distribution the engine is published as.
DIST_NAME = "ciris-harness"

RECORD_VERSION = 1
REDACTED = "[redacted]"
#: A secret shorter than this is replaced only where it is a whole value: a one-letter password must not eat "plan".
MIN_INNER = 6


def sha256(path: Path) -> str:
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def _rel(cfg: hc.HarnessConfig, p: Path) -> str:
    base = cfg.manifest.parent if cfg.manifest is not None else Path.cwd()
    try:
        return Path(p).resolve().relative_to(base.resolve()).as_posix()
    except ValueError:
        return Path(p).as_posix()


def digests(cfg: hc.HarnessConfig, card_paths, overlay: Path | None, dial: Path | None = None) -> dict:
    """sha256 of each input a plan is a function of."""
    return {
        "cards": {_rel(cfg, p): sha256(p) for p in sorted({Path(x) for x in card_paths})},
        "registry": {_rel(cfg, cfg.registry): sha256(cfg.registry)} if cfg.registry is not None else {},
        "overlay": {_rel(cfg, overlay): sha256(overlay)} if overlay is not None else {},
        "dial": {_rel(cfg, dial): sha256(dial)} if dial is not None else {},
    }


def _dist_is_here(dist, here: Path) -> bool:
    """Is this installed distribution the very package that is running (not another copy that shares its name)?"""
    try:
        f = Path(str(dist.locate_file("ciris_harness/__init__.py"))).resolve()
        if f.parent == here:
            return True
    except (OSError, ValueError, TypeError):
        pass
    try:
        url = json.loads(dist.read_text("direct_url.json") or "{}").get("url") or ""
    except (OSError, ValueError):
        return False
    if not url.startswith("file:"):
        return False
    root = Path(unquote(urlparse(url).path)).resolve()
    return here == root or root in here.parents


def engine_version(here: Path | None = None, dist_lookup=metadata.distribution, describe=None) -> dict:
    """The engine that is running, as a record names it: {name, version, from, declared}.

    `from` is `metadata` when the installed `ciris-harness` distribution is this package (a wheel, or an editable
    install of this tree); else `git describe` of the tree the package sits in (a vendored or in-tree copy, as
    CIRISClient runs it before it pins a release); else `declared` (`__version__`, neither installed nor in git)."""
    here = (here or Path(__file__).resolve().parent).resolve()
    out = {"name": DIST_NAME, "declared": __version__}
    try:
        dist = dist_lookup(DIST_NAME)
    except metadata.PackageNotFoundError:
        dist = None
    if dist is not None and _dist_is_here(dist, here):
        return {**out, "version": dist.version, "from": "metadata"}
    d = (describe or _git_describe)(here)
    if d:
        return {**out, "version": d, "from": "git describe"}
    return {**out, "version": __version__, "from": "declared"}


def _git_describe(where: Path) -> str:
    try:
        r = subprocess.run(["git", "describe", "--tags", "--always", "--dirty"], cwd=str(where),
                           capture_output=True, text=True, timeout=10, encoding="utf-8")
    except (OSError, subprocess.SubprocessError):
        return ""
    return r.stdout.strip() if r.returncode == 0 else ""


def provenance(j, dial: Path | None = None) -> dict:
    """The engine's version, the consumer's, the configuration and the digests of a Journey's inputs (every card it
    loaded). `version` is the engine's, as `replay` prints it; `engine` says where that version was read."""
    cfg = j.cfg
    eng = engine_version()
    return {"version": eng["version"], "engine": eng, "consumer": cfg.describe(), "record": RECORD_VERSION,
            "config": cfg.as_dict(), "digests": digests(cfg, [g.path for g in j._graphs.values()], j.ov.path, dial)}


def redact(value, secrets) -> object:
    """Replace every secret by value wherever it appears: a whole value always, inside a longer string when the
    secret is at least MIN_INNER long (a step label that quotes what was typed). Keys are never touched."""
    secrets = tuple(s for s in secrets if s)

    def inner(v: str) -> str:
        for s in secrets:
            if len(s) >= MIN_INNER:
                v = v.replace(s, REDACTED)
        return v

    def hide(v):
        if isinstance(v, str):
            return REDACTED if v in secrets else inner(v)
        if isinstance(v, dict):
            return {k: hide(x) for k, x in v.items()}
        if isinstance(v, (list, tuple)):
            return [hide(x) for x in v]
        return v
    return hide(value)


#: A member whose NAME says it holds a secret (CIRISServer#977: a native report.json carried each node's bearer under
#: `nodes.<n>.token`, and a by-value redactor that was never told the value let it through).
SECRET_KEY_RE = re.compile(r"token|secret|passw(?:or)?d|authori[sz]ation|api[_-]?key|bearer|private[_-]?key|"
                           r"cookie|credential", re.I)
#: A secret written inside a longer string: `Bearer <t>`, `"access_token": "<t>"`, `api_key=<t>`.
SECRET_TEXT_RES = (
    re.compile(r"(?i)(\bbearer\s+)([A-Za-z0-9._~+/=-]{8,})"),
    re.compile(r"(?i)((?:token|secret|password|api[_-]?key|authorization)[\"']?\s*[:=]\s*[\"']?)"
               r"([^\s\"',}{]{8,})"),
)


def _secret_key(k, keys=()) -> bool:
    return bool(SECRET_KEY_RE.search(str(k))) or str(k).lower() in keys


def _hideable(v) -> bool:
    """Under a secret-named key every value is hidden except a count or a flag (`tokens_used: 512`, `token_ok`)."""
    return not (v is None or isinstance(v, (bool, int, float)))


def secrets_by_key(value, keys=()) -> list:
    """Every string held under a secret-named member, at any depth (so the same string elsewhere goes too)."""
    out: list = []

    def walk(v, under: bool):
        if isinstance(v, dict):
            for k, x in v.items():
                walk(x, under or _secret_key(k, keys))
        elif isinstance(v, (list, tuple)):
            for x in v:
                walk(x, under)
        elif under and isinstance(v, str) and v:
            out.append(v)
    walk(value, False)
    return out


def scrub(value, secrets=(), keys=()) -> object:
    """Redact BY KEY and BY VALUE. A member named like a token, secret, password, authorization or API key is
    replaced whole (a dict or list under it too); every string found under such a member, and every given secret,
    is then replaced wherever else it appears; and a bearer or `token: <t>` written inside a longer string is
    replaced by pattern. Counts and flags under a secret-named key are kept. `keys` adds member names (a suite's
    `redact:`) to the ones the pattern already knows."""
    keys = tuple(str(k).lower() for k in keys)
    found = tuple(dict.fromkeys([*secrets_by_key(value, keys), *(s for s in secrets if s)]))

    def by_key(v):
        if isinstance(v, dict):
            return {k: (REDACTED if _secret_key(k, keys) and _hideable(x) and x != "" else by_key(x))
                    for k, x in v.items()}
        if isinstance(v, (list, tuple)):
            return [by_key(x) for x in v]
        return v

    def patterns(v):
        if isinstance(v, str):
            for rx in SECRET_TEXT_RES:
                v = rx.sub(lambda m: m.group(1) + REDACTED, v)
            return v
        if isinstance(v, dict):
            return {k: patterns(x) for k, x in v.items()}
        if isinstance(v, list):
            return [patterns(x) for x in v]
        return v
    return patterns(redact(by_key(value), found))


def scrub_text(text: str, secrets=()) -> str:
    """A log's text with the given secrets and any bearer-shaped value replaced."""
    return scrub(text, secrets)  # type: ignore[return-value]


def env_secrets(env) -> tuple:
    """The values of the environment's secret-named variables (OPENROUTER_API_KEY, GH_TOKEN, ...): redacted by value
    wherever a suite's report or a log repeats one."""
    return tuple(v for k, v in (env or {}).items() if SECRET_KEY_RE.search(k) and isinstance(v, str) and len(v) >= 6)


def secret_texts(texts: dict) -> tuple:
    """The texts a run types that are secrets, by the same rule the plan's lines use to print `***`."""
    return tuple(str(v) for k, v in (texts or {}).items()
                 if any(x in k.lower() for x in ("password", "confirm", "secret", "key", "token")) and v)


class Recorder:
    """Builds one record over a run and writes it, whatever the verdict."""

    def __init__(self, command: str, request: dict, secrets=()):
        self.secrets = tuple(secrets)
        self.t0 = time.monotonic()
        self.doc: dict = {"command": command, "request": request, "seed": request.get("seed"),
                          "started": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()), "harness": None,
                          "plan": None, "steps": [], "armed": [], "holds": [], "observations": {},
                          "ok": False, "failure": None}
        # Inside the reusable workflow every job's record carries the identities `resolve` decided.
        env_components = comp.from_env()
        if env_components is not None:
            self.doc["components"] = env_components

    def provenance(self, j, dial: Path | None = None) -> None:
        self.doc["harness"] = provenance(j, dial)

    def components(self, resolved: dict) -> None:
        """Every component's identity (components.resolve_all), as the record's `components` member."""
        self.doc["components"] = comp.identities(resolved)

    def verdict(self, ok: bool, failure: str | None = None) -> None:
        self.doc["ok"], self.doc["failure"] = bool(ok), failure

    def write(self, path: Path | str) -> Path:
        self.doc["seconds"] = round(time.monotonic() - self.t0, 2)
        out = Path(path)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(json.dumps(redact(self.doc, self.secrets), indent=1, sort_keys=True, default=str) + "\n",
                       encoding="utf-8")
        return out


def default_path(command: str) -> Path:
    stamp = time.strftime("%Y%m%dT%H%M%SZ", time.gmtime())
    return Path("harness-records") / f"{command.replace(' ', '-')}-{stamp}.json"


def load(path: Path | str) -> dict:
    doc = json.loads(Path(path).read_text(encoding="utf-8"))
    if not isinstance(doc, dict) or (doc.get("harness") or {}).get("record") != RECORD_VERSION:
        raise hc.HarnessError(f"{path}: not a run record this engine reads (record {RECORD_VERSION})")
    return doc


def drift(record: dict, now: dict) -> list[str]:
    """Inputs whose digest differs between a record and the provenance of a fresh plan, by name."""
    out = []
    was, is_ = (record.get("harness") or {}).get("digests") or {}, now.get("digests") or {}
    for kind in ("cards", "registry", "overlay", "dial"):
        a, b = was.get(kind) or {}, is_.get(kind) or {}
        for name in sorted(set(a) | set(b)):
            if a.get(name) != b.get(name):
                what = "is new" if name not in a else "is gone" if name not in b else "changed"
                out.append(f"{kind} {name} {what} since the record")
    return out


def first_difference(a, b, where: str = "plan") -> str | None:
    """The first place two plans differ, as a path and the two values, or None."""
    if type(a) is not type(b):
        return f"{where}: {json.dumps(a, default=str)[:160]} != {json.dumps(b, default=str)[:160]}"
    if isinstance(a, dict):
        for k in sorted(set(a) | set(b)):
            if k not in a or k not in b:
                return f"{where}.{k}: present in only one"
            d = first_difference(a[k], b[k], f"{where}.{k}")
            if d:
                return d
        return None
    if isinstance(a, list):
        for i, (x, y) in enumerate(zip(a, b)):
            d = first_difference(x, y, f"{where}[{i}]")
            if d:
                return d
        return None if len(a) == len(b) else f"{where}: {len(a)} items recorded, {len(b)} now"
    return None if a == b else f"{where}: {json.dumps(a, default=str)[:160]} != {json.dumps(b, default=str)[:160]}"
