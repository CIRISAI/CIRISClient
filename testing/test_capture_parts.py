"""The host's `still` and `record` parts (testing/gate/capture_parts.py) behind the harness's capture port, with no
device: adb, simctl, ffmpeg and the app's readback are faked, and the engine's own capture.Clips and stills.Camera
read what the parts leave. What needs a device (a real screenrecord, a real simulator, ffmpeg on a runner) is what
only a CI run shows."""

from __future__ import annotations

import io
import json
import subprocess
import time
from pathlib import Path
from types import SimpleNamespace

import pytest

import testing  # noqa: F401
from ciris_harness import capture as cap
from ciris_harness import harness_ports as ports
from ciris_harness import stills
from testing.gate import capture_parts as cp
from testing.gate import host_adapters

PNG = b"\x89PNG\r\n\x1a\nfake-frame"
SCREEN = SimpleNamespace(base_url="http://127.0.0.1:9091")


def done(cmd, rc=0, stdout=b"", stderr=""):
    return subprocess.CompletedProcess(cmd, rc, stdout=stdout, stderr=stderr)


# ── the platform and the cap ─────────────────────────────────────────────────

def test_the_cap_is_the_engine_s_and_the_platform_comes_from_the_leg():
    assert cp.CLIP_MAX_BYTES == cap.CLIP_MAX_BYTES and cp.CLIP_SOFT_BYTES < cap.CLIP_MAX_BYTES
    assert [cp.platform_of({"HARNESS_PLATFORM": p}) for p in ("linux", "windows", "macos", "android", "ios")] == \
        ["desktop", "desktop", "desktop", "android", "ios"]
    assert cp.platform_of({}) == "desktop"


def test_the_host_registers_still_and_record_and_a_mobile_screen_has_no_screenshot(monkeypatch):
    ports.reset()
    try:
        h = host_adapters.register_host()
        assert h.still is host_adapters.still and h.record is host_adapters.record
        monkeypatch.setenv("HARNESS_PLATFORM", "linux")
        assert callable(getattr(h.screen("http://x"), "screenshot", None))
        for p in ("android", "ios"):
            monkeypatch.setenv("HARNESS_PLATFORM", p)
            s = h.screen("http://127.0.0.1:19091")
            # the engine's Camera then uses the host's `still` (stills.Camera._capture)
            assert not callable(getattr(s, "screenshot", None)) and s.base_url == "http://127.0.0.1:19091"
            assert callable(s.tree) and callable(s.state)
    finally:
        ports.reset()


# ── stills ───────────────────────────────────────────────────────────────────

def test_a_desktop_still_is_the_app_s_own_readback(tmp_path):
    seen = []
    ok = cp.still("app", SCREEN, str(tmp_path / "m" / "app.png"), platform="desktop",
                  fetch=lambda base: seen.append(base) or PNG)
    assert ok and (tmp_path / "m" / "app.png").read_bytes() == PNG and seen == ["http://127.0.0.1:9091"]
    assert not cp.still("app", SCREEN, str(tmp_path / "e.png"), platform="desktop", fetch=lambda b: b"")


def test_an_android_still_is_screencap_over_exec_out(tmp_path, monkeypatch):
    monkeypatch.setattr(cp, "_adb", lambda: ["adb"])
    calls = []
    ok = cp.still("app", SCREEN, str(tmp_path / "a.png"), platform="android",
                  sh=lambda cmd, **kw: calls.append(cmd) or done(cmd, stdout=PNG))
    assert ok and calls == [["adb", "exec-out", "screencap", "-p"]] and (tmp_path / "a.png").read_bytes() == PNG
    assert not cp.still("app", SCREEN, str(tmp_path / "b.png"), platform="android",
                        sh=lambda cmd, **kw: done(cmd, rc=1, stderr=b"no device"))


