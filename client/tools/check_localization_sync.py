#!/usr/bin/env python3
"""Guard the CIRIS client localization bundles.

Adopted from the CIRISServer copy in the 0.5.185 three-way merge (see
client/VENDORING.md) — it supersedes the key-parity checker vendored from
CIRISAgent tools/dev: byte-identity across the four bundles, runtime
resolveKey semantics, placeholder parity, and a mutation self-test.

One adaptation for this repo: the Rust server source the server-id-* checks
scan lives in the CONSUMERS, not here. CI here passes ``--no-server-src`` to
DECLARE that absence — the checks report SKIP with the reason, never a silent
pass and never a false DEAD error. Run without the flag (e.g. from a CIRISServer
checkout) and the checks run exactly as upstream. The two mirrors that were
never under client/ (the agent's prompt bundle, the iOS substrate copy) remain
cross-repo obligations in evidence/blocked_upstream.tsv.

The client UI strings live in FOUR committed runtime bundles that MUST stay
byte-identical — one per platform loader (any that goes stale ships raw keys at
runtime):

  - client/shared/src/desktopMain/resources/localization/*.json   (CANONICAL)
  - client/desktopApp/src/main/resources/localization/*.json      (desktop pkg)
  - client/androidApp/src/main/assets/localization/*.json         (Android)
  - client/iosApp/iosApp/localization/*.json                      (iOS)

``en.json`` is the source of truth. The supported-language list is read from the
bundle ``manifest.json`` (never hardcoded).

WHY THIS FILE READS THE WAY IT DOES (CIRISServer#366)
-----------------------------------------------------
The previous revision printed ``OK: all locales at key parity`` over a bundle in
which 53 server-message ids were **dead in every language, including English** —
because it compared FLATTENED key sets, and flattening maps both the nested form
``{"admin": {"ttl": {"expired": …}}}`` and the flat form
``{"admin.ttl.expired": …}`` onto the same dotted string. To a key-set
comparison a flat key and a nested key are the same key. They are not the same
at runtime: ``LocalizationManager.resolveKey`` ALWAYS splits on ``.`` and walks
nested objects, and never tries an exact top-level match, so a flat dotted key
resolves to null — and the English fallback failed identically, because en.json
carried the same flat shape. The strings were present, byte-identical across all
four bundles, and completely dead. The instrument could not see the defect it
was pointed at. (Data fixed in 26605b5; this guard is why it cannot recur.)

So every check here is written against the RUNTIME semantics, not against a
convenient normal form, and every check reports the size of what it examined —
a zero finding is only evidence when the denominator is non-zero. A check whose
denominator is zero is itself an error.

The checks, two severities:

  ERROR (exit 1 — blocks CI):
    json-validity      every *.json in all four bundles parses.
    bundle-mirror      the four bundles carry identical file sets and every
                       file is byte-identical to canonical.
    manifest-coverage  every manifest language has a file, and every locale
                       file is listed in the manifest.
    reference-coverage every literal key passed to localizedString("…") /
                       getString("…") in commonMain Kotlin RESOLVES in en.json
                       under resolveKey semantics (undefined -> renders raw).
    key-resolvability  every leaf address in every locale file is reachable by
                       a faithful port of resolveKey — i.e. no flat dotted keys,
                       in any language. This is the #366 check.
    placeholder-parity a translated value carries exactly the placeholders of
                       its en.json source ({named}, ${…}, {0}, %s, %1$s).
                       Corruption, not lag: "{cont}" renders literally.
    server-id-plain-words
                       every sentence the server can answer with, and a person
                       can meet in this app, is written for the person.

  WARNING (exit 0 by default; exit 1 under --strict):
    translation-drift  a locale missing en.json keys, or carrying empty values,
                       or carrying keys en.json does not have. Missing
                       translations fall back to English by design, so this
                       informs rather than blocks — it is what the ``localize-ui``
                       Claude workflow fixes.

Usage:
    python3 client/tools/check_localization_sync.py            # ERRORs block
    python3 client/tools/check_localization_sync.py --strict   # drift blocks too
    python3 client/tools/check_localization_sync.py --self-test # mutation-verify

``--self-test`` builds a synthetic bundle in a temp dir, breaks it one way at a
time, and asserts each check fires with a message naming the break. It is the
answer to "this gate has never been shown able to fail" — CI runs it before the
real check, so the gate proves it can fail on every run.

Exit codes:
    0 - no errors (and no warnings under --strict; all mutations caught under
        --self-test)
    1 - at least one error (or any warning under --strict, or an uncaught
        mutation under --self-test)
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import sys
import tempfile
from pathlib import Path
from typing import Any, Dict, List, NamedTuple, Optional, Sequence, Tuple

# Repo root: this file lives at <root>/client/tools/check_localization_sync.py
REPO_ROOT = Path(__file__).resolve().parents[2]

# Every COMMITTED runtime localization bundle. The first is canonical; ALL the
# others are platform packaging/runtime copies that must mirror it byte-for-byte
# — desktop (JVM), Android (assets), AND iOS (bundle). The Android + iOS loaders
# read their own committed copies (LocalizationResourceLoader.{android,ios}.kt),
# so leaving them out of the guard let them ship stale and render raw keys
# (Codex review, PR #40). The untracked iosApp/Resources/app copy is a build
# artifact and is intentionally excluded.
CANONICAL_BUNDLE = "client/shared/src/desktopMain/resources/localization"
MIRROR_BUNDLES: Tuple[str, ...] = (
    CANONICAL_BUNDLE,
    "client/desktopApp/src/main/resources/localization",
    "client/androidApp/src/main/assets/localization",
    "client/iosApp/iosApp/localization",
)

# Kotlin source set whose literal string keys must resolve against en.json.
COMMON_MAIN = "client/shared/src/commonMain"

# The OTHER emitter of localization keys: the Rust server. Operator surfaces
# never send a sentence — they send ``{id, text}``, an id a UI resolves in the
# reader's language plus the English source to fall back to (operator_surface.rs
# SOURCE_LOCALE). Those ids are localization keys with no Kotlin call site, so
# the commonMain scan below cannot see a single one of them; a guard that checks
# only Kotlin has never looked at the surface #366 was actually about.
SERVER_SRC = "src"

# Set by ``--server-src``. Each entry is a checkout that CONTAINS the Rust
# sources emitting localized message ids — CIRISServer, and CIRISAgent when it
# grows its own.
#
# WHY THIS IS A POINTER AND NOT A SKIP. CIRISClient owns the localization
# BUNDLES; the code that emits ids into them lives in the consumers. That is a
# fact about where files sit, not permission to stop checking: the sources are
# public and one checkout away, and a guard that declares them "somebody else's
# CI" is a guard reporting green over a denominator of zero. So the absence is
# not declarable any more — say WHERE the emitters are, or fail and be told to.
EMITTER_ROOTS: Tuple[Path, ...] = ()

# The ONE tree ``EMITTER_ROOTS`` describes — set beside it, never separately.
#
# Without this the pointer is global, and the self-test's SYNTHETIC fixtures
# start reporting the real server's 303 ids instead of their own single planted
# one. The mutation that DELETES a fixture's ``src/`` to prove a zero
# denominator is caught would then quietly scan CIRISServer and pass. Fixtures
# must be hermetic; a fixture tree is never the tree the CLI was pointed at, so
# comparing roots is what makes them so.
EMITTER_FOR_ROOT: Optional[Path] = None

# localizedString("key" …) / getString("key" …) — capture the literal first arg.
# ``[^"$\\]`` rejects interpolated keys ("mobile.foo_${x}") which can't be
# checked statically; those are skipped, not failed.
_KEY_CALL = re.compile(r'(?:localizedString|getString)\(\s*"([^"$\\]+)"')

# A server-emitted localizable string is an ``(id, english_text)`` literal pair,
# whatever helper wraps it — ``m(id, text)`` (admin_ops.rs, mesh_config_surface.rs),
# ``refusal(code, token, id, text)`` (admin_ops.rs), or a bare ``Msg`` tuple
# (operator_surface.rs). Matching the PAIR rather than one helper name is what
# makes this scan cover all three; requiring a space in the text is what keeps it
# from matching adjacent unrelated literals.
# The FULL Rust string literal, including escapes and `\`-line-continuations.
#
# The previous pattern was `"([^"\\]{0,80})` — it stopped at the first backslash,
# and EVERY operator string in this codebase is `\`-continued by rustfmt. So it
# captured only the first physical line, silently, and a bulk import built from
# it wrote 55 ids into en.json truncated mid-word at ~80 chars. The cut landed on
# the load-bearing clause every time: `root_absent` lost "...is filed where no
# fold will ever count it" (the remedy), `withhold_class.fault` lost "it is this
# node's fault to fix" (the limiting sense).
#
# No check caught it, because until `check_server_id_text_matches_source` below
# NOTHING compared VALUES — only key sets and placeholders. A truncated value has
# the right key and the right (zero) placeholders.
_SERVER_MSG = re.compile(
    r'"([a-z][a-z0-9_]*(?:\.[a-z0-9_]+)+)"\s*,\s*"((?:[^"\\]|\\.)*)"', re.S
)


def _without_test_modules(text: str) -> str:
    r"""Blank out every ``#[cfg(test)]`` item so test fixtures are not mistaken
    for server-emitted message ids.

    A test's ``Warning::error("t.reduced", "a plane is shed")`` has exactly the
    shape this scanner hunts for, and the scanner had no idea it was reading a
    fixture. `src/degradation.rs` produced FIVE such phantoms on first contact
    — ids no server will ever emit, demanding en.json entries that would put
    test strings into the shipped product bundle in 29 languages.

    That is the sibling of the #461 class: the id set was wrong, and being
    wrong in the direction of MORE findings is what made it look like
    diligence. A check that invents work is trusted exactly as long as it takes
    someone to look at one finding.

    Brace-matched rather than regex'd, because a test module is nested and the
    literals inside it contain braces of their own. Replaced with newlines, not
    deleted, so reported line numbers elsewhere stay honest.
    """
    out = list(text)
    i = 0
    marker = "#[cfg(test)]"
    while (i := text.find(marker, i)) != -1:
        # Find this item's opening brace, then its matching close. Anything
        # before the brace (`mod tests`, attributes) is inert either way.
        # **A brace-less item ends at its SEMICOLON, not at the next `{`.**
        #
        # `#[cfg(test)] use foo::bar;` / `const N: usize = 3;` / a type alias
        # are all valid, and searching blindly for `{` skips the semicolon and
        # adopts the opening brace of the NEXT — production — item. The matcher
        # then blanks that item, so a real server-emitted id silently
        # disappears from both coverage checks. Verified: `#[cfg(test)] use
        # foo::bar;` ate the emission after it.
        brace = _attributed_item_body(text, i)
        if brace is None:
            # Brace-less item: the attribute and its item are stripped, and the
            # scan resumes after the semicolon.
            semi = text.find(";", i)
            if semi == -1:
                break
            for k in range(i, semi + 1):
                if out[k] != "\n":
                    out[k] = " "
            i = semi + 1
            continue
        # `block_depth`, not a boolean: RUST BLOCK COMMENTS NEST (codex review,
        # PR #483). `/* outer /* inner */ } still outer */` exits at the first
        # `*/` with a flag, so the brace after it is counted as syntax — which
        # terminates the matcher early (test ids survive) or, with `{`, runs it
        # past the module and blanks production emissions.
        depth, j, in_str, in_line_comment, block_depth, esc = 0, brace, False, False, 0, False
        while j < len(text):
            c = text[j]
            if esc:
                esc = False
            elif c == "\\" and in_str:
                esc = True
            elif in_line_comment:
                if c == "\n":
                    in_line_comment = False
            elif block_depth:
                if text[j : j + 2] == "/*":
                    block_depth += 1
                    j += 2
                    continue
                if text[j : j + 2] == "*/":
                    block_depth -= 1
                    j += 2
                    continue
            elif in_str:
                if c == '"':
                    in_str = False
            elif c == '"':
                in_str = True
            elif c == "r" and (raw := _raw_string_end(text, j)) is not None:
                # A RAW string (`r"..."`, `r#"..."#`). Its content may hold bare
                # quotes AND braces, and the ordinary string state machine flips
                # out of the string at the first inner quote and then counts the
                # braces after it as syntax. Measured both ways: `r#"a" } "#`
                # stops the matcher early (phantom survives) and `r#"a" { "#`
                # runs it past the module and eats the production emission
                # after it. Skipped whole.
                j = raw + 1
                continue
            elif c == "'":
                # A CHAR LITERAL or a LIFETIME, and they must be told apart.
                #
                # `'{'` and `'}'` are braces that must NOT count, and getting
                # this wrong is not cosmetic: `'{'` inside a test module runs
                # the matcher past the module's real end and blanks every
                # production emission site after it — which reads as "no
                # findings" and is indistinguishable from a clean file.
                #
                # A lifetime (`&'static str`, `MutexGuard<'static, ()>`) has no
                # closing quote, so treating every apostrophe as opening a char
                # literal is the mirror failure. Only a genuine literal is
                # skipped; a lifetime tick is simply ignored.
                end = _char_literal_end(text, j)
                if end is not None:
                    j = end + 1
                    continue
            elif text[j : j + 2] == "//":
                in_line_comment = True
            elif text[j : j + 2] == "/*":
                block_depth = 1
                j += 2
                continue
            elif c == "{":
                depth += 1
            elif c == "}":
                depth -= 1
                if depth == 0:
                    break
            j += 1
        for k in range(i, min(j + 1, len(text))):
            if out[k] != "\n":
                out[k] = " "
        i = j + 1
    return "".join(out)


def _attributed_item_body(text: str, attr_start: int) -> "int | None":
    """Index of the `{` opening the body of the item attributed at `attr_start`.

    `None` when the item has NO body (`use`, `const`, `static`, a type alias) —
    those end at a top-level semicolon, and treating the next item's `{` as
    theirs is how a production emission site gets blanked.

    Decided by which comes first at NESTING DEPTH ZERO, skipping the attribute's
    own brackets and any string content, so `#[cfg(test)] const S: &str = "a {";`
    is still recognised as brace-less.
    """
    j = attr_start
    depth_brack = 0
    in_str = False
    esc = False
    while j < len(text):
        c = text[j]
        if esc:
            esc = False
        elif c == "\\" and in_str:
            esc = True
        elif in_str:
            if c == '"':
                in_str = False
        elif c == "r" and _raw_string_end(text, j) is not None:
            j = _raw_string_end(text, j) + 1
            continue
        elif c == '"':
            in_str = True
        elif text[j : j + 2] == "//":
            # A COMMENT between the attribute and its item. `#[cfg(test)]
            # // uses { syntax` followed by a `const` made the comment's brace
            # the item's body, and the matcher then blanked the following
            # PRODUCTION function (codex review, PR #483).
            nl = text.find("\n", j)
            j = len(text) if nl == -1 else nl
            continue
        elif text[j : j + 2] == "/*":
            # Nested, same as above.
            depth_c, k = 1, j + 2
            while k < len(text) and depth_c:
                if text[k : k + 2] == "/*":
                    depth_c += 1
                    k += 2
                    continue
                if text[k : k + 2] == "*/":
                    depth_c -= 1
                    k += 2
                    continue
                k += 1
            j = k
            continue
        elif c == "[":
            depth_brack += 1
        elif c == "]":
            depth_brack -= 1
        elif depth_brack == 0:
            if c == "{":
                return j
            if c == ";":
                return None
        j += 1
    return None


def _raw_string_end(text: str, start: int) -> "int | None":
    """Index of the final `"` of a Rust raw string starting at `text[start]`.

    `None` if `text[start]` does not begin one. Recognises `r"..."` and
    `r#*"..."#*`, matching the closing delimiter to the SAME number of hashes —
    which is what lets a raw string legally contain `"#` sequences.
    """
    if text[start] != "r":
        return None
    k = start + 1
    hashes = 0
    while k < len(text) and text[k] == "#":
        hashes += 1
        k += 1
    if k >= len(text) or text[k] != '"':
        return None
    closer = '"' + "#" * hashes
    end = text.find(closer, k + 1)
    if end == -1:
        return None
    return end + len(closer) - 1


def _char_literal_end(text: str, start: int) -> "int | None":
    r"""Index of the closing quote if `text[start]` opens a Rust char literal.

    `None` means the apostrophe is a LIFETIME or label tick, which closes
    nothing and must be stepped over rather than tracked.

    Handles the escape forms whose payload can itself contain braces —
    `'\u{7d}'` is a right brace written three ways from Sunday — by scanning to
    the terminating quote rather than assuming a fixed width. Bounded, so a
    malformed literal cannot send the scan to EOF.
    """
    if text[start] != "'":
        return None
    k = start + 1
    if k >= len(text):
        return None
    if text[k] == "\\":
        limit = min(len(text), start + 12)
        k += 1
        while k < limit:
            if text[k] == "'":
                return k
            k += 1
        return None
    # A plain char literal is exactly one character wide.
    if k + 1 < len(text) and text[k + 1] == "'":
        return k + 1
    return None


# The SAME id position, but with a COMPUTED text — `format!(...)` rather than a
# literal. `_SERVER_MSG` cannot see these, so every server-id check silently
# excluded them and the denominator overstated coverage (codex review, PR #483).
#
# Observed live: `mesh_config.refusal.store_unavailable` is emitted as
# `err(status, "store_unavailable", "mesh_config.refusal.store_unavailable",
# format!("The substrate could not be read: {e}"))` and is ABSENT from en.json —
# so it renders the server's English in all 29 languages while the guard
# reported all 241 examined ids covered.
#
# The id is extracted from both shapes; the exact SOURCE-TEXT comparison stays
# restricted to the literal shape, because a `format!` template is not a string
# this checker can evaluate.
_SERVER_MSG_ID_FORMATTED = re.compile(
    r'"([a-z][a-z0-9_]*(?:\.[a-z0-9_]+)+)"\s*,\s*format!\s*\(', re.S
)


# **THE ID, WHATEVER FOLLOWS IT.**
#
# The two patterns above key on the TEXT — a literal, or a `format!`. An
# emission whose text is any other expression matched neither, so its id was
# excluded from every server-id check and removing its bundle entry left the
# strict gate green (codex review, PR #483). Live at the time:
# `auth.oauth.provider_unavailable` (followed by `&e.message()`) and
# `accord.duty.holder_custody` (followed by a bound `msg`).
#
# So ids are also taken from ARGUMENT POSITION in a call to one of the emitter
# helpers, whatever the remaining arguments look like. The helper list is
# derived from the source rather than guessed — these are the five identifiers
# that actually enclose dotted-id literals in `src/`, and the alternative,
# "any dotted literal followed by a comma", sweeps in hostnames
# (`accounts.google.com`), filenames (`libykcs11.dll`) and machine-only
# degradation CODES, which are a different contract entirely.
_SERVER_EMITTERS = re.compile(r"\b(?:m|err|msg|refuse|refusal|browser_refusal)\s*\(")
_DOTTED_ID = re.compile(r'"([a-z][a-z0-9_]*(?:\.[a-z0-9_]+)+)"')


def _emitter_call_ids(text: str) -> List[str]:
    """Dotted-id literals appearing as arguments to an emitter helper."""
    out: List[str] = []
    for call in _SERVER_EMITTERS.finditer(text):
        depth, j = 0, call.end() - 1
        while j < len(text):
            c = text[j]
            if c == "(":
                depth += 1
            elif c == ")":
                depth -= 1
                if depth == 0:
                    break
            j += 1
        out.extend(x.group(1) for x in _DOTTED_ID.finditer(text[call.end() : j]))
    return out


def _rust_unescape(raw: str) -> str:
    r"""Resolve a Rust string literal body, including `\`-line-continuations.

    A backslash followed by a newline eats the newline AND the leading
    whitespace of the next line — that is what makes the multi-line literals in
    `src/operator_surface.rs` a single sentence rather than a ragged one.
    """
    out, i = [], 0
    simple = {"n": "\n", "t": "\t", "r": "\r", "\\": "\\", '"': '"', "'": "'"}
    while i < len(raw):
        if raw[i] == "\\" and i + 1 < len(raw):
            nxt = raw[i + 1]
            if nxt == "\n":
                i += 2
                while i < len(raw) and raw[i] in " \t":
                    i += 1
                continue
            out.append(simple.get(nxt, nxt))
            i += 2
            continue
        out.append(raw[i])
        i += 1
    return "".join(out)

# Per-file bookkeeping subtree (translator, review_status, native_name, …) —
# legitimately varies between locales and is never a UI key, so it's excluded
# from every key-set comparison.
_IGNORED_ROOTS = ("_meta",)

# Runtime interpolation tokens that MUST survive translation verbatim:
#   {named}       — LocalizationManager named-brace params ({count}, {provider}…)
#   ${...}        — Kotlin/template interpolation
#   {0} {1}       — indexed
#   %s %d %1$s    — printf-style
_PLACEHOLDER = re.compile(r"\$\{[^}]*\}|\{[A-Za-z0-9_]+\}|%[0-9]*\$?[sd]")


# ===========================================================================
# Bundle primitives — all written against runtime (resolveKey) semantics
# ===========================================================================


def load_json(path: Path) -> Any:
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def flat_values(obj: dict, prefix: str = "", top: bool = True) -> Dict[str, Any]:
    """Map every leaf of a localization dict to its dotted ADDRESS -> value.

    Note this is address-space only: it deliberately CANNOT distinguish the
    nested form from the flat dotted form — that blindness is exactly what made
    the old key-parity check green over #366. Anything that depends on the
    distinction must go through :func:`resolve_key`.
    """
    out: Dict[str, Any] = {}
    for k, v in obj.items():
        if top and k in _IGNORED_ROOTS:
            continue
        key = f"{prefix}.{k}" if prefix else k
        if isinstance(v, dict):
            out.update(flat_values(v, key, False))
        else:
            out[key] = v
    return out


def resolve_key(obj: dict, key: str) -> Optional[str]:
    """Faithful port of ``LocalizationManager.resolveKey``
    (client/shared/src/commonMain/…/localization/LocalizationManager.kt:296).

    The Kotlin::

        val parts = key.split(".")
        var current: JsonElement = obj
        for (part in parts) {
            current = when (current) {
                is JsonObject -> current[part] ?: return null
                else -> return null
            }
        }
        return when (current) { is JsonPrimitive -> current.contentOrNull; else -> null }

    Note what it does NOT do: it never falls back to an exact top-level match.
    That is the whole of CIRISServer#366 — a flat dotted key is unreachable, and
    the English fallback path uses this same function, so a flat key in en.json
    is dead for every reader in every language.

    Ports of the leaf cases: JsonPrimitive (string/number/bool) resolves; JSON
    null, arrays and objects do not. Keep this function in step with the Kotlin
    — it is the definition of "this key works at runtime".
    """
    cur: Any = obj
    for part in key.split("."):
        if isinstance(cur, dict) and part in cur:
            cur = cur[part]
        else:
            return None
    if isinstance(cur, bool) or isinstance(cur, (str, int, float)):
        return str(cur)
    return None


def manifest_languages(bundle: Path) -> List[str]:
    """Read the supported-language list from the bundle manifest (source of truth)."""
    manifest = load_json(bundle / "manifest.json")
    langs = manifest.get("languages")
    if isinstance(langs, dict):
        return list(langs.keys())
    if isinstance(langs, list):
        return [x.get("code") if isinstance(x, dict) else x for x in langs]
    raise ValueError("could not read 'languages' from manifest.json")


def locale_files(bundle: Path) -> List[Path]:
    return sorted(p for p in bundle.glob("*.json") if p.name != "manifest.json")


# ===========================================================================
# Checks. Each returns (messages, examined) — ``examined`` is the denominator
# the check actually looked at, so "0 findings" can be told apart from "the
# instrument looked at nothing" (CIRISServer#366, and the health-check grep in
# FSD/RCA_INGEST_REJECTION_2026-08-05.md that matched 0 of 25,927 warnings).
# ===========================================================================

Result = Tuple[List[str], int]


def check_json_validity(root: Path) -> Result:
    msgs: List[str] = []
    examined = 0
    for b in MIRROR_BUNDLES:
        bundle = root / b
        if not bundle.exists():
            msgs.append(f"bundle dir missing: {b}")
            continue
        for f in sorted(bundle.glob("*.json")):
            examined += 1
            try:
                doc = load_json(f)
            except Exception as e:  # noqa: BLE001 - report any parse failure
                msgs.append(f"invalid JSON: {f.relative_to(root)}: {e}")
                continue
            if not isinstance(doc, dict):
                msgs.append(f"not a JSON object: {f.relative_to(root)}")
    return msgs, examined


def check_bundle_mirror(root: Path) -> Result:
    """Every one of the four runtime bundles must be byte-identical to canonical."""
    msgs: List[str] = []
    canonical = root / MIRROR_BUNDLES[0]
    if not canonical.exists():
        return [f"canonical bundle missing: {MIRROR_BUNDLES[0]}"], 0
    canonical_files = {p.name for p in canonical.glob("*.json")}
    examined = 0

    for b in MIRROR_BUNDLES[1:]:
        other = root / b
        if not other.exists():
            msgs.append(f"mirror bundle missing: {b}")
            continue
        other_files = {p.name for p in other.glob("*.json")}
        for f in sorted(canonical_files - other_files):
            msgs.append(f"{b}: missing file present in canonical: {f}")
        for f in sorted(other_files - canonical_files):
            msgs.append(f"{b}: extra file not in canonical: {f}")
        for f in sorted(canonical_files & other_files):
            examined += 1
            if (canonical / f).read_bytes() != (other / f).read_bytes():
                msgs.append(
                    f"{b}/{f} differs from {MIRROR_BUNDLES[0]}/{f} "
                    f"(all {len(MIRROR_BUNDLES)} runtime bundles must be byte-identical)"
                )
    return msgs, examined


def check_manifest_coverage(root: Path, langs: Sequence[str]) -> Result:
    """The manifest and the shipped locale files must name the same set."""
    canonical = root / MIRROR_BUNDLES[0]
    present = {p.stem for p in locale_files(canonical)}
    listed = set(langs)
    msgs = [f"manifest lists '{c}' but {c}.json is missing from canonical" for c in sorted(listed - present)]
    msgs += [f"{c}.json ships in canonical but the manifest does not list '{c}'" for c in sorted(present - listed)]
    return msgs, len(listed | present)


def referenced_keys(root: Path) -> Dict[str, Path]:
    """Map each statically-extractable localization key -> first Kotlin call site."""
    keys: Dict[str, Path] = {}
    common = root / COMMON_MAIN
    if not common.exists():
        return keys
    for kt in sorted(common.rglob("*.kt")):
        text = kt.read_text(encoding="utf-8")
        for m in _KEY_CALL.finditer(text):
            keys.setdefault(m.group(1), kt.relative_to(root))
    return keys


def check_reference_coverage(root: Path, en: dict) -> Result:
    """Every literal key in commonMain must RESOLVE in en.json (not merely exist
    in its flattened address space — see the module docstring)."""
    msgs: List[str] = []
    refs = referenced_keys(root)
    unresolved = sorted((k, p) for k, p in refs.items() if resolve_key(en, k) is None)
    if unresolved:
        msgs.append(
            f"{len(unresolved)} key(s) referenced in commonMain do not resolve in "
            f"en.json (they render RAW on every platform):"
        )
        for key, site in unresolved:
            msgs.append(f"    - {key}    ({site})")
    return msgs, len(refs)


def _emitter_src_dirs(root: Path) -> List[Tuple[Path, Path]]:
    """Every Rust tree to scan, as (src_dir, path_label_base).

    ``--server-src`` wins for the tree the CLI was pointed at, and ONLY that
    tree ([EMITTER_FOR_ROOT]). Each argument may be a checkout root (its
    ``src/`` is used) or a source directory itself, so both
    ``--server-src ~/CIRISServer`` and ``--server-src ~/CIRISServer/src`` mean
    the same thing. Everything else — a fixture tree, and a CIRISServer
    checkout running this file in place — falls back to ``<root>/src``, which
    is what keeps the tool byte-identical in its home repo.
    """
    if EMITTER_FOR_ROOT is None or root.resolve() != EMITTER_FOR_ROOT:
        src = root / SERVER_SRC
        return [(src, root)] if src.is_dir() else []

    found: List[Tuple[Path, Path]] = []
    for raw in EMITTER_ROOTS:
        base = Path(raw).expanduser().resolve()
        src = base / SERVER_SRC if (base / SERVER_SRC).is_dir() else base
        if src.is_dir():
            found.append((src, base))
    if found:
        return found
    src = root / SERVER_SRC
    return [(src, root)] if src.is_dir() else []


def _emitter_files(root: Path) -> List[Tuple[Path, Path]]:
    """(file, label) for every ``*.rs`` under every emitter tree.

    The label disambiguates when more than one checkout is scanned — an id
    reported against ``src/health.rs`` is not actionable if two repos both have
    one.
    """
    dirs = _emitter_src_dirs(root)
    multi = len(dirs) > 1 or bool(EMITTER_ROOTS)
    out: List[Tuple[Path, Path]] = []
    for src, base in dirs:
        for rs in sorted(src.rglob("*.rs")):
            rel = rs.relative_to(base)
            out.append((rs, Path(base.name) / rel if multi else rel))
    return out


def server_message_ids(root: Path) -> Dict[str, Path]:
    """Map each server-emitted message id -> first Rust emission site."""
    ids: Dict[str, Path] = {}
    for rs, label in _emitter_files(root):
        text = _without_test_modules(rs.read_text(encoding="utf-8"))
        for m in _SERVER_MSG.finditer(text):
            if " " not in m.group(2):
                continue  # not an English sentence — not an (id, text) pair
            ids.setdefault(m.group(1), label)
        # Same id position, computed text. See `_SERVER_MSG_ID_FORMATTED`.
        for m in _SERVER_MSG_ID_FORMATTED.finditer(text):
            ids.setdefault(m.group(1), label)
        # Same id position, ANY following expression. See `_emitter_call_ids`.
        for mid in _emitter_call_ids(text):
            ids.setdefault(mid, label)
    return ids


def check_server_ids_resolvable(root: Path, en: dict, ids: Dict[str, Path]) -> Result:
    """ERROR: a server-emitted id that en.json DEFINES must be reachable.

    Present-but-unreachable is strictly worse than absent: the bundle claims the
    string is localized, every mirror agrees, and the lookup still returns null.
    That is the 0c728b1 failure exactly.
    """
    en_addrs = set(flat_values(en))
    bad = sorted(i for i in ids if i in en_addrs and resolve_key(en, i) is None)
    msgs = [
        f"{len(bad)} server-emitted id(s) are DEFINED in en.json but unreachable by resolveKey "
        f"({', '.join(bad[:3])}{'…' if len(bad) > 3 else ''})"
    ] if bad else []
    return msgs, len(ids)


def server_message_texts(root: Path) -> Dict[str, str]:
    """Map each server-emitted message id -> its FULL English text from Rust."""
    out: Dict[str, str] = {}
    for mid, texts in _server_message_texts_all(root).items():
        out[mid] = texts[0]
    return out


def _server_message_texts_all(root: Path) -> Dict[str, List[str]]:
    """Map each id -> EVERY distinct English text emitted under it, in file order.

    Plural on purpose. `setdefault` kept only the first, so an id emitted with
    two different texts passed `server-id-text` against whichever one happened
    to come first in file order, while the OTHER endpoint rendered a
    translation of a sentence it does not say (codex review, PR #483).
    """
    out: Dict[str, List[str]] = {}
    for rs, _label in _emitter_files(root):
        text = _without_test_modules(rs.read_text(encoding="utf-8"))
        for m in _SERVER_MSG.finditer(text):
            txt = _rust_unescape(m.group(2))
            if " " not in txt:
                continue
            seen = out.setdefault(m.group(1), [])
            if txt not in seen:
                seen.append(txt)
    return out


# **ENUMERATED DEBT, NOT AN EXEMPTION.**
#
# Broadening id extraction to the `format!`-texted shape (see
# `_SERVER_MSG_ID_FORMATTED`) revealed 13 ids that have NEVER had an en.json
# entry and therefore render the server's English in all 29 languages. They are
# real, they predate this checker being able to see them, and fixing them means
# writing 29 translations apiece — the `localize-ui` workflow, tracked in
# CIRISServer#484.
#
# Listing them here rather than weakening the check keeps three properties:
#   * a NEW uncovered id still fails, so the debt cannot grow;
#   * the debt is enumerated in source, so it cannot be forgotten;
#   * an id that GETS covered must be removed from this list — the check below
#     fails on a stale entry — so the list can only shrink.
#
# WHEN ADDING HERE IS LEGITIMATE, AND WHEN IT IS NOT.
#
# Legitimate: an operator-facing sentence that was previously emitted as BARE
# ENGLISH PROSE with no id at all is given one. That is strictly better for the
# reader — the client can resolve the key the moment a translation lands, where
# before there was nothing to resolve — and this list is the mechanism that
# keeps it visible until then.
#
# Not legitimate: silencing a NEW uncovered id that could simply be translated,
# or one whose only problem is that nobody has run `localize-ui`. Add the
# en.json entry and the 29 bundles instead.
#
# The three `operator.store.*_not_measured` ids below are the first kind: they
# replaced hardcoded English in the `not_measured` block of
# `src/operator_surface.rs`, on a surface that advertises `source_locale` and
# could not honour it.
# Empty at the 0.6 pin: every id that stood here (chat.community_shape_conflict, the dismissal split, mesh_config.refusal.*,
# operator.store.*_not_measured, trust_root.*) is no longer emitted by the 0.6 server. The list can only shrink; a NEW uncovered id fails.
KNOWN_UNLOCALIZED: Tuple[str, ...] = (
    # 0.7.11 and 0.7.12: routes this app doesn't call, so no screen of it draws their refusals. An AI assistant that runs on
    # several of its owner's devices is joined and ended by the assistant's own program (`/v1/self/agents/.../places`):
    "agent_places.failed", "agent_places.first_place", "agent_places.has_places", "agent_places.itself_a_place",
    "agent_places.keep_required", "agent_places.no_agent_here", "agent_places.not_a_place", "agent_places.not_counted",
    "agent_places.not_yours", "agent_places.place_of_another", "agent_places.sign_elsewhere", "agent_places.waiting",
    # The app offers nobody a second moderator yet (`rooms/moderators.rs`); when it does, its card brings these sentences:
    "community.moderates_already", "community.no_moderators_in_a_chat", "community.no_such_offer",
    "community.not_a_moderator", "community.offered_already",
    # Only a body the app never sends: it passes on the cursor the device gave it, and one of the two words for who may ask.
    # The server's text for them is not one sentence either (it says which member was wrong, or what the parser said):
    "contacts.bad_page", "contacts.bad_request_settings",
    # 0.7.10. The last way in has the page's own sentence (mobile.signin_ways_last); a sign-in that is gone already is said as a
    # plain refusal and the list is read again; the app names no account and sends no list of what it shows that can't be read:
    "auth.oauth.link_last_way_in", "auth.oauth.link_unknown", "auth.remember.no_such_account", "call.bad_shows",
    # 0.7.2 (CIRISServer next/0.7.2): ids no screen of this app draws for a person.
    # The build registry's routes are an operator's and a build pipeline's, not the app's:
    "builds.chunked_not_served", "builds.disk_full", "builds.draft_refused", "builds.kind_unknown",
    "builds.malformed_body", "builds.manifest_hash_mismatch", "builds.no_row", "builds.no_such_route",
    "builds.approval_refused", "builds.blob_too_large", "builds.row_withdrawn",
    "builds.not_a_build_row", "builds.not_a_statement", "builds.pipeline_not_granted",
    "builds.rate_limited", "builds.statement_refused", "builds.store_unavailable",
    "builds.tree_blob_refused",
    # Provisioning a holder from a node is retired:
    "accord.provision_holder_retired",
)


def check_known_unlocalized_list_is_current(root: Path, en: dict) -> Result:
    """ERROR: every entry on the debt list must still be BOTH real and needed.

    Two ways an entry goes stale, and both leave an exemption outliving its
    reason — the shape that lets "temporary" debt become permanent coverage
    loss:

      * COVERED — the id now has an en.json entry, so the debt is paid and the
        entry must go;
      * GONE — the emission site was deleted or renamed, so the entry protects
        nothing today AND would silently exempt a future re-introduction of the
        same id, which is the more dangerous half (codex review, PR #483): a
        dead exemption is invisible until it quietly covers for something new.

    The list can therefore only shrink, and only for the right reason.
    """
    addrs = set(flat_values(en))
    emitted = set(server_message_ids(root))
    covered = sorted(i for i in KNOWN_UNLOCALIZED if i in addrs)
    gone = sorted(i for i in KNOWN_UNLOCALIZED if i not in emitted)
    msgs = []
    if covered:
        msgs.append(
            f"{len(covered)} id(s) on KNOWN_UNLOCALIZED now HAVE an en.json entry and must be "
            f"removed from that list ({', '.join(covered[:3])}"
            f"{'…' if len(covered) > 3 else ''}) — an allowlist that outlives its reason is "
            f"how temporary debt becomes permanent"
        )
    if gone:
        msgs.append(
            f"{len(gone)} id(s) on KNOWN_UNLOCALIZED are NO LONGER EMITTED anywhere in src/ "
            f"({', '.join(gone[:3])}{'…' if len(gone) > 3 else ''}) — the entry protects "
            f"nothing now and would silently exempt a future re-introduction of the same id"
        )
    return msgs, len(KNOWN_UNLOCALIZED)


def check_server_ids_are_single_valued(root: Path) -> Result:
    """ERROR: one id must mean one sentence.

    A localization id is a KEY: en.json holds exactly one English string for it,
    and the 29 locales translate that one string. Emitting two different
    sentences under it means at least one endpoint renders text it does not say,
    in every language, and no other check can see it — the id set is right, the
    key resolves, the placeholders match, and `server-id-text` compares en.json
    against whichever emission the scanner happened to reach first.

    Found live: `commons_surface.refusal.objection_absent` said "a ballot
    answers a question about ONE objection" on the ballot path and "a dismissal
    lifts ONE named objection" on the dismissal path, with en.json matching only
    the first.
    """
    all_texts = _server_message_texts_all(root)
    bad = sorted(mid for mid, texts in all_texts.items() if len(texts) > 1)
    msgs = []
    if bad:
        detail = "; ".join(
            f"{mid} -> {len(all_texts[mid])} different texts: "
            + " | ".join(repr(t[:60]) for t in all_texts[mid])
            for mid in bad[:2]
        )
        msgs = [
            f"{len(bad)} server-emitted id(s) are emitted with CONFLICTING English text, so at "
            f"least one endpoint renders a sentence it does not say, in every language "
            f"({detail}{'…' if len(bad) > 2 else ''})"
        ]
    return msgs, len(all_texts)


DIVERGENCE_FILE = "client/tools/server_text_divergence.tsv"


def _sha(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def load_divergence(root: Path) -> Dict[str, Tuple[str, str]]:
    """{id: (server_text_sha256, reason)} from DIVERGENCE_FILE. `#` lines and the header are skipped; a row with
    fewer than three columns, an empty reason, or a repeated id is an error, never skipped."""
    path = root / DIVERGENCE_FILE
    rows: Dict[str, Tuple[str, str]] = {}
    if not path.exists():
        return rows
    for n, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip() or line.startswith("#") or line.startswith("id\t"):
            continue
        cols = line.split("\t")
        if len(cols) < 3 or not cols[0].strip() or not re.fullmatch(r"[0-9a-f]{64}", cols[1].strip()) or not cols[2].strip():
            raise ValueError(f"{DIVERGENCE_FILE}:{n}: want `id<TAB>server_text_sha256<TAB>reason`, got {line[:80]!r}")
        if cols[0] in rows:
            raise ValueError(f"{DIVERGENCE_FILE}:{n}: {cols[0]} is declared twice")
        rows[cols[0]] = (cols[1].strip(), cols[2].strip())
    return rows


def server_text_differences(root: Path, en: dict) -> Dict[str, Tuple[str, str, bool]]:
    """{id: (bundle_text, server_text, is_prefix)} for every emitted id whose en.json English is not the server's."""
    out: Dict[str, Tuple[str, str, bool]] = {}
    for msg_id, source_text in sorted(server_message_texts(root).items()):
        bundled = resolve_key(en, msg_id)
        if bundled is None or not isinstance(bundled, str) or bundled == source_text:
            continue
        out[msg_id] = (bundled, source_text, source_text.startswith(bundled))
    return out


