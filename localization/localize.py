#!/usr/bin/env python3
"""Translate, evaluate and repair CIRIS localization keys — one pipeline, in CI.

    python3 localization/localize.py --check                     # what is missing
    python3 localization/localize.py --lane translate            # missing keys -> 28 locales
    python3 localization/localize.py --lane translate --keys 'mesh_config.*'
    python3 localization/localize.py --lane evaluate --keys 'commons_surface.*'
    python3 localization/localize.py --lane repair   --keys 'nav.*' --lang yo
    python3 localization/localize.py --lane evaluate --only-untranslated   # values still in English
    python3 localization/localize.py --lane evaluate --only-old-words      # values still saying node/agent
    python3 localization/localize.py --self-test                 # the red paths, no call made

THREE LANES, ONE DIRECTION. `--lane` chooses where a run ENTERS; every run then
flows through the rest:

    translate ──► evaluate ──► repair
                  ▲             ▲
                  └─ enter here └─ enter here

A key brought in to be translated is reviewed before it is written, and
repaired if the review found anything. A review that finds nothing makes repair
a no-op — it is not skipped, it has nothing to do. There is no lane that writes
an unreviewed string into a shipped bundle.

WHY A PIPELINE AND NOT AN AGENT FAN-OUT. This replaces the interactive Claude
Code fan-outs (CIRISServer 0.5.185's 87 agents). Same model family, ~100x
cheaper, and — the part that matters more — reproducible: the same keys, the
same glossary, the same anchors, the same gate. `check_localization_sync.py
--strict` decides what merges either way.

The fan-out also failed in a way this design has to answer for. Haiku sub-agents
were the documented recommendation (CIRISAgent LESSONS_LEARNED.md §3) and they
produced word-salad in 5 of 28 locales that STRUCTURAL validation could not
see: the JSON parsed, the keys were all present, the placeholders matched.
Nothing below the semantic layer can catch that, which is why the evaluate lane
exists and why it is not optional.

── The four inputs every request carries ──────────────────────────────────────

1. GLOSSARY — `localization/glossaries/{code}_glossary.md`, 3,689 canonical term
   pairs across 28 languages, plus each language's standing prose rules (use the
   formal እርስዎ; never omit Yoruba's dot-below). Only the terms that occur in the
   batch are sent. Glossary-first is the one practice the retrospectives credit
   unreservedly.
2. TRANSLATION MEMORY — real shipped translations for this language, retrieved
   two ways: the dot-prefix family of each requested key, and lexical overlap
   with its English text. ~3,853 keys x 29 locales already exist; a model asked
   to translate "node" fresh will pick something, and the corpus already
   decided. Adaptive MT with fuzzy matches is the standard construction here
   (Moslem et al., EAMT 2023).
3. THE ENGLISH SOURCE — the chunk's keys, byte-identical across all 28
   language requests, so it sits in one cacheable prefix.
4. THE PLACEHOLDER CONTRACT — stated, then enforced mechanically afterwards.

── Chunks, and no key lost without its name ───────────────────────────────────

No request carries more than CHUNK keys (40), in any lane. A reply that is cut
off, does not parse, or leaves keys out is asked again (in halves; the missing
keys once more), and a key still without an answer is NAMED and fails the run:
"no usable reply" when no string came back, "unreviewed" when no review of it
parsed, "refused" when a model declined or handed back the English, and
"rejected" only when the judge read a candidate and turned it down. Before
CIRISClient#527, one cut-off reply for 655 Japanese keys was reported as 594
rejections, and one 700-key review per language passed half of what still said
"node" or "agent". Two findings no longer depend on the judge:
- A value identical to its English is repaired whatever the judge said, unless
  localization/english_identical_allow.tsv lists it with the reason
  (localization/untranslated.py; check_english_fragments.py reads the same list).
- A value that still says this language's word for "node" or "agent" where its
  English names neither (localization/old_words.py) carries a terminology
  finding, so it goes to repair. A repair model that hands it back unchanged,
  with a reason, leaves the decision to the judge. The report lists every key
  the rule flagged and every dispute with its verdict, because the rule's
  precision is measured from them. It is not a CI gate.
`--self-test` plants each of these and shows the run fails on it.

── Evaluate: MQM, not a vibe ──────────────────────────────────────────────────

The review lane asks for error SPANS with a category and a severity, following
MQM as GEMBA-MQM applies it to LLM judging: reference-free, span-level,
`{accuracy, fluency, terminology, style, locale}` x `{critical, major, minor}`,
scored by severity weight. A number with no error list behind it is a number
nobody can act on, so the lane emits the errors and derives the score.

The judge is a DIFFERENT MODEL FAMILY from the drafter, on purpose. A judge
that shares the drafter's weights shares its blind spots and prefers its own
output; independence is the whole value of the second pass.

── No rejections, and what that costs ─────────────────────────────────────────

Low-resource languages are where this gets decided. Yoruba, Hausa and Amharic
are Tier 0 in CIRIS's own priority order — ranked by INVERSE model support,
because Meta-Goal M-1 makes need the criterion rather than market size — and
they are exactly where a model is most likely to say it cannot help.

A refusal is therefore made EXPRESSIBLE so it can be detected (the model is
asked to return `null` and a reason rather than inventing something), and then
it is never accepted as an answer. The key escalates to the next rung of the
ladder — one key, not the batch — and the ladder's last rung is a different
model family from the first. If every rung refuses, the run FAILS LOUDLY. It
does not fall back to English: shipping English to a Yoruba speaker under a
Yoruba locale is the silent demotion this whole apparatus exists to prevent.

Escalation is per key and per language, so the cost of the hard cases is paid
on the hard cases.

── What this pipeline does NOT claim ──────────────────────────────────────────

CIRISAgent's `localization/CLAUDE.md` is blunt about the line, and this tool
holds it. GUARANTEED: terminology consistency, structural completeness,
functional correctness, meaning preservation, placeholder integrity. NOT
guaranteed: native fluency, dialect coverage, cultural adaptation of metaphor,
legal review. Everything this pipeline writes is `status: draft` /
`review_status: machine_reviewed`, and no output of it may be marketed as
native quality.

The label was `needs_native_review`, which named an action nobody was going to
take: there is no native-reviewer pipeline and no queue behind that string. A
pending that can never clear is a worse claim than a stated limit, and it also
hides the real one — these are machine translations, MQM-reviewed by a model of
a different family from the one that wrote them, and that is the whole of it.
Say so plainly rather than implying a human is coming.

── Cost design, in the order that actually saves money ────────────────────────

1. DIFF-DRIVEN by default — a run with nothing missing makes zero API calls,
   which is also the workflow's loop guard.
2. SHARED CACHEABLE PREFIX — system + a chunk's English source are
   byte-identical across the 28 language requests.
3. RELEVANT glossary and anchors only — not 3,689 pairs.
4. ESCALATION IS SPARING — the expensive rungs see only what the cheap rung
   refused or the judge rejected.
5. BATCH MODE — the translate lane's first rung at 50% off, for backfills
   nobody is waiting on. Review and repair calls are never batched, and the
   spend report counts them at full price; it also prints what the provider
   says it billed, when it says.

Providers: `OPENROUTER_API_KEY` drives the OpenRouter path (the ladder's model
ids are OpenRouter slugs; `:batch` halves them). `ANTHROPIC_API_KEY` drives the
Anthropic SDK path, which adds real prompt caching and the Batches API but can
only reach Anthropic rungs. `LOCALIZE_PROVIDER=anthropic|openrouter` forces one.
"""

from __future__ import annotations

import argparse
import fnmatch
import json
import os
import re
import sys
import threading
import time
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Callable, Dict, List, Optional, Sequence, Tuple

REPO_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(REPO_ROOT / "client" / "tools"))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import check_localization_sync as guard  # noqa: E402  the gate's own semantics
import glossary as gloss  # noqa: E402
import untranslated as same  # noqa: E402  a value still identical to its English, and the one allowlist
import old_words  # noqa: E402  a value that still says node or agent where its English no longer does

CANONICAL = REPO_ROOT / guard.CANONICAL_BUNDLE

# ─────────────────────────────────────────────────────────────────────────────
# Chunks: no request carries more than CHUNK keys
# ─────────────────────────────────────────────────────────────────────────────

#: Keys per request, in every lane. The 0.6.14 wording pass sent each language's
#: whole selection, 700 keys, as ONE review request and ONE repair request, and
#: three things went wrong (CIRISClient#527):
#: - The judge passed about half the strings that still said "node" or "agent".
#:   They were written back unchanged and counted as done: 10,220 values in 28
#:   languages.
#: - Japanese's first repair rung returned 64 of 655 keys.
#: - Its last rung's reply was cut off at character 56,357. 594 keys were then
#:   reported "rejected by every rung" when no rung had produced a string for them.
#: A request small enough to be read whole and answered whole is the fix.
#: LOCALIZE_CHUNK overrides it.
CHUNK = max(1, int(os.environ.get("LOCALIZE_CHUNK") or "40"))

#: Chunks of one language in flight at once. The requests are independent, and
#: the lane's job has 120 minutes for every language it was given.
PARALLEL = max(1, int(os.environ.get("LOCALIZE_PARALLEL") or "4"))

#: Seconds to wait before asking again after a call that FAILED (an HTTP error,
#: a timeout), as against one that came back cut off or unparseable.
RETRY_PAUSE = 20


def chunked(keys: Sequence[str], size: int = 0) -> List[List[str]]:
    """`keys` in order, at most `size` (default CHUNK) to a list."""
    size = size or CHUNK
    keys = list(keys)
    return [keys[i:i + size] for i in range(0, len(keys), size)]


def _each(fn: Callable, items: Sequence) -> List:
    """fn(item) for every item, PARALLEL at a time, results in the items' order."""
    if len(items) <= 1 or PARALLEL <= 1:
        return [fn(i) for i in items]
    pool = ThreadPoolExecutor(max_workers=PARALLEL)
    try:
        futures = [pool.submit(fn, i) for i in items]
        return [f.result() for f in futures]
    finally:
        # On a failure (OutOfCredit), nothing queued is started; what is already
        # in flight finishes, and its next call meets the same refusal.
        pool.shutdown(wait=True, cancel_futures=True)


def _names(keys: Sequence[str], n: int = 4) -> str:
    """The first few keys a failed reply covered, for the log line that says so."""
    keys = list(keys)
    return ", ".join(keys[:n]) + (f" … (+{len(keys) - n})" if len(keys) > n else "")


# ─────────────────────────────────────────────────────────────────────────────
# Provider and the model ladder
# ─────────────────────────────────────────────────────────────────────────────

def _provider() -> str:
    forced = os.environ.get("LOCALIZE_PROVIDER")
    if forced:
        return forced
    if os.environ.get("OPENROUTER_API_KEY"):
        return "openrouter"
    if os.environ.get("ANTHROPIC_API_KEY"):
        return "anthropic"
    return "openrouter"  # fails loudly at call time with the API's own message


PROVIDER = _provider()

# THE LADDER. Rung 0 drafts everything; rungs 1+ are reached only by a key that
# was refused or rejected. The last rung is deliberately a different family from
# the first: if Anthropic's best cannot render a string in Yoruba, asking
# Anthropic's best again is not an escalation, it is a retry.
_LADDERS = {
    "openrouter": (
        "anthropic/claude-sonnet-5",   # draft — strongest on tone and register
        "google/gemini-3.7-flash",     # first repair — a different family, and the
                                       # measured best on low-resource languages
        "anthropic/claude-opus-5",     # last word — the hard keys
    ),
    "anthropic": ("claude-sonnet-5", "claude-opus-5"),
}
LADDER: Tuple[str, ...] = tuple(
    m.strip() for m in os.environ["LOCALIZE_LADDER"].split(",") if m.strip()
) if os.environ.get("LOCALIZE_LADDER") else _LADDERS[PROVIDER]

# The judge. Different family from the drafter — see the module docstring.
#
# The Anthropic SDK path CANNOT satisfy that: it reaches only Anthropic models,
# so its drafter and its judge are the same family and the second pass stops
# being independent. That is not a smaller version of the design, it is the
# design's one load-bearing property removed, so the provider says so out loud
# rather than quietly reviewing itself. Set LOCALIZE_REVIEW_MODEL to accept it
# deliberately (a same-family judge still catches plenty; it just cannot be
# claimed as independent), or use OpenRouter, which reaches every rung.
_DEFAULT_REVIEWER = {"openrouter": "openai/gpt-5.1"}


def _review_model() -> str:
    forced = os.environ.get("LOCALIZE_REVIEW_MODEL")
    if forced:
        return forced
    model = _DEFAULT_REVIEWER.get(PROVIDER)
    if model:
        return model
    raise SystemExit(
        f"[refuse] LOCALIZE_PROVIDER={PROVIDER} reaches only one model family, so "
        f"the drafter and the reviewer would be relatives and the review lane "
        f"would be checking its own homework. Use OPENROUTER_API_KEY (the ladder "
        f"and an independent judge), or set LOCALIZE_REVIEW_MODEL explicitly to "
        f"accept a same-family review — which is worth having, but must not be "
        f"described as independent."
    )


#: Resolved once at the start of a run rather than at import, so `--check` and
#: `--glossary-report` still work on a provider that cannot supply a judge.
REVIEW_MODEL = ""

# $/MTok (input, output) for the cost REPORT only; billing is whatever the API
# bills. From OpenRouter's model list. Update when a rung moves.
PRICE = {
    "anthropic/claude-sonnet-5": (2.00, 10.00),
    "anthropic/claude-opus-5": (5.00, 25.00),
    "anthropic/claude-haiku-4.5": (1.00, 5.00),
    "openai/gpt-5.1": (1.25, 10.00),
    "openai/gpt-5-pro": (15.00, 120.00),
    "google/gemini-3.7-flash": (0.75, 3.75),
    "google/gemini-3.1-pro-preview": (2.00, 12.00),
    "openai/gpt-5.4": (2.50, 15.00),
    "x-ai/grok-4.6": (2.00, 6.00),
    "claude-sonnet-5": (2.00, 10.00),
    "claude-opus-5": (5.00, 25.00),
}

