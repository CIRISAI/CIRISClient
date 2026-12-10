package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable

/**
 * The system share sheet for a piece of text (CIRISClient#375): Android's chooser, iOS's activity sheet.
 *
 * Where there is no share sheet (desktop, web) [rememberTextShare] is null and the caller draws no Share
 * control at all: absent, not disabled. Copy is the way there.
 */
fun interface TextShare {
    /** Offer [text] to the share sheet. False when the sheet could not be opened. */
    fun share(text: String): Boolean
}

/** The share sheet on this platform, or null where there is none. */
@Composable
expect fun rememberTextShare(): TextShare?