def check_server_id_text_matches_source(root: Path, en: dict) -> Result:
    """ERROR: en.json's English for a server id must EQUAL what the server emits, or the difference must be DECLARED.

    Nothing else in this guard compares VALUES. Key sets, resolvability,
    placeholders and mirroring all pass over a value that is a truncated prefix
    of the real sentence -- and one did: a bulk import built on a regex that
    stopped at the first backslash wrote 55 ids into en.json cut mid-word at
    ~80 chars, and every check stayed green.

    The consequence is not cosmetic. These sentences are load-bearing at exactly
    the end that got cut: a remedy clause, a limiting clause, the second half of
    a "cannot separate X from Y" hedge. And a locale translated from the
    fragment is worse than an absent one, because it renders as a confident,
    complete-looking sentence that says less than the server does.

    A person-facing rewording ("this device" for "this node") is a DECLARED
    divergence: a row in DIVERGENCE_FILE (`id`, `server_text_sha256`, `reason`).
    The row passes ONLY while its hash equals the server's current text, so a
    server sentence that changes under a declared rewording fails as stale and
    both texts are read again. A row for an id that no longer differs or is no
    longer emitted is stale too. A TRUNCATED (prefix) value can never be declared.
    """
    msgs: List[str] = []
    src_texts = server_message_texts(root)
    diffs = server_text_differences(root, en)
    try:
        declared = load_divergence(root)
    except ValueError as e:
        return [str(e)], len(src_texts)
    for msg_id, (bundled, source_text, is_prefix) in diffs.items():
        row = declared.get(msg_id)
        if is_prefix:
            how = f"TRUNCATED at {len(bundled)} of {len(source_text)} chars" + (
                " (a truncated value can never be declared)" if row else "")
        elif row is None:
            how = "DIVERGED (not a prefix), not declared in " + DIVERGENCE_FILE
        elif row[0] != _sha(source_text):
            how = "DECLARED but STALE: the server's sentence changed since the row was recorded; re-read both and re-record"
        else:
            continue
        msgs.append(
            f"    - {msg_id}: {how}\n"
            f"        bundle: ...{bundled[-60:]!r}\n"
            f"        source: ...{source_text[-60:]!r}"
        )
    for msg_id in sorted(declared):
        if msg_id not in diffs:
            why = "no longer differs from the server's text" if msg_id in src_texts else "is no longer emitted"
            msgs.append(f"    - {msg_id}: STALE row in {DIVERGENCE_FILE}: the id {why}; delete the row")
    if msgs:
        msgs.insert(
            0,
            f"{len(msgs)} server id(s) whose en.json English differs from the text the "
            f"server actually emits without a current declaration (a locale translated from this "
            f"renders a confident sentence saying less than the wire does):",
        )
    return msgs, len(src_texts)


