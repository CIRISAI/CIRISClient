"""CIRISClient's capture parts for the harness (ciris_harness.harness_ports): `still` and `record`. Not engine:
registered by host_adapters.py.

The engine owns WHEN (the moments of a run spec's `stills`, a clip from the first step to the last or the mesh
clock's limit), the manifests, the cut list and the 500 MB cap per clip. This module owns HOW, per platform:

    platform   still                                         record
    desktop    the app's own skia readback (GET /screenshot)  the same readback, polled at a fixed rate and piped
                                                             into `ffmpeg` as an H.264 mp4
    android    adb exec-out screencap -p                     adb shell screenrecord, in segments of at most 180 s
                                                             (its own limit), pulled and joined with ffmpeg
    ios        xcrun simctl io <udid> screenshot             xcrun simctl io <udid> recordVideo, stopped by SIGINT

Which platform a Screen is comes from HARNESS_PLATFORM, which the harness's platform job sets for the leg
(`linux`, `windows`, `macos` are desktop). Every external program is an argv, never a shell line.

WHAT THE HARNESS ACCEPTS AS A CLIP. One non-empty file at the path it names (`<device>.mp4`): capture.Clips checks
`path.is_file()` and its size, nothing else. So a desktop recorder on a runner with no `ffmpeg` cannot make a clip.
It still keeps what it took, as a numbered PNG sequence with a manifest (frames.json: rate, count, why) in
`<device>.frames/` beside the path, for a person to assemble; and its `stop()` returns False, so the clips row is an
`error` that says the recorder declined. A frame sequence is never passed off as a clip.

THE CAP. A recorder stops feeding its encoder once the clip reaches CLIP_SOFT_BYTES (95 % of the engine's
capture.CLIP_MAX_BYTES), so a long take ends a little short rather than being deleted whole by the engine; the
frames manifest or the recorder's `notes` say it was cut.

A recorder whose stop() produces no file returns False; one that raises is the engine's `error` with its words.
"""

from __future__ import annotations

import json
import os
import shutil
import signal
import subprocess
import threading
import time
import urllib.request
from pathlib import Path
from typing import Callable, Optional

#: The engine's cap per clip (ciris_harness.capture.CLIP_MAX_BYTES), restated so this module imports nothing of the
#: engine at load time; testing/test_capture_parts.py holds the two equal.
CLIP_MAX_BYTES = 500 * 1024 * 1024
CLIP_SOFT_BYTES = int(CLIP_MAX_BYTES * 0.95)
#: Frames a second the desktop recorder asks the app for. A full-window PNG costs the app about 65 ms a frame (the
#: readback, then the encode); 5 a second is what a runner's xvfb sustains without starving the app it films, and
#: plenty for a walkthrough.
DESKTOP_FPS = 5
#: The same, for an app that answers raw frames (`GET /screenshot?format=raw`: its BGRA pixels, no encode). A raw
#: frame costs the app about half a PNG one (30 ms against 66, measured on xvfb), so twice the rate asks the same of
#: it, and the clip's motion (a page sliding in, a list scrolling) stops stepping.
DESKTOP_RAW_FPS = 10
#: A person filming asks for another rate here, 1 to 30 (marketing footage: 15 or more); unset, the two above.
CLIP_FPS_ENV = "CIRIS_CLIP_FPS"
#: screenrecord's own ceiling per invocation (Android refuses --time-limit above 180).
SCREENRECORD_LIMIT_S = 180
DESKTOP = ("linux", "windows", "macos", "desktop")


def find_tool(name: str, env: Optional[dict] = None, which: Callable = shutil.which) -> Optional[str]:
    """Where `ffmpeg` is on this runner. CIRIS_FFMPEG first: the setup hook (.github/actions/harness-platform)
    installs testing/gate/ffmpeg-requirements.txt on a filming leg and exports the binary's path there, because a
    hosted runner has no ffmpeg on PATH. Then PATH, for a developer's machine. A CIRIS_FFMPEG that names no file is
    ignored and said nowhere: the recorder's own note ("no ffmpeg on this runner") covers it."""
    if name == "ffmpeg":
        given = ((os.environ if env is None else env).get("CIRIS_FFMPEG") or "").strip()
        if given and Path(given).is_file():
            return given
    return which(name)


