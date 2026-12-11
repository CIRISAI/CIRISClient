"""Moved to the engine package: `ciris_harness.harness_ports` (CIRISAI/CIRISHarness, src/ciris_harness/harness_ports.py; the pinned tag is in
testing/requirements.txt) is the only source.

This name stays so this repo's imports (`from testing.gate import harness_ports`) keep
working. It is the same module object, not a copy: the import binds `testing.gate.harness_ports` to `ciris_harness.harness_ports`,
so a test that patches one patches the other. testing/test_harness_layering.py holds this file to exactly that.
"""
import sys

from ciris_harness import harness_ports as _engine

sys.modules[__name__] = _engine
