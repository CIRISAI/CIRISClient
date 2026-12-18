"""Getting the client running and reachable, per platform (CIRISClient#31).

This is the half of the five-platform gate that could NOT be vendored.
CIRISAgent's `web_ui/__main__.py` brings up *their* app shells built around this
client; ours are `client/androidApp`, `client/iosApp` and `client/desktopApp` —
the real apps. So `testing/gate/platforms.py` keeps their capture code and
raises on `bring_up`, and the bring-up lives here.

WHY A PLAN INSTEAD OF A PILE OF subprocess CALLS

Every step here needs a device, an emulator or a simulator, so a conventional
implementation is untestable until CI has hardware — which means the first time
anyone learns the adb sequence is wrong is on a runner, from a timeout, with no
useful message. That is the position their gate was in for four runs: "the app
was alive for its whole 120s budget and never answered /health", and every
channel that could have said why was broken.

So each platform builds an explicit, inspectable PLAN — a list of steps with a
name and a command — and running it is a separate, trivial function. The plan is
pure data, so the ORDER and the CONTENT are unit-testable on any machine, which
is where the real bugs live: forwarding a port before the emulator is up,
launching before test mode is armed, or reversing the node port not at all.

THE ORDERING INVARIANTS, AND WHY EACH ONE COST SOMEBODY SOMETHING

  1. TEST MODE IS ARMED BEFORE THE APP STARTS. On Android the switch is a
     sentinel file read once at startup (`/data/local/tmp/ciris_test_mode`), so
     touching it after `am start` produces an app with no automation server and
     a /health that never answers. That is indistinguishable from a crash.
     The file is honoured by a DEBUGGABLE app only (CIRISClient#473): this gate
     installs `assembleDebug`, and a release APK ignores it and says so in
     logcat ("Test mode NOT enabled: this build is not debuggable").

  2. THE NODE IS REACHABLE BEFORE THE APP STARTS. The client probes its backend
     during startup. `adb reverse` after launch means the first probe fails and
     the app renders an error state the run then drives blindly.

  3. THE APP IS INSTALLED BEFORE ANYTHING IS FORWARDED. A forward to a package
     that is not there succeeds at the adb layer and fails at the socket, which
     is the confusion CIRISAgent#... their `test_device_failure_attribution`
     exists for: adb accepts on the HOST socket before it tries the device, so a
     dead device port and a live server with a dead handler look identical.
"""

from __future__ import annotations

import json
import os
import re
import shutil
import subprocess
import time
import urllib.request
from dataclasses import dataclass, field
from pathlib import Path

#: The automation port the client binds INSIDE the device/emulator. Fixed at
#: 9091 by TestAutomationServer on every platform; only the HOST-side port of a
#: forward is ours to choose.
CLIENT_TEST_PORT = 9091

#: The node's API port, and the port `adb reverse` maps back to the host so the
#: emulator's `localhost:4243` is the node running on the runner.
#:
#: 4243, NOT 8080. This gate downloads a released `ciris-server` — a bare NODE,
#: no brain — and a bare node binds :4242 (transport) and :4243 (read API) and
#: never binds 8080. That was confirmed empirically as well as from the client's
#: own constants: in the 2026-09-08 nightly the ONLY occurrence of 8080 anywhere
#: in the Windows node log was the gate's own curl.
#:
#:      AGENT_ENDPOINT     = :8080 /v1/system/health
#:      NODE_ONLY_ENDPOINT = :4243 /health
#:      (client/shared/.../platform/BackendEndpoint.kt)
#:
#: Reversing 8080 forwarded the emulator to a host port with nothing on it.
#:
#: SUFFICIENT ON ITS OWN. An earlier note here said the client would still look
#: for :8080 until the gate seeded `CIRIS_RUN_WITHOUT_AI` into each platform's
#: home. That was wrong, and the reason has since changed once more
#: (CIRISClient#54): with an absent .env the endpoint resolves to AGENT and
#: `syncBackendFrom` now moves the client to :8080 ONLY IF a brain answers
#: there. The gate runs a bare node and nothing on :8080, so the probe fails
#: and the app stays on its `:4243` default — the same outcome, now for a
#: reason that also serves a real with-AI install. Confirmed by the gate
#: itself — every desktop leg reports clientMode=NODE at :4243.
NODE_API_PORT = 4243

