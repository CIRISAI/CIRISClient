"""CIRISClient's platform adapter: the harness's PlatformHost (ciris_harness.platform_leg), built on this repo's
bring-up plans (bringup.py) and smoke walk (run_platform.py). Not engine: registered by host_adapters.py.

The engine owns the order (boot, install, node, launch, health, entry, then teardown whatever happened), each step's
limit, the mesh clock and the record. This module owns what only this repo knows: which artifact is the candidate
(candidate_artifacts), the APK's package and activity, the iOS bundle id, the test-mode switch per platform, where
the node binary comes from, which screens count as arrived, and what a red leg should leave behind to read.

    boot      desktop: nothing to boot (Linux: the display wrapper must exist). Android: bringup.android_emulator_plan.
              iOS: the simulator the setup hook booted (CIRIS_IOS_UDID), `bootstatus -b`.
    install   the candidate artifact, verified to be this tree's; the run's ciris-server binary downloaded into the
              leg's work directory (also the two-node peer's binary on iOS). Android: test mode armed, the run kind
              declared, the APK installed (bringup.android_plan up to `install`). iOS: uninstall, install.
    node      the run's node, started as the retired .github/actions/ciris-node started it (--home in the leg's work directory,
              --bootstrap none, CIRIS_DEVICE_CLASS=laptop, the identity TTL the engine derived), its ports free first,
              /health on :4243, and node_guard's mesh check. A leg that is one place of a run across runners (a scene
              or a dial whose other devices are on other runners) starts it as a shipped install does instead, with
              no `--bootstrap`: see `node_args`. iOS: the app embeds its own node (the agent's pin), so none is
              started here; the TTL crosses into the app at launch instead.
    launch    desktop: the jar with CIRIS_TEST_MODE (under xvfb-run on Linux). Android: the claim PIN handed over,
              the node reversed, the automation port forwarded, `am start` until there is a pid. iOS: terminate,
              camera and microphone granted, `simctl launch` with SIMCTL_CHILD_* test mode, run kind and TTL.
    health    the automation server answers (TestAutomationServer.wait_for_server).
    entry     run_platform.walk: the UI composed, an entry screen reached, /state sane for a bare node, nothing
              undrivable, no ghosts, a screenshot. Any of them red fails the step, with each one's line.
    ai        a with-AI leg only (`model: <provider>:<id>` or `mock:<name>`), after entry. iOS: the app embeds the
              agent; launch added CIRIS_MOCK_LLM=true on the mock model, and this waits for the agent's API on
              :8080 and hands it over as `leg.agent_url`. Other legs have no `ai` part (unimplemented by name).
    teardown  bringup's teardown plans, the background app stopped, the node stopped, the two-node peer down, and
              the logs a red leg is read from copied into the evidence (node.log, the app's log, logcat, iOS os_log,
              kotlin_crash.log and the simulator's crash reports). Safe to call twice and on a leg that never started.

What the suites see (`leg.vars`): `node_binary` (the two-node fixture's peer binary), `client_platform`, and
`capture_dir` (where a capturing leg's stills are, so the flows' screenshots are filed beside them).
"""

from __future__ import annotations

import json
import os
import shutil
import signal
import subprocess
import sys
import time
import urllib.request
from pathlib import Path
from typing import Callable, Optional

from testing.gate import bringup

ROOT = Path(__file__).resolve().parents[2]
NODE_PORT = bringup.NODE_API_PORT
EDGE_PORT = NODE_PORT - 1
ANDROID_PACKAGE = "ai.ciris.mobile.debug"
IOS_BUNDLE = "ai.ciris.mobile"
#: What the setup hook (.github/actions/harness-platform) exports for the iOS leg.
IOS_APP_ENV, IOS_UDID_ENV, IOS_EMBEDDED_ENV = "CIRIS_IOS_APP", "CIRIS_IOS_UDID", "CIRIS_IOS_EMBEDDED"
#: The release asset per platform, `ciris-server-<tag>-<triple>.tar.gz` (what the retired five-platform-live-qa.yml downloaded).
NODE_TRIPLE = {"linux": "x86_64-unknown-linux-gnu", "android": "x86_64-unknown-linux-gnu",
               "windows": "x86_64-pc-windows-msvc", "macos": "aarch64-apple-darwin", "ios": "aarch64-apple-darwin"}
