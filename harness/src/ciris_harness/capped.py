"""The cap: how long a run may HOLD a mesh, and everything derived from it. Arithmetic here, not only in YAML.

Eric's rulings (2026-12-10):
  * A mesh lives inside one workflow run. `duration_minutes` defaults to 20 and is clamped to a hard cap of 60; a
    larger request is clamped and said so in the summary, never refused.
  * The cap covers the time the mesh is HELD, not the job. Builds, downloads and emulator or simulator bring-up
    happen before the mesh clock starts (preferably in an earlier job). The clock starts when the first node starts;
    that instant is written in the run record, a watchdog inside the run ends the mesh at the deadline and runs
    teardown, and the summary states the seconds held against the cap.
  * The identity TTL (`CIRIS_NODE_IDENTITY_TTL_S`, CIRISServer src/identity_ttl.rs) is derived from the mesh duration
    plus a margin at the moment nodes start, so no identity row lapses under a running mesh and every row lapses
    soon after it. A node started later in the run gets the time left plus the margin, so it lapses no later than
    the others. The server's floor is 600 s.
  * The job's `timeout-minutes` is a separate, larger literal that bounds bring-up plus mesh plus teardown. GitHub
    cannot compute a timeout from an input, so the literal is `JOB_TIMEOUT_MIN`, and a test holds every
    mesh-holding job in the reusable workflow to it and holds it to at least BRINGUP + CAP + TEARDOWN.
"""

from __future__ import annotations

import math
import os
import threading
import time
from dataclasses import dataclass, field
from typing import Callable, Optional

#: Minutes a run holds its mesh when nothing says otherwise.
DEFAULT_MINUTES = 20
#: The hard cap on minutes a mesh is held.
CAP_MINUTES = 60
#: Minutes allowed before the mesh clock starts: installs, emulator or simulator boot, app install, node download.
BRINGUP_MINUTES = 45
#: Minutes allowed after the deadline for teardown (sign out, stop process groups, delete homes) and upload.
TEARDOWN_MINUTES = 15
#: Minutes added to an identity's end beyond the mesh and its teardown, so no row lapses under a running mesh.
TTL_MARGIN_MINUTES = 10
#: The server's floor for CIRIS_NODE_IDENTITY_TTL_S (CIRISServer src/identity_ttl.rs).
TTL_FLOOR_S = 600
#: The `timeout-minutes` literal of every mesh-holding job in the reusable workflow (bring-up + cap + teardown).
JOB_TIMEOUT_MIN = 120

IDENTITY_TTL_ENV = "CIRIS_NODE_IDENTITY_TTL_S"
DEADLINE_ENV = "HARNESS_MESH_MINUTES"


class CapError(ValueError):
    """A duration that is not a number of minutes at all (a too-large one is clamped, never refused)."""


@dataclass(frozen=True)
class Cap:
    requested: object          # what was asked (the input, the spec, or the default)
    minutes: int               # what the mesh may be held for, after the clamp
    clamped: bool              # True when the request was above the cap
    note: str                  # the sentence the summary prints

    @property
    def seconds(self) -> int:
        return self.minutes * 60

    @property
    def ttl_s(self) -> int:
        return identity_ttl_s(self.minutes)

    def as_dict(self) -> dict:
        return {"requested": self.requested, "minutes": self.minutes, "clamped": self.clamped, "cap": CAP_MINUTES,
                "ttl_s": self.ttl_s, "job_timeout_min": JOB_TIMEOUT_MIN, "note": self.note}


def clamp(requested=None) -> Cap:
    """`duration_minutes` to the minutes a mesh may be held. None or "" is the default; above the cap is clamped
    and said so; zero, negative, fractional or non-numeric is a CapError naming what was given."""
    if requested is None or (isinstance(requested, str) and not requested.strip()):
        return Cap(requested, DEFAULT_MINUTES, False, f"duration_minutes {DEFAULT_MINUTES} (the default)")
    if isinstance(requested, bool):
        raise CapError(f"duration_minutes is a whole number of minutes, not {requested!r}")
    try:
        v = float(requested)
    except (TypeError, ValueError):
        raise CapError(f"duration_minutes is a whole number of minutes, not {requested!r}") from None
    if not math.isfinite(v) or v != int(v):
        raise CapError(f"duration_minutes is a whole number of minutes, not {requested!r}")
    n = int(v)
    if n < 1:
        raise CapError(f"duration_minutes is at least 1, not {n}")
    if n > CAP_MINUTES:
        return Cap(requested, CAP_MINUTES, True,
                   f"duration_minutes {n} is above the cap; clamped to {CAP_MINUTES} (the mesh is held at most "
                   f"{CAP_MINUTES} minutes)")
    return Cap(requested, n, False, f"duration_minutes {n}")


