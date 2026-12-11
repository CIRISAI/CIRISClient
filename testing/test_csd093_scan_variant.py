"""CSD-093 on a device that cannot scan (CIRISClient#415).

The strict dial `add_device_then_contact` failed on desktop: the card said `btn_add_device_scan` is drawn
while the code field is editable, and a desktop draws `btn_add_device_scan_status` (one sentence, "paste
instead") and no button. The card now models both, as CSD-005 does: the control where the device can scan,
the sentence where it cannot, decided by the device (`scanner.camera`, a local read).
"""
from __future__ import annotations

import json
import subprocess
import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
CARD = ROOT / "FSD/CSD/CSD-093-show-approval-code.md"


def _tags() -> dict[str, str]:
    out = subprocess.run([sys.executable, "packaging/check_csd5.py", "--tags", "CSD-093"], cwd=ROOT,
                         capture_output=True, text=True, check=True).stdout
    pairs = {}
    for line in out.splitlines():
        if "->" in line:
            old, new = (p.strip() for p in line.split("->", 1))
            pairs[old] = new
    return pairs


# csd-case: CSD-093 scanner=ok
def test_the_sentence_a_device_that_cannot_scan_draws_is_claimed_by_the_card():
    tags = _tags()
    assert tags.get("btn_add_device_scan") == "scan_add_device_code"
    assert tags.get("btn_add_device_scan_status") == "scan_add_device_code_paste", tags
    text = CARD.read_text(encoding="utf-8")
    assert 'present: "editable and can_scan", was: btn_add_device_scan}' in text
    assert 'present: "editable and cannot_scan", was: btn_add_device_scan_status}' in text
    kotlin = (ROOT / "client/shared/src/commonMain/kotlin/ai/ciris/mobile/shared/ui/screens/AddDeviceScreens.kt").read_text(encoding="utf-8")
    assert 'const val SCAN_STATUS = "btn_add_device_scan_status"' in kotlin
    assert "statusTag = AddDeviceTags.SCAN_STATUS" in kotlin, "the screen names the sentence's tag, so the gate can read it"


DIAL = """\
dial: add_device_then_contact
says: "A new ID, B added to A by code, C another person"
reach: local
texts: {username: qaadmin, password: "QaAdmin!2345"}
devices:
  a: {platform: macos, destination: new_id, answers: {name: QA Person One, age: adult, visible: false}}
  b: {platform: macos, destination: add_device, of: a, answers: {visible: false}}
  c: {platform: macos, destination: new_id, answers: {name: QA Person Two, age: adult, visible: false}}
"""


def test_the_strict_dial_plans_and_does_not_demand_the_scan_button_on_the_joining_device(tmp_path):
    pytest.importorskip("ciris_harness")
    dial = tmp_path / "add_device_then_contact.yaml"
    dial.write_text(DIAL, encoding="utf-8")
    run = subprocess.run([sys.executable, "testing/gate/first_run.py", "dial", "plan", str(dial), "--json"],
                         cwd=ROOT, capture_output=True, text=True)
    assert run.returncode == 0, run.stderr[-2000:]
    steps = []

    def walk(o):
        if isinstance(o, dict):
            if o.get("card") == "CSD-093" and isinstance(o.get("drawn"), dict):
                steps.append(o)
            for v in o.values():
                walk(v)
        elif isinstance(o, list):
            for v in o:
                walk(v)

    walk(json.loads(run.stdout))
    assert steps, "the dial has CSD-093 steps on the joining device"
    # Which of the two the device draws is the device's own fact; the plan asserts neither, so a desktop that
    # draws the sentence and a phone that draws the button both pass the strict check.
    for s in steps:
        assert "btn_add_device_scan" not in [t for aliases in s["drawn"].values() for t in aliases], s.get("n")
