package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import kotlinx.coroutines.flow.StateFlow

/**
 * What this flow holds, or [none] where there is no flow (yet). THE way to read a flow that may be missing:
 * `pics?.stands.readOr(emptyMap())`, never `pics?.stands?.collectAsState()?.value` (`client/tools/check_safe_call_reads.py`).
 *
 * After `?.` the read runs only where the flow is there, and in some of these expressions the Compose compiler (Kotlin
 * 2.0.21) puts no group around it. When the flow arrives, the new read takes the place of the page's next one, that one
 * the place of the one after it, and so on. A part of the page that is drawn a moment later still holds the old places.
 * Opening a chat did that with the room's pictures, in ChatScreen. Seen on the iOS simulator, 2026-12-25, tree 9c5154e0d:
 * the state of the line over the field (a text) got the pictures' `{}`, the page's body still read it, and the app ended
 * with a SIGSEGV in LocalizationManager.resolveKey. Not each time: 3 of 7 openings. With an unconditional read, 0 of 5.
 *
 * This is always called, so it always has its place, and [key] begins anew where the flow is another one.
 */
@Composable
fun <T> StateFlow<T>?.readOr(none: T): T = key(this) { if (this == null) none else collectAsState().value }
