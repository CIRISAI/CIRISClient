#!/usr/bin/env python3
"""Publish the card runner's inputs as one release asset per client tag (CIRISClient#431).

    python3 packaging/cards_bundle.py --build dist/ciris-client-<v>-cards.zip
    python3 packaging/cards_bundle.py --build out.zip --root <a checkout of a tag>
    python3 packaging/cards_bundle.py --verify ciris-client-<v>-cards.zip
    python3 packaging/cards_bundle.py --build out.zip --client-version <v>   # a preview: <VERSION>+preview.g<sha>
    python3 packaging/cards_bundle.py --verify out.zip --client-version <v>  # and the manifest must say <v>

WHY. CIRISServer and CIRISAgent drive this client's UI with CIRISHarness's card first run, and each vendored the
runner's inputs at a client tag. Vendoring ~30 cards per client bump is the drift those repos are trying to stop, and
CIRISAgent cannot vendor them at all (its pre-commit hook refuses files over 250 KB; check_csd5.py is ~389 KB). So the
release carries them: `ciris-client-<VERSION>-cards.zip`, and CIRISHarness fetches and unpacks it.

THE FORMAT IS A CONTRACT (bundle 1). Inside the zip, every file sits at its path in this repository, so the card
model (which finds its data relative to itself, `ROOT = parents[1]`) runs from the unpacked directory as it runs here.
At the zip root:

  manifest.json               {"bundle": 1, "client_version": <VERSION>, "commit": <HEAD sha>,
                               "files": {<path>: <sha256 hex>, ...}}  every other entry of the zip, and only those
  ciris-harness.fragment.json the card members of a consumer's ciris-harness.json (`cards`, `registry`, `card_model`,
                               `overlays`, `destinations`, `cases`, `dials`), paths RELATIVE TO THE ZIP ROOT

A consumer merges the fragment into its own manifest with the unpacked directory as the base (docs/cards-bundle.md).

WHAT IS IN IT. The members' paths, plus what the card model needs to run from the zip alone: every module of this
repo `check_csd5.py` imports (found by scanning it, transitively), and the data files it reads while loading and
exploring a card (`MODEL_DATA`), and the client Kotlin the route map is built from (`ROUTE_MAP_SOURCES`: loading a
card checks its `via:` routes against it; ~2 MB of the zip). It does NOT carry what only the full gate reads (the
baselines, `formal/`, the rest of `client/` for the tag scan), so `check_csd5.py` with no arguments does not pass
from the zip; planning, covering and the explorer do. Files are listed from git (`git ls-files`), so nothing untracked or ignored rides
along. The zip is deterministic: sorted entries, fixed timestamps and modes, one compression level; two builds of
the same tree are byte-identical. A dirty tree is refused unless `--allow-dirty`, because the manifest names a commit
and a dirty build would not be that commit.

`--client-version` is for preview.yml, whose assets are named for `<VERSION>+preview.g<sha>`: the manifest then says
that string instead of VERSION's, so `client_version` equals the version in the asset's name without the tree being
edited (VERSION is in the dirty check). With `--verify` it asserts the manifest says exactly that string.

Stdlib only.
"""

from __future__ import annotations

import argparse
import hashlib
import io
import json
import re
import subprocess
import sys
import zipfile
from pathlib import Path

BUNDLE_VERSION = 1
MANIFEST = "manifest.json"
FRAGMENT = "ciris-harness.fragment.json"