def print_divergence(root: Path) -> int:
    """Rows for every current non-prefix difference, ready to paste after filling `reason`. Truncations are listed to stderr, not rows."""
    en = load_json(root / CANONICAL_BUNDLE / "en.json")
    known = load_divergence(root)
    for msg_id, (bundled, source_text, is_prefix) in server_text_differences(root, en).items():
        if is_prefix:
            print(f"# {msg_id}: TRUNCATED, cannot be declared; fix en.json", file=sys.stderr)
            continue
        reason = known[msg_id][1] if msg_id in known else "TODO: why the bundle's person-facing text is the same content"
        print(f"{msg_id}\t{_sha(source_text)}\t{reason}")
    return 0


# A SENTENCE THE SERVER CAN ANSWER WITH IS WRITTEN FOR THE PERSON WHO MEETS IT.
#
# The app draws the bundle's sentence for a reason id as it stands. Many of these began as the server's own words for whoever
# writes a client ("first-run ROOT claim must carry `owner_binding`"), and a person was shown them. So every id the server's
# source names and the bundle has is walked: its English begins with a capital letter, ends with a full stop, and holds none of
# these words. A sentence worded for the person is a declared divergence like any other (DIVERGENCE_FILE).
_WORDS_OF_CODE = ("POST", "/v1/", "key_id", "owner_binding", "ROOT")  # as code writes them: "post" and "root" are plain words
_WORDS_OF_THE_SYSTEM = ("bearer", "oauth state", "node", "mesh")  # in any case


