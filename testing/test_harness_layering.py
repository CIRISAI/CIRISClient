"""The engine has one source, and it is not this repository.

The card runner's engine is the `ciris_harness` package from CIRISAI/CIRISHarness, installed at the tag in
testing/requirements.txt. That repository holds the package's own layering test (its tests/test_layering.py: every
import in the package is the standard library, PyYAML or another engine module). What this repository has to prove
is the consumer's half:

- one old name stays as a shim, `testing/gate/first_run.py`, so `python3 -m testing.gate.first_run ...` (the command
  the cards and the dials cite) keeps working: it binds `testing.gate.first_run` to `ciris_harness.first_run` and
  defines nothing. Every other caller imports `ciris_harness` directly, and no other engine module has a file here;
- the engine that runs is the installed one, imported and not copied: no `ciris_harness` package and no engine
  module with code of its own anywhere in this tree, and the installed distribution is the pinned version;
- the pin is one tag, and the caller workflow names the same one;
- a file of this repository that shares an engine module's NAME and is not the engine is exempt by its exact path,
  with the reason beside it (`NAMESAKES`), and only while it is not the engine's code. There are two:
  `packaging/cards_bundle.py` BUILDS the release's cards bundle (CIRISClient#431), and since 0.6.0 the engine's
  `ciris_harness.cards_bundle` FETCHES it; `testing/gate/call_matrix.py` is this repository's call matrix runner,
  older than the engine's `ciris_harness.call_matrix` (0.12.0), and goes when CIRISClient#528 step 3 moves the
  matrix to the engine's command. The same name anywhere else is still a copy.

Each refusal is shown red on a planted defect below, and the same checks are the ones the real tree passes.
"""

from __future__ import annotations

import ast
import importlib
import importlib.metadata
import importlib.util
import re
import sys
import unittest
from pathlib import Path

from ciris_harness import harness_config as hc

REPO = Path(__file__).resolve().parents[1]
GATE = Path(__file__).resolve().parent / "gate"
REQUIREMENTS = Path(__file__).resolve().parent / "requirements.txt"
CALLER = REPO / ".github" / "workflows" / "harness-five-platform.yml"
#: Not this repo's tree: other repositories' artifacts, the Kotlin client, and what a build or a venv leaves.
SKIP_DIRS = {".git", "client", "node_modules", "build", "dist", ".venv", "venv", "__pycache__", ".claude",
             ".pytest_cache", ".gradle"}
#: The shims this repository keeps, by module: only the CLI name the cards cite.
SHIMS = {"first_run"}
#: This repository's own files that share an engine module's name, by exact path from the root, and why each is not a
#: copy. An entry is a decision someone made: `namesake_problems` fails it when the file is gone, when its name is no
#: engine module's any more, or when it defines half or more of what the engine module defines (a copy at an exempt
#: path).
NAMESAKES = {
    "packaging/cards_bundle.py": "the producer of ciris-client-<VERSION>-cards.zip (CIRISClient#431): it builds and "
                                 "verifies the bundle that the engine's cards_bundle (CIRISHarness 0.6.0) fetches",
    # Not for good: CIRISClient#528 step 3 deletes this file, and with it this entry (namesake_problems fails an
    # exemption whose file is gone).
    "testing/gate/call_matrix.py": "this repository's own call matrix runner (two_node's nodes, then "
                                   "CallMatrixTest.kt), from before CIRISHarness 0.12.0 gave the engine a module of "
                                   "that name, `ciris-harness call-matrix`, which runs the manifest's `call_matrix` "
                                   "member; CIRISClient#528 step 3 replaces this file with that command",
}
PIN_RE = re.compile(r"^ciris-harness @ git\+https://github\.com/CIRISAI/CIRISHarness@v(\d+\.\d+\.\d+)\s*$", re.M)
USES_RE = re.compile(r"^\s*uses:\s*CIRISAI/CIRISHarness/\.github/workflows/harness\.yml@v(\d+\.\d+\.\d+)\s*$", re.M)


