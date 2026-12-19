#!/usr/bin/env python3
"""A translation that is still its English source: the rule, and the one allowlist.

A value identical to its key's en.json value is either something the language
writes the same way ("CIRIS", "OAuth", "macOS", "{n} GB") or a string nobody
translated. The 0.6.14 wording pass shipped the second kind in all 28 languages.
It put the English of 51 new keys into every bundle as a placeholder. The judge
then graded "Choose a device" under Chinese as a minor locale nit, and minor
findings never reach repair. `packaging/check_english_fragments.py` skipped any
value identical to its English, so nothing else saw them (CIRISClient#527).

THE RULE. A value is untranslated when it equals its English, and that English
still has a word of two or more letters after the following are taken out:
placeholders, URLs, `code`, identifier-shaped tokens, and the terms this
language's glossary keeps in English. The allowlist can excuse it.

THE ALLOWLIST is `localization/english_identical_allow.tsv`, one row per excuse:
`lang` (a language code, or `*` for every language), `key`, `reason`. Two
readers use this module, so there is one list:
- the translate -> evaluate -> repair lane (`localize.py`), where an
  untranslated value is an accuracy/critical finding whatever the judge said;
- `packaging/check_english_fragments.py`, where an untranslated value fails the
  build.
A row that excuses nothing also fails the check, so the list cannot outlive
what it excuses.

Stdlib only, like every check in packaging/.
"""

from __future__ import annotations

import csv
import re
from functools import lru_cache
from pathlib import Path
from typing import Dict, List, Optional, Tuple

HERE = Path(__file__).resolve().parent
ALLOW = HERE / "english_identical_allow.tsv"

#: Placeholders, URLs, inline code and identifier-shaped tokens (anything with
#: `_`, `=` or `/`). The same strip check_english_fragments.py applies.
STRIP = re.compile(r"\{[^}]*\}|https?://\S+|`[^`]*`|\S*[_=/]\S*")
_WORD = re.compile(r"[A-Za-z][A-Za-z']*")

Allow = Dict[Tuple[str, str], str]


def load_allow(path: Path = ALLOW) -> Allow:
    """(lang or '*', key) -> reason. A row with no reason is refused, loudly."""
    if not path.exists():
        return {}
    lines = [l for l in path.read_text(encoding="utf-8").splitlines() if l.strip() and not l.startswith("#")]
    out: Allow = {}
    for row in csv.DictReader(lines, delimiter="\t"):
        lang, key, reason = (row.get("lang") or "").strip(), (row.get("key") or "").strip(), (row.get("reason") or "").strip()
        if not lang or not key:
            raise SystemExit(f"[FAIL] {path.name}: a row has no lang or no key: {row}")
        if not reason:
            raise SystemExit(f"[FAIL] {path.name}: {lang} {key} has no reason")
        if (lang, key) in out:
            raise SystemExit(f"[FAIL] {path.name}: {lang} {key} is listed twice")
        out[(lang, key)] = reason
    return out


@lru_cache(maxsize=64)
def kept_terms(lang: str) -> Tuple[str, ...]:
    """Glossary terms this language keeps in English, longest first."""
    import sys
    sys.path.insert(0, str(HERE))
    import glossary  # localization/glossary.py, stdlib only
    kept = [e for e, t in glossary.terms(lang).items() if e.lower() in t.lower() and _WORD.search(e)]
    return tuple(sorted(kept, key=len, reverse=True))


def words_left(lang: str, english: str, kept: Optional[List[str]] = None) -> List[str]:
    """The words of `english` that a translation into `lang` would have to render."""
    text = STRIP.sub(" ", english)
    for term in (kept if kept is not None else kept_terms(lang)):
        text = re.sub(r"\b" + re.escape(term) + r"\b", " ", text, flags=re.I)
    return [w for w in _WORD.findall(text) if len(w) >= 2]


def excuse(lang: str, key: str, allow: Allow) -> Optional[str]:
    """The allowlist's reason for keeping `key` in English in `lang`, if it has one."""
    return allow.get((lang, key)) or allow.get(("*", key))


def untranslated(lang: str, key: str, value: object, english: object, *,
                 allow: Optional[Allow] = None, kept: Optional[List[str]] = None) -> bool:
    """True when `value` is still the English source and nothing excuses it."""
    if lang == "en" or not isinstance(value, str) or not isinstance(english, str) or value != english:
        return False
    if not words_left(lang, english, kept):
        return False
    return excuse(lang, key, load_allow() if allow is None else allow) is None


def finding(value: str) -> dict:
    """The MQM finding the lane records for an untranslated value. Critical, so it is repaired."""
    return {
        "category": "accuracy", "severity": "critical", "span": value, "untranslated": True,
        "note": ("untranslated: the value is the English source, identical to en.json. Translate it. "
                 "If this language writes it exactly the same way (a name, a code, or a word spelled "
                 "the same), return it unchanged and say so in refusals; a person then decides "
                 "whether it goes on localization/english_identical_allow.tsv."),
        "suggestion": "",
    }