#: Where an agent serves its API (`ciris-agent --adapter api --port 8080`), the brain beside the node it folds in.
#:
#: ONLY A WITH-AI LEG HAS ONE. There the runner's ciris-agent replaces the bare node (platform_host.py): one process,
#: its brain on :8080 and its own ciris-server on :4242/:4243, so the node port above is still the node's. An
#: Android leg then reverses this port as well (`reverse_agent`), so the emulator's `localhost:8080` is the runner's
#: agent, as its `localhost:4243` is the agent's node. Everything said above about 8080 on a node leg still holds:
#: no node leg reverses it.
AGENT_API_PORT = 8080

#: Android's test-mode switch. A file, not an env var: `am start` cannot set the
#: environment of the process it launches, so the sentinel is the only handle a
#: harness has. Read once at startup — see invariant 1.
ANDROID_TEST_SENTINEL = "/data/local/tmp/ciris_test_mode"

#: The trace run kind every harness run declares (CIRISClient#182). Only a run
#: outside a harness is `production`; mirrors CIRISAgent's
#: tools/qa_runner/run_kind.py so a trace says the same thing whichever runner
#: drove it. Android reads it as a system property (`am start` cannot set an
#: environment, as above); CirisVerify.setup hands it to the embedded Python.
RUN_KIND_ENV_VAR = "CIRIS_TRACE_RUN_KIND"
ANDROID_RUN_KIND_PROP = "debug.ciris.trace_run_kind"


def forwarded_run_kind() -> str:
    """The kind to label this run's traces: an inherited declaration wins (a
    harness that drives this one said what it is), except `production`, which a
    harness run never is."""
    inherited = os.environ.get(RUN_KIND_ENV_VAR, "").strip().lower()
    return inherited if inherited and inherited != "production" else "qa"


#: Where the Android app reads the node's one-time claim PIN: `CIRIS_HOME` is
#: `filesDir/ciris` (CirisVerify.setup) and PythonRuntime.android's
#: readLocalClaimPin() reads `File(CIRIS_HOME, "claim_pin")`. `/data/data/<pkg>`
#: is the app's own data directory, writable through `run-as` on a debug build.
ANDROID_CLAIM_PIN = "files/ciris/claim_pin"

#: What a claim PIN looks like (`FCZX-WTDT`), loosely: it is written into a
#: device shell command, so anything else is refused rather than quoted.
_PIN_SHAPE = re.compile(r"[A-Za-z0-9-]{4,32}")

#: A UX VARIANT (the harness's A/B arm B: `ab_variant: CIRIS_VARIANT_<NAME>=<value>`). `platform declare` exports
#: each pair into the leg's job environment; the app reads them in test mode into `UxVariants` (commonMain), absent
#: meaning "control". Desktop inherits the environment; Android takes them as `am start --es` extras and iOS as
#: SIMCTL_CHILD_* variables, because neither app sees the runner's environment. The same shape as the harness's
#: ab.VARIANT_RE, so a value is safe in the on-device shell line of `await-process` without quoting.
VARIANT_PREFIX = "CIRIS_VARIANT_"
_VARIANT_NAME = re.compile(r"CIRIS_VARIANT_[A-Z][A-Z0-9_]{0,47}")
_VARIANT_VALUE = re.compile(r"[A-Za-z0-9._:/@+,-]{0,128}")
VARIANT_MAX = 16


def ux_variants(env: dict | None = None) -> dict[str, str]:
    """The CIRIS_VARIANT_* pairs of this leg's environment, checked; {} on arm A or any run without A/B. A pair
    the harness would never emit is refused by name rather than handed to a device shell."""
    src = os.environ if env is None else env
    out = {k: v for k, v in sorted(src.items()) if k.startswith(VARIANT_PREFIX)}
    for k, v in out.items():
        if not _VARIANT_NAME.fullmatch(k) or not _VARIANT_VALUE.fullmatch(v):
            raise CannotRun(f"refusing the variant {k}={v!r}: not CIRIS_VARIANT_<NAME>=<value> as the harness emits it")
    if len(out) > VARIANT_MAX:
        raise CannotRun(f"{len(out)} variants; the harness emits at most {VARIANT_MAX}")
    return out


def _variant_extras(variants: dict | None) -> list[str]:
    return [x for k, v in (variants or {}).items() for x in ("--es", k, v)]


