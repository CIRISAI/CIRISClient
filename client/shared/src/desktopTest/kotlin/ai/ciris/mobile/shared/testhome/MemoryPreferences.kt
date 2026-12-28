package ai.ciris.mobile.shared.testhome

import java.util.concurrent.ConcurrentHashMap
import java.util.prefs.AbstractPreferences
import java.util.prefs.Preferences
import java.util.prefs.PreferencesFactory

/** A preferences node that is only in this process, and gone with it. */
class MemoryPreferences(parent: MemoryPreferences? = null, name: String = "") : AbstractPreferences(parent, name) {
    private val held = ConcurrentHashMap<String, String>()

    override fun putSpi(key: String, value: String) { held[key] = value }
    override fun getSpi(key: String): String? = held[key]
    override fun removeSpi(key: String) { held.remove(key) }
    override fun removeNodeSpi() = held.clear()
    override fun keysSpi(): Array<String> = held.keys.toTypedArray()
    // The nodes made in this process are known to AbstractPreferences, and there are no others.
    override fun childrenNamesSpi(): Array<String> = emptyArray()
    override fun childSpi(name: String): AbstractPreferences = MemoryPreferences(this, name)
    override fun syncSpi() = Unit
    override fun flushSpi() = Unit
}

/**
 * What `java.util.prefs` is in the desktop tests (`client/shared/build.gradle.kts` names this class): the store of the
 * person whose computer runs the tests is never opened. A home of its own isn't enough for that: every run would leave
 * one more node behind in it.
 */
class MemoryPreferencesFactory : PreferencesFactory {
    override fun userRoot(): Preferences = user
    override fun systemRoot(): Preferences = system

    private companion object {
        val user = MemoryPreferences()
        val system = MemoryPreferences()
    }
}
