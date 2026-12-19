#!/usr/bin/env python3
"""No method of :shared may come near the JVM's limit on a method's code (CIRISClient#535).

    ./gradlew -p client :shared:compileKotlinDesktop :shared:compileDebugKotlinAndroid \
        && python3 packaging/check_method_size.py              # both outputs, under client/shared/build
    python3 packaging/check_method_size.py --target desktop    # one of them
    python3 packaging/check_method_size.py --classes DIR       # any directory of compiled classes
    python3 packaging/check_method_size.py --top 20            # list the twenty largest methods
    python3 packaging/check_method_size.py --self-test         # plant each defect and see it go red

WHAT HAPPENED. A method's bytecode may be at most 65,535 bytes long (JVMS §4.7.3: `code_length` is less than 65536).
From 2026-12-16 to 2026-12-18 main did not compile for Android: the shell's screen switch, one `when` inside one
composable lambda (`CIRISAppKt$CIRISApp$..$mainScreenContent$1.invoke`), passed the limit on Android and
`:shared:compileDebugKotlinAndroid` died with `MethodTooLargeException`. The pull request build compiled desktop only,
where the same method was 63,017 bytes, so no run said so; only the scheduled five-platform run's Android leg noticed,
four runs in a row. #516 moved four screens out of the switch and brought it to 49,167 bytes on Android.

WHAT THIS READS. The class files the compilers wrote, parsed here with `struct` (no JDK, no Gradle, no javap), so the
check runs at a keyboard exactly as in CI. Every method that has code is measured, in EVERY class of :shared's
output, not only `CIRISAppKt*`: the limit is per method, whichever method it is, and any method of :shared that
crosses it stops the build the same way. Reading the other 71,000 methods costs about a second and names the next
candidate before it is a failure: after the switch come the shell's own composable (CIRISAppKt.CIRISApp, 33,867 bytes
on Android) and the generated dimension table's initializer (Dim.<clinit>, 22,569), which grows with the registry.

THE TWO OUTPUTS. The desktop target compiles to `classes/kotlin/desktop/main`, Android's debug variant to
`tmp/kotlin-classes/debug`. They are the same Kotlin and not the same bytes: Android's debug build carries the
Compose compiler's source information (415 `sourceInformation` calls in the switch, against 30 on desktop), so the
switch is larger there, which is how it failed on Android while desktop was 63,017. The budget is held on both, and
the larger decides. The release variant, which the tag's AAR is built from, carries none: its switch is the desktop
size. So no tag build would have caught 2026-12-16 either; only a debug build did. iOS and the web are not JVM targets.

NOT A RELEASE GATE (packaging/gates.sh). The gates run before anything is compiled, at the keyboard and in
publish.yml's Gates step, and this reads a compile's output, so there it could only pass on nothing or make every
gate run a build. What ships is compiled by the tag's own legs, which hold the JVM's limit for what ships. The budget
is a rule for while the code is written, where splitting a method is cheap: build.yml's gradle job runs it on every
change to the client, in its pull request or in its push to main.

A parser that finds nothing where something plainly exists fails loudly (AGENTS.md, Gate Rules): a missing directory,
a directory without a class file, a class file that does not parse to its last byte, an output in which no method has
code, and an output holding much less than the other (what a failed compile leaves, SHARED_FLOOR) are each an error,
never a pass.
"""

from __future__ import annotations

import argparse
import struct
import sys
import tempfile
from pathlib import Path
from typing import NamedTuple

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / "client" / "shared" / "build"

#: JVMS §4.7.3: "The value of the code_length item must be greater than zero ... and less than 65536."
JVM_LIMIT = 65_535

