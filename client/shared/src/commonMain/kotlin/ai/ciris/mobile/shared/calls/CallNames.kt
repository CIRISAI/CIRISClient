package ai.ciris.mobile.shared.calls

import ai.ciris.mobile.shared.ceg.keyLabel

/**
 * A call member's name, the way the chat names a sender (CSD-134): the contact's
 * name, else the short form of their key ([keyLabel], which strips the 0.6
 * `urn:…ckt:sha-256:` scheme). On 0.6 the call keys people by ROOM key and
 * [InCall.names] maps that to the fed-ID a contact is saved under, so the fed-ID
 * is tried first. Null only when there is no key at all: then, and only then,
 * the screen says "Someone in this room".
 */
fun callName(key: String?, names: Map<String, String>, contactName: (String) -> String?): String? {
    if (key.isNullOrBlank()) return null
    val fed = names[key] ?: key
    return contactName(fed) ?: contactName(key) ?: keyLabel(fed)
}

/**
 * The name this device KNOWS for a call key, or null: a contact's name, found by the fed-ID
 * the node sent for the key or by the key itself. Unlike [callName] it never falls back to
 * the head of a key: a sentence about someone ("… needs to update CIRIS") reads as a person
 * or says "Someone in this room".
 */
fun callNameKnown(key: String?, names: Map<String, String>, contactName: (String) -> String?): String? {
    if (key.isNullOrBlank()) return null
    return names[key]?.let(contactName) ?: contactName(key)
}

/**
 * The PERSON a call key belongs to: itself when it is a person (or room key) in
 * `in_call`, else the person whose nodes include it (media is published by a
 * node). Null when nothing in the call says whose it is: a node's own key is
 * never shown as a person's name.
 */
fun CallState.InCall.personKeyOf(key: String): String? {
    val people = people ?: return null
    if (people.any { it.person == key }) return key
    return people.firstOrNull { key in it.nodes }?.person
}
