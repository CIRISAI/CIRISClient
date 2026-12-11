"""Both candidate spellings the server uses resolve the same way (candidate-0.6.8-c1, 2026-12-10)."""
from ciris_harness import components as c


def test_both_candidate_spellings():
    for tag, ver in (("candidate-0.6.8-c1", "0.6.8"), ("test-0.6.0-ab12cd34", "0.6.0")):
        r = c.Resolution(tag, c.INPUT, "", "")
        assert r.candidate and r.pypi == ver


def test_near_misses_are_not_candidates():
    for tag in ("candidate-0.6.8", "candidate-0.6.8-cx", "candidate-0.6-c1", "test-0.6.0-xyz"):
        assert not c.CANDIDATE_RE.match(tag)
