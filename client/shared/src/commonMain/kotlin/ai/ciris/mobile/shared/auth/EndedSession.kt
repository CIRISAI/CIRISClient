package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.ScreenResume
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.screens.graph.CellVizConfigStore

/**
 * How the app looks on this device. Start over keeps these: the same person goes on using it. Everything else this app
 * keeps for a home belongs to the setup or the session that ended: the session and remember tokens, how the person
 * signed in, whether sign-in is asked every time, their name, the AI provider's key and choices, the answer to "local
 * communities near you", the approvals already announced, the servers connected to. One thing of theirs goes along to the
 * next setup and no further: the name that leads back to the same CIRIS ID ([PreviousName]).
 */
internal val KEPT_THROUGH_START_OVER: List<String> = listOf(
    LocalizationManager.PREF_KEY_LANGUAGE, "color_theme", "brightness_preference", "live_background_enabled", "force_classic_viz",
) + CellVizConfigStore.ALL_KEYS

/** What [forgetEndedSession] needs of the secure storage. */
interface AppStore {
    suspend fun get(key: String): String?
    suspend fun save(key: String, value: String)
    suspend fun clear()
}

fun SecureStorage.asAppStore(): AppStore {
    val storage = this
    return object : AppStore {
        override suspend fun get(key: String): String? = storage.get(key).getOrNull()
        override suspend fun save(key: String, value: String) { storage.save(key, value) }
        override suspend fun clear() { storage.clear() }
    }
}

/**
 * FORGET THE SETUP AND THE SESSION THAT ENDED (CSD-039 section 1.1, CIRISClient#643): the one function Start over, Erase
 * everything and both doors of the sign-in screen's erase share. The node clears its own home and never what this app
 * keeps. A list of what goes would miss the next key somebody adds, so everything goes and the few that stay are named;
 * with [everything] none stays, and the lines of the app's log still in memory go too.
 *
 * What the app holds in memory ends with its session ([ai.ciris.mobile.shared.AppSessions]); here go the values the
 * process keeps outside it.
 */
suspend fun forgetEndedSession(store: AppStore, everything: Boolean) {
    val kept = if (everything) emptyList() else KEPT_THROUGH_START_OVER.mapNotNull { k -> store.get(k)?.let { k to it } }
    val name = if (everything) null else PreviousName.atStartOver(store)
    store.clear()
    for ((k, v) in kept) store.save(k, v)
    if (name != null) store.save(PreviousName.NEXT_KEY, name.stored())
    PersonNames.forgetAll()
    ScreenResume.held = null
    if (everything) DebugLogBuffer.clear()
}
