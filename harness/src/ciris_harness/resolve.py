"""The reusable workflow's `resolve` job: inputs, manifest and spec checked; components resolved; the cap clamped;
the matrices emitted. Everything later jobs need comes out of here, once.

    ciris-harness resolve consumer --inputs "$INPUTS" --github-output "$GITHUB_OUTPUT"   # repo and ref to check out
    ciris-harness resolve --inputs "$INPUTS" --records records --github-output "$GITHUB_OUTPUT" \
        --summary "$GITHUB_STEP_SUMMARY"

`--inputs` (or `$INPUTS`) is the workflow's `toJSON(inputs)`. Workflow-call inputs have no `choice` type, so every
choice is checked here, naming the input. A refusal writes a record with the verdict `error` and exits 1; nothing
later runs on a run that could not be resolved.

PRECEDENCE. An input beats the run spec, except an input left at its default, which the spec may set (a caller
that never passes `duration_minutes` gets the spec's, not 20). The cap (capped.py) is applied after.

PINS. A component's `pin` is the consumer's: its adapters module (the manifest's `adapters`) may define `pins()`
returning {component: (label, commit)}. CIRISClient's returns its VENDORING.md §1 server pin and its own commit.
"""

from __future__ import annotations

import argparse
import importlib
import json
import os
import re
import sys
import time
from pathlib import Path
from typing import Optional

from ciris_harness import capped
from ciris_harness import components as comp
from ciris_harness import harness_config as hc
from ciris_harness import native
from ciris_harness import peer_churn as pc
from ciris_harness import roll as rl
from ciris_harness import run_spec
from ciris_harness import suite as su

#: The inputs of the reusable workflow and their defaults (requirements §2.2); `consumer` is dispatch-only.
DEFAULTS = {
    "consumer": "", "spec": "", "mode": "run", "target": "", "topology": "", "platforms": "none", "reach": "",
    "client": "pin", "server": "pin", "agent": "none", "edge": "pin", "model": "mock", "faults": "", "seed": "",
    "duration_minutes": capped.DEFAULT_MINUTES, "lanes": "1", "record": "", "strictness": "strict",
    "include_known_red": False, "attest": False, "evidence": "logs", "capture": "none", "ab": "", "ab_variant": "",
}
#: GitHub's hard limit on workflow_dispatch inputs.
MAX_INPUTS = 25
MODES = ("gate", "plan", "run", "cover", "chaos", "dial", "scene", "suite", "roll", "replay")
PLATFORMS = ("linux", "windows", "macos", "android", "ios")
STRICTNESS = ("strict", "lenient", "report")
EVIDENCE = ("minimal", "logs", "full")
CAPTURE = ("none", "stills", "clips", "marketing")
#: The runner each platform leg takes.
RUNS_ON = {"linux": "ubuntu-latest", "android": "ubuntu-latest", "windows": "windows-latest",
           "macos": "macos-15", "ios": "macos-15"}
#: Modes that hold a mesh (start nodes); the others plan or gate only.
MESH_MODES = ("run", "cover", "chaos", "dial", "scene", "suite", "roll", "replay")
LANES_RE = re.compile(r"^(?:pool:)?[1-9][0-9]*$")
MODEL_RE = re.compile(r"^(?:mock|[a-z0-9_-]+:\S+)$")
REACH_RE = re.compile(r"^[a-z][a-z0-9_-]*$")
CONSUMER_RE = re.compile(r"^(?P<repo>[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)(?:@(?P<ref>[A-Za-z0-9._/-]+))?$")


class ResolveFailure(ValueError):
    """The run cannot be resolved; the message names the input, the spec key or the component."""


def inputs_from(raw: str) -> dict:
    try:
        doc = json.loads(raw or "{}")
    except ValueError as e:
        raise ResolveFailure(f"the inputs are not JSON ({e})") from None
    if not isinstance(doc, dict):
        raise ResolveFailure("the inputs are a JSON object (toJSON(inputs))")
    if len(doc) > MAX_INPUTS:
        raise ResolveFailure(f"{len(doc)} inputs; workflow_dispatch takes at most {MAX_INPUTS}")
    unknown = sorted(set(doc) - set(DEFAULTS))
    if unknown:
        raise ResolveFailure(f"unknown input(s) {unknown}; the harness takes {sorted(DEFAULTS)}")
    return {**DEFAULTS, **{k: v for k, v in doc.items() if v is not None}}


def consumer(inputs: dict, env: Optional[dict] = None) -> tuple[str, str]:
    """(repo, ref) to check out: `consumer` on a hand dispatch, else the calling repository at its commit."""
    env = os.environ if env is None else env
    c = str(inputs.get("consumer") or "").strip()
    if not c:
        return env.get("GITHUB_REPOSITORY", ""), env.get("GITHUB_SHA", "")
    m = CONSUMER_RE.match(c)
    if not m:
        raise ResolveFailure(f"consumer {c!r} is <owner>/<repo>[@<ref>]")
    return m.group("repo"), m.group("ref") or ""