def platform_of(env: Optional[dict] = None) -> str:
    """The leg's platform: `desktop`, `android` or `ios`. HARNESS_PLATFORM, else desktop (a local run)."""
    p = ((os.environ if env is None else env).get("HARNESS_PLATFORM") or "desktop").strip().lower()
    return "desktop" if p in DESKTOP else p


def _adb() -> list[str]:
    from testing.gate import bringup  # noqa: PLC0415
    return bringup._adb()


def _udid(env: Optional[dict] = None) -> str:
    return (os.environ if env is None else env).get("CIRIS_IOS_UDID") or "booted"


def _base(screen) -> str:
    return str(getattr(screen, "base_url", "") or "http://127.0.0.1:9091").rstrip("/")


def _fetch_png(base_url: str, timeout: float = 30.0) -> bytes:
    """One frame of the app's own readback: GET /screenshot answers the PNG bytes (desktop TestAutomationServer)."""
    with urllib.request.urlopen(f"{base_url}/screenshot", timeout=timeout) as r:  # noqa: S310 — loopback, test mode
        return r.read()


def _fetch_raw(base_url: str, timeout: float = 30.0) -> Optional[tuple[bytes, int, int]]:
    """One raw frame: GET /screenshot?format=raw answers the window's BGRA pixels with their size in X-Frame-Width and
    X-Frame-Height. None from an app that answers no raw frames (one built before them answers an empty body and no
    size), so the recorder takes PNGs from it instead."""
    with urllib.request.urlopen(f"{base_url}/screenshot?format=raw", timeout=timeout) as r:  # noqa: S310 — loopback
        w, h = r.headers.get("X-Frame-Width"), r.headers.get("X-Frame-Height")
        data = r.read()
    if not (w and h and w.isdigit() and h.isdigit()):
        return None
    w_i, h_i = int(w), int(h)
    if w_i <= 0 or h_i <= 0 or len(data) != w_i * h_i * 4:
        return None
    return data, w_i, h_i


def clip_fps(env: Optional[dict] = None, *, raw: bool) -> int:
    """The rate a desktop clip is taken at: CIRIS_CLIP_FPS where it names 1 to 30, else the default for the frames the
    app answers (DESKTOP_RAW_FPS for raw, DESKTOP_FPS for PNG)."""
    given = ((os.environ if env is None else env).get(CLIP_FPS_ENV) or "").strip()
    if given.isdigit() and 1 <= int(given) <= 30:
        return int(given)
    return DESKTOP_RAW_FPS if raw else DESKTOP_FPS


# ─── stills ──────────────────────────────────────────────────────────────────

def still(device: str, screen, path: str, *, platform: Optional[str] = None, sh: Optional[Callable] = None,
          fetch: Optional[Callable] = None, env: Optional[dict] = None) -> bool:
    """The host's `still` part: a PNG of `screen` at `path`. True once a non-empty file is there."""
    sh, fetch = sh or subprocess.run, fetch or _fetch_png
    p = Path(path)
    p.parent.mkdir(parents=True, exist_ok=True)
    plat = platform or platform_of(env)
    if plat == "desktop":
        data = fetch(_base(screen))
        if not data:
            return False
        p.write_bytes(data)
    elif plat == "android":
        out = sh(_adb() + ["exec-out", "screencap", "-p"], capture_output=True, timeout=60)
        if out.returncode != 0 or not out.stdout:
            return False
        p.write_bytes(out.stdout)
    elif plat == "ios":
        # ABSOLUTE: simctl does not resolve a relative path against its cwd (platforms.IOSPlatform.capture).
        out = sh(["xcrun", "simctl", "io", _udid(env), "screenshot", str(p.resolve())], capture_output=True,
                 text=True, timeout=60)
        if out.returncode != 0:
            return False
    else:
        raise ValueError(f"no still for platform {plat!r}")
    return p.is_file() and p.stat().st_size > 0


