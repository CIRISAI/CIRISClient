#!/usr/bin/env python3
"""A repeating read waits for its own last answer (CIRISClient#647).

    python3 client/tools/check_poll_overlap.py              # the gate
    python3 client/tools/check_poll_overlap.py --list       # every loop that waits, and how it is let through
    python3 client/tools/check_poll_overlap.py --self-test  # each plant red, each clean twin green

THE DEFECT
----------
    while (true) { delay(POLL_MS); viewModel.poll() }

`poll()` LAUNCHES its request and returns, so this loop has the pace of a clock. A request may stay open for 30 s:
on a slow node three of them were open from one screen, and every one made the others slower. It reads as correct,
because the wait is there; what is missing is that nobody waits for the ANSWER.

WHAT IT ASKS of every loop (`while`, `for`, `repeat`) that waits, in every main source set:

1. Nothing in the loop is started and left: no `launch`/`async`, no function that launches and is not `.join()`ed
   (one of the same file, or a view model's), and, in a screen, no `on…()` callback that is not `.join()`ed.
2. It waits with `PollPace.pause` (the interval counted from the answer, longer after a slow one), or it is in
   ALLOWED with the reason it does not need to.

A timer that is not a loop (`postDelayed`, `setInterval`, `Timer.schedule`) needs an ALLOWED line too.

HEURISTIC: it reads source, not types. It does not see a read repeated by recursion, by an effect whose key changes,
or in an event stream's `collect { }`, and a launcher reached through another function that does not launch itself.
"""
from __future__ import annotations

import argparse
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[1]
SRC = ROOT / "shared" / "src"
SETS = ("commonMain", "androidMain", "iosMain", "desktopMain", "wasmJsMain")