class NotDrawn(NamedTuple):
    """Ids the server's source names whose sentence no page of this app draws: it stays the server's own.

    `found` and `not_found` are what shows it in the app's own source: patterns some file must hold (`{id}` is each id in
    turn) and patterns no file may hold. When that is no longer so, a person can meet the sentence, and the check fails.
    """

    why: str
    ids: Tuple[str, ...]
    found: Tuple[str, ...] = ()
    not_found: Tuple[str, ...] = ()


NOT_DRAWN: Tuple[NotDrawn, ...] = (
    NotDrawn("the claim pages have a sentence of their own for it",
             ("auth.claim.already_claimed", "auth.claim.pin_invalid"),
             found=(r'contains\("{id}"\)', r'"{id}"\s*to\s*"mobile\.')),
    NotDrawn("the Claim page reads it as a device that can't be reached, and says that",
             ("claim.no_route",),
             found=(r'contains\("{id}"\)',)),
    NotDrawn("the trust root's page has a sentence of its own for it",
             ("trust_root.no_root",),
             found=(r'"{id}"\s*->\s*"mobile\.',)),
    NotDrawn("only `POST /v1/setup/root` answers with it: one device asks it of another, the app never does",
             ("auth.claim.cohort_missing", "auth.claim.node_code_invalid", "auth.claim.node_code_missing",
              "auth.claim.not_armed", "auth.claim.owner_binding_missing", "auth.claim.owner_binding_rejected", "auth.claim.pin_missing",
              "auth.claim.store_unavailable"),
             not_found=(r'"[^"\n]*/v1/setup/root',)),
    NotDrawn("the app sends a name and a password to the device it runs on only, never with another device's code",
             ("claim.password_not_forwarded",),
             not_found=(r'\.claimRemote\([^()]*owner(?:Password|Username)[^()]*targetUrl',
                        r'\.claimRemote\([^()]*targetUrl[^()]*owner(?:Password|Username)')),
    NotDrawn("nothing in the app calls the one function that asks for it",
             ("auth.claim.no_pending_session",),
             not_found=(r'(?<!fun )\bcollectClaimedSession\(', r'::collectClaimedSession\b')),
    NotDrawn("nothing in the app calls the one function that asks for it",
             ("auth.self_login.malformed_body", "auth.self_login.missing_signature_header", "auth.self_login.no_directory",
              "auth.self_login.signature_invalid", "auth.self_login.signer_not_admitted"),
             not_found=(r'(?<!fun )\bselfLogin\(', r'::selfLogin\b')),
    NotDrawn("the app asks none of the routes that answer with it",
             ("owner_requests.no_identity", "owner_requests.unowned", "sign_owner_binding.no_identity"),
             not_found=(r'"[^"\n]*/owner-requests', r'"[^"\n]*/sign-owner-binding')),
    NotDrawn("the browser asks, and shows the device's own page for it",
             ("auth.oauth.state_invalid", "auth.oauth.unsafe_redirect"),
             not_found=(r'"[^"\n]*/oauth/[^"\n]*/callback', r'redirect_uri=')),
    NotDrawn("it is written to the log, and the app goes on without",
             ("auth.remember.session_invalid",),
             found=(r'RememberIssue\.Refused -> log\(',)),
    NotDrawn("the app reads the answer's status and nothing else",
             ("auth.session.invalid_token", "auth.session.missing_bearer"),
             found=(r'fun sessionLivenessFromStatus\(status: Int\)', r'fun sessionRefreshAnswer\(status: Int, accessToken: String\?\)')),
    NotDrawn("the app asks for the three it knows and for no other",
             ("chat.unknown_revision_op",),
             found=(r'require\(op == "supersede" \|\| op == "withdraw" \|\| op == "recant"\)',)),
    NotDrawn("a term of a consent, or its title: setup reads which ones are offered and draws none of their words",
             ("consent.grant.analyze.title", "consent.grant.replication.title", "consent.mesh_participation.action", "location.title",
              "mesh.announce_costs"),
             not_found=(r'\.(?:announceRequirement|primaryAction|decliningAnalyze)\b', r'\.title\s*\??\.(?:text|id)\b',
                        r'\bfun DisclosureString\.')),
)

# Sentences only an older server sends, by the part of the id before its last dot: each stands in a release from 0.5.151 to
# 0.7.1 (add_device.roster_change_held in none at all), and none in the server this app is paired with. What becomes of them
# goes with the older servers themselves (CIRISClient#732). THE LIST TAKES NO NEW ENTRY, and one that is worded for the person,
# deleted, or sent again must leave it.
OLDER_SERVERS_ONLY: Dict[str, str] = {
    "accord": "genesis_superseded",
    "accord.duty": "depth_over_rail depth_without_delegation no_subject partial_tampered unknown_duty",
    "add_device": "already_owned apply_failed approval_held approve_failed mint_failed no_device node_proof not_accepting not_approved "
                  "owner_route_pending rng roster_change_held unknown_identity",
    "admin.admission.standing": "admitted",
    "admin.enforcement": "refuse_writes",
    "admin.reader": "advisory",
    "admin.refusal": "attribution_absent community_absent reason_absent subject_absent",
    "admin.refuse_writes": "not_reached reversal",
    "admin.self.enforcement": "compelled shed",
    "auth.self_login": "substrate_error",
    "chat": "empty_message malformed_body message_not_live not_author reason_invalid self_chat",
    "commons_surface.refusal": "action_absent cohort_absent grounds_absent objection_absent stamped_envelope_mismatch "
                               "stamped_envelope_required",
    "commons_surface.standing": "reversed",
    "drive": "bad_cursor bad_filename delegate_may_not_author filename_empty flagged_by_moderation same_room",
    "final_genesis": "already_planned amend_already_planned amend_carried_bytes_changed amend_input_refused amend_not_planned "
                     "amend_quorum_not_met bad_request clock_not_synchronized clock_unverified no_hardware_signer no_serve_nodes "
                     "not_planned not_testing_mode serve_node_no_dial_hint serve_node_no_pqc serve_node_unknown "
                     "serve_node_without_transit_pair store transit_row_not_a_serve_node",
    "mesh": "announce_requirement",
    "mesh_config.history": "empty no_subscription present unreadable",
    "mesh_config.plane": "no_rows_held none_binding unreadable",
    "mesh_config.refusal": "attribution_absent grounds_absent node_unowned not_owner root_absent session_absent",
    "moderation": "item_not_in_room not_flagged unknown_action",
    "notes": "delegate_may_not_author",
    "operator.carriage": "withholding",
    "operator.receive": "decided_denominator",
    "operator.trace_plane": "never_admitted producer_asserted_ts quiet",
    "operator.trust_root": "unreadable",
    "operator.volatility": "clock_dependent_local process_local",
    "trust_root": "bundle_unlabelled no_transit_row not_a_serve_node store_unavailable",
}

_APP_SOURCES = ("client/shared/src", "client/androidApp/src", "client/desktopApp/src", "client/iosApp/iosApp")


def not_for_a_person(sentence: str) -> List[str]:
    """What keeps an English sentence from being shown to a person, in words; empty when nothing does."""
    text = sentence.strip()
    why: List[str] = []
    if not text[:1].isupper():
        why.append("does not begin with a capital letter")
    if not text.endswith("."):
        why.append("does not end with a full stop")
    words = [w for w in _WORDS_OF_CODE if w in text] + [w for w in _WORDS_OF_THE_SYSTEM if w in text.lower()]
    if words:
        why.append("says " + ", ".join(f'"{w}"' for w in words))
    return why