# ─── recorders ───────────────────────────────────────────────────────────────

class DesktopRecorder:
    """Frames of the app's own readback at a fixed rate. With `ffmpeg`: piped in and encoded to the clip, as raw BGRA
    frames where the app answers them (`fetch_raw`) and as PNGs (image2pipe) where it does not. Without: a numbered PNG
    sequence and frames.json in `<stem>.frames/`, and stop() is False (see above).

    A frame that takes longer than one tick is repeated for the ticks it covered, so the clip's clock is the wall
    clock and not the readback's speed. A raw frame of another size than the first (the window resized) is not
    written: the frames before it are repeated, because a raw stream has one size."""

    def __init__(self, base_url: str, path: Path, *, fps: Optional[int] = None, which: Callable = find_tool,
                 popen: Callable = subprocess.Popen, fetch: Callable = _fetch_png,
                 fetch_raw: Optional[Callable] = None, env: Optional[dict] = None,
                 clock: Callable = time.monotonic, sleep: Callable = time.sleep, soft_bytes: int = CLIP_SOFT_BYTES):
        self.base, self.path = base_url, Path(path)
        self.fetch, self.clock, self.sleep, self.soft = fetch, clock, sleep, soft_bytes
        self.notes: list[str] = []
        self.frames = 0
        self.bytes_in = 0
        self.cut = False
        self.ffmpeg = which("ffmpeg")
        self.popen = popen
        self.frames_dir = self.path.with_suffix(".frames")
        self.proc = None
        # Raw frames only into ffmpeg: without it, frames are kept as PNGs, which a raw frame is not.
        self.fetch_raw = fetch_raw if self.ffmpeg else None
        self.mode = None if self.fetch_raw is not None else "png"
        self.size: Optional[tuple[int, int]] = None
        self._fps_given, self._env = fps, env
        self.fps = int(fps) if fps else clip_fps(env, raw=False)
        self._stop = threading.Event()
        if self.ffmpeg:
            self.path.parent.mkdir(parents=True, exist_ok=True)
            if self.mode == "png":
                self._start_ffmpeg(["-f", "image2pipe"])
        else:
            self.frames_dir.mkdir(parents=True, exist_ok=True)
            self.notes.append("no ffmpeg on this runner: frames kept as a PNG sequence, no clip written")
        self._thread = threading.Thread(target=self._loop, name="ciris-desktop-recorder", daemon=True)
        self._thread.start()

    def _start_ffmpeg(self, source: list) -> None:
        # pad to even sides: libx264 with yuv420p refuses an odd width or height, and a window can be either.
        self.proc = self.popen([self.ffmpeg, "-hide_banner", "-loglevel", "error", "-y", *source,
                                "-framerate", str(self.fps), "-i", "-", "-vf", "pad=ceil(iw/2)*2:ceil(ih/2)*2",
                                "-c:v", "libx264", "-pix_fmt", "yuv420p", "-preset", "veryfast", "-movflags",
                                "+faststart", str(self.path)], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL,
                               stderr=subprocess.PIPE)

    def _choose(self, raw: bool, size: Optional[tuple[int, int]] = None) -> None:
        """The first frame decides: raw frames into a rawvideo stream of their size, else PNGs from here on."""
        self.mode = "raw" if raw else "png"
        if not self._fps_given:
            self.fps = clip_fps(self._env, raw=raw)
        if raw:
            self.size = size
            self._start_ffmpeg(["-f", "rawvideo", "-pix_fmt", "bgra", "-video_size", f"{size[0]}x{size[1]}"])
        else:
            self.notes.append("the app answers no raw frames: PNG frames")
            self._start_ffmpeg(["-f", "image2pipe"])

    def _read(self) -> bytes:
        """This tick's frame, or b"" for none (repeated over by the next one)."""
        if self.mode != "png" and self.fetch_raw is not None:
            got = self.fetch_raw(self.base)
            if got is None:
                if self.mode is None:
                    self._choose(raw=False)
                    return self.fetch(self.base)
                return b""
            data, w, h = got
            if self.mode is None:
                self._choose(raw=True, size=(w, h))
            if (w, h) != self.size:
                if not any(n.startswith("the window changed size") for n in self.notes):
                    self.notes.append(f"the window changed size to {w}x{h} from {self.size[0]}x{self.size[1]}: "
                                      "frames of the new size are not in the clip")
                return b""
            return data
        return self.fetch(self.base)

    def _emit(self, frame: bytes, times: int) -> bool:
        for _ in range(times):
            if self.bytes_in + len(frame) > self.soft and self.proc is None:
                self.cut = True
                return False
            if self.proc is not None:
                if self.path.is_file() and self.path.stat().st_size >= self.soft:
                    self.cut = True
                    return False
                try:
                    self.proc.stdin.write(frame)
                except (BrokenPipeError, OSError, ValueError) as e:
                    self.notes.append(f"ffmpeg stopped taking frames: {type(e).__name__}")
                    return False
            else:
                (self.frames_dir / f"{self.frames + 1:06d}.png").write_bytes(frame)
            self.frames += 1
            self.bytes_in += len(frame)
        return True

    def _loop(self) -> None:
        t0 = self.clock()
        due = 0
        failures = 0
        while not self._stop.is_set():
            try:
                frame = self._read()
                failures = 0
            except Exception as e:  # noqa: BLE001 — a missed frame is repeated by the next one, not fatal
                failures += 1
                if failures == 1:
                    self.notes.append(f"a frame was not read: {type(e).__name__}: {e}")
                frame = b""
            # The rate is known once the first frame chose raw or PNG; the clock starts with it.
            tick = 1.0 / self.fps
            if frame:
                now_ticks = int((self.clock() - t0) / tick) + 1
                times = max(1, now_ticks - due)
                if not self._emit(frame, times):
                    break
                due += times
            nxt = t0 + due * tick
            self._stop.wait(max(0.0, nxt - self.clock()))

    def stop(self) -> bool:
        self._stop.set()
        self._thread.join(timeout=30)
        if self.cut:
            self.notes.append(f"cut at {self.soft} bytes, under the engine's {CLIP_MAX_BYTES}-byte cap")
        if self.ffmpeg is None:
            (self.frames_dir / "frames.json").write_text(json.dumps({
                "fps": self.fps, "frames": self.frames, "clip": None, "cut": self.cut, "notes": self.notes,
                "why": "the harness accepts one video file at the clip's path; with no ffmpeg on the runner this "
                       "recorder declines (stop() is False) and leaves the frames here to be assembled"},
                indent=1) + "\n", encoding="utf-8")
            return False
        if self.proc is None:
            self.notes.append("no frame was read, so no clip was started")
            return False
        try:
            self.proc.stdin.close()
        except OSError:
            pass
        try:
            self.proc.wait(timeout=120)
        except subprocess.TimeoutExpired:
            self.proc.kill()
            self.notes.append("ffmpeg did not finish within 120 s")
            return False
        if self.proc.returncode != 0:
            err = self.proc.stderr.read().decode("utf-8", "replace")[-300:] if self.proc.stderr else ""
            self.notes.append(f"ffmpeg exit {self.proc.returncode}: {err}")
            return False
        return self.frames > 0 and self.path.is_file() and self.path.stat().st_size > 0