# ─────────────────────────────────────────────────────────────────────────────
# MQM
# ─────────────────────────────────────────────────────────────────────────────

# Severity weights. MQM scores by weighted error count, and the weights are what
# make "12 minor nits" and "one sentence that says the opposite" different
# numbers rather than the same one.
SEVERITY_PENALTY = {"critical": 10, "major": 5, "minor": 1}

# What sends a key to the repair lane. Critical and major are obvious. A
# TERMINOLOGY error joins them at any severity because it is the one category
# the glossary makes objective: the canonical term is written down, so
# "disagrees with the glossary" is a fact, not a judgement, and letting it ship
# is how the terminology consistency this pipeline DOES guarantee stops being
# true.
def needs_repair(errors: Sequence[dict]) -> bool:
    return any(
        e.get("severity") in ("critical", "major") or e.get("category") == "terminology"
        for e in errors
    )


def mqm_score(errors: Sequence[dict]) -> int:
    """100 minus the severity-weighted penalty, floored at 0."""
    penalty = sum(SEVERITY_PENALTY.get(e.get("severity", "minor"), 1) for e in errors)
    return max(0, 100 - penalty)


# ─────────────────────────────────────────────────────────────────────────────
# Prompts
# ─────────────────────────────────────────────────────────────────────────────

#: The one source for the lessons three production runs taught. Parsed from the
#: guide rather than restated here — a rule that lives in two places drifts, and
#: the copy that drifts is the one the models are reading.
TRANSLATION_GUIDE = Path(__file__).resolve().parent / "TRANSLATION_GUIDE.md"
_GUIDE_SECTION = "## 3. The failure modes that actually occur"


def _guide_rules() -> str:
    """The guide's §3 bullets, as prompt text.

    Fails loudly rather than returning "". A prompt that quietly lost its rules
    still produces confident output, and nothing downstream can tell the
    difference — which is the same shape as a gate that cannot fail.
    """
    try:
        text = TRANSLATION_GUIDE.read_text(encoding="utf-8")
    except OSError as e:
        raise SystemExit(f"[refuse] cannot read {TRANSLATION_GUIDE}: {e}. Its §3 is "
                         f"what every agent is told about the failure modes seen in "
                         f"production; running without it silently drops them.")
    start = text.find(_GUIDE_SECTION)
    if start < 0:
        raise SystemExit(f"[refuse] {TRANSLATION_GUIDE.name} has no section "
                         f"{_GUIDE_SECTION!r} — the prompts are built from it.")
    end = text.find("\n## ", start + len(_GUIDE_SECTION))
    body = text[start:end if end > 0 else len(text)]
    rules = re.findall(r"^- (\*\*.+?)(?=\n- |\n\n|\Z)", body, re.M | re.S)
    if not rules:
        raise SystemExit(f"[refuse] {_GUIDE_SECTION!r} parsed to zero rules. The "
                         f"section is the prompts' only source; an empty parse is a "
                         f"silently weaker pipeline, not an empty section.")
    clean = [" ".join(r.split()) for r in rules]
    return "\n".join(f"- {r}" for r in clean)


GUIDE_RULES = _guide_rules()

_PLACEHOLDER_RULE = """- Preserve every placeholder EXACTLY as it appears in the English source:
  {named}, ${expr}, %s, %1$s. Never translate, rename, drop or add one. Its
  POSITION follows the target language's grammar, and its English position is
  never a finding; only two or more unnumbered %s or %d keep their order
  relative to each other, because they fill in English order.
- Product terms stay untranslated: CIRIS, ciris-server, key_id, USB, and version
  numbers like 0.5.188."""

SYSTEM_TRANSLATE = f"""You translate UI strings for CIRIS, a decentralized mesh \
client shipped in 29 languages. You will receive English source strings and \
must return translations for ONE target language.

Rules, all of them hard:
- Return ONLY a JSON object. No markdown fences, no commentary.
- The object has two members: "translations" (key -> translated string) and
  "refusals" (key -> one-sentence reason). Every requested key appears in
  exactly one of them.
{_PLACEHOLDER_RULE}
- The CANONICAL TERMINOLOGY block is decided, not advisory. Use those renderings
  exactly, including diacritics and tone marks.
- The ANCHOR TRANSLATIONS are real shipped strings in this language from this
  same product. Match their register, formality and terminology. If the anchors
  are formal, you are formal.
- These are UI strings: concise, natural, idiomatic. A button label stays a
  button label.
- USE "refusals" ONLY IF YOU GENUINELY CANNOT PRODUCE A FAITHFUL TRANSLATION.
  It exists so that "I cannot do this" is sayable instead of being disguised as
  a bad translation, and a refusal is ROUTED TO A STRONGER MODEL rather than
  shipped. Never return English text as a translation, never transliterate the
  English, and never invent a plausible-looking string you do not stand behind —
  those are worse than a refusal, because nothing downstream can see them.

WHAT WENT WRONG BEFORE. Every one of these was a real finding on a real run of
this pipeline, in some language, and each cost a release:
""" + GUIDE_RULES

SYSTEM_REVIEW = f"""You are an independent translation quality reviewer for \
CIRIS, a decentralized mesh client shipped in 29 languages. You did not write \
these translations.

Annotate each one with MQM error spans. Categories: accuracy (mistranslation,
omission, addition), fluency (grammar, spelling, unnatural phrasing, and
NON-WORDS OR WORD-SALAD), terminology (disagrees with the canonical glossary
supplied), style (register or formality wrong for a UI), locale (script,
numerals, punctuation, direction wrong for this language).
Severities: critical (the reader is misled, or the string is unusable),
major (clearly wrong but the intent survives), minor (a nit).

Return ONLY a JSON object mapping each key to a list of error objects:
  {{"nav.home": [{{"category":"terminology","severity":"major",
                  "span":"<the offending text>","note":"<what is wrong>",
                  "suggestion":"<what it should be>"}}],
    "nav.back": []}}
An empty list means no error found. Every key you were given must appear.

Judge hard and specifically:
{_PLACEHOLDER_RULE}
- A string that is fluent but says something the English does not is ACCURACY
  critical, not style.
- A string containing invented or garbled words in the target language is
  FLUENCY critical. This is the failure a structural check cannot see and the
  one you are most needed for.
- A term that disagrees with the CANONICAL TERMINOLOGY block is TERMINOLOGY,
  even if the alternative is a fine word in isolation. A terminology finding
  QUOTES the row it relies on, as "English -> target" from that block; a
  finding that cites a row the block does not have is void.
- Do NOT invent errors to look thorough. An empty list is the correct and
  expected answer for a good translation.
- Agreement with the CANONICAL TERMINOLOGY block is NOT a finding. Report
  terminology only where the translation DISAGREES with it. A note that says
  the term was used correctly must not appear as an error.
- Echoing the glossary's TABLE CASE is not a finding. The tables are written
  in title case as a formatting convention; a term used mid-sentence takes the
  target language's own casing. Do not report a term merely for differing in
  case from its glossary row.
  BUT the target language's own casing rules are normative and DO produce
  findings where a glossary states them — German capitalizes all nouns
  (de_glossary.md "Capitalization"), and a lowercase noun there is an
  orthographic error, not a style preference.

LOOK FOR THESE SPECIFICALLY. Each is a defect this pipeline has actually shipped
past a structural gate, in some language, on some run:
""" + GUIDE_RULES

SYSTEM_REPAIR = f"""You are correcting CIRIS UI translations that a reviewer \
rejected. You will receive the English source, the current translation, and the \
reviewer's MQM findings for each key.

Rules:
- Return ONLY a JSON object with "translations" (key -> corrected string) and
  "refusals" (key -> reason), exactly as the translation lane uses.
- FIX WHAT WAS FOUND. Do not rewrite what was not flagged: a repair that
  restyles a clean sentence is a new risk taken for no reason.
- If you judge a finding to be WRONG, return the current translation unchanged
  rather than damaging it to satisfy a bad review, and say so in "refusals".
{_PLACEHOLDER_RULE}
- The CANONICAL TERMINOLOGY block wins every terminology dispute. A finding
  that cites a row the block does not have is void: return the translation
  unchanged and say so in "refusals".

THE DEFECTS YOU ARE MOST LIKELY CORRECTING. Each has been a real finding here:
""" + GUIDE_RULES


# ─────────────────────────────────────────────────────────────────────────────
# Bundles, selection, translation memory
# ─────────────────────────────────────────────────────────────────────────────

