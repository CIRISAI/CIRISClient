package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform

/**
 * A call of how many people this device shows the video of, this one counted: `video_people` in the join (CSD-134 §2.2). THE one place.
 * The smallest number in the call counts, and an app that says none counts as 2. It says as well that this app goes by `target_bps`.
 *
 * Four where a call of four was played on real devices (a Mac, an iPhone, an Android phone and a Linux laptop, 2026-12-27). A browser
 * never was in one, so it says 2, and a call with a browser in it carries video for two.
 */
fun videoPeople(on: Platform = getPlatform()): Int = when (on) {
    Platform.IOS -> 4
    Platform.ANDROID -> 4
    Platform.DESKTOP -> 4
    Platform.WEB -> 2
}
