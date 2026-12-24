# The call stage: what is left

The card is `FSD/CSD/CSD-134-calls.md` §2.8. Delete a line in the commit that does it, and this file with the last one.

With `CIRIS_CALL_PREVIEW=<dir>` the tests `CallStagePreviewTest`, `CallPagePreviewTest` and `OverPictureContrastTest`
write every page and panel of a call there, to be looked at: on a window, on a phone, on its side and small, at twice the
text size, on both grounds, in English, German, Japanese and Arabic. The pictures stay out of the repository.

What is left needs a real device, more than one computer, or somebody's word:

1. How many pictures one device can show at once is not measured. Until it is, 9 on a computer and 6 on a phone are drawn
   (CSD-134 §2.8, "What a picture costs").
2. The call was not seen on a real phone. The notch, the system's bars and the keyboard are the ones a test sets; the ring
   over a call's stage under a phone's status bar cannot be drawn on a computer at all.
3. `marketing_call` and `marketing_photos` (`docs/filming.md`) still show the screen before this one: they are to be
   filmed again.
4. The pretend call (`CIRIS_TEST_PRETEND_CALL` beside `CIRIS_TEST_MODE`) opens on a computer only. A phone in test mode
   takes no such word yet.
