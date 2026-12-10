"""The engine stays liftable: every module on harness_config.ENGINE_MODULES imports only the standard library,
PyYAML, and other engine modules (the protocols module among them). Nothing of this repository's QA code (the
driver, the nav map, the flows, the session fixture, the gate) and no `sys.path` edit.

Every import is read, at any depth (a lazy import inside a function is still an import), from the source with
`ast`, so the test needs nothing installed and runs on Python 3.10. A planted import is shown red below
(`test_a_planted_host_import_is_named`), and the same check is the one the real modules pass.
"""

from __future__ import annotations

import ast
import sys
import unittest
from pathlib import Path

from testing.gate import harness_config as hc

GATE = Path(__file__).resolve().parent / "gate"
THIRD_PARTY = {"yaml"}
STDLIB = set(getattr(sys, "stdlib_module_names", ())) | {"__future__"}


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
                    if a.name not in engine:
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


class Layering(unittest.TestCase):
    def test_python_knows_its_standard_library(self) -> None:
        # Python 3.10 added sys.stdlib_module_names; without it every import would look foreign.
        self.assertIn("json", STDLIB)

    def test_every_engine_module_exists(self) -> None:
        missing = [m for m in hc.ENGINE_MODULES if not (GATE / f"{m}.py").is_file()]
        self.assertEqual(missing, [], "ENGINE_MODULES names modules that are not in testing/gate")

    def test_the_engine_imports_only_the_stdlib_yaml_and_itself(self) -> None:
        bad = []
        for m in hc.ENGINE_MODULES:
            bad += violations((GATE / f"{m}.py").read_text(encoding="utf-8"), f"{m}.py")
        self.assertEqual(bad, [], "the engine reaches outside itself:\n" + "\n".join(bad))

    def test_a_planted_host_import_is_named(self) -> None:
        src = (GATE / "card_plan.py").read_text(encoding="utf-8")
        for plant, want in (
                ("from testing.gate import nav_map\n", "imports testing.gate.nav_map"),
                ("from testing.driver import TestAutomationServer\n", "imports from testing.driver"),
                ("import check_csd5\n", "imports check_csd5"),
                ("def f():\n    from testing.gate.session_fixture import SessionUnavailable\n",
                 "imports from testing.gate.session_fixture"),
                ("import sys\nsys.path.insert(0, 'packaging')\n", "touches sys.path"),
                ("import requests\n", "imports requests")):
            got = violations(src + "\n" + plant, "card_plan.py")
            self.assertTrue(any(want in v for v in got), f"{plant!r} was not caught: {got}")

    def test_the_host_adapters_are_not_engine(self) -> None:
        # The adapters are where this repo's imports belong; were they on the list the check would be vacuous.
        self.assertNotIn("host_adapters", hc.ENGINE_MODULES)
        got = violations((GATE / "host_adapters.py").read_text(encoding="utf-8"), "host_adapters.py")
        self.assertTrue(any("nav_map" in v for v in got), got)


if __name__ == "__main__":
    unittest.main()