def server_named_ids(root: Path) -> Dict[str, Path]:
    """Every dotted literal of the server's source -> the first file it stands in.

    Wider than `server_message_ids` on purpose: an id also reaches its refusal through a `match`, a constant or a helper that
    scan does not know, and the person is shown its sentence all the same. A host or a file name is no key of the bundle.
    """
    ids: Dict[str, Path] = {}
    for rs, label in _emitter_files(root):
        for m in _DOTTED_ID.finditer(_without_test_modules(rs.read_text(encoding="utf-8"))):
            ids.setdefault(m.group(1), label)
    return ids


def _app_source(root: Path) -> str:
    """The app's own Kotlin and Swift as one text, without its tests."""
    texts: List[str] = []
    for base in _APP_SOURCES:
        for f in sorted((root / base).rglob("*")):
            if f.suffix in (".kt", ".swift") and not any(part.lower().endswith("test") for part in f.relative_to(root).parts):
                texts.append(f.read_text(encoding="utf-8", errors="replace"))
    return "\n".join(texts)


def check_server_answers_are_for_a_person(
    root: Path, en: dict, not_drawn: Sequence[NotDrawn] = NOT_DRAWN, older: Dict[str, str] = OLDER_SERVERS_ONLY,
    sources: Optional[Tuple[Dict[str, Path], str]] = None,
) -> Result:
    """ERROR: a sentence the server can answer with, and a person can meet in this app, is written for the person.

    The two lists are no way around it: each entry fails as soon as it is no longer true, or no longer needed.
    `sources` is what `server_named_ids` and `_app_source` say, for a caller that asks more than once.
    """
    sentences = {k: v for k, v in flat_values(en).items() if isinstance(v, str)}
    named, app = sources or (server_named_ids(root), _app_source(root))
    walked = sorted(i for i in named if i in sentences)
    msgs: List[str] = []

    excused = {i for group in not_drawn for i in group.ids}
    for i in walked:
        why = not_for_a_person(sentences[i])
        if why and i not in excused:
            msgs.append(f"{i} ({named[i]}) {', '.join(why)}: {sentences[i][:80]!r}. Say what is so and what the person can do")

    for group in not_drawn:
        for i in group.ids:
            if i not in named or i not in sentences:
                gone = "named by the server" if i in sentences else "in the bundle"
                msgs.append(f"NOT_DRAWN: {i} is no longer {gone}; delete its entry")
            elif not not_for_a_person(sentences[i]):
                msgs.append(f"NOT_DRAWN: {i} is worded for a person now; delete its entry")
        lost = [p.replace("{id}", i) for p in group.found for i in (group.ids if "{id}" in p else group.ids[:1])
                if not re.search(p.replace("{id}", re.escape(i)), app)]
        met = [p for p in group.not_found if re.search(p, app)]
        if lost or met:
            shown = "; ".join([f"no file holds {p}" for p in lost] + [f"a file holds {p}" for p in met])
            msgs.append(f"NOT_DRAWN: '{group.why}' no longer shows in the app's source ({shown}). If a person can meet "
                        f"{', '.join(group.ids)} now, word it for them and delete the entry")

    old = {f"{family}.{name}" for family, names in older.items() for name in names.split()}
    for i in sorted(old):
        if i in named:
            msgs.append(f"OLDER_SERVERS_ONLY: the server names {i}; word it for a person and delete its entry")
        elif i not in sentences or not not_for_a_person(sentences[i]):
            how = "worded for a person now" if i in sentences else "gone from the bundle"
            msgs.append(f"OLDER_SERVERS_ONLY: {i} is {how}; delete its entry")
    families = {i.rpartition(".")[0] for i in walked} | set(older)
    for i, text in sentences.items():
        family = i.rpartition(".")[0]
        if i in named or i in old or not family or i.startswith("mobile."):
            continue
        if (family in families or ".refusal." in i or ".refused." in i) and (why := not_for_a_person(text)):
            msgs.append(f"{i} stands among the server's sentences, the server no longer names it, and it {', '.join(why)}: word it for a "
                        f"person or delete it (OLDER_SERVERS_ONLY takes no new entry)")
    return msgs, len(walked)


def check_server_ids_covered(root: Path, en: dict, ids: Dict[str, Path]) -> Result:
    """WARNING: a server-emitted id with no en.json entry at all.

    The wire carries ``{id, text}``, so an uncovered id degrades to the server's
    English ``text`` — the designed fallback, same severity class as translation
    lag. But it means the string cannot be localized into ANY of the 29
    languages, so it belongs on the localize-ui worklist rather than in silence.
    """
    # Enumerated debt is excluded — see `KNOWN_UNLOCALIZED`. A NEW uncovered id
    # still fails, which is the property that matters, and
    # `check_known_unlocalized_list_is_current` makes the list shrink-only.
    uncovered = sorted(
        i
        for i in ids
        if i not in set(flat_values(en)) and i not in KNOWN_UNLOCALIZED
    )
    if not uncovered:
        return [], len(ids)
    by_file: Dict[str, int] = {}
    for i in uncovered:
        by_file[str(ids[i])] = by_file.get(str(ids[i]), 0) + 1
    where = ", ".join(f"{f} ({n})" for f, n in sorted(by_file.items(), key=lambda kv: -kv[1]))
    return (
        [
            f"{len(uncovered)} of {len(ids)} server-emitted message id(s) have no en.json entry, "
            f"so they cannot be localized into any language and always render the server's "
            f"English text — {where}; first: {', '.join(uncovered[:3])}…"
        ],
        len(ids),
    )


def check_key_resolvability(root: Path) -> Result:
    """THE #366 check: every leaf address a locale file carries must be reachable
    by :func:`resolve_key` — the faithful port of the Kotlin resolver.

    A key-set comparison cannot see this: flattening collapses
    ``{"nav": {"home": …}}`` and ``{"nav.home": …}`` onto the same address. Only
    the resolver's own walk tells them apart, and only the first one works.

    This is checked per FILE, in the file's own address space, so it fires in
    both directions — a flat key in en.json (dead for everyone, since the English
    fallback fails identically) and a flat key in one locale (dead for that
    locale's readers) are each an error against that file.
    """
    msgs: List[str] = []
    canonical = root / MIRROR_BUNDLES[0]
    examined = 0
    for f in locale_files(canonical):
        try:
            doc = load_json(f)
        except Exception:  # json-validity already reported it
            continue
        addrs = flat_values(doc)
        examined += len(addrs)
        bad = [a for a in sorted(addrs) if resolve_key(doc, a) is None]
        if bad:
            msgs.append(
                f"{f.name}: {len(bad)} key(s) UNREACHABLE by LocalizationManager.resolveKey "
                f"— stored as a flat dotted key (or a non-primitive leaf), so the lookup "
                f"returns null and the id renders raw "
                f"({', '.join(bad[:3])}{'…' if len(bad) > 3 else ''})"
            )
    return msgs, examined


def check_placeholder_parity(root: Path, langs: Sequence[str], en: dict) -> Result:
    """A translated value must carry the SAME multiset of interpolation
    placeholders as its en.json source — a dropped or misspelled ``{count}``
    renders unsubstituted at runtime. Corruption, not translation lag: ERROR."""
    msgs: List[str] = []
    canonical = root / MIRROR_BUNDLES[0]
    en_vals = {k: v for k, v in flat_values(en).items() if isinstance(v, str)}
    examined = 0
    for lang in langs:
        if lang == "en":
            continue
        f = canonical / f"{lang}.json"
        if not f.exists():
            continue  # manifest-coverage's job
        try:
            vals = flat_values(load_json(f))
        except Exception:  # json-validity already reported it
            continue
        bad: List[str] = []
        for key, ev in en_vals.items():
            tv = vals.get(key)
            if not isinstance(tv, str) or tv.strip() == "":
                continue  # missing/empty is translation-drift's job
            examined += 1
            if sorted(_PLACEHOLDER.findall(ev)) != sorted(_PLACEHOLDER.findall(tv)):
                bad.append(
                    f"{key} [en {sorted(_PLACEHOLDER.findall(ev))} != "
                    f"{lang} {sorted(_PLACEHOLDER.findall(tv))}]"
                )
        if bad:
            msgs.append(
                f"{lang}.json: {len(bad)} value(s) with placeholder drift — "
                f"{'; '.join(bad[:3])}{'…' if len(bad) > 3 else ''}"
            )
    return msgs, examined


#: Sections the ENGINE owns (the agent's prompts, handler and conscience text, its Discord adapter). The agent
#: reads them from its own package (`ciris_engine/data/localized`), never from this bundle, and no client code
#: referenced a key in them; the client's copies had gone stale (CIRISClient#397, Eric 2026-12-10: "we should
#: only have client strings not engine strings").
ENGINE_SECTIONS: Tuple[str, ...] = ("prompts", "handlers", "conscience", "agent", "discord")


def check_no_engine_sections(root: Path, langs: Sequence[str]) -> Result:
    """ERROR: a bundle carries a top-level section the engine owns."""
    msgs: List[str] = []
    canonical = root / MIRROR_BUNDLES[0]
    examined = 0
    for lang in langs:
        f = canonical / f"{lang}.json"
        if not f.exists():
            continue  # manifest-coverage's job
        try:
            doc = load_json(f)
        except Exception:  # json-validity already reported it
            continue
        examined += 1
        found = [s for s in ENGINE_SECTIONS if s in doc]
        if found:
            msgs.append(f"{lang}.json carries engine-owned section(s) {', '.join(found)}: the engine ships these "
                        "in its own package; delete them here (CIRISClient#397)")
    return msgs, examined


def check_translation_drift(root: Path, langs: Sequence[str], en: dict) -> Result:
    """WARNING: each locale should carry en.json's full key set, non-empty."""
    msgs: List[str] = []
    canonical = root / MIRROR_BUNDLES[0]
    en_vals = flat_values(en)
    en_keys = set(en_vals)
    examined = 0
    for lang in langs:
        if lang == "en":
            continue
        f = canonical / f"{lang}.json"
        if not f.exists():
            continue  # manifest-coverage's job (an ERROR there)
        try:
            vals = flat_values(load_json(f))
        except Exception:  # json-validity already reported it
            continue
        examined += len(en_keys)
        missing = sorted(en_keys - set(vals))
        empty = sorted(k for k in en_keys & set(vals) if isinstance(vals[k], str) and vals[k].strip() == "")
        extra = sorted(set(vals) - en_keys)
        detail: List[str] = []
        if missing:
            detail.append(f"missing {len(missing)} ({', '.join(missing[:3])}…)")
        if empty:
            detail.append(f"empty {len(empty)} ({', '.join(empty[:3])}…)")
        if extra:
            detail.append(f"extra {len(extra)} ({', '.join(extra[:3])}…)")
        if detail:
            msgs.append(f"{lang}.json: {'; '.join(detail)}")
    return msgs, examined


# ===========================================================================
# Driver
# ===========================================================================


class Report:
    def __init__(self) -> None:
        self.errors: List[str] = []
        self.warnings: List[str] = []
        self.lines: List[str] = []  # per-check "OK <name> : <denominator>" lines

    def record(self, name: str, msgs: List[str], examined: int, *, severity: str, unit: str) -> None:
        bucket = self.errors if severity == "error" else self.warnings
        if examined == 0:
            # A check that examined nothing has produced no evidence, whatever
            # it printed. This is the #366 defect class itself.
            self.errors.append(f"{name}: examined 0 {unit} — the check found nothing because it looked at nothing")
            self.lines.append(f"  DEAD  {name:<19}: examined 0 {unit}")
            bucket.extend(f"{name}: {m}" for m in msgs)
            return
        if msgs:
            bucket.extend(f"{name}: {m}" for m in msgs)
            tag = "FAIL " if severity == "error" else "WARN "
            self.lines.append(f"  {tag} {name:<19}: {len(msgs)} finding(s) over {examined} {unit}")
        else:
            self.lines.append(f"  OK    {name:<19}: 0 findings over {examined} {unit}")


def run_checks_synthetic(root: Path) -> Report:
    """`run_checks` over a fixture tree — see `debt_list_applies`."""
    return run_checks(root, debt_list_applies=False)


