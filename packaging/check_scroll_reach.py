#!/usr/bin/env python3
"""EVERY SCREEN SCROLLS, ON EVERY BRANCH, IN A CONTAINER THE HARNESS CAN DRIVE. HEURISTIC.

    python3 packaging/check_scroll_reach.py              # the gate: nonzero on a finding not in the baseline
    python3 packaging/check_scroll_reach.py --self-test  # each plant red, each clean twin green
    python3 packaging/check_scroll_reach.py --list       # every finding, with file:line and function

WHY. On 0.6.15 (Android, the circles shell) the owner could not scroll People down to what had arrived under the
add card: over an EMPTY contact list the screen drew the forced add card and the contact requests (CSD-109)
straight into a plain `Column`, and only the populated branch was a `LazyColumn`. On a phone the card filled the
window and the request below it was drawn past the fold with nothing to scroll. His rule: "make sure we can scroll
everywhere". This check is the static half of that rule; CIRISHarness's scroll-reach option is the runtime half
(it scrolls each visited screen's drivable containers to their end and fails on a tagged element left out of reach).

WHAT IT ASKS, per screen-level composable (a `@Composable fun` whose name ends in Screen, ScreenBody, Page or
DestinationBody, or whose body holds a `Scaffold(`), in `ui/screens/**` and `ui/shell/`:
  1. unscrolled   A variable-height draw (`forEach`, `forEachIndexed`, a `for` loop, `repeat`, or a call to a
                  composable named `*Section` / `*List`) whose nearest layout is a `Column` with no scroll
                  container anywhere above it. Inside a `Row`/`FlowRow`/`LazyRow` it runs across, not down, and
                  is not counted. Every branch is read: the walk does not stop at an `if`, a `when` or a `return`.
And, in every composable of those files (a bare container is undrivable wherever it sits):
  2. bare-scroll  `verticalScroll(...)` over a state that is not `rememberTestableScrollState(...)` (or a `val`
                  bound to one in the same file). `/scroll` cannot reach it (CIRISClient#33, #44).
  3. bare-lazy    A `LazyColumn` / `LazyVerticalGrid` whose `state =` is not `rememberTestableLazyListState(...)`
                  (or a `val` bound to one), or that has no `state =` at all (CIRISClient#427).
`testableVerticalScroll(...)` and the two testable states are the drivable forms (platform/TestableScroll.kt).

WHAT IT DOES NOT SEE (it is a reading of the text, not a layout):
  - Height. A fixed `Column` of four short rows passes, and so does a `Column` of one card taller than a phone.
    A composable that is not named `*Section`/`*List` and draws a long block (a big card, a lambda kept in a
    `val` and called inside the column) is not counted. The runtime half sees heights; this does not.
  - Content inside a dialog, a sheet, a menu or a top/bottom bar (`*Dialog`, `*Sheet`, `DropdownMenu`, `Popup`,
    `TopAppBar`, `ScreenTopBar`, ...): those are their own surfaces, skipped whole.
  - A screen whose scroll container lives in its caller (a body hosted in someone else's `LazyColumn` item).
    Name such a body `*Section`/`*Card`, not `*Screen`, or it is read as a screen.
  - Kotlin it cannot balance: a function whose braces do not close is reported as a parse failure, never passed.

The baseline (packaging/scroll_reach_baseline.json) holds findings that are known and argued, each with a why;
a baseline entry no longer found fails too, so the list only shrinks. Stdlib only.
"""
from __future__ import annotations

import argparse
import json
import pathlib
import re
import sys
import tempfile
from dataclasses import dataclass

ROOT = pathlib.Path(__file__).resolve().parents[1]
UI = ROOT / "client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui"
SCAN = (UI / "screens", UI / "shell")
BASELINE = ROOT / "packaging/scroll_reach_baseline.json"