#: The platform names run_flows / run_platform / platforms.build_platform take.
CLIENT_PLATFORM = {"linux": "desktop", "windows": "desktop", "macos": "desktop", "android": "android", "ios": "ios"}


#: Where the iOS app's embedded agent serves its API (Main.ios.kt `apiBaseUrl`), on the shared loopback.
IOS_AGENT_PORT = 8080


def mock_llm_env(leg) -> dict:
    """What the app's process is launched with on a with-AI leg against the mock model (`model: mock:<name>`, the
    engine's `leg.model["provider"] == "mock"`): CIRIS_MOCK_LLM=true, which the agent's runtime reads at bootstrap
    and then answers with its mock LLM whatever provider and key the wizard wrote. {} on any other leg."""
    return {"CIRIS_MOCK_LLM": "true"} if (getattr(leg, "model", None) or {}).get("provider") == "mock" else {}


def capture_dir(env: Optional[dict] = None) -> str:
    """The leg's capture directory, for the flows suite (`{capture_dir}`): where the engine's first run files the
    run spec's stills (`stills/manifest.json`), so the flows' screenshots can be filed beside them (flow_stills.py).
    The engine does not hand a suite its `--capture-dir`; the reusable workflow passes `--capture-dir capture` from
    the workspace, which is this process's working directory. HARNESS_CAPTURE_DIR, when set, wins."""
    given = ((os.environ if env is None else env).get("HARNESS_CAPTURE_DIR") or "").strip()
    return given or str(Path.cwd() / "capture")


class LegFailed(RuntimeError):
    """A step did not do what it says; the message is the record's."""


def _server_tag(env: Optional[dict] = None) -> str:
    raw = (os.environ if env is None else env).get("HARNESS_COMPONENTS", "")
    try:
        tag = ((json.loads(raw or "{}").get("server") or {}).get("version") or "")
    except ValueError:
        tag = ""
    if not tag:
        raise LegFailed("no server version: $HARNESS_COMPONENTS names none (the workflow's resolve job decides it, "
                        "once, for every leg)")
    return tag


def across_runners(env: Optional[dict] = None) -> dict:
    """This leg's place in a run across runners, or {}: `cross` of the leg's matrix entry, which the reusable
    workflow puts in HARNESS_LEG (resolve writes it for a scene whose beats drive two devices and for a dial with
    no topology: {run, coordinator, devices, device, role, mailbox}). The engine hands a leg's host no reach
    (resolve: "each platform leg's node is started by the host's bring-up"), so the host reads it here, as the
    setup hook reads the leg's `capture` from the same variable."""
    try:
        cross = json.loads((os.environ if env is None else env).get("HARNESS_LEG") or "{}").get("cross")
    except (ValueError, AttributeError):
        return {}
    return cross if isinstance(cross, dict) else {}


def node_args(binary, home, env: Optional[dict] = None) -> list:
    """How this leg's node is started.

    ALONE ON ITS RUNNER: `--bootstrap none`. The node dials no one, so a leg that needs no other device puts no
    identity on the real network (CIRISEdge#1117).

    ONE PLACE OF A RUN ACROSS RUNNERS: as a shipped install starts, with no `--bootstrap`, so its dial set is the
    canonical seats (ciris_harness.card_reach, `canonical`). The other devices are on other runners, a hosted
    runner takes no inbound connection, and the canonical is the only place two of them can meet. With
    `--bootstrap none` the phone's add-device request would have nowhere to go. The node still carries the identity
    TTL the engine derived (`leg.node_env`), so it leaves the network by itself."""
    args = [str(binary), "--home", str(home)]
    return args if across_runners(env) else args + ["--bootstrap", "none"]