class AndroidRecorder:
    """`adb shell screenrecord` in segments: screenrecord stops by itself at 180 s, so a thread starts the next one
    until stop(). stop() interrupts the running segment on the device (SIGINT to screenrecord, which finishes the
    mp4), pulls every segment, and joins them with ffmpeg's concat demuxer (stream copy). One segment needs no
    ffmpeg; several without ffmpeg are pulled beside the path and the recorder declines."""

    REMOTE = "/sdcard/ciris-harness-clip-{n:03d}.mp4"

    def __init__(self, path: Path, *, adb: Optional[list] = None, popen: Callable = subprocess.Popen,
                 sh: Callable = subprocess.run, which: Callable = find_tool, limit_s: int = SCREENRECORD_LIMIT_S):
        self.path, self.adb, self.popen, self.sh, self.which = Path(path), adb or _adb(), popen, sh, which
        self.limit = int(limit_s)
        self.segments: list[str] = []
        self.notes: list[str] = []
        self.proc = None
        self._stop = threading.Event()
        self._lock = threading.Lock()
        self._next()
        self._await_started()
        self._thread = threading.Thread(target=self._loop, name="ciris-android-recorder", daemon=True)
        self._thread.start()

    def _next(self) -> None:
        remote = self.REMOTE.format(n=len(self.segments) + 1)
        self.segments.append(remote)
        self.proc = self.popen(self.adb + ["shell", "screenrecord", "--time-limit", str(self.limit), remote],
                               stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)

    def _await_started(self, polls: int = 40, every_s: float = 0.25, settle_s: float = 0.5) -> None:
        """Return once the DEVICE is recording. Popen returns when adb has started, and screenrecord opens its
        encoder a second or more after that; the engine starts the first step as soon as this constructor
        returns, and a first run by card is over in about five seconds (run 49129619161: the Android clip began on
        the second screen). `pidof` answers once the process is up; the settle covers its encoder opening. A device
        that never reports it is noted and filmed anyway: a late clip is better than none."""
        for _ in range(polls):
            r = self.sh(self.adb + ["shell", "pidof", "screenrecord"], capture_output=True, text=True, timeout=30)
            if (getattr(r, "stdout", "") or "").strip():
                time.sleep(settle_s)
                return
            time.sleep(every_s)
        self.notes.append(f"screenrecord was not seen running within {polls * every_s:.0f} s: the clip may begin late")

    def _loop(self) -> None:
        while not self._stop.is_set():
            with self._lock:
                if self._stop.is_set():
                    return
                if self.proc.poll() is not None:
                    self._next()
            self._stop.wait(1.0)

    def stop(self) -> bool:
        self._stop.set()
        self._thread.join(timeout=10)
        with self._lock:
            # adb's local client dying does not stop screenrecord on the device; SIGINT there ends the segment
            # with its moov atom written. Only our own screenrecord runs on the leg's emulator.
            self.sh(self.adb + ["shell", "pkill", "-INT", "screenrecord"], capture_output=True, timeout=30)
            try:
                self.proc.wait(timeout=30)
            except subprocess.TimeoutExpired:
                self.proc.kill()
        time.sleep(1)  # the device closes the file after the signal; a pull at once can read it short
        self.path.parent.mkdir(parents=True, exist_ok=True)
        local = []
        for i, remote in enumerate(self.segments, 1):
            dest = self.path.with_name(f"{self.path.stem}.part{i:03d}.mp4")
            r = self.sh(self.adb + ["pull", remote, str(dest)], capture_output=True, text=True, timeout=300)
            self.sh(self.adb + ["shell", "rm", "-f", remote], capture_output=True, timeout=30)
            if r.returncode == 0 and dest.is_file() and dest.stat().st_size > 0:
                local.append(dest)
            else:
                self.notes.append(f"segment {i} not pulled: {(r.stderr or '')[-200:]}")
        if not local:
            return False
        if len(local) == 1:
            local[0].replace(self.path)
        else:
            ffmpeg = self.which("ffmpeg")
            if not ffmpeg:
                self.notes.append(f"{len(local)} segments and no ffmpeg to join them: kept beside the clip's path")
                return False
            lst = self.path.with_suffix(".concat.txt")
            lst.write_text("".join(f"file '{p.name}'\n" for p in local), encoding="utf-8")
            # ABSOLUTE PATHS, AND NO cwd. The engine names the clip relative to the leg's working directory
            # (capture/clips/b.mp4). This call used to pass that relative list and output AND run ffmpeg in the
            # clip's own directory, so ffmpeg looked for capture/clips/capture/clips/b.concat.txt: "Error opening
            # input file capture/clips/b.concat.txt" (run 49221559712, the first Android clip longer than one
            # 180 s segment; the scene itself had passed). The list's `file` lines are bare names, which the
            # concat demuxer reads against the list's own directory, so no working directory is needed.
            r = self.sh([ffmpeg, "-hide_banner", "-loglevel", "error", "-y", "-f", "concat", "-safe", "0", "-i",
                         str(lst.resolve()), "-c", "copy", str(self.path.resolve())], capture_output=True, text=True,
                        timeout=600)
            if r.returncode != 0:
                self.notes.append(f"ffmpeg concat exit {r.returncode}: {(r.stderr or '')[-200:]}")
                return False
            for p in [*local, lst]:
                p.unlink(missing_ok=True)
        return _capped(self.path, self.notes)