def run_checks(root: Path, *, debt_list_applies: bool = True) -> Report:
    """`debt_list_applies=False` for SYNTHETIC trees.

    `KNOWN_UNLOCALIZED` is a statement about a real repository's sources. The
    self-test builds a fixture tree containing one emission site, where every
    entry on the list is trivially "no longer emitted" — so the freshness check
    would fire on every mutation and drown out what each one is testing. The
    list is proven separately, against real semantics, by
    `_prove_the_debt_list_is_kept_honest`. The same goes for `NOT_DRAWN` and
    `OLDER_SERVERS_ONLY` (`_prove_the_plain_words_lists_are_kept_honest`).

    Where the emitters are is NOT one of these narrowings. It is a pointer
    (`--server-src`, see [EMITTER_ROOTS]) with no default and no way to opt
    out: a run that cannot find them fails and says so.
    """
    rep = Report()
    canonical = root / CANONICAL_BUNDLE

    msgs, n = check_json_validity(root)
    rep.record("json-validity", msgs, n, severity="error", unit="file(s)")

    msgs, n = check_bundle_mirror(root)
    rep.record("bundle-mirror", msgs, n, severity="error", unit="file compare(s)")

    # Everything below needs canonical en.json + manifest.json to parse. If they
    # do not, json-validity has already errored — say so and stop, rather than
    # dying with a traceback (or, worse, reporting the remaining checks as OK).
    try:
        en = load_json(canonical / "en.json")
        langs = manifest_languages(canonical)
    except Exception as e:  # noqa: BLE001
        rep.errors.append(f"canonical bundle unreadable ({e}) — remaining checks could not run")
        rep.lines.append("  SKIP  <remaining checks>  : canonical en.json/manifest.json unreadable")
        return rep

    msgs, n = check_manifest_coverage(root, langs)
    rep.record("manifest-coverage", msgs, n, severity="error", unit="language(s)")

    msgs, n = check_reference_coverage(root, en)
    rep.record("reference-coverage", msgs, n, severity="error", unit="commonMain key(s)")

    msgs, n = check_key_resolvability(root)
    rep.record("key-resolvability", msgs, n, severity="error", unit="address(es)")

    if not _emitter_src_dirs(root):
        # NOT a skip. Six checks exist to compare what the server EMITS against
        # what en.json defines, and with nowhere to look they have a denominator
        # of zero — which this file's own rule says is an error, not a pass.
        # The sources are public; the run just has to be told where they are.
        rep.errors.append(
            "no Rust emitter sources found — pass --server-src <checkout> (e.g. a "
            "CIRISServer clone at the version this client pairs with). Six checks "
            "could not run, and a bundle guard that cannot see the emitters is "
            "reporting on half the problem"
        )
        for name in (
            "server-id-reachable",
            "server-id-coverage",
            "server-id-text",
            "server-id-single-valued",
            "server-id-plain-words",
            "unlocalized-debt-current",
        ):
            rep.lines.append(
                f"  FAIL  {name:<24}: no emitter source — pass --server-src <checkout>"
            )
    else:
        server_ids = server_message_ids(root)
        msgs, n = check_server_ids_resolvable(root, en, server_ids)
        rep.record("server-id-reachable", msgs, n, severity="error", unit="emitted id(s)")
        msgs, n = check_server_ids_covered(root, en, server_ids)
        rep.record("server-id-coverage", msgs, n, severity="warning", unit="emitted id(s)")

        msgs, n = check_server_id_text_matches_source(root, en)
        rep.record("server-id-text", msgs, n, severity="error", unit="emitted id(s)")
        msgs, n = check_server_ids_are_single_valued(root)
        rep.record("server-id-single-valued", msgs, n, severity="error", unit="emitted id(s)")
        lists = {} if debt_list_applies else {"not_drawn": (), "older": {}}
        msgs, n = check_server_answers_are_for_a_person(root, en, **lists)
        rep.record("server-id-plain-words", msgs, n, severity="error", unit="sentence(s)")
        if debt_list_applies:
            msgs, n = check_known_unlocalized_list_is_current(root, en)
            rep.record("unlocalized-debt-current", msgs, n, severity="error", unit="known id(s)")

    msgs, n = check_no_engine_sections(root, langs)
    rep.record("no-engine-sections", msgs, n, severity="error", unit="bundle(s)")

    msgs, n = check_placeholder_parity(root, langs, en)
    rep.record("placeholder-parity", msgs, n, severity="error", unit="value compare(s)")

    msgs, n = check_translation_drift(root, langs, en)
    rep.record("translation-drift", msgs, n, severity="warning", unit="key compare(s)")

    return rep


def _print_report(root: Path, rep: Report, strict: bool) -> int:
    canonical = root / CANONICAL_BUNDLE
    print("Localization guard — CIRIS client bundles")
    try:
        en_keys = len(flat_values(load_json(canonical / "en.json")))
        langs = len(manifest_languages(canonical))
        print(
            f"   canonical: {CANONICAL_BUNDLE}  "
            f"({en_keys} keys, {langs} languages, {len(MIRROR_BUNDLES)} runtime bundles)"
        )
    except Exception:  # noqa: BLE001 - reported as an error below
        print(f"   canonical: {CANONICAL_BUNDLE}  (unreadable)")
    print()
    print("Checks (each line reports what it examined — a zero finding over a zero denominator is not evidence):")
    for line in rep.lines:
        print(line)
    print()

    if rep.errors:
        print("ERRORS (block):")
        for e in rep.errors:
            print(f"  - {e}")
        print()
    if rep.warnings:
        sev = "ERRORS (--strict)" if strict else "WARNINGS (translation drift — falls back to English at runtime)"
        print(sev + ":")
        for w in rep.warnings:
            print(f"  - {w}")
        print()

    failed = bool(rep.errors) or (strict and bool(rep.warnings))
    if failed:
        print(f"localization check FAILED ({len(rep.errors)} error(s), {len(rep.warnings)} warning(s))")
        if rep.warnings and not rep.errors:
            print("   Fix: run the `localize-ui` Claude workflow to fill missing translations.")
        return 1

    if rep.warnings:
        print(f"localization check passed with {len(rep.warnings)} warning(s) (no structural errors)")
    else:
        print("localization check passed (no errors, no warnings)")
    return 0


# ===========================================================================
# --self-test: break it on purpose, prove each check can fail
# ===========================================================================

_FIXTURE_EN = {
    "_meta": {"translator": "fixture"},
    "app_name": "CIRIS",
    "mobile": {"greeting": "Hello {name}", "count": "%d items"},
    # Must equal _FIXTURE_RS's emitted text — `server-id-text` compares them.
    "nav": {"home": "Home, the operator landing surface."},
}
_FIXTURE_DE = {
    "_meta": {"translator": "fixture"},
    "app_name": "CIRIS",
    "mobile": {"greeting": "Hallo {name}", "count": "%d Elemente"},
    "nav": {"home": "Startseite"},
}
_FIXTURE_MANIFEST = {"version": "test", "languages": {"en": {}, "de": {}}}
_FIXTURE_KT = (
    "package fixture\n"
    'val a = localizedString("mobile.greeting")\n'
    'val b = getString("nav.home")\n'
)
# One server emission site, in the (id, english_text) pair shape every operator
# surface uses. Gives server-id-* a non-zero denominator in the fixture.
_FIXTURE_RS = (
    "fn m(id: &str, text: &str) -> Value { json!({ \"id\": id, \"text\": text }) }\n"
    "fn home() -> Value { m(\"nav.home\", \"Home, the operator landing surface.\") }\n"
)