class ClientPlatform:
    """One leg of this repo's app. The engine calls the steps in its order on one instance; the job's always()
    teardown calls `teardown` again on a fresh one, so nothing teardown needs lives only in memory."""

    def __init__(self, platform: str, run_plan: Callable = bringup.run, sh: Callable = subprocess.run):
        if platform not in CLIENT_PLATFORM:
            raise LegFailed(f"CIRISClient has no {platform!r} leg")
        self.platform, self.client_platform = platform, CLIENT_PLATFORM[platform]
        self.run_plan, self.sh = run_plan, sh
        self.artifact: Optional[Path] = None
        self.node_binary: Optional[Path] = None
        self.node_proc: Optional[subprocess.Popen] = None

    # ── helpers ─────────────────────────────────────────────────────────────

    def _plan(self, plan: bringup.Plan, timeout: float, steps: Optional[list] = None) -> str:
        if steps is not None:
            plan = bringup.Plan(plan.platform, steps, plan.test_url)
        try:
            self.run_plan(plan, timeout=timeout)
        except bringup.CannotRun as e:
            raise LegFailed(str(e)) from None
        return " -> ".join(s.name for s in plan.steps)

    def _udid(self) -> str:
        return os.environ.get(IOS_UDID_ENV) or "booted"

    def _android_plan(self, claim_pin: Optional[str] = None) -> bringup.Plan:
        return bringup.android_plan(self.artifact or Path("app.apk"), ANDROID_PACKAGE, claim_pin=claim_pin,
                                    variants=bringup.ux_variants())

    def _ios_plan(self) -> bringup.Plan:
        return bringup.ios_simulator_plan(self.artifact or Path("iosApp.app"), IOS_BUNDLE, udid=self._udid(),
                                          variants=bringup.ux_variants())

    # ── boot ────────────────────────────────────────────────────────────────

    def boot(self, leg, timeout_s: float) -> str:
        if self.client_platform == "desktop":
            if self.platform == "linux" and not shutil.which("xvfb-run"):
                raise LegFailed("xvfb-run is not installed; Compose Desktop needs a display and a runner has none "
                                "(the setup hook installs xvfb)")
            return "no device: the desktop app runs on the runner itself"
        if self.platform == "android":
            return self._plan(bringup.android_emulator_plan(), timeout_s)
        return self._plan(bringup.ios_boot_plan(self._udid()), timeout_s)

    # ── install ─────────────────────────────────────────────────────────────

    def _artifact(self) -> Path:
        if self.platform == "ios":
            app = os.environ.get(IOS_APP_ENV, "")
            if not app or not Path(app).is_dir():
                raise LegFailed(f"no simulator app: ${IOS_APP_ENV} is {app!r} (the setup hook builds it with "
                                ".github/actions/ios-sim-app and exports the path)")
            return Path(app)
        from testing.gate import candidate_artifacts  # noqa: PLC0415
        return candidate_artifacts.local("android_apk" if self.platform == "android" else "desktop")

    def _download_node(self, leg, timeout_s: float) -> Path:
        # A binary the harness already installed (a `build:` of the consumer, or a local --server-bin) wins.
        given = os.environ.get("HARNESS_SERVER_BIN", "").strip()
        if given and Path(given).is_file():
            return Path(given)
        tag = _server_tag()
        into = Path(leg.work) / "node"
        exe = into / ("ciris-server.exe" if self.platform == "windows" else "ciris-server")
        if exe.is_file():
            return exe
        into.mkdir(parents=True, exist_ok=True)
        name = f"ciris-server-{tag}-{NODE_TRIPLE[self.platform]}.tar.gz"
        r = self.sh(["gh", "release", "download", tag, "-R", "CIRISAI/CIRISServer", "-p", name, "-D", str(into),
                     "--clobber"], capture_output=True, text=True, timeout=timeout_s)
        if r.returncode != 0 and "no assets match" in (r.stderr or ""):
            # A CANDIDATE PRERELEASE CARRIES WHEELS, NOT TARBALLS (candidate-0.6.9-c1: one manylinux wheel), so the
            # first run against it failed at install. Install the release's wheel for this platform into a venv.
            return self._node_from_wheel(tag, into, timeout_s)
        if r.returncode != 0:
            raise LegFailed(f"gh release download {tag} {name}: exit {r.returncode}: {(r.stderr or '')[-400:]}")
        r = self.sh(["tar", "xzf", str(into / name), "-C", str(into)], capture_output=True, text=True,
                    timeout=timeout_s)
        if r.returncode != 0 or not exe.is_file():
            raise LegFailed(f"{name} did not unpack to {exe.name}: {(r.stderr or '')[-400:]}")
        if os.name == "posix":
            exe.chmod(0o755)
        return exe

    #: The wheel platform tag per leg, for a release that ships wheels only.
    WHEEL_PLATFORM = {"linux": "manylinux*_x86_64", "android": "manylinux*_x86_64", "macos": "macosx_*_arm64",
                      "ios": "macosx_*_arm64", "windows": "win_amd64"}

    def _node_from_wheel(self, tag: str, into: Path, timeout_s: float) -> Path:
        pattern = f"ciris_server-*-{self.WHEEL_PLATFORM[self.platform]}.whl"
        r = self.sh(["gh", "release", "download", tag, "-R", "CIRISAI/CIRISServer", "-p", pattern, "-D", str(into),
                     "--clobber"], capture_output=True, text=True, timeout=timeout_s)
        wheels = sorted(into.glob("ciris_server-*.whl"))
        if r.returncode != 0 or len(wheels) != 1:
            raise LegFailed(f"{tag} has no tarball and no single wheel for {self.platform} ({pattern}): "
                            f"exit {r.returncode}, found {[w.name for w in wheels]}: {(r.stderr or '')[-300:]}")
        venv = into / "venv"
        for cmd in ([sys.executable, "-m", "venv", str(venv)],
                    [str(venv / ("Scripts" if os.name == "nt" else "bin") / "python"), "-m", "pip", "install",
                     "--quiet", str(wheels[0])]):
            r = self.sh(cmd, capture_output=True, text=True, timeout=timeout_s)
            if r.returncode != 0:
                raise LegFailed(f"installing {wheels[0].name}: {' '.join(cmd[:3])}: {(r.stderr or r.stdout or '')[-400:]}")
        exe = venv / ("Scripts" if os.name == "nt" else "bin") / ("ciris-server.exe" if os.name == "nt" else "ciris-server")
        if not exe.is_file():
            raise LegFailed(f"{wheels[0].name} installed no ciris-server console script at {exe}")
        return exe

    def install(self, leg, timeout_s: float) -> str:
        self.artifact = self._artifact()
        self.node_binary = self._download_node(leg, timeout_s)
        leg.vars.update({"node_binary": str(self.node_binary), "client_platform": self.client_platform,
                         "capture_dir": capture_dir()})
        leg.info.update({"artifact": str(self.artifact), "server": _server_tag(),
                         "node_binary": str(self.node_binary)})
        done = f"{self.artifact.name}; ciris-server {_server_tag()} staged"
        if self.platform == "android":
            plan = self._android_plan()
            upto = plan.index_of("install") + 1
            return done + "; " + self._plan(plan, timeout_s, plan.steps[:upto])
        if self.platform == "ios":
            plan = self._ios_plan()
            steps = [s for s in plan.steps if s.name in ("uninstall", "install")]
            return done + "; " + self._plan(plan, timeout_s, steps)
        return done

    # ── node ────────────────────────────────────────────────────────────────

    def node(self, leg, timeout_s: float) -> str:
        leg.node_url = f"http://127.0.0.1:{NODE_PORT}"
        if self.platform == "ios":
            embedded = os.environ.get(IOS_EMBEDDED_ENV, "")
            leg.info["embedded_node_version"] = embedded
            return (f"the app embeds its own node ({embedded or 'the agent pin'}), started at launch with the "
                    "identity TTL; the run's server is the two-node peer's binary only")
        from testing.gate import node_guard  # noqa: PLC0415
        busy = node_guard.wait_ports_free("127.0.0.1", [EDGE_PORT, NODE_PORT], timeout=min(60.0, timeout_s / 3))
        if busy:
            raise LegFailed(f"ports {busy} are still held: a node started now would run without a mesh")
        home = Path(leg.work) / "node-home"
        home.mkdir(parents=True, exist_ok=True)
        log = Path(leg.evidence) / "node.log"
        log.parent.mkdir(parents=True, exist_ok=True)
        env = {**os.environ, "CIRIS_DEVICE_CLASS": os.environ.get("CIRIS_DEVICE_CLASS") or "laptop", **leg.node_env}
        kw: dict = {"start_new_session": True} if os.name == "posix" else {}
        with log.open("wb") as fh:
            self.node_proc = subprocess.Popen(node_args(self.node_binary, home), stdout=fh,
                                              stderr=subprocess.STDOUT, env=env, **kw)
        if os.name == "posix":
            from ciris_harness import teardown as engine_teardown  # noqa: PLC0415
            engine_teardown.register_process(Path(leg.work).parent, os.getpgid(self.node_proc.pid))
        (Path(leg.work) / "node.pid").write_text(str(self.node_proc.pid), encoding="utf-8")
        url = f"{leg.node_url}/health"
        deadline = time.monotonic() + timeout_s - 5
        while time.monotonic() < deadline:
            if self.node_proc.poll() is not None:
                raise LegFailed(f"ciris-server exited ({self.node_proc.returncode}) before it served: "
                                + log.read_text(encoding="utf-8", errors="replace")[-800:])
            health = node_guard.read_health(url, timeout=3)
            if health is not None:
                why = node_guard.mesh_verdict(health, log.read_text(encoding="utf-8", errors="replace"))
                if why:
                    raise LegFailed(f"the node serves without a mesh, so the run would be invalid: {why}")
                cross = across_runners()
                leg.info["node_reach"] = "canonical" if cross else "none"
                how = (f"started as shipped, dialling the canonical: device {cross.get('device')} of a run across "
                       "runners" if cross else "--bootstrap none")
                return f"ciris-server {_server_tag()} serving at {url} ({how}; TTL {leg.node_env})"
            time.sleep(2)
        raise LegFailed(f"the node never served at {url} within {timeout_s:.0f}s")

    # ── launch ──────────────────────────────────────────────────────────────

    def launch(self, leg, timeout_s: float) -> str:
        if self.client_platform == "desktop":
            plan = bringup.desktop_plan(self.artifact or Path("app.jar"), display_wrapped=self.platform == "linux")
            # Test mode, and where the app's own log goes: the step's env is layered over the job's.
            plan.steps[0] = bringup.Step(plan.steps[0].name, plan.steps[0].cmd, background=True,
                                         env={"CIRIS_TEST_MODE": "true", **leg.node_env,
                                              **bringup.ux_variants()})
            done = self._plan(plan, timeout_s)
        elif self.platform == "android":
            pin = bringup.node_claim_pin(leg.node_url)
            plan = self._android_plan(claim_pin=pin)
            done = self._plan(plan, timeout_s, plan.steps[plan.index_of("install") + 1:])
        else:
            # The iOS app embeds the agent's runtime, so its wizard has the agent step: the card's mode is `agent`
            # (run 48631978685). A caller's own value wins.
            os.environ.setdefault("CIRIS_CARD_MODE", "agent")
            os.environ.setdefault("HARNESS_CARD_MODE", "agent")  # what CIRISHarness >= 0.1.6 reads
            plan = self._ios_plan()
            steps = []
            child = {**leg.node_env, **mock_llm_env(leg)}
            for s in plan.steps[plan.index_of("install") + 1:]:
                if s.name == "launch":
                    s = bringup.Step(s.name, s.cmd, s.optional,
                                     {**s.env, **{f"SIMCTL_CHILD_{k}": v for k, v in child.items()}})
                steps.append(s)
            done = self._plan(plan, timeout_s, steps)
        leg.test_url = plan.test_url
        return done

    # ── the with-AI path (ciris_harness.platform_leg, "THE WITH-AI FIRST RUN" and "THE MOCK MODEL") ──────────

    @property
    def ai(self):
        """The `ai` part, on the iOS leg only. The engine asks `callable(getattr(host, "ai", None))` before bring-up;
        an AttributeError here makes every other leg `unimplemented` by name, never a quiet node run.

        Android is not here yet: its app's Python reads no variable from outside the app (no `am start` extra
        reaches os.environ), so nothing outside the APK can ask its agent for the mock model."""
        if self.platform != "ios":
            raise AttributeError(f"CIRISClient's {self.platform} leg has no `ai` part")
        return self._ai_ios

    def _ai_ios(self, leg, timeout_s: float) -> str:
        """The iOS app EMBEDS the agent (ContentView starts its Python runtime before Compose shows), so nothing is
        installed: the mock model was asked for at launch (`CIRIS_MOCK_LLM=true` in the app's environment,
        `mock_llm_env`; the agent's bootstrap_helpers.check_mock_llm loads `mock_llm` on it), and the agent's API is
        on the loopback the simulator shares with this machine, where Main.ios.kt points the client
        (`apiBaseUrl = 127.0.0.1:8080`). This part waits for that API to answer and hands it to the first run as
        `--agent-url`, so the destination's `host: agent` reads are checked."""
        url = f"http://127.0.0.1:{IOS_AGENT_PORT}"
        deadline = time.monotonic() + max(5.0, timeout_s - 5)
        last = ""
        while time.monotonic() < deadline:
            try:
                with urllib.request.urlopen(f"{url}/v1/setup/status", timeout=5) as r:
                    if r.status == 200:
                        leg.agent_url = url
                        mock = bool(mock_llm_env(leg))
                        leg.info["agent"] = {"url": url, "embedded": True, "mock_llm": mock}
                        return (f"the app's embedded agent answers at {url}"
                                + ("; launched with CIRIS_MOCK_LLM=true (the mock model)" if mock else ""))
            except (OSError, ValueError) as e:
                last = f"{type(e).__name__}: {e}"
            time.sleep(2)
        raise LegFailed(f"the app's embedded agent never answered at {url}/v1/setup/status ({last or 'no answer'})")

    # ── health and entry ────────────────────────────────────────────────────

    def health(self, leg, timeout_s: float) -> str:
        from testing.driver import DriverError, TestAutomationServer  # noqa: PLC0415
        try:
            TestAutomationServer(base_url=leg.test_url).wait_for_server(timeout=timeout_s)
        except DriverError as e:
            raise LegFailed(str(e)) from None
        return f"the automation server answers at {leg.test_url}"

    def entry(self, leg, timeout_s: float) -> str:
        from types import SimpleNamespace  # noqa: PLC0415
        from testing.driver import TestAutomationServer  # noqa: PLC0415
        from testing.gate import run_platform  # noqa: PLC0415
        from testing.gate.platforms import build_platform  # noqa: PLC0415
        rep = run_platform.Report(platform=self.platform)
        drv = TestAutomationServer(base_url=leg.test_url)
        shots = Path(leg.evidence) / "shots"
        shots.mkdir(parents=True, exist_ok=True)
        platform = build_platform(SimpleNamespace(platform=self.client_platform, ios_udid=self._udid()))
        run_platform.walk(drv, rep, shots, platform, args_timeout=max(10.0, timeout_s / 2))
        lines = [f"{'OK' if s.ok else 'FAIL'} {s.name}: {s.detail}" for s in rep.steps]
        leg.info["walk"] = lines
        if not all(s.ok for s in rep.steps):
            raise LegFailed("; ".join(x for x in lines if x.startswith("FAIL")))
        landed = next((s.detail for s in rep.steps if s.name == "entry-screen"), "")
        variants = self._variants(drv, leg)
        return f"entry {landed}; walk: " + ", ".join(s.name for s in rep.steps) + variants

    def _variants(self, drv, leg) -> str:
        """THE A/B ARM, AS THE APP SAYS IT. The app reports the UX variants it read on /state (`variants`: every
        known one, "control" when absent). Each CIRIS_VARIANT_* this leg was given must be what the app reports;
        an arm B whose app never received its variant would compare the control with itself and call it a
        result. Recorded in the leg record either way (`info.variants`)."""
        want = bringup.ux_variants()
        try:
            got = drv.state().get("variants")
        except Exception as e:  # noqa: BLE001
            got, why = None, f"{type(e).__name__}: {e}"
        else:
            why = "" if isinstance(got, dict) else "the app's /state has no `variants` (a build before UxVariants)"
        leg.info["variants"] = {"given": want, "reported": got}
        if not want:
            return ""
        if not isinstance(got, dict):
            raise LegFailed(f"this leg was given {want} and the app reports no variants: {why}")
        wrong = {k: {"given": v, "reported": got.get(k)} for k, v in want.items() if got.get(k) != v}
        if wrong:
            raise LegFailed(f"the app did not take the variant(s) it was given: {wrong}")
        return "; variants " + " ".join(f"{k}={v}" for k, v in want.items())

    # ── teardown ────────────────────────────────────────────────────────────

    def _collect(self, leg) -> list:
        ev = Path(leg.evidence)
        ev.mkdir(parents=True, exist_ok=True)
        got = []
        for p in Path.cwd().glob("*-app.log"):
            shutil.copy2(p, ev / p.name)
            got.append(p.name)
        if self.platform == "android":
            adb = bringup._adb()
            with (ev / "logcat.txt").open("wb") as fh:
                self.sh(adb + ["logcat", "-d"], stdout=fh, stderr=subprocess.STDOUT, timeout=60)
            got.append("logcat.txt")
        if self.platform == "ios":
            udid = self._udid()
            logs = ev / "ios-logs"
            logs.mkdir(exist_ok=True)
            # os_log is the only place a Swift/Kotlin line lands (run 35359571538 reached "Engine Failed to Start"
            # and the artifact said nothing of why).
            with (logs / "oslog.txt").open("wb") as fh:
                self.sh(["xcrun", "simctl", "spawn", udid, "log", "show", "--last", "30m", "--style", "syslog",
                         "--predicate", 'process == "iosApp" OR subsystem CONTAINS "ai.ciris.mobile"'],
                        stdout=fh, stderr=subprocess.STDOUT, timeout=120)
            box = self.sh(["xcrun", "simctl", "get_app_container", udid, IOS_BUNDLE, "data"], capture_output=True,
                          text=True, timeout=30)
            data = Path((box.stdout or "").strip()) if box.returncode == 0 and (box.stdout or "").strip() else None
            if data is not None and (data / "Documents").is_dir():
                # The embedded interpreter's own failure report, the engine's logs, and #50's crash record.
                for p in [*(data / "Documents").glob("*.log"), *(data / "Documents" / "ciris").rglob("*.log*")]:
                    if p.is_file():
                        shutil.copy2(p, logs / p.name)
            # A native crash leaves no kotlin_crash.log (release run 39830942607, a SIGSEGV 155 ms after the
            # contact code rendered); the simulator's own report names the frame.
            reports = logs / "diagnostic-reports"
            reports.mkdir(exist_ok=True)
            for p in (Path.home() / "Library" / "Logs" / "DiagnosticReports").glob("iosApp*"):
                shutil.copy2(p, reports / p.name)
            got.append("ios-logs/")
        return got

    def teardown(self, leg, timeout_s: float) -> str:
        """Everything, each part on its own: one that fails must not hide the others or the failure before it."""
        notes = []

        def part(name, fn):
            try:
                r = fn()
                notes.append(f"{name}: {r}" if r else name)
            except Exception as e:  # noqa: BLE001
                notes.append(f"{name}: {type(e).__name__}: {e}")

        part("collect", lambda: ", ".join(self._collect(leg)) or "nothing")
        part("app", bringup.terminate_background)
        if self.platform == "android":
            part("device", lambda: self.run_plan(bringup.android_teardown(ANDROID_PACKAGE), timeout=60,
                                                 check=False) and "reset")
            part("emulator", lambda: self.sh(bringup._adb() + ["emu", "kill"], capture_output=True,
                                             timeout=60).returncode)
        if self.platform == "ios":
            part("simulator", lambda: self.run_plan(bringup.ios_teardown(IOS_BUNDLE, udid=self._udid()), timeout=60,
                                                    check=False) and "terminated")
        part("node", lambda: self._stop_node(leg))
        part("two-node peer", lambda: _peer_down(Path(leg.work) / "two-node"))
        return "; ".join(notes)

    def _stop_node(self, leg) -> str:
        pidfile = Path(leg.work) / "node.pid"
        proc = self.node_proc
        if proc is None and not pidfile.is_file():
            return "none started"
        pid = proc.pid if proc is not None else int(pidfile.read_text(encoding="utf-8").strip())
        try:
            if os.name == "posix":
                os.killpg(os.getpgid(pid), signal.SIGTERM)
            elif proc is not None:
                proc.terminate()
            else:
                subprocess.run(["taskkill", "/PID", str(pid), "/T", "/F"], capture_output=True, timeout=30)
        except (ProcessLookupError, PermissionError):
            pass
        if proc is not None:
            try:
                proc.wait(timeout=30)
            except subprocess.TimeoutExpired:
                proc.kill()
        pidfile.unlink(missing_ok=True)
        return f"pid {pid} stopped"


def _peer_down(work: Path) -> str:
    """The two-node fixture's peer (run_flows' `fixture: two_node`), by its pidfile: the flow runner's `finally`
    does not survive a SIGKILL, so the leg's teardown asks again."""
    from testing.gate import two_node  # noqa: PLC0415
    return two_node.down(work)


def factory(platform: str) -> ClientPlatform:
    """What host_adapters registers as the `platform` part."""
    return ClientPlatform(platform)


if __name__ == "__main__":  # pragma: no cover - a reader's convenience
    print(__doc__)
    sys.exit(0)