def _android_pin_path(package: str) -> str:
    return f"/data/data/{package}/{ANDROID_CLAIM_PIN}"


class CannotRun(RuntimeError):
    """This platform is not available here.

    Raised, never swallowed. A platform that cannot run must SKIP LOUDLY — the
    gate's own rule, and the reason is that a silent skip and a pass are the
    same colour on a dashboard.
    """


@dataclass(frozen=True)
class Step:
    """One command, named for the failure message it will produce."""

    name: str
    cmd: list[str]
    #: Failing this step is not fatal — teardown of something that may not exist.
    optional: bool = False
    #: Extra environment for THIS command, layered over the process's own.
    #: `simctl launch` forwards `SIMCTL_CHILD_*` into the app; nothing else
    #: reaches a simulator process, so the iOS launch step carries test mode
    #: this way. Read by [run].
    env: dict[str, str] = field(default_factory=dict)
    #: THE COMMAND IS THE APP, NOT A COMMAND ABOUT THE APP.
    #:
    #: Every other step here asks something to do a thing and exits: `adb
    #: install`, `am start -W`, `simctl launch`. The desktop app is different —
    #: `java -jar <app>.jar` IS the running client, and waiting for it to exit
    #: waits until somebody closes the window.
    #:
    #: So the desktop leg could never pass. It timed out at 300s with exit 124
    #: on every platform that has one, and the plan's own docstring called
    #: itself "kept as a plan for symmetry", which is what a stub that was never
    #: run looks like from the outside.
    #:
    #: A background step is SPAWNED and its liveness is proven afterwards by
    #: `wait_for_server` — which run_platform already calls, and which is the
    #: honest test anyway: a launch that returned 0 proves nothing about whether
    #: the app came up.
    background: bool = False


@dataclass
class Plan:
    """An ordered, inspectable bring-up. Pure data: assertable without hardware."""

    platform: str
    steps: list[Step] = field(default_factory=list)
    #: Host-side URL the driver should talk to once the plan has run.
    test_url: str = ""

    def names(self) -> list[str]:
        return [s.name for s in self.steps]

    def index_of(self, name: str) -> int:
        return self.names().index(name)


def _adb(serial: str | None = None) -> list[str]:
    """adb, resolved from the SDK before PATH.

    Not `shutil.which` first: on a GitHub runner adb lives under
    `$ANDROID_SDK_ROOT/platform-tools` and is not on PATH. Their gate lost every
    Android screenshot to exactly this, silently, on a run that otherwise passed.
    """
    for var in ("ANDROID_SDK_ROOT", "ANDROID_HOME"):
        root = os.environ.get(var)
        if root and (Path(root) / "platform-tools" / "adb").exists():
            base = [str(Path(root) / "platform-tools" / "adb")]
            break
    else:
        base = [shutil.which("adb") or "adb"]
    return base + (["-s", serial] if serial else [])


#: The launch component's CLASS. Not derived from the package: the debug APK's
#: package is `ai.ciris.mobile.debug` (applicationIdSuffix) but its activity is
#: declared `.MainActivity` relative to the NAMESPACE, `ai.ciris.mobile`. So
#: `am start -n ai.ciris.mobile.debug/.MainActivity` names
#: `ai.ciris.mobile.debug.MainActivity`, a class that does not exist — and
#: `am start` prints "Error: Activity class ... does not exist" and EXITS 0.
#: Every Android leg of this gate failed at await-process on exactly that, and
#: the failure read as "the app never started" (it never could). CIRISAgent's
#: driver has it right: ANDROID_ACTIVITY = "ai.ciris.mobile.MainActivity".
ANDROID_ACTIVITY = "ai.ciris.mobile.MainActivity"