def _write_json(path: Path, doc: Any) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(doc, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def _build_fixture(root: Path) -> None:
    canonical = root / MIRROR_BUNDLES[0]
    _write_json(canonical / "en.json", _FIXTURE_EN)
    _write_json(canonical / "de.json", _FIXTURE_DE)
    _write_json(canonical / "manifest.json", _FIXTURE_MANIFEST)
    for b in MIRROR_BUNDLES[1:]:
        (root / b).mkdir(parents=True, exist_ok=True)
        for f in canonical.glob("*.json"):
            shutil.copy2(f, root / b / f.name)
    kt = root / COMMON_MAIN / "kotlin" / "Fixture.kt"
    kt.parent.mkdir(parents=True, exist_ok=True)
    kt.write_text(_FIXTURE_KT, encoding="utf-8")
    rs = root / SERVER_SRC / "fixture.rs"
    rs.parent.mkdir(parents=True, exist_ok=True)
    rs.write_text(_FIXTURE_RS, encoding="utf-8")


def _mutations() -> List[Tuple[str, str, Any, str]]:
    """(label, expected severity, mutate(root), substring the message must contain)."""

    def del_key(root: Path) -> None:
        p = root / MIRROR_BUNDLES[0] / "de.json"
        doc = load_json(p)
        del doc["nav"]["home"]
        _write_json(p, doc)
        _resync(root)

    def engine_section_returns(root: Path) -> None:
        p = root / MIRROR_BUNDLES[0] / "de.json"
        doc = load_json(p)
        doc["prompts"] = {"language_guidance": "x"}
        _write_json(p, doc)
        _resync(root)

    def blank_value(root: Path) -> None:
        p = root / MIRROR_BUNDLES[0] / "de.json"
        doc = load_json(p)
        doc["nav"]["home"] = "   "
        _write_json(p, doc)
        _resync(root)

    def corrupt_named_placeholder(root: Path) -> None:
        p = root / MIRROR_BUNDLES[0] / "de.json"
        doc = load_json(p)
        doc["mobile"]["greeting"] = "Hallo {nmae}"
        _write_json(p, doc)
        _resync(root)

    def corrupt_printf_placeholder(root: Path) -> None:
        p = root / MIRROR_BUNDLES[0] / "de.json"
        doc = load_json(p)
        doc["mobile"]["count"] = "%s Elemente"
        _write_json(p, doc)
        _resync(root)

    def drop_placeholder(root: Path) -> None:
        p = root / MIRROR_BUNDLES[0] / "de.json"
        doc = load_json(p)
        doc["mobile"]["greeting"] = "Hallo"
        _write_json(p, doc)
        _resync(root)

    def desync(idx: int):
        def go(root: Path) -> None:
            p = root / MIRROR_BUNDLES[idx] / "de.json"
            doc = load_json(p)
            doc["nav"]["home"] = "STALE"
            _write_json(p, doc)

        return go

    def extra_file_in_mirror(root: Path) -> None:
        _write_json(root / MIRROR_BUNDLES[2] / "zz.json", {"app_name": "x"})

    def invalid_json_mirror(root: Path) -> None:
        (root / MIRROR_BUNDLES[3] / "de.json").write_text("{ not json", encoding="utf-8")

    def invalid_json_canonical_en(root: Path) -> None:
        (root / MIRROR_BUNDLES[0] / "en.json").write_text("{ not json", encoding="utf-8")

    def new_flat_dotted_key(root: Path) -> None:
        """A newly-added key in the flat shape — how 0c728b1 introduced the bug."""
        p = root / MIRROR_BUNDLES[0] / "en.json"
        doc = load_json(p)
        doc["mesh.brand_new_flat_key"] = "unreachable at runtime"
        _write_json(p, doc)
        # de gets it nested — the exact #366 shape divergence between two files
        pd = root / MIRROR_BUNDLES[0] / "de.json"
        dd = load_json(pd)
        dd["mesh"] = {"brand_new_flat_key": "zur Laufzeit unerreichbar"}
        _write_json(pd, dd)
        _resync(root)

    def unknown_kotlin_key(root: Path) -> None:
        kt = root / COMMON_MAIN / "kotlin" / "Fixture.kt"
        kt.write_text(_FIXTURE_KT + 'val c = getString("nav.nonexistent")\n', encoding="utf-8")

    def flatten_a_nested_key(root: Path) -> None:
        """THE mutation that matters — the exact shape that shipped in 0c728b1.

        Take a CORRECTLY NESTED key and store it as a literal dotted top-level
        key instead, in every language. Afterwards the bundle is still valid
        JSON, still byte-identical across all four runtime bundles, still
        carries the identical flattened key set — and the string is dead in
        every language including English. A key-set comparison sees nothing;
        key-resolvability must go red. (Asserted explicitly in self_test().)
        """
        _flatten_nav_home(root)

    def kotlin_key_flat_only(root: Path) -> None:
        """The blind spot that shipped: en.json HAS the address, flattened, but
        resolveKey cannot reach it. The old checker called this OK."""
        p = root / MIRROR_BUNDLES[0] / "en.json"
        doc = load_json(p)
        doc["settings.theme"] = "Theme"
        _write_json(p, doc)
        _resync(root)
        kt = root / COMMON_MAIN / "kotlin" / "Fixture.kt"
        kt.write_text(_FIXTURE_KT + 'val c = getString("settings.theme")\n', encoding="utf-8")

    def manifest_lists_missing_lang(root: Path) -> None:
        p = root / MIRROR_BUNDLES[0] / "manifest.json"
        doc = load_json(p)
        doc["languages"]["fr"] = {}
        _write_json(p, doc)
        _resync(root)

    def unlisted_locale_file(root: Path) -> None:
        for b in MIRROR_BUNDLES:
            _write_json(root / b / "xx.json", _FIXTURE_DE)

    def extra_key(root: Path) -> None:
        p = root / MIRROR_BUNDLES[0] / "de.json"
        doc = load_json(p)
        doc["nav"]["ghost"] = "Geist"  # no such key in en.json
        _write_json(p, doc)
        _resync(root)

    def empty_bundle(root: Path) -> None:
        """Denominator zero: the instrument looks at nothing."""
        for b in MIRROR_BUNDLES:
            for f in (root / b).glob("*.json"):
                f.unlink()

    def missing_mirror_dir(root: Path) -> None:
        shutil.rmtree(root / MIRROR_BUNDLES[2])

    def server_id_uncovered(root: Path) -> None:
        """A new operator sentence emitted with an id en.json never defines."""
        rs = root / SERVER_SRC / "fixture.rs"
        rs.write_text(
            _FIXTURE_RS
            + 'fn refused() -> Value { m("operator.refusal.brand_new", "A refusal nobody translated.") }\n',
            encoding="utf-8",
        )

    def server_id_defined_but_flat(root: Path) -> None:
        """en.json defines the emitted id — in the shape the resolver cannot read."""
        _flatten_nav_home(root)

    def no_server_sources(root: Path) -> None:
        """Nowhere to look on the server side.

        This used to assert the generic zero-denominator error. It now asserts
        the SPECIFIC one, because the two are different diagnoses: "I scanned
        and found nothing" is a defect in the emitters, while "I had nowhere to
        scan" is a defect in how the run was invoked, and only the second has a
        remedy the reader can act on. The mutation matters as much as ever —
        this is the tree the `--server-src` pointer must NOT rescue, which is
        why the pointer is scoped to one root ([EMITTER_FOR_ROOT]).
        """
        shutil.rmtree(root / SERVER_SRC)

    def conflicting_server_id_text(root: Path) -> None:
        """One id, two sentences — which every other check reads as clean.

        The id set is right, the key resolves, the placeholders match, and
        `server-id-text` compares en.json against whichever emission the
        scanner reached first. Found live on
        `commons_surface.refusal.objection_absent`.
        """
        rs = root / SERVER_SRC / "fixture.rs"
        rs.write_text(
            rs.read_text(encoding="utf-8")
            + '\nfn other() -> Value { m("nav.home", "A DIFFERENT sentence under the same id.") }\n',
            encoding="utf-8",
        )

    def server_id_text_truncated(root: Path) -> None:
        r"""THE 2026-08-05 defect: en.json carries a PREFIX of what the server emits.

        Key sets, resolvability, placeholder parity and bundle mirroring all stay
        green over a value cut mid-word — 55 real ids shipped that way, because
        the extractor's regex stopped at the first `\` of a continued Rust
        literal. Nothing compared VALUES until `server-id-text`.
        """
        _truncate_nav_home(root)

    def answer_says(text: str):
        """The server's sentence and the bundle's are the same, and no person should read it."""

        def go(root: Path) -> None:
            path = root / MIRROR_BUNDLES[0] / "en.json"
            doc = load_json(path)
            doc["nav"]["home"] = text
            _write_json(path, doc)
            _resync(root)
            rs = root / SERVER_SRC / "fixture.rs"
            rs.write_text(_FIXTURE_RS.replace(_FIXTURE_EN["nav"]["home"], text), encoding="utf-8")

        return go

    def answer_through_a_match(root: Path) -> None:
        """The id reaches its refusal through a `match`: no (id, text) pair, and the person is shown its sentence all the same."""
        path = root / MIRROR_BUNDLES[0] / "en.json"
        doc = load_json(path)
        doc["nav"]["away"] = "the page is not here"
        _write_json(path, doc)
        pd = root / MIRROR_BUNDLES[0] / "de.json"
        dd = load_json(pd)
        dd["nav"]["away"] = "Die Seite ist nicht hier."
        _write_json(pd, dd)
        _resync(root)
        rs = root / SERVER_SRC / "fixture.rs"
        rs.write_text(_FIXTURE_RS + 'fn away(x: bool) -> &\'static str { match x { true => "nav.away", false => "nav.home" } }\n',
                      encoding="utf-8")

    def _declare(root: Path, sha: str, reason: str = "person word") -> None:
        f = root / DIVERGENCE_FILE
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text(f"id\tserver_text_sha256\treason\nnav.home\t{sha}\t{reason}\n", encoding="utf-8")

    def _rewrite_nav_home(root: Path) -> None:
        path = root / MIRROR_BUNDLES[0] / "en.json"
        doc = load_json(path)
        doc["nav"]["home"] = "Home, in the person's words."
        _write_json(path, doc)
        _resync(root)

    def undeclared_divergence(root: Path) -> None:
        _rewrite_nav_home(root)

    def declared_truncation(root: Path) -> None:
        _truncate_nav_home(root)
        _declare(root, _sha("Home, the operator landing surface."))

    def declared_stale_hash(root: Path) -> None:
        _rewrite_nav_home(root)
        _declare(root, _sha("an older server sentence"))

    def declared_but_no_longer_differs(root: Path) -> None:
        _declare(root, _sha("Home, the operator landing surface."))

    return [
        ("an engine-owned section back in a bundle", "error", engine_section_returns, "engine-owned section"),
        ("a server's answer that begins in lower case", "error", answer_says("the session has ended."), "begin with a capital letter"),
        ("a server's answer with no full stop", "error", answer_says("The session has ended"), "end with a full stop"),
        ("a server's answer that names a route", "error", answer_says("Ask POST /v1/auth/login first."), 'says "POST", "/v1/"'),
        ("a server's answer that says the system's word", "error", answer_says("This Node has no owner."), 'says "node"'),
        ("an answer whose id stands in no (id, text) pair", "error", answer_through_a_match, "nav.away"),
        ("a divergence nobody declared", "error", undeclared_divergence, "not declared"),
        ("a truncated value WITH a divergence row", "error", declared_truncation, "can never be declared"),
        ("a divergence row whose hash is not the server's current text", "error", declared_stale_hash, "STALE"),
        ("a divergence row for an id that no longer differs", "error", declared_but_no_longer_differs, "delete the row"),
        ("nested key -> flat dotted key (THE 0c728b1 bug)", "error", flatten_a_nested_key, "resolveKey"),
        ("en.json value is a PREFIX of the emitted text (THE 80-char truncation)", "error", server_id_text_truncated, "TRUNCATED"),
        ("delete a key from de.json", "warning", del_key, "missing 1"),
        ("blank a value in de.json", "warning", blank_value, "empty 1"),
        ("extra key in de.json (not in en.json)", "warning", extra_key, "extra 1"),
        ("locale file the manifest never lists", "error", unlisted_locale_file, "manifest does not list"),
        ("corrupt {name} -> {nmae}", "error", corrupt_named_placeholder, "placeholder drift"),
        ("corrupt %d -> %s", "error", corrupt_printf_placeholder, "placeholder drift"),
        ("drop {name} entirely", "error", drop_placeholder, "placeholder drift"),
        ("desync desktopApp bundle", "error", desync(1), "desktopApp"),
        ("desync androidApp bundle", "error", desync(2), "androidApp"),
        ("desync iosApp bundle", "error", desync(3), "iosApp"),
        ("extra file in androidApp bundle", "error", extra_file_in_mirror, "extra file"),
        ("invalid JSON in iosApp bundle", "error", invalid_json_mirror, "invalid JSON"),
        ("invalid JSON in canonical en.json", "error", invalid_json_canonical_en, "invalid JSON"),
        ("new flat dotted key (unreachable)", "error", new_flat_dotted_key, "resolveKey"),
        ("Kotlin key absent from en.json", "error", unknown_kotlin_key, "do not resolve"),
        ("Kotlin key present but flat-only", "error", kotlin_key_flat_only, "do not resolve"),
        ("manifest lists a language with no file", "error", manifest_lists_missing_lang, "fr.json is missing"),
        ("every bundle emptied (zero denominator)", "error", empty_bundle, "looked at nothing"),
        ("androidApp bundle dir deleted", "error", missing_mirror_dir, "missing"),
        ("server emits an id en.json never defines", "warning", server_id_uncovered, "no en.json entry"),
        ("server id defined but flat (unreachable)", "error", server_id_defined_but_flat, "DEFINED in en.json"),
        ("one id emitted with TWO different texts", "error", conflicting_server_id_text, "CONFLICTING English text"),
        ("nowhere to scan for emissions", "error", no_server_sources, "pass --server-src"),
    ]
def _truncate_nav_home(root: Path) -> None:
    r"""The 2026-08-05 defect, reproduced: en.json carries a PREFIX of the text the
    server actually emits. Key sets, resolvability, placeholders and mirroring all
    stay green — 55 real ids shipped this way, cut mid-word at ~80 chars, because
    the extractor's regex stopped at the first `\` of a continued Rust literal."""
    canonical = root / MIRROR_BUNDLES[0]
    path = canonical / "en.json"
    doc = load_json(path)
    doc["nav"]["home"] = doc["nav"]["home"][:4]
    _write_json(path, doc)
    _resync(root)



def _flatten_nav_home(root: Path) -> None:
    """Re-store the nested ``nav.home`` as a literal dotted top-level key in every
    locale, then re-mirror. Nothing else about the bundle changes."""
    canonical = root / MIRROR_BUNDLES[0]
    for f in locale_files(canonical):
        doc = load_json(f)
        if "nav" not in doc or not isinstance(doc["nav"], dict) or "home" not in doc["nav"]:
            continue
        value = doc["nav"].pop("home")
        if not doc["nav"]:
            del doc["nav"]
        doc["nav.home"] = value
        _write_json(f, doc)
    _resync(root)


def _resync(root: Path) -> None:
    """Re-mirror canonical into the other three bundles (so a mutation aimed at
    one check doesn't trip bundle-mirror as a side effect)."""
    canonical = root / MIRROR_BUNDLES[0]
    for b in MIRROR_BUNDLES[1:]:
        target = root / b
        for f in target.glob("*.json"):
            f.unlink()
        for f in canonical.glob("*.json"):
            shutil.copy2(f, target / f.name)


def _prove_the_debt_list_is_kept_honest(root: Path) -> int:
    """Both halves of `unlocalized-debt-current`, against the REAL tree.

    Proven here rather than as a fixture mutation because the list is a
    statement about this repository's sources: a synthetic tree emits none of
    them, so every entry reads as stale and the check would fire on every other
    mutation instead of on its own.

    It therefore needs the emitters, and says so rather than skipping: without
    them every entry reads as GONE, so the real-tree half would fail for the
    absence rather than for a defect AND the GONE half would pass VACUOUSLY —
    a green line proving nothing, which is the worse of the two. Point
    `--server-src` at a checkout.

      * COVERED — an entry that has since gained an en.json entry must fail, or
        the debt is never actually paid down;
      * GONE — an entry no longer emitted anywhere must fail, because a dead
        exemption is invisible until it quietly covers for a future
        re-introduction of the same id.
    """
    if not _emitter_src_dirs(root):
        print(
            "  FAIL  the debt list's honesty proof needs the emitters: pass "
            "--server-src <checkout>. Without them every entry reads as GONE, and "
            "the GONE half of this proof would pass without proving anything"
        )
        return 1

    global KNOWN_UNLOCALIZED  # noqa: PLW0603 - restored in the finally below
    failures = 0
    en = load_json(root / CANONICAL_BUNDLE / "en.json")

    clean, _ = check_known_unlocalized_list_is_current(root, en)
    if clean:
        print("  FAIL  the debt list is not currently honest:")
        for m in clean:
            print(f"          {m}")
        failures += 1

    # COVERED: pretend en.json defines the first entry.
    if KNOWN_UNLOCALIZED:
        doctored = json.loads(json.dumps(en))
        node = doctored
        parts = KNOWN_UNLOCALIZED[0].split(".")
        for k in parts[:-1]:
            node = node.setdefault(k, {})
            if not isinstance(node, dict):
                node = doctored
                break
        else:
            node[parts[-1]] = "now covered"
        msgs, _ = check_known_unlocalized_list_is_current(root, doctored)
        if not any("HAVE an en.json entry" in m for m in msgs):
            print("  FAIL  a COVERED debt entry did not fail the freshness check")
            failures += 1

    # GONE: an id nothing emits.
    original = KNOWN_UNLOCALIZED
    KNOWN_UNLOCALIZED = original + ("ghost.id.that.is.not.emitted",)
    try:
        msgs, _ = check_known_unlocalized_list_is_current(root, en)
        if not any("NO LONGER EMITTED" in m for m in msgs):
            print("  FAIL  a GONE debt entry did not fail the freshness check")
            failures += 1
    finally:
        KNOWN_UNLOCALIZED = original

    if failures == 0:
        print(
            f"  ok    the debt list is honest in both directions "
            f"({len(KNOWN_UNLOCALIZED)} entry(ies): covered and gone both fail)"
        )
    return failures


def _prove_the_plain_words_lists_are_kept_honest(root: Path) -> int:
    """`NOT_DRAWN` and `OLDER_SERVERS_ONLY`, against the REAL tree: clean as they stand, and every way an entry can outlive its
    reason fails. Without the emitters nothing here would prove anything (see `_prove_the_debt_list_is_kept_honest`)."""
    if not _emitter_src_dirs(root):
        print("  FAIL  the plain-words lists' honesty proof needs the emitters: pass --server-src <checkout>")
        return 1
    en = load_json(root / CANONICAL_BUNDLE / "en.json")

    def with_text(msg_id: str, text: str) -> dict:
        doc = json.loads(json.dumps(en))
        node = doc
        *path, last = msg_id.split(".")
        for part in path:
            node = node[part]
        node[last] = text
        return doc

    def and_excused(*groups: NotDrawn) -> dict:
        return {"not_drawn": NOT_DRAWN + groups}

    def and_of_older_servers(**families: str) -> dict:
        return {"older": {**OLDER_SERVERS_ONLY, **families}}

    plain = "Somebody owns this device already."
    chat_without_one = " ".join(n for n in OLDER_SERVERS_ONLY["chat"].split() if n != "self_chat")
    cases = (
        ("the server's own sentence back in the bundle",
         with_text("claim.no_identity", "no identity yet (POST /v1/self/identity)"), {}, "claim.no_identity"),
        ("an id that is no longer excused", en, {"not_drawn": NOT_DRAWN[1:]}, "auth.claim.pin_invalid"),
        ("an excused id that is worded for a person", with_text("auth.claim.pin_invalid", plain), {}, "auth.claim.pin_invalid is worded"),
        ("an excused id the server does not name", en, and_excused(NotDrawn("gone", ("ghost.id",))), "ghost.id is no longer"),
        ("an excuse the app's source no longer holds", en,
         and_excused(NotDrawn("moved", ("claim.no_route",), found=("no such line in the app",))), "'moved' no longer shows"),
        ("an excuse the app's source speaks against", en,
         and_excused(NotDrawn("asked", ("claim.no_route",), not_found=(r"\bfun claimRemote\(",))), "'asked' no longer shows"),
        ("an older server's sentence the server names again", en, and_of_older_servers(claim="no_route"), "names claim.no_route"),
        ("an older server's sentence worded for a person", with_text("chat.self_chat", plain), {}, "chat.self_chat is worded"),
        ("an older server's sentence that is gone", en, and_of_older_servers(ghost="id"), "ghost.id is gone"),
        ("an older server's sentence nobody listed", en, and_of_older_servers(chat=chat_without_one), "chat.self_chat stands among"),
    )
    failures = 0
    sources = server_named_ids(root), _app_source(root)
    clean, walked = check_server_answers_are_for_a_person(root, en, sources=sources)
    for m in clean:
        print(f"  FAIL  the plain-words lists are not currently honest: {m}")
        failures += 1
    for label, doc, lists, needle in cases:
        msgs, _ = check_server_answers_are_for_a_person(root, doc, **lists, sources=sources)
        if not any(needle in m for m in msgs):
            print(f"  FAIL  {label}: no message with {needle!r}")
            failures += 1
    if failures == 0:
        print(f"  ok    the plain-words lists are honest: {walked} sentence(s) walked, {sum(len(g.ids) for g in NOT_DRAWN)} never drawn, "
              f"{sum(len(n.split()) for n in OLDER_SERVERS_ONLY.values())} of older servers; {len(cases)} breaks, every one caught")
    return failures


def _prove_test_fixtures_are_not_server_emissions(root: Path) -> int:
    """Assert that a `#[cfg(test)]` module cannot invent a server-emitted id.

    The scanner hunts for the pair `"dotted.id", "an English sentence"`, and a
    Rust TEST FIXTURE has exactly that shape:

        raise(Warning::error("t.reduced", "a plane is shed"));

    `src/degradation.rs` produced three such phantoms on first contact — ids no
    server will ever emit, each demanding an en.json entry that would put test
    strings into the shipped product bundle in 29 languages.

    That is worth a prover of its own rather than a mutation entry, because the
    failure direction is the dangerous one: the check invented work and *looked
    like diligence while doing it*. A gate that manufactures findings is trusted
    exactly as long as it takes someone to look at one — and then not at all,
    including for the real findings sitting next to it.

    So: add a test module emitting an id en.json never defines, and show that
    (a) nothing fires, and (b) the emitted-id DENOMINATOR is unchanged — because
    a stripper that silently ate real ids too would also produce a green run.
    """
    _build_fixture(root)
    rs = root / SERVER_SRC / "fixture.rs"
    before = run_checks_synthetic(root)
    before_ids = len(server_message_ids(root))

    # The test module is inserted BEFORE the file's production emission site,
    # not appended. Appended at EOF, over-eating is invisible: blanking to
    # end-of-file destroys nothing, so a matcher that runs past the module's
    # real close still passes. Every construct here made an earlier version do
    # exactly that — `'{'` in particular ran the matcher to EOF.
    hostile = (
        "#[cfg(test)]\nmod tests {\n"
        "    // a comment with an unbalanced } brace\n"
        "    /* and a block comment with an unbalanced { one */\n"
        '    fn lit() -> &\'static str { "a } and a \\" inside" }\n'
        # UNBALANCED on purpose. An earlier fixture carried both '{' and '}',
        # which cancel — so deleting the char-literal handling outright still
        # passed. A fixture whose hazards balance tests nothing.
        "    fn open_brace() -> char { '{' }\n"
        "    fn quote() -> char { '\\'' }\n"
        "    fn unicode_close() -> char { '\\u{7d}' }\n"
        "    mod nested { fn d() { raise(m(\"t.nested\", \"a phantom one level down\")); } }\n"
        '    fn t() { raise(m("t.phantom", "an id no server will ever emit")); }\n'
        "}\n\n"
    )
    rs.write_text(hostile + rs.read_text(encoding="utf-8"), encoding="utf-8")
    after = run_checks_synthetic(root)
    after_ids = len(server_message_ids(root))

    failures = 0
    if after.errors or after.warnings:
        print("  FAIL  a #[cfg(test)] fixture was scanned as a server emission:")
        for m in after.errors + after.warnings:
            print(f"          {m}")
        failures += 1
    elif after_ids != before_ids:
        print(
            f"  FAIL  test-module stripping changed the emitted-id count "
            f"({before_ids} -> {after_ids}); a stripper that eats REAL ids also runs green"
        )
        failures += 1
    elif before.errors or before.warnings:
        print("  FAIL  the fixture was not clean before the test module was added")
        failures += 1
    else:
        print(
            f"  ok    a #[cfg(test)] fixture emits nothing and moves no denominator "
            f"({before_ids} id(s) before and after)"
        )
    return failures


def _prove_keyset_comparison_is_blind(root: Path) -> int:
    """Assert, in code, the premise of CIRISServer#366.

    Flatten a nested key into a dotted top-level key and show that:
      * the flattened key set is IDENTICAL before and after (so the old
        key-parity check could not have failed, and did not),
      * every other check is still green (valid JSON, four bundles byte-identical,
        no drift, no placeholder change),
      * key-resolvability alone goes red.

    If this ever stops holding, the mutation above has stopped reproducing the
    bug it claims to reproduce, and the self-test says so.
    """
    _build_fixture(root)
    canonical = root / MIRROR_BUNDLES[0]
    before = {f.name: set(flat_values(load_json(f))) for f in locale_files(canonical)}
    _flatten_nav_home(root)
    after = {f.name: set(flat_values(load_json(f))) for f in locale_files(canonical)}
    rep = run_checks_synthetic(root)
    resolvability = [e for e in rep.errors if e.startswith("key-resolvability")]
    other_errors = [e for e in rep.errors if not e.startswith("key-resolvability")]
    # reference-coverage and server-id-reachable also fire here — the Kotlin call
    # site and the Rust emission site for nav.home both stop resolving. Both are
    # correct: the same defect seen from the two consumer sides.
    other_errors = [
        e for e in other_errors if not e.startswith(("reference-coverage", "server-id-reachable"))
    ]
    problems: List[str] = []
    if before != after:
        problems.append("the flattened key set CHANGED — the mutation is not the #366 shape")
    if not resolvability:
        problems.append("key-resolvability did not fire")
    if other_errors:
        problems.append(f"unexpected extra errors: {other_errors}")
    if rep.warnings:
        problems.append(f"unexpected drift warnings: {rep.warnings}")
    if problems:
        print("  FAIL  key-set comparison blindness proof:")
        for p in problems:
            print(f"          {p}")
        return 1
    print(
        "  ok    key-set comparison blindness proof: flattening a nested key leaves the key set "
        "BYTE-FOR-BYTE identical (old check: green) while key-resolvability goes red"
    )
    return 0


def _prove_a_declared_divergence_passes(work: Path) -> int:
    """The other half: a rewording with a row whose hash equals the server's text is clean."""
    _build_fixture(work)
    path = work / MIRROR_BUNDLES[0] / "en.json"
    doc = load_json(path)
    doc["nav"]["home"] = "Home, in the person's words."
    _write_json(path, doc)
    _resync(work)
    f = work / DIVERGENCE_FILE
    f.parent.mkdir(parents=True, exist_ok=True)
    f.write_text("id\tserver_text_sha256\treason\nnav.home\t" + _sha("Home, the operator landing surface.")
                 + "\tperson word\n", encoding="utf-8")
    rep = run_checks_synthetic(work)
    bad = [m for m in rep.errors + rep.warnings if "server-id-text" in m or "differs from the text" in m]
    if bad:
        print("  FAIL  a declared divergence with the current hash must pass:")
        for m in bad:
            print(f"          got: {m}")
        return 1
    print("  ok    a declared divergence with the server's current hash passes")
    return 0


def self_test() -> int:
    print("Localization guard SELF-TEST — every check is broken on purpose and must fire")
    print()
    failures = 0
    with tempfile.TemporaryDirectory(prefix="loc-guard-selftest-") as td:
        pristine = Path(td) / "pristine"
        _build_fixture(pristine)
        rep = run_checks_synthetic(pristine)
        if rep.errors or rep.warnings:
            print("  FAIL  pristine fixture is not clean:")
            for m in rep.errors + rep.warnings:
                print(f"          {m}")
            failures += 1
        else:
            print(f"  ok    pristine fixture: clean ({len(rep.lines)} checks ran)")

        for label, severity, mutate, needle in _mutations():
            work = Path(td) / "work"
            if work.exists():
                shutil.rmtree(work)
            _build_fixture(work)
            mutate(work)
            rep = run_checks_synthetic(work)
            bucket = rep.errors if severity == "error" else rep.warnings
            other = rep.warnings if severity == "error" else rep.errors
            hit = [m for m in bucket if needle in m]
            strict_rc = 1 if (rep.errors or rep.warnings) else 0
            default_rc = 1 if rep.errors else 0
            want_rc = 1 if severity == "error" else 0
            if not hit:
                print(f"  FAIL  {label}: no {severity} mentioning {needle!r}")
                for m in rep.errors + rep.warnings:
                    print(f"          got: {m}")
                failures += 1
            elif default_rc != want_rc or strict_rc != 1:
                print(
                    f"  FAIL  {label}: caught, but exit codes wrong "
                    f"(default={default_rc} want {want_rc}, --strict={strict_rc} want 1)"
                )
                failures += 1
            else:
                shown = hit[0] if len(hit[0]) <= 110 else hit[0][:107] + "..."
                print(f"  ok    {label}  -> {severity} (exit {default_rc}/strict {strict_rc}): {shown}")
                if severity == "error" and other:
                    for m in other:
                        print(f"          (also warned: {m})")

        failures += _prove_a_declared_divergence_passes(Path(td) / "declared")
        failures += _prove_keyset_comparison_is_blind(Path(td) / "blind")
        failures += _prove_test_fixtures_are_not_server_emissions(Path(td) / "cfgtest")
        failures += _prove_the_debt_list_is_kept_honest(Path("."))
        failures += _prove_the_plain_words_lists_are_kept_honest(Path("."))

    print()
    if failures:
        print(f"SELF-TEST FAILED: {failures} check(s) did not fire — this gate cannot be trusted")
        return 1
    print(f"SELF-TEST PASSED: {len(_mutations())} mutation(s), every one caught with a true message")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser(description="CIRIS client localization bundle guard")
    ap.add_argument(
        "--server-src",
        action="append",
        default=[],
        metavar="PATH",
        help="checkout containing the Rust sources that emit localized message "
             "ids (a repo root, or its src/ directly). Repeatable. Required "
             "whenever <root>/src is not one — the bundles live here, the "
             "emitters live in the consumers, and the six server-id-* checks "
             "compare the two. There is no way to declare the absence: without "
             "this the run FAILS and tells you to pass it",
    )
    ap.add_argument(
        "--strict",
        action="store_true",
        help="treat translation drift (missing/empty/extra keys) as a failure too",
    )
    ap.add_argument(
        "--print-divergence",
        action="store_true",
        help="print `id<TAB>server_text_sha256<TAB>reason` rows for the current differences between en.json and the "
             "server's text (needs --server-src); the file is generated, not typed",
    )
    ap.add_argument(
        "--self-test",
        action="store_true",
        help="mutation-verify the guard against a synthetic bundle and exit",
    )
    ap.add_argument(
        "--root",
        default=str(REPO_ROOT),
        help="repo root to check (default: the repo this script lives in)",
    )
    args = ap.parse_args()

    global EMITTER_ROOTS, EMITTER_FOR_ROOT  # noqa: PLW0603 - CLI-set
    EMITTER_ROOTS = tuple(Path(p) for p in args.server_src)

    if args.self_test:
        # `_prove_the_debt_list_is_kept_honest` and its plain-words sibling grade the real tree at CWD;
        # every other part of the self-test grades a fixture, and must not see
        # the pointer.
        EMITTER_FOR_ROOT = Path(".").resolve()
        return self_test()

    EMITTER_FOR_ROOT = Path(args.root).resolve()

    root = Path(args.root).resolve()
    if not (root / CANONICAL_BUNDLE).exists():
        print(f"ERROR: canonical bundle not found at {root / CANONICAL_BUNDLE}")
        return 1
    if args.print_divergence:
        return print_divergence(root)
    return _print_report(root, run_checks(root), args.strict)


if __name__ == "__main__":
    sys.exit(main())
