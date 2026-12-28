"""The filmed scenes' own parts, without an app: who is in the group, whose footage they play, and how the leg's person
looks through the photographs of a chat."""

from __future__ import annotations

from types import SimpleNamespace

import pytest

from testing.gate import film_group, marketing_media, two_apps


class Leg:
    """An app that draws `photos` photographs and opens the one that is pressed."""

    def __init__(self, photos: int) -> None:
        self.photos, self.open, self.pressed = photos, False, []

    def tags(self):
        out = {f"media_chat_picture.{i}" for i in range(self.photos)}
        return out | ({"media_chat_picture_whole.x", "btn_chat_picture_next"} if self.open else set())

    def tree(self):
        # The last one drawn is the first one read: the order is by place, and not by the list's.
        return [SimpleNamespace(test_tag=f"media_chat_picture.{i}", y=i // 2, x=i % 2) for i in reversed(range(self.photos))]

    def click(self, tag: str) -> None:
        self.pressed.append(tag)
        self.open = tag != "btn_chat_picture_close"


def look(leg: Leg, photos: int) -> two_apps.Look:
    return two_apps.Look(leg, photos, log=lambda *_: None, sleep=lambda _: None, step_s=0.05)


def test_the_photographs_are_looked_through_from_the_first_one_once():
    leg = Leg(4)
    person = look(leg, 4)
    person.before_press("btn_elsewhere")
    assert leg.pressed == []
    person.before_press("input_chat_body")
    person.before_press("input_chat_body")
    assert leg.pressed == ["media_chat_picture.0", *["btn_chat_picture_next"] * 3, "btn_chat_picture_close"]


def test_a_photograph_that_never_comes_stops_the_scene():
    with pytest.raises(two_apps.PartFailed, match="4 photographs"):
        look(Leg(3), 4).before_press("input_chat_body")


def test_everybody_in_the_group_plays_footage_the_manifest_names():
    doc = marketing_media.load()
    ids = {i["id"] for i in doc["items"]} | {m["id"] for m in doc["made"]}
    cameras = [camera for _, camera in film_group.CAST]
    photos = {w["photo"] for _, _, w in film_group.LIVE if isinstance(w, dict)}
    assert len(set(cameras)) == 4
    assert {*cameras, *photos, film_group.SCREEN} <= ids
