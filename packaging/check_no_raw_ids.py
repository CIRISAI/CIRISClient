#!/usr/bin/env python3
"""NO RAW ID IN A PRIMARY TEXT SLOT (CIRISClient#406, part of #381).

    python3 packaging/check_no_raw_ids.py              # the tree; nonzero on a new finding
    python3 packaging/check_no_raw_ids.py --self-test  # each plant red, the clean twin green
    python3 packaging/check_no_raw_ids.py --list       # every finding, baseline included

THE RULE. A person is shown a NAME: the one the node serves (0.6.7+, `/v1/self/name`, a contact's or
a room's `display_name`), "your <device>", or a stated fallback ("someone you haven't named yet").
A key id, a urn or a row hash goes only in a details or copy affordance: never in a title, a header
or a sentence. Eric, 2026-12-11: a chat titled "9UyQcGYmCA7x…", a message card headed by its 64-hex
row hash, "attested by I8EGTKixZOv9…", and "Waiting for urn:ietf:params:oauth:ckt:sha-256:…'s key".

WHAT IS A PRIMARY TEXT SLOT, in Kotlin (client/shared/src/commonMain, stdlib `re`, no build):
  - the first argument of `Text(`;
  - `title =` and `headline =` (a row's, a card's, a sheet's title);
  - a sentence's person: the `"who"`, `"name"`, `"names"` or `"owner"` argument of `localizedString`.
A slot is RAW when it is fed straight by a key producer (`keyLabel(`, `shortKey(`, `keyBody(`,
`truncMid(`), or by a member that is an id (`.keyId`, `.attestationId`, `.deferralId`,
`.communityId`, `.occurrenceKeyId`, `.nodeKeyId`, `.urn`). A mono meta line, a receipt, a copy
button and a details sheet are not primary slots and are not scanned.

In a card (FSD/CSD/*.md), the `csd:states` and `csd:view` blocks say what the screen draws; a
literal `urn:ietf:` or a 64-hex string there is a raw id written into what a person reads.

THE BASELINE. `packaging/raw_ids_baseline.json` lists the findings that stood when the check landed,
each with why (an operator screen whose subject IS a key, or a card decision such as CSD-110's
"Member {key}"). It is a ratchet: a finding not in it fails, and an entry no longer found fails
until it is deleted, so the list only shrinks.
"""
from __future__ import annotations

import json
import re
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
KOTLIN = "client/shared/src/commonMain/kotlin"
CARDS = "FSD/CSD"
BASELINE = "packaging/raw_ids_baseline.json"

PRODUCER = r"(?:[\w.]*\.)?(?:keyLabel|shortKey|keyBody|truncMid)\("
ID_MEMBER = r"[A-Za-z_]\w*(?:[?!]*\.[A-Za-z_]\w*)*[?!]*\.(?:id|keyId|attestationId|deferralId|communityId|occurrenceKeyId|nodeKeyId|urn)\b(?=\s*[,)])"
RAW = rf"(?:{PRODUCER}|{ID_MEMBER})"
SLOTS = [
    ("Text", re.compile(rf"\bText\(\s*{RAW}")),
    ("title", re.compile(rf"\b(?:title|headline)\s*=\s*{RAW}")),
    ("sentence", re.compile(rf"localizedString\([^\n]*?\"(?:who|name|names|owner)\"\s*(?:,|to)\s*{RAW}")),
]
CARD_BLOCK = re.compile(r"```yaml csd:(states|view)\n(.*?)```", re.S)
CARD_RAW = [
    ("urn", re.compile(r"urn:ietf:")),
    ("hex64", re.compile(r"(?<![0-9a-fA-F])[0-9a-f]{64}(?![0-9a-fA-F])")),
]


def kotlin_findings(root: Path) -> list[str]:
    out = []
    base = root / KOTLIN
    for p in sorted(base.rglob("*.kt")):
        rel = p.relative_to(root).as_posix()
        # Comments out, line breaks kept: a slot's argument is often on the line after `Text(` (the
        # message card's header was `Text(\n    att.id,`), so the slots are matched across lines.
        code = "\n".join(line.split("//", 1)[0] for line in p.read_text(encoding="utf-8").splitlines())
        for name, rx in SLOTS:
            for m in rx.finditer(code):
                # The slot through the end of the line its id is on: the finding names what is drawn.
                end = code.find("\n", m.end())
                out.append(f"{rel}|{name}|{' '.join(code[m.start():end if end >= 0 else None].split())}")
    return out


def card_findings(root: Path) -> list[str]:
    out = []
    for p in sorted((root / CARDS).glob("CSD-*.md")):
        rel = p.relative_to(root).as_posix()
        for m in CARD_BLOCK.finditer(p.read_text(encoding="utf-8")):
            for line in m.group(2).splitlines():
                for name, rx in CARD_RAW:
                    if rx.search(line):
                        out.append(f"{rel}|csd:{m.group(1)} {name}|{' '.join(line.split())}")
    return out


def findings(root: Path) -> list[str]:
    return kotlin_findings(root) + card_findings(root)