SCREEN_NAME = re.compile(r"(Screen|ScreenBody|Page|DestinationBody)$")
COMPOSABLE_FUN = re.compile(
    r"@Composable\s+(?:@\w+(?:\([^)]*\))?\s+)*(?:(?:private|internal|public|inline|override|actual)\s+)*"
    r"fun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(")
CALL = re.compile(r"(?:(?<=\.)|(?<![\w.]))([A-Za-z_]\w*)\s*(?=[({])")
LAZY = {"LazyColumn", "LazyVerticalGrid", "LazyVerticalStaggeredGrid"}
ACROSS = {"Row", "FlowRow", "LazyRow", "LazyHorizontalGrid", "ScrollableTabRow", "TabRow"}
BOUNDARY = re.compile(r"^(?:\w*Dialog|\w*Sheet|DropdownMenu|ExposedDropdownMenu\w*|Popup|TopAppBar|"
                      r"CenterAlignedTopAppBar|ScreenTopBar|BottomAppBar|NavigationBar|AnimatedVisibility)$")
VARIABLE_CALL = re.compile(r"^[A-Z]\w*(?:Section|List)$")
LOOPS = {"forEach", "forEachIndexed", "repeat"}
KEYWORDS = {"if", "when", "while", "for", "catch", "return", "else", "try", "fun", "object", "class"}


@dataclass(frozen=True)
class Finding:
    path: str
    line: int
    function: str
    kind: str
    what: str

    def key(self) -> str:
        # Lines move; the baseline holds a finding by file, function, kind and what.
        return f"{self.path}::{self.function}::{self.kind}::{self.what}"


def blank(text: str) -> str:
    """Comments and string contents to spaces, newlines kept, so offsets and line numbers survive."""
    out = list(text)
    i, n = 0, len(text)

    def wipe(a: int, b: int) -> None:
        for k in range(a, b):
            if out[k] != "\n":
                out[k] = " "

    while i < n:
        c = text[i]
        if text.startswith("//", i):
            j = text.find("\n", i)
            j = n if j < 0 else j
            wipe(i, j)
            i = j
        elif text.startswith("/*", i):
            depth, j = 1, i + 2
            while j < n and depth:
                if text.startswith("/*", j):
                    depth, j = depth + 1, j + 2
                elif text.startswith("*/", j):
                    depth, j = depth - 1, j + 2
                else:
                    j += 1
            wipe(i, j)
            i = j
        elif text.startswith('"""', i):
            j = text.find('"""', i + 3)
            j = n if j < 0 else j + 3
            wipe(i + 3, j - 3)
            i = j
        elif c == '"':
            # A `${...}` template is code, and may hold strings of its own ("${if (a) "x" else "y"}"):
            # skip it by its braces. Its content is never a layout call, so it is wiped with the string.
            j = _string_end(text, i)
            wipe(i + 1, j - 1)
            i = j
        elif c == "'":
            j = i + 1
            while j < n and text[j] != "'" and text[j] != "\n":
                j += 2 if text[j] == "\\" else 1
            wipe(i + 1, j)
            i = j + 1
        else:
            i += 1
    return "".join(out)


def _string_end(text: str, i: int) -> int:
    """Index just past the `"` that closes the one-line string opening at text[i]."""
    n, j = len(text), i + 1
    while j < n and text[j] != "\n":
        c = text[j]
        if c == "\\":
            j += 2
        elif c == '"':
            return j + 1
        elif text.startswith("${", j):
            depth, j = 1, j + 2
            while j < n and depth:
                if text[j] == '"':
                    j = _string_end(text, j)
                    continue
                depth += {"{": 1, "}": -1}.get(text[j], 0)
                j += 1
        else:
            j += 1
    return j


class Unbalanced(Exception):
    pass


def close(text: str, i: int) -> int:
    """Index just past the bracket that closes the one at text[i]."""
    pairs = {"(": ")", "{": "}", "[": "]"}
    stack = [pairs[text[i]]]
    j = i + 1
    while j < len(text):
        c = text[j]
        if c in pairs:
            stack.append(pairs[c])
        elif c in ")}]":
            if not stack or c != stack[-1]:
                raise Unbalanced(j)
            stack.pop()
            if not stack:
                return j + 1
        j += 1
    raise Unbalanced(i)


