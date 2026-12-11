"""H20 in the engine: the camera takes each named moment once, through the Screen's own screenshot or the host's
`still` part, and names what it could not take (unimplemented: no seam; error: declined, no file, never ran)."""

from __future__ import annotations

import hashlib
import json
from types import SimpleNamespace

import pytest

from ciris_harness import harness_ports as ports
from ciris_harness import stills


class Shooter:
    def __init__(self, ok=True, write=True):
        self.ok, self.write, self.paths = ok, write, []

    def screenshot(self, path):
        self.paths.append(path)
        if self.write:
            open(path, "wb").write(b"png:" + path.encode("utf-8"))
        return self.ok


class NoCamera:
    pass


def step(n, device=None):
    return SimpleNamespace(n=n, device=device)


@pytest.fixture(autouse=True)
def clean_host():
    ports.reset()
    yield
    ports.reset()


def test_moments_are_taken_after_their_step_and_at_the_end(tmp_path):
    cam = stills.Camera(tmp_path, [stills.Moment("a", "x", 2), stills.Moment("z", "x", "end", "last")],
                        {"x": Shooter()}, default="x", display_names={"x": "Maya"})
    for n in (1, 2, 3):
        cam.after_step(step(n))
    taken = cam.finish()
    assert [(t["name"], t["step"], t["status"]) for t in taken] == [("a", 2, "pass"), ("z", 3, "pass")]
    png = tmp_path / "a" / "x.png"
    assert taken[0]["sha256"] == hashlib.sha256(png.read_bytes()).hexdigest() and taken[0]["display_name"] == "Maya"
    m = json.loads(cam.write_manifest("f" * 64, "run").read_text(encoding="utf-8"))
    assert (m["status"], m["record_sha256"], len(m["stills"])) == ("pass", "f" * 64, 2)


def test_a_dial_takes_each_device_by_its_own_screen(tmp_path):
    a, b = Shooter(), Shooter()
    cam = stills.Camera(tmp_path, [stills.Moment("s", "a", 1), stills.Moment("s", "b", 2)], {"a": a, "b": b})
    cam.after_step(step(1, "a"))
    cam.after_step(step(2, "b"))
    cam.after_step(step(1, "b"))
    assert len(a.paths) == len(b.paths) == 1 and {t["device"] for t in cam.finish()} == {"a", "b"}


def test_a_host_still_part_takes_a_screen_without_a_screenshot(tmp_path):
    def still(device, screen, path):
        open(path, "wb").write(b"adb screencap")
        return True
    ports.register("h", still=still)
    cam = stills.Camera(tmp_path, [stills.Moment("s", "x", 1)], {"x": NoCamera()}, default="x")
    cam.after_step(step(1))
    assert cam.taken[0]["status"] == "pass"


@pytest.mark.parametrize("screens, want_status, want_why", [
    ({"x": NoCamera()}, "unimplemented", "registers no `still` part (mobile capture comes with the platform lift"),
    ({}, "unimplemented", "device x is not driven by this process"),
    ({"x": Shooter(ok=False)}, "error", "the device's Screen.screenshot declined"),
    ({"x": Shooter(write=False)}, "error", "answered, and no file was written"),
])
def test_what_could_not_be_taken_is_named(tmp_path, screens, want_status, want_why):
    ports.register("bare")
    cam = stills.Camera(tmp_path, [stills.Moment("s", "x", 1)], screens, default="x")
    cam.after_step(step(1))
    t = cam.taken[0]
    assert (t["status"], t["sha256"], t["path"]) == (want_status, None, None) and want_why in t["why"]
    assert json.loads(cam.write_manifest().read_text(encoding="utf-8"))["status"] == want_status


def test_a_moment_whose_step_never_ran_is_an_error(tmp_path):
    cam = stills.Camera(tmp_path, [stills.Moment("s", "x", 9), stills.Moment("e", "y")], {"x": Shooter()},
                        default="x")
    cam.after_step(step(1))
    by = {t["name"]: t for t in cam.finish()}
    assert by["s"]["why"] == "step 9 never ran on device x" and by["e"]["why"] == "device y ran no step"


def test_a_screenshot_that_raises_is_an_error_not_a_crash(tmp_path):
    class Boom:
        def screenshot(self, path):
            raise ConnectionError("gone")
    cam = stills.Camera(tmp_path, [stills.Moment("s", "x", 1)], {"x": Boom()}, default="x")
    cam.after_step(step(1))
    assert cam.taken[0]["why"] == "ConnectionError: gone"


def test_moments_come_from_the_spec_and_sit_beside_the_record(tmp_path):
    spec = {"stills": [{"name": "a", "device": "m", "after": 3, "caption": "c"}, {"name": "b", "device": "m"}]}
    assert stills.moments(spec) == [stills.Moment("a", "m", 3, "c"), stills.Moment("b", "m", "end", "")]
    assert stills.stills_dir(tmp_path / "run.json") == tmp_path / "run.stills"
