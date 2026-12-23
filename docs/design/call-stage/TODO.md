# The call stage: what is left

The card is `FSD/CSD/CSD-134-calls.md` §2.8. This list is the review of the first pictures and the next steps. Delete a
line in the commit that does it, and this file with the last one.

## Seen on the first pictures

"Written" means the code is there and no picture of it has been looked at yet.

| | What | State |
|---|---|---|
| 1 | On a phone the six controls stand in one row at 360 dp at normal text. Their height is taken first; the strip, one's own picture and the page buttons end above them. At 200 % text two rows are fine, and Leave never stands alone over a tile | written, not looked at |
| 2 | Words that say the act: "Stop video" and "Start video". Under the icon "Share"; a screen reader hears "Share screen" | written; English only |
| 3 | "12:40 · 5 people", not "12:40 · 5" | written |
| 4 | The notice: about two lines at normal text, its act under it where narrow. It pushes the grid or the strip down and never covers a face, except on the one full picture. At 200 %: full width, act below, scrolls, never over the controls or the top line | written, not looked at |
| 5 | "Stop everything" is on every picture, at the end of the top line, and can be read on any picture | written (`LocalShellStage`); the preview does not draw it yet: pass `stop` to `CallStage` in `CallStagePreviewTest` |
| 6 | The page buttons stand between the grid and the controls | written, not looked at |
| 7 | The sharing mark is part of the top area; it and the notice never overlap | written, not looked at |
| 8 | The words under the icons were in the monospace face | written |
| 9 | In small tiles the name covered the initials | written, not looked at |
| 10 | A last row that is not full stands in the middle | written, not looked at |

**One test is red:** `CallStagePreviewTest`, at `desk-2`: `btn_call_pin.pretend-000` is reported 0 by 0. The stage takes
the height of its top line and controls after the first frame, and a tile is laid out again then. Either the test reads
too early, or the tile really has no size: find out which before changing the check.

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
