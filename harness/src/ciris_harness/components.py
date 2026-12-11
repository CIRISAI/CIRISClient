"""Every component a run uses, resolved ONCE to an exact identity, and written into the run record.

    ciris-harness components server=pin agent=none client=none --pin server=v0.6.7:010f8732
    ciris-harness components server=pypi:0.6.7 agent=2.21.0 --json
    ciris-harness components server=wheel:https://host/ciris_server-0.6.7-py3-none-any.whl#sha256=<64 hex>
    ciris-harness components server=build:main edge=1af9a23

WHY ONCE (CIRISClient#166). Run 39023854089, the last green five-platform run before the client's resolver, drove two
legs against CIRISServer v0.5.228 and three against v0.5.229, because a release landed while the first leg ran and
each leg read "latest" at its own minute. A version is decided in one job and every job reads that decision; this
module is that decision, lifted from CIRISClient's testing/gate/server_version.py and agent_version.py (whose rules,
messages and tests it keeps) and extended to the forms the reusable workflow takes.

THE FORMS, per component (`server`, `agent`, `client`, `edge`):

  pin                       server: the consumer's compat pin (a commit and its label, given by the host) mapped to the
                            release tag that points at it, else the latest release, SAYING SO (a warning, never a
                            silent fallback). agent: its latest release (the agent has no compat pin). client: the
                            pin the host gives (CIRISClient's own commit), else refused by name. edge: the server's own
                            Cargo pin, so the identity is the server's.
  vX.Y.Z                    a release tag; it must carry a release (a tag with no release has no binary).
  test-X.Y.Z-<8 hex>        server only: a candidate prerelease, accepted only as an input, never from the pin.
  pypi:X.Y.Z                the distribution on PyPI at exactly that version; the files' sha256 are recorded.
  wheel:<url>#sha256=<hex>  a wheel by URL, fetched and refused on a digest mismatch; https only.
  build:<ref>               a commit to build (`build:.` is the consumer's own commit); the ref is resolved to a full
                            sha here, and the build is the workflow's `build` job, not this module's.
  edge:<rev> or <rev>       edge only: a CIRISEdge commit. Recorded, and `unimplemented`: using it means building
                            ciris-server with a Cargo `[patch]` for CIRISEdge at that rev (H14), a Rust build this
                            resolver does not run. Never silently replaced by the pin.
  preview-<tag>, sha:<c>    client only: a preview release, or a commit.
  none                      agent and client: not part of the run.

Every read is a value passed in (`Reads`): the defaults use `gh` and PyPI's JSON API, and the tests pass fakes, so
no decision here needs a network to be tested.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request
from dataclasses import dataclass, field
from typing import Callable, Optional, Sequence

SERVER_REPO = "CIRISAI/CIRISServer"
AGENT_REPO = "CIRISAI/CIRISAgent"
CLIENT_REPO = "CIRISAI/CIRISClient"
EDGE_REPO = "CIRISAI/CIRISEdge"
REPOS = {"server": SERVER_REPO, "agent": AGENT_REPO, "client": CLIENT_REPO, "edge": EDGE_REPO}
PYPI_NAMES = {"server": "ciris-server", "agent": "ciris-agent", "client": "ciris-client"}
COMPONENTS = ("server", "agent", "client", "edge")


class ResolveError(Exception):
    """The run cannot name one identity for a component. The workflow must FAIL on it: a job that picks its own
    version is the defect this module removes."""


# ─── the server (lifted from CIRISClient testing/gate/server_version.py) ─────

#: A release tag, and nothing else: `v0.5.231`. A branch name or a bare sha is not a version a leg can download.
TAG_RE = re.compile(r"^v\d+\.\d+\.\d+$")

#: A CANDIDATE: a GitHub PRERELEASE of an unreleased server, `test-0.6.0-ab12cd34` (the version it will release as,
#: then 8 hex of the server commit). It is on no index: there is no `v*` tag (that would publish to PyPI), so its
#: wheels come from the release's assets. Accepted ONLY as an input; the pin and the latest-release fallback never
#: resolve to one, so a nightly cannot drift onto a test build.
#: The server also names candidates `candidate-X.Y.Z-cN` (candidate-0.6.8-c1, 2026-12-10); both spellings are one kind.
CANDIDATE_RE = re.compile(r"^(?:test-(\d+\.\d+\.\d+)-[0-9a-f]{8}|candidate-(\d+\.\d+\.\d+)-c\d+)$")

PIN, INPUT, LATEST_FALLBACK = "pin", "input", "latest-fallback"


@dataclass(frozen=True)
class Resolution:
    version: str          # the release tag every leg uses: v0.5.231
    source: str           # PIN | INPUT | LATEST_FALLBACK
    pin_sha: str          # what the consumer's pin records (empty for INPUT)
    pin_label: str        # the tag or branch the pin records beside it
    warning: str = ""     # non-empty when the run is NOT against the pin

    @property
    def candidate(self) -> bool:
        """A test prerelease: its wheels are release assets, never on an index."""
        return bool(CANDIDATE_RE.match(self.version))

    @property
    def pypi(self) -> str:
        """The pip spelling, for `ciris-server==`: the tag without its `v`, or the version a candidate tag names
        (`test-0.6.0-ab12cd34` -> `0.6.0`)."""
        m = CANDIDATE_RE.match(self.version)
        return (m.group(1) or m.group(2)) if m else self.version[1:]


def resolve_server(*, pin_sha: str, pin_label: str, tags: Sequence[tuple[str, str]],
                   is_release: Callable[[str], bool], latest: Callable[[], str],
                   override: Optional[str] = None, repo: str = SERVER_REPO,
                   pin_where: str = "the consumer's pin") -> Resolution:
    """Decide the run's server version from the facts, raising ResolveError when there is none.

    `tags` is the server's (name, commit sha) list; `is_release(tag)` says whether a release exists for a tag (a tag
    with no release has no binary); `latest()` is the latest release's tag, read ONLY when the pin cannot be used, so
    a run against the pin never consults a moving target at all. `pin_where` names where the pin is recorded, in
    the messages (CIRISClient's is client/VENDORING.md §1)."""
    if override:
        override = override.strip()
        if not (TAG_RE.match(override) or CANDIDATE_RE.match(override)):
            raise ResolveError(
                f"server_version {override!r} is not a release tag "
                f"(want vX.Y.Z, or a candidate test-X.Y.Z-<8 hex> / candidate-X.Y.Z-cN)")
        if not is_release(override):
            raise ResolveError(f"server_version {override!r} is not a {repo} release")
        return Resolution(override, INPUT, "", "")

    if not pin_sha:
        raise ResolveError(f"{pin_where} records no CIRISServer commit to pin to")
    at_pin = sorted(
        name for name, sha in tags
        if TAG_RE.match(name) and (sha.startswith(pin_sha) or pin_sha.startswith(sha))
    )
    released = [t for t in at_pin if is_release(t)]
    if released:
        # Several release tags on one commit would be a server-side oddity; the highest is the one its users get.
        return Resolution(_highest(released), PIN, pin_sha, pin_label)

    fallback = latest().strip()
    if not TAG_RE.match(fallback):
        raise ResolveError(f"the latest {repo} release is {fallback!r}, not a vX.Y.Z tag")
    why = (f"tagged {', '.join(at_pin)} but no release carries a binary for it"
           if at_pin else "not a released tag")
    warning = (
        f"the compat pin (CIRISServer {pin_sha[:8]}, `{pin_label}`) is {why}; "
        f"every leg runs against the latest release {fallback} instead. "
        f"Re-pin {pin_where} to the server's tag once that release ships."
    )
    return Resolution(fallback, LATEST_FALLBACK, pin_sha, pin_label, warning)


def _highest(tags: Sequence[str]) -> str:
    return max(tags, key=lambda t: tuple(int(x) for x in t[1:].split(".")))


# ─── the agent (lifted from CIRISClient testing/gate/agent_version.py) ───────

AGENT_PYPI = PYPI_NAMES["agent"]
#: A release tag as CIRISAgent writes it (`v2.16.2-stable`), or the PyPI form a person types (`2.16.2`, `v2.16.2`).
AGENT_VERSION_RE = re.compile(r"^v?(\d+\.\d+\.\d+)(?:-stable)?$")
#: The node the agent wheel pins, from its PyPI `requires_dist`.
SERVER_PIN_RE = re.compile(r"^ciris-server\s*==\s*(\d+\.\d+\.\d+)\s*(?:;.*)?$")

AGENT_INPUT, AGENT_LATEST = "input", "latest-release"


@dataclass(frozen=True)
class AgentResolution:
    tag: str        # the GitHub release tag, always v2.16.2-stable whichever form was typed
    pypi: str       # what `pip install ciris-agent==` takes: 2.16.2
    server: str     # the ciris-server the agent pins and folds in: 0.5.229
    source: str     # AGENT_INPUT | AGENT_LATEST


def agent_pypi_version(tag: str) -> str:
    """`v2.16.2-stable` -> `2.16.2`, or ResolveError for anything that is not one."""
    m = AGENT_VERSION_RE.match((tag or "").strip())
    if not m:
        raise ResolveError(f"agent version {tag!r} is not a release (want v2.16.2-stable or 2.16.2)")
    return m.group(1)


def server_pin(requires_dist: Sequence[str]) -> str:
    pins = [m.group(1) for r in requires_dist or () if (m := SERVER_PIN_RE.match(r.strip()))]
    if len(pins) != 1:
        raise ResolveError(
            f"{AGENT_PYPI}'s metadata pins ciris-server {len(pins)} times ({pins}); the board "
            f"cannot name the node the agent folds in")
    return pins[0]


def resolve_agent(*, override: Optional[str], latest: Callable[[], str],
                  pypi_meta: Callable[[str], Optional[dict]]) -> AgentResolution:
    """Decide the run's agent, raising ResolveError when there is none.

    `latest()` is CIRISAgent's latest release tag, read ONLY without an override. `pypi_meta(version)` is that
    version's PyPI `info` (None when PyPI has no such release)."""
    if override and override.strip():
        tag, source = override.strip(), AGENT_INPUT
    else:
        tag, source = latest().strip(), AGENT_LATEST
    version = agent_pypi_version(tag)
    # ONE SPELLING OF THE TAG. The iOS leg checks CIRISAgent out at `tag`, and CIRISAgent has no ref named `2.21.0`:
    # run 43438260138 typed the PyPI form the input's own description offers and the checkout failed three times.
    tag = f"v{version}-stable"
    info = pypi_meta(version)
    if info is None:
        raise ResolveError(f"{AGENT_PYPI}=={version} (from {tag}) is not on PyPI — nothing a leg could install")
    if str(info.get("version", "")).strip() != version:
        raise ResolveError(f"PyPI answered {info.get('version')!r} for {AGENT_PYPI}=={version}")
    return AgentResolution(tag, version, server_pin(info.get("requires_dist") or ()), source)


# ─── the reads ───────────────────────────────────────────────────────────────

def _gh(*args: str) -> str:
    p = subprocess.run(["gh", *args], capture_output=True, text=True, encoding="utf-8")
    if p.returncode != 0:
        raise ResolveError(f"gh {' '.join(args)} failed: {p.stderr.strip() or p.stdout.strip()}")
    return p.stdout


def gh_tags(repo: str) -> list[tuple[str, str]]:
    """Every tag with the commit it points at (annotated tags peeled by the API)."""
    out = _gh("api", f"repos/{repo}/tags", "--paginate", "--jq", ".[] | [.name, .commit.sha] | @tsv")
    pairs = []
    for ln in out.splitlines():
        if "\t" in ln:
            name, sha = ln.split("\t", 1)
            pairs.append((name.strip(), sha.strip()))
    return pairs


def gh_is_release(repo: str, tag: str) -> bool:
    p = subprocess.run(["gh", "api", f"repos/{repo}/releases/tags/{tag}", "--jq", ".tag_name"],
                       capture_output=True, text=True, encoding="utf-8")
    return p.returncode == 0 and p.stdout.strip() == tag


def gh_latest(repo: str) -> str:
    p = subprocess.run(["gh", "api", f"repos/{repo}/releases/latest", "--jq", ".tag_name"],
                       capture_output=True, text=True, encoding="utf-8")
    if p.returncode != 0:
        raise ResolveError(f"could not read {repo}'s latest release: {p.stderr.strip()}")
    return p.stdout.strip()


def gh_commit(repo: str, ref: str) -> str:
    """The full sha a ref (branch, tag, short sha) names in `repo`."""
    return _gh("api", f"repos/{repo}/commits/{ref}", "--jq", ".sha").strip()


def pypi_release(name: str, version: str) -> Optional[dict]:
    """PyPI's JSON for `name==version` ({"info": ..., "urls": [...]}), or None when there is no such release."""
    url = f"https://pypi.org/pypi/{name}/{version}/json"
    try:
        with urllib.request.urlopen(url, timeout=30) as r:
            return json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        if e.code == 404:
            return None
        raise ResolveError(f"PyPI {url}: HTTP {e.code}") from e
    except (urllib.error.URLError, OSError, ValueError) as e:
        raise ResolveError(f"PyPI {url}: {e}") from e


def fetch(url: str) -> bytes:
    try:
        with urllib.request.urlopen(url, timeout=120) as r:
            return r.read()
    except (urllib.error.URLError, OSError) as e:
        raise ResolveError(f"could not fetch {url}: {e}") from e


@dataclass
class Reads:
    """Every outside fact the resolver uses, as a value (the tests pass fakes)."""
    tags: Callable[[str], Sequence[tuple[str, str]]] = gh_tags
    is_release: Callable[[str, str], bool] = gh_is_release
    latest: Callable[[str], str] = gh_latest
    commit: Callable[[str, str], str] = gh_commit
    pypi: Callable[[str, str], Optional[dict]] = pypi_release
    fetch: Callable[[str], bytes] = fetch


# ─── components ──────────────────────────────────────────────────────────────

RESOLVED, UNIMPLEMENTED, UNUSED = "resolved", "unimplemented", "unused"

SHA_RE = re.compile(r"^[0-9a-f]{7,40}$")
HEX64_RE = re.compile(r"^[0-9a-f]{64}$")
PYPI_VERSION_RE = re.compile(r"^\d+\.\d+\.\d+(?:[.-]?(?:a|b|rc|post|dev)\d+)?$")
WHEEL_NAME_RE = re.compile(r"^(?P<dist>[A-Za-z0-9_.]+)-(?P<version>[^-]+)-.+\.whl$")
REF_RE = re.compile(r"^[A-Za-z0-9._/-]+$")

#: The forms each component takes (the reusable workflow's inputs `client`, `server`, `agent`, `edge`).
FORMS = {
    "server": ("pin", "tag", "candidate", "pypi", "wheel", "build"),
    "agent": ("none", "pin", "tag", "pypi", "wheel", "build"),
    "client": ("none", "pin", "tag", "preview", "sha"),
    "edge": ("pin", "edge"),
}


@dataclass(frozen=True)
class Component:
    """One component's identity, as the run record writes it."""
    name: str
    spec: str                     # as given
    form: str                     # one of FORMS[name]
    status: str = RESOLVED        # RESOLVED | UNIMPLEMENTED (with `note` saying why) | UNUSED
    version: str = ""             # what a job installs or downloads (a tag, or a PyPI version)
    commit: str = ""              # the full commit, where one is known
    source: str = ""              # pin | input | latest-release | latest-fallback | pypi | url | build
    note: str = ""                # a warning (not against the pin), or why it is unimplemented
    detail: dict = field(default_factory=dict)

    def as_dict(self) -> dict:
        return {"name": self.name, "spec": self.spec, "form": self.form, "status": self.status,
                "version": self.version, "commit": self.commit, "source": self.source, "note": self.note,
                "detail": dict(self.detail)}


def form_of(name: str, spec: str) -> tuple[str, str]:
    """(form, payload) of a component spec, or ResolveError naming the component and the forms it takes."""
    if name not in FORMS:
        raise ResolveError(f"unknown component {name!r}; the components are {list(COMPONENTS)}")
    s = (spec or "").strip()
    form, payload = None, s
    if s in ("", "pin"):
        form = "pin"
    elif s == "none":
        form = "none"
    elif s.startswith("pypi:"):
        form, payload = "pypi", s[5:]
    elif s.startswith("wheel:"):
        form, payload = "wheel", s[6:]
    elif s.startswith("build:"):
        form, payload = "build", s[6:]
    elif s.startswith("edge:"):
        form, payload = "edge", s[5:]
    elif s.startswith("sha:"):
        form, payload = "sha", s[4:]
    elif s.startswith("preview-"):
        form = "preview"
    elif CANDIDATE_RE.match(s):
        form = "candidate"
    elif name == "edge" and SHA_RE.match(s):
        form = "edge"
    elif TAG_RE.match(s) or (name == "agent" and AGENT_VERSION_RE.match(s)):
        form = "tag"
    if form is None or form not in FORMS[name]:
        raise ResolveError(f"{name} {spec!r} is not a form {name} takes ({', '.join(FORMS[name])}; "
                           "see ciris_harness.components)")
    return form, payload


def _pypi_files(doc: dict) -> list[dict]:
    return [{"filename": u.get("filename"), "sha256": (u.get("digests") or {}).get("sha256")}
            for u in doc.get("urls") or []]


def resolve_component(name: str, spec: str, reads: Reads, pins: Optional[dict] = None,
                      consumer_commit: str = "") -> Component:
    """One component to its identity. `pins` maps a component to (label, commit) the host records for it (the
    client's compat pin for the server, the consumer's own commit for itself); `consumer_commit` is what `build:.`
    names. Raises ResolveError naming the component; an `edge:` rev is UNIMPLEMENTED with its reason, never an error
    and never a pass."""
    pins = pins or {}
    form, payload = form_of(name, spec)
    repo = REPOS[name]
    if form == "none":
        return Component(name, spec, form, UNUSED, note=f"{name}: none (not part of this run)")

    if form == "pin":
        if name == "server":
            label, sha = pins.get("server") or ("", "")
            r = resolve_server(pin_sha=sha, pin_label=label, tags=reads.tags(repo) if sha else (),
                               is_release=lambda t: reads.is_release(repo, t), latest=lambda: reads.latest(repo))
            return Component(name, spec, form, version=r.version, source=r.source, note=r.warning,
                             commit=r.pin_sha if r.source == PIN else "",
                             detail={"pypi": r.pypi, "pin": r.pin_sha, "pin_label": r.pin_label,
                                     "candidate": r.candidate})
        if name == "agent":
            return _agent(spec, form, "", reads)
        if name == "client":
            if "client" not in pins:
                raise ResolveError("client `pin` needs the consumer to record a client commit (CIRISClient's own "
                                   "commit when it is the consumer); give vX.Y.Z, preview-<tag> or sha:<commit>")
            label, sha = pins["client"]
            return Component(name, spec, form, version=label, commit=sha, source=PIN)
        # edge `pin`: whatever the server's own Cargo.lock names; the server's identity carries it.
        return Component(name, spec, form, source="server Cargo.lock",
                         note="edge is the server build's own Cargo pin; its identity is the server's")

    if form in ("tag", "candidate"):
        if name == "agent":
            return _agent(spec, form, spec, reads)
        if name == "server":
            r = resolve_server(pin_sha="", pin_label="", tags=(), override=spec,
                               is_release=lambda t: reads.is_release(repo, t), latest=lambda: reads.latest(repo))
            return Component(name, spec, form, version=r.version, source=INPUT,
                             detail={"pypi": r.pypi, "candidate": r.candidate})
        if not reads.is_release(repo, spec):
            raise ResolveError(f"{name} {spec!r} is not a {repo} release")
        return Component(name, spec, form, version=spec, source=INPUT)

    if form == "preview":
        if not reads.is_release(repo, spec):
            raise ResolveError(f"client {spec!r} is not a {repo} release (a preview is a prerelease)")
        return Component(name, spec, form, version=spec, source=INPUT)

    if form == "sha":
        if not SHA_RE.match(payload):
            raise ResolveError(f"{name} {spec!r}: sha: takes 7 to 40 lower-case hex")
        full = reads.commit(repo, payload)
        return Component(name, spec, form, commit=full, version=full[:12], source=INPUT)

    if form == "pypi":
        if not PYPI_VERSION_RE.match(payload):
            raise ResolveError(f"{name} {spec!r}: pypi: takes an exact version X.Y.Z")
        doc = reads.pypi(PYPI_NAMES[name], payload)
        if doc is None:
            raise ResolveError(f"{PYPI_NAMES[name]}=={payload} is not on PyPI; nothing a job could install")
        info = doc.get("info") or {}
        if str(info.get("version", "")).strip() != payload:
            raise ResolveError(f"PyPI answered {info.get('version')!r} for {PYPI_NAMES[name]}=={payload}")
        detail = {"pypi": payload, "files": _pypi_files(doc)}
        if name == "agent":
            detail["server"] = server_pin(info.get("requires_dist") or ())
        return Component(name, spec, form, version=payload, source="pypi", detail=detail)

    if form == "wheel":
        url, _, frag = payload.partition("#")
        want = frag[len("sha256="):] if frag.startswith("sha256=") else ""
        if not url.startswith("https://"):
            raise ResolveError(f"{name} {spec!r}: a wheel URL is https://, not {url.split(':')[0] or 'empty'}")
        if not HEX64_RE.match(want):
            raise ResolveError(f"{name} {spec!r}: a wheel is named as <url>#sha256=<64 lower-case hex>")
        fname = url.rsplit("/", 1)[-1]
        m = WHEEL_NAME_RE.match(fname)
        if not m:
            raise ResolveError(f"{name} {spec!r}: {fname!r} is not a wheel file name")
        got = hashlib.sha256(reads.fetch(url)).hexdigest()
        if got != want:
            raise ResolveError(f"{name} {spec!r}: the file at {url} has sha256 {got}, not the {want} the run names")
        return Component(name, spec, form, version=m.group("version"), source="url",
                         detail={"url": url, "sha256": got, "filename": fname})

    if form == "build":
        if payload == ".":
            if not consumer_commit:
                raise ResolveError(f"{name} build:. names the consumer's own commit, and none was given "
                                   "(GITHUB_SHA in a workflow)")
            return Component(name, spec, form, commit=consumer_commit, version=consumer_commit[:12],
                             source="build", detail={"ref": ".", "needs_build": True, "repo": "consumer"})
        if not payload or not REF_RE.match(payload):
            raise ResolveError(f"{name} {spec!r}: build: takes a ref (a branch, tag or commit)")
        full = reads.commit(repo, payload)
        return Component(name, spec, form, commit=full, version=full[:12], source="build",
                         detail={"ref": payload, "needs_build": True, "repo": repo})

    # form == "edge": recorded with what can be learnt without a build, and unimplemented by name.
    if not payload or not REF_RE.match(payload):
        raise ResolveError(f"edge {spec!r}: takes a CIRISEdge commit or ref")
    try:
        full = reads.commit(repo, payload)
    except ResolveError as e:
        raise ResolveError(f"edge {spec!r}: {e}") from None
    return Component(name, spec, form, UNIMPLEMENTED, commit=full, version=full[:12], source="input",
                     note=("edge at a rev needs ciris-server built with a Cargo [patch] for CIRISEdge at "
                           f"{full[:12]} (H14); that Rust build is not run by this harness yet"),
                     detail={"ref": payload, "forces": "server: build:"})


def _agent(spec: str, form: str, override: str, reads: Reads) -> Component:
    def meta(v: str) -> Optional[dict]:
        doc = reads.pypi(AGENT_PYPI, v)
        return None if doc is None else (doc.get("info") or {})
    r = resolve_agent(override=override, latest=lambda: reads.latest(AGENT_REPO), pypi_meta=meta)
    return Component("agent", spec, form, version=r.tag, source=r.source,
                     detail={"pypi": r.pypi, "server": r.server})


def resolve_all(specs: dict, reads: Optional[Reads] = None, pins: Optional[dict] = None,
                consumer_commit: str = "", used: Optional[Sequence[str]] = None) -> dict:
    """Every component of a run. `used` names the components the run needs; the rest are recorded UNUSED without a
    read (a nodes-only run never resolves a client). Raises ResolveError, naming the first that cannot resolve."""
    reads = reads or Reads()
    out = {}
    for name in COMPONENTS:
        spec = str(specs.get(name, "") or "")
        if used is not None and name not in used:
            out[name] = Component(name, spec or "none", "none", UNUSED, note=f"{name}: not used by this run")
            continue
        out[name] = resolve_component(name, spec, reads, pins, consumer_commit)
    server, edge = out.get("server"), out.get("edge")
    if edge is not None and edge.form == "edge" and server is not None and server.form != "build":
        out["edge"] = Component(edge.name, edge.spec, edge.form, edge.status, edge.version, edge.commit, edge.source,
                                edge.note + f"; it also needs `server: build:<ref>`, and the server is {server.spec!r}",
                                edge.detail)
    return out


def identities(components: dict) -> dict:
    """The run record's `components` member."""
    return {k: c.as_dict() for k, c in components.items()}


#: The environment variable a workflow passes the resolved identities in, so every record a later job writes
#: carries them (run_record.Recorder reads it).
ENV = "HARNESS_COMPONENTS"


def from_env(env: Optional[dict] = None) -> Optional[dict]:
    raw = (os.environ if env is None else env).get(ENV, "").strip()
    if not raw:
        return None
    try:
        doc = json.loads(raw)
    except ValueError:
        return {"error": f"${ENV} is not JSON"}
    return doc if isinstance(doc, dict) else {"error": f"${ENV} is not a JSON object"}


def main(argv: Optional[Sequence[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("specs", nargs="*", help="name=spec, for server, agent, client, edge")
    ap.add_argument("--pin", action="append", default=[], help="name=label:commit, a pin the consumer records")
    ap.add_argument("--consumer-commit", default=os.environ.get("GITHUB_SHA", ""))
    ap.add_argument("--json", action="store_true")
    args = ap.parse_args(argv)
    specs, pins = {}, {}
    for kv in args.specs:
        k, _, v = kv.partition("=")
        specs[k] = v
    for kv in args.pin:
        k, _, v = kv.partition("=")
        label, _, sha = v.rpartition(":")
        pins[k] = (label, sha)
    try:
        comps = resolve_all(specs, pins=pins, consumer_commit=args.consumer_commit)
    except ResolveError as e:
        print(f"::error::{e}", file=sys.stderr)
        return 1
    for c in comps.values():
        if c.note and c.status == RESOLVED and c.source == LATEST_FALLBACK:
            print(f"::warning::{c.note}", file=sys.stderr)
    if args.json:
        print(json.dumps(identities(comps), indent=1, sort_keys=True))
    else:
        for c in comps.values():
            print(f"{c.name:>6}: {c.status:<13} {c.form:<9} {c.version or c.commit or '-'}"
                  + (f"   # {c.note}" if c.note else ""))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