def test_an_ios_still_is_simctl_io_screenshot_to_an_absolute_path(tmp_path):
    calls = []

    def sh(cmd, **kw):
        calls.append(cmd)
        Path(cmd[-1]).write_bytes(PNG)
        return done(cmd)
    ok = cp.still("app", SCREEN, str(tmp_path / "i.png"), platform="ios", sh=sh, env={"CIRIS_IOS_UDID": "U-1"})
    assert ok and calls[0][:5] == ["xcrun", "simctl", "io", "U-1", "screenshot"] and Path(calls[0][-1]).is_absolute()


def test_the_engine_s_camera_takes_a_mobile_still_through_the_part(tmp_path, monkeypatch):
    monkeypatch.setenv("HARNESS_PLATFORM", "android")
    monkeypatch.setattr(cp, "_adb", lambda: ["adb"])
    monkeypatch.setattr(cp.subprocess, "run", lambda cmd, **kw: done(cmd, stdout=PNG))
    screen = host_adapters._mobile_screen()(base_url="http://127.0.0.1:19091")
    cam = stills.Camera(tmp_path, [stills.Moment("you_step", "app", 3)], {"app": screen}, default="app",
                        still=host_adapters.still)
    cam.after_step(SimpleNamespace(n=3, device=None))
    (entry,) = cam.taken
    assert entry["status"] == "pass" and entry["path"] == "you_step/app.png", entry


# ── the desktop recorder ─────────────────────────────────────────────────────

class FakeFfmpeg:
    def __init__(self, cmd, **kw):
        self.cmd, self.stdin, self.returncode = cmd, io.BytesIO(), None
        self.stderr = io.BytesIO(b"")
        self.out = Path(cmd[-1])

    def wait(self, timeout=None):
        data = self.stdin.getvalue()
        if data:
            self.out.write_bytes(b"mp4:" + data[:64])
        self.returncode = 0
        return 0

    def kill(self):
        pass


class Closable(io.BytesIO):
    def close(self):  # keep the buffer readable after the recorder closes stdin
        pass


def _ffmpeg_popen(made):
    def popen(cmd, **kw):
        p = FakeFfmpeg(cmd, **kw)
        p.stdin = Closable()
        made.append(p)
        return p
    return popen


def test_the_desktop_recorder_pipes_the_readback_into_ffmpeg_at_a_fixed_rate(tmp_path):
    made = []
    r = cp.DesktopRecorder("http://a", tmp_path / "clips" / "app.mp4", fps=20, which=lambda _: "/usr/bin/ffmpeg",
                           popen=_ffmpeg_popen(made), fetch=lambda b: PNG)
    time.sleep(0.3)
    assert r.stop() is True
    (p,) = made
    assert p.cmd[0] == "/usr/bin/ffmpeg" and "image2pipe" in p.cmd and p.cmd[-1].endswith("app.mp4")
    assert ["-framerate", "20"] == p.cmd[p.cmd.index("-framerate"):p.cmd.index("-framerate") + 2]
    assert r.frames >= 2 and (tmp_path / "clips" / "app.mp4").stat().st_size > 0


def test_without_ffmpeg_the_desktop_recorder_keeps_frames_and_declines(tmp_path):
    r = cp.DesktopRecorder("http://a", tmp_path / "app.mp4", fps=20, which=lambda _: None, fetch=lambda b: PNG)
    time.sleep(0.25)
    assert r.stop() is False
    assert not (tmp_path / "app.mp4").exists()
    doc = json.loads((tmp_path / "app.frames" / "frames.json").read_text(encoding="utf-8"))
    assert doc["clip"] is None and doc["frames"] == len(list((tmp_path / "app.frames").glob("*.png"))) >= 2
    assert "one video file" in doc["why"]


def test_a_desktop_recorder_that_wrote_nothing_returns_false(tmp_path):
    made = []
    r = cp.DesktopRecorder("http://a", tmp_path / "app.mp4", fps=20, which=lambda _: "ffmpeg",
                           popen=_ffmpeg_popen(made), fetch=lambda b: b"")
    time.sleep(0.15)
    assert r.stop() is False and not (tmp_path / "app.mp4").exists()