@dataclass(frozen=True)
class Ctx:
    scroll: bool = False
    layout: str | None = None


def testable_vals(text: str) -> set[str]:
    """`val x = rememberTestable...(` and `val x by ...`: names bound to a drivable state in this file."""
    return set(re.findall(r"\bval\s+(\w+)\s*=\s*rememberTestable(?:Scroll|LazyList|LazyGrid)State\(", text))


def drivable_state(args: str, vals: set[str]) -> bool:
    m = re.search(r"\bstate\s*=\s*([\w.]+)\s*(\(|,|\)|$)", args)
    if not m:
        return False
    name = m.group(1)
    return name.startswith("rememberTestable") or name in vals


class Walker:
    def __init__(self, text: str, path: str, function: str, screen: bool, vals: set[str], lines: list[int],
                 containers: frozenset[str] = frozenset()):
        self.t, self.path, self.fn, self.screen, self.vals, self.lines = text, path, function, screen, vals, lines
        # Composables that ARE a drivable scroll container (a `*List` holding its own LazyColumn): drawing one
        # into a Column is the list, not content above it.
        self.containers = containers
        self.found: list[Finding] = []

    def line(self, pos: int) -> int:
        lo, hi = 0, len(self.lines)
        while lo < hi:
            mid = (lo + hi) // 2
            if self.lines[mid] <= pos:
                lo = mid + 1
            else:
                hi = mid
        return lo + 1  # newlines before pos, so a 1-based line

    def add(self, pos: int, kind: str, what: str) -> None:
        self.found.append(Finding(self.path, self.line(pos), self.fn, kind, what))

    def walk(self, a: int, b: int, ctx: Ctx) -> None:
        t = self.t
        i = a
        while i < b:
            m = CALL.search(t, i, b)
            if not m:
                return
            name = m.group(1)
            dot = m.start() > 0 and t[m.start() - 1] == "."
            p = m.end()
            while p < b and t[p] in " \t\r\n":
                p += 1
            args_span = None
            if t[p] == "(":
                q = close(t, p)
                args_span = (p + 1, q - 1)
                p2 = q
                while p2 < b and t[p2] in " \t\r\n":
                    p2 += 1
                lam_span = None
                if p2 < b and t[p2] == "{" and name not in KEYWORDS:
                    e = close(t, p2)
                    lam_span = (p2 + 1, e - 1)
                    nxt = e
                else:
                    nxt = q
            else:  # `{`
                e = close(t, p)
                lam_span = (p + 1, e - 1)
                nxt = e
            if name == "for" and not dot:
                self._variable(m.start(), "for loop", ctx)
            elif dot and name in LOOPS or (not dot and name == "repeat"):
                self._variable(m.start(), name, ctx)
            elif not dot and VARIABLE_CALL.match(name) and name not in self.containers:
                self._variable(m.start(), name, ctx)

            if not dot and BOUNDARY.match(name):
                i = nxt
                continue
            args = t[args_span[0]:args_span[1]] if args_span else ""
            child = ctx
            if not dot and name in LAZY:
                if not drivable_state(args, self.vals):
                    self.add(m.start(), "bare-lazy", name)
                child = Ctx(scroll=True, layout="column")
            elif not dot and name == "Column":
                scrolls = "testableVerticalScroll(" in args or "verticalScroll(" in args
                child = Ctx(scroll=ctx.scroll or scrolls, layout="column")
            elif not dot and name in ACROSS:
                child = Ctx(scroll=ctx.scroll, layout="row")
            if name == "verticalScroll":
                first = re.sub(r"^state\s*=\s*", "", args.strip()).split(",")[0].strip()
                if not (first.startswith("rememberTestableScrollState(") or first in self.vals):
                    self.add(m.start(), "bare-scroll", "verticalScroll(" + re.sub(r"\s+", " ", args.strip())[:60] + ")")
            if args_span:
                self.walk(args_span[0], args_span[1], child if name not in ("Scaffold",) else ctx)
            if lam_span:
                self.walk(lam_span[0], lam_span[1], child)
            i = nxt

    def _variable(self, pos: int, what: str, ctx: Ctx) -> None:
        if self.screen and not ctx.scroll and ctx.layout == "column":
            self.add(pos, "unscrolled", what)