def load(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def current_values(lang: str) -> dict:
    """The language's shipped values, flat. One function so the self-test can stand in for the bundle."""
    return guard.flat_values(load(CANONICAL / f"{lang}.json"))


def target_languages() -> List[str]:
    return [l for l in guard.manifest_languages(CANONICAL) if l != "en"]


def missing_by_language() -> Tuple[dict, Dict[str, List[str]]]:
    """en flat map, and per-language keys missing or empty."""
    en_flat = guard.flat_values(load(CANONICAL / "en.json"))
    out: Dict[str, List[str]] = {}
    for lang in target_languages():
        lang_flat = guard.flat_values(load(CANONICAL / f"{lang}.json"))
        need = [k for k in en_flat if k not in lang_flat or not str(lang_flat[k]).strip()]
        if need:
            out[lang] = sorted(need)
    return en_flat, out


def untranslated_by_language(en_flat: dict, langs: Sequence[str], keys: Sequence[str]
                             ) -> Dict[str, List[str]]:
    """Per language, the `keys` whose value is still its English and nothing excuses
    (localization/untranslated.py): what check_english_fragments.py fails on."""
    allow = same.load_allow()
    out: Dict[str, List[str]] = {}
    for lang in langs:
        lang_flat = guard.flat_values(load(CANONICAL / f"{lang}.json"))
        hit = [k for k in keys if not k.startswith("prompts.")
               and same.untranslated(lang, k, lang_flat.get(k), en_flat.get(k), allow=allow)]
        if hit:
            out[lang] = hit
    return out


def old_words_by_language(en_flat: dict, langs: Sequence[str], keys: Sequence[str],
                          values: Optional[Dict[str, dict]] = None) -> Dict[str, List[str]]:
    """Per language, the `keys` whose value still says this language's word for
    node or agent where the English names neither (localization/old_words.py).

    The wording pass of CIRISClient#527 selected the 700 keys whose English it
    reworded; this selects by the rule instead, so it reaches the values whose
    English changed at another time or never named a node (#560). `values`
    (lang -> flat bundle) is for the self-test; by default the bundles are read."""
    out: Dict[str, List[str]] = {}
    for lang in langs:
        lang_flat = (values or {}).get(lang)
        if lang_flat is None:
            lang_flat = guard.flat_values(load(CANONICAL / f"{lang}.json"))
        hit = [k for k in keys if not k.startswith("prompts.")
               and old_words.stale(lang, lang_flat.get(k), en_flat.get(k))]
        if hit:
            out[lang] = hit
    return out


def select(patterns: Sequence[str], langs: Sequence[str], *, only_missing: bool,
           only_untranslated: bool = False, only_old_words: bool = False
           ) -> Tuple[dict, Dict[str, List[str]]]:
    """Resolve --keys/--lang into {lang: [keys]}.

    `--keys` is fnmatch over FLAT dotted keys, repeatable, so
    `--keys 'mesh_config.*' --keys 'nav.home'` is one selection. With no
    `--keys` the selection is whatever is missing, which is the diff-driven
    default that keeps a no-op run free.

    `only_untranslated` narrows it to values still identical to their English
    (untranslated_by_language), and is a selection on its own: without `--keys`
    it is every such value, which is bounded by what the check fails on.

    `only_old_words` is the same shape for localization/old_words.py: values
    that still say node or agent where their English names neither. The two
    narrowings are different questions and are not combined.
    """
    en_flat, missing = missing_by_language()
    wanted_langs = list(langs) or target_languages()
    unknown = sorted(set(wanted_langs) - set(target_languages()))
    if unknown:
        raise SystemExit(f"[refuse] not languages this bundle ships: {', '.join(unknown)}")

    if only_untranslated and only_old_words:
        raise SystemExit("[refuse] --only-untranslated and --only-old-words are two "
                         "selections; run them one at a time")
    if only_untranslated or only_old_words:
        keys = sorted(k for k in en_flat if not patterns or any(fnmatch.fnmatch(k, p) for p in patterns))
        pick = untranslated_by_language if only_untranslated else old_words_by_language
        return en_flat, pick(en_flat, wanted_langs, keys)

    if not patterns:
        if not only_missing:
            raise SystemExit(
                "[refuse] the evaluate and repair lanes need a selection: pass "
                "--keys (and optionally --lang). Without one the only defensible "
                "default is 'every key in every language', which is 107,884 "
                "comparisons and a bill nobody asked for — and the other "
                "candidate default, 'whatever is missing', is exactly the set "
                "with nothing to review yet."
            )
        return en_flat, {l: k for l, k in missing.items() if l in wanted_langs}

    keys = sorted(k for k in en_flat if any(fnmatch.fnmatch(k, p) for p in patterns))
    if not keys:
        raise SystemExit(f"[refuse] no en.json key matches {list(patterns)} — "
                         f"a selection that matches nothing is a typo, not an empty run")
    out: Dict[str, List[str]] = {}
    for lang in wanted_langs:
        chosen = keys if not only_missing else [k for k in keys if k in missing.get(lang, ())]
        if chosen:
            out[lang] = chosen
    return en_flat, out


_TOKEN = re.compile(r"[A-Za-z][A-Za-z0-9']+")

# An anchor is an EXEMPLAR, not a document. `prompts.language_guidance` is a
# real key in these bundles and Yoruba's value is 31,297 characters — a
# per-language DMA primer. Lexical overlap loves it: it contains most words, so
# it out-scores every genuinely similar UI string and lands in the prompt, where
# it costs ~8k tokens per request and teaches the model nothing about how a
# button label should read. Anchors are capped, and the score below is
# normalised so length cannot buy relevance.
MAX_ANCHOR_CHARS = 240
MAX_ANCHOR_BLOCK_CHARS = 6000


def anchors_for(lang: str, needed: Sequence[str], en_flat: dict, *, limit: int = 30,
                exclude: Sequence[str] = ()) -> List[Tuple[str, str, str]]:
    """(key, english, shipped translation) — the translation memory for a batch.

    Two retrieval routes, because they find different things. The dot-prefix
    FAMILY gives sibling strings from the same screen, which fixes register. The
    lexical OVERLAP gives strings that share vocabulary with what is being
    translated, which fixes terminology — and it is the one that matters for a
    key whose family is empty because the whole family is new.

    `exclude` is the rest of this language's selection. A request carries one
    chunk, and the other chunks are the strings this run was asked to rework:
    they still say what is being changed ("node" where the English now says
    "device"), so as anchors they would teach the old word. A value that is
    still its English teaches nothing about the language, so it is skipped too.
    """
    lang_flat = guard.flat_values(load(CANONICAL / f"{lang}.json"))
    picked: List[Tuple[str, str, str]] = []
    seen: set = set()
    skip = set(needed) | set(exclude)
    allow = same.load_allow()

    def take(key: str) -> bool:
        if key in seen or key in skip:
            return False
        if key not in lang_flat or key not in en_flat:
            return False
        english, shipped = str(en_flat[key]), str(lang_flat[key])
        if not shipped.strip():
            return False
        if len(english) > MAX_ANCHOR_CHARS or len(shipped) > MAX_ANCHOR_CHARS:
            return False  # a document, not an exemplar — see MAX_ANCHOR_CHARS
        if same.untranslated(lang, key, shipped, english, allow=allow):
            return False  # English under this language: not an exemplar of it
        picked.append((key, english, shipped))
        seen.add(key)
        return True

    for family in sorted({k.rsplit(".", 1)[0] for k in needed}):
        taken = 0
        for k in sorted(en_flat):
            if taken >= 3:
                break
            if k.rsplit(".", 1)[0] == family and take(k):
                taken += 1

    want = {w.lower() for k in needed for w in _TOKEN.findall(str(en_flat.get(k, "")))}
    want -= {"the", "a", "an", "and", "or", "to", "of", "is", "in", "for", "this", "that"}
    if want:
        scored = []
        for k, text in en_flat.items():
            if k in seen or k in needed or len(str(text)) > MAX_ANCHOR_CHARS:
                continue
            toks = {w.lower() for w in _TOKEN.findall(str(text))}
            if not toks:
                continue
            hit = len(want & toks)
            if hit:
                # Jaccard-ish, not raw overlap: a long string contains more
                # words and would otherwise win every comparison by being long.
                scored.append((hit / len(toks | want), hit, k))
        for _, _, k in sorted(scored, key=lambda s: (-s[0], -s[1], s[2])):
            if len(picked) >= limit:
                break
            take(k)

    # Second cap, on the payload rather than the count: 30 short labels and 30
    # paragraphs are the same number and very different prompts.
    out, budget = [], MAX_ANCHOR_BLOCK_CHARS
    for key, english, shipped in picked[:limit]:
        cost = len(key) + len(english) + len(shipped) + 16
        if cost > budget:
            break
        out.append((key, english, shipped))
        budget -= cost
    return out


def source_block(keys: Sequence[str], en_flat: dict) -> str:
    """The English payload — IDENTICAL across languages, so it caches."""
    return json.dumps({k: en_flat[k] for k in sorted(keys)},
                      indent=1, ensure_ascii=False, sort_keys=True)


def language_name(lang: str) -> str:
    return load(CANONICAL / f"{lang}.json").get("_meta", {}).get("language_name", lang)


def context_block(lang: str, needed: Sequence[str], en_flat: dict,
                  exclude: Sequence[str] = ()) -> str:
    """Glossary + anchors — everything that makes this CIRIS's language.

    `exclude`: keys never to use as anchors, the language's whole selection
    (see anchors_for)."""
    texts = [str(en_flat[k]) for k in needed if k in en_flat]
    parts = [gloss.block(lang, texts)]
    anchors = anchors_for(lang, needed, en_flat, exclude=exclude)
    if anchors:
        parts.append(
            "\nANCHOR TRANSLATIONS (real shipped strings in this language — match "
            "their register and terminology):\n"
            + "\n".join(f'  {k}: "{e}"  ->  "{t}"' for k, e, t in anchors)
        )
    return "\n".join(p for p in parts if p.strip())


# ─────────────────────────────────────────────────────────────────────────────
# Model calls
# ─────────────────────────────────────────────────────────────────────────────

class Reply:
    def __init__(self, text: str, input_tokens: int, output_tokens: int,
                 cache_read: int = 0, finish: Optional[str] = None,
                 cost: Optional[float] = None) -> None:
        self.text = text
        self.input_tokens = input_tokens
        self.output_tokens = output_tokens
        self.cache_read = cache_read
        self.finish = finish  # why the model stopped: "length" / "max_tokens" = cut off
        self.cost = cost      # dollars, when the provider bills it in the reply


#: The finish reasons that mean the reply was cut off at the output limit.
CUT_OFF = {"length", "max_tokens"}


def _anthropic_call(model: str, system: str, messages: List[dict]) -> Reply:
    import anthropic

    msg = anthropic.Anthropic().messages.create(
        model=model, max_tokens=16000, system=system, messages=messages)
    return Reply(next(b.text for b in msg.content if b.type == "text"),
                 msg.usage.input_tokens, msg.usage.output_tokens,
                 msg.usage.cache_read_input_tokens or 0, finish=msg.stop_reason)


#: Per-model output caps for the OpenRouter path (see the body below).
#: OpenRouter pre-authorizes max_tokens x output price on every call, against the
#: account balance or the key's credit limit, and answers 402 when that hold does
#: not fit: at the default 64000 Opus held $1.60 a call and was refused on every
#: call of #527's batch 1 while the cheaper rungs went through. A request carries
#: at most CHUNK (40) keys. In #527 the one single-call Opus figure was 13,876
#: output tokens (ja), and the busiest run averaged 13.1k a call (65,509 over 5),
#: so 24000 leaves headroom. A reply cut off at the cap is asked again in halves
#: by _ask, so the cap costs a retry, never a key.
MAX_OUTPUT_TOKENS = {"openai/gpt-5-pro": 32000, "anthropic/claude-opus-5": 24000}


class OutOfCredit(RuntimeError):
    """The provider refused a call because the key or the account cannot cover
    it: a 402 whose body names a credit or key limit. Asking again, or in
    halves, cannot help (a half asks for the same max_tokens), so the run stops
    at once. Batch 2 of #527 sent 270 such calls, all refused, before it ended."""


#: Set by the first OutOfCredit of a run. A worker thread takes the next queued
#: chunk as soon as it is free, so cancelling the queue comes too late; every
#: call checks this instead, and none is sent after the first refusal.
_OUT_OF_CREDIT = threading.Event()


def _http_error(e: Exception, key: str) -> RuntimeError:
    """An HTTP error with the provider's explanation, and nothing else from it.

    Only the error's message and code are kept: OpenRouter's 402 says how many
    tokens the key can afford, which tells a low limit from a high hold. Its
    body also carries a dashboard link naming the key, and the run log is
    readable by anyone who can read the repository, so a sentence holding a
    link, any long hex run and the key itself are dropped. A body that is not
    the provider's JSON error is not logged at all."""
    code = getattr(e, "code", "?")
    head = f"HTTP Error {code}: {getattr(e, 'reason', '')}"
    try:
        body = json.loads(e.read().decode("utf-8", errors="replace"))  # type: ignore[attr-defined]
        err = body.get("error") if isinstance(body, dict) else None
        message = str(err.get("message", "")) if isinstance(err, dict) else ""
        meta = err.get("metadata") if isinstance(err, dict) else None
        where = " ".join(str(meta.get(f, "")) for f in ("limit_source", "scope")) \
            if isinstance(meta, dict) else ""
        err_code = err.get("code", code) if isinstance(err, dict) else code
    except Exception:  # noqa: BLE001 — the error is the point, not its body
        message, where, err_code = "", "", code
    said = [x for x in re.split(r"(?<=[.!?])\s+", " ".join(message.split()))
            if x and "://" not in x and "www." not in x]
    message = re.sub(r"\b[0-9a-fA-F]{16,}\b", "[id]", " ".join(said))
    if key:
        message = message.replace(key, "[key]")
    text = head + (f" — {message[:300]} (code {err_code})" if message else "")
    limited = code == 402 and re.search(r"credit|limit", f"{message} {where}", re.I)
    return (OutOfCredit if limited else RuntimeError)(text)


def _openrouter_call(model: str, system: str, messages: List[dict]) -> Reply:
    """Same request over OpenRouter. Content blocks are flattened — the
    cache_control lever does not survive this path, which is priced in: it buys
    access to every rung of the ladder, including a family Anthropic's SDK
    cannot reach, and the `:batch` slugs still halve it."""
    import urllib.error
    import urllib.request

    flat = "\n\n".join(part["text"] for m in messages for part in m["content"])
    body = json.dumps({
        "model": model,
        # Reasoning models count their thinking against max_tokens. At 16000 a
        # 35-key repair payload came back with content null (Opus) or with
        # reasoning-only text (gpt-5-pro), so every rung "produced nothing
        # usable" and the whole batch was held at full cost. OpenRouter also
        # pre-authorizes max_tokens x output price before the call, so the
        # most expensive rung is capped lower or it 402s on a low balance.
        "max_tokens": MAX_OUTPUT_TOKENS.get(model, 64000),
        "messages": [{"role": "system", "content": system},
                     {"role": "user", "content": flat}],
        # The billed cost of this call, in the reply, so a run reports what it
        # cost and not only an estimate from PRICE (CIRISClient#527).
        "usage": {"include": True},
    }).encode()
    key = os.environ['OPENROUTER_API_KEY']
    req = urllib.request.Request(
        "https://openrouter.ai/api/v1/chat/completions", data=body,
        headers={"Authorization": f"Bearer {key}",
                 "Content-Type": "application/json",
                 "X-Title": "CIRISClient localization"})
    try:
        with urllib.request.urlopen(req, timeout=900) as resp:
            data = json.loads(resp.read())
    except urllib.error.HTTPError as e:
        raise _http_error(e, key) from None
    if "error" in data:
        raise RuntimeError(f"openrouter: {data['error']}")
    usage = data.get("usage") or {}
    choice = data["choices"][0]
    cost = usage.get("cost")
    return Reply(choice["message"]["content"],
                 usage.get("prompt_tokens", 0), usage.get("completion_tokens", 0),
                 finish=choice.get("finish_reason"),
                 cost=float(cost) if isinstance(cost, (int, float)) else None)


def _key_status() -> Optional[dict]:
    """OpenRouter's GET /api/v1/key: what this key may still spend. Its `data`
    member, or None when it cannot be read."""
    import urllib.request

    req = urllib.request.Request(
        "https://openrouter.ai/api/v1/key",
        headers={"Authorization": f"Bearer {os.environ['OPENROUTER_API_KEY']}"})
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            data = json.loads(resp.read()).get("data")
    except Exception:  # noqa: BLE001 — reported by the caller, without the body
        return None
    return data if isinstance(data, dict) else None


def _dollars(v: object) -> Optional[float]:
    return float(v) if isinstance(v, (int, float)) and not isinstance(v, bool) else None


def key_preflight(max_spend: Optional[float]) -> Optional[str]:
    """Before the first call: print the key's limit and what remains of it, and
    return why the run must not start, or None.

    Batch 2 of #527 met a key's weekly limit and sent 270 refused calls before
    the run could tell why. A run whose --max-spend is more than the key has
    left would stop partway, so it does not start. Only `limit` and
    `limit_remaining` are printed: the reply also names the key, and the run
    log is readable by anyone who can read the repository. A key with no limit
    reports null for both. A reply that cannot be read is said, and the run
    goes on: a 402 still ends it at once (OutOfCredit)."""
    if PROVIDER != "openrouter":
        return None
    status = _key_status()
    if status is None:
        print("[preflight] could not read the key's limit (GET /api/v1/key); going on. "
              "A 402 still ends the run at once.")
        return None
    limit, left = _dollars(status.get("limit")), _dollars(status.get("limit_remaining"))
    if limit is None:
        print("[preflight] key limit: none set; remaining: not limited by the key")
        return None
    shown = f"${left:.2f}" if left is not None else "not reported"
    print(f"[preflight] key limit: ${limit:.2f}; remaining: {shown}")
    if left is not None and max_spend is not None and left < max_spend:
        return (f"the key has ${left:.2f} left of its ${limit:.2f} limit, less than this "
                f"run's --max-spend ${max_spend:.2f}. Raise the key's limit, or lower "
                f"--max-spend, then run again. No call was made.")
    return None


def call_model(model: str, system: str, messages: List[dict], *, batch: bool = False) -> Reply:
    if PROVIDER == "openrouter":
        return _openrouter_call(model + (":batch" if batch else ""), system, messages)
    if batch:
        # The Anthropic path here is the synchronous Messages API. Dropping
        # `batch` on the floor was worse than not supporting it: the request was
        # billed at full price while Spend.report labelled every line
        # "batch -50%", so the run REPORTED a saving it did not take.
        raise SystemExit(
            "[refuse] --mode batch is not implemented on the Anthropic SDK path. "
            "Use OPENROUTER_API_KEY (its :batch slugs halve the same request), or "
            "run --mode fast and pay what the report says you paid."
        )
    return _anthropic_call(model, system, messages)


def parse_json_reply(text: str) -> dict:
    # A provider can return a message with no text at all (content null: a
    # rung that spent its whole token budget on reasoning). Callers already
    # treat ValueError as "unparseable reply" and escalate; an AttributeError
    # here killed a whole run instead.
    if text is None:
        raise ValueError("empty reply (no text content)")
    text = text.strip()
    if text.startswith("```"):
        text = text.strip("`")
        text = text[text.index("{"):]
    return json.loads(text[text.index("{"):text.rindex("}") + 1])


class Spend:
    """Tokens per model, and the estimated cost.

    The batch discount is counted per CALL, on the calls actually sent as
    batch. Only the translate lane's first rung is. The report used to halve
    every model whenever --mode batch was given, so evaluate and repair calls,
    which are billed at full price, were reported at half. The 0.6.14 wording
    pass reported $4.64 for what cost about $9.27 (CIRISClient#527).
    """

    def __init__(self) -> None:
        # model -> [input, output, cache-read, input sent as batch, output sent as batch, calls]
        self.tokens: Dict[str, List[int]] = {}
        # model -> [dollars the provider billed, calls it billed]
        self.billed: Dict[str, List[float]] = {}
        self._lock = threading.Lock()  # chunks of one language are reviewed and repaired in parallel

    def add(self, model: str, reply: Reply, batch: bool = False) -> None:
        with self._lock:
            t = self.tokens.setdefault(model, [0, 0, 0, 0, 0, 0])
            t[0] += reply.input_tokens
            t[1] += reply.output_tokens
            t[2] += reply.cache_read
            t[5] += 1
            if batch:
                t[3] += reply.input_tokens
                t[4] += reply.output_tokens
            if reply.cost is not None:
                b = self.billed.setdefault(model, [0.0, 0])
                b[0] += reply.cost
                b[1] += 1

    @staticmethod
    def _cost(model: str, t: List[int]) -> float:
        i_rate, o_rate = PRICE.get(model, (0.0, 0.0))
        full = ((t[0] - t[3]) * i_rate + (t[1] - t[4]) * o_rate) / 1e6
        return full + (t[3] * i_rate + t[4] * o_rate) / 2e6

    def total(self) -> float:
        """Dollars so far: what the provider billed where it said, the estimate elsewhere."""
        with self._lock:
            return sum(self.billed[m][0] if self.billed.get(m, [0, 0])[1] == t[5] else self._cost(m, t)
                       for m, t in self.tokens.items())

    def report(self) -> str:
        lines, total, billed = [], 0.0, 0.0
        for model, t in sorted(self.tokens.items()):
            cost = self._cost(model, t)
            total += cost
            note = f" ({t[3]:,} in / {t[4]:,} out sent as batch, -50%)" if t[3] or t[4] else ""
            unknown = "" if model in PRICE else "  [no price on file]"
            b = self.billed.get(model)
            paid = (f"; billed ${b[0]:.4f} on {int(b[1])} of {t[5]} call(s)" if b else "")
            billed += b[0] if b else 0.0
            lines.append(f"  {model}: {t[5]} call(s), {t[0]:,} in ({t[2]:,} cache-read) / "
                         f"{t[1]:,} out ~ ${cost:.4f}{note}{paid}{unknown}")
        lines.append(f"  total ~ ${total:.4f} estimated from PRICE"
                     + (f"; ${billed:.4f} billed, as the provider reported it" if self.billed else ""))
        return "\n".join(lines)


# ─────────────────────────────────────────────────────────────────────────────
# Structural validation (what the gate will check anyway)
# ─────────────────────────────────────────────────────────────────────────────

def structural_problems(keys: Sequence[str], en_flat: dict, got: Dict[str, str],
                        lang: Optional[str] = None) -> Dict[str, str]:
    """key -> why it is not acceptable. Empty = structurally clean.

    With `lang`, a value that is still its English source is not acceptable
    either, unless localization/english_identical_allow.tsv excuses it
    (localization/untranslated.py). That is a fact about the string, like a
    lost placeholder, and the judge has graded it a minor nit before.
    """
    bad: Dict[str, str] = {}
    allow = same.load_allow() if lang else {}
    for k in keys:
        v = got.get(k)
        if not isinstance(v, str) or not v.strip():
            bad[k] = "missing or empty"
            continue
        want = Counter(guard._PLACEHOLDER.findall(str(en_flat[k])))
        have = Counter(guard._PLACEHOLDER.findall(v))
        if want != have:
            bad[k] = f"placeholders {dict(have)} != source {dict(want)}"
            continue
        if lang and same.untranslated(lang, k, v, en_flat.get(k), allow=allow):
            bad[k] = SAME_AS_ENGLISH
    return bad


SAME_AS_ENGLISH = "identical to the English source, and not on english_identical_allow.tsv"


# ─────────────────────────────────────────────────────────────────────────────
# One request, and an answer for every key in it
# ─────────────────────────────────────────────────────────────────────────────

_SAY = threading.Lock()


def say(msg: str) -> None:
    """print, one whole line at a time: chunks log from several threads."""
    with _SAY:
        print(msg, flush=True)


def _merge(into: dict, payload: dict) -> None:
    """Fold one parsed reply into another: member objects merge, anything else is replaced."""
    for k, v in payload.items():
        if isinstance(v, dict) and isinstance(into.get(k), dict):
            into[k].update(v)
        else:
            into[k] = v


def _ask(lang: str, lane: str, model: str, system: str,
         build: Callable[[List[str]], List[dict]], keys: Sequence[str],
         answered: Callable[[dict], set], spend: Spend, *, batch: bool = False,
         log=say) -> Tuple[dict, Dict[str, str]]:
    """Ask `model` about `keys` in one request, until each key has an answer or a
    NAMED reason it has none.

    A reply that is cut off, does not parse, or never arrives is a transport
    failure, not a verdict. The request is sent again as two halves, so one bad
    reply costs no more than its own keys. A key the reply leaves out is asked
    for again once, together with the other keys left out. Whatever still has no
    answer comes back in the second member, key -> why, and the caller fails the
    run on it.

    Before CIRISClient#527, an unparseable reply was logged as "produced nothing
    usable" and its keys went on to be reported "rejected by every rung". That
    was 594 Japanese keys that no rung had written a string for and the judge
    had never seen. A parser that finds nothing must fail loudly (AGENTS.md,
    "Gate Rules").
    """
    def once(part: List[str], pause: bool = False) -> Tuple[Optional[dict], str]:
        if pause:
            time.sleep(RETRY_PAUSE)  # a failed call is often a rate limit or a blip
        if _OUT_OF_CREDIT.is_set():
            raise OutOfCredit("an earlier call in this run was refused for lack of credit")
        try:
            reply = call_model(model, system, build(part), batch=batch)
        except OutOfCredit:
            _OUT_OF_CREDIT.set()
            raise  # halving asks for the same hold; the run stops instead
        except Exception as e:  # noqa: BLE001 — a dead call must not kill the run
            return None, f"{model} failed: {e}"
        spend.add(model, reply, batch=batch)
        try:
            payload = parse_json_reply(reply.text)
        except ValueError as e:
            cut = " (cut off at the output limit)" if reply.finish in CUT_OFF else ""
            return None, f"{model} reply unparseable{cut}: {e}"
        if not isinstance(payload, dict):
            return None, f"{model} reply is not a JSON object"
        return payload, ""

    def attempt(part: List[str], split: bool, pause: bool = False) -> Tuple[List[dict], Dict[str, str]]:
        payload, why = once(part, pause)
        if payload is not None:
            return [payload], {}
        log(f"[{lane}] {lang}: {why} — the reply was for {len(part)} key(s): {_names(part)}")
        if not split:
            return [], {k: why for k in part}
        failed_call = why.startswith(f"{model} failed")
        if len(part) == 1:
            return attempt(part, False, failed_call)
        half = len(part) // 2
        log(f"[{lane}] {lang}: asking {model} again, in two halves")
        p1, f1 = attempt(part[:half], False, failed_call)
        p2, f2 = attempt(part[half:], False, failed_call)
        return p1 + p2, {**f1, **f2}

    merged: dict = {}
    payloads, failed = attempt(list(keys), True)
    for p in payloads:
        _merge(merged, p)
    missing = [k for k in keys if k not in failed and k not in answered(merged)]
    if missing:
        log(f"[{lane}] {lang}: {model} left {len(missing)} key(s) out of its reply: "
            f"{_names(missing)} — asking for those again")
        payload, why = once(missing)
        if payload is None:
            log(f"[{lane}] {lang}: {why}")
            failed.update({k: why for k in missing})
        else:
            _merge(merged, payload)
            failed.update({k: f"{model} left this key out of its reply, twice"
                           for k in missing if k not in answered(merged)})
    return merged, failed


def _strings(payload: dict) -> Tuple[Dict[str, str], Dict[str, str]]:
    """(translations, refusals) of a translate or repair reply, the malformed parts dropped."""
    t, r = payload.get("translations"), payload.get("refusals")
    return ({k: v for k, v in t.items() if isinstance(v, str)} if isinstance(t, dict) else {},
            {k: str(v) for k, v in r.items()} if isinstance(r, dict) else {})


def _answered_strings(payload: dict) -> set:
    """The keys a translate or repair reply answered: with a string, or with a refusal."""
    got, refused = _strings(payload)
    return set(got) | set(refused)


# ─────────────────────────────────────────────────────────────────────────────
# Lane 1 — translate, with the escalation ladder
# ─────────────────────────────────────────────────────────────────────────────

def _translate_request(lang: str, keys: Sequence[str], en_flat: dict, extra: str = "",
                       exclude: Sequence[str] = ()) -> List[dict]:
    return [{
        "role": "user",
        "content": [
            {"type": "text",
             # Requests differ only AFTER this block, and a chunk is the same keys
             # in every language, so on the Anthropic path system + source cache
             # across all 28 languages of a run.
             "text": "ENGLISH SOURCE STRINGS:\n" + source_block(keys, en_flat),
             "cache_control": {"type": "ephemeral"}},
            {"type": "text",
             "text": f"TARGET LANGUAGE: {lang} ({language_name(lang)})\n\n"
                     + context_block(lang, keys, en_flat, exclude)
                     + "\n\nTRANSLATE THESE KEYS:\n"
                     + "\n".join(f"- {k}" for k in keys)
                     + extra},
        ],
    }]


def translate_lane(lang: str, keys: Sequence[str], en_flat: dict, spend: Spend,
                   *, batch: bool = False, log=say
                   ) -> Tuple[Dict[str, str], Dict[str, str]]:
    """Draft `keys` for `lang` a chunk at a time, escalating anything refused,
    malformed, left out, or still in English.

    Returns (translations, unresolved). `unresolved` is what the whole ladder
    could not produce — never silently dropped, never filled with English.
    """
    every = list(keys)
    parts = chunked(every)

    def chunk(job: Tuple[int, List[str]]) -> Tuple[Dict[str, str], Dict[str, str]]:
        n, part = job
        outstanding = list(part)
        done: Dict[str, str] = {}
        reasons: Dict[str, str] = {}
        for rung, model in enumerate(LADDER):
            if not outstanding:
                break

            def build(ks: List[str], rung: int = rung, reasons: Dict[str, str] = dict(reasons)) -> List[dict]:
                extra = ""
                if rung:
                    why = "\n".join(f"  {k}: {reasons.get(k, 'no usable output')}" for k in ks)
                    extra = ("\n\nA PREVIOUS MODEL COULD NOT PRODUCE THESE. Its stated "
                             "reasons:\n" + why + "\n\nYou are the escalation. These strings "
                             "MUST be rendered in the target language — a refusal here "
                             "fails the build rather than shipping English to a speaker "
                             "of this language.")
                return _translate_request(lang, ks, en_flat, extra, exclude=every)

            payload, failed = _ask(lang, "translate", model, SYSTEM_TRANSLATE, build, outstanding,
                                   _answered_strings, spend, batch=batch and rung == 0, log=log)
            got, refused = _strings(payload)
            got = {k: v for k, v in got.items() if k in outstanding}
            refused = {k: v for k, v in refused.items() if k in outstanding}
            bad = structural_problems(list(got), en_flat, got, lang=lang)
            clean = {k: v for k, v in got.items() if k not in bad}
            done.update(clean)

            reasons = {**failed, **refused}
            for k, why in bad.items():
                reasons[k] = why + (f" (it said: {refused[k]})" if k in refused else "")
            outstanding = [k for k in outstanding if k not in done]
            for k in outstanding:
                reasons.setdefault(k, "no output returned for this key")
            where = f"chunk {n}/{len(parts)}, rung {rung} ({model})"
            if outstanding:
                log(f"[translate] {lang}: {where} left {len(outstanding)} key(s) — escalating"
                    if rung + 1 < len(LADDER) else
                    f"[translate] {lang}: {where} left {len(outstanding)} key(s) and the ladder is exhausted")
            else:
                log(f"[translate] {lang}: {where}: {len(clean)} key(s)")
        return done, {k: reasons.get(k, "unresolved") for k in outstanding}

    done: Dict[str, str] = {}
    unresolved: Dict[str, str] = {}
    for d, u in _each(chunk, list(enumerate(parts, 1))):
        done.update(d)
        unresolved.update(u)
    return done, unresolved


# ─────────────────────────────────────────────────────────────────────────────
# Lane 2 — evaluate (MQM)
# ─────────────────────────────────────────────────────────────────────────────

def _unreviewed(why: str) -> dict:
    return {"category": "accuracy", "severity": "critical", "span": "", "unreviewed": True,
            "note": f"no valid review: {why}", "suggestion": ""}


def is_unreviewed(errors: Sequence[dict]) -> bool:
    """True when no review reached the key. That is not a verdict, so there is
    nothing to repair: the key is withheld and the run fails."""
    return any(isinstance(e, dict) and e.get("unreviewed") for e in errors)


def evaluate_summary(lang: str, findings: Dict[str, List[dict]]
                     ) -> Tuple[str, Dict[str, List[dict]], List[str], Dict[str, int]]:
    """The per-language line, with unreviewed keys counted apart. A key no
    review reached has no findings and no score; counting it as a finding with
    an MQM score reports a verdict nobody gave."""
    unreviewed = sorted(k for k, e in findings.items() if is_unreviewed(e))
    read = {k: e for k, e in findings.items() if k not in unreviewed}
    flagged = {k: e for k, e in read.items() if e}
    scores = {k: mqm_score(e) for k, e in read.items()}
    line = (f"[evaluate] {lang}: {len(flagged)}/{len(read)} reviewed key(s) with findings"
            + (f", worst MQM score {min(scores.values())}" if scores else ""))
    if unreviewed:
        line += f"; {len(unreviewed)} UNREVIEWED (no score: nobody read them)"
    return line, flagged, unreviewed, scores


def person_facing_rows(lang: str) -> Dict[str, str]:
    """The glossary's 2026-12-14 rows for `lang`: English -> rendering."""
    wanted = ("AI assistant", "this device", "device", "your devices")
    terms = {e.lower(): t for e, t in gloss.terms(lang).items()}
    return {e: terms[e.lower()] for e in wanted if e.lower() in terms}


def evaluate_lane(lang: str, values: Dict[str, str], en_flat: dict, spend: Spend,
                  *, log=say, exclude: Sequence[str] = (), no_old_word: Sequence[str] = ()
                  ) -> Dict[str, List[dict]]:
    """key -> MQM error list. A key with an empty list passed review.

    A chunk at a time, so the judge reads every string it is given: at 700 keys
    a request it passed about half of what still said "node" or "agent".
    A key no review reached carries the unreviewed finding (is_unreviewed). The
    run withholds it and fails, and does not send it to repair, which would be
    correcting a verdict nobody gave.
    Two findings do not depend on the judge, so a key gets them whatever the
    judge said:
    - A value still identical to its English carries the untranslated finding,
      accuracy/critical (localization/untranslated.py). The judge has graded
      "Choose a device" under Chinese a minor locale nit, and minor findings
      never reach repair.
    - A value that still says this language's word for node or agent, where
      its English no longer names either, carries the old-word finding,
      terminology/major (localization/old_words.py). It is left out for the
      keys in `no_old_word`: a repair model handed those back unchanged and
      said why, so the judge decides.
    """
    keys = sorted(values)
    if not keys:
        return {}
    every = sorted(set(keys) | set(exclude))
    allow = same.load_allow()

    def build(part: List[str]) -> List[dict]:
        pairs = json.dumps(
            {k: {"source": str(en_flat.get(k, "")), "translation": values[k]} for k in part},
            indent=1, ensure_ascii=False, sort_keys=True)
        return [{
            "role": "user",
            "content": [
                {"type": "text",
                 "text": f"TARGET LANGUAGE: {lang} ({language_name(lang)})\n\n"
                         + context_block(lang, part, en_flat, every)},
                {"type": "text",
                 "text": "REVIEW THESE (source -> translation):\n" + pairs},
            ],
        }]

    def chunk(part: List[str]) -> Dict[str, List[dict]]:
        # A key the reviewer skipped is NOT a key that passed, and neither is a
        # key it answered with something that is not a list of findings: both are
        # "no valid review happened", and _ask asks again before saying so.
        raw, failed = _ask(lang, "evaluate", REVIEW_MODEL, SYSTEM_REVIEW, build, part,
                           lambda p: {k for k, v in p.items() if isinstance(v, list)},
                           spend, log=log)
        return {k: [e for e in raw[k] if isinstance(e, dict)]
                if k not in failed and isinstance(raw.get(k), list)
                else [_unreviewed(failed.get(k, "the reviewer returned no verdict for this key"))]
                for k in part}

    out: Dict[str, List[dict]] = {}
    for got in _each(chunk, chunked(keys)):
        out.update(got)
    rows = person_facing_rows(lang)
    old = []
    for k in keys:
        if is_unreviewed(out[k]):
            continue
        if same.untranslated(lang, k, values[k], en_flat.get(k), allow=allow):
            out[k].append(same.finding(values[k]))
        hits = [] if k in no_old_word else old_words.stale(lang, values[k], en_flat.get(k))
        if hits:
            out[k].append(old_words.finding(lang, hits, rows))
            old.append(k)
    if old:
        log(f"[evaluate] {lang}: {len(old)} key(s) still say node or agent where the English no "
            f"longer does (old-word rule): {_names(old)}")
    unrev = [k for k in keys if is_unreviewed(out[k])]
    if unrev:
        log(f"[evaluate] {lang}: {len(unrev)} key(s) UNREVIEWED, no review of them parsed: "
            f"{_names(unrev)}. They are withheld and the run fails.")
    return out


# ─────────────────────────────────────────────────────────────────────────────
# Lane 3 — repair
# ─────────────────────────────────────────────────────────────────────────────

def _repair_request(lang: str, part: Sequence[str], current: Dict[str, str],
                    findings: Dict[str, List[dict]], en_flat: dict,
                    exclude: Sequence[str]) -> List[dict]:
    payload = json.dumps(
        {k: {"source": str(en_flat.get(k, "")), "current": current.get(k, ""),
             "findings": findings.get(k, [])} for k in part},
        indent=1, ensure_ascii=False, sort_keys=True)
    return [{
        "role": "user",
        "content": [
            {"type": "text",
             "text": f"TARGET LANGUAGE: {lang} ({language_name(lang)})\n\n"
                     + context_block(lang, list(part), en_flat, exclude)},
            {"type": "text", "text": "CORRECT THESE:\n" + payload},
        ],
    }]


#: What happened to a key repair did not fix, best evidence first. The word is
#: the first thing in its line of the report, so the counts in a PR are read
#: from the run and not reconstructed from a log.
REJECTED, REFUSED, UNREVIEWED, NO_REPLY = "rejected", "refused", "unreviewed", "no usable reply"
_FATE_RANK = {NO_REPLY: 0, UNREVIEWED: 1, REFUSED: 2, REJECTED: 3}


def repair_until_clean(lang: str, values: Dict[str, str], findings: Dict[str, List[dict]],
                       en_flat: dict, spend: Spend, *, log=say, exclude: Sequence[str] = ()
                       ) -> Tuple[Dict[str, str], Dict[str, List[dict]], Dict[str, str], Dict[str, dict]]:
    """Repair, RE-REVIEW, and escalate on the review's verdict — not just on a
    malformed reply.

    The first version walked the ladder only when a rung returned junk, so a
    rung that produced structurally-valid but semantically-rejected text ended
    the loop: `outstanding` emptied, the ladder stopped, and the re-review's
    rejection became a build failure with no second attempt. That made the
    expensive rungs unreachable for exactly the case they exist for — the hard
    languages. Run 3 left `am`, `ha`, `my` and `yo` rejected while
    `openai/gpt-5-pro` was never asked, and those are Tier 0 languages, ranked
    first precisely because models are worst at them.

    Escalation is still SPARING: only rejected keys go up, a chunk at a time,
    and a rung that satisfies the reviewer ends the walk for that key.

    Returns (accepted corrections, findings that survived every rung, fate). For
    each key not accepted, `fate` says what happened at each rung, first word
    first: rejected (the judge rejected every candidate), refused (a model
    declined, or returned the English), unreviewed (a candidate no review of
    parsed), or "no usable reply" (cut off, unparseable, left out, or its
    placeholders broken). Only the first is a verdict on a string.

    The fourth member is the old-word disputes: a key flagged by
    localization/old_words.py that a repair model handed back unchanged, with
    its reason. The judge alone re-reviews it, and the dispute is kept, with
    the judge's verdict, because the rule's precision is measured from them.
    """
    accepted: Dict[str, str] = {}
    disputes: Dict[str, dict] = {}
    current = dict(values)
    live = {k: list(e) for k, e in findings.items()}
    every = sorted(set(values) | set(exclude))
    trail: Dict[str, List[str]] = {}
    kind: Dict[str, str] = {}

    def note(k: str, what: str, how: str) -> None:
        trail.setdefault(k, []).append(how)
        if _FATE_RANK[what] >= _FATE_RANK.get(kind.get(k, ""), -1):
            kind[k] = what

    rungs = list(LADDER[1:]) or list(LADDER)  # repair starts one rung above the drafter
    for model in rungs:
        todo = sorted(k for k, errs in live.items() if needs_repair(errs) and not is_unreviewed(errs))
        if not todo:
            break

        def chunk(part: List[str], model: str = model):
            payload, failed = _ask(
                lang, "repair", model, SYSTEM_REPAIR,
                lambda ks: _repair_request(lang, ks, current, live, en_flat, every),
                part, _answered_strings, spend, log=log)
            got, refused = _strings(payload)
            got = {k: v for k, v in got.items() if k in part}
            refused = {k: v for k, v in refused.items() if k in part}
            bad = structural_problems(list(got), en_flat, got, lang=lang)
            return {k: v for k, v in got.items() if k not in bad}, failed, refused, bad

        fixes: Dict[str, str] = {}
        said: set = set()  # keys this rung has a line for
        why_kept: Dict[str, str] = {}  # refusals that came with a string
        for good_part, failed, refused, bad in _each(chunk, chunked(todo)):
            fixes.update(good_part)
            why_kept.update({k: r for k, r in refused.items() if k in good_part})
            for k, why in failed.items():
                note(k, NO_REPLY, f"{model}: {why}")
            for k, why in bad.items():
                if why == SAME_AS_ENGLISH:
                    note(k, REFUSED, f"{model} returned the English unchanged"
                         + (f", saying: {refused[k]}" if k in refused else ""))
                else:
                    note(k, NO_REPLY, f"{model}: its string was unusable ({why})")
            for k, why in refused.items():
                if k not in good_part and k not in bad:
                    note(k, REFUSED, f"{model} refused: {why}")
            said |= set(failed) | set(bad) | set(refused)
        # A key the rung said nothing about is named too: no key leaves a rung
        # without a line saying what happened to it.
        for k in todo:
            if k not in fixes and k not in said:
                note(k, NO_REPLY, f"{model}: no string returned for this key")
        if not fixes:
            log(f"[repair] {lang}: {model} returned nothing usable for {len(todo)} key(s)")
            continue
        # A string handed back unchanged, with a reason, against an old-word
        # finding is a dispute of the rule, not a repair: the judge alone decides.
        disputed = {k: why_kept[k] for k in fixes
                    if k in why_kept and fixes[k] == current.get(k)
                    and any(e.get("stale_word") for e in live.get(k, []))}
        # A repair is a NEW string, and an unreviewed new string is the one thing
        # this pipeline refuses to write. Re-review before believing it.
        verdict = evaluate_lane(lang, fixes, en_flat, spend, log=log, exclude=every,
                                no_old_word=list(disputed))
        good = {k: v for k, v in fixes.items() if not needs_repair(verdict.get(k, []))}
        accepted.update(good)
        current.update(good)
        for k in good:
            live[k] = verdict.get(k, [])
        for k, why in disputed.items():
            disputes[k] = {"model": model, "reason": why,
                           "judge": "passed" if k in good else "rejected"}
        still = []
        for k in sorted(fixes):
            if k in good:
                continue
            if is_unreviewed(verdict.get(k, [])):
                # Not a verdict: the next rung works from the last REVIEWED state.
                note(k, UNREVIEWED, f"{model}: a candidate, but {verdict[k][0]['note']}")
                continue
            still.append(k)
            live[k] = verdict.get(k, live.get(k, []))
            current[k] = fixes[k]  # carry the better-but-not-clean text upward
            note(k, REJECTED, f"{model}: its candidate was rejected — " + "; ".join(
                f"{e.get('severity')}/{e.get('category')}: {e.get('note', '')}"
                for e in live[k] if needs_repair([e])))
        log(f"[repair] {lang}: {len(good)}/{len(todo)} accepted at {model}"
            + (f"; {len(still)} still rejected" if still else "")
            + (f"; {len(todo) - len(fixes)} with no usable string" if len(fixes) < len(todo) else ""))

    remaining = {k: e for k, e in live.items() if needs_repair(e)}
    fate: Dict[str, str] = {}
    for k, errs in remaining.items():
        if k not in trail:  # never sent: no review of it parsed in the first place
            fate[k] = f"{UNREVIEWED}: {errs[0].get('note', '')}" if is_unreviewed(errs) else \
                f"{REJECTED}: no rung was reached"
        else:
            fate[k] = f"{kind[k]}: " + " | ".join(trail[k])
    return accepted, remaining, fate, disputes


def fate_kind(fate: str) -> str:
    """The first word(s) of a fate line: rejected, refused, unreviewed or "no usable reply"."""
    return next((k for k in (NO_REPLY, REJECTED, REFUSED, UNREVIEWED) if fate.startswith(k)), REJECTED)


def insert(lang: str, values: Dict[str, str], en: dict, *, overwrite: bool) -> List[str]:
    """Write into all four mirrors at en.json's key positions.

    Returns the keys NOT written because a value was already there and
    [overwrite] is false. The caller says so: reporting the drafts it was
    handed as "written" when some were kept is a green run that changed
    nothing (CIRISAgent run 40962921351).

    Position-preserving on purpose: a translated bundle whose keys are in a
    different order from en.json produces a diff nobody can review, and the
    byte-identity check across the four mirrors is what makes the write safe to
    do four times.
    """
    def position_map(obj: dict, prefix: str = "") -> Dict[str, Optional[str]]:
        out: Dict[str, Optional[str]] = {}
        prev: Optional[str] = None
        for k, v in obj.items():
            kk = f"{prefix}.{k}" if prefix else k
            out[kk] = prev
            prev = kk
            if isinstance(v, dict):
                out.update(position_map(v, kk))
        return out

    pred = position_map(en)
    order = list(guard.flat_values(en))
    doc = load(CANONICAL / f"{lang}.json")

    kept: List[str] = []
    for key in sorted(values, key=lambda k: order.index(k) if k in order else 1 << 30):
        parts = key.split(".")
        node = doc
        for p in parts[:-1]:
            node = node.setdefault(p, {})
        leaf = parts[-1]
        if leaf in node and str(node[leaf]).strip() and not overwrite:
            kept.append(key)
            continue
        if leaf in node:
            node[leaf] = values[key]
            continue
        want_pred = pred.get(key)
        want_leaf = want_pred.split(".")[-1] if want_pred else None
        rebuilt: Dict[str, object] = {}
        placed = False
        if want_leaf and want_leaf in node:
            for k, v in node.items():
                rebuilt[k] = v
                if k == want_leaf:
                    rebuilt[leaf] = values[key]
                    placed = True
        if not placed:
            for k, v in node.items():
                if not placed and k > leaf:
                    rebuilt[leaf] = values[key]
                    placed = True
                rebuilt[k] = v
            if not placed:
                rebuilt[leaf] = values[key]
        node.clear()
        node.update(rebuilt)

    out = json.dumps(doc, indent=2, ensure_ascii=False) + "\n"
    for bundle in guard.MIRROR_BUNDLES:
        (REPO_ROOT / bundle / f"{lang}.json").write_text(out, encoding="utf-8")
    return kept


# ─────────────────────────────────────────────────────────────────────────────
# The pipeline
# ─────────────────────────────────────────────────────────────────────────────

def run(lane: str, patterns: Sequence[str], langs: Sequence[str], *, max_keys: int,
        mode: str, dry_run: bool, report_path: Optional[Path], overwrite: bool = False,
        only_untranslated: bool = False, max_spend: Optional[float] = None,
        only_old_words: bool = False) -> int:
    global REVIEW_MODEL  # noqa: PLW0603 - resolved once per run; see _review_model
    REVIEW_MODEL = _review_model()

    en_flat, selection = select(patterns, langs, only_missing=(lane == "translate" and not patterns
                                                               and not only_untranslated
                                                               and not only_old_words),
                                only_untranslated=only_untranslated, only_old_words=only_old_words)
    if not selection:
        print("nothing selected — every requested key is already present in every "
              "requested language" + (" and translated" if only_untranslated else "")
              + (" and says neither node nor agent where its English does not" if only_old_words else "")
              + "; no API call made")
        return 0

    total = sum(len(v) for v in selection.values())
    print(f"lane={lane}  {total} key-value(s) across {len(selection)} language(s)")
    print(f"ladder={' -> '.join(LADDER)}   reviewer={REVIEW_MODEL}   provider={PROVIDER}")
    print(f"chunks of {CHUNK} key(s), {PARALLEL} in flight per language")
    if total > max_keys:
        print(f"[refuse] {total} > --max-keys {max_keys}. A run this large should be "
              f"deliberate: raise --max-keys (and consider --mode batch, 50% cheaper).")
        return 2

    if dry_run:
        n_req, approx = 0, 0
        for lang, keys in sorted(selection.items()):
            for part in chunked(keys):
                n_req += 1
                approx += len(context_block(lang, part, en_flat, keys)) + len(source_block(part, en_flat))
        print(f"[dry-run] {n_req} request(s) in the {lane} lane's first pass, "
              f"~{approx // 4:,} input tokens before caching, system prompt not counted; "
              f"glossary terms and anchors are per chunk. No call made.")
        for lang, keys in sorted(selection.items()):
            g = len(gloss.relevant(lang, [str(en_flat[k]) for k in keys]))
            print(f"    {lang}: {len(keys)} key(s) in {len(chunked(keys))} chunk(s), "
                  f"{g} glossary term(s) in scope")
        return 0

    # Before the first call, for every language in the selection: a glossary
    # discovered missing on language 19 of 28 means 18 were drafted without one.
    gloss.require(sorted(selection))
    refused = key_preflight(max_spend)
    if refused:
        print(f"[refuse] {refused}")
        return 2

    en = load(CANONICAL / "en.json")
    spend = Spend()

    unresolved: Dict[str, Dict[str, str]] = {}
    not_written: Dict[str, Dict[str, str]] = {}
    report: Dict[str, dict] = {}
    rc = 0

    in_hand = None
    _OUT_OF_CREDIT.clear()
    try:
        for lang, keys in sorted(selection.items()):
            in_hand = lang
            # ── enter ────────────────────────────────────────────────────────────
            if lane == "translate":
                values, could_not = translate_lane(lang, keys, en_flat, spend,
                                                   batch=(mode == "batch"))
                if could_not:
                    unresolved[lang] = could_not
            else:
                current = current_values(lang)
                values = {k: str(current[k]) for k in keys
                          if k in current and str(current[k]).strip()}
                skipped = [k for k in keys if k not in values]
                if skipped:
                    print(f"[{lane}] {lang}: {len(skipped)} key(s) have nothing to "
                          f"review yet — run the translate lane for those")

            # ── always: evaluate ─────────────────────────────────────────────────
            findings = evaluate_lane(lang, values, en_flat, spend, exclude=keys)
            line, flagged, unreviewed, scores = evaluate_summary(lang, findings)
            print(line)

            # ── always: repair. Not conditional — when the review found nothing,
            # `repair_lane` has nothing to correct and makes no call. That is the
            # difference between "the lane ran and was satisfied" and "the lane was
            # skipped", and only the first is a statement about the strings.
            # Repair walks the ladder on the REVIEWER's verdict, re-reviewing after
            # each rung, so a rung that returns well-formed but rejected text is
            # escalated rather than accepted. What survives every rung is named with
            # what happened to it: a verdict, a refusal, or no usable reply at all.
            old_flagged = sorted(k for k, e in findings.items() if any(x.get("stale_word") for x in e))
            fixes, unrepaired, fate, disputes = repair_until_clean(lang, values, findings, en_flat, spend,
                                                                   exclude=keys)
            values.update(fixes)
            for k in fixes:
                findings[k] = []
                scores[k] = 100
            for k, errs in unrepaired.items():
                findings[k] = errs
                if not is_unreviewed(errs):
                    scores[k] = mqm_score(errs)

            if fate:
                # Rejected text is still rejected text, and a string no model
                # produced or no judge read is not a string at all. Writing either
                # and exiting 0 would put it through a structural gate that cannot
                # see what is wrong with it.
                by_kind = Counter(fate_kind(f) for f in fate.values())
                print(f"[repair] {lang}: {len(fate)} key(s) not accepted ("
                      + ", ".join(f"{n} {kind}" for kind, n in sorted(by_kind.items())) + ") — "
                      + _names(sorted(fate), 5))
                rc = 1
                not_written[lang] = dict(fate)

            report[lang] = {
                "keys": len(findings),
                "flagged": len(flagged),
                # Keys no review reached. Not findings, and not in the scores: an
                # unread key has no MQM score (batch 2 of #527 reported "700/700
                # with findings, worst MQM score 90" for 700 keys nobody read).
                "unreviewed": len(unreviewed),
                "repaired": sorted(fixes),
                "worst_score": min(scores.values()) if scores else None,
                "mean_score": round(sum(scores.values()) / len(scores), 1) if scores else None,
                "findings": {k: e for k, e in findings.items() if e},
                "unresolved": unresolved.get(lang, {}),
                # key -> what happened, first word the kind: rejected, refused,
                # unreviewed, "no usable reply". Only "rejected" is a verdict.
                "not_written": not_written.get(lang, {}),
                "not_written_by_kind": dict(Counter(fate_kind(f) for f in not_written.get(lang, {}).values())),
                "rejected_unrepaired": {k: f for k, f in not_written.get(lang, {}).items()
                                        if fate_kind(f) == REJECTED},
                # The old-word rule (localization/old_words.py): every key it flagged
                # on entry, and every flag a repair model disputed, with the judge's
                # verdict. Its precision is measured from these.
                "old_word_flagged": old_flagged,
                "old_word_disputed": disputes,
            }

            # BANK THE ACCEPTED WORK, WITHHOLD THE REST.
            #
            # This used to write everything — accepted and rejected alike — and then
            # exit 1, which failed the job before the Commit step and threw the
            # WHOLE RUN away. On a 21-key job across 28 languages that is 588 pairs
            # discarded because one of them came back clumsy, and it happened seven
            # times in a row on one branch: every run failed on a different single
            # pair, so every run binned 587 good translations and cost a full lane to
            # do it.
            #
            # The guarantee is unchanged and is what makes this safe: a value not
            # accepted is NOT written, so nothing semantically bad or unreviewed
            # reaches a bundle and English never appears under a non-English locale.
            # The run still exits 1. In the translate lane the key stays missing and
            # the strict guard blocks the merge until it is filled; in the evaluate
            # and repair lanes the value already in the bundle stays as it was.
            withheld = set(fate)
            writable = {k: v for k, v in values.items() if k not in withheld}
            if writable:
                # The translate lane fills what is missing and never replaces a
                # value unless asked: an existing value may be a hand-written
                # overrule (TRANSLATION_GUIDE §1), and a broad --keys pattern would
                # otherwise clobber it. --overwrite is the explicit ask.
                kept = insert(lang, writable, en, overwrite=(lane != "translate" or overwrite))
                written = len(writable) - len(kept)
                print(f"[write] {lang}: {written} value(s) written, 4 mirrors"
                      + (f" ({len(withheld)} withheld — not accepted)" if withheld else "")
                      + (f"; {len(kept)} KEPT — already present: {', '.join(kept[:5])}"
                         f"{' …' if len(kept) > 5 else ''}" if kept else ""))
                if kept:
                    # A run asked to translate these and changed nothing about
                    # them: that is not a success.
                    print(f"[write] {lang}: to replace existing values, re-run with --overwrite, "
                          f"or use --lane evaluate to review them against the current English")
                    rc = 1
            elif withheld:
                print(f"[write] {lang}: nothing written — all {len(withheld)} withheld")
            print(f"[spend] after {lang}: ~${spend.total():.2f} so far", flush=True)
            left = [l for l in sorted(selection) if l > lang]
            if max_spend is not None and left and spend.total() > max_spend:
                # A budget is a decision someone made; a run that spends past it
                # unattended has taken that decision back. Stop between languages.
                print(f"[refuse] ~${spend.total():.2f} spent, past --max-spend ${max_spend:.2f}: "
                      f"stopping before {', '.join(left)}. Nothing was started for them.")
                report.update({l: {"not_started": "--max-spend reached"} for l in left})
                rc = 1
                break
    except OutOfCredit as e:
        # One line, and nothing more is sent: every later call would meet the
        # same refusal. Nothing was written for the language in hand; the
        # values already in its bundle stay.
        left = [l for l in sorted(selection) if in_hand is None or l > in_hand]
        print(f"[refuse] {in_hand}: the provider refused for lack of credit, so the run "
              f"stops now and sends nothing more. {e}. Raise the key's limit, then run "
              f"again; nothing was written for {in_hand}"
              + (f" and nothing was started for {', '.join(left)}." if left else "."))
        if in_hand is not None:
            report[in_hand] = {"stopped": f"provider credit limit: {e}"}
        report.update({l: {"not_started": "provider credit limit"} for l in left})
        rc = 1

    print("\nspend (estimate — billing is what the API bills):")
    print(spend.report())

    if report_path:
        report_path.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n",
                               encoding="utf-8")
        print(f"\nreport: {report_path}")

    if unresolved:
        print("\n[FAIL-CLOSED] the ladder could not render these, and English is "
              "not an acceptable substitute for a speaker of the language:")
        for lang, keys in sorted(unresolved.items()):
            for k, why in sorted(keys.items()):
                print(f"  {lang}  {k}: {why}")
        rc = 1

    if not_written:
        print("\n[FAIL-CLOSED] not accepted, so NOT written. In the evaluate and repair "
              "lanes the value already in the bundle stays; in the translate lane the key "
              "stays missing. The run fails. Each line starts with what happened:\n"
              f"  {REJECTED}: the reviewer rejected every candidate the ladder produced.\n"
              f"  {REFUSED}: a model declined, or returned the English unchanged, and says why. "
              "If the English is right in this language, a person adds it to "
              "localization/english_identical_allow.tsv with the reason; otherwise translate "
              "it by hand from the shipped corpus (TRANSLATION_GUIDE.md §4).\n"
              f"  {UNREVIEWED}: no review of it parsed, so nobody judged it. Run the lane again.\n"
              f"  {NO_REPLY}: no rung returned a usable string (cut off, unparseable, left out "
              "of every reply, or its placeholders broken). Nobody judged these either.")
        for lang, keys in sorted(not_written.items()):
            for k, why in sorted(keys.items()):
                print(f"  {lang}  {k}: {why}")

    print("\nEvery value written is status=draft / review_status=machine_reviewed. "
          "This pipeline guarantees terminology, structure and meaning; it does not "
          "guarantee native fluency, and nothing it writes may be described as "
          "native quality.\n"
          "There is no native-reviewer pipeline behind this. The label used to say "
          "needs_native_review, which read as a queue someone was working; there is "
          "no queue and no one is working it, and a permanent pending is a worse "
          "claim than an honest limit. What IS true stays true: draft, not native "
          "quality, never marketed as such.")
    return rc