def android_plan(apk: Path, package: str, serial: str | None = None,
                 host_port: int = 19091, activity: str = ANDROID_ACTIVITY,
                 claim_pin: str | None = None, variants: dict | None = None,
                 reverse_agent: bool = False) -> Plan:
    """Emulator on this runner, node on the host, client reaching back to it.

    The node runs on the HOST and the app reaches it through `adb reverse`, so
    the emulator's `localhost:4243` IS the runner's node. That keeps the client
    in the REMOTE-node shape described by FSD/ONE_CLIENT_N_NODES.md and means no
    Android-specific node binary is needed — which is just as well, since
    CIRISServer publishes none.

    THE PIN DOES NOT CROSS `adb reverse`. A first-run node writes its one-time
    claim PIN to `<its home>/claim_pin` on the HOST; the app looks for it in
    ITS home, inside the emulator. Desktop and iOS share the host's filesystem
    and read the file the node declares; Android cannot, and in run
    36746575125 it drove the whole wizard and then gave up with "claim PIN not
    captured after wait" — the node never saw a claim. So with `claim_pin`
    (from [node_claim_pin]) the plan writes it where the app reads it, after
    install (the data directory exists) and before launch (setup reads it on
    the final step, but a PIN that arrives late is a race nobody needs). The
    harness is the operator at the node's console here, as two_node.py is for
    the peer; the PIN still never crosses HTTP.

    WITH AN AGENT (`reverse_agent`, a with-AI leg): the runner's ciris-agent is the node, and its brain's :8080 is
    reversed too, before launch for the same reason as the node's (invariant 2). The app then finds a backend
    already answering on its loopback and is its client, as on a node leg; it does not start the APK's own
    runtime (AndroidBackendController.attachIfAnswering).
    """
    adb = _adb(serial)
    # The UX variants ride on every start as string extras (MainActivity reads them in test mode). Checked again
    # here: they are spliced into the device's shell line below.
    extras = _variant_extras(ux_variants(variants or {}))
    agent: list[Step] = [Step("reverse-agent", adb + ["reverse", f"tcp:{AGENT_API_PORT}", f"tcp:{AGENT_API_PORT}"])
                         ] if reverse_agent else []
    handover: list[Step] = []
    if claim_pin is not None:
        if not _PIN_SHAPE.fullmatch(claim_pin):
            raise CannotRun(f"refusing to hand over a claim PIN that does not look like one: {claim_pin!r}")
        path = _android_pin_path(package)
        handover.append(Step(
            "hand-over-claim-pin",
            adb + ["shell", f"run-as {package} sh -c "
                            f"'umask 077 && mkdir -p {path.rsplit('/', 1)[0]} && "
                            f"printf %s {claim_pin} > {path}'"],
        ))
    return Plan(
        platform="android",
        test_url=f"http://127.0.0.1:{host_port}",
        steps=[
            # Fail here rather than 120s later with no diagnosis.
            Step("wait-for-device", adb + ["wait-for-device"]),
            # INVARIANT 1: armed before launch, because it is read once at startup.
            Step("arm-test-mode", adb + ["shell", "touch", ANDROID_TEST_SENTINEL]),
            # Read once at startup too, by CirisVerify.setup (CIRISClient#182).
            Step("declare-run-kind", adb + ["shell", "setprop", ANDROID_RUN_KIND_PROP, forwarded_run_kind()]),
            # A running app makes `install` hang on some devices (see client/CLAUDE.md).
            Step("force-stop", adb + ["shell", "am", "force-stop", package], optional=True),
            # INVARIANT 3: installed before anything is forwarded.
            Step("install", adb + ["install", "-r", str(apk)]),
            *handover,
            # INVARIANT 2: the node is reachable before the app probes it.
            Step("reverse-node", adb + ["reverse", f"tcp:{NODE_API_PORT}", f"tcp:{NODE_API_PORT}"]),
            *agent,
            Step("forward-automation", adb + ["forward", f"tcp:{host_port}", f"tcp:{CLIENT_TEST_PORT}"]),
            Step("launch", adb + ["shell", "am", "start", "-W", "-n", f"{package}/{activity}", *extras]),
            # A LAUNCH THAT RETURNED 0 IS NOT A PROCESS.
            #
            # `am start -W` reported success and the app never started: logcat
            # showed `START u0 {cmp=ai.ciris.mobile.debug/.MainActivity}` with no
            # matching `Start proc`. That was first read as dexopt running late
            # on a freshly installed debuggable APK; the component name was the
            # actual cause (see ANDROID_ACTIVITY). The pid loop stays, because a
            # launch that returned 0 still proves nothing about a process.
            #
            # So ask the only question that settles it — is there a pid — and
            # re-issue the start until there is. On device, because a shell loop
            # here would pay adb's round trip 30 times.
            #
            # The last `am start`'s output is KEPT and printed on failure. It was
            # sent to /dev/null, which is how a component name that resolved to
            # no class at all ("Error: Activity class {...} does not exist",
            # exit 0) spent months looking like a slow dexopt.
            Step(
                "await-process",
                adb + [
                    "shell",
                    "for i in $(seq 1 30); do "
                    f"pidof {package} > /dev/null 2>&1 && exit 0; "
                    f"out=$(am start -n {package}/{activity}{''.join(' ' + x for x in extras)} 2>&1); "
                    "sleep 2; done; "
                    "echo 'no process after 60s'; echo \"last am start: $out\"; exit 1",
                ],
            ),
        ],
    )


