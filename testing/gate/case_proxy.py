"""Moved to the engine package: `ciris_harness.case_proxy` (CIRISAI/CIRISHarness, src/ciris_harness/case_proxy.py; the pinned tag is in
testing/requirements.txt) is the only source.

This name stays so this repo's imports (`from testing.gate import case_proxy`) and `python3 -m testing.gate.case_proxy` keep
working. It is the same module object, not a copy: the import binds `testing.gate.case_proxy` to `ciris_harness.case_proxy`,
so a test that patches one patches the other. testing/test_harness_layering.py holds this file to exactly that.
"""
import sys

from ciris_harness import case_proxy as _engine

if __name__ == "__main__":
    raise SystemExit(_engine.main())
sys.modules[__name__] = _engine