def check_choices(i: dict) -> None:
    def one(name, allowed):
        if i[name] not in allowed:
            raise ResolveFailure(f"input `{name}` is one of {list(allowed)}, not {i[name]!r}")
    one("mode", MODES)
    one("strictness", STRICTNESS)
    one("evidence", EVIDENCE)
    one("capture", CAPTURE)
    p = str(i["platforms"]).split()
    if p not in (["none"], ["all"]) and (not p or set(p) - set(PLATFORMS)):
        raise ResolveFailure(f"input `platforms` is none, all, or a space-separated subset of {list(PLATFORMS)}, "
                             f"not {i['platforms']!r}")
    if not LANES_RE.match(str(i["lanes"])):
        raise ResolveFailure(f"input `lanes` is <n> or pool:<n>, not {i['lanes']!r}")
    if not MODEL_RE.match(str(i["model"])):
        raise ResolveFailure(f"input `model` is mock or <provider>:<model id>, not {i['model']!r}")
    if i["reach"] and not REACH_RE.match(str(i["reach"])):
        raise ResolveFailure(f"input `reach` is canonical, local or a registered provider's name, not {i['reach']!r}")
    for b in ("include_known_red", "attest"):
        if not isinstance(i[b], bool):
            raise ResolveFailure(f"input `{b}` is a boolean, not {i[b]!r}")
    if i["mode"] in ("dial", "scene", "suite", "roll") and not i["spec"]:
        raise ResolveFailure(f"mode {i['mode']} needs a run spec (input `spec`)")


def platforms_of(value: str) -> list[str]:
    p = str(value).split()
    return [] if p == ["none"] else list(PLATFORMS) if p == ["all"] else [x for x in PLATFORMS if x in p]


def pick(i: dict, spec: dict, name: str, spec_value):
    """The input, unless it is at its default and the spec sets the value."""
    if spec_value is not None and i.get(name) == DEFAULTS[name]:
        return spec_value
    return i.get(name)


#: Inputs this engine accepts and validates but cannot act on yet: input -> (is it asked for, why not).
NOT_YET = {
    "attest": (lambda v: v is True, "Sigstore provenance over the record is H12"),
    "capture": (lambda v: v != "none", "stills are taken by `first_run run --spec` and `dial run --spec` (H20), "
                "and in this workflow need the platform job (H11); clips and marketing are H21-H25"),
    "faults": (lambda v: bool(v), "fault schedules are H8"),
    "ab": (lambda v: bool(v), "A/B arms are H26"),
    "ab_variant": (lambda v: bool(v), "A/B arms are H26"),
    "lanes": (lambda v: str(v) != "1", "lanes and the pool are H13"),
    "record": (lambda v: bool(v), "replay of a record by the workflow is not wired yet (first_run replay is)"),
}


def not_yet(inputs: dict) -> list[str]:
    """Each input that asks for what this engine cannot do yet, by name: the run's verdict is then at best
    `unimplemented`, never a pass that did not do what was asked."""
    return [f"{k}={inputs[k]!r}: unimplemented ({why})" for k, (asked, why) in NOT_YET.items() if asked(inputs[k])]


def host_pins(cfg: hc.HarnessConfig) -> dict:
    if not cfg.adapters:
        return {}
    mod = importlib.import_module(cfg.adapters)
    fn = getattr(mod, "pins", None)
    return dict(fn()) if fn is not None else {}