def android_teardown(package: str, serial: str | None = None,
                     host_port: int = 19091) -> Plan:
    """Leave nothing behind that would make the NEXT run lie.

    The sentinel especially: a leftover `ciris_test_mode` file puts a later
    non-test run into test mode, and a stale forward makes a dead app answer on
    a port the next run trusts.
    """
    adb = _adb(serial)
    return Plan(
        platform="android",
        steps=[
            Step("stop-app", adb + ["shell", "am", "force-stop", package], optional=True),
            Step("disarm-test-mode", adb + ["shell", "rm", "-f", ANDROID_TEST_SENTINEL], optional=True),
            # Same reason: a leftover kind labels a later non-harness run `qa`.
            Step("clear-run-kind", adb + ["shell", "setprop", ANDROID_RUN_KIND_PROP, "''"], optional=True),
            # The node deletes ITS file when the claim consumes the PIN; the copy
            # handed to the device would outlive it and be offered to the next
            # first run — a stale PIN, which is CIRISClient#49 planted by the gate.
            Step("remove-claim-pin",
                 adb + ["shell", f"run-as {package} rm -f {_android_pin_path(package)}"], optional=True),
            Step("remove-forward", adb + ["forward", "--remove", f"tcp:{host_port}"], optional=True),
            Step("remove-reverse", adb + ["reverse", "--remove", f"tcp:{NODE_API_PORT}"], optional=True),
            # A with-AI leg's agent port. Asked on every leg: teardown runs on a fresh instance that does not know
            # what the leg was, and on a node leg there is nothing to remove (optional, as above).
            Step("remove-agent-reverse", adb + ["reverse", "--remove", f"tcp:{AGENT_API_PORT}"], optional=True),
        ],
    )


#: The emulator the five-platform gate has run since run 48472153659: the FULL image, not ATD. The ATD image was
#: added to fight a 424 s boot whose real cause was KVM (the harness's "Enable KVM" step); on ATD the app never
#: started at all, so the image is a variable removed before reading anything else into a red leg.
ANDROID_IMAGE = "system-images;android-30;default;x86_64"
ANDROID_AVD = "ciris_qa"
ANDROID_PROFILE = "pixel_2"


def _android_sdk() -> Path:
    for var in ("ANDROID_SDK_ROOT", "ANDROID_HOME"):
        if os.environ.get(var):
            return Path(os.environ[var])
    return Path("/usr/local/lib/android/sdk")


