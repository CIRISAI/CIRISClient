"""The marketing scenes' media and the other person's app: the manifest, the fetch and the scene's timing.

No network, no app and no real ffmpeg. Each rule is shown to refuse a planted break."""
from __future__ import annotations

import copy
import hashlib
import json
import subprocess
import wave
from pathlib import Path

import pytest
import yaml

from testing.gate import film_local, host_adapters, marketing_media as mm, task_seed, two_apps

ROOT = Path(__file__).resolve().parents[1]
JOURNEYS = ROOT / "testing/gate/case_overlays/destinations/video_call.yaml"
CLEAN_JPEG = b"\xff\xd8" + b"\xff\xe0\x00\x10JFIF\x00" + bytes(9) + b"\xff\xda\x00\x02data\xff\xd9"
GPS_JPEG = b"\xff\xd8" + b"\xff\xe1\x00\x0cExif\x00\x00GPS!" + CLEAN_JPEG[2:]


@pytest.fixture
def doc():
    return mm.load()


def _item(doc, name):
    return next(i for i in doc["items"] if i["id"] == name)


# ─── the manifest ────────────────────────────────────────────────────────────

def test_the_manifest_is_whole(doc):
    assert mm.problems(doc) == []


@pytest.mark.parametrize("field", mm.FIELDS[1:])
def test_an_item_without_a_field_is_refused(doc, field):
    del _item(doc, "call_man")[field]
    assert any(field in p for p in mm.problems(doc))


@pytest.mark.parametrize("change, says", [
    (lambda i: i.update(license="Mixkit Restricted License"), "licence"),
    (lambda i: i.update(sha256="abc"), "sha256"),
    (lambda i: i.update(url="https://example.org/a.mp4"), "url is not on"),
    (lambda i: i["convert"].update(size=[641, 360]), "even sides"),
    (lambda i: i["convert"].update(eq="brightness=0.1"), "cut, scaled and looped, and nothing else"),
])
def test_a_broken_clip_is_refused_by_name(doc, change, says):
    change(_item(doc, "call_man"))
    assert any(p.startswith("call_man") and says in p for p in mm.problems(doc))


def test_no_sound_but_silence_is_made(doc):
    next(m for m in doc["made"] if m["id"] == "silence")["make"]["voice"] = "hello"
    assert any("silence" in p for p in mm.problems(doc))


def test_no_media_file_is_committed():
    """By name: neither an item's id nor its file's, in any form a camera, a phone or the fetch script would give it."""
    doc = mm.load()
    names = [n for i in doc["items"] for n in (i["id"], Path(i["url"]).stem)] + [m["id"] for m in doc["made"]]
    got = subprocess.run(["git", "ls-files"], cwd=ROOT, capture_output=True, text=True).stdout.splitlines()
    assert [f for f in got if Path(f).suffix in (".y4m", ".mp4", ".mov", ".webm", ".wav", ".pcm", ".jpg", ".jpeg", ".png")
            and any(Path(f).name.startswith(n) for n in names)] == []


def test_the_cache_is_never_inside_the_repository(monkeypatch):
    with pytest.raises(mm.MediaError, match="inside the repository"):
        mm.cache_dir(str(ROOT / "testing" / "media"))
    monkeypatch.setenv(mm.CACHE_ENV, str(ROOT))
    with pytest.raises(mm.MediaError, match="inside the repository"):
        mm.cache_dir()


# ─── the source ──────────────────────────────────────────────────────────────

def test_a_restricted_page_is_refused_before_its_file_is_asked_for(doc, tmp_path):
    asked = []

    def get(url):
        asked.append(url)
        return b'<div data-license="videoRestricted">'
    with pytest.raises(mm.MediaError, match="videoRestricted"):
        mm.download(_item(doc, "call_man"), tmp_path, get)
    assert asked == [_item(doc, "call_man")["page"]] and not list(tmp_path.iterdir())


@pytest.mark.parametrize("page", [b"<html>", b'<i data-license="videoFree"><i data-license="videoRestricted">'])
def test_a_page_that_does_not_say_free_and_only_free_is_refused(doc, page):
    with pytest.raises(mm.MediaError, match="not videoFree"):
        mm.check_license(_item(doc, "call_man"), lambda url: page)


def test_commons_must_still_say_cc0(doc):
    def says(name):
        return json.dumps({"query": {"pages": {"1": {"imageinfo": [
            {"extmetadata": {"LicenseShortName": {"value": name}}}]}}}}).encode()
    mm.check_license(_item(doc, "cat_nap"), lambda url: says("CC0"))
    with pytest.raises(mm.MediaError, match="CC BY-SA"):
        mm.check_license(_item(doc, "cat_nap"), lambda url: says("CC BY-SA 4.0"))


def test_another_file_than_the_manifest_s_is_refused_and_not_kept(doc, tmp_path):
    get = lambda url: b'data-license="videoFree"' if "free-stock" in url else b"another film"  # noqa: E731
    with pytest.raises(mm.MediaError, match="sha256"):
        mm.download(_item(doc, "call_man"), tmp_path, get)
    assert not list(tmp_path.iterdir())


# ─── the conversion ──────────────────────────────────────────────────────────

def _prepare(doc, name, tmp_path, writes: bytes):
    """prepare() with the item's file planted and an ffmpeg that writes `writes`."""
    data = b"the original"
    _item(doc, name)["sha256"] = hashlib.sha256(data).hexdigest()
    ran = []

    def sh(cmd, **kw):
        ran.append(cmd)
        Path(cmd[-1]).write_bytes(writes)
        return subprocess.CompletedProcess(cmd, 0, "", "")

    def get(url):
        if "api.php" in url:
            return b'{"query":{"pages":{"1":{"imageinfo":[{"extmetadata":{"LicenseShortName":{"value":"CC0"}}}]}}}}'
        return b'data-license="videoFree"' if "free-stock" in url else data
    return mm.prepare([name], tmp_path, doc=doc, get=get, sh=sh, ffmpeg="ffmpeg", log=lambda *_: None), ran


