#!/usr/bin/env python3
"""The iPhone app's part of waking a closed phone (CSD-155, step 2): its words, and their place in the Xcode project.

Apple shows the alert by itself, with the app closed. The server names two sentences by key, so they must lie in the
app as `<language>.lproj/Localizable.strings`:
  push_wake_title   the app's name
  push_wake_body    `mobile.notifications_something_new` of the locale bundle, the sentence Android shows

  gen_ios_push.py --write [--ios <iosApp dir>]   make the files, and list them and the delegate in the project
  gen_ios_push.py --check [--ios <iosApp dir>]   fail when one is missing, stale or not in the project, or when the
                                                 push entitlement or the delegate is not there
  gen_ios_push.py --self-test

`--ios` is for a consumer's own Xcode project (CIRISAgent's apps/ios). Stdlib only.
"""
import argparse, hashlib, json, plistlib, re, shutil, sys, tempfile
from pathlib import Path

IOS = Path(__file__).resolve().parents[1] / "iosApp"
KEY = ("mobile", "notifications_something_new")
# Apple's name for a language where it is not the bundle's own.
LPROJ = {"zh": "zh-Hans"}
DELEGATE = "PushDelegate.swift"


def fail(msg: str):
    raise SystemExit(f"[FAIL] {msg}")


def words(ios: Path) -> dict[str, str]:
    out = {}
    for f in sorted((ios / "iosApp" / "localization").glob("*.json")):
        if f.name == "manifest.json":
            continue
        doc = json.loads(f.read_text(encoding="utf-8"))
        text = doc.get(KEY[0], {}).get(KEY[1])
        if not isinstance(text, str) or not text.strip():
            fail(f"{f} has no {'.'.join(KEY)}")
        out[LPROJ.get(f.stem, f.stem)] = text
    if "en" not in out:
        fail(f"no locale bundles found under {ios}/iosApp/localization")
    return out


def strings(text: str) -> str:
    esc = text.replace("\\", "\\\\").replace('"', '\\"').replace("\n", "\\n")
    return ("/* Made by client/tools/gen_ios_push.py from the locale bundles. The server names these keys. */\n"
            f'"push_wake_title" = "CIRIS";\n"push_wake_body" = "{esc}";\n')


def uid(name: str) -> str:
    return hashlib.sha256(f"ciris-ios-push:{name}".encode()).hexdigest()[:24].upper()


def once(s: str, anchor: str, new: str, after: bool = False) -> str:
    if s.count(anchor) != 1:
        fail(f"the project has {s.count(anchor)} of {anchor!r}, not one")
    return s.replace(anchor, anchor + new if after else new + anchor)


def project(s: str, langs: list[str]) -> str:
    """The project with the delegate, the strings and their languages listed. Listing twice changes nothing."""
    ref, build = uid("delegate"), uid("delegate-build")
    if DELEGATE not in s:
        s = once(s, "/* End PBXBuildFile section */", f"\t\t{build} /* {DELEGATE} in Sources */ = {{isa = PBXBuildFile; fileRef = {ref} /* {DELEGATE} */; }};\n")
        s = once(s, "/* End PBXFileReference section */", f'\t\t{ref} /* {DELEGATE} */ = {{isa = PBXFileReference; lastKnownFileType = sourcecode.swift; path = {DELEGATE}; sourceTree = "<group>"; }};\n')
        s, n = re.subn(r"(\n\t+)([0-9A-F]{24} /\* AppleSignInHelper\.swift \*/,)", rf"\g<1>{ref} /* {DELEGATE} */,\g<1>\g<2>", s)
        s, m = re.subn(r"(\n\t+)([0-9A-F]{24} /\* AppleSignInHelper\.swift in Sources \*/,)", rf"\g<1>{build} /* {DELEGATE} in Sources */,\g<1>\g<2>", s)
        if (n, m) != (1, 1):
            fail(f"the project lists AppleSignInHelper.swift {n} and {m} times, not once each: no place for the delegate")
    group, gbuild = uid("strings"), uid("strings-build")
    if group not in s:
        s = once(s, "/* End PBXBuildFile section */", f"\t\t{gbuild} /* Localizable.strings in Resources */ = {{isa = PBXBuildFile; fileRef = {group} /* Localizable.strings */; }};\n")
        s, n = re.subn(r"(\n\t+)([0-9A-F]{24} /\* AppleSignInHelper\.swift \*/,)", rf"\g<1>{group} /* Localizable.strings */,\g<1>\g<2>", s)
        s, m = re.subn(r"(\n\t+)([0-9A-F]{24} /\* Resources\.zip in Resources \*/,)", rf"\g<1>{gbuild} /* Localizable.strings in Resources */,\g<1>\g<2>", s)
        if (n, m) != (1, 1):
            fail(f"no place for the strings in the project ({n}, {m})")
        s = once(s, "/* Begin XCBuildConfiguration section */", "/* Begin PBXVariantGroup section */\n/* End PBXVariantGroup section */\n\n")
    refs = "".join(f'\t\t{uid(l)} /* {l} */ = {{isa = PBXFileReference; lastKnownFileType = text.plist.strings; name = "{l}"; path = "{l}.lproj/Localizable.strings"; sourceTree = "<group>"; }};\n' for l in langs)
    s = re.sub(r'\t\t[0-9A-F]{24} /\* [\w-]+ \*/ = \{isa = PBXFileReference; lastKnownFileType = text\.plist\.strings; [^\n]*\n', "", s)
    s = once(s, "/* End PBXFileReference section */", refs)
    kids = "".join(f"\t\t\t\t{uid(l)} /* {l} */,\n" for l in langs)
    body = (f"\t\t{group} /* Localizable.strings */ = {{\n\t\t\tisa = PBXVariantGroup;\n\t\t\tchildren = (\n{kids}\t\t\t);\n"
            '\t\t\tname = Localizable.strings;\n\t\t\tsourceTree = "<group>";\n\t\t};\n')
    s, n = re.subn(r"(/\* Begin PBXVariantGroup section \*/\n).*?(/\* End PBXVariantGroup section \*/)", lambda m: m[1] + body + m[2], s, flags=re.S)
    if n != 1:
        fail("the project's variant groups were not found")
    regions = "".join(f'\t\t\t\t{l if l.isalnum() else chr(34) + l + chr(34)},\n' for l in ["Base", *langs])
    s, n = re.subn(r"(knownRegions = \(\n).*?(\t\t\t\);)", lambda m: m[1] + regions + m[2], s, flags=re.S)
    if n != 1:
        fail("the project's knownRegions were not found")
    return s


