"""Film a scene on this machine's desktop: a run spec whose device takes a journey, on nodes and apps made for the run.

    python3 -m testing.gate.film_local marketing_call --node-binary <ciris-server> --jar <the desktop jar>
    CIRIS_CLIP_FPS=15 python3 -m testing.gate.film_local marketing_photos --node-binary ... --jar ... --out <dir>

It makes what a platform leg makes, for a person at a desk: a node with a key id of its own that dials nobody
(`--bootstrap none`), the desktop app on it, the first run that makes the app owned (`owned_by`, not filmed), then the
journey, filmed. The seed adds the other person's node, and their app where the scene has one (two_apps.py).

WHAT IT LEAVES in --out: `capture/clips/app.mp4`, `capture/other_side/<name>.mp4` where the other person is filmed,
`capture/cuts.json`, a contact sheet beside each clip (`<clip>.sheet.png`, a frame a second), the two run records and
the logs. The nodes' homes and the apps' homes are deleted.

WHAT IT NEEDS: testing/requirements.txt and testing/gate/ffmpeg-requirements.txt installed, Java 17, a ciris-server and
the desktop jar (both are in the wheels: `pip install ciris-server ciris-client==<version>`; the jar is under
ciris_client/_artifacts/). Nothing is built, and no camera, microphone or screen of this machine is opened.

ONE RUN AT A TIME ON THIS MACHINE: it takes /tmp/ciris-local-app.lock, waiting for whoever holds it.
"""

from __future__ import annotations

import argparse
import datetime as _dt
import json
import os
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from typing import Optional, Sequence

ROOT = Path(__file__).resolve().parents[2]
APP_LOCK = Path("/tmp" if os.name == "posix" else tempfile.gettempdir()) / "ciris-local-app.lock"
OWNER = ("qaadmin", "QaAdmin!2345")
MIN_FREE_GB = 2.0


class FilmFailed(RuntimeError):
    """The scene was not filmed; the message says at which step."""


def journey_of(spec_name: str) -> tuple[Path, str, str]:
    """(the spec's path, its one device, the destination that device is taken to)."""
    from ciris_harness import run_spec  # noqa: PLC0415
    path = Path(spec_name)
    if not path.is_file():
        path = ROOT / "testing" / "gate" / "harness_runs" / f"{spec_name}.yaml"
    spec = run_spec.load(path)
    devices = spec.get("devices") or {}
    if len(devices) != 1:
        raise FilmFailed(f"{path.name} names {sorted(devices)}: a journey drives one device")
    device, body = next(iter(devices.items()))
    return path, device, str(body["destination"])


def lock(path: Path = APP_LOCK):
    """The machine's one-pair-of-test-apps lock, held until the process ends (a no-op where there is no fcntl)."""
    fh = path.open("a", encoding="utf-8")
    try:
        import fcntl  # noqa: PLC0415
        fcntl.flock(fh, fcntl.LOCK_EX)
    except ImportError:
        pass
    return fh


def sheet(clip: Path, ffmpeg: str) -> Optional[Path]:
    """A contact sheet of the clip, a frame a second, beside it."""
    out = clip.with_suffix(".sheet.png")
    r = subprocess.run([ffmpeg, "-v", "error", "-y", "-i", str(clip), "-vf", "fps=1,scale=480:-2,tile=5x12",
                        "-frames:v", "1", str(out)], capture_output=True, text=True)
    return out if r.returncode == 0 and out.is_file() else None


