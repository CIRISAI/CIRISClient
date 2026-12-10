"""H2: every component to one exact identity, every form the workflow takes, every refusal named and shown red.
No network: every read is a fake, and an autouse fixture makes any real `gh` call or HTTP request fail the test."""

from __future__ import annotations

import hashlib
import json
import subprocess
import urllib.request

import pytest

from ciris_harness import components as c
from ciris_harness import run_record as rr

TAGS = {c.SERVER_REPO: [("v0.6.6", "aaaa0066"), ("v0.6.7", "bbbb0067"), ("test-0.6.8-0123abcd", "cccc0068")]}
RELEASES = {(c.SERVER_REPO, "v0.6.6"), (c.SERVER_REPO, "v0.6.7"), (c.SERVER_REPO, "test-0.6.8-0123abcd"),
            (c.CLIENT_REPO, "v0.6.6"), (c.CLIENT_REPO, "preview-0.6.7-rc1"), (c.AGENT_REPO, "v2.21.0-stable")}
LATEST = {c.SERVER_REPO: "v0.6.7", c.AGENT_REPO: "v2.21.0-stable"}
COMMITS = {(c.SERVER_REPO, "main"): "f" * 40, (c.CLIENT_REPO, "abc1234"): "abc1234" + "0" * 33,
           (c.EDGE_REPO, "1af9a23"): "1af9a23" + "e" * 33}
WHEEL = b"PK\x03\x04 not really a wheel"
WHEEL_SHA = hashlib.sha256(WHEEL).hexdigest()
WHEEL_URL = "https://example.invalid/ciris_server-0.6.7-py3-none-any.whl"
PYPI = {("ciris-server", "0.6.7"): {"info": {"version": "0.6.7"},
                                     "urls": [{"filename": "ciris_server-0.6.7-py3-none-any.whl",
                                               "digests": {"sha256": "1" * 64}}]},
        ("ciris-agent", "2.21.0"): {"info": {"version": "2.21.0", "requires_dist": ["ciris-server==0.6.7"]},
                                    "urls": []}}


@pytest.fixture(autouse=True)
def no_network(monkeypatch):
    def refuse(*a, **k):
        raise AssertionError(f"a test reached the network: {a[:1]}")
    monkeypatch.setattr(urllib.request, "urlopen", refuse)
    monkeypatch.setattr(subprocess, "run", refuse)


def commit(repo, ref):
    if (repo, ref) not in COMMITS:
        raise c.ResolveError(f"{repo} has no ref {ref}")
    return COMMITS[(repo, ref)]


READS = c.Reads(tags=lambda r: TAGS.get(r, []), is_release=lambda r, t: (r, t) in RELEASES,
                latest=lambda r: LATEST[r], commit=commit, pypi=lambda n, v: PYPI.get((n, v)),
                fetch=lambda u: WHEEL if u == WHEEL_URL else b"other bytes")
PINS = {"server": ("v0.6.7", "bbbb0067"), "client": ("0.6.6", "d" * 40)}


def one(name, spec, pins=PINS, **kw):
    return c.resolve_component(name, spec, READS, pins, **kw)


# ── each form ────────────────────────────────────────────────────────────────

def test_server_pin_is_the_release_at_the_pinned_commit():
    s = one("server", "pin")
    assert (s.status, s.version, s.source, s.commit, s.note) == (c.RESOLVED, "v0.6.7", c.PIN, "bbbb0067", "")
    assert s.detail["pypi"] == "0.6.7"


def test_server_pin_with_no_release_falls_back_to_latest_and_says_so():
    s = one("server", "pin", pins={"server": ("fix/x", "9999aaaa")})
    assert (s.version, s.source) == ("v0.6.7", c.LATEST_FALLBACK)
    assert "9999aaaa" in s.note and "fix/x" in s.note and "the consumer's pin" in s.note


