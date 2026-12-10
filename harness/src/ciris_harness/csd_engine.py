"""The card loader and the state explorer, and nothing else of the gate: the one door from the runner to check_csd5.

    from ciris_harness import csd_engine as csd5
    reg = csd5.load_registry(cfg.registry)
    m, err = csd5.load_model(path, reg)
    ex = csd5.Explorer(m)

WHY A FACADE, NOT A SPLIT. `packaging/check_csd5.py` is one 6,900-line module: the card parser, the explorer, the
gate, the TLA writer, the Kotlin tag scan, the baselines and the self-test. Its self-test plants defects by
assigning the module's own globals (`COLLAPSE`, `FORCE_COLLAPSE`, `read_mentioned`, `PART_BUDGET`, `MAX_STATES`,
`CARDS`, `BASELINE`) and the Model and Explorer read those globals at call time. Moving the Model and the Explorer
into their own module would make every one of those plants patch a name the moved code no longer reads, and the
self-test would go on reporting green while testing less. That is not a mechanical move, so it is not done here
(EXTRACTION.md, open questions). Instead this module is the boundary: it names exactly what the runner uses
(`EXPORTS`), loads the gate module from the path the configuration gives (`card_model`) without touching
`sys.path`, and the runner imports this module and never check_csd5. The layering test holds the runner to that.

The module is loaded once per path and registered as `check_csd5` in `sys.modules` (when that name is free), so
the gate's own tests and the runner share one module object and one set of globals.
"""

from __future__ import annotations

import importlib.util
import sys
from pathlib import Path

from ciris_harness import harness_config as hc

#: Everything the runner takes from the card model, and nothing more. A name not here is the gate's.
EXPORTS = (
    "Model",            # a card's three blocks, as a model (states, guards, effects, tags)
    "Explorer",         # every state the model allows, and the labelled successors of each
    "CardError",        # a card the model refuses
    "load_model",       # (Model, None) or (None, the problem line)
    "load_registry",    # ui_primitives.json
    "read_blocks",      # a card's csd:* blocks
    "derive_cases",     # one case per member and outcome
    "parse_guard",      # a guard's source, parsed
    "guard_names",      # the names a parsed guard reads
    "enum_members",     # the enum members a card's text declares
    "tag_pattern",      # a regex for a tag with templates and keyed slots
    "registry_pin_commit",  # the CIRISConstitution commit the registry is vendored from
    "IDENT",            # a lower-case id
    "BRANCHES",         # on_ok, on_refused, on_fail
    "MAX_STATES",       # the explorer's bound
)
#: The private helpers the planner reads, under public names here.
RENAMED = {
    "has_leave": "_has_leave",      # does an effect list leave the screen
    "effect_kind": "_kind",         # which effect an effect entry is
    "option_owns": "_option_owns",  # does an old `was:` tag belong to a Choice option
}

_LOADED: dict[Path, object] = {}


def gate_module(cfg: hc.HarnessConfig | None = None):
    """The card model module named by the configuration (`card_model`), loaded from its path once."""
    cfg = cfg or hc.current()
    cfg.need_cards()
    path = cfg.card_model.resolve()
    if path in _LOADED:
        return _LOADED[path]
    name = path.stem
    have = sys.modules.get(name)
    if have is not None and getattr(have, "__file__", None) and Path(have.__file__).resolve() == path:
        _LOADED[path] = have
        return have
    spec = importlib.util.spec_from_file_location(name if have is None else f"_harness_{name}", path)
    if spec is None or spec.loader is None:
        raise hc.HarnessError(f"harness member `card_model` names {path}, which cannot be loaded as a module")
    mod = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = mod          # before exec: its dataclasses look themselves up there
    try:
        spec.loader.exec_module(mod)
    except Exception:
        sys.modules.pop(spec.name, None)
        raise
    missing = [n for n in EXPORTS + tuple(RENAMED.values()) if not hasattr(mod, n)]
    if missing:
        raise hc.HarnessError(f"harness member `card_model` ({path}) lacks {missing}, which the runner uses")
    _LOADED[path] = mod
    return mod


def __getattr__(name: str):
    if name in EXPORTS:
        return getattr(gate_module(), name)
    if name in RENAMED:
        return getattr(gate_module(), RENAMED[name])
    raise AttributeError(f"csd_engine exports {sorted(EXPORTS + tuple(RENAMED))}; `{name}` is the gate's, not the runner's")
