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
 * 2.0.21) puts no group around it. When the flow arrives, Compose gives the new read the place of the next read of the
 * page, and every value after it is handed the one before. ChatScreen did that with a room's pictures: on an iPhone the
 * line over the field, a text, was handed kotlin.collections.EmptyMap, and the app ended with a SIGSEGV as soon as the
 * chat's data arrived (2 of 2 times, 2026-12-24, tree 9c5154e0d; both crash reports show the same address in EmptyMap).
 *
 * This is always called, so it always has its place, and [key] begins anew where the flow is another one.
 */
@Composable
fun <T> StateFlow<T>?.readOr(none: T): T = key(this) { if (this == null) none else collectAsState().value }