def check(root: Path, baseline_path: Path | None = None) -> int:
    bp = baseline_path or root / BASELINE
    base = json.loads(bp.read_text(encoding="utf-8")) if bp.exists() else {"findings": {}}
    known = base.get("findings", {})
    found = findings(root)
    if not found and (root / KOTLIN).exists() and not any((root / KOTLIN).rglob("*.kt")):
        print(f"[FAIL] no Kotlin under {KOTLIN}: the scan read nothing")
        return 1
    new = [f for f in found if f not in known]
    gone = [f for f in known if f not in found]
    for f in new:
        file, slot, code = f.split("|", 2)
        print(f"[FAIL] {file}: a raw id in a primary text slot ({slot}): {code}")
    for f in gone:
        print(f"[FAIL] baseline entry no longer found (delete it from {BASELINE}): {f}")
    if new or gone:
        print(f"no-raw-ids: {len(new)} new, {len(gone)} stale; show a name, 'your <device>' or the stated fallback, "
              "and put the key behind a details or copy affordance (CIRISClient#406)")
        return 1
    print(f"[OK] no raw id in a primary text slot ({len(found)} baselined, {len(known)} in the baseline)")
    return 0


def self_test() -> int:
    plants = {
        "Text(keyLabel(contact.keyId))": "Text",
        "Text(message.attestationId, fontSize = 12.sp)": "Text",
        "title = shortKey(pending.who, head = 12),": "title",
        "headline = att.id.let { message.attestationId },": None,
        "Text(\n                    att.id,\n                    fontSize = 12.sp,": "Text",
        "parts += localizedString(\"mobile.accord_attested_by\", \"who\", ai.ciris.mobile.shared.ceg.keyLabel(it))": "sentence",
        "localizedString(\"mobile.x\", mapOf(\"names\" to pair.others.joinToString { keyLabel(it) }))": None,
        "title = localizedString(\"mobile.contacts_pending_title\", \"who\", room.communityId)": "sentence",
    }
    clean = [
        "Text(personName(contact.keyId))",
        "title = contact.displayName(),",
        "meta = shortKey(contact.keyId, head = 16, tail = 0),",
        "localizedString(\"mobile.accord_attested_by\", \"who\", signer)",
        "Text(names[it.keyId] ?: unnamedPerson())",
    ]
    bad = 0
    with tempfile.TemporaryDirectory() as d:
        root = Path(d)
        kt = root / KOTLIN / "ai" / "X.kt"
        kt.parent.mkdir(parents=True)
        (root / CARDS).mkdir(parents=True)
        (root / "packaging").mkdir()
        (root / BASELINE).write_text(json.dumps({"findings": {}}), encoding="utf-8")
        for plant, slot in plants.items():
            kt.write_text(f"fun f() {{\n    {plant}\n}}\n", encoding="utf-8")
            got = kotlin_findings(root)
            want_red = slot is not None
            if bool(got) != want_red or (want_red and slot not in got[0]):
                print(f"[FAIL] self-test: {plant!r} -> {got}")
                bad += 1
            elif want_red and check(root) == 0:
                print(f"[FAIL] self-test: check() passed a planted {plant!r}")
                bad += 1
        for c in clean:
            kt.write_text(f"fun f() {{\n    {c}\n}}\n", encoding="utf-8")
            if kotlin_findings(root):
                print(f"[FAIL] self-test: clean {c!r} was flagged: {kotlin_findings(root)}")
                bad += 1
        kt.write_text("fun f() {}\n", encoding="utf-8")
        card = root / CARDS / "CSD-999-x.md"
        card.write_text("```yaml csd:states\npopulated: {tag: t, renders: \"Waiting for urn:ietf:params:oauth:ckt:sha-256:abc's key\"}\n```\n", encoding="utf-8")
        if not card_findings(root) or check(root) == 0:
            print("[FAIL] self-test: a urn in a card's csd:states passed")
            bad += 1
        card.write_text("```yaml csd:view\nheader: {renders: \"" + "a" * 64 + "\"}\n```\n", encoding="utf-8")
        if not card_findings(root):
            print("[FAIL] self-test: a 64-hex row hash in a card's csd:view passed")
            bad += 1
        card.write_text("```yaml csd:states\npopulated: {tag: t, renders: \"Waiting for this person's key\"}\n```\n```yaml csd:shows\nexample: \"urn:ietf:x\"\n```\n", encoding="utf-8")
        if card_findings(root):
            print(f"[FAIL] self-test: a clean card was flagged: {card_findings(root)}")
            bad += 1
        # A baseline entry that no longer holds is stale and fails.
        (root / BASELINE).write_text(json.dumps({"findings": {"gone|Text|Text(keyLabel(x))": "was"}}), encoding="utf-8")
        if check(root) == 0:
            print("[FAIL] self-test: a stale baseline entry passed")
            bad += 1
    print("[OK] no-raw-ids self-test: every plant red, every clean twin green" if not bad else f"self-test: {bad} failure(s)")
    return 1 if bad else 0


def main() -> int:
    if "--self-test" in sys.argv:
        return self_test()
    if "--list" in sys.argv:
        for f in findings(ROOT):
            print(f)
        return 0
    if "--write-baseline" in sys.argv:
        # For the first landing only: every current finding, each needing its reason filled by hand.
        bp = ROOT / BASELINE
        old = json.loads(bp.read_text(encoding="utf-8")).get("findings", {}) if bp.exists() else {}
        found = findings(ROOT)
        bp.write_text(json.dumps({"findings": {f: old.get(f, "TODO: why this is not a primary slot, or the issue that fixes it") for f in found}}, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
        print(f"wrote {len(found)} entries to {BASELINE}")
        return 0
    return check(ROOT)


if __name__ == "__main__":
    sys.exit(main())