def test_the_desktop_recorder_stops_short_of_the_cap(tmp_path):
    r = cp.DesktopRecorder("http://a", tmp_path / "app.mp4", fps=50, which=lambda _: None, fetch=lambda b: PNG,
                           soft_bytes=len(PNG) * 3)
    time.sleep(0.3)
    r.stop()
    assert r.cut and r.frames == 3


RAW = (b"\x10\x20\x30\xff" * 4, 2, 2)   # a 2x2 BGRA frame


def test_raw_frames_go_to_ffmpeg_as_a_rawvideo_stream_of_their_size_at_the_raw_rate(tmp_path):
    made = []
    r = cp.DesktopRecorder("http://a", tmp_path / "app.mp4", which=lambda _: "ffmpeg", popen=_ffmpeg_popen(made),
                           fetch=lambda b: pytest.fail("a PNG was asked of an app that answers raw frames"),
                           fetch_raw=lambda b: RAW, env={})
    time.sleep(0.4)
    assert r.stop() is True
    (p,) = made
    at = p.cmd.index("-f")
    assert p.cmd[at:at + 6] == ["-f", "rawvideo", "-pix_fmt", "bgra", "-video_size", "2x2"]
    assert p.cmd[p.cmd.index("-framerate") + 1] == str(cp.DESKTOP_RAW_FPS)
    assert r.mode == "raw" and r.frames >= 2


def test_an_app_with_no_raw_frames_is_filmed_in_pngs_and_the_recorder_says_so(tmp_path):
    made = []
    r = cp.DesktopRecorder("http://a", tmp_path / "app.mp4", which=lambda _: "ffmpeg", popen=_ffmpeg_popen(made),
                           fetch=lambda b: PNG, fetch_raw=lambda b: None, env={})
    time.sleep(0.5)
    assert r.stop() is True
    (p,) = made
    assert "image2pipe" in p.cmd and p.cmd[p.cmd.index("-framerate") + 1] == str(cp.DESKTOP_FPS)
    assert r.mode == "png" and any("no raw frames" in n for n in r.notes)


def test_a_raw_frame_of_another_size_is_left_out_and_said(tmp_path):
    made, sizes = [], iter([RAW, RAW] + [(b"\0" * 36, 3, 3)] * 1000)
    r = cp.DesktopRecorder("http://a", tmp_path / "app.mp4", fps=30, which=lambda _: "ffmpeg",
                           popen=_ffmpeg_popen(made), fetch=lambda b: PNG, fetch_raw=lambda b: next(sizes), env={})
    time.sleep(0.4)
    r.stop()
    (p,) = made
    assert p.cmd[p.cmd.index("-video_size") + 1] == "2x2"
    assert b"\0" * 36 not in p.stdin.getvalue()
    assert any(n.startswith("the window changed size to 3x3") for n in r.notes)


def test_without_ffmpeg_raw_frames_are_not_asked_for(tmp_path):
    r = cp.DesktopRecorder("http://a", tmp_path / "app.mp4", fps=20, which=lambda _: None, fetch=lambda b: PNG,
                           fetch_raw=lambda b: pytest.fail("raw frames asked for with no ffmpeg to take them"))
    time.sleep(0.2)
    assert r.stop() is False and len(list((tmp_path / "app.frames").glob("*.png"))) >= 2


def test_the_clip_rate_is_ciris_clip_fps_from_one_to_thirty_else_the_default_for_the_frames():
    assert cp.clip_fps({}, raw=True) == cp.DESKTOP_RAW_FPS and cp.clip_fps({}, raw=False) == cp.DESKTOP_FPS
    assert cp.clip_fps({"CIRIS_CLIP_FPS": "24"}, raw=False) == 24 == cp.clip_fps({"CIRIS_CLIP_FPS": " 24 "}, raw=True)
    for bad in ("0", "31", "fast", "-5", "12.5", ""):
        assert cp.clip_fps({"CIRIS_CLIP_FPS": bad}, raw=True) == cp.DESKTOP_RAW_FPS, bad