def android_emulator_plan(serial: str | None = None, image: str = ANDROID_IMAGE, avd: str = ANDROID_AVD,
                          sdk: Path | None = None, avd_home: Path | None = None) -> Plan:
    """Boot an emulator on this runner, the harness's `boot` step for the Android leg.

    reactivecircus/android-emulator-runner did this as one opaque action whose `script:` was the whole leg, so the
    harness's port could not own the order or the limits inside it. These are the steps it took, with the options
    the five-platform workflow gave it (a pixel_2, two cores, 4 GB, swiftshader, no window, no audio, no boot
    animation, no snapshot saved, no back camera).

    THE AVD HOME IS PINNED for both avdmanager and the emulator. avdmanager writes to $ANDROID_AVD_HOME, else
    $ANDROID_SDK_HOME/.android/avd, else ~/.android/avd, and the emulator resolves that list independently; left to
    inference they disagreed in CIRISAgent's gate, so creation said success and `-list-avds` came back empty.

    BOOTED IS `sys.boot_completed`, not `wait-for-device`: adb answers while system_server is still starting, and
    an install then fails for a reason that reads like the APK's.
    """
    sdk = Path(sdk) if sdk else _android_sdk()
    tools = sdk / "cmdline-tools" / "latest" / "bin"
    env = {"ANDROID_AVD_HOME": str(avd_home or Path.home() / ".android" / "avd")}
    adb = _adb(serial)
    return Plan(
        platform="android",
        steps=[
            # Licences are a prompt, and a prompt with no answer is a hang. `$0` is the tool: no value is spliced.
            Step("accept-licenses", ["bash", "-c", 'yes | "$0" --licenses > /dev/null 2>&1 || true',
                                     str(tools / "sdkmanager")], optional=True),
            Step("install-image", [str(tools / "sdkmanager"), "platform-tools", "emulator", image]),
            Step("create-avd", ["bash", "-c", 'mkdir -p "$ANDROID_AVD_HOME" && echo no | "$0" create avd -n "$1" '
                                              '-k "$2" -d "$3" --force',
                                str(tools / "avdmanager"), avd, image, ANDROID_PROFILE], env=env),
            Step("start-emulator", [str(sdk / "emulator" / "emulator"), "-avd", avd, "-no-snapshot-save",
                                    "-no-window", "-gpu", "swiftshader_indirect", "-noaudio", "-no-boot-anim",
                                    "-camera-back", "none", "-cores", "2", "-memory", "4096"],
                 env=env, background=True),
            Step("wait-for-device", adb + ["wait-for-device"]),
            Step("await-boot", adb + ["shell", "for i in $(seq 1 300); do "
                                               "[ \"$(getprop sys.boot_completed)\" = 1 ] && exit 0; sleep 2; done; "
                                               "echo 'not booted after 600s'; exit 1"]),
            # disable-animations: true, as the action had it. A transition still running is a tap on nothing.
            Step("no-animations", adb + ["shell", "settings put global window_animation_scale 0; "
                                                  "settings put global transition_animation_scale 0; "
                                                  "settings put global animator_duration_scale 0"], optional=True),
        ],
    )


def ios_boot_plan(udid: str = "booted") -> Plan:
    """The simulator's `boot` step on its own: the first two steps of [ios_simulator_plan]."""
    return Plan(platform="ios", steps=ios_simulator_plan(Path("."), "", udid).steps[:2])


def node_claim_pin(node_url: str, timeout: float = 30.0, poll: float = 1.0) -> str | None:
    """The one-time claim PIN of the node at `node_url`, read from the file the
    node itself declares (`GET /v1/setup/status` -> `claim_pin_file`, the same
    declaration desktop's PythonRuntime reads), or None when the node is
    already owned — the session fixture then logs in instead of claiming.

    Only the PATH crosses HTTP. The read is a same-host read of a 0600 file,
    which is what makes this the operator's act and not a network one.

    A first-run node whose PIN cannot be read within `timeout` RAISES. None
    would mean "owned", and the leg would fail at the claim minutes later for a
    reason known here. The node writes the file a few seconds after /health
    answers, hence the wait.
    """
    deadline = time.monotonic() + timeout
    last = "no answer yet"
    while True:
        try:
            with urllib.request.urlopen(f"{node_url.rstrip('/')}/v1/setup/status", timeout=5) as r:
                status = json.load(r)
            data = status.get("data", status) if isinstance(status, dict) else {}
            if not (data.get("setup_required") or data.get("is_first_run")):
                return None
            declared = data.get("claim_pin_file")
            if not declared:
                last = f"the node is first-run but declares no claim_pin_file: {data}"
            else:
                try:
                    pin = Path(declared).read_text(encoding="utf-8").strip()
                except OSError as e:
                    last = f"cannot read the declared claim_pin_file {declared}: {e}"
                else:
                    if pin:
                        return pin
                    last = f"the declared claim_pin_file {declared} is empty"
        except (OSError, ValueError) as e:
            last = f"GET {node_url}/v1/setup/status failed: {e}"
        if time.monotonic() >= deadline:
            raise CannotRun(f"no claim PIN to hand the app after {timeout:.0f}s: {last}")
        time.sleep(poll)