def shim_violations(src: str, name: str, module: str, package: str = hc.ENGINE_PACKAGE) -> list[str]:
    """A shim imports `sys` and `<package>.<module>`, rebinds its own name to it, and defines nothing."""
    out = []
    tree = ast.parse(src, filename=name)
    binds = False
    for node in tree.body:
        if isinstance(node, ast.Expr) and isinstance(node.value, ast.Constant):
            continue                                            # the docstring
        if isinstance(node, ast.Import) and [a.name for a in node.names] == ["sys"]:
            continue
        if isinstance(node, ast.ImportFrom) and node.module == package \
                and [(a.name, a.asname) for a in node.names] == [(module, "_engine")]:
            continue
        if isinstance(node, ast.If) and ast.unparse(node.test) == "__name__ == '__main__'" \
                and ast.unparse(node).endswith("raise SystemExit(_engine.main())"):
            continue
        if isinstance(node, ast.Assign) and ast.unparse(node) == "sys.modules[__name__] = _engine":
            binds = True
            continue
        out.append(f"{name}:{node.lineno} is more than a shim ({ast.unparse(node).splitlines()[0][:60]})")
    if not binds:
        out.append(f"{name}: does not bind itself to {package}.{module}")
    return out


def copies_in_tree(root: Path, engine=hc.ENGINE_MODULES, package: str = hc.ENGINE_PACKAGE,
                   shims: Path | None = None, keep=frozenset(SHIMS), namesakes=frozenset(NAMESAKES)) -> list[str]:
    """Every copy of the engine under `root`: a `<package>` directory (a vendored package or an in-tree source), or
    a file named after an engine module anywhere but a kept shim (`keep`, in the shim directory) or a declared
    namesake (`namesakes`, exact paths from `root`). The kept shims are held by shim_violations and the namesakes by
    namesake_problems; any other file of an engine module's name is a copy whatever it holds."""
    out = []
    stack = [root]
    while stack:
        d = stack.pop()
        for p in sorted(d.iterdir()):
            if p.is_dir():
                if p.name == package:
                    out.append(f"{p.relative_to(root)}/ is a copy of the engine package")
                # A dot-directory is never this repository's source: CI checks other repositories out into
                # `.emitters/` (CIRISServer, whose own harness/native/mesh.py is not a copy of this engine).
                elif p.name not in SKIP_DIRS and not p.name.startswith(".") and not p.is_symlink():
                    stack.append(p)
            elif p.suffix == ".py" and p.stem in engine and not (p.parent == shims and p.stem in keep) \
                    and p.relative_to(root).as_posix() not in namesakes:
                out.append(f"{p.relative_to(root)} is named after the engine module {p.stem}")
    return out


def _defined(src: str) -> set[str]:
    """The functions and classes a module defines at its top level."""
    return {n.name for n in ast.parse(src).body
            if isinstance(n, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef))}


def _engine_source(module: str) -> str:
    return Path(importlib.util.find_spec(f"{hc.ENGINE_PACKAGE}.{module}").origin).read_text(encoding="utf-8")


def namesake_problems(root: Path, namesakes=NAMESAKES, engine=hc.ENGINE_MODULES) -> list[str]:
    """Each declared namesake is still a file, still shares an engine module's name, and is not that module: it
    defines fewer than half of the top-level functions and classes the installed engine module defines."""
    out = []
    for rel in sorted(namesakes):
        f, module = root / rel, Path(rel).stem
        if module not in engine:
            out.append(f"{rel} is exempt as a namesake of the engine module {module}, and the engine has no such "
                       "module: drop the exemption")
        elif not f.is_file():
            out.append(f"{rel} is exempt as a namesake of the engine module {module}, and is not a file: drop the "
                       "exemption")
        else:
            theirs = _defined(_engine_source(module))
            shared = _defined(f.read_text(encoding="utf-8")) & theirs
            if 2 * len(shared) >= len(theirs):
                out.append(f"{rel} defines {len(shared)} of the {len(theirs)} functions and classes of the engine "
                           f"module {module} ({', '.join(sorted(shared))}): that is a copy of the engine, not a "
                           "namesake")
    return out


