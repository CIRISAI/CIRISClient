# The call stage: what is left

The card is `FSD/CSD/CSD-134-calls.md` §2.8. Delete a line in the commit that does it, and this file
with the last one.

`CIRIS_CALL_PREVIEW=<dir>` makes `CallStagePreviewTest`, `CallPagePreviewTest` and `OverPictureContrastTest` write their
pictures there.

1. The pretend call has no way in yet: `PretendCallScreen` is not called by the app (`CIRIS_TEST_PRETEND_CALL`).
2. How many pictures one device can show at once is not measured.
3. Film `marketing_call` and `marketing_photos` again.
