package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable

/** No share sheet in the web build: Share is absent and Copy is the way. */
@Composable
actual fun rememberTextShare(): TextShare? = null