# THE BUDGET, and why it is this number.
#
# Measured on origin/main aaf544e6 (2026-12-18). The largest method of :shared is the shell's screen switch,
# CIRISAppKt$CIRISApp$38$1$mainScreenContent$1.invoke:
#
#     Android, debug     49,234 bytes   (#516 reported 49,167 when it merged)
#     desktop            46,151 bytes   (javap agrees: its last instruction, a one-byte return, is at 46,150)
#     Android, release   46,151 bytes
#
# What an arm of the switch costs, read from the same bytecode (an arm: the code from one test of the screen to the
# next; there are 86). On Android the median is 322 bytes, the mean 552, the largest 2,978 (Login). A screen written
# inline in its arm costs its whole body: the four #516 moved out (the call screen, Skill Studio, Adapters, Wise
# Authority) were about 4,200 bytes each on desktop (the switch was 63,017 bytes there before #516 and is 46,151
# now), about 4,500 on Android, and their arms are now calls of 46 to 63 bytes.
#
# 56,000 is 85% of the limit, and both of its gaps come from those figures:
#   * 6,766 bytes from today's switch to the budget: about twelve arms of today's average, or a screen and a half
#     written inline. Room for the work in flight, which adds no arm before the switch is split by destination (#535,
#     CSD-149), and not room to put off that split.
#   * 9,535 bytes from the budget to the JVM's limit: two inline screens of #516's size on Android. A change this
#     budget passes cannot be one the compiler refuses, unless it adds more than two such screens at once, and then the
#     Android compile in the same run refuses it anyway.
# Raising it buys a release or two before the same failure. Do not.
#
# WHEN IT FAILS, on the switch: give the screen you added a function of its own (a `@Composable` of its own, or a
# lambda beside the switch that the arm calls, as #516 did), so its body is compiled into its own method and the arm
# is a call. When it fails on any other method the answer is the same: split that method. Only splitting a method
# makes it smaller.
BUDGET = 56_000

TARGETS = {
    # target -> (output directory under client/shared/build, the task that writes it)
    "desktop": ("classes/kotlin/desktop/main", ":shared:compileKotlinDesktop"),
    "android": ("tmp/kotlin-classes/debug", ":shared:compileDebugKotlinAndroid"),
}

# A COMPILE THAT FAILED LEAVES A PARTIAL DIRECTORY BEHIND. Seen while planting the defect this check exists for: after
# :shared:compileDebugKotlinAndroid died on MethodTooLargeException, tmp/kotlin-classes/debug held 527 classes, the
# switch's among the missing, and a reading of it would have found nothing large. The two outputs compile the same
# common code, so each holds nearly all of the other's classes (on aaf544e6: 9,006 class names in both, 177 in
# desktop's alone, 242 in Android's: 98% and 97%). An output holding under this share of another's is refused, not
# measured. It catches a compile cut short by much, not one that died near its end: at a keyboard, run this after the
# compile with `&&`, as the CI steps run in order and stop at the first failure.
SHARED_FLOOR = 0.90

# Constant pool entries: tag -> bytes after the tag (JVMS §4.4). Utf8 (1) carries its own length. Long (5) and
# Double (6) take two slots of the pool.
_CONSTANT_SIZES = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2,
                   20: 2}


class ClassFileError(Exception):
    """A file that should be a class file and does not parse as one."""


class Method(NamedTuple):
    code: int          # code_length, bytes
    owner: str         # the class, dotted
    name: str
    descriptor: str
    target: str