def wanted(ios: Path) -> dict[Path, str]:
    w = words(ios)
    out = {ios / "iosApp" / f"{l}.lproj" / "Localizable.strings": strings(t) for l, t in w.items()}
    p = ios / "iosApp.xcodeproj" / "project.pbxproj"
    out[p] = project(p.read_text(encoding="utf-8"), sorted(w))
    return out


def check(ios: Path) -> list[str]:
    bad = []
    want = wanted(ios)
    for p, text in want.items():
        if not p.exists():
            bad.append(f"{p} is missing")
        elif p.read_text(encoding="utf-8") != text:
            bad.append(f"{p} is stale")
    bad += [f"{p} belongs to no locale bundle" for p in (ios / "iosApp").glob("*.lproj/Localizable.strings") if p not in want]
    ent = plistlib.loads((ios / "iosApp" / "iosApp.entitlements").read_bytes())
    if ent.get("aps-environment") not in ("development", "production"):
        bad.append("iosApp.entitlements has no aps-environment: Apple gives such an app no address")
    d = ios / "iosApp" / DELEGATE
    if not d.exists() or "didRegisterForRemoteNotificationsWithDeviceToken" not in d.read_text(encoding="utf-8"):
        bad.append(f"{DELEGATE} does not pass Apple's answer on")
    if not re.search(r"@UIApplicationDelegateAdaptor\(PushDelegate\.self\)", (ios / "iosApp" / "iosAppApp.swift").read_text(encoding="utf-8")):
        bad.append("iosAppApp.swift does not use PushDelegate")
    return bad


def self_test() -> None:
    with tempfile.TemporaryDirectory() as t:
        ios = Path(t) / "ios"
        shutil.copytree(IOS / "iosApp", ios / "iosApp")
        shutil.copytree(IOS / "iosApp.xcodeproj", ios / "iosApp.xcodeproj")
        assert check(ios) == [], check(ios)
        de = ios / "iosApp" / "de.lproj" / "Localizable.strings"
        app = ios / "iosApp" / "iosAppApp.swift"
        ent = ios / "iosApp" / "iosApp.entitlements"
        proj = ios / "iosApp.xcodeproj" / "project.pbxproj"
        for p, edit in ((de, lambda s: s.replace("CIRIS", "X")), (app, lambda s: s.replace("PushDelegate", "Other")),
                        (ent, lambda s: s.replace("aps-environment", "aps-other")), (proj, lambda s: s.replace(f"{uid('de')} /* de */,", ""))):
            good = p.read_text(encoding="utf-8")
            p.write_text(edit(good), encoding="utf-8")
            assert check(ios), f"a broken {p.name} passes"
            p.write_text(good, encoding="utf-8")
        de.unlink()
        assert check(ios), "a missing language passes"
    print("[OK] self-test: a stale, a missing and an unlisted language, a lost entitlement and a lost delegate all fail")


def main() -> None:
    a = argparse.ArgumentParser()
    a.add_argument("--write", action="store_true"); a.add_argument("--check", action="store_true")
    a.add_argument("--self-test", action="store_true"); a.add_argument("--ios", type=Path, default=IOS)
    o = a.parse_args()
    if o.self_test:
        return self_test()
    if o.write:
        for p, text in wanted(o.ios).items():
            p.parent.mkdir(exist_ok=True); p.write_text(text, encoding="utf-8")
    bad = check(o.ios)
    if bad:
        fail("\n       ".join(bad))
    print(f"[OK] the iPhone's wake has its words in {len(words(o.ios))} languages, its entitlement and its delegate")


if __name__ == "__main__":
    main()
