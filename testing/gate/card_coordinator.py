"""Moved to the engine package: `ciris_harness.card_coordinator` (CIRISAI/CIRISHarness, src/ciris_harness/card_coordinator.py; the pinned tag is in
testing/requirements.txt) is the only source.

This name stays so this repo's imports (`from testing.gate import card_coordinator`) keep
working. It is the same module object, not a copy: the import binds `testing.gate.card_coordinator` to `ciris_harness.card_coordinator`,
so a test that patches one patches the other. testing/test_harness_layering.py holds this file to exactly that.
"""
import sys

from ciris_harness import card_coordinator as _engine

sys.modules[__name__] = _engine
