"""Moved to the engine package: `ciris_harness.card_dial` (harness/src/ciris_harness/card_dial.py) is the only source.

This name stays so this repo's imports (`from testing.gate import card_dial`) keep
working. It is the same module object, not a copy: the import binds `testing.gate.card_dial` to `ciris_harness.card_dial`,
so a test that patches one patches the other. testing/test_harness_layering.py holds this file to exactly that.
"""
import sys

from ciris_harness import card_dial as _engine

sys.modules[__name__] = _engine