def test_server_tag_and_candidate_are_inputs_checked_against_the_releases():
    assert one("server", "v0.6.6").version == "v0.6.6"
    cand = one("server", "test-0.6.8-0123abcd")
    assert (cand.form, cand.detail["candidate"], cand.detail["pypi"]) == ("candidate", True, "0.6.8")


def test_pypi_records_every_files_digest():
    s = one("server", "pypi:0.6.7")
    assert (s.version, s.source) == ("0.6.7", "pypi")
    assert s.detail["files"] == [{"filename": "ciris_server-0.6.7-py3-none-any.whl", "sha256": "1" * 64}]
    a = one("agent", "pypi:2.21.0")
    assert a.detail["server"] == "0.6.7"


def test_a_wheel_by_url_is_fetched_and_its_digest_checked():
    s = one("server", f"wheel:{WHEEL_URL}#sha256={WHEEL_SHA}")
    assert (s.version, s.detail["sha256"], s.detail["filename"]) == ("0.6.7", WHEEL_SHA,
                                                                     "ciris_server-0.6.7-py3-none-any.whl")


def test_build_resolves_a_ref_to_a_commit_and_dot_to_the_consumer():
    s = one("server", "build:main")
    assert (s.commit, s.detail["needs_build"], s.source) == ("f" * 40, True, "build")
    me = one("server", "build:.", consumer_commit="1" * 40)
    assert (me.commit, me.detail["repo"]) == ("1" * 40, "consumer")


def test_agent_none_pin_and_tag():
    assert one("agent", "none").status == c.UNUSED
    p = one("agent", "pin")
    assert (p.version, p.source, p.detail["pypi"], p.detail["server"]) == ("v2.21.0-stable", c.AGENT_LATEST,
                                                                         "2.21.0", "0.6.7")
    assert one("agent", "2.21.0").version == "v2.21.0-stable"        # the PyPI spelling, one tag spelling out


def test_client_pin_tag_preview_and_sha():
    assert (one("client", "pin").commit, one("client", "pin").source) == ("d" * 40, c.PIN)
    assert one("client", "v0.6.6").version == "v0.6.6"
    assert one("client", "preview-0.6.7-rc1").form == "preview"
    assert one("client", "sha:abc1234").commit.startswith("abc1234")


def test_edge_pin_is_the_servers_and_a_rev_is_unimplemented_by_name():
    assert "identity is the server's" in one("edge", "pin").note
    e = one("edge", "1af9a23")
    assert (e.status, e.commit[:7], e.form) == (c.UNIMPLEMENTED, "1af9a23", "edge")
    assert "Cargo [patch]" in e.note and "H14" in e.note
    assert one("edge", "edge:1af9a23").status == c.UNIMPLEMENTED


def test_resolve_all_names_unused_components_without_reading_them():
    calls = []
    reads = c.Reads(tags=lambda r: calls.append(r) or [], is_release=lambda r, t: False, latest=lambda r: "",
                    commit=commit, pypi=lambda n, v: None, fetch=lambda u: b"")
    got = c.resolve_all({"server": "pin", "client": "pin"}, reads, PINS, used=("edge",))
    assert [got[n].status for n in c.COMPONENTS] == [c.UNUSED, c.UNUSED, c.UNUSED, c.RESOLVED] and calls == []


def test_an_edge_rev_with_a_server_that_is_not_built_says_what_it_also_needs():
    got = c.resolve_all({"server": "v0.6.7", "agent": "none", "client": "none", "edge": "1af9a23"}, READS, PINS)
    assert got["edge"].status == c.UNIMPLEMENTED and "also needs `server: build:<ref>`" in got["edge"].note


# ── refusals, each named ─────────────────────────────────────────────────────