#: The fragment: harness member -> its path in this repository, which is also its path in the zip.
MEMBERS = {
    "cards": "FSD/CSD",
    "registry": "packaging/csd5/ui_primitives.json",
    "card_model": "packaging/check_csd5.py",
    "overlays": "testing/gate/case_overlays",
    "destinations": "testing/gate/case_overlays/destinations/first_run.yaml",
    "cases": "packaging/csd5/cases.json",
    "dials": "testing/gate/dials",
}
#: Carried but not a member: the flows the card runner's flows read.
EXTRA_PATHS = ("testing/flows",)
#: Data the card model reads while it loads and explores a card, relative to its ROOT. Not members of the harness
#: configuration (check_csd5.py reads them by its own constants), so they are not in the fragment; without them a
#: card that names a `row:` or a `reason:` cannot be loaded. A path a tree does not have is skipped (an older tag).
MODEL_DATA = (
    "packaging/model/transitions.json",
    "client/ceg/namespace_registry.json",
    "client/shared/src/desktopMain/resources/localization/en.json",
)
#: The Kotlin the route map reads (check_csd_routes.py: SHARED and GEN_DIR). Loading a card checks every `via:` it
#: names against the routes the client calls, and that map is built from the client's source, not stored; so the
#: bundle carries the `.kt` files under these directories and nothing else of `client/`.
ROUTE_MAP_SOURCES = (
    "client/shared/src/commonMain/kotlin",
    "client/generated-api/src/commonMain/kotlin/ai/ciris/api/apis",
)

#: Fixed entry metadata, so a build is a function of the files alone.
ZIP_DATE = (1980, 1, 1, 0, 0, 0)
ZIP_MODE = 0o100644 << 16


class BundleError(Exception):
    pass


def git(root: Path, *args: str) -> str:
    return subprocess.run(["git", "-C", str(root), *args], check=True, capture_output=True, text=True).stdout


def local_imports(root: Path, module: str) -> list[str]:
    """`module` and every module of the same directory it imports, transitively (repo paths, sorted)."""
    seen: set[str] = set()
    todo = [module]
    while todo:
        rel = todo.pop()
        if rel in seen:
            continue
        seen.add(rel)
        path = root / rel
        text = path.read_text(encoding="utf-8")
        for m in re.finditer(r"^\s*(?:import\s+([\w.]+)|from\s+([\w.]+)\s+import)", text, re.M):
            name = (m.group(1) or m.group(2)).split(".")[0]
            sibling = path.parent / f"{name}.py"
            if sibling.is_file():
                todo.append(str(sibling.relative_to(root)))
    return sorted(seen)


def pathspecs(root: Path) -> list[str]:
    """The git pathspecs the bundle is listed from (and the ones a dirty check looks at)."""
    model = MEMBERS["card_model"]
    paths = ["VERSION"] + list(MEMBERS.values()) + list(EXTRA_PATHS)
    paths += local_imports(root, model) if (root / model).is_file() else []
    paths += [p for p in MODEL_DATA if (root / p).is_file()]
    return paths + [f"{d}/*.kt" for d in ROUTE_MAP_SOURCES if (root / d).is_dir()]


def collect(root: Path) -> list[str]:
    """Every repo path the bundle carries, sorted."""
    missing = [p for p in list(MEMBERS.values()) + list(EXTRA_PATHS) if not (root / p).exists()]
    if missing:
        raise BundleError(f"{root} has no {missing}; it is not a client tree this bundle knows")
    listed = [l for l in git(root, "ls-files", "-z", "--", *pathspecs(root)[1:]).split("\0") if l]
    files = sorted({p for p in listed if (root / p).is_file()})
    for want in [MEMBERS["registry"], MEMBERS["card_model"], MEMBERS["cases"], MEMBERS["destinations"]]:
        if want not in files:
            raise BundleError(f"{want} is not a tracked file of {root}")
    return files


def entry(name: str, data: bytes) -> tuple[zipfile.ZipInfo, bytes]:
    info = zipfile.ZipInfo(name, ZIP_DATE)
    info.compress_type = zipfile.ZIP_DEFLATED
    info.create_system = 3
    info.external_attr = ZIP_MODE
    return info, data