class IOSRecorder:
    """`xcrun simctl io <udid> recordVideo`, stopped by SIGINT (simctl's own documented stop, which finalises the
    file). No segment limit on the simulator."""

    STARTED = b"Recording started"

    def __init__(self, path: Path, *, udid: Optional[str] = None, popen: Callable = subprocess.Popen,
                 started_timeout_s: float = 60.0):
        self.path = Path(path)
        self.path.parent.mkdir(parents=True, exist_ok=True)
        self.notes: list[str] = []
        self.proc = popen(["xcrun", "simctl", "io", udid or _udid(), "recordVideo", "--codec", "h264", "--force",
                           str(self.path.resolve())], stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
        self._await_started(started_timeout_s)

    def _await_started(self, timeout_s: float) -> None:
        """Return once simctl says "Recording started" (stderr). It says so 0.3 s after launch on a desktop and
        much later on a hosted runner, and it writes a frame only when the display changes: run 49129619161's iOS
        clip was ONE frame, because the recording began after the first run had finished and the screen then stood
        still. A reader thread, so a simctl that says nothing cannot hold the leg: after the timeout the leg is
        filmed anyway and the note says the clip may begin late."""
        err = getattr(self.proc, "stderr", None)
        if err is None or not hasattr(err, "read"):
            return
        seen = threading.Event()

        def read() -> None:
            buf = b""
            while not seen.is_set():
                c = err.read(1)
                if not c:
                    return
                buf = (buf + c)[-64:]
                if self.STARTED in buf:
                    seen.set()

        threading.Thread(target=read, name="ciris-ios-recorder-started", daemon=True).start()
        if not seen.wait(timeout_s):
            self.notes.append(f"simctl did not say it was recording within {timeout_s:.0f} s: the clip may begin late")

    def stop(self) -> bool:
        if self.proc.poll() is None:
            self.proc.send_signal(signal.SIGINT)
            try:
                self.proc.wait(timeout=60)
            except subprocess.TimeoutExpired:
                self.proc.kill()
                self.notes.append("recordVideo did not finish within 60 s of SIGINT")
                return False
        return _capped(self.path, self.notes)


def _capped(path: Path, notes: list) -> bool:
    """True when the clip is there and non-empty. Over the engine's cap it is left for the engine to refuse (it
    deletes it and says so), with a note here: a device recorder cannot be cut mid-file the way frames can."""
    if not path.is_file() or path.stat().st_size == 0:
        return False
    if path.stat().st_size > CLIP_MAX_BYTES:
        notes.append(f"{path.stat().st_size} bytes, over the {CLIP_MAX_BYTES}-byte cap")
    return True


def record(device: str, screen, path: str, *, platform: Optional[str] = None, env: Optional[dict] = None, **kw):
    """The host's `record` part: start recording `screen`'s app to `path`; the returned object's stop() is True
    once the clip is written there."""
    plat = platform or platform_of(env)
    if plat == "desktop":
        kw.setdefault("fetch_raw", _fetch_raw)
        kw.setdefault("env", env)
        return DesktopRecorder(_base(screen), Path(path), **kw)
    if plat == "android":
        return AndroidRecorder(Path(path), **kw)
    if plat == "ios":
        return IOSRecorder(Path(path), udid=_udid(env), **kw)
    raise ValueError(f"no recorder for platform {plat!r}")