def pin_problems(requirements: str, caller: str, installed: str | None) -> list[str]:
    """The one pin, the caller's tag and the installed engine agree; else each disagreement, by name."""
    pins, uses = PIN_RE.findall(requirements), USES_RE.findall(caller)
    if len(pins) != 1:
        return [f"testing/requirements.txt names the engine {len(pins)} times; it must pin it exactly once by tag"]
    out = []
    if uses != [pins[0]]:
        out.append(f"the caller uses CIRISHarness at {uses or 'no tag'}, but testing/requirements.txt pins "
                   f"v{pins[0]}: bump both in one commit")
    if installed is None:
        out.append("ciris-harness is not installed as a distribution: "
                   "python3 -m pip install -r testing/requirements.txt")
    elif installed != pins[0]:
        out.append(f"the installed ciris-harness is {installed}, the pin is {pins[0]}: "
                   "python3 -m pip install -r testing/requirements.txt")
    return out


def _installed() -> str | None:
    try:
        return importlib.metadata.version("ciris-harness")
    except importlib.metadata.PackageNotFoundError:
        return None


class Shims(unittest.TestCase):
    def test_the_kept_shims_define_nothing_and_are_the_engine(self) -> None:
        bad = []
        self.assertTrue(SHIMS <= set(hc.ENGINE_MODULES), SHIMS)
        for m in sorted(SHIMS):
            shim = GATE / f"{m}.py"
            self.assertTrue(shim.is_file(), f"testing/gate/{m}.py, the CLI name the cards cite, is gone")
            bad += shim_violations(shim.read_text(encoding="utf-8"), f"testing/gate/{m}.py", m)
            self.assertIs(importlib.import_module(f"testing.gate.{m}"),
                          importlib.import_module(f"{hc.ENGINE_PACKAGE}.{m}"), m)
        self.assertEqual(bad, [], "a shim carries code of its own:\n" + "\n".join(bad))

    def test_a_planted_copy_in_a_shim_is_named(self) -> None:
        src = (GATE / "first_run.py").read_text(encoding="utf-8")
        got = shim_violations(src + "\ndef plan(j, d):\n    return None\n", "first_run.py", "first_run")
        self.assertTrue(any("is more than a shim (def plan" in v for v in got), got)
        got = shim_violations(src.replace("sys.modules[__name__] = _engine", "pass"), "first_run.py", "first_run")
        self.assertTrue(any("does not bind itself" in v for v in got), got)