# (file, how it waits) -> why a loop with its own wait is right there. An entry nothing matches any more is an error.
ALLOWED: dict[tuple[str, str], str] = {
    **dict.fromkeys((
        ("AndroidScreenShare.kt", "postDelayed"),
        ("AddDeviceScreens.kt", "delay(1_000)"),
        ("CallScreen.kt", "kotlinx.coroutines.delay(500)"),
        ("InteractScreen.kt", "kotlinx.coroutines.delay(16)"),
        ("StartupScreen.kt", "delay(2500)"),
        ("CylinderCanvas.kt", "delay(16)"),
        ("LiveGraphBackground.kt", "delay(16)"),
        ("CallViewModel.kt", "kotlinx.coroutines.delay(ai.ciris.mobile.shared.calls.StreamPictures.PRUNE_EVERY_MS)"),
        # The look is local. Where its result changed, the same loop tells the person's own node (`POST .../call/shows`), at
        # most once in 5 s, and waits for the answer before it looks again: nothing overlaps.
        ("CallViewModel.kt", "kotlinx.coroutines.delay(SHOWS_LOOK_MS)"),
        ("CallViewModel.kt", "kotlinx.coroutines.delay(ai.ciris.mobile.shared.calls.media.SilentMicrophone.EVERY_MS)"),
        # Reads what has arrived and writes one line into the log.
        ("CallViewModel.kt", "kotlinx.coroutines.delay(ai.ciris.mobile.shared.calls.media.ArrivalGaps.EVERY_MS)"),
        # A computer's camera: the reader waits for the next picture, and the watcher for one that never comes. Nobody is asked.
        ("DesktopCapture.kt", "Thread.sleep((silentMs / 4).coerceIn(1, 500))"),
        ("DesktopCapture.kt", "Thread.sleep(NOT_YET_MS)"),
        ("GraphMemoryViewModel.kt", "delay(SIMULATION_TICK_MS)"),
        ("LocalLlmDiscovery.kt", "delay(5000)"),
        ("LocalDataWipe.desktop.kt", "Thread.sleep(pauseMs)"),
        ("PortRelease.kt", "sleep(pollMs)"),
        ("UiThreadClick.kt", "Thread.sleep(4)"),
    ), "local: a drawing, a picture or a clock on this device; nothing is asked"),
    **dict.fromkeys((
        ("StartupViewModel.kt", "delay(100)"),
        ("StartupViewModel.kt", "delay(200)"),
        ("StartupViewModel.kt", "delay(1_000)"),
    ), "local, StartupViewModel: the splash's counter and the runtime's own prepare and service counts, which end with startup"),
    **dict.fromkeys((
        ("CIRISApp.kt", "delay(500)"),
        ("CIRISApp.kt", "kotlinx.coroutines.delay(10_000)"),
        ("CIRISApp.kt", "kotlinx.coroutines.delay(100)"),
        ("ClaimPinFile.kt", "sleep(pollMs)"),
    ), "local files and flags: read in place, for a bounded time or every 10 s"),
    **dict.fromkeys((
        ("KeyframeAsks.kt", "delay(everyMs)"),
        ("Ringing.kt", "delay(CallAudioFormat.FRAME_MS.toLong())"),
        ("CallAudio.kt", "delay(wait)"),
        ("CallVideo.kt", "delay(1000L / fps)"),
        ("SuppliedMediaClips.kt", "delay(due)"),
        ("DesktopAudio.kt", "Thread.sleep(4)"),
    ), "a call's frames: paced by the media clock, not by an answer"),
    **dict.fromkeys((
        ("CallViewModel.kt", "kotlinx.coroutines.delay(ai.ciris.mobile.shared.calls.CallStatsWindow.PERIOD_MS)"),
        ("CallSession.kt", "kotlinx.coroutines.delay(MOVE_READ_EVERY_MS)"),
    ), "a call's own awaited posts and reads: a real-time path, unchanged"),
    **dict.fromkeys((
        ("Ringing.kt", "delay(wait)"),
        ("IncomingWatcher.kt", "wait(pause)"),
        ("InteractViewModel.kt", "delay(sseReconnectDelay)"),
    ), "a stream opened again: awaited while it is open, with its own back-off"),
    **dict.fromkeys((
        ("AgentRateGovernor.kt", "delay(wait)"),
        ("AgentShed.kt", "sleep(1000L)"),
        ("CIRISApiClient.kt", "kotlinx.coroutines.delay(waitMs)"),
        ("NodeReprobe.kt", "sleep(delayAfter(failures++))"),
        ("ContactsViewModel.kt", "waitOrListRead(pendingRetryDelayMs(entry.attempts), gen)"),
        ("InteractViewModel.kt", "delay(wait)"),
        ("NodeBindWait.kt", "pause(NodeBindWait.delayFor(attempt))"),
        ("SetupAddDevice.kt", "delay(nextDelayMs)"),
        ("SetupApply.kt", "delay(gap)"),
        ("SetupApply.kt", "delay(ownerStandingAskMs)"),
        ("StartupViewModel.kt", "delay(NodeBindWait.delayFor(refused - 1).coerceAtMost(deadlineMs - elapsed).coerceAtLeast(1L))"),
        ("StartupViewModel.kt", "delay(NodeBindWait.delayFor(failed - 1).coerceAtMost(deadlineMs - elapsed).coerceAtLeast(1L))"),
        ("TrustChipPoll.kt", "waitOrWoken(nextDelayMs(status, failures, pendingReads))"),
        ("UserChatViewModel.kt", "kotlinx.coroutines.delay(sendRetryWaitMs(e.retryAfterSeconds, sendRetryDelayMs))"),
    ), "awaited, with its own back-off after a failure or a refusal"),
    **dict.fromkeys((
        ("PythonRuntime.android.kt", "delay(1000)"),
        ("PythonRuntime.android.kt", "delay(500)"),
        ("PythonRuntime.android.kt", "delay(retryDelay)"),
        ("PythonRuntime.ios.kt", "kotlinx.coroutines.delay(1000)"),
        ("FirstStart.kt", "delay(1_000)"),
        ("ServerManager.kt", "delay(1000)"),
        ("ServerManager.kt", "delay(retryDelay)"),
        ("CIRISApp.kt", "kotlinx.coroutines.delay(200)"),
        ("CIRISApp.kt", "kotlinx.coroutines.delay(500)"),
        ("AssistantWait.kt", "delay(pauseMs)"),
        ("FirstRunCheck.kt", "delay(everyMs)"),
        ("ClaimAnchor.kt", "delay(lookPollMs)"),
        ("ClaimAnchor.kt", "delay(pollMs)"),
        ("BrowserSignIn.kt", "delay(intervalMs)"),
        ("AttachedBackendStop.kt", "delay(pollMs)"),
        ("MyDevicesScreen.kt", "delay(after)"),
        ("AdaptersViewModel.kt", "delay(everyMs)"),
        ("StopEvidence.kt", "kotlinx.coroutines.delay(every)"),
        ("NodeSwitcherViewModel.kt", "kotlinx.coroutines.delay(1000)"),
        ("ResetCheck.kt", "kotlinx.coroutines.delay(claimedRetryMs)"),
        ("SetupAddDevice.kt", "delay(pollMs)"),
    ), "awaited, and ends: a bounded wait for one event the person is waiting for (a start, a stop, a restart, a sign-in, an approval)"),
    **dict.fromkeys((
        ("InteractViewModel.kt", "delay(15 * 60_000L)"),
        ("TokenManager.kt", "delay(REFRESH_INTERVAL_MS)"),
    ), "awaited, 15 minutes or more apart"),
    **dict.fromkeys((
        ("BackendSupervisor.kt", "delay(if (_state.value is BackendState.Thawing) fastMs else steadyMs)"),
    ), "awaited: the liveness probe of this device's own backend, which must stay prompt after a resume"),
    **dict.fromkeys((
        ("LocalLLMServer.desktop.kt", "delay(15000)"),
    ), "awaited: this machine's own model server, every 15 s"),
    **dict.fromkeys((
        ("TestAutomationServer.android.kt", "Thread.sleep(READY_POLL_MS)"),
        ("TestAutomationServer.ios.kt", "delay(100)"),
        ("TestAutomationHandler.kt", "kotlinx.coroutines.delay(APPLY_POLL_MS)"),
        ("TestAutomationHandler.kt", "delay(100)"),
    ), "the test server's own waits: test mode only"),
}

