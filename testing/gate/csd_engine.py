"""Moved to the engine package: `ciris_harness.csd_engine` (CIRISAI/CIRISHarness, src/ciris_harness/csd_engine.py; the pinned tag is in
testing/requirements.txt) is the only source.

This name stays so this repo's imports (`from testing.gate import csd_engine`) keep
working. It is the same module object, not a copy: the import binds `testing.gate.csd_engine` to `ciris_harness.csd_engine`,
so a test that patches one patches the other. testing/test_harness_layering.py holds this file to exactly that.
"""
import sys

from ciris_harness import csd_engine as _engine

sys.modules[__name__] = _engine