class ImportedNotCopied(unittest.TestCase):
    def test_the_engine_is_the_installed_package_not_this_tree(self) -> None:
        import ciris_harness
        where = Path(ciris_harness.__file__).resolve().parent
        self.assertNotIn(REPO.resolve(), where.parents, f"ciris_harness was imported from this tree: {where}")
        self.assertEqual(where.name, hc.ENGINE_PACKAGE)

    def test_no_copy_of_the_engine_is_in_this_tree(self) -> None:
        got = copies_in_tree(REPO, shims=GATE)
        self.assertEqual(got, [], "the engine is copied into this repository:\n" + "\n".join(got))

    def test_a_planted_copy_in_the_tree_is_named(self) -> None:
        import tempfile
        with tempfile.TemporaryDirectory() as t:
            root = Path(t)
            (root / "harness" / "src" / hc.ENGINE_PACKAGE).mkdir(parents=True)
            (root / "packaging").mkdir()
            (root / "packaging" / "card_plan.py").write_text("def plan(): pass\n", encoding="utf-8")
            (root / "testing" / "gate").mkdir(parents=True)
            (root / "testing" / "gate" / "first_run.py").write_text("# the kept shim\n", encoding="utf-8")
            (root / "testing" / "gate" / "card_plan.py").write_text("# a shim nothing needs\n", encoding="utf-8")
            (root / "packaging" / "cards_bundle.py").write_text("# the declared namesake\n", encoding="utf-8")
            (root / "testing" / "cards_bundle.py").write_text("# the same name, somewhere else\n", encoding="utf-8")
            (root / "testing" / "gate" / "call_matrix.py").write_text("# the declared namesake\n", encoding="utf-8")
            (root / "packaging" / "call_matrix.py").write_text("# the same name, somewhere else\n", encoding="utf-8")
            got = copies_in_tree(root, shims=root / "testing" / "gate")
        self.assertFalse(any(v.startswith("packaging/cards_bundle.py") for v in got), got)
        self.assertTrue(any("testing/cards_bundle.py is named after the engine module" in v for v in got),
                        "a namesake is exempt at its one path, not by its name")
        self.assertFalse(any(v.startswith("testing/gate/call_matrix.py") for v in got), got)
        self.assertTrue(any("packaging/call_matrix.py is named after the engine module" in v for v in got), got)
        self.assertTrue(any("harness/src/ciris_harness/ is a copy" in v for v in got), got)
        self.assertTrue(any("packaging/card_plan.py is named after the engine module" in v for v in got), got)
        self.assertTrue(any("testing/gate/card_plan.py is named after" in v for v in got), "a shim come back")
        self.assertFalse(any("first_run" in v for v in got), got)

    def test_each_declared_namesake_is_this_repositorys_own_file(self) -> None:
        got = namesake_problems(REPO)
        self.assertEqual(got, [], "\n".join(got))

    def test_a_planted_copy_at_a_namesakes_path_and_a_stale_exemption_are_named(self) -> None:
        import tempfile
        for rel in sorted(NAMESAKES):
            # One exemption at a time: the planted tree holds only this one's file.
            one = {rel: NAMESAKES[rel]}
            with self.subTest(rel), tempfile.TemporaryDirectory() as t:
                ours = Path(t) / rel
                ours.parent.mkdir(parents=True)
                ours.write_text(_engine_source(Path(rel).stem), encoding="utf-8")
                got = namesake_problems(Path(t), namesakes=one)
                self.assertTrue(any("that is a copy of the engine, not a namesake" in v for v in got), got)
                ours.write_text("def build(): pass\ndef verify(): pass\n", encoding="utf-8")
                self.assertEqual(namesake_problems(Path(t), namesakes=one), [])
                ours.unlink()
                self.assertTrue(any("is not a file: drop the exemption" in v
                                    for v in namesake_problems(Path(t), namesakes=one)))
        got = namesake_problems(REPO, namesakes={"packaging/check_csd5.py": "not an engine module's name"})
        self.assertTrue(any("the engine has no such module" in v for v in got), got)

    def test_the_pin_is_one_tag_the_caller_names_and_the_one_installed(self) -> None:
        got = pin_problems(REQUIREMENTS.read_text(encoding="utf-8"), CALLER.read_text(encoding="utf-8"),
                           _installed())
        self.assertEqual(got, [], "\n".join(got))

    def test_a_planted_pin_disagreement_is_named(self) -> None:
        req = REQUIREMENTS.read_text(encoding="utf-8")
        caller = CALLER.read_text(encoding="utf-8")
        (pin,) = PIN_RE.findall(req)
        bumped = req.replace(f"@v{pin}", "@v9.9.9")
        self.assertTrue(any("bump both" in v for v in pin_problems(bumped, caller, "9.9.9")))
        self.assertTrue(any("the installed ciris-harness is 0.0.1" in v for v in pin_problems(req, caller, "0.0.1")))
        self.assertTrue(any("not installed" in v for v in pin_problems(req, caller, None)))
        self.assertTrue(any("exactly once" in v for v in pin_problems(req + req, caller, pin)))
        self.assertTrue(any("exactly once" in v for v in
                            pin_problems(req.replace("@v", "@"), caller, pin)), "an untagged pin is refused")


if __name__ == "__main__":
    sys.exit(unittest.main())
