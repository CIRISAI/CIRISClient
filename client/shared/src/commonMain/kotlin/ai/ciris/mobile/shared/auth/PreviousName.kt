package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.platform.SecureStorage

/**
 * THE NAME THAT LEADS BACK TO THE SAME CIRIS ID AFTER START OVER (CSD-039 section 1.1, CSD-083).
 *
 * Start over keeps the person's key on the device, under an alias the node makes from the name typed at setup. The same
 * name in the next setup finds that key again; another one makes a new CIRIS ID, and the people who know the old one
 * see a stranger. So the name goes with the Start over to the next setup, once.
 *
 * [leads]: the key was made under this name. False where the app knows only the name shown today, which may have been
 * changed since, or where the key came from a folder or a token: such a name is filled in, and nothing is said about it.
 */
data class PreviousName(val name: String, val leads: Boolean) {
    fun stored(): String = (if (leads) "setup" else "shown") + "\n" + name

    companion object {
        /** The name of this setup, kept while CIRIS is set up here. */
        const val SETUP_KEY = "setup_name_typed"

        /** The name for the next setup: from Start over until that setup ends. */
        const val NEXT_KEY = "setup_name_before"

        fun of(stored: String?): PreviousName? {
            val parts = stored?.split("\n", limit = 2) ?: return null
            val name = parts.getOrNull(1)?.trim().orEmpty()
            return if (name.isEmpty()) null else PreviousName(name, leads = parts[0] == "setup")
        }

        /**
         * What Start over takes along, asked before anything is forgotten: the name typed at setup; for a setup made by
         * an older app, the one it kept beside the CIRIS ID, which a later change of name never touched; else the name
         * shown now.
         */
        suspend fun atStartOver(store: AppStore): PreviousName? =
            of(store.get(SETUP_KEY))
                ?: store.get(PersonNames.OWN_STORE_KEY)?.split("\n", limit = 2)?.getOrNull(1)?.trim()
                    ?.takeIf { it.isNotEmpty() }?.let { PreviousName(it, leads = true) }
                ?: PersonNames.anyOwn()?.let { PreviousName(it, leads = false) }
    }
}

/**
 * The alias the node files a key under for [name] (CIRISServer `slug_alias`): ASCII letters in lower case and digits, one
 * dash for each run of anything else, none at the ends. Empty for a name without any (Анна, 花子): the node then uses a name
 * of its own, the same for every such name.
 */
fun aliasOf(name: String): String = buildString {
    for (c in name.trim()) {
        if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9') append(c.lowercaseChar())
        else if (isNotEmpty() && last() != '-') append('-')
    }
}.trimEnd('-')

const val NAME_KEEPS_ID = "mobile.setup_you_name_before"
const val NAME_MAKES_NEW_ID = "mobile.setup_you_name_before_changed"

/**
 * The line under the name field, or null for none. Only what the app knows is said: with no name from before, a blank
 * field, or a name whose alias is empty, it cannot know which CIRIS ID comes of it.
 */
fun previousNameLine(before: PreviousName?, name: String): String? {
    if (before == null || !before.leads || name.isBlank()) return null
    val was = aliasOf(before.name)
    return when {
        was.isEmpty() -> null
        aliasOf(name) == was -> NAME_KEEPS_ID
        else -> NAME_MAKES_NEW_ID
    }
}

/** Where the next setup finds the name, and lets it go. */
interface PreviousNameStore {
    suspend fun load(): PreviousName?
    suspend fun clear()

    companion object {
        /** [here]: is the CIRIS being set up the one on this device? The name says nothing about another one's keys. */
        fun stored(storage: SecureStorage, here: () -> Boolean): PreviousNameStore = object : PreviousNameStore {
            override suspend fun load(): PreviousName? =
                if (here()) PreviousName.of(storage.get(PreviousName.NEXT_KEY).getOrNull()) else null
            override suspend fun clear() { if (here()) storage.delete(PreviousName.NEXT_KEY) }
        }
    }
}