def parse(data: bytes, where: str) -> tuple:
    """(class name, [(method name, descriptor, code length)]) of one class file. Raises ClassFileError."""
    try:
        magic, _minor, _major, count = struct.unpack_from(">IHHH", data, 0)
        if magic != 0xCAFEBABE:
            raise ClassFileError(f"{where}: not a class file (magic {magic:#010x})")
        pos = 10
        utf8: dict = {}
        class_names: dict = {}
        i = 1
        while i < count:
            tag = data[pos]
            pos += 1
            if tag == 1:
                (n,) = struct.unpack_from(">H", data, pos)
                raw = data[pos + 2:pos + 2 + n]
                if len(raw) != n:
                    raise ClassFileError(f"{where}: the constant pool runs past the end of the file")
                utf8[i] = raw.decode("utf-8", "replace")      # modified UTF-8; names here are ASCII in practice
                pos += 2 + n
            elif tag in _CONSTANT_SIZES:
                if tag == 7:
                    (class_names[i],) = struct.unpack_from(">H", data, pos)
                pos += _CONSTANT_SIZES[tag]
                if tag in (5, 6):
                    i += 1
            else:
                raise ClassFileError(f"{where}: unknown constant pool tag {tag} at entry {i}")
            i += 1
        _access, this_class, _super, n_interfaces = struct.unpack_from(">HHHH", data, pos)
        pos += 8 + 2 * n_interfaces
        (n_fields,) = struct.unpack_from(">H", data, pos)
        pos += 2
        for _ in range(n_fields):
            (n_attributes,) = struct.unpack_from(">H", data, pos + 6)
            pos += 8
            for _ in range(n_attributes):
                (length,) = struct.unpack_from(">I", data, pos + 2)
                pos += 6 + length
        (n_methods,) = struct.unpack_from(">H", data, pos)
        pos += 2
        methods = []
        for _ in range(n_methods):
            _flags, name_index, descriptor_index, n_attributes = struct.unpack_from(">HHHH", data, pos)
            pos += 8
            for _ in range(n_attributes):
                attribute_index, length = struct.unpack_from(">HI", data, pos)
                pos += 6
                if utf8.get(attribute_index) == "Code":
                    _max_stack, _max_locals, code_length = struct.unpack_from(">HHI", data, pos)
                    if not 0 < code_length <= JVM_LIMIT or code_length + 12 > length:
                        raise ClassFileError(f"{where}: a Code attribute of {length} bytes claims {code_length} "
                                             "bytes of code, which no compiler writes: the parse is wrong")
                    methods.append((utf8[name_index], utf8[descriptor_index], code_length))
                pos += length
        (n_attributes,) = struct.unpack_from(">H", data, pos)
        pos += 2
        for _ in range(n_attributes):
            (length,) = struct.unpack_from(">I", data, pos + 2)
            pos += 6 + length
        # The last attribute must end on the last byte. A parser that misjudged any size above would almost never
        # land exactly here, so this is what makes a misreading an error instead of a wrong number.
        if pos != len(data):
            raise ClassFileError(f"{where}: parsed to byte {pos} of {len(data)}: the parse is out of step")
        name = utf8[class_names[this_class]]
    except (struct.error, IndexError, KeyError) as e:
        raise ClassFileError(f"{where}: truncated or malformed ({type(e).__name__}: {e})") from None
    return name.replace("/", "."), methods


class Reading(NamedTuple):
    target: str
    directory: Path
    classes: int
    methods: list      # [Method], every method that has code
    names: frozenset   # every class file, relative to the directory


def read(target: str, directory: Path) -> Reading:
    """Every method with code in every class file under `directory`. Raises ClassFileError when there is none."""
    if not directory.is_dir():
        raise ClassFileError(f"{target}: {directory} does not exist; compile it first "
                             f"({TARGETS[target][1] if target in TARGETS else 'the compile that writes it'})")
    files = sorted(directory.rglob("*.class"))
    if not files:
        raise ClassFileError(f"{target}: no class file under {directory}: a directory of nothing is not a pass")
    methods = []
    for f in files:
        owner, found = parse(f.read_bytes(), str(f))
        methods += [Method(code, owner, name, descriptor, target) for name, descriptor, code in found]
    if not methods:
        raise ClassFileError(f"{target}: {len(files)} class file(s) under {directory} and not one method with code: "
                             "the classes plainly have methods, so the parser is broken")
    return Reading(target, directory, len(files), methods, frozenset(f.relative_to(directory).as_posix() for f in files))


def whole(readings: list) -> None:
    """Refuse an output that holds much less than another output of the same code (SHARED_FLOOR)."""
    for a in readings:
        for b in readings:
            common = len(a.names & b.names)
            if a is not b and common < SHARED_FLOOR * len(b.names):
                raise ClassFileError(
                    f"{a.target}: holds {common:,} of the {len(b.names):,} classes {b.target} compiled from the same "
                    f"code. A compile that failed or was stopped leaves a partial directory: compile {a.target} again "
                    "(it must succeed) and read it after")