def build(root: Path, out: Path, allow_dirty: bool = False, client_version: str | None = None) -> dict:
    root = root.resolve()
    # Dirty means a file the bundle carries (or would carry: an untracked one under its paths) differs from HEAD.
    # Elsewhere does not count: publish.yml downloads the mobile artifacts into the checkout before this runs.
    dirty = git(root, "status", "--porcelain", "--", *pathspecs(root))
    if dirty.strip() and not allow_dirty:
        raise BundleError(f"{root} is dirty where the bundle reads (git status --porcelain):\n{dirty.rstrip()}\n"
                          "Commit, or pass --allow-dirty")
    files = collect(root)
    fragment = json.dumps(MEMBERS, indent=2, sort_keys=False).encode() + b"\n"
    blobs = {p: (root / p).read_bytes() for p in files}
    blobs[FRAGMENT] = fragment
    manifest = {
        "bundle": BUNDLE_VERSION,
        "client_version": client_version or (root / "VERSION").read_text(encoding="utf-8").strip(),
        "commit": git(root, "rev-parse", "HEAD").strip(),
        "files": {p: hashlib.sha256(blobs[p]).hexdigest() for p in sorted(blobs)},
    }
    blobs[MANIFEST] = json.dumps(manifest, indent=2).encode() + b"\n"
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", compresslevel=9) as z:
        for name in sorted(blobs):
            info, data = entry(name, blobs[name])
            z.writestr(info, data)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(buf.getvalue())
    return manifest


def verify(path: Path, client_version: str | None = None) -> list[str]:
    """Problems with a bundle (empty when it is sound): every sha256, no stray entry, the fragment's paths exist."""
    problems: list[str] = []
    with zipfile.ZipFile(path) as z:
        names = set(z.namelist())
        if MANIFEST not in names:
            return [f"{path}: no {MANIFEST}"]
        manifest = json.loads(z.read(MANIFEST))
        if manifest.get("bundle") != BUNDLE_VERSION:
            problems.append(f"{MANIFEST}: bundle is {manifest.get('bundle')!r}, this verifier reads {BUNDLE_VERSION}")
        for key in ("client_version", "commit"):
            if not manifest.get(key):
                problems.append(f"{MANIFEST}: `{key}` is missing")
        if client_version is not None and manifest.get("client_version") != client_version:
            problems.append(f"{MANIFEST}: client_version is {manifest.get('client_version')!r}, expected {client_version!r}")
        files = manifest.get("files") or {}
        for name, digest in sorted(files.items()):
            if name not in names:
                problems.append(f"{name}: listed in {MANIFEST}, not in the zip")
            elif hashlib.sha256(z.read(name)).hexdigest() != digest:
                problems.append(f"{name}: sha256 differs from {MANIFEST}")
        for name in sorted(names - set(files) - {MANIFEST}):
            problems.append(f"{name}: in the zip, not listed in {MANIFEST}")
        if FRAGMENT not in names:
            problems.append(f"no {FRAGMENT}")
        else:
            frag = json.loads(z.read(FRAGMENT))
            if set(frag) != set(MEMBERS):
                problems.append(f"{FRAGMENT}: members {sorted(frag)}, expected {sorted(MEMBERS)}")
            for member, rel in sorted(frag.items()):
                if not isinstance(rel, str) or not (rel in names or any(n.startswith(rel.rstrip("/") + "/") for n in names)):
                    problems.append(f"{FRAGMENT}: `{member}` names {rel!r}, which the zip does not hold")
    return problems


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    g = ap.add_mutually_exclusive_group(required=True)
    g.add_argument("--build", type=Path, metavar="ZIP", help="write the bundle here")
    g.add_argument("--verify", type=Path, metavar="ZIP", help="check a bundle's sha256s and fragment")
    ap.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[1],
                    help="the client tree to build from (default: this checkout)")
    ap.add_argument("--allow-dirty", action="store_true", help="build from a tree with uncommitted changes")
    ap.add_argument("--client-version", metavar="V",
                    help="--build: write V as client_version instead of VERSION's; --verify: require it to be V")
    a = ap.parse_args(argv)
    try:
        if a.build:
            m = build(a.root, a.build, a.allow_dirty, a.client_version)
            data = a.build.read_bytes()
            print(f"built {a.build}: {len(m['files'])} files, {len(data)} bytes, "
                  f"sha256 {hashlib.sha256(data).hexdigest()} (client {m['client_version']} @ {m['commit'][:12]})")
            return 0
        problems = verify(a.verify, a.client_version)
    except (BundleError, subprocess.CalledProcessError, zipfile.BadZipFile, OSError, ValueError) as e:
        print(f"FAIL {e}", file=sys.stderr)
        return 1
    for p in problems:
        print(f"FAIL {p}", file=sys.stderr)
    if not problems:
        print(f"ok {a.verify}")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
