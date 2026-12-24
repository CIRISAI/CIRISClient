# The call stage: what is left

The card is `FSD/CSD/CSD-134-calls.md` §2.8. This list is the review of the first pictures and the next steps. Delete a
line in the commit that does it, and this file with the last one.

## Looked at on 2026-12-24

All 30 pictures of `CallStagePreviewTest` were drawn on Linux and looked at. The ten points of the first review hold, in
English. What that round found is fixed:

- The tiles without a size were real, on every page: `CirisTheme` round the stop filled the page, because it measures the
  page for the layout band. A part of a page takes `CirisThemePart`.
- At 200 % text the notice ran over the page buttons. It now leaves room for a row of pictures; its words scroll, its act
  stays in sight.
- "Stop everything" was 34 by 30 dp to press on a phone, in the whole app. It is 48 by 48 now, and looks the same.
- "Reconnecting…" covered the initials in a small tile, and one's own name stood behind the controls when alone.

Still weak: at 200 % on a phone a call of five shows one face a page, and alone one's own name is dim under the shade.

## The next set of pictures, with the real screen

- before the call, ringing out, the incoming ring, after the call
- German and Japanese words on a phone (needs the 28 languages, or a stand-in for the preview)
- the People, Chat and More panels, on a window and on a phone
- the light theme around the stage

`CIRIS_CALL_PREVIEW=<dir>` makes `CallStagePreviewTest` write its pictures there. The real screen needs a view model with
a transport of the test's own, as `CallViewModelTest` has one.

## Then

1. Close the gaps in the card that the code has closed (`csd:code_gaps`), add `CallStage.kt` to `csd:view` `kotlin:`, take
   `opt_call_save_mine` out of `was:`, and give `tile`, `layout` and the panels the tags the code draws. Regenerate: the
   TLA+ module, the cases, the roster, the status page.
2. The card says "Camera on" for the control; it is "Start video" now.
3. The new words in 28 languages, by hand. `mobile.call_member_left`, `_backgrounded`, `_removed` and `_lost` change to a
   sentence with `{who}` in all 29: until then the line still says "Someone left the call."
4. Tests still to write: `StageDirector`, `CallVideo.setDrawn`, `OverPictureContrastTest` (named in `OverPicture.kt`), and
   the size of `CIRISApp`'s methods on Android (`packaging/check_method_size.py`).
5. The pretend call has no way in yet: `PretendCallScreen` is not called by the app (`CIRIS_TEST_PRETEND_CALL`).
6. How many pictures one device can show at once is not measured.
7. Film `marketing_call` and `marketing_photos` again. The overlay `video_call.yaml` names gaps that will have closed.
