"""Stills at named moments (capture C1, H20): a run spec names the moments, the driver photographs each one when
its step has run, and a manifest beside the run record lists every still with its sha256.

    # in the run spec (run_spec.py)
    stills:
      - {name: code_shown, device: a, after: 7, caption: "the code on her screen"}
      - {name: done, device: a}                      # after: end (the device's last step)

    ciris-harness run new_id --spec runs/stills.yaml --record out/run.json ...   # stills in out/run.stills/

THE SEAM IS THE EXISTING ONE. A still is taken through the device's `Screen` (harness_ports): an automation server
that offers `screenshot(path)` (CIRISClient's desktop `POST /screenshot`, which reads the app's own skia layer)
writes the PNG itself. A host may instead register a `still` part (`harness_ports.register(still=...)`, a callable
(device, Screen, path) -> bool), which is where `adb exec-out screencap` and `simctl io screenshot` belong once the
platform lift (H11) brings them into the engine. A device with neither is `unimplemented`, by name; a capture that
writes nothing is an `error`; a moment whose step never ran is an `error`. Nothing is silently missing.

THE MANIFEST (`<record>.stills/manifest.json`): every moment with its name, device, the step it followed, the file,
its sha256, its status and why, the caption, and the device's display name as the run spec set it (applied in the
app later; run_spec.display_names says why not yet). Stills are stored as `<moment>/<device>.png`.
"""

from __future__ import annotations

import hashlib
import json
import time
from dataclasses import dataclass
from pathlib import Path
from typing import Callable, Optional

from ciris_harness import harness_ports as ports

MANIFEST = "manifest.json"


@dataclass(frozen=True)
class Moment:
    name: str
    device: str
    after: object = "end"        # a step number, or "end"
    caption: str = ""


def moments(spec: dict) -> list[Moment]:
    """The run spec's `stills` (already validated by run_spec.validate)."""
    return [Moment(s["name"], s["device"], s.get("after", "end"), s.get("caption", "")) for s in spec.get("stills") or []]


def stills_dir(record_path: Path | str) -> Path:
    """Beside the run record: `run.json` -> `run.stills/`."""
    p = Path(record_path)
    return p.with_name(p.stem + ".stills")


class Camera:
    """Takes the run's stills. `screens` maps a device to its Screen; `default` is the device a single-device run's
    steps belong to (their `device` is None)."""

    def __init__(self, out_dir: Path, wanted: list[Moment], screens: dict, default: Optional[str] = None,
                 display_names: Optional[dict] = None, still: Optional[Callable] = None):
        self.out, self.wanted, self.screens, self.default = Path(out_dir), list(wanted), dict(screens), default
        self.display_names = display_names or {}
        self._still = still
        self.taken: list[dict] = []
        self.last: dict[str, int] = {}
        self._done: set = set()

    def _capture(self, device: str, path: Path) -> tuple[str, str]:
        """(status, why) of one capture through the seam."""
        screen = self.screens.get(device)
        if screen is None:
            return "unimplemented", (f"device {device} is not driven by this process (a remote worker's stills are "
                                     "its own, not built yet)")
        try:
            if callable(getattr(screen, "screenshot", None)):
                ok = screen.screenshot(str(path))
                how = "the device's Screen.screenshot"
            else:
                still = self._still or ports.host().still
                if still is None:
                    return "unimplemented", (f"device {device}'s Screen has no screenshot and the host registers no "
                                             "`still` part (mobile capture comes with the platform lift, H11)")
                ok = still(device, screen, str(path))
                how = "the host's `still` part"
        except Exception as e:  # noqa: BLE001 — the manifest says what broke; the run is not stopped by a photo
            return "error", f"{type(e).__name__}: {e}"
        if not ok:
            return "error", f"{how} declined"
        if not path.is_file() or path.stat().st_size == 0:
            return "error", f"{how} answered, and no file was written at {path}"
        return "pass", ""

    def take(self, m: Moment, step: Optional[int]) -> dict:
        path = self.out / m.name / f"{m.device}.png"
        path.parent.mkdir(parents=True, exist_ok=True)
        status, why = self._capture(m.device, path)
        entry = {"name": m.name, "device": m.device, "step": step, "after": m.after, "caption": m.caption,
                 "path": path.relative_to(self.out).as_posix() if status == "pass" else None,
                 "sha256": hashlib.sha256(path.read_bytes()).hexdigest() if status == "pass" else None,
                 "status": status, "why": why, "taken": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())}
        if m.device in self.display_names:
            entry["display_name"] = self.display_names[m.device]
        self.taken.append(entry)
        self._done.add((m.name, m.device))
        return entry

    def after_step(self, step) -> None:
        """The driver's hook: called once each step has run (and settled, when the step settles)."""
        device = getattr(step, "device", None) or self.default
        n = getattr(step, "n", None)
        if device is None or n is None:
            return
        self.last[device] = n
        for m in self.wanted:
            if (m.name, m.device) not in self._done and m.device == device and m.after == n:
                self.take(m, n)

    def finish(self) -> list[dict]:
        """At the end of the run: the `end` moments, and every moment whose step never ran, as an error."""
        for m in self.wanted:
            if (m.name, m.device) in self._done:
                continue
            if m.after == "end" and m.device in self.last:
                self.take(m, self.last[m.device])
            else:
                why = (f"step {m.after} never ran on device {m.device}" if m.after != "end"
                       else f"device {m.device} ran no step")
                self.taken.append({"name": m.name, "device": m.device, "step": None, "after": m.after,
                                   "caption": m.caption, "path": None, "sha256": None, "status": "error", "why": why,
                                   **({"display_name": self.display_names[m.device]}
                                      if m.device in self.display_names else {})})
                self._done.add((m.name, m.device))
        return self.taken

    def write_manifest(self, record_sha256: Optional[str] = None, run: Optional[str] = None) -> Path:
        self.out.mkdir(parents=True, exist_ok=True)
        doc = {"run": run, "record_sha256": record_sha256, "stills": self.taken,
               "status": worst([s["status"] for s in self.taken])}
        p = self.out / MANIFEST
        p.write_text(json.dumps(doc, indent=1, sort_keys=True) + "\n", encoding="utf-8")
        return p


def worst(statuses) -> str:
    s = set(statuses)
    return next((x for x in ("error", "fail", "unimplemented") if x in s), "pass")