# (file, what is started) -> why a loop may start it and go on.
STARTED: dict[tuple[str, str], str] = {
    ("Ringing.kt", "readRinging"): "it cancels its own previous read, once per reconnect of the ring stream",
    ("Ringing.kt", "readLive"): "it cancels its own previous read, once per reconnect of the ring stream",
    ("MyDevicesScreen.kt", "load"): "the next line waits for `loading` to go down",
    ("ContactsViewModel.kt", "refreshContacts"): "once per press of Try again, never per turn (`rereadOnce`)",
    ("SetupAddDevice.kt", "startPolling"): "it starts the one status loop, or nothing when that is running",
    ("TestAutomationServer.ios.kt", "launch"): "one connection of the test server each",
}

LOOP = re.compile(r"\b(while|for|repeat)\s*\(")
WAIT = re.compile(r"(?<![\w])(?:[\w.]+\.)?(delay|pause|sleep|wait|waitOr\w+|\w+Sleep)\s*\(")
PACE = re.compile(r"\bpace\.pause\s*\($")
TIMER = re.compile(r"\b(postDelayed|setInterval|scheduleAtFixedRate|fixedRateTimer)\s*\(")
FUN = re.compile(r"((?:\b(?:private|internal|public|protected|override|open|suspend|inline|actual|tailrec)\s+)*)fun\s+(?:<[^>]*>\s*)?(?:[\w.<>?*, ]+\.)?(\w+)\s*\(")
START = re.compile(r"\b(launch|async)\b\s*[({]")
VM_CALL = re.compile(r"\b(\w*[vV]iewModel|vm)\.(\w+)\s*\(")
BARE_CALL = re.compile(r"(?<![\w.])(\w+)\s*\(")
COLLECT = re.compile(r"\.collect(?:Latest)?\s*\{")
OWNER = re.compile(r"\b(\w+)\s*:\s*(?:\w+\.)*(\w+ViewModel)\b")
CALLBACK = re.compile(r"(?<![\w.])(on[A-Z]\w*)\s*\(")


def blank(text: str) -> str:
    """Comments and strings blanked, every offset and newline kept."""
    out = re.compile(r'/\*.*?\*/|//[^\n]*|""".*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])\'', re.S)
    return out.sub(lambda m: re.sub(r"[^\n]", " ", m.group()), text)


def close(text: str, at: int, pair: str = "{}") -> int:
    """The offset past the bracket that closes the one at `at`."""
    depth = 0
    for i in range(at, len(text)):
        if text[i] == pair[0]:
            depth += 1
        elif text[i] == pair[1]:
            depth -= 1
            if depth == 0:
                return i + 1
    raise ValueError(f"unclosed {pair[0]} at offset {at}")