def film(spec_name: str, binary: Path, jar: Path, out: Path, *, keep: bool = False) -> int:
    from testing.gate import marketing_media, two_apps  # noqa: PLC0415
    from testing.gate import two_node as tn  # noqa: PLC0415
    from testing.gate.call_matrix import free_port_pair  # noqa: PLC0415
    spec, device, journey = journey_of(spec_name)
    if not Path(jar).is_file():
        raise FilmFailed(f"no desktop jar at {jar}")
    out = Path(out).resolve()
    out.mkdir(parents=True, exist_ok=True)
    free = shutil.disk_usage(out).free / 1e9
    if free < MIN_FREE_GB:
        raise FilmFailed(f"{free:.1f} GB free at {out}, and a run needs {MIN_FREE_GB:.0f}")
    ffmpeg = marketing_media.ffmpeg_exe()
    env = {**os.environ, "CIRIS_FFMPEG": ffmpeg, "HARNESS_FFMPEG": ffmpeg,
           "HARNESS_PLATFORM": {"darwin": "macos", "win32": "windows"}.get(sys.platform, "linux"),
           "PYTHONPATH": str(ROOT)}
    work = Path(tempfile.mkdtemp(prefix="ciris-film-"))
    held = lock()
    node = tn.PeerNode(tn.PeerSpec(binary=tn.resolve_binary(Path(binary)), home=work / "node" / "home",
                                   key_id=tn.unique_key_id("ciris-film"), port=free_port_pair()), work / "node")
    app = two_apps.DesktopApp(jar, node.spec.read_url, work / "app")

    def engine(what: str, *args: str) -> None:
        cmd = [sys.executable, "-m", "ciris_harness", "run", *args, "--mode", "node", "--test-url", app.test_url,
               "--node-url", node.spec.read_url, "--record", str(out / f"{what}.json")]
        print(f"film: {what} ...", flush=True)
        t0 = time.monotonic()
        with (out / f"{what}.txt").open("w", encoding="utf-8") as fh:
            r = subprocess.run(cmd, cwd=str(ROOT), env=env, stdout=fh, stderr=subprocess.STDOUT, text=True)
        if r.returncode:
            tail = (out / f"{what}.txt").read_text(encoding="utf-8")[-900:]
            raise FilmFailed(f"{what} exited {r.returncode} after {time.monotonic() - t0:.0f} s: {tail}")
        print(f"film: {what} passed in {time.monotonic() - t0:.0f} s", flush=True)

    try:
        node.start()
        print(f"film: node {node.spec.key_id} on {node.spec.listen_addr}, dialling nobody", flush=True)
        app.up()
        # A Mac's app offers Sign in with Apple on the You step, so the person presses the local sign-in themselves.
        offered = ["--answers", "signin_read.offered=true,signin=local"] if sys.platform == "darwin" else []
        engine("first-run", "new_id", *offered, "--username", OWNER[0], "--password", OWNER[1])
        values = work / "leg-values.json"
        values.write_text(json.dumps({"node_url": node.spec.read_url, "test_url": app.test_url,
                                      "work": str(work), "node_binary": str(node.spec.binary), "app_jar": str(jar),
                                      "capture_dir": str(out / "capture"), "node_reach": "none",
                                      "username": OWNER[0], "password": OWNER[1]}), encoding="utf-8")
        engine("journey", journey, "--spec", str(spec), "--device", device, "--capture", "marketing", "--capture-dir",
               str(out / "capture"), "--leg-values", str(values), "--window", "wide",
               "--username", OWNER[0], "--password", OWNER[1])
    finally:
        app.down()
        node.stop(keep_home=keep)
        for log in (work / "node" / "peer.log", app.log, work / "two-node" / "peer.log", work / "two-node" / "app" / "app.log"):
            if log.is_file():
                shutil.copyfile(log, out / f"{log.parent.parent.name}-{log.parent.name}-{log.name}".replace(work.name + "-", "leg-"))
        if keep:
            print(f"film: the homes are kept under {work}")
        else:
            shutil.rmtree(work, ignore_errors=True)
        for clip in sorted((out / "capture").glob("*/*.mp4")):
            print(f"film: {clip} (sheet: {sheet(clip, ffmpeg)})")
        held.close()
    return 0


def main(argv: Optional[Sequence[str]] = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("spec", help="a run spec of testing/gate/harness_runs, by name, or a path")
    ap.add_argument("--node-binary", type=Path, required=True)
    ap.add_argument("--jar", type=Path, required=True)
    ap.add_argument("--out", type=Path, help="default: a dated directory under the temporary one")
    ap.add_argument("--keep", action="store_true", help="keep the homes for a look")
    args = ap.parse_args(argv)
    out = args.out or Path(tempfile.gettempdir()) / "ciris-film" / f"{Path(args.spec).stem}-{_dt.datetime.now():%Y%m%dT%H%M%S}"
    from testing.gate import marketing_media, two_node  # noqa: PLC0415
    try:
        return film(args.spec, args.node_binary, args.jar, out, keep=args.keep)
    except (FilmFailed, two_node.FixtureUnavailable, marketing_media.MediaError, RuntimeError) as e:
        print(f"FAIL {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