def judge(readings: list, budget: int, top: int, out=sys.stdout) -> int:
    """Print the board; 0 when every method is within the budget, 1 when one is over."""
    def say(line: str = "") -> None:
        print(line, file=out)

    say(f"method size: budget {budget:,} bytes of code per method; the JVM refuses more than {JVM_LIMIT:,}")
    every = []
    for r in readings:
        largest = max(r.methods)
        say(f"  {r.target:<8} {r.classes:>6,} classes {len(r.methods):>7,} methods   largest {largest.code:>6,} "
            f"({largest.code / budget:.1%} of the budget)  {largest.owner}.{largest.name}")
        every += r.methods
    every.sort(reverse=True)
    say(f"  the {min(top, len(every))} largest:")
    for m in every[:top]:
        say(f"    {m.code:>6,}  {m.target:<8} {m.owner}.{m.name}")
    over = [m for m in every if m.code > budget]
    if not over:
        largest = every[0]
        say(f"[OK] every method is within the budget: the largest, {largest.code:,} bytes on {largest.target}, "
            f"has {budget - largest.code:,} to spare")
        return 0
    for m in over:
        say(f"::error::{m.owner}.{m.name} is {m.code:,} bytes of code on {m.target}: over the budget of {budget:,} "
            f"(the JVM refuses more than {JVM_LIMIT:,})")
    say("")
    say("  A method's code is compiled as one unit, and only splitting the method makes it smaller.")
    say("  The screen switch (CIRISAppKt$CIRISApp$..$mainScreenContent$1): give the screen you added a function of its")
    say("  own, a @Composable or a lambda beside the switch that its arm calls (as #516 did for four screens), so")
    say("  the arm is a call. Any other method: split it the same way. Do not raise the budget to fit; the reason")
    say("  for the number is written beside it in packaging/check_method_size.py.")
    say(f"[FAIL] {len(over)} method(s) over the budget")
    return 1


# ── the self-test: each defect planted, each must go red ─────────────────────────────────────────────────────────

def _class_file(name: str, methods: list, *, trailing: bytes = b"") -> bytes:
    """A class file shaped the way a compiler writes one: a Long in the pool (two slots) before every name, a field
    with a ConstantValue attribute, methods with and without a Code attribute, a Code attribute with an attribute of
    its own, and a class attribute. `methods` is [(name, code length, or None for an abstract method)]."""
    pool: list = []                                        # entry i of the pool is pool[i - 1]

    def entry(raw: bytes, slots: int = 1) -> int:
        pool.append(raw)
        pool.extend([b""] * (slots - 1))                   # the second slot of a Long is unusable and written as nothing
        return len(pool) - slots + 1

    def utf8(s: str) -> int:
        return entry(struct.pack(">BH", 1, len(s.encode())) + s.encode())

    entry(struct.pack(">Bq", 5, 7), slots=2)
    code_i, constant_i, lines_i, source_i = (utf8(s) for s in ("Code", "ConstantValue", "LineNumberTable",
                                                               "SourceFile"))
    this_class = entry(struct.pack(">BH", 7, utf8(name)))
    super_class = entry(struct.pack(">BH", 7, utf8("java/lang/Object")))
    void_i, int_i, field_i, file_i = (utf8(s) for s in ("()V", "I", "x", name.rsplit("/", 1)[-1] + ".kt"))
    seven = entry(struct.pack(">Bi", 3, 7))
    body = []
    for method, code in methods:
        if code is None:
            body.append(struct.pack(">HHHH", 0x0401, utf8(method), void_i, 0))
            continue
        lines = struct.pack(">HIHHH", lines_i, 6, 1, 0, 1)
        code_attribute = struct.pack(">HHI", 1, 1, code) + b"\x00" * code + struct.pack(">HH", 0, 1) + lines
        body.append(struct.pack(">HHHH", 0x0001, utf8(method), void_i, 1)
                    + struct.pack(">HI", code_i, len(code_attribute)) + code_attribute)
    out = struct.pack(">IHHH", 0xCAFEBABE, 0, 61, len(pool) + 1) + b"".join(pool)
    out += struct.pack(">HHHH", 0x0031, this_class, super_class, 0)
    out += struct.pack(">HHHHH", 1, 0x0019, field_i, int_i, 1) + struct.pack(">HIH", constant_i, 2, seven)
    out += struct.pack(">H", len(body)) + b"".join(body)
    out += struct.pack(">HHIH", 1, source_i, 2, file_i)
    return out + trailing


