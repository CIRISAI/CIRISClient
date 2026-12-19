#!/usr/bin/env python3
"""A translation that still says "node" or "agent" where its English no longer does.

On 2026-12-14 the owner ruled that what a person reads says "this device",
"your devices" and "AI assistant", and the glossaries gained the rows "Person-Facing
Words (2026-12-14)". The 0.6.14 wording pass reworded 700 English strings to
match. It sent each language's 700 keys to the judge in one request, and the
judge passed about half of them still using the language's word for node or
agent: at main aaf544e6 this module finds 10,476 such values in 28 languages
among those 700 keys, and 12,680 among all keys (CIRISClient#527).

This module is the check that does not depend on the judge. A value is flagged
when:
- its English, once placeholders and code are taken out, names neither a node
  nor an agent;
- no exemption below applies;
- the value still contains this language's word for node or agent (WORDS).
The words are the corpus's own: the shipped labels mobile.install_node and
mobile.install_agent, and each glossary's Agent row. The patterns cover the
inflected forms the bundles actually use.

The evaluate lane (localize.py) turns a hit into a terminology finding, so the
key goes to repair whatever the judge said. If a repair model hands the value
back unchanged and says why, the judge decides, and the run records the
dispute. That record is what the precision of this rule is measured from. It
is NOT a CI gate: the client lead decides about one once its precision is
known.

Stdlib only.
"""

from __future__ import annotations

import re
import unicodedata
from typing import Dict, List, Tuple

#: The English names a node or an agent itself: the old word may be right there.
ENGLISH_NAMES = re.compile(r"\b(?:nodes?|agents?)\b", re.I)

#: The English names a device: exemptions are counted (see stale()).
_DEVICE = re.compile(r"\bdevices?\b", re.I)

#: Placeholders, URLs, inline code and identifier-shaped tokens: not words.
#: An identifier is ASCII: a script written without spaces (zh, ja, th) puts
#: a whole clause in one \S* run, and `\S*[_=/]\S*` took the clause with the
#: identifier, old word and all (zh «此智能体……evidence_refs», CIRISClient#560).
_STRIP = re.compile(r"\{[^}]*\}|https?://\S+|`[^`]*`|[A-Za-z0-9.\-]*[_=/][A-Za-z0-9._=/\-]*")

#: Name-like tokens of the English (four or more characters, at least one capital
#: or a #): removed from the value when it copies them.
_COPIED = re.compile(r"\b(?=[\w#-]*[A-Z#])[\w#-]{4,}")

#: lang -> (node pattern, agent pattern), matched case-insensitively on NFC text.
#: \b where the script separates words and inflects at the end; a bare
#: substring where it does not (CJK, Thai, Burmese, Indic, Ethiopic), or where
#: the word sits inside compounds (German "Serverknoten").
WORDS: Dict[str, Tuple[str, str]] = {
    "am": (r"ኖድ|ኖዱ|ኖዶች", r"ወኪል|ወኪሉ|ወኪሎች"),
    "ar": (r"عقد[ةت]", r"وكيل|وكلاء"),
    "bn": (r"নোড", r"এজেন্ট"),
    "de": (r"knoten", r"agent"),
    "es": (r"\bnodos?\b", r"\bagentes?\b"),
    # Word-start: not کارگرها (workers), not تعامل (interaction), and not after a
    # zero-width non-joiner, which joins a compound: سیستم‌عامل is "operating
    # system" (CIRISClient#560). \b alone matches after U+200C.
    "fa": (r"(?<![\w\u200c])گره", r"(?<![\w\u200c])عامل"),
    "fr": (r"\bn(?:œ|oe)uds?\b", r"\bagents?\b"),
    "ha": (r"\bkumburi\w*", r"\bwakili\w*"),
    "hi": (r"नोड", r"एजेंट"),
    "id": (r"\bnode\b", r"\bagen\b"),
    "it": (r"\bnod[oi]\b", r"\bagent[ei]\b"),
    "ja": (r"ノード", r"エージェント"),
    "ko": (r"노드", r"에이전트"),
    "mr": (r"नोड", r"एजंट"),
    "my": (r"\bnodes?\b", r"အေးဂျင့်"),      # Burmese writes "node" in Latin letters
    "pa": (r"ਨੋਡ", r"ਏਜੰਟ"),
    "pt": (r"\bnó\b", r"\bagentes?\b"),      # not "nós": that is also "we"
    "ru": (r"\bузл\w*|\bузел\b", r"\bагент\w*"),
    "sw": (r"\bnodi\b", r"\bwakala\b"),
    # முனை, and the loanword நோடு / நோட் in all its case forms (CIRISClient#560);
    # not நோட்ட-, as in a future நோட்டிஃபிகேஷன் (notification).
    "ta": (r"முனை|நோட(?!்ட)", r"முகவர்|ஏஜென்ட்|ஏஜெண்ட்"),
    "te": (r"నోడ్", r"ఏజెంట్"),
    "th": (r"โหนด", r"เอเจนต์"),
    "tr": (r"\bdüğüm\w*", r"\bajan(?!da)\w*"),  # not "ajanda" (agenda)
    "uk": (r"\bвузл\w*|\bвузол\b", r"\bагент\w*"),
    "ur": (r"نوڈ", r"ایجنٹ"),
    "vi": (r"\bnút\b", r"\btác nhân\b"),
    "yo": (r"nódù", r"aṣojú"),
    "zh": (r"节点", r"智能体"),
}