def test_a_photograph_that_kept_its_metadata_is_refused(doc, tmp_path):
    with pytest.raises(mm.MediaError, match="still carries"):
        _prepare(doc, "cat_nap", tmp_path, GPS_JPEG)
    assert not list((tmp_path / "ready").iterdir())


def test_a_clean_photograph_is_kept_and_made_once(doc, tmp_path):
    paths, ran = _prepare(doc, "cat_nap", tmp_path, CLEAN_JPEG)
    assert paths["cat_nap"].read_bytes() == CLEAN_JPEG and "-map_metadata" in ran[0]
    assert _prepare(doc, "cat_nap", tmp_path, CLEAN_JPEG)[1] == []


def test_a_clip_is_cut_scaled_and_looped_and_has_no_sound(doc, tmp_path):
    _, ran = _prepare(doc, "call_woman", tmp_path, b"YUV4MPEG2")
    graph = ran[0][ran[0].index("-filter_complex") + 1]
    import re
    assert set(re.findall(r"[\];,](\w+)=", graph)) == {"fps", "scale", "setsar", "concat"} and "-an" in ran[0]
    assert ran[0].count("-i") == len(_item(doc, "call_woman")["convert"]["play"])


def test_the_microphone_s_file_is_silent_and_in_the_app_s_format(doc, tmp_path):
    with wave.open(str(mm.prepare(["silence"], tmp_path, log=lambda *_: None)["silence"])) as w:
        assert (w.getnchannels(), w.getsampwidth(), w.getframerate()) == (1, 2, 48000)
        assert set(w.readframes(w.getnframes())) == {0}


# ─── the scene ───────────────────────────────────────────────────────────────

@pytest.mark.parametrize("spec, journey", [("marketing_call", "video_call_with_person"),
                                           ("marketing_photos", "photos_shown_in_call")])
def test_each_scene_names_a_journey_whose_seed_the_host_can_make(spec, journey):
    assert film_local.journey_of(spec)[1:] == ("app", journey)
    seeds = yaml.safe_load(JOURNEYS.read_text(encoding="utf-8"))["destinations"][journey]["seed"]
    assert task_seed.check(seeds) == []


@pytest.mark.parametrize("change, says", [
    (lambda a: a["media"].update(camera="somebody"), "no 'somebody'"),
    (lambda a: a["media"].pop("screen"), "show_screen needs"),
    (lambda a: a["does"].append({"praise": {}}), "praise"),
    (lambda a: a.update(hold={"press": "x"}), "app.hold"),
])
def test_a_broken_part_is_refused_before_anything_starts(change, says):
    doc = yaml.safe_load(JOURNEYS.read_text(encoding="utf-8"))
    seeds = copy.deepcopy(doc["destinations"]["photos_shown_in_call"]["seed"])
    change(seeds[0]["peer_contact"]["app"])
    assert any(says in p for p in task_seed.check(seeds))


class _App:
    """The other person's app: draws `tags`, and remembers what was pressed."""
    def __init__(self, tags):
        self.now, self.pressed = set(tags), []

    def tags(self):
        return self.now

    def click(self, tag):
        self.pressed.append(tag)


def _person(tags, **kw):
    slept = []
    p = two_apps.OtherPerson(app=None, name="Sam", log=lambda *_: None, sleep=slept.append, **kw)
    p.drv = _App(tags)
    return p, slept


def test_the_leg_hangs_up_only_after_the_other_person_is_done():
    p, slept = _person({"btn_call_answer_r1", "media_call_video_7"}, does=[{"answer": {"after_s": 2}}],
                       hold={"press": "btn_call_leave", "after_s": 10})
    p.before_press("btn_call_mute")
    assert slept == []                                     # another press is not held
    p.play()
    p.before_press("btn_call_leave")
    assert p.drv.pressed == ["btn_call_answer_r1"] and slept == [2, 10.0]


def test_a_part_that_failed_stops_the_leg_with_its_words():
    p, _ = _person(set(), does=[{"answer": {}}], hold={"press": "btn_call_leave", "after_s": 1}, step_s=0.0)
    p.play()
    with pytest.raises(two_apps.PartFailed, match="btn_call_answer"):
        p.before_press("btn_call_leave")


def test_the_host_s_screen_asks_the_people_on_stage(monkeypatch):
    asked = []
    monkeypatch.setattr(two_apps, "ON_STAGE", [type("P", (), {"before_press": lambda self, t: asked.append(t)})()])
    screen = host_adapters.screen("http://127.0.0.1:1")
    screen._call = lambda *a: {}
    screen.click("btn_call_leave")
    assert asked == ["btn_call_leave"]


def test_a_test_app_never_reaches_the_person_s_own_home_or_node(tmp_path, monkeypatch):
    monkeypatch.setenv("CIRIS_HOME", "/somebody/ciris")
    monkeypatch.setenv("CIRIS_API_URL", "http://127.0.0.1:8080")
    env = two_apps.DesktopApp(tmp_path / "a.jar", "http://127.0.0.1:5/", tmp_path).env()
    assert env["CIRIS_HOME"] == str(tmp_path / "home") and "CIRIS_API_URL" not in env
    first = Path(env["PATH"].split(":")[0]) / "ciris-server"
    assert subprocess.run([str(first)], capture_output=True).returncode == 1
