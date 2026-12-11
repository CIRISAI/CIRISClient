"""CIRISClient's QA code. The card runner's engine is not here: it is the `ciris_harness` package, from the
CIRISHarness repository (https://github.com/CIRISAI/CIRISHarness), installed at the tag pinned in
testing/requirements.txt. Code here imports `ciris_harness`; one shim stays, testing/gate/first_run.py, for the
CLI the cards cite (`python3 -m testing.gate.first_run`).

Nothing here touches the import path. When the engine is not installed, importing it fails with the command that
installs it, and only code that needs the engine fails: the rest of this package (the driver, the nav map, the node
guard) still imports without it, so packaging/check_csd_v3.py does not need the engine.
"""

import importlib.abc as _abc
import sys as _sys

INSTALL = "python3 -m pip install -r testing/requirements.txt"


class _EngineNotInstalled(_abc.MetaPathFinder):
    """Last on sys.meta_path, so it is asked only after every real finder failed to find `ciris_harness`."""

    def find_spec(self, name, path=None, target=None):
        if name == "ciris_harness":
            raise ModuleNotFoundError(
                "the card runner's engine, ciris-harness, is not installed in this interpreter "
                f"({_sys.executable}). Install the pinned version with: {INSTALL}", name=name)
        return None


if not any(isinstance(f, _EngineNotInstalled) for f in _sys.meta_path):
    _sys.meta_path.append(_EngineNotInstalled())