def self_test() -> int:
    budget = 1_000
    failures = []

    def run(outputs: dict) -> tuple:
        """(exit code, text) of the check over one directory per output: {target: {relative path: bytes}}, or
        {target: None} for a directory that is not there. A bare {relative path: bytes} is one output, `plant`."""
        if not outputs or not all(v is None or isinstance(v, dict) for v in outputs.values()):
            outputs = {"plant": outputs}
        with tempfile.TemporaryDirectory() as tmp:
            dirs = []
            for target, files in outputs.items():
                d = Path(tmp) / target
                if files is not None:
                    d.mkdir()
                    for rel, data in files.items():
                        (d / rel).parent.mkdir(parents=True, exist_ok=True)
                        (d / rel).write_bytes(data)
                dirs.append((target, d))
            sink = _Sink()
            try:
                readings = [read(target, d) for target, d in dirs]
                whole(readings)
                code = judge(readings, budget, 3, out=sink)
            except ClassFileError as e:
                return 2, str(e)
            return code, sink.text

    def expect(label: str, files, code: int, needle: str) -> None:
        got, text = run({"plant": None} if files is None else files)
        if got != code or needle not in text:
            failures.append(f"{label}: exit {got} (wanted {code}), {needle!r} {'in' if needle in text else 'NOT in'} "
                            f"the output:\n{text}")

    at = _class_file("a/Screen", [("small", 10), ("abstract", None), ("switch", budget)])
    expect("a method exactly at the budget passes, and is read back by name and size", {"a/Screen.class": at}, 0,
           f"{budget:,} bytes on plant")
    expect("the largest method is the one reported", {"a/Screen.class": at}, 0, "a.Screen.switch")
    over = _class_file("b/Big", [("small", 10), ("arm", budget + 1)])
    expect("one byte over the budget fails, and names the method", {"a/Screen.class": at, "b/Big.class": over}, 1,
           f"b.Big.arm is {budget + 1:,} bytes")
    expect("a directory that is not there fails loudly", None, 2, "does not exist")
    expect("a directory with no class file fails loudly", {"notes.txt": b"x"}, 2, "no class file")
    expect("classes with no method that has code fail loudly",
           {"a/Iface.class": _class_file("a/Iface", [("m", None)])}, 2, "not one method with code")
    expect("a truncated class fails loudly, not skipped", {"a/Screen.class": at, "b/Cut.class": over[:len(over) // 2]},
           2, "truncated")
    expect("a file that is not a class file fails loudly", {"a/Junk.class": b"\x00" * 64}, 2, "not a class file")
    expect("a class that does not end where its last attribute does fails loudly",
           {"a/Long.class": _class_file("a/Long", [("m", 5)], trailing=b"\x00")}, 2, "out of step")
    common = {f"c/C{i}.class": _class_file(f"c/C{i}", [("m", 10)]) for i in range(20)}
    expect("two outputs of the same code pass together", {"desktop": common, "android": {**common, **{"a/Screen.class": at}}},
           0, "every method is within the budget")
    expect("an output a failed compile cut short fails loudly, not measured",
           {"desktop": common, "android": dict(list(common.items())[:2])}, 2, "holds 2 of the 20 classes desktop")
    # A parser that forgets that a Long takes two slots reads every later name one entry off: "Code" is never
    # found and the plant above would be "not one method with code". The first expectation is what holds that.
    if failures:
        for f in failures:
            print(f"[FAIL] self-test: {f}")
        return 1
    print("[OK] self-test: over the budget, no directory, no class, no method, a truncated class, a file that is not "
          "a class, a misread size and an output cut short each go red; a method at the budget passes and is read "
          "back by name and size")
    return 0


class _Sink:
    def __init__(self) -> None:
        self.text = ""

    def write(self, s: str) -> None:
        self.text += s


def main(argv: list | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--target", action="append", choices=sorted(TARGETS),
                    help="a compiled output under client/shared/build (repeatable; default: all of them)")
    ap.add_argument("--classes", action="append", type=Path, metavar="DIR",
                    help="any directory of compiled classes, instead of the targets")
    ap.add_argument("--budget", type=int, default=BUDGET, help=argparse.SUPPRESS)   # for measuring, not for CI
    ap.add_argument("--top", type=int, default=5, help="how many of the largest methods to list (default 5)")
    ap.add_argument("--self-test", action="store_true", help="plant each defect and check it goes red")
    args = ap.parse_args(argv)
    if args.self_test:
        return self_test()
    if args.classes:
        wanted = [(str(d), d) for d in args.classes]
    else:
        wanted = [(t, BUILD / TARGETS[t][0]) for t in (args.target or sorted(TARGETS, reverse=True))]
    try:
        readings = [read(target, directory) for target, directory in wanted]
        whole(readings)
    except ClassFileError as e:
        print(f"::error::method size: {e}")
        print("[FAIL] the method-size check read nothing it could trust")
        return 2
    return judge(readings, args.budget, args.top)


if __name__ == "__main__":
    sys.exit(main())