#: Words that contain the old word but are a different word, taken out first.
NOT_OLD: Dict[str, Tuple[str, ...]] = {
    "ta": ("இணைமுனை",),                      # "peer", the corpus's word for it
    "th": ("ระเบียนการผูกโหนดกับเจ้าของ",),     # the glossary's "owner binding"
    "zh": ("对等节点",),                        # "peer", the corpus's word for it
}

#: (which word, English that makes it legitimate, languages or "*").
EXEMPT: Tuple[Tuple[str, str, str], ...] = (
    # "Canonical" is elliptical for the canonical NODE (TRANSLATION_GUIDE §3).
    ("node", r"\bcanonicals?\b", "*"),
    # NodeCode is the code format's name; the language may spell "node" in it.
    ("node", r"nodecode", "*"),
    # Vietnamese "nút" is also "button".
    ("node", r"\bbuttons?\b", "vi"),
    # Several languages say "proxy" with their word for agent (ar وكيل, sw wakala).
    ("agent", r"\bprox(?:y|ies)\b", "*"),
)


def _norm(text: str) -> str:
    return unicodedata.normalize("NFC", text).lower()


_COMPILED: Dict[str, Tuple["re.Pattern[str]", "re.Pattern[str]"]] = {
    lang: (re.compile(_norm(n)), re.compile(_norm(a))) for lang, (n, a) in WORDS.items()
}


def stale(lang: str, value: object, english: object) -> List[str]:
    """The old words `value` still uses where `english` no longer has them; [] when none."""
    if lang not in _COMPILED or not isinstance(value, str) or not isinstance(english, str):
        return []
    en = _STRIP.sub(" ", english)
    if ENGLISH_NAMES.search(en):
        return []
    # An exemption excuses the whole value, unless the English also says
    # "device": then it excuses as many hits as the English has matches.
    # "This device has no address for this canonical" excuses one node word,
    # and a second is still the old word for "this device" (CIRISClient#560:
    # 7 wording-pass keys said both). Without "device" a translation may name
    # the canonical node again where the English says "it", and that is the
    # ellipsis restored (TRANSLATION_GUIDE §3), not the old word.
    counted = bool(_DEVICE.search(en))
    allow = {"node": 0, "agent": 0}
    for which, pattern, langs in EXEMPT:
        if langs == "*" or lang in langs.split():
            n = len(re.findall(pattern, en, re.I))
            allow[which] += n if counted else (10 ** 6 if n else 0)
    text = _STRIP.sub(" ", value)
    # A token copied verbatim from the English is a name or a reference
    # ("CIRISAgent#1211"), not this language's word for anything.
    for token in sorted(set(_COPIED.findall(english)), key=len, reverse=True):
        text = text.replace(token, " ")
    text = _norm(text)
    for word in NOT_OLD.get(lang, ()):
        text = text.replace(_norm(word), " ")
    node, agent = _COMPILED[lang]
    hits: List[str] = []
    for which, pattern in (("node", node), ("agent", agent)):
        hits += [m.group(0) for m in pattern.finditer(text)][allow[which]:]
    return hits


def finding(lang: str, hits: List[str], renderings: Dict[str, str]) -> dict:
    """The terminology finding the evaluate lane records for a stale value.

    `renderings`: this language's 2026-12-14 rows, English -> rendering, as the
    glossary gives them (AI assistant, this device, device, your devices).
    """
    rows = "; ".join(f'"{e}" -> {t}' for e, t in renderings.items())
    return {
        "category": "terminology", "severity": "major", "span": hits[0], "stale_word": True,
        "note": (f"old word: the value still says {', '.join(dict.fromkeys(hits))}, this language's word for "
                 f"node or agent, but the English names neither. Since 2026-12-14, what a person reads "
                 f"says the glossary's Person-Facing Words: {rows}. Render what the English says now. "
                 f"If the word here renders something else in the English (not a node, not an agent), "
                 f"this finding is wrong: return the value unchanged and say why in refusals."),
        "suggestion": "",
    }
