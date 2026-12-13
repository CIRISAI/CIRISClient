"""The flows' screenshots, filed where the harness's capture reads stills (capture-and-ab.md "Stills").

A capturing leg (the workflow's `capture: stills | clips | marketing`) has its first run write the run spec's
moments to `<capture dir>/stills/`: one PNG per moment at `<moment>/<device>.png`, listed with its sha256 in
`stills/manifest.json`. The contact sheet, the leg's upload (`harness-capture-<leg>`) and `ab compare` read that
manifest and nothing else. The flows suite runs after the first run and takes its own screenshots
(flow_spec.FlowRunner._shot: `<artifacts>/shots/flow-<flow>-<step>.png`), which used to land only in the evidence,
where none of the three looks.

So after the flows, each of their screenshots is copied in as one more moment, `flow-<flow>-<step>`, on the leg's
device (the manifest's own), with `after: "flow"` and its sha256, and the contact sheet is written again. Two arms
of an A/B run then compare the flows' screens moment by moment as they compare the first run's.

Only a leg that is capturing has a manifest; with none this files nothing and says so. A moment the manifest
already names is left alone (a re-run of the suite does not duplicate it). The engine's `stills` row was computed
from the first run's moments before the suite ran, so it is not changed by this.
"""

from __future__ import annotations

import hashlib
import json
import re
import shutil
import time
from pathlib import Path
from typing import Optional

STILLS_DIR = "stills"
MANIFEST = "manifest.json"
SHEET = "contact.html"


def _worst(statuses) -> str:
    s = set(statuses)
    return next((x for x in ("error", "fail", "unimplemented") if x in s), "pass")


def file_flow_stills(capture_dir: Optional[Path], shots_dir: Path) -> tuple[int, str]:
    """(moments added, what happened). Copies every `flow-*.png` under `shots_dir` into the capture's stills."""
    if not capture_dir:
        return 0, "no capture directory: the leg is not capturing"
    stills = Path(capture_dir) / STILLS_DIR
    mpath = stills / MANIFEST
    if not mpath.is_file():
        return 0, f"no stills manifest at {mpath}: the leg is not capturing stills, so the flows' shots stay in the evidence"
    try:
        doc = json.loads(mpath.read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        return 0, f"the stills manifest is unreadable ({e}); nothing filed"
    taken = doc.setdefault("stills", [])
    device = next((s.get("device") for s in taken if s.get("device")), None) or "app"
    names = {s.get("name") for s in taken}
    added = 0
    for png in sorted(Path(shots_dir).rglob("flow-*.png")):
        if not png.is_file() or png.stat().st_size == 0:
            continue
        name = re.sub(r"[^A-Za-z0-9_.-]", "_", png.stem)
        if name in names:
            continue
        dest = stills / name / f"{device}.png"
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(png, dest)
        taken.append({"name": name, "device": device, "step": None, "after": "flow",
                      "caption": f"flows suite: {png.stem.removeprefix('flow-')}",
                      "path": dest.relative_to(stills).as_posix(),
                      "sha256": hashlib.sha256(dest.read_bytes()).hexdigest(), "status": "pass", "why": "",
                      "taken": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())})
        names.add(name)
        added += 1
    doc["status"] = _worst(s.get("status") for s in taken) if taken else doc.get("status", "error")
    mpath.write_text(json.dumps(doc, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    _resheet(Path(capture_dir))
    return added, f"{added} flow screenshot(s) filed as stills in {stills}"


def _resheet(capture_dir: Path) -> None:
    """The contact sheet again, with the title the leg gave it."""
    try:
        from ciris_harness import capture  # noqa: PLC0415
    except ImportError:
        return
    title = "Contact sheet"
    old = capture_dir / SHEET
    if old.is_file():
        m = re.search(r"<title>(.*?)</title>", old.read_text(encoding="utf-8", errors="replace"), re.S)
        if m:
            import html  # noqa: PLC0415
            title = html.unescape(m.group(1))
    capture.contact_sheet(capture_dir, title)