def test_the_host_s_record_part_asks_a_desktop_app_for_raw_frames(tmp_path, monkeypatch):
    seen = {}

    class Spy:
        def __init__(self, base, path, **kw):
            seen.update(kw, base=base)

    monkeypatch.setattr(cp, "DesktopRecorder", Spy)
    cp.record("app", SCREEN, str(tmp_path / "a.mp4"), platform="desktop", env={"CIRIS_CLIP_FPS": "15"})
    assert seen["fetch_raw"] is cp._fetch_raw and seen["env"] == {"CIRIS_CLIP_FPS": "15"}
    assert seen["base"] == "http://127.0.0.1:9091"


def test_the_engine_records_error_when_the_recorder_declines(tmp_path):
    clips = cap.Clips(tmp_path, {"app": SCREEN}, part=lambda d, s, p: cp.DesktopRecorder(
        "http://a", Path(p), fps=20, which=lambda _: None, fetch=lambda b: PNG), probe=None)
    clips.start(cap.Timeline())
    time.sleep(0.1)
    doc = clips.stop()
    assert doc["status"] == "error" and "declined" in doc["clips"][0]["why"]


def test_the_engine_records_the_clip_a_recorder_wrote(tmp_path):
    made = []
    clips = cap.Clips(tmp_path, {"app": SCREEN}, part=lambda d, s, p: cp.DesktopRecorder(
        "http://a", Path(p), fps=20, which=lambda _: "ffmpeg", popen=_ffmpeg_popen(made), fetch=lambda b: PNG),
        probe=None)
    clips.start(cap.Timeline())
    time.sleep(0.2)
    doc = clips.stop()
    assert doc["status"] == "pass", doc
    assert doc["clips"][0]["file"] == "app.mp4" and doc["clips"][0]["sha256"]


# ── the Android recorder ─────────────────────────────────────────────────────

class FakeAdbProc:
    def __init__(self, cmd, ends: bool):
        self.cmd, self.ends, self.returncode = cmd, ends, None

    def poll(self):
        return 0 if self.ends else None

    def wait(self, timeout=None):
        return 0

    def kill(self):
        pass


def _adb_sh(calls, pulled=True):
    def sh(cmd, **kw):
        calls.append(cmd)
        if "pull" in cmd and pulled:
            Path(cmd[-1]).write_bytes(b"seg:" + cmd[-2].encode())
        if cmd[0] == "ffmpeg":
            Path(cmd[-1]).write_bytes(b"joined")
        # the device reports screenrecord at once, so a recorder under test starts without waiting
        return done(cmd, stdout="4242\n" if "pidof" in cmd else b"", stderr="")
    return sh


def test_android_records_one_segment_stops_it_on_the_device_and_pulls_it(tmp_path, monkeypatch):
    monkeypatch.setattr(cp.time, "sleep", lambda s: None)
    calls, procs = [], []
    r = cp.AndroidRecorder(tmp_path / "app.mp4", adb=["adb"], sh=_adb_sh(calls),
                           popen=lambda cmd, **kw: procs.append(FakeAdbProc(cmd, False)) or procs[-1],
                           which=lambda _: None)
    assert r.stop() is True
    assert procs[0].cmd[:5] == ["adb", "shell", "screenrecord", "--time-limit", "180"]
    assert ["adb", "shell", "pkill", "-INT", "screenrecord"] in calls
    assert (tmp_path / "app.mp4").read_bytes().startswith(b"seg:")


def test_android_segments_past_the_three_minute_limit_are_joined_with_ffmpeg(tmp_path, monkeypatch):
    calls, procs = [], []
    r = cp.AndroidRecorder(tmp_path / "app.mp4", adb=["adb"], sh=_adb_sh(calls),
                           popen=lambda cmd, **kw: procs.append(FakeAdbProc(cmd, len(procs) < 1)) or procs[-1],
                           which=lambda _: "ffmpeg")
    time.sleep(1.3)  # the segment loop looks every second; the first segment has ended
    monkeypatch.setattr(cp.time, "sleep", lambda s: None)
    assert r.stop() is True
    assert len(r.segments) >= 2 and r.segments[1].endswith("002.mp4")
    concat = next(c for c in calls if c[0] == "ffmpeg")
    assert "concat" in concat and (tmp_path / "app.mp4").read_bytes() == b"joined"
    assert not list(tmp_path.glob("app.part*.mp4"))