def ios_simulator_plan(app_bundle: Path, bundle_id: str, udid: str = "booted",
                       variants: dict | None = None) -> Plan:
    """Simulator on a macOS runner, node on the same host.

    No forwarding: the simulator shares the host's loopback, so the client's
    9091 and the node's 4243 are both simply `127.0.0.1` from the runner. That
    is why this plan is shorter than Android's rather than more complex.

    Test mode IS an environment variable here — `simctl launch` sets the child's
    environment through `SIMCTL_CHILD_*`, which `am start` has no equivalent for.
    """
    return Plan(
        platform="ios",
        test_url=f"http://127.0.0.1:{CLIENT_TEST_PORT}",
        steps=[
            Step("boot", ["xcrun", "simctl", "boot", udid], optional=True),
            Step("wait-for-boot", ["xcrun", "simctl", "bootstatus", udid, "-b"]),
            Step("uninstall", ["xcrun", "simctl", "uninstall", udid, bundle_id], optional=True),
            Step("install", ["xcrun", "simctl", "install", udid, str(app_bundle)]),
            # A PREVIOUS INSTANCE IS ENDED FIRST, AS ITS OWN STEP. Without
            # that a stale process keeps 9091 and the new launch is a no-op
            # against the OLD build. This used to be `launch
            # --terminate-existing`, which is devicectl's flag for a physical
            # device; simctl rejected it ("Invalid device: --terminate-existing",
            # exit 148) on the first run that ever reached the launch (run
            # 35353482427). Optional: on a fresh simulator there is nothing to
            # end.
            Step("terminate", ["xcrun", "simctl", "terminate", udid, bundle_id], optional=True),
            # THE CALL'S PERMISSIONS, BEFORE LAUNCH. A call asks for the microphone
            # and camera, and the system prompt is something no automation
            # answers; granting them later with `simctl privacy` terminates the
            # running app (run 45341631367: 9091 went dark right after the grant).
            Step("grant-microphone", ["xcrun", "simctl", "privacy", udid, "grant", "microphone", bundle_id], optional=True),
            Step("grant-camera", ["xcrun", "simctl", "privacy", udid, "grant", "camera", bundle_id], optional=True),
            # TEST MODE HAS TO BE SAID HERE. The app reads CIRIS_TEST_MODE with
            # getenv (TestAutomationServer.ios.kt) and starts its automation
            # server only when it is set; `simctl launch` hands the child only
            # the SIMCTL_CHILD_* variables of ITS environment. The workflow's
            # CIRIS_TEST_MODE=true never crossed that boundary, so even a built
            # app would have come up with no server to drive.
            Step("launch", [
                "xcrun", "simctl", "launch", udid, bundle_id,
            ], env={
                "SIMCTL_CHILD_CIRIS_TEST_MODE": "true",
                # The embedded Python reads the process environment, so the
                # run kind crosses the same boundary the same way (#182).
                f"SIMCTL_CHILD_{RUN_KIND_ENV_VAR}": forwarded_run_kind(),
                # THE EMBEDDED NODE DIALS THE PRODUCTION CANONICALS (its log: `canonical_hints=2 ... bootstrap=2`;
                # nothing here can pass it `--bootstrap none`), so every iOS leg is one more identity on the real
                # network. It carries a stated end like every other CI node (node_env.py). CI identities with no
                # end are what filled canonical-1 (CIRISEdge#1117, 2026-12-10).
                **_ios_identity_ttl(),
                # The UX variants (A/B arm B), read by the app in test mode with getenv, as test mode is.
                **{f"SIMCTL_CHILD_{k}": v for k, v in ux_variants(variants or {}).items()},
            }),
        ],
    )


def _ios_identity_ttl() -> dict:
    """`SIMCTL_CHILD_CIRIS_NODE_IDENTITY_TTL_S` for the app's embedded node: the caller's value, else node_env's."""
    from testing.gate import node_env  # noqa: PLC0415
    ttl = os.environ.get(node_env.IDENTITY_TTL_ENV, "").strip() or node_env.IDENTITY_TTL_S
    return {f"SIMCTL_CHILD_{node_env.IDENTITY_TTL_ENV}": ttl}


def ios_teardown(bundle_id: str, udid: str = "booted") -> Plan:
    return Plan(
        platform="ios",
        steps=[Step("terminate", ["xcrun", "simctl", "terminate", udid, bundle_id], optional=True)],
    )


