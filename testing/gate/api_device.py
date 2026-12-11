"""Moved to the engine package: `ciris_harness.api_device` (CIRISAI/CIRISHarness, src/ciris_harness/api_device.py; the pinned tag is in
testing/requirements.txt) is the only source.

This name stays so this repo's imports (`from testing.gate import api_device`) keep
working. It is the same module object, not a copy: the import binds `testing.gate.api_device` to `ciris_harness.api_device`,
so a test that patches one patches the other. testing/test_harness_layering.py holds this file to exactly that.
"""
import sys

from ciris_harness import api_device as _engine

sys.modules[__name__] = _engine
