# The call stage: what is left

The card is `FSD/CSD/CSD-134-calls.md` §2.8. Delete a line in the commit that does it, and this file with the last one.

With `CIRIS_CALL_PREVIEW=<dir>` the tests `CallStagePreviewTest`, `CallPagePreviewTest` and `OverPictureContrastTest`
write every page and panel of a call there, to be looked at: on a window, on a phone, on its side and small, at twice the
text size, on both grounds, in English, German, Japanese and Arabic. The pictures stay out of the repository.

What is left needs a real device or more than one computer:

1. How many pictures one device can show at once is not measured, so the app sets no limit (CSD-134 §2.8, "What a picture
   costs"). Today's node carries video between two people, so none is reached. It is needed before a node carries more.
2. The call was not seen on a real phone. The keyboard is one that a test sets; the notch and the system's bars are in no
   test, since a computer has none.
3. Film `marketing_call` and `marketing_photos` again (`docs/filming.md`): the clips show the screen before this one.
4. The pretend call (`CIRIS_TEST_PRETEND_CALL` beside `CIRIS_TEST_MODE`) opens on a computer only: a phone in test mode
   does not read it.