def resolve(inputs: dict, root: Path, env: Optional[dict] = None, reads: Optional[comp.Reads] = None,
            pins: Optional[dict] = None) -> dict:
    """Everything the later jobs read. Raises ResolveFailure (or a HarnessError / SpecError / CapError /
    ResolveError, each naming what it refuses)."""
    env = os.environ if env is None else env
    check_choices(inputs)
    cfg = hc.HarnessConfig.resolve(cwd=root, env=dict(env))
    spec: dict = {}
    spec_path = None
    if inputs["spec"]:
        spec_path = run_spec.find(inputs["spec"], cfg.runs, root)
        spec = run_spec.load(spec_path)
    cap = capped.clamp(pick(inputs, spec, "duration_minutes", spec.get("duration_minutes")))
    late = capped.schedule_after_deadline(spec.get("schedule"), cap.minutes)
    if late:
        raise ResolveFailure("; ".join(late))
    mode = inputs["mode"]
    engine = mesh_checks(inputs, spec, root)
    case = case_checks(inputs, spec, cap.minutes)
    legs = platforms_of(inputs["platforms"])
    spec_comps = spec.get("components") or {}
    specs = {n: pick(inputs, spec, n, spec_comps.get(n)) for n in comp.COMPONENTS}
    used = [] if mode not in MESH_MODES else [n for n in comp.COMPONENTS if n != "client" or legs]
    if mode == "roll":                      # a long jump uses the component that rolls, and nothing else
        used = [engine["roll_component"]]
    consumer_commit = "" if inputs.get("consumer") else env.get("GITHUB_SHA", "")
    pins = host_pins(cfg) if pins is None else pins
    resolved = comp.resolve_all(specs, reads, pins,
                                # GITHUB_SHA is the consumer's only when it called; a hand dispatch names a ref
                                consumer_commit=consumer_commit, used=used)
    holds_mesh = mode in MESH_MODES
    roll_from = None
    if mode == "roll" and engine["roll_from"]:
        roll_from = comp.resolve_component(engine["roll_component"], engine["roll_from"], reads or comp.Reads(),
                                           pins, consumer_commit).as_dict()
    chunk = {"chunk": inputs["target"] or "all", "mode": mode,
             "spec": str(spec_path.relative_to(root)) if spec_path else "", "target": inputs["target"],
             "topology": inputs["topology"], "strictness": inputs["strictness"],
             "include_known_red": inputs["include_known_red"], "seed": inputs["seed"]}
    if roll_from:
        chunk["roll_from"] = roll_from
    mesh = [chunk] if holds_mesh and not legs else []
    platform = [{"platform": p, "runs_on": RUNS_ON[p], "mode": mode, "target": inputs["target"]} for p in legs] \
        if holds_mesh else []
    reach = inputs["reach"] or spec.get("reach") or ("canonical" if len(legs) > 1 else "local")
    return {
        "host": cfg.host, "manifest_version": cfg.version, "mode": mode, "target": inputs["target"],
        "spec": str(spec_path.relative_to(root)) if spec_path else "", "reach": reach,
        "cap": cap.as_dict(), "minutes": cap.minutes, "ttl_s": cap.ttl_s,
        "components": comp.identities(resolved), "mesh": mesh, "platform": platform,
        "unused_spec_keys": run_spec.unused(spec), "display_names": run_spec.display_names(spec),
        "strictness": inputs["strictness"], "capture": inputs["capture"], "evidence": inputs["evidence"],
        "roll_from": roll_from, "case": case,
        "unimplemented": not_yet(inputs) + (engine["unimplemented"] if holds_mesh and not legs else [])
        + [f"component {c.name}: {c.note}" for c in resolved.values() if c.status == comp.UNIMPLEMENTED],
    }


def mesh_checks(inputs: dict, spec: dict, root: Path) -> dict:
    """What the mesh job will be asked, checked here so a run that cannot work never starts: the topology loads,
    the schedule names its nodes (an op this engine cannot do yet is `unimplemented` by name), a roll is declared
    and its from-version is a form its component takes, and `include_known_red` has a suite to carry it."""
    mode, out = inputs["mode"], {"unimplemented": [], "roll_from": None, "roll_component": "server"}
    suites = su.from_spec(spec)
    topo_src = inputs["topology"] or spec.get("topology")
    t = None
    if topo_src and mode != "suite":
        try:
            t = native.load_topology(topo_src, root)
        except native.TopologyError as e:
            raise ResolveFailure(f"topology: {e}") from None
        out["unimplemented"] += native.unimplemented(t)
    bad, later = native.check_schedule(spec.get("schedule"), t)
    if bad:
        raise ResolveFailure("; ".join(bad))
    out["unimplemented"] += later
    if mode == "roll":
        if not spec.get("roll"):
            raise ResolveFailure("mode roll needs `roll:` in the run spec (roll.py)")
        try:
            out["roll_from"] = rl.from_spec_value(spec["roll"], inputs["target"])
        except comp.ResolveError as e:
            raise ResolveFailure(f"roll: the `target` input in roll mode is the from-version: {e}") from None
        out["roll_component"] = spec["roll"].get("component", "server")
    if inputs["include_known_red"] and not any("{known_red_flag}" in s.cmd for s in suites):
        out["unimplemented"].append("include_known_red=True: unimplemented (no suite in the run spec takes "
                                    "{known_red_flag}; known-red steps are a suite's)")
    return out