def identity_ttl_s(mesh_minutes: float) -> int:
    """The identity TTL for a node started when the mesh clock starts: the mesh, its teardown and a margin."""
    return max(TTL_FLOOR_S, int(math.ceil((mesh_minutes + TEARDOWN_MINUTES + TTL_MARGIN_MINUTES) * 60)))


def job_timeout_holds(job_timeout_min: int = JOB_TIMEOUT_MIN) -> bool:
    """A job's literal bounds bring-up, the longest mesh and its teardown."""
    return job_timeout_min >= BRINGUP_MINUTES + CAP_MINUTES + TEARDOWN_MINUTES


def schedule_after_deadline(schedule, minutes: int) -> list[str]:
    """Schedule operations whose `at: t+<n>m` (or `t+<n>s`) falls at or after the deadline: refused in `resolve`,
    never skipped at run time. `after:` operations depend on the run and cannot be checked before it."""
    bad = []
    for i, op in enumerate(schedule or []):
        at = str((op or {}).get("at", "")).strip() if isinstance(op, dict) else ""
        if not at.startswith("t+"):
            continue
        num, unit = at[2:-1], at[-1:]
        try:
            secs = float(num) * {"m": 60, "s": 1}[unit]
        except (KeyError, ValueError):
            bad.append(f"schedule[{i}] at {at!r} is not t+<n>m or t+<n>s")
            continue
        if secs >= minutes * 60:
            bad.append(f"schedule[{i}] ({op.get('op')}) at {at} falls at or after the mesh deadline ({minutes} min)")
    return bad


@dataclass
class MeshClock:
    """The mesh's own clock. `start()` when the first node starts (bring-up is before it); a watchdog ends the mesh
    at the deadline by calling `on_deadline` (teardown); `summary()` states the seconds held against the cap."""
    cap: Cap
    now: Callable[[], float] = time.time
    started: Optional[float] = None
    ended: Optional[float] = None
    ended_by: str = ""
    _timer: Optional[threading.Timer] = field(default=None, repr=False)

    @classmethod
    def from_env(cls, env: Optional[dict] = None, **kw) -> "MeshClock":
        """The clock for a mesh-holding job: the minutes `resolve` published (already clamped)."""
        e = os.environ if env is None else env
        return cls(clamp(e.get(DEADLINE_ENV) or None), **kw)

    def start(self) -> float:
        if self.started is None:
            self.started = self.now()
        return self.started

    @property
    def deadline(self) -> Optional[float]:
        return None if self.started is None else self.started + self.cap.seconds

    def remaining_s(self) -> float:
        if self.started is None:
            return float(self.cap.seconds)
        return max(0.0, self.deadline - self.now())

    def expired(self) -> bool:
        return self.started is not None and self.now() >= self.deadline

    def node_ttl_s(self) -> int:
        """CIRIS_NODE_IDENTITY_TTL_S for a node starting now: what is left of the mesh, teardown and the margin."""
        return identity_ttl_s(self.remaining_s() / 60.0)

    def node_env(self, base: Optional[dict] = None) -> dict:
        """The environment a node is started with: the TTL derived now (an end already set is kept)."""
        env = dict(os.environ if base is None else base)
        if not str(env.get(IDENTITY_TTL_ENV, "")).strip():
            env[IDENTITY_TTL_ENV] = str(self.node_ttl_s())
        return env

    def watchdog(self, on_deadline: Callable[[], None]) -> threading.Timer:
        """Call `on_deadline` when the mesh's time is up (once). Starts the clock if it has not started."""
        self.start()

        def fire():
            if self.ended is None:
                self.end("deadline")
                on_deadline()
        self._timer = threading.Timer(self.remaining_s(), fire)
        self._timer.daemon = True
        self._timer.start()
        return self._timer

    def end(self, why: str = "done") -> None:
        if self.ended is None:
            self.ended, self.ended_by = self.now(), why
        if self._timer is not None and why != "deadline":
            self._timer.cancel()

    def held_s(self) -> float:
        if self.started is None:
            return 0.0
        return round((self.ended if self.ended is not None else self.now()) - self.started, 1)

    def as_record(self) -> dict:
        """The run record's `mesh` member: when the clock started, when and why it stopped, held against the cap."""
        iso = (lambda t: None if t is None else time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(t)))
        return {"started": iso(self.started), "ended": iso(self.ended), "ended_by": self.ended_by or None,
                "held_s": self.held_s(), "cap_s": self.cap.seconds, **self.cap.as_dict()}

    def summary(self) -> str:
        if self.started is None:
            return f"mesh: no node started; nothing held (cap {self.cap.seconds} s). {self.cap.note}"
        return (f"mesh held {self.held_s():.0f} s of a {self.cap.seconds} s cap"
                + (f", ended: {self.ended_by}" if self.ended_by else "") + f". {self.cap.note}")
