"""The engine stays liftable, and it has one source.

Every module of the `ciris_harness` package (harness/src/ciris_harness/, the future CIRISHarness repository) imports
only the standard library, PyYAML, and other engine modules. Nothing of this repository's QA code (the driver, the
nav map, the flows, the session fixture, the gate, anything under `testing.`) and no `sys.path` edit. The modules
in the package are exactly `harness_config.ENGINE_MODULES`, so the list cannot drift from the package.

The old names under testing/gate/ are shims: each binds `testing.gate.<module>` to `ciris_harness.<module>` and
defines nothing, so there is no second copy of the engine to keep in step (`test_the_shims_define_nothing...`).

Every import is read, at any depth (a lazy import inside a function is still an import), from the source with
`ast`, so the test needs nothing installed and runs on Python 3.10. Each refusal is shown red on a planted defect
below, and the same checks are the ones the real modules pass.
"""

from __future__ import annotations

import ast
import importlib
import sys
import unittest
from pathlib import Path

from testing.gate import harness_config as hc

REPO = Path(__file__).resolve().parents[1]
PKG = REPO / "harness" / "src" / hc.ENGINE_PACKAGE
GATE = Path(__file__).resolve().parent / "gate"
THIRD_PARTY = {"yaml"}
STDLIB = set(getattr(sys, "stdlib_module_names", ())) | {"__future__"}
#: Files of the package that are not modules on the list: the package itself and its console entry.
PACKAGE_FILES = {"__init__", "__main__"}


def violations(src: str, name: str, engine=hc.ENGINE_MODULES, package: str = hc.ENGINE_PACKAGE) -> list[str]:
    """Every import in `src` that is not stdlib, PyYAML or an engine module; and every `sys.path` use."""
    out = []
    tree = ast.parse(src, filename=name)
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            for a in node.names:
                if not _ok(a.name, engine, package):
                    out.append(f"{name}:{node.lineno} imports {a.name}")
        elif isinstance(node, ast.ImportFrom):
            if node.level:
                out.append(f"{name}:{node.lineno} uses a relative import (from {'.' * node.level}{node.module or ''})")
                continue
            mod = node.module or ""
            if mod == package:
                for a in node.names:
                    if a.name not in engine and a.name != "__version__":
                        out.append(f"{name}:{node.lineno} imports {package}.{a.name}, which is not an engine module")
            elif not _ok(mod, engine, package):
                out.append(f"{name}:{node.lineno} imports from {mod}")
        elif isinstance(node, ast.Attribute) and node.attr == "path" and isinstance(node.value, ast.Name) \
                and node.value.id == "sys":
            out.append(f"{name}:{node.lineno} touches sys.path")
    return out


def _ok(mod: str, engine, package: str) -> bool:
    top = mod.split(".")[0]
    if top in STDLIB or top in THIRD_PARTY:
        return True
    if mod.startswith(package + "."):
        return mod[len(package) + 1:].split(".")[0] in engine
    return False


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


class Layering(unittest.TestCase):
    def test_python_knows_its_standard_library(self) -> None:
        # Python 3.10 added sys.stdlib_module_names; without it every import would look foreign.
        self.assertIn("json", STDLIB)

    def test_the_package_is_exactly_the_engine_list(self) -> None:
        have = {p.stem for p in PKG.glob("*.py")} - PACKAGE_FILES
        self.assertEqual(sorted(have - set(hc.ENGINE_MODULES)), [], "modules in the package that are not on the list")
        self.assertEqual(sorted(set(hc.ENGINE_MODULES) - have), [], "ENGINE_MODULES names modules not in the package")

    def test_the_engine_imports_only_the_stdlib_yaml_and_itself(self) -> None:
        bad = []
        for p in sorted(PKG.glob("*.py")):
            bad += violations(p.read_text(encoding="utf-8"), p.name)
        self.assertEqual(bad, [], "the engine reaches outside itself:\n" + "\n".join(bad))

    def test_a_planted_host_import_is_named(self) -> None:
        src = (PKG / "card_plan.py").read_text(encoding="utf-8")
        for plant, want in (
                ("from testing.gate import nav_map\n", "imports from testing.gate"),
                ("from ciris_harness import nav_map\n", "imports ciris_harness.nav_map, which is not an engine"),
                ("from testing.driver import TestAutomationServer\n", "imports from testing.driver"),
                ("import check_csd5\n", "imports check_csd5"),
                ("def f():\n    from testing.gate.session_fixture import SessionUnavailable\n",
                 "imports from testing.gate.session_fixture"),
                ("import sys\nsys.path.insert(0, 'packaging')\n", "touches sys.path"),
                ("from .card_dial import Dial\n", "uses a relative import"),
                ("import requests\n", "imports requests")):
            got = violations(src + "\n" + plant, "card_plan.py")
            self.assertTrue(any(want in v for v in got), f"{plant!r} was not caught: {got}")

    def test_the_shims_define_nothing_and_are_the_engine(self) -> None:
        bad = []
        for m in hc.ENGINE_MODULES:
            shim = GATE / f"{m}.py"
            if shim.is_file():
                bad += shim_violations(shim.read_text(encoding="utf-8"), f"testing/gate/{m}.py", m)
                self.assertIs(importlib.import_module(f"testing.gate.{m}"),
                              importlib.import_module(f"{hc.ENGINE_PACKAGE}.{m}"), m)
        self.assertEqual(bad, [], "a shim carries code of its own:\n" + "\n".join(bad))

    def test_a_planted_copy_in_a_shim_is_named(self) -> None:
        src = (GATE / "card_plan.py").read_text(encoding="utf-8")
        got = shim_violations(src + "\ndef plan(j, d):\n    return None\n", "card_plan.py", "card_plan")
        self.assertTrue(any("is more than a shim (def plan" in v for v in got), got)
        got = shim_violations(src.replace("sys.modules[__name__] = _engine", "pass"), "card_plan.py", "card_plan")
        self.assertTrue(any("does not bind itself" in v for v in got), got)

    def test_the_engine_is_found_in_this_tree_not_an_installed_copy(self) -> None:
        import ciris_harness
        self.assertEqual(Path(ciris_harness.__file__).resolve().parent, PKG.resolve())

    def test_the_host_adapters_are_not_engine(self) -> None:
        # The adapters are where this repo's imports belong; were they on the list the check would be vacuous.
        self.assertNotIn("host_adapters", hc.ENGINE_MODULES)
        got = violations((GATE / "host_adapters.py").read_text(encoding="utf-8"), "host_adapters.py")
        self.assertTrue(any("testing.gate" in v for v in got), got)


if __name__ == "__main__":
    unittest.main()
