"""Moved to the engine package: `ciris_harness.card_plan` (CIRISAI/CIRISHarness, src/ciris_harness/card_plan.py; the pinned tag is in
testing/requirements.txt) is the only source.

This name stays so this repo's imports (`from testing.gate import card_plan`) keep
working. It is the same module object, not a copy: the import binds `testing.gate.card_plan` to `ciris_harness.card_plan`,
so a test that patches one patches the other. testing/test_harness_layering.py holds this file to exactly that.
"""
import sys

from ciris_harness import card_plan as _engine

sys.modules[__name__] = _engine
