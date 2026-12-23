package ai.ciris.mobile.shared.models.chat

/** `unopened_reason` of an item held behind a moderator's notice. */
const val WITHHELD_BY_MODERATION = "withheld_by_moderation"

/** `unopened_reason` of an item held while this device's node still checks a moderator's flag (server 0.7.7). */
const val MODERATION_UNDECIDED = "moderation_undecided"

/**
 * What a held message or file says: a bundle [key] and, where the sentence names what the flag calls the item, the
 * placeholder [param] with the bundle key of that word. The class is an id and is never drawn.
 */
data class HeldWords(val key: String, val param: String? = null, val wordKey: String? = null) {
    /** The sentence, through [tr] (a key and its parameters to words). */
    inline fun sentence(tr: (String, Map<String, String>) -> String): String =
        if (param == null || wordKey == null) tr(key, emptyMap()) else tr(key, mapOf(param to tr(wordKey, emptyMap())))
}

/** The bundle key of a content class's word, or null for a class this client has no word for. */
fun contentClassWordKey(contentClass: String?): String? = when (contentClass) {
    "infohazard" -> "mobile.moderation_flag_infohazard"
    "reported" -> "mobile.moderation_flag_reported"
    else -> null
}

private fun tokenOf(unopenedReason: String?): String? = unopenedReason?.substringBefore(':')?.trim()

/** The item's content is held: by its `unopened_reason`, or by its moderation view (a 0.5 row carries both). */
fun isHeld(unopenedReason: String?, moderation: RoomModeration?): Boolean =
    tokenOf(unopenedReason) in setOf(WITHHELD_BY_MODERATION, MODERATION_UNDECIDED) || moderation?.withheld == true

/**
 * This viewer can choose to see the held item. The node says so with `may_reveal`; a node that does not send it
 * (before 0.7.7) is read as before: any withheld item can be opened by choice.
 */
fun canReveal(unopenedReason: String?, moderation: RoomModeration?): Boolean =
    moderation != null && moderation.withheld && moderation.mayReveal != false && tokenOf(unopenedReason) != MODERATION_UNDECIDED

/**
 * Why a message or a file ([file]) is held, or null when it is not. A sentence that says "you can choose to see it"
 * is drawn only where that is so. A node with no `held_reason`, a reason this client does not know and a class it
 * has no word for all read as they did before 0.7.7.
 */
fun heldWords(unopenedReason: String?, moderation: RoomModeration?, file: Boolean): HeldWords? {
    if (!isHeld(unopenedReason, moderation)) return null
    if (tokenOf(unopenedReason) == MODERATION_UNDECIDED || moderation?.heldReason == "undecided") return HeldWords("mobile.moderation_held_undecided")
    val choice = canReveal(unopenedReason, moderation)
    when (moderation?.heldReason) {
        "removed" -> return HeldWords("mobile.moderation_held_removed")
        "gated" -> if (choice) return HeldWords("mobile.moderation_held_gated")
        "flag" -> contentClassWordKey(moderation.flag ?: moderation.classes.singleOrNull())?.let { word ->
            return if (choice) HeldWords("mobile.moderation_held_flag", "class", word) else HeldWords("mobile.moderation_note_flagged", "flag", word)
        }
    }
    return HeldWords(if (file || moderation?.mayReveal == false) "mobile.files_withheld" else "mobile.chat_unopened_withheld_by_moderation")
}