@pytest.mark.parametrize("name, spec, want", [
    ("server", "none", "not a form server takes"),
    ("server", "0.6.7", "not a form server takes"),
    ("server", "latest", "not a form server takes"),
    ("server", "preview-x", "not a form server takes"),
    ("client", "test-0.6.8-0123abcd", "not a form client takes"),
    ("edge", "v0.6.7", "not a form edge takes"),
    ("gpu", "pin", "unknown component 'gpu'"),
    ("server", "v0.6.5", "'v0.6.5' is not a CIRISAI/CIRISServer release"),
    ("server", "pypi:0.6.9", r"ciris-server==0.6.9 is not on PyPI"),
    ("server", "pypi:latest", r"pypi: takes an exact version"),
    ("server", f"wheel:{WHEEL_URL}#sha256={'0' * 64}", r"has sha256 [0-9a-f]{64}, not the 0{64}"),
    ("server", f"wheel:http://x/ciris_server-0.6.7-py3-none-any.whl#sha256={WHEEL_SHA}", "a wheel URL is https://"),
    ("server", f"wheel:{WHEEL_URL}", r"<url>#sha256=<64 lower-case hex>"),
    ("server", f"wheel:https://x/server.tar.gz#sha256={WHEEL_SHA}", "is not a wheel file name"),
    ("server", "build:no such", "build: takes a ref"),
    ("server", "build:nope", "has no ref nope"),
    ("server", "build:.", r"build:\. names the consumer's own commit, and none was given"),
    ("client", "sha:XYZ", "sha: takes 7 to 40 lower-case hex"),
    ("client", "preview-0.6.9", "is not a CIRISAI/CIRISClient release"),
    ("agent", "2.20.0", r"ciris-agent==2.20.0 .* is not on PyPI"),
    ("edge", "edge:deadbee", "edge 'edge:deadbee': .*has no ref deadbee"),
])
def test_every_refusal_is_named(name, spec, want):
    with pytest.raises(c.ResolveError, match=want):
        one(name, spec)


def test_client_pin_with_nothing_recorded_is_refused_by_name():
    with pytest.raises(c.ResolveError, match="client `pin` needs the consumer to record a client commit"):
        one("client", "pin", pins={})


def test_server_pin_with_nothing_recorded_is_refused_by_name():
    with pytest.raises(c.ResolveError, match="the consumer's pin records no CIRISServer commit"):
        one("server", "pin", pins={})


# ── into the record ──────────────────────────────────────────────────────────

def test_every_identity_goes_in_the_run_record(tmp_path, monkeypatch):
    got = c.resolve_all({"server": "pin", "agent": "pypi:2.21.0", "client": "none", "edge": "pin"}, READS, PINS)
    rec = rr.Recorder("resolve", {})
    rec.components(got)
    out = json.loads(rec.write(tmp_path / "r.json").read_text(encoding="utf-8"))
    assert set(out["components"]) == set(c.COMPONENTS)
    assert out["components"]["server"]["version"] == "v0.6.7"
    assert out["components"]["agent"]["detail"]["server"] == "0.6.7"


def test_a_later_jobs_record_carries_the_identities_from_the_environment(tmp_path, monkeypatch):
    ident = c.identities(c.resolve_all({"server": "v0.6.7", "agent": "none", "client": "none"}, READS, PINS))
    monkeypatch.setenv(c.ENV, json.dumps(ident))
    out = json.loads(rr.Recorder("run", {}).write(tmp_path / "r.json").read_text(encoding="utf-8"))
    assert out["components"] == ident
    monkeypatch.setenv(c.ENV, "{not json")
    assert rr.Recorder("run", {}).doc["components"] == {"error": "$HARNESS_COMPONENTS is not JSON"}


def test_the_command_line_prints_identities(monkeypatch, capsys):
    monkeypatch.setattr(c, "Reads", lambda: READS)
    assert c.main(["server=v0.6.7", "agent=none", "client=none", "--json"]) == 0
    assert json.loads(capsys.readouterr().out)["server"]["version"] == "v0.6.7"
    assert c.main(["server=0.6.7"]) == 1
    assert "not a form server takes" in capsys.readouterr().err
