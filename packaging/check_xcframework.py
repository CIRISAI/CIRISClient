#!/usr/bin/env python3
"""Is this the iOS framework of THIS version, with both of its halves?

    python3 packaging/check_xcframework.py path/to/shared.xcframework           # against VERSION
    python3 packaging/check_xcframework.py path/to/shared.xcframework 0.7.2     # against any version
    python3 packaging/check_xcframework.py --self-test

An `.xcframework` is a directory of slices, one per target. `publish.yml` puts it together from two links that ran on two
machines, or takes one a person's Mac built, so what is about to be attached is asked itself instead of the steps before it:

  * both slices are there, `ios-arm64` for a phone and `ios-arm64-simulator` for the harness, each with a binary, its
    header and its `Info.plist`;
  * each binary holds this version. `generateBuildFlavor` compiles CLIENT_VERSION into the client, and the banner that asks
    a person to update compares with it: a cached or prebuilt framework of another version would show that banner to everybody.

THE VERSION STANDS THERE AS UTF-16. Kotlin/Native keeps a string literal as UTF-16, so `strings | grep 0.7.1` finds nothing
in a framework that is right (0.7.1's: no hit as ASCII, three in each slice as UTF-16). The digits around it are looked at
too: 0.7.1 is no answer to 0.7.10 or 10.7.1.

Stdlib only; reads the binaries (about 270 MB each) once.
"""
from __future__ import annotations

import re
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
SLICES = ("ios-arm64", "ios-arm64-simulator")


def holds(binary: bytes, version: str) -> bool:
    digit = rb"(?:[0-9.]\x00)"
    return re.search(rb"(?<!" + digit + rb")" + re.escape(version.encode("utf-16-le")) + rb"(?!" + digit + rb")", binary) is not None


def problems(xcframework: Path, version: str) -> list[str]:
    if not (xcframework / "Info.plist").is_file():
        return [f"{xcframework} is no .xcframework: it has no Info.plist"]
    out = []
    for s in SLICES:
        framework = xcframework / s / "shared.framework"
        binary = framework / "shared"
        if not binary.is_file() or not binary.stat().st_size:
            out.append(f"{s}: no binary at {binary.relative_to(xcframework)}")
            continue
        if not (framework / "Headers" / "shared.h").is_file():
            out.append(f"{s}: no header, so nothing in Swift can name the client")
        if not holds(binary.read_bytes(), version):
            out.append(f"{s}: the binary does not hold the version {version}, so it was built from other sources")
    return out


def self_test() -> int:
    def put(at: Path, versions: dict[str, str], *, header: bool = True, plist: bool = True) -> Path:
        x = at / "shared.xcframework"
        for s, v in versions.items():
            f = x / s / "shared.framework"
            (f / "Headers").mkdir(parents=True)
            (f / "shared").write_bytes(b"\xcf\xfa\xed\xfe" + v.encode("utf-16-le") + b"\0\0end")
            if header:
                (f / "Headers" / "shared.h").write_text("@end")
        x.mkdir(exist_ok=True)
        if plist:
            (x / "Info.plist").write_text("<plist/>")
        return x

    both = dict.fromkeys(SLICES, "v0.7.1!")
    cases = (
        ("both slices of this version", both, {}, 0),
        ("another version's", dict.fromkeys(SLICES, "0.7.2"), {}, 2),
        ("one slice another version's", {**both, "ios-arm64": "0.6.13"}, {}, 1),
        ("a version that only begins like it", dict.fromkeys(SLICES, "0.7.10"), {}, 2),
        ("a version that only ends like it", dict.fromkeys(SLICES, "10.7.1"), {}, 2),
        ("one slice missing", {"ios-arm64": "0.7.1"}, {}, 1),
        ("no header", both, {"header": False}, 2),
        ("not an xcframework", both, {"plist": False}, 1),
    )
    bad = 0
    for what, versions, how, want in cases:
        with tempfile.TemporaryDirectory() as d:
            got = problems(put(Path(d), versions, **how), "0.7.1")
        ok = len(got) == want
        bad += not ok
        print(f"[self-test] {what}: {len(got)} problem(s)" + ("" if ok else f", expected {want}: {got}"))
    print("[OK] self-test" if not bad else f"[FAIL] {bad} case(s)")
    return 1 if bad else 0


def main() -> int:
    argv = sys.argv[1:]
    if argv == ["--self-test"]:
        return self_test()
    if not argv or len(argv) > 2:
        print(__doc__.split("\n\n")[1], file=sys.stderr)
        return 2
    version = argv[1] if len(argv) == 2 else (REPO / "VERSION").read_text(encoding="utf-8").strip()
    found = problems(Path(argv[0]), version)
    for p in found:
        print(f"[FAIL] {p}")
    if not found:
        print(f"[OK] both slices are there and hold the version {version}")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