def test_android_segments_are_joined_when_the_clip_s_path_is_relative_as_the_engine_gives_it(tmp_path, monkeypatch):
    """The engine names the clip relative to the leg's working directory (`capture/clips/b.mp4`). The join used to
    hand ffmpeg that relative list while also running it in the clip's own directory, so ffmpeg looked for
    capture/clips/capture/clips/b.concat.txt and the recorder declined (run 49221559712: the first Android clip
    longer than one segment). The fake ffmpeg here opens its input and writes its output the way a process does:
    against the working directory it was started in."""
    monkeypatch.chdir(tmp_path)
    calls, procs = [], []

    def sh(cmd, **kw):
        if cmd[0] != "ffmpeg":
            return _adb_sh(calls)(cmd, **kw)
        calls.append(cmd)
        cwd = Path(kw.get("cwd") or Path.cwd())
        lst, out = cwd / cmd[cmd.index("-i") + 1], cwd / cmd[-1]
        if not lst.is_file() or not out.parent.is_dir():
            return done(cmd, 254, stderr=f"Error opening input file {cmd[cmd.index('-i') + 1]}.")
        names = [ln.split("'")[1] for ln in lst.read_text(encoding="utf-8").splitlines()]
        out.write_bytes(b"".join((lst.parent / n).read_bytes() for n in names))   # entries: beside the list
        return done(cmd, stderr="")

    r = cp.AndroidRecorder(Path("capture/clips/b.mp4"), adb=["adb"], sh=sh,
                           popen=lambda cmd, **kw: procs.append(FakeAdbProc(cmd, len(procs) < 1)) or procs[-1],
                           which=lambda _: "ffmpeg")
    time.sleep(1.3)
    monkeypatch.setattr(cp.time, "sleep", lambda s: None)
    assert r.stop() is True, r.notes
    clip = tmp_path / "capture" / "clips" / "b.mp4"
    assert clip.read_bytes().startswith(b"seg:/sdcard/ciris-harness-clip-001.mp4seg:/sdcard/ciris-harness-clip-002")
    assert sorted(p.name for p in clip.parent.iterdir()) == ["b.mp4"], "the parts and the list are gone"
    assert not (tmp_path / "capture" / "clips" / "capture").exists()


def test_android_several_segments_without_ffmpeg_decline(tmp_path, monkeypatch):
    calls, procs = [], []
    r = cp.AndroidRecorder(tmp_path / "app.mp4", adb=["adb"], sh=_adb_sh(calls),
                           popen=lambda cmd, **kw: procs.append(FakeAdbProc(cmd, len(procs) < 1)) or procs[-1],
                           which=lambda _: None)
    time.sleep(1.3)
    monkeypatch.setattr(cp.time, "sleep", lambda s: None)
    assert r.stop() is False and not (tmp_path / "app.mp4").exists()
    assert "no ffmpeg" in r.notes[-1]


def test_android_with_nothing_pulled_returns_false(tmp_path, monkeypatch):
    monkeypatch.setattr(cp.time, "sleep", lambda s: None)
    r = cp.AndroidRecorder(tmp_path / "app.mp4", adb=["adb"], sh=_adb_sh([], pulled=False),
                           popen=lambda cmd, **kw: FakeAdbProc(cmd, False), which=lambda _: None)
    assert r.stop() is False


# ── the iOS recorder ─────────────────────────────────────────────────────────

class FakeSimctl:
    def __init__(self, cmd, write=True):
        self.cmd, self.write, self.signals = cmd, write, []

    def poll(self):
        return None

    def send_signal(self, s):
        self.signals.append(s)
        if self.write:
            Path(self.cmd[-1]).write_bytes(b"mov")

    def wait(self, timeout=None):
        return 0

    def kill(self):
        pass


