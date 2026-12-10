"""H18: the cap's arithmetic. The mesh is held at most 60 minutes (default 20), clamped and said so; the clock starts
at the first node; a watchdog ends the mesh at the deadline; the identity TTL is derived from the mesh time left
when a node starts; the job literal bounds bring-up + cap + teardown. Each refusal planted red."""

from __future__ import annotations

import threading

import pytest

from ciris_harness import capped


def test_the_default_is_20_and_a_request_within_the_cap_is_kept():
    assert (capped.clamp(None).minutes, capped.clamp("").minutes, capped.clamp(20).minutes) == (20, 20, 20)
    assert capped.clamp("45").minutes == 45 and not capped.clamp(60).clamped


def test_above_the_cap_is_clamped_and_said_so_never_refused():
    c = capped.clamp(240)
    assert (c.minutes, c.clamped) == (60, True)
    assert "duration_minutes 240 is above the cap; clamped to 60" in c.note
    assert capped.clamp(61.0).minutes == 60


@pytest.mark.parametrize("bad", [0, -5, 12.5, "twenty", True, float("inf"), [20]])
def test_a_duration_that_is_not_minutes_is_named(bad):
    with pytest.raises(capped.CapError, match="duration_minutes"):
        capped.clamp(bad)


def test_the_identity_ttl_is_the_mesh_its_teardown_and_a_margin():
    assert capped.identity_ttl_s(20) == (20 + 15 + 10) * 60 == 2700
    assert capped.identity_ttl_s(60) == 5100
    assert capped.identity_ttl_s(0) == 1500
    assert capped.clamp(240).ttl_s == 5100


def test_the_ttl_never_goes_under_the_servers_floor(monkeypatch):
    monkeypatch.setattr(capped, "TEARDOWN_MINUTES", 0)
    monkeypatch.setattr(capped, "TTL_MARGIN_MINUTES", 0)
    assert capped.identity_ttl_s(1) == capped.TTL_FLOOR_S == 600


def test_the_job_literal_bounds_bring_up_mesh_and_teardown():
    assert capped.job_timeout_holds()
    assert capped.JOB_TIMEOUT_MIN >= capped.BRINGUP_MINUTES + capped.CAP_MINUTES + capped.TEARDOWN_MINUTES
    assert not capped.job_timeout_holds(75)          # planted: the old cap + 15 leaves no bring-up


def test_a_schedule_operation_after_the_deadline_is_named():
    ops = [{"at": "t+10m", "op": "flap"}, {"at": "t+20m", "op": "upgrade"}, {"at": "after:b.add_device", "op": "add"},
           {"at": "t+1199s", "op": "cut"}, {"at": "t+5h", "op": "kill"}]
    got = capped.schedule_after_deadline(ops, 20)
    assert got == ["schedule[1] (upgrade) at t+20m falls at or after the mesh deadline (20 min)",
                   "schedule[4] at 't+5h' is not t+<n>m or t+<n>s"]


class Clock:
    def __init__(self):
        self.t = 1000.0

    def __call__(self):
        return self.t


def test_the_clock_starts_at_the_first_node_not_before():
    now = Clock()
    m = capped.MeshClock(capped.clamp(20), now=now)
    now.t += 600                                      # ten minutes of bring-up: not on the clock
    assert m.remaining_s() == 1200 and m.held_s() == 0 and not m.expired()
    assert "no node started" in m.summary()
    m.start()
    now.t += 300
    assert (m.remaining_s(), m.held_s()) == (900, 300)
    assert m.as_record()["started"] == "1970-01-01T00:26:40Z" and m.as_record()["cap_s"] == 1200


def test_a_node_started_later_lapses_no_later_than_the_others():
    now = Clock()
    m = capped.MeshClock(capped.clamp(20), now=now)
    m.start()
    first = m.node_ttl_s()
    now.t += 600
    assert first == 2700 and m.node_ttl_s() == 2100 and first - 600 == m.node_ttl_s()
    env = m.node_env({"PATH": "/bin"})
    assert env[capped.IDENTITY_TTL_ENV] == "2100"
    assert m.node_env({capped.IDENTITY_TTL_ENV: "900"})[capped.IDENTITY_TTL_ENV] == "900"   # an end already set


def test_the_watchdog_ends_the_mesh_at_the_deadline_and_tears_down():
    m = capped.MeshClock(capped.Cap(0, 0, False, "test cap"))
    fired = threading.Event()
    m.watchdog(fired.set).join(5)
    assert fired.is_set() and m.ended_by == "deadline"
    rec = m.as_record()
    assert rec["ended_by"] == "deadline" and rec["held_s"] >= 0
    assert "ended: deadline" in m.summary()


def test_a_mesh_that_ends_first_cancels_the_watchdog():
    m = capped.MeshClock(capped.clamp(20))
    fired = []
    t = m.watchdog(lambda: fired.append(1))
    m.end("done")
    t.join(1)
    assert not t.is_alive() and fired == [] and m.ended_by == "done"
    assert m.summary().startswith("mesh held 0 s of a 1200 s cap, ended: done")


def test_the_job_reads_the_minutes_resolve_published():
    assert capped.MeshClock.from_env({capped.DEADLINE_ENV: "35"}).cap.minutes == 35
    assert capped.MeshClock.from_env({}).cap.minutes == 20
