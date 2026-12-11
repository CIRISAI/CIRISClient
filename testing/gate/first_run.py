"""Moved to the engine package: `ciris_harness.first_run` (CIRISAI/CIRISHarness, src/ciris_harness/first_run.py; the pinned tag is in
testing/requirements.txt) is the only source.

This name stays so this repo's imports (`from testing.gate import first_run`) and `python3 -m testing.gate.first_run` keep
working. It is the same module object, not a copy: the import binds `testing.gate.first_run` to `ciris_harness.first_run`,
so a test that patches one patches the other. testing/test_harness_layering.py holds this file to exactly that.
"""
import sys

from ciris_harness import first_run as _engine

if __name__ == "__main__":
    raise SystemExit(_engine.main())
sys.modules[__name__] = _engine