def test_ios_records_with_simctl_and_stops_with_sigint(tmp_path):
    made = []
    r = cp.IOSRecorder(tmp_path / "app.mp4", udid="U-1", popen=lambda cmd, **kw: made.append(FakeSimctl(cmd)) or made[-1])
    assert r.stop() is True
    assert made[0].cmd[:5] == ["xcrun", "simctl", "io", "U-1", "recordVideo"] and made[0].signals == [cp.signal.SIGINT]


def test_an_ios_recorder_that_wrote_nothing_returns_false(tmp_path):
    r = cp.IOSRecorder(tmp_path / "app.mp4", udid="U-1", popen=lambda cmd, **kw: FakeSimctl(cmd, write=False))
    assert r.stop() is False


def test_record_refuses_a_platform_it_does_not_know():
    with pytest.raises(ValueError):
        cp.record("app", SCREEN, "/tmp/x.mp4", platform="wasm")


def test_find_tool_prefers_the_hooks_ffmpeg_and_ignores_one_that_is_not_there(tmp_path):
    exe = tmp_path / "ffmpeg-bin"
    exe.write_bytes(b"x")
    assert cp.find_tool("ffmpeg", env={"CIRIS_FFMPEG": str(exe)}, which=lambda _: "/usr/bin/ffmpeg") == str(exe)
    # a path that names no file falls back to PATH, and to None when PATH has none
    assert cp.find_tool("ffmpeg", env={"CIRIS_FFMPEG": str(tmp_path / "gone")}, which=lambda _: "/usr/bin/ffmpeg") \
        == "/usr/bin/ffmpeg"
    assert cp.find_tool("ffmpeg", env={}, which=lambda _: None) is None
    # only ffmpeg reads the variable
    assert cp.find_tool("ffprobe", env={"CIRIS_FFMPEG": str(exe)}, which=lambda _: None) is None


def test_android_waits_until_the_device_is_recording_before_the_first_step(tmp_path, monkeypatch):
    monkeypatch.setattr(cp.time, "sleep", lambda s: None)
    calls, answers = [], iter(["", "", "4242\n"])

    def sh(cmd, **kw):
        calls.append(cmd)
        return done(cmd, stdout=next(answers, "4242\n") if "pidof" in cmd else "", stderr="")

    r = cp.AndroidRecorder(tmp_path / "app.mp4", adb=["adb"], sh=sh, popen=lambda cmd, **kw: FakeAdbProc(cmd, ends=False))
    assert [c for c in calls if "pidof" in c] == [["adb", "shell", "pidof", "screenrecord"]] * 3 and r.notes == []
    r._stop.set()


def test_android_that_never_reports_screenrecord_says_the_clip_may_begin_late(tmp_path, monkeypatch):
    monkeypatch.setattr(cp.time, "sleep", lambda s: None)
    r = cp.AndroidRecorder(tmp_path / "app.mp4", adb=["adb"], sh=lambda cmd, **kw: done(cmd, stdout="", stderr=""),
                           popen=lambda cmd, **kw: FakeAdbProc(cmd, ends=False))
    assert any("may begin late" in n for n in r.notes)
    r._stop.set()


class _Stderr:
    def __init__(self, data: bytes):
        self.data = bytearray(data)

    def read(self, n=1):
        out, self.data = bytes(self.data[:n]), self.data[n:]
        return out


def test_ios_returns_once_simctl_says_it_is_recording(tmp_path):
    def popen(cmd, **kw):
        p = FakeSimctl(cmd)
        p.stderr = _Stderr(b"Recording to app.mp4 (screenID: 1, name: LCD)\nRecording started\n")
        return p
    r = cp.IOSRecorder(tmp_path / "app.mp4", udid="U-1", popen=popen, started_timeout_s=5)
    assert r.notes == [] and r.stop() is True


def test_ios_that_never_says_it_is_recording_is_filmed_anyway_and_says_so(tmp_path):
    def popen(cmd, **kw):
        p = FakeSimctl(cmd)
        p.stderr = _Stderr(b"")
        return p
    r = cp.IOSRecorder(tmp_path / "app.mp4", udid="U-1", popen=popen, started_timeout_s=0.05)
    assert any("may begin late" in n for n in r.notes) and r.stop() is True