def case_checks(inputs: dict, spec: dict, minutes: int) -> Optional[dict]:
    """The native provider's built-in case (peer_churn.py), when the spec's `scenario:` or the target asks for it:
    its settings checked, and refused here when it cannot fit the mesh's minutes (naming how many peers fit)."""
    if inputs["mode"] not in MESH_MODES or inputs["mode"] in ("suite", "roll"):
        return None
    try:
        s = pc.from_spec(spec, inputs["target"])
    except pc.ChurnError as e:
        raise ResolveFailure(str(e)) from None
    if s is None:
        return None
    if inputs["topology"] or spec.get("topology"):
        raise ResolveFailure(f"{pc.NAME} boots its own seat and peers; it takes no topology")
    bad = pc.fit_problems(s, minutes)
    if bad:
        raise ResolveFailure("; ".join(bad))
    return {"name": pc.NAME, "churn": s["churn"], "churn_wave": s["churn_wave"], "estimate_s": pc.estimate_s(s),
            "max_churn_in_cap": pc.max_churn(s, minutes)}


def write_outputs(path: Path, out: dict) -> None:
    with Path(path).open("a", encoding="utf-8") as fh:
        for k in ("minutes", "ttl_s", "mode", "reach", "host"):
            fh.write(f"{k}={out[k]}\n")
        for k in ("mesh", "platform", "components"):
            fh.write(f"{k}={json.dumps(out[k], separators=(',', ':'), sort_keys=True)}\n")


def summary(out: dict) -> str:
    lines = ["## harness: resolve", "", f"- host `{out['host']}` (manifest {out['manifest_version']}), mode "
             f"`{out['mode']}`, reach `{out['reach']}`", f"- cap: {out['cap']['note']}; identity TTL "
             f"{out['ttl_s']} s; mesh jobs time out at {capped.JOB_TIMEOUT_MIN} min (bring-up, mesh, teardown)"]
    for c in out["components"].values():
        lines.append(f"- {c['name']}: {c['status']} `{c['spec']}` -> {c['version'] or c['commit'] or '-'}"
                     + (f" ({c['note']})" if c["note"] else ""))
    for d, v in out["display_names"].items():
        lines.append(f"- device {d} display name {v['display_name']!r}: {v['status']} ({v['why']})")
    if out.get("case"):
        c = out["case"]
        lines.append(f"- case `{c['name']}`: {c['churn']} peers, {c['churn_wave']} at a time, about "
                     f"{c['estimate_s']:.0f} s of mesh time; at most {c['max_churn_in_cap']} peers fit the cap")
    for u in out["unimplemented"]:
        lines.append(f"- {u}")
    if out["unused_spec_keys"]:
        lines.append(f"- spec keys this engine does not act on yet: {', '.join(out['unused_spec_keys'])}")
    return "\n".join(lines) + "\n"


def record(out: Optional[dict], failure: Optional[str], inputs: dict) -> dict:
    return {"command": "resolve", "started": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
            "verdict": "error" if failure else ("unimplemented" if out and out["unimplemented"] else "pass"),
            "ok": failure is None and not (out and out["unimplemented"]),
            "failure": failure or ("; ".join(out["unimplemented"]) if out and out["unimplemented"] else None),
            "request": inputs, "resolved": out, "components": (out or {}).get("components")}


def main(argv: Optional[list] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("what", nargs="?", choices=("run", "consumer"), default="run")
    ap.add_argument("--inputs", default=os.environ.get("INPUTS", "{}"))
    ap.add_argument("--root", default=".", help="the consumer's checkout")
    ap.add_argument("--records", help="where the resolve record goes")
    ap.add_argument("--github-output", type=Path)
    ap.add_argument("--summary", type=Path, help="$GITHUB_STEP_SUMMARY")
    args = ap.parse_args(argv)
    inputs: dict = {}
    try:
        inputs = inputs_from(args.inputs)
        if args.what == "consumer":
            repo, ref = consumer(inputs)
            if args.github_output:
                with args.github_output.open("a", encoding="utf-8") as fh:
                    fh.write(f"repository={repo}\nref={ref}\n")
            print(f"{repo}@{ref}")
            return 0
        out = resolve(inputs, Path(args.root).resolve())
        failure = None
    except (ResolveFailure, hc.HarnessError, run_spec.SpecError, capped.CapError, comp.ResolveError) as e:
        out, failure = None, f"{type(e).__name__}: {e}"
    if args.records:
        Path(args.records).mkdir(parents=True, exist_ok=True)
        (Path(args.records) / "resolve.json").write_text(
            json.dumps(record(out, failure, inputs), indent=1, sort_keys=True, default=str) + "\n", encoding="utf-8")
    if failure:
        print(f"::error::{failure}", file=sys.stderr)
        return 1
    if args.github_output:
        write_outputs(args.github_output, out)
    if args.summary:
        with args.summary.open("a", encoding="utf-8") as fh:
            fh.write(summary(out))
    if out["cap"]["clamped"]:
        print(f"::notice::{out['cap']['note']}", file=sys.stderr)
    print(json.dumps(out, indent=1, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