def desktop_plan(jar: Path, display_wrapped: bool = True) -> Plan:
    """The desktop app, which `testing/run_e2e.py` already launches.

    Kept as a plan for symmetry so the workflow treats all five legs alike, but
    the authority is run_e2e.py: it owns the corner matrix, the node fixture and
    the teardown that signals the whole process group. Duplicating that here
    would be a second contract for the platform that already works.
    """
    cmd = ["java", "-jar", str(jar)]
    if display_wrapped:
        # Compose Desktop needs a display and a runner has no X server.
        cmd = ["xvfb-run", "-a"] + cmd
    return Plan(
        platform="desktop",
        test_url=f"http://127.0.0.1:{CLIENT_TEST_PORT}",
        steps=[Step("launch", cmd, background=True)],
    )


#: Handles for steps spawned with `background=True`, so a caller can reap them.
#: CI tears the whole runner down, but a developer running this locally would
#: otherwise leave a Compose window behind on every invocation.
_BACKGROUND: list[subprocess.Popen] = []

#: Open log files for spawned steps, closed alongside them.
_BACKGROUND_LOGS: list = []


def terminate_background() -> None:
    """Stop anything `run()` spawned. Safe to call twice, and never raises."""
    while _BACKGROUND_LOGS:
        handle = _BACKGROUND_LOGS.pop()
        try:
            handle.close()
        except Exception:  # noqa: BLE001
            pass
    while _BACKGROUND:
        proc = _BACKGROUND.pop()
        try:
            proc.terminate()
            proc.wait(timeout=10)
        except Exception:  # noqa: BLE001 — teardown must not hide a real failure
            pass


def run(plan: Plan, timeout: float = 300.0, check: bool = True) -> list[tuple[Step, int]]:
    """Execute a plan in order, returning (step, returncode) for each.

    A non-optional failure raises with the step NAME and the command's stderr,
    because "bring-up failed" without either is the message their gate spent
    four runs unable to improve on.
    """
    results: list[tuple[Step, int]] = []
    for step in plan.steps:
        try:
            if step.background:
                # Spawned, not awaited. Liveness is proven by wait_for_server;
                # the only failure this can report is "it would not start at
                # all", which Popen raises as FileNotFoundError below.
                # THE APP'S OWN OUTPUT IS THE DIAGNOSTIC CHANNEL, AND I THREW
                # IT AWAY. The first version of this sent stdout and stderr to
                # DEVNULL, which is how `screenshot: capture unavailable` became
                # a failure with no reason attached on three platforms at once —
                # the app was surely saying why and nobody could hear it. This
                # gate's own rule is that a failure you cannot diagnose from the
                # artifact costs a re-run to learn what the first run already
                # knew.
                #
                # Written beside the node's log, which each leg already uploads.
                log_path = Path(f"{step.name}-app.log")
                log_handle = open(log_path, "wb")  # noqa: SIM115 — closed by the reaper
                _BACKGROUND_LOGS.append(log_handle)
                proc_bg = subprocess.Popen(
                    step.cmd,
                    stdout=log_handle,
                    stderr=subprocess.STDOUT,
                    env={**os.environ, **step.env} if step.env else None,
                )
                _BACKGROUND.append(proc_bg)
                results.append((step, 0))
                continue
            proc = subprocess.run(
                step.cmd, capture_output=True, text=True, timeout=timeout,
                env={**os.environ, **step.env} if step.env else None,
            )
            code, stderr = proc.returncode, proc.stderr or ""
        except (FileNotFoundError, NotADirectoryError) as e:
            # A MISSING TOOL IS A STEP FAILURE, NOT AN EXCEPTION THAT ESCAPES.
            #
            # subprocess raises before there is a returncode, so `check=False`
            # did not protect teardown from it: on a machine with no adb, tearing
            # down after a failure crashed with FileNotFoundError and buried the
            # real error underneath its traceback. That is precisely the
            # "a teardown that fails hides the failure that caused it" rule that
            # every teardown step being optional exists to honour, defeated one
            # layer below where it was written.
            code, stderr = 127, f"{step.cmd[0]}: not found ({e})"
        except subprocess.TimeoutExpired as e:
            code, stderr = 124, f"timed out after {timeout}s ({e})"
        results.append((step, code))
        if code != 0 and not step.optional and check:
            raise CannotRun(
                f"{plan.platform} bring-up failed at {step.name!r}\n"
                f"  command: {' '.join(step.cmd)}\n"
                f"  exit:    {code}\n"
                f"  stderr:  {stderr.strip()[:2000]}"
            )
    return results