def body_of(text: str, paren: int) -> tuple[int, int] | None:
    """The `{…}` after the argument list opening at `paren`, or None for a body of one expression."""
    end = close(text, paren, "()")
    m = re.compile(r"[^{}=;\n]*\{").match(text, end)
    return (m.end() - 1, close(text, m.end() - 1)) if m else None


def launchers(text: str) -> set[str]:
    """Functions of [text] that start work and return: not `suspend`, with a launch in their body."""
    found = set()
    for m in FUN.finditer(text):
        if "suspend" in m.group(1):
            continue
        end = close(text, m.end() - 1, "()")
        # The body is a block, or an expression up to the next blank line.
        head = re.compile(r"\s*(?::\s*[\w.<>?, ]+)?\s*(\{|=)").match(text, end)
        if not head:
            continue
        stop = close(text, head.end() - 1) if head.group(1) == "{" else (text.find("\n\n", end) % (len(text) + 1))
        if START.search(text, head.end() - 1, stop):
            found.add(m.group(2))
    return found


def joined(text: str, paren: int) -> bool:
    return re.compile(r"\s*\??\.join\s*\(").match(text, close(text, paren, "()")) is not None


def scan(name: str, raw: str, vm_launchers: dict[str, set[str]], screen: bool = True) -> tuple[list[tuple[int, str, bool]], list[tuple[int, str, str]]]:
    """(waits: line, how, paced) and (findings: line, what, why) of one file."""
    text = blank(raw)
    line = lambda at: text.count("\n", 0, at) + 1
    here = launchers(text)
    loops = []
    for m in LOOP.finditer(text):
        body = body_of(text, m.end() - 1)
        if body:
            loops.append(body)
    waits, findings, seen = [], [], set()
    for m in WAIT.finditer(text):
        around = [b for b in loops if b[0] < m.start() < b[1]]
        if not around:
            continue
        inner = max(around)
        end = close(text, m.end() - 1, "()")
        how = re.sub(r"\s+", " ", raw[m.start():end])
        waits.append((line(m.start()), how, PACE.search(text[: m.end()]) is not None))
        if inner in seen:
            continue
        seen.add(inner)
        a, z = inner
        apart = [(c.end() - 1, close(text, c.end() - 1)) for c in COLLECT.finditer(text, a, z)]

        def report(at: int, what: str, why: str) -> None:
            if any(x < at < y for x, y in apart):
                return
            findings.append((line(at), what, why))

        for s in START.finditer(text, a, z):
            report(s.start(), s.group(1), f"`{s.group(1)}` inside a loop that waits: the loop goes on before it ends")
        for c in VM_CALL.finditer(text, a, z):
            # The class the receiver was declared with, nearest above; any view model's when it is not said here.
            owners = [o.group(2) for o in OWNER.finditer(text, 0, c.start()) if o.group(1) == c.group(1)]
            names = vm_launchers.get(owners[-1], set()) if owners else set().union(*vm_launchers.values())
            if c.group(2) in names and not joined(text, c.end() - 1):
                report(c.start(), c.group(2), f"`{c.group(2)}()` starts its read and returns: `.join()` it")
        for c in BARE_CALL.finditer(text, a, z):
            if c.group(1) in here and not joined(text, c.end() - 1):
                report(c.start(), c.group(1), f"`{c.group(1)}()` starts its read and returns: `.join()` it")
        for c in CALLBACK.finditer(text, a, z) if screen else ():
            if not joined(text, c.end() - 1):
                report(c.start(), c.group(1), f"`{c.group(1)}()` is called on a timer and not waited for: give it a Job and `.join()` it")
    for m in TIMER.finditer(text):
        waits.append((line(m.start()), m.group(1), False))
    return waits, findings


def sources() -> list[pathlib.Path]:
    return sorted(p for s in SETS for p in (SRC / s).rglob("*.kt"))