DRIVABLE = re.compile(r"\bLazyColumn\s*\(|testableVerticalScroll\s*\(|rememberTestable(?:Scroll|LazyList)State\s*\(")


def self_scrolling(raw: str) -> set[str]:
    """Composables in this text whose own body is a drivable scroll container."""
    text = blank(raw)
    out: set[str] = set()
    for m in COMPOSABLE_FUN.finditer(text):
        try:
            k = close(text, m.end() - 1)
            while k < len(text) and text[k] not in "{=":
                k += 1
            if k < len(text) and text[k] == "{" and DRIVABLE.search(text[k:close(text, k)]):
                out.add(m.group(1))
        except Unbalanced:
            continue
    return out


def scan_text(raw: str, path: str, containers: frozenset[str] | None = None) -> tuple[list[Finding], list[str]]:
    text = blank(raw)
    if containers is None:
        containers = frozenset(self_scrolling(raw))
    lines = [k for k, c in enumerate(text) if c == "\n"]
    vals = testable_vals(text)
    found: list[Finding] = []
    errors: list[str] = []
    for m in COMPOSABLE_FUN.finditer(text):
        name = m.group(1)
        try:
            params_end = close(text, m.end() - 1)
        except Unbalanced:
            errors.append(f"{path}: {name}: parameters do not close")
            continue
        # Skip a return type (`: Unit`) up to the body.
        k = params_end
        while k < len(text) and text[k] not in "{=":
            if text[k] == "@" or text.startswith("fun ", k):
                break
            k += 1
        if k >= len(text) or text[k] != "{":
            continue  # an expression body or an abstract one: nothing to walk
        try:
            end = close(text, k)
        except Unbalanced:
            errors.append(f"{path}: {name}: body does not close")
            continue
        body = text[k + 1:end - 1]
        screen = bool(SCREEN_NAME.search(name)) or "Scaffold(" in body
        w = Walker(text, path, name, screen, vals, lines, containers)
        try:
            w.walk(k + 1, end - 1, Ctx())
        except Unbalanced as e:
            errors.append(f"{path}: {name}: brackets do not balance near offset {e.args[0]}")
            continue
        found.extend(w.found)
    # A finding inside a nested composable fun is reported once, by the innermost: drop outer duplicates.
    seen: dict[tuple[int, str, str], Finding] = {}
    for f in found:
        seen[(f.line, f.kind, f.what)] = f
    return sorted(seen.values(), key=lambda f: (f.path, f.line, f.kind)), errors


def scan(roots=SCAN, base: pathlib.Path = ROOT) -> tuple[list[Finding], list[str], int]:
    found: list[Finding] = []
    errors: list[str] = []
    files = 0
    sources = [(f, f.read_text(encoding="utf-8")) for r in roots for f in sorted(r.rglob("*.kt"))]
    containers = frozenset(n for _, raw in sources for n in self_scrolling(raw))
    for f, raw in sources:
        files += 1
        fs, es = scan_text(raw, str(f.relative_to(base)), containers)
        found += fs
        errors += es
    return found, errors, files


def load_baseline() -> dict[str, str]:
    if not BASELINE.exists():
        return {}
    data = json.loads(BASELINE.read_text())
    return {row["key"]: row["why"] for row in data.get("findings", [])}


