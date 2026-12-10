"""CIRISClient's QA code. The card runner's engine is not here: it is the `ciris_harness` package, whose only source
in this repository is harness/src/ciris_harness/ (the future CIRISHarness repository, laid out as it will be).

Until the client pins a published `ciris-harness`, this package puts that in-tree source first on the import path,
so `python3 -m testing.gate.first_run ...`, the workflows and the tests run this tree's engine with nothing
installed, and an older `ciris-harness` installed in the interpreter can never stand in for it. This is the one
place the path is touched; the engine itself never does (testing/test_harness_layering.py).
"""

import sys as _sys
from pathlib import Path as _Path

_ENGINE_SRC = str(_Path(__file__).resolve().parent.parent / "harness" / "src")
if _Path(_ENGINE_SRC).is_dir() and _ENGINE_SRC not in _sys.path:
    _sys.path.insert(0, _ENGINE_SRC)
