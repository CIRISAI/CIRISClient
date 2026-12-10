"""Components installed for a mesh-holding job: what `resolve` decided, put on this runner, before the mesh clock.

    ciris-harness install --work "$W"                  # reads $HARNESS_COMPONENTS; writes <work>/installed.json

`resolve` decides each component ONCE (components.py); this module installs exactly that decision, each into its own
venv under the work directory, and checks what it installed is what was decided:

  server  pin, vX.Y.Z      pip install ciris-server==<the release's PyPI version>
          test-X.Y.Z-<8>   the candidate prerelease's wheels from its GitHub release (`gh release download`), then
                           pip install --find-links <those> ciris-server==X.Y.Z (never from an index alone)
          pypi:X.Y.Z       pip download --no-deps, the file's sha256 checked against the one `resolve` recorded from
                           PyPI, then installed from that file
          wheel:<url>      fetched again, its sha256 checked against the run's, then installed from the file
          build:<ref>      UNIMPLEMENTED, by name: a build from source (a Rust build for the server, a wheel build for
                           the agent) is not run by this harness. Give a release, or a local binary (`--server-bin`)
  agent   the same forms, with ciris-agent
  client  never installed here: an app is the platform job's
  edge    nothing of its own: it is the server build's pin (an `edge:` rev is unimplemented in components.py)

After an install the server's `ciris-server --version` must name the decided version, or the install FAILED: a
runner that quietly installed something else is the drift the resolver exists to stop (CIRISClient#166).

A local binary (`--server-bin PATH`, for a run on a desktop) is recorded as `local` with what its `--version` says;
it is never presented as the resolved release.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable, Optional

from ciris_harness import components as comp

INSTALLED, LOCAL, UNIMPLEMENTED, UNUSED, FAILED = "installed", "local", "unimplemented", "unused", "failed"
INSTALLABLE = ("server", "agent")
CONSOLE = {"server": "ciris-server", "agent": "ciris-agent"}
STATE = "installed.json"


@dataclass
class Installed:
    name: str
    status: str
    version: str = ""
    bin: str = ""
    python: str = ""
    note: str = ""
    detail: dict = field(default_factory=dict)

    @property
    def usable(self) -> bool:
        return self.status in (INSTALLED, LOCAL)

    def as_dict(self) -> dict:
        return {"name": self.name, "status": self.status, "version": self.version, "bin": self.bin,
                "python": self.python, "note": self.note, "detail": dict(self.detail)}


def _venv_bin(venv: Path) -> Path:
    return venv / ("Scripts" if os.name == "nt" else "bin")


def _run(cmd: list, **kw) -> subprocess.CompletedProcess:
    return subprocess.run(cmd, capture_output=True, text=True, **kw)


def version_of(binary: str, run: Callable = _run) -> str:
    """What `<bin> --version` says on its first line ("ciris-server 0.6.7" -> "0.6.7"), or ""."""
    try:
        got = run([binary, "--version"], timeout=60)
    except (OSError, subprocess.TimeoutExpired):
        return ""
    first = (got.stdout or "").strip().splitlines()[:1]
    return first[0].split()[-1].lstrip("v") if first and first[0].split() else ""


def _sha256(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


def install_one(c: dict, work: Path, *, run: Callable = _run, fetch: Callable = comp.fetch,
                python: str = sys.executable) -> Installed:
    """One component identity (components.Component.as_dict()) installed into <work>/venvs/<name>."""
    name, form, status = c.get("name"), c.get("form"), c.get("status")
    if status == comp.UNUSED or form == "none":
        return Installed(name, UNUSED, note=c.get("note") or f"{name} is not part of this run")
    if name == "client":
        return Installed(name, UNUSED, note="the client is installed by the platform job (an app), never here")
    if name == "edge":
        return Installed(name, UNIMPLEMENTED if status == comp.UNIMPLEMENTED else UNUSED,
                         note=c.get("note") or "edge is the server build's own pin; nothing to install")
    if status == comp.UNIMPLEMENTED:
        return Installed(name, UNIMPLEMENTED, note=c.get("note") or "unimplemented")
    if form == "build":
        return Installed(name, UNIMPLEMENTED, version=c.get("version", ""),
                         note=f"{name} build:{(c.get('detail') or {}).get('ref', '')} needs a build from source (a "
                              "Rust build for the server, a wheel build for the agent), which this harness does not "
                              "run; give a release (vX.Y.Z, pypi:, wheel:) or a local binary (--server-bin)")
    dist = comp.PYPI_NAMES[name]
    detail = c.get("detail") or {}
    venv = Path(work) / "venvs" / name
    dl = Path(work) / "downloads" / name
    dl.mkdir(parents=True, exist_ok=True)
    got = run([python, "-m", "venv", str(venv)], timeout=300)
    if got.returncode != 0:
        return Installed(name, FAILED, note=f"python -m venv failed: {(got.stderr or got.stdout)[-400:]}")
    py = str(_venv_bin(venv) / ("python.exe" if os.name == "nt" else "python"))
    pip = [py, "-m", "pip", "install", "--quiet", "--disable-pip-version-check"]
    want = ""
    if form in ("pin", "tag"):
        want = str(detail.get("pypi") or c.get("version", "")).lstrip("v")
        cmd = pip + [f"{dist}=={want}"]
    elif form == "candidate":
        want = str(detail.get("pypi") or "")
        tag = c.get("version", "")
        g = run(["gh", "release", "download", tag, "-R", comp.REPOS[name], "-p", "*.whl", "-D", str(dl),
                 "--clobber"], timeout=600)
        if g.returncode != 0:
            return Installed(name, FAILED, want, note=f"gh release download {tag}: {(g.stderr or g.stdout)[-400:]}")
        cmd = pip + ["--find-links", str(dl), f"{dist}=={want}"]
    elif form == "pypi":
        want = c.get("version", "")
        g = run([py, "-m", "pip", "download", "--quiet", "--no-deps", "--only-binary", ":all:", "-d", str(dl),
                 f"{dist}=={want}"], timeout=600)
        if g.returncode != 0:
            return Installed(name, FAILED, want, note=f"pip download {dist}=={want}: {(g.stderr or g.stdout)[-400:]}")
        files = sorted(dl.glob("*.whl"))
        if not files:
            return Installed(name, FAILED, want, note=f"pip download {dist}=={want} left no wheel")
        f = files[-1]
        known = {x.get("filename"): x.get("sha256") for x in detail.get("files") or []}
        if f.name not in known:
            return Installed(name, FAILED, want, note=f"{f.name} is not among the files resolve recorded for "
                                                      f"{dist}=={want} ({sorted(known)})")
        if known[f.name] != _sha256(f):
            return Installed(name, FAILED, want, note=f"{f.name} has sha256 {_sha256(f)}, resolve recorded "
                                                      f"{known[f.name]}")
        cmd = pip + [str(f)]
    elif form == "wheel":
        want = c.get("version", "")
        data = fetch(detail["url"])
        if hashlib.sha256(data).hexdigest() != detail.get("sha256"):
            return Installed(name, FAILED, want, note=f"{detail['url']} no longer has the sha256 the run named "
                                                      f"({detail.get('sha256')})")
        f = dl / detail.get("filename", "component.whl")
        f.write_bytes(data)
        cmd = pip + [str(f)]
    else:
        return Installed(name, UNIMPLEMENTED, note=f"{name} form {form!r} is not installed by this harness")
    got = run(cmd, timeout=1200)
    if got.returncode != 0:
        return Installed(name, FAILED, want, note=f"{' '.join(cmd[3:])[:200]}: {(got.stderr or got.stdout)[-600:]}")
    binary = _venv_bin(venv) / (CONSOLE[name] + (".exe" if os.name == "nt" else ""))
    inst = Installed(name, INSTALLED, want, str(binary) if binary.exists() else "", py,
                     detail={"venv": str(venv), "form": form})
    if name == "server":
        if not binary.exists():
            return Installed(name, FAILED, want, note=f"{dist}=={want} installed no `{CONSOLE[name]}` console script")
        says = version_of(str(binary), run)
        inst.detail["says"] = says
        if want and says != want:
            return Installed(name, FAILED, want, str(binary), py,
                             note=f"the installed ciris-server says {says or 'nothing'} to --version; the run "
                                  f"resolved {want}")
    return inst


def install(identities: Optional[dict], work: Path, *, local: Optional[dict] = None, run: Callable = _run,
            fetch: Callable = comp.fetch, only=INSTALLABLE) -> dict:
    """name -> Installed for every installable component; `local` maps a name to a binary on this machine."""
    out: dict = {}
    local = local or {}
    for name in only:
        if name in local:
            b = str(Path(local[name]).resolve())
            out[name] = Installed(name, LOCAL, version_of(b, run), b, sys.executable,
                                  note=f"a local binary ({b}), not the resolved release",
                                  detail={"says": version_of(b, run)})
            continue
        c = (identities or {}).get(name)
        if not isinstance(c, dict):
            out[name] = Installed(name, UNUSED, note=f"{name}: resolve named no identity")
            continue
        out[name] = install_one(c, work, run=run, fetch=fetch)
    Path(work).mkdir(parents=True, exist_ok=True)
    (Path(work) / STATE).write_text(json.dumps({k: v.as_dict() for k, v in out.items()}, indent=1),
                                    encoding="utf-8")
    return out


def main(argv: Optional[list] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--work", default=os.environ.get("RUNNER_TEMP", ".") + "/harness")
    ap.add_argument("--server-bin", help="a local ciris-server instead of the resolved one (recorded as local)")
    args = ap.parse_args(argv)
    out = install(comp.from_env(), Path(args.work), local={"server": args.server_bin} if args.server_bin else None)
    for v in out.values():
        print(f"{v.name:>6}: {v.status:<13} {v.version or '-'} {v.bin}" + (f"   # {v.note}" if v.note else ""))
    return 1 if any(v.status == FAILED for v in out.values()) else 0


if __name__ == "__main__":
    raise SystemExit(main())