def gate() -> int:
    found, errors, files = scan()
    if files == 0:
        print("::error::check_scroll_reach: no Kotlin found under ui/screens or ui/shell: a check that reads nothing is not a pass")
        return 1
    composables = sum(len(COMPOSABLE_FUN.findall(blank(f.read_text(encoding="utf-8")))) for r in SCAN for f in r.rglob("*.kt"))
    if composables == 0:
        print("::error::check_scroll_reach: no @Composable fun parsed in the scanned files: the parser is broken, not the tree clean")
        return 1
    base = load_baseline()
    bad = False
    for e in errors:
        print(f"::error::check_scroll_reach: parse failure (never a pass): {e}")
        bad = True
    keys = {f.key() for f in found}
    for f in found:
        if f.key() in base:
            continue
        bad = True
        print(f"::error file={f.path},line={f.line}::{f.kind}: {f.what} in {f.function} -- "
              + {"unscrolled": "a variable-height draw in a Column with no drivable scroll container above it",
                 "bare-scroll": "verticalScroll over a state /scroll cannot reach: use testableVerticalScroll(name = ...)",
                 "bare-lazy": "a lazy list over a state /scroll cannot reach: state = rememberTestableLazyListState(name = ...)"}[f.kind])
    for k in sorted(set(base) - keys):
        bad = True
        print(f"::error::check_scroll_reach: baseline entry no longer found, delete it: {k}")
    print(f"check_scroll_reach (heuristic: true): {files} files, {composables} composables, "
          f"{len(found)} finding(s), {len(base)} baselined")
    if bad:
        return 1
    print("[OK] every screen body scrolls in a drivable container on every branch (heuristic)")
    return 0


# ── self-test ────────────────────────────────────────────────────────────────

_PLANTS = {
    # The 0.6.15 People defect, reduced: sections drawn into the plain Column on the empty branch.
    "empty_branch_section": ("unscrolled", '''
@Composable
fun PeopleScreen(empty: Boolean) {
    Scaffold { p ->
        Column(Modifier.fillMaxSize().padding(p)) {
            if (empty) {
                ContactRequestsSection(vm)
                return@Column
            }
            LazyColumn(state = rememberTestableLazyListState(name = "x")) { item { ContactRequestsSection(vm) } }
        }
    }
}
'''),
    "forEach_in_column": ("unscrolled", '''
@Composable
internal fun FilesPage(rows: List<String>) {
    Column(Modifier.fillMaxSize()) { rows.forEach { Text(it) } }
}
'''),
    "for_in_column": ("unscrolled", '''
@Composable
fun ThingsScreen(rows: List<String>) {
    Column { for (r in rows) { Text(r) } }
}
'''),
    "bare_vertical_scroll": ("bare-scroll", '''
@Composable
fun AboutScreen() {
    Column(Modifier.verticalScroll(rememberScrollState())) { Text("a") }
}
'''),
    "bare_lazy": ("bare-lazy", '''
@Composable
fun LogsScreen(rows: List<String>) {
    LazyColumn(state = rememberLazyListState()) { items(rows) { Text(it) } }
}
'''),
    "lazy_no_state": ("bare-lazy", '''
@Composable
private fun RowsPart(rows: List<String>) {
    LazyColumn(Modifier.fillMaxSize()) { items(rows) { Text(it) } }
}
'''),
    # The #427 pattern: an open filters panel above a list that takes what is left.
    "section_above_list": ("unscrolled", '''
@Composable
fun AuditScreen(open: Boolean) {
    Column(Modifier.fillMaxSize()) {
        if (open) AuditFiltersSection(f)
        LazyColumn(state = rememberTestableLazyListState(name = "audit")) { items(rows) { Text(it) } }
    }
}
'''),
}

