"""CIRISHarness: the card-driven QA engine for CIRIS, as one package.

The engine plans a run from a consumer's cards (CSD/5), drives devices through ports the consumer registers
(`harness_ports`), resolves the components a run pins (`components`), keeps a run inside its cap (`capped`), and
writes a seeded, replayable run record (`run_record`). Definitions stay with their owners: the cards, overlays,
dials, topologies and bindings are the consumer's, named by its `ciris-harness.json` (`harness_config`).

`__version__` is the one place the version is written; pyproject.toml reads it, and a run record writes the
installed distribution's version (`run_record.engine_version`).
"""

__version__ = "0.1.0"