# ─────────────────────────────────────────────────────────────────────────────
# Self-test: every red path of the lanes, with no network and no write
# ─────────────────────────────────────────────────────────────────────────────

def _asked(system: str, messages: List[dict]) -> Tuple[str, Dict[str, str]]:
    """(lane, key -> the string under review or repair) of a request, read back
    from the prompt the lane built. A translate request carries no string yet."""
    text = "\n".join(part["text"] for m in messages for part in m["content"])
    if system == SYSTEM_REVIEW:
        body = json.loads(text.split("REVIEW THESE (source -> translation):\n", 1)[1])
        return "review", {k: v["translation"] for k, v in body.items()}
    if system == SYSTEM_REPAIR:
        body = json.loads(text.split("CORRECT THESE:\n", 1)[1])
        return "repair", {k: v["current"] for k, v in body.items()}
    keys = {}
    for line in text.split("TRANSLATE THESE KEYS:\n", 1)[1].splitlines():
        if not line.startswith("- "):
            break
        keys[line[2:]] = ""
    return "translate", keys


def self_test() -> int:
    """Plant each failure the lanes must name, and show the run fails on it.

    Nothing leaves the machine (call_model is a scripted fake) and nothing is
    written (insert is a recorder). The glossaries and the language names are
    read as they are, because the prompts are built from them. Run before every
    lane run by .github/workflows/i18n-lane.yml, and by packaging/gates.sh.
    """
    import contextlib
    import io
    import tempfile

    lang = "ja"
    en_flat = {f"selftest.k{i}": f"Open the device settings {i}" for i in range(1, 6)}
    en_flat["selftest.same"] = "Choose a device"
    en_flat["selftest.brand"] = "OAuth"
    en_flat["selftest.node"] = "Restart the node"
    shipped = {k: f"ノードの設定を開く {k[-1]}" for k in en_flat if k[-1].isdigit()}
    shipped.update({"selftest.same": "Choose a device", "selftest.brand": "OAuth",
                    "selftest.node": "ノードを再起動"})
    fixed = {k: f"デバイスの設定を開く {k[-1]}" for k in en_flat if k[-1].isdigit()}
    fixed["selftest.same"] = "デバイスを選択"
    allow = {("*", "selftest.brand"): "a protocol name"}
    term = [{"category": "terminology", "severity": "major", "span": "ノード",
             "note": "says node where the English says device", "suggestion": "デバイス"}]

    def ok(obj: dict) -> Tuple[str, Optional[str]]:
        return json.dumps(obj, ensure_ascii=False), "stop"

    def cut(obj: dict) -> Tuple[str, Optional[str]]:
        text = json.dumps(obj, ensure_ascii=False)
        return text[:len(text) // 2], "length"

    def judge(asked: Dict[str, str], *, stale: bool = True, every: bool = False, skip=()) -> dict:
        """The judge: flags a string still saying ノード (node), or every string."""
        return {k: (term if every or (stale and "ノード" in v) else []) for k, v in asked.items() if k not in skip}

    def run_case(script, keys, *, lane="evaluate", parallel=1, langs=(lang,), max_spend=None,
                 provider="selftest", key_status=None):
        calls: List[Tuple[str, str, List[str]]] = []
        writes: Dict[str, str] = {}
        lock = threading.Lock()

        def fake_call(model: str, system: str, messages: List[dict], *, batch: bool = False) -> Reply:
            kind, asked = _asked(system, messages)
            with lock:
                calls.append((kind, model, sorted(asked)))
            text, finish = script(kind, model, asked)
            return Reply(text, 1000, 100, finish=finish)

        def fake_insert(lang_: str, values: Dict[str, str], en: dict, *, overwrite: bool) -> List[str]:
            writes.update(values)
            return []

        swap = {"call_model": fake_call, "insert": fake_insert, "CHUNK": 2, "PARALLEL": parallel,
                "_review_model": lambda: "selftest/judge",
                "select": lambda *a, **kw: (en_flat, {l: list(keys) for l in langs}),
                "current_values": lambda l: dict(shipped) if lane != "translate" else {},
                # Never the network: the key's status is the case's, or none.
                "PROVIDER": provider, "_key_status": lambda: key_status}
        g = globals()
        saved = {k: g[k] for k in swap}
        saved_allow = same.load_allow
        out = io.StringIO()
        with tempfile.TemporaryDirectory() as tmp:
            report = Path(tmp) / "report.json"
            try:
                g.update(swap)
                same.load_allow = lambda path=None: dict(allow)
                with contextlib.redirect_stdout(out):
                    rc = run(lane, ["selftest.*"], list(langs), max_keys=100, mode="fast",
                             dry_run=False, report_path=report, max_spend=max_spend)
            finally:
                g.update(saved)
                same.load_allow = saved_allow
            doc = json.loads(report.read_text(encoding="utf-8")) if report.exists() else {}
        return rc, calls, writes, (doc if len(langs) > 1 else doc.get(lang, {})), out.getvalue()

    checks: List[Tuple[str, bool]] = []
    k = sorted(k for k in en_flat if k[-1].isdigit())

    # 1. Every repair reply cut off at the output limit: the run fails and names every key.
    def s1(kind, model, asked):
        if kind == "review":
            return ok(judge(asked))
        return cut({"translations": {x: fixed[x] for x in asked}, "refusals": {}})
    rc, calls, writes, rep, log = run_case(s1, k, parallel=3)
    nw = rep.get("not_written", {})
    checks += [
        ("a cut-off repair reply fails the run", rc == 1),
        ("every key of a cut-off reply is named, as no usable reply",
         sorted(nw) == k and all(fate_kind(f) == NO_REPLY for f in nw.values())),
        ("a cut-off reply is reported as cut off", "cut off at the output limit" in log),
        ("a key with no usable reply is not written", not any(x in writes for x in k)),
        ("no request carries more than CHUNK keys", all(len(c[2]) <= 2 for c in calls)),
        ("a cut-off reply is asked again in halves",
         any(c[0] == "repair" and len(c[2]) == 1 for c in calls)),
    ]

    # 2. Cut off once, whole; the halves come back: reviewed, accepted and written.
    def s2(kind, model, asked):
        if kind == "review":
            return ok(judge(asked))
        if len(asked) > 1:
            return cut({"translations": {x: fixed[x] for x in asked}, "refusals": {}})
        return ok({"translations": {x: fixed[x] for x in asked}, "refusals": {}})
    rc, calls, writes, rep, log = run_case(s2, k[:4])
    checks += [
        ("a chunk whose halves come back passes", rc == 0),
        ("the halves' strings are reviewed and written", all(writes.get(x) == fixed[x] for x in k[:4])),
    ]

    # 3. A key every reply leaves out: named, never reported as a verdict, not written.
    def s3(kind, model, asked):
        if kind == "review":
            return ok(judge(asked))
        return ok({"translations": {x: fixed[x] for x in asked if x != k[1]}, "refusals": {}})
    rc, calls, writes, rep, log = run_case(s3, k[:2])
    fate = rep.get("not_written", {}).get(k[1], "")
    checks += [
        ("a key left out of every reply fails the run", rc == 1),
        ("a key left out of every reply is no usable reply, not rejected",
         fate_kind(fate) == NO_REPLY and "left this key out of its reply, twice" in fate),
        ("the key the reply did carry is written", writes.get(k[0]) == fixed[k[0]] and k[1] not in writes),
    ]

    # 4. A review reply that never parses: its keys are withheld and never sent to repair.
    def s4(kind, model, asked):
        if kind == "review":
            return ("I could not review these.", "stop") if k[2] in asked else ok(judge(asked))
        return ok({"translations": {x: fixed[x] for x in asked}, "refusals": {}})
    rc, calls, writes, rep, log = run_case(s4, k[:4])
    checks += [
        ("an unparseable review fails the run", rc == 1),
        ("an unreviewed key is named as unreviewed",
         fate_kind(rep.get("not_written", {}).get(k[2], "")) == UNREVIEWED),
        ("an unreviewed key is never sent to repair",
         not any(c[0] == "repair" and k[2] in c[2] for c in calls)),
        ("an unreviewed key is not written", k[2] not in writes),
        ("the keys reviewed beside it are still repaired and written", writes.get(k[0]) == fixed[k[0]]),
    ]

    # 5. A value still its English is repaired though the judge saw nothing; an allowed one is not.
    def s5(kind, model, asked):
        if kind == "review":
            return ok(judge(asked, stale=False))
        return ok({"translations": {x: fixed[x] for x in asked}, "refusals": {}})
    rc, calls, writes, rep, log = run_case(s5, ["selftest.same", "selftest.brand"])
    checks += [
        ("a value identical to its English is repaired whatever the judge said",
         rc == 0 and writes.get("selftest.same") == fixed["selftest.same"]),
        ("a value on the allowlist is not sent to repair",
         not any(c[0] == "repair" and "selftest.brand" in c[2] for c in calls)),
    ]

    # 6. A repair that hands back the English, with a reason: a named refusal, not written.
    def s6(kind, model, asked):
        if kind == "review":
            return ok(judge(asked, stale=False))
        return ok({"translations": {x: en_flat[x] for x in asked},
                   "refusals": {x: "Japanese software writes this in English" for x in asked}})
    rc, calls, writes, rep, log = run_case(s6, ["selftest.same"])
    fate = rep.get("not_written", {}).get("selftest.same", "")
    checks += [
        ("the English handed back by every rung fails the run", rc == 1),
        ("it is a named refusal, with the model's reason",
         fate_kind(fate) == REFUSED and "Japanese software writes this in English" in fate),
        ("the English is not written", "selftest.same" not in writes),
    ]

    # 7. The judge rejects every candidate: the one fate that is a verdict.
    def s7(kind, model, asked):
        if kind == "review":
            return ok(judge(asked, every=True))
        return ok({"translations": {x: fixed[x] for x in asked}, "refusals": {}})
    rc, calls, writes, rep, log = run_case(s7, k[:1])
    checks += [
        ("a candidate the judge rejects at every rung fails the run",
         rc == 1 and fate_kind(rep.get("not_written", {}).get(k[0], "")) == REJECTED),
        ("every repair rung was asked", len({c[1] for c in calls if c[0] == "repair"}) == len(LADDER[1:] or LADDER)),
    ]

    # 8. The translate lane: a drafter that returns English never gets it written.
    def s8(kind, model, asked):
        if kind == "translate":
            return ok({"translations": {x: en_flat[x] for x in asked}, "refusals": {}})
        return ok(judge(asked, stale=False))
    rc, calls, writes, rep, log = run_case(s8, ["selftest.same"], lane="translate")
    checks += [
        ("a draft that is still the English is escalated and the run fails",
         rc == 1 and "selftest.same" not in writes and "[FAIL-CLOSED] the ladder could not render" in log),
        ("every rung of the ladder was asked", len({c[1] for c in calls if c[0] == "translate"}) == len(LADDER)),
    ]

    # 10. The old word under English that no longer has it: repaired though the judge saw nothing.
    def s10(kind, model, asked):
        if kind == "review":
            return ok(judge(asked, stale=False))
        return ok({"translations": {x: fixed[x] for x in asked}, "refusals": {}})
    rc, calls, writes, rep, log = run_case(s10, [k[0], "selftest.node"])
    checks += [
        ("a value still saying node where the English says device is repaired whatever the judge said",
         rc == 0 and writes.get(k[0]) == fixed[k[0]] and rep.get("old_word_flagged") == [k[0]]),
        ("a value saying node where the English says node is not flagged",
         not any(c[0] == "repair" and "selftest.node" in c[2] for c in calls)),
    ]

    # 11. A repair model disputes the flag, handing the value back with a reason: the judge decides.
    def s11(kind, model, asked):
        if kind == "review":
            return ok(judge(asked, stale=False))
        return ok({"translations": {x: asked[x] for x in asked},
                   "refusals": {x: "here the word names the server, not this device" for x in asked}})
    rc, calls, writes, rep, log = run_case(s11, [k[0]])
    disputed = rep.get("old_word_disputed", {}).get(k[0], {})
    checks += [
        ("a disputed old-word flag goes to the judge, and its verdict stands",
         rc == 0 and disputed.get("judge") == "passed" and writes.get(k[0]) == shipped[k[0]]),
        ("the dispute is recorded with the model's reason",
         disputed.get("reason") == "here the word names the server, not this device"),
    ]

    # 12. A repair that keeps the old word is flagged again at every rung, judge or no judge.
    def s12(kind, model, asked):
        if kind == "review":
            return ok(judge(asked, stale=False))
        return ok({"translations": {x: asked[x] + "。" for x in asked}, "refusals": {}})
    rc, calls, writes, rep, log = run_case(s12, [k[0]])
    fate = rep.get("not_written", {}).get(k[0], "")
    checks += [
        ("a repair that keeps the old word fails the run, rejected by the rule",
         rc == 1 and fate_kind(fate) == REJECTED and "old word" in fate and k[0] not in writes),
    ]

    # 14. A repair that hands the value back unchanged and says nothing: a failed repair, not a dispute.
    def s14(kind, model, asked):
        if kind == "review":
            return ok(judge(asked, stale=False))
        return ok({"translations": {x: asked[x] for x in asked}, "refusals": {}})
    rc, calls, writes, rep, log = run_case(s14, [k[0]])
    checks += [
        ("a value handed back unchanged with no reason is still flagged, and fails the run",
         rc == 1 and fate_kind(rep.get("not_written", {}).get(k[0], "")) == REJECTED
         and not rep.get("old_word_disputed")),
    ]

    # 13. The old-word rule itself, on strings from the shipped bundles: each word and each exemption.
    flag = [  # (lang, value, English): flagged
        ("ja", "このノードの設定", "This device's settings"),
        ("ja", "エージェントが応答しませんでした", "The AI assistant did not answer"),
        ("de", "Dieser Serverknoten antwortet nicht", "This device is not answering"),
        ("tr", "ajanın kimliği", "the AI assistant's identity"),
        ("vi", "nút này chưa trả lời", "this device has not answered"),
        ("fa", "این گره پاسخ نداد", "this device did not answer"),
        ("zh", "本节点尚未提供此功能。", "This isn't available on this device yet."),
        # CIRISClient#560: an identifier no longer takes a space-free clause with it,
        ("zh", "委派图：此智能体委派出去的范围、授权时间戳、evidence_refs 以及撤回链。",
         "Delegation graph: scopes delegated to and from this AI assistant, with evidence refs."),
        # ta's loanword for node,
        ("ta", "உங்கள் நோடு சுய-நோக்கிலேயே இருக்கும்", "This device stays self-scoped"),
        # and "canonical" excuses one node word, not every one, where the English says device.
        ("ja", "このノードはカノニカルノードのアドレスを持っていません",
         "This device has no address for this canonical"),
    ]
    keep = [  # (lang, value, English): not flagged, and why
        ("ja", "ノードを再起動", "Restart the node"),                     # the English names a node
        ("ja", "カノニカルノード", "Canonical"),                           # elliptical for the canonical node
        ("de", "Niemand (CIRISAgent#1211).", "Nobody (CIRISAgent#1211)."),  # a name copied from the English
        ("pt", "Nós enviamos o convite", "We sent the invitation"),       # nós is also "we"
        ("tr", "Ajanda boş", "The agenda is empty"),                      # ajanda: agenda
        ("vi", "Nút này vẫn ở đây", "The button is here anyway"),         # nút: button
        ("ta", "இணைமுனைகளிடமிருந்து பயன்படுத்தல்", "Applying from peers"),  # இணைமுனை: peer
        ("fa", "کارگرهای CI و تعامل", "CI workers and interaction"),      # inside other words
        ("ar", "وكيل CIRIS", "CIRIS Proxy"),                              # proxy, not agent
        ("ja", "{node_id} を開く", "Open {node_id}"),                     # a placeholder is not a word
        ("fa", "پیش‌فرض سیستم‌عامل را برمی‌گزیند", "picks the OS default"),  # سیستم‌عامل: operating system
        ("zh", "运营者明确信任的对等节点。", "Peers explicitly trusted by the operator."),  # 对等节点: peer
        ("ko", "자리 잡은 캐노니컬 노드 — 그 노드에서 릴리스를 실행한 후",
         "a seated canonical — after it runs a release"),             # the canonical named again for "it"
        ("ta", "நோட்டிஃபிகேஷன் அமைப்புகள்", "Notification settings"),   # நோட்ட-: not the loan for node
    ]
    checks += [(f"the old-word rule flags {l} {v!r} under {e!r}", bool(old_words.stale(l, v, e)))
               for l, v, e in flag]
    checks += [(f"the old-word rule does not flag {l} {v!r} under {e!r}", not old_words.stale(l, v, e))
               for l, v, e in keep]

    # 9. A budget: past --max-spend, the run stops between languages and says so.
    rc, calls, writes, rep, log = run_case(s5, ["selftest.same"], langs=("fr", "ja"), max_spend=0.0)
    checks += [
        ("past --max-spend the run stops before the next language and fails",
         rc == 1 and rep.get("ja", {}).get("not_started") == "--max-spend reached"
         and "[refuse]" in log and "fr" in rep and "not_started" not in rep["fr"]),
    ]

    # 10. A 402 from OpenRouter: the run says what the provider said (how many
    # tokens the key can afford), and nothing else from the body: no dashboard
    # link, no key identifier, never the key. The priciest rung asks for no more
    # than a 40-key chunk needs, so its pre-authorized hold fits.
    import urllib.error
    secret = "sk-or-v1-selftest"
    key_id = "b717248200f653645fef8cac775ff1929e079b4c51d24bce1740023f855aa654"

    def http(code: int, body: Optional[str]) -> RuntimeError:
        raw = io.BytesIO(body.encode()) if body is not None else None
        return _http_error(urllib.error.HTTPError(
            "https://openrouter.ai", code, "Payment Required" if code == 402 else "Error", {}, raw),
            secret)

    said = json.dumps({"error": {
        "message": ("This request requires more credits, or fewer max_tokens. You requested "
                    "up to 64000 tokens, but can only afford 21000. To increase, visit "
                    f"https://openrouter.ai/workspaces/default/keys/{key_id} and adjust the "
                    f"key's weekly limit. Key {secret} (ref {key_id})."),
        "code": 402,
        "metadata": {"limit_source": "openrouter_key_limit", "scope": "key_limit",
                     "manage_url": f"https://openrouter.ai/workspaces/default/keys/{key_id}"}}})
    err = http(402, said)
    plain = http(402, json.dumps({"error": {"message": "Payment required.", "code": 402}}))
    silent = http(402, None)
    raw_html = http(402, f"<html>{secret} {key_id}</html>")
    busy = http(429, json.dumps({"error": {"message": "Rate limit exceeded.", "code": 429}}))
    opus = MAX_OUTPUT_TOKENS.get(_LADDERS["openrouter"][-1], 64000)
    checks += [
        ("an HTTP error carries the provider's message and code",
         "can only afford 21000" in str(err) and "(code 402)" in str(err)
         and str(err).startswith("HTTP Error 402")),
        ("an HTTP error never carries a link, a key identifier or the key",
         "://" not in str(err) and key_id not in str(err) and secret not in str(err)
         and "workspaces" not in str(err) and "manage_url" not in str(err)),
        ("an HTTP error whose body is not the provider's JSON logs the status alone",
         str(raw_html) == "HTTP Error 402: Payment Required"
         and str(silent) == "HTTP Error 402: Payment Required"),
        ("a 402 naming a credit or key limit is OutOfCredit, and no other error is",
         isinstance(err, OutOfCredit) and not isinstance(plain, OutOfCredit)
         and not isinstance(busy, OutOfCredit) and not isinstance(silent, OutOfCredit)),
        ("the last rung's output cap fits a 40-key chunk and no more",
         _LADDERS["openrouter"][-1] == "anthropic/claude-opus-5" and 16000 <= opus <= 32000),
    ]

    # 11. §3 reaches the prompts: placeholders move with the grammar, and a
    # terminology finding cites a row the glossary has (CIRISClient#527, ha).
    prompts = (SYSTEM_TRANSLATE, SYSTEM_REVIEW, SYSTEM_REPAIR)
    checks += [
        ("§3's placeholder-position rule is in every prompt",
         all("**Placeholders go where the grammar puts them.**" in t for t in prompts)),
        ("§3's glossary-row rule is in every prompt",
         all("**A terminology finding quotes its glossary row.**" in t for t in prompts)),
        ("no prompt forbids moving a placeholder",
         not any(re.search(r"\breorder\b", t) for t in prompts)),
    ]

    # 12. Out of credit: the run stops at once with one line. No halving, no
    # other language started, nothing written.
    def s15(kind, model, asked):
        raise OutOfCredit("HTTP Error 402: Payment Required — can only afford 21000. (code 402)")
    keys12 = [f"selftest.k{i}" for i in range(1, 6)]
    rc, calls, writes, rep, log = run_case(s15, keys12, langs=("fr", "ja"))
    rc2, calls2, _, rep2, _ = run_case(s15, sorted(en_flat), langs=("fr", "ja"), parallel=2)
    checks += [
        ("out of credit, the run sends no second request and fails",
         rc == 1 and len(calls) == 1 and not writes),
        ("out of credit, the run says so in one line",
         log.count("refused for lack of credit") == 1 and "[refuse] fr:" in log
         and "in two halves" not in log and "nothing was started for ja" in log),
        ("out of credit, the report names the language stopped and the one not started",
         "stopped" in rep.get("fr", {}) and rep.get("ja", {}).get("not_started") == "provider credit limit"),
        ("out of credit with requests in flight, nothing queued is started",
         rc2 == 1 and len(calls2) <= 2 and "stopped" in rep2.get("fr", {})),
    ]

    # 13. Unreviewed keys are counted as unreviewed, not as findings with a score.
    def s16(kind, model, asked):
        if kind == "review":
            return ok({})  # the judge read nothing
        return ok({"translations": {x: fixed[x] for x in asked}, "refusals": {}})
    rc, calls, writes, rep, log = run_case(s16, ["selftest.k1", "selftest.k2"])
    mixed = evaluate_summary("ja", {"a": [], "b": term, "c": [_unreviewed("no reply")]})[0]
    checks += [
        ("a language nobody reviewed reports 0 reviewed, N unreviewed, and no score",
         "0/0 reviewed key(s) with findings; 2 UNREVIEWED" in log and "MQM" not in
         next((x for x in log.splitlines() if x.startswith("[evaluate] ja: 0/0")), "MQM")
         and rep.get("unreviewed") == 2 and rep.get("flagged") == 0
         and rep.get("worst_score") is None and rc == 1 and not writes),
        ("a mixed language scores only the keys a review reached",
         mixed.startswith("[evaluate] ja: 1/2 reviewed key(s) with findings, worst MQM score ")
         and mixed.endswith("; 1 UNREVIEWED (no score: nobody read them)")),
    ]

    # 14. The preflight: the key's limit and what remains are printed, never the
    # key, and a run that could spend more than the key has left does not start.
    def s17(kind, model, asked):
        if kind == "review":
            return ok(judge(asked, stale=False))
        return ok({"translations": {x: fixed[x] for x in asked}, "refusals": {}})
    secret = "sk-or-v1-preflight-selftest"
    reply = {"label": secret[:12] + "...", "limit": 100, "usage": 95.5, "limit_remaining": 4.5,
             "is_free_tier": False}
    saved_key = os.environ.get("OPENROUTER_API_KEY")
    os.environ["OPENROUTER_API_KEY"] = secret
    try:
        low = run_case(s17, ["selftest.k1"], provider="openrouter", key_status=reply, max_spend=10)
        enough = run_case(s17, ["selftest.k1"], provider="openrouter",
                          key_status=dict(reply, limit_remaining=50.0), max_spend=10)
        unlimited = run_case(s17, ["selftest.k1"], provider="openrouter",
                             key_status=dict(reply, limit=None, limit_remaining=None), max_spend=10)
        unread = run_case(s17, ["selftest.k1"], provider="openrouter", key_status=None, max_spend=10)
    finally:
        if saved_key is None:
            os.environ.pop("OPENROUTER_API_KEY", None)
        else:
            os.environ["OPENROUTER_API_KEY"] = saved_key
    logs = low[4] + enough[4] + unlimited[4] + unread[4]
    checks += [
        ("the preflight prints the key's limit and what remains",
         "[preflight] key limit: $100.00; remaining: $4.50" in low[4]
         and "[preflight] key limit: $100.00; remaining: $50.00" in enough[4]),
        ("below --max-spend, the run does not start and makes no call",
         low[0] == 2 and not low[1] and "[refuse] the key has $4.50 left" in low[4]),
        ("with enough left, the run goes on", enough[0] == 0 and enough[1]),
        ("a key with no limit says so and goes on",
         "key limit: none set" in unlimited[4] and unlimited[0] == 0 and unlimited[1]),
        ("a reply that cannot be read is said, and the run goes on",
         "could not read the key's limit" in unread[4] and unread[0] == 0 and unread[1]),
        ("the preflight never prints the key or its label",
         secret not in logs and secret[:12] not in logs),
    ]

    # 15. --only-old-words selects by the old-word rule, and nothing else.
    en15 = {"selftest.a": "Restart this device", "selftest.b": "Restart this device",
            "selftest.c": "Restart the node", "prompts.x": "Restart this device"}
    ja15 = {"selftest.a": "このノードを再起動", "selftest.b": "このデバイスを再起動",
            "selftest.c": "ノードを再起動", "prompts.x": "このノードを再起動"}
    picked = old_words_by_language(en15, ["ja", "fr"], sorted(en15),
                                   values={"ja": ja15, "fr": {}})
    try:
        select([], ["ja"], only_missing=False, only_untranslated=True, only_old_words=True)
        both = False
    except SystemExit:
        both = True
    g15 = globals()
    stub = {"missing_by_language": lambda: (en15, {}), "target_languages": lambda: ["ja"],
            "old_words_by_language": lambda e, l, k, values=None: {"ja": ["by-old-words"]},
            "untranslated_by_language": lambda e, l, k: {"ja": ["by-untranslated"]}}
    kept15 = {k: g15[k] for k in stub}
    try:
        g15.update(stub)
        routed = (select([], ["ja"], only_missing=False, only_old_words=True)[1],
                  select([], ["ja"], only_missing=False, only_untranslated=True)[1])
    finally:
        g15.update(kept15)
    checks += [
        ("select() routes --only-old-words to the old-word rule, --only-untranslated to its own",
         routed == ({"ja": ["by-old-words"]}, {"ja": ["by-untranslated"]})),
        ("--only-old-words picks a value still saying node, and only that one",
         picked == {"ja": ["selftest.a"]}),
        ("--only-old-words and --only-untranslated are refused together", both),
    ]

    bad = [name for name, good in checks if not good]
    for name in bad:
        print(f"[FAIL] self-test: {name}")
    if bad:
        return 1
    print(f"[OK] self-test: {len(checks)} planted cases (cut-off, unparseable, left-out, "
          f"untranslated, old word, refused, rejected, over budget), no call made, nothing written")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--lane", choices=["translate", "evaluate", "repair"], default="translate",
                    help="where the run ENTERS the pipeline; it always flows "
                         "through the lanes after it")
    ap.add_argument("--keys", action="append", default=[], metavar="PATTERN",
                    help="fnmatch over flat dotted keys, repeatable. Without it "
                         "the selection is whatever is missing (diff-driven)")
    ap.add_argument("--lang", action="append", default=[], metavar="CODE",
                    help="restrict to these languages, repeatable (default: all 28)")
    ap.add_argument("--check", action="store_true",
                    help="report missing values and exit (1 if any)")
    ap.add_argument("--mode", choices=["fast", "batch"], default="fast")
    ap.add_argument("--max-keys", type=int, default=400,
                    help="refuse runs larger than this many key-values (default 400)")
    ap.add_argument("--overwrite", action="store_true",
                    help="translate lane: replace values that already exist (default: fill missing only, "
                         "and fail if a selected key was already present)")
    ap.add_argument("--dry-run", action="store_true",
                    help="plan and token estimate, no API call")
    ap.add_argument("--report", metavar="PATH", default=None,
                    help="write the MQM findings as JSON")
    ap.add_argument("--glossary-report", action="store_true",
                    help="term counts per language, then exit")
    ap.add_argument("--only-untranslated", action="store_true",
                    help="select only values still identical to their English that "
                         "localization/english_identical_allow.tsv does not excuse (what "
                         "packaging/check_english_fragments.py fails on); with --keys, only "
                         "among those keys")
    ap.add_argument("--only-old-words", action="store_true",
                    help="select only values that still say this language's word for node or "
                         "agent where the English names neither (localization/old_words.py); "
                         "with --keys, only among those keys")
    ap.add_argument("--max-spend", type=float, default=None, metavar="DOLLARS",
                    help="stop between languages once the run has spent more than this")
    ap.add_argument("--self-test", action="store_true",
                    help="plant every red path of the lanes (no call, no write) and exit")
    args = ap.parse_args()

    if args.self_test:
        return self_test()

    if args.glossary_report:
        cov = gloss.coverage()
        for code, n in sorted(cov.items()):
            print(f"  {code:>8}: {n:>4} term(s), "
                  f"{len(gloss.guidance(code))} prose section(s)")
        print(f"  total: {sum(cov.values())} pairs across {len(cov)} file(s)")
        return 0

    if args.check:
        _, missing = missing_by_language()
        if not missing:
            print("all languages at parity")
            return 0
        for lang, keys in sorted(missing.items()):
            print(f"{lang}: {len(keys)} missing — {', '.join(keys[:5])}"
                  + (" ..." if len(keys) > 5 else ""))
        return 1

    return run(args.lane, args.keys, args.lang, max_keys=args.max_keys,
               mode=args.mode, dry_run=args.dry_run,
               report_path=Path(args.report) if args.report else None,
               overwrite=args.overwrite, only_untranslated=args.only_untranslated,
               only_old_words=args.only_old_words,
               max_spend=args.max_spend)


if __name__ == "__main__":
    sys.exit(main())