_CLEAN = {
    "empty_branch_section": '''
@Composable
fun PeopleScreen(empty: Boolean) {
    Scaffold { p ->
        Column(Modifier.fillMaxSize().padding(p)) {
            LazyColumn(state = rememberTestableLazyListState(name = "x")) {
                item { ContactRequestsSection(vm) }
                if (empty) item { Text("empty") }
            }
        }
    }
}
''',
    "forEach_in_column": '''
@Composable
internal fun FilesPage(rows: List<String>) {
    // rows.forEach { } in a comment, and "Column { rows.forEach {} }" in a string, are not code
    Column(Modifier.fillMaxSize().testableVerticalScroll(name = "files")) { rows.forEach { Text(it) } }
    Row { rows.forEach { Chip(it) } }
}
''',
    "for_in_column": '''
@Composable
fun ThingsScreen(rows: List<String>) {
    val s = rememberTestableScrollState(name = "things")
    Column(Modifier.verticalScroll(s)) { for (r in rows) { Text(r) } }
}
''',
    "bare_vertical_scroll": '''
@Composable
fun AboutScreen() {
    Column(Modifier.testableVerticalScroll(name = "about")) { Text("a") }
}
''',
    "bare_lazy": '''
@Composable
fun LogsScreen(rows: List<String>) {
    val ls = rememberTestableLazyListState(name = "logs")
    LazyColumn(state = ls) { items(rows) { Text(it) } }
}
''',
    "lazy_no_state": '''
@Composable
private fun RowsPart(rows: List<String>) {
    LazyColumn(Modifier.fillMaxSize(), state = rememberTestableLazyListState(name = "rows")) { items(rows) { Text(it) } }
    AlertDialog(text = { Column { rows.forEach { Text(it) } } })
}
''',
    "section_above_list": '''
@Composable
fun AuditScreen(open: Boolean) {
    Column(Modifier.fillMaxSize()) {
        Text("${if (open) "a" else "b"} } {")   // a template holding strings and braces is not code
        ChatMessageList(rows)                  // a *List that IS a drivable list is the list, not content above it
    }
}

@Composable
private fun ChatMessageList(rows: List<String>) {
    LazyColumn(state = rememberTestableLazyListState(name = "chat")) {
        item { AuditFiltersSection(f) }
        items(rows) { Text(it) }
    }
}
''',
}


def self_test() -> int:
    ok = True
    for name, (kind, src) in _PLANTS.items():
        fs, es = scan_text(src, f"plant/{name}.kt")
        kinds = {f.kind for f in fs}
        if es or kind not in kinds:
            ok = False
            print(f"[FAIL] plant {name}: expected a {kind} finding, got {sorted(kinds)} errors={es}")
        else:
            print(f"[ok] plant {name}: red ({kind})")
        cfs, ces = scan_text(_CLEAN[name], f"clean/{name}.kt")
        if cfs or ces:
            ok = False
            print(f"[FAIL] clean {name}: expected nothing, got {[(f.kind, f.what) for f in cfs]} errors={ces}")
        else:
            print(f"[ok] clean {name}: green")
    # Unbalanced Kotlin is a failure, never a pass.
    _, es = scan_text("@Composable\nfun BrokenScreen() {\n    Column {\n", "plant/broken.kt")
    if not es:
        ok = False
        print("[FAIL] plant broken: an unbalanced body parsed as clean")
    else:
        print("[ok] plant broken: reported as a parse failure")
    # A scan that finds no Kotlin at all fails loudly.
    with tempfile.TemporaryDirectory() as d:
        _, _, files = scan((pathlib.Path(d),), pathlib.Path(d))
        if files != 0:
            ok = False
    print("[OK] self-test" if ok else "[FAIL] self-test")
    return 0 if ok else 1


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--self-test", action="store_true")
    ap.add_argument("--list", action="store_true")
    a = ap.parse_args()
    if a.self_test:
        return self_test()
    if a.list:
        found, errors, files = scan()
        base = load_baseline()
        for f in found:
            mark = " [baselined]" if f.key() in base else ""
            print(f"{f.path}:{f.line}: {f.kind}: {f.what} in {f.function}{mark}")
        for e in errors:
            print(f"PARSE: {e}")
        print(f"{len(found)} finding(s) in {files} files (heuristic: true)")
        return 0
    return gate()


if __name__ == "__main__":
    sys.exit(main())
