"""The package imports the standard library, PyYAML and itself, and nothing else; its modules are ENGINE_MODULES.

This is the package's own copy of the check, for when it stands alone. In CIRISClient the same rule is also held,
with the shims, by testing/test_harness_layering.py. Each refusal is shown red on a planted defect.
"""

from __future__ import annotations

import ast
import sys
from pathlib import Path

import ciris_harness
from ciris_harness import harness_config as hc

PKG = Path(ciris_harness.__file__).resolve().parent
STDLIB = set(sys.stdlib_module_names) | {"__future__"}
ALLOWED_TOP = STDLIB | {"yaml"}


def foreign(src: str, name: str) -> list[str]:
    out = []
    for node in ast.walk(ast.parse(src, filename=name)):
        if isinstance(node, ast.Import):
            out += [f"{name}:{node.lineno} imports {a.name}" for a in node.names if not _ok(a.name)]
        elif isinstance(node, ast.ImportFrom):
            if node.level:
                out.append(f"{name}:{node.lineno} uses a relative import")
            elif node.module == "ciris_harness":
                out += [f"{name}:{node.lineno} imports ciris_harness.{a.name}, not an engine module"
                        for a in node.names if a.name not in hc.ENGINE_MODULES and a.name != "__version__"]
            elif not _ok(node.module or ""):
                out.append(f"{name}:{node.lineno} imports from {node.module}")
        elif isinstance(node, ast.Attribute) and node.attr == "path" and getattr(node.value, "id", None) == "sys":
            out.append(f"{name}:{node.lineno} touches sys.path")
    return out


def _ok(mod: str) -> bool:
    if mod.split(".")[0] in ALLOWED_TOP:
        return True
    return mod.startswith("ciris_harness.") and mod.split(".")[1] in hc.ENGINE_MODULES


def test_the_package_is_the_engine_list():
    assert {p.stem for p in PKG.glob("*.py")} - {"__init__", "__main__"} == set(hc.ENGINE_MODULES)
    assert hc.ENGINE_PACKAGE == "ciris_harness"


def test_nothing_outside_the_stdlib_yaml_and_the_package():
    bad = [v for p in sorted(PKG.glob("*.py")) for v in foreign(p.read_text(encoding="utf-8"), p.name)]
    assert bad == []


def test_planted_imports_are_named():
    for plant, want in (("from testing.gate import nav_map\n", "imports from testing.gate"),
                        ("import requests\n", "imports requests"),
                        ("from ciris_harness import host_adapters\n", "not an engine module"),
                        ("import sys\nsys.path.append('x')\n", "touches sys.path")):
        assert any(want in v for v in foreign(plant, "x.py")), plant