def run(show: bool) -> int:
    files = sources()
    texts = {p: p.read_text(encoding="utf-8") for p in files}
    if not any("while (" in t for t in texts.values()):
        print("::error::check_poll_overlap: no loop found under shared/src: a check that reads nothing is not a pass")
        return 1
    vms: dict[str, set[str]] = {}
    for p, t in texts.items():
        if "viewmodels" in p.parts:
            vms[p.stem] = launchers(blank(t))
    bad, paced, total, used = [], 0, 0, set()
    for p, t in texts.items():
        waits, findings = scan(p.name, t, vms, screen="ui" in p.parts)
        rel = p.relative_to(ROOT)
        for n, what, why in findings:
            if (p.name, what) in STARTED:
                used.add((p.name, what))
            else:
                bad.append(f"{rel}:{n}: {why}")
        for n, how, ok in waits:
            total += 1
            reason = ALLOWED.get((p.name, how))
            if ok:
                paced += 1
            elif reason:
                used.add((p.name, how))
            else:
                bad.append(f"{rel}:{n}: `{how}` waits by a clock: use PollPace.pause, or add it to ALLOWED with the reason")
            if show:
                print(f"{rel}:{n}: {how}: {'PollPace' if ok else reason or 'NOT ALLOWED'}")
    if not paced:
        bad.append("no loop uses PollPace: the parser is broken, not the tree clean")
    bad += [f"the allow-list names {k[0]} `{k[1]}`, which is not there: delete the line" for k in sorted((set(ALLOWED) | set(STARTED)) - used)]
    for b in bad:
        print(f"::error::check_poll_overlap: {b}")
    print(f"check_poll_overlap (heuristic: true): {len(files)} files, {total} waits in loops, {paced} on PollPace, "
          f"{len(ALLOWED) + len(STARTED)} allowed with a reason, {len(bad)} finding(s)")
    return 1 if bad else 0


VM = """
class VViewModel { fun poll() { scope.launch { read() } }
  fun polled(): Job { return scope.launch { read() } }
  suspend fun readNow() { read() } }
"""
PLANTS = {  # name: (source, findings, unpaced waits)
    "the shape of the defect": ("fun s() { while (true) { delay(POLL_MS); viewModel.poll() } }", 1, 1),
    "paced, not awaited": ("fun s() { while (true) { pace.pause(POLL_MS)\n viewModel.poll() } }", 1, 0),
    "a launch in the loop": ("fun s() { while (true) { pace.pause(1)\n scope.launch { read() } } }", 1, 0),
    "a launcher of the same file": ("fun load() { scope.launch { read() } }\nfun s() { while (isActive) { pace.pause(1)\n load() } }", 1, 0),
    "a callback on a timer": ("fun s(onCheck: () -> Unit) { while (true) { pace.pause(2000)\n onCheck() } }", 1, 0),
    "a clock with an awaited read": ("fun s() { while (true) { viewModel.readNow()\n delay(5) } }", 0, 1),
    "a timer that is no loop": ("fun s() { handler.postDelayed(r, 5) }", 0, 1),
}
CLEAN = {
    "awaited": "fun s() { while (true) { pace.pause(POLL_MS)\n viewModel.polled().join() } }",
    "awaited or nothing to wait for": "fun s() { while (true) { pace.pause(POLL_MS)\n viewModel.polled()?.join() } }",
    "suspending": "fun s() { while (true) { viewModel.readNow()\n pace.pause(3_000) } }",
    "in a comment": "fun s() { /* while (true) { delay(1); viewModel.poll() } */ }",
    "no loop": "fun s() { delay(5); viewModel.poll() }",
}


def self_test() -> int:
    vms, wrong = {"VViewModel": launchers(blank(VM))}, 0
    for name, (src, want, unpaced) in PLANTS.items():
        waits, findings = scan(name, src, vms)
        got = (len(findings), sum(not ok for _, _, ok in waits))
        if got != (want, unpaced):
            wrong += 1
            print(f"::error::check_poll_overlap --self-test: plant '{name}': wanted {(want, unpaced)}, got {got}")
    for name, src in CLEAN.items():
        waits, findings = scan(name, src, vms)
        if findings or any(not ok for _, _, ok in waits):
            wrong += 1
            print(f"::error::check_poll_overlap --self-test: clean twin '{name}' is red: {findings} {waits}")
    print(f"check_poll_overlap --self-test: {len(PLANTS)} plants, {len(CLEAN)} clean twins, {wrong} wrong")
    return 1 if wrong else 0


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--list", action="store_true")
    ap.add_argument("--self-test", action="store_true")
    a = ap.parse_args()
    return self_test() if a.self_test else run(a.list)


if __name__ == "__main__":
    sys.exit(main())
