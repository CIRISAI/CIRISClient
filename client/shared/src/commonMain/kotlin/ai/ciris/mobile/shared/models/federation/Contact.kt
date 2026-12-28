package ai.ciris.mobile.shared.models.federation

import kotlinx.datetime.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * **A contact** — a federation identity this node has emitted a
 * `consent:replication:v1` grant to, as served by ``GET /v1/contacts``.
 *
 * The wire shape is a [LocalPeerState] (the same projection
 * ``GET /v1/federation/peers`` serves) with four contact-only members added by
 * `src/contacts_chat.rs::list_contacts`: [contact], [chatCommunityId],
 * [chatStarted] and [occurrenceKeyIds].
 *
 * # Why this is a separate DTO and not `LocalPeerState` + four fields
 *
 * The server has a documented degraded arm: a contact whose key it can no
 * longer PROJECT (a de-admitted key with the consent grant still standing) is
 * still reported, as `{key_id, canonical, trust}` plus the four contact members
 * — deliberately, so a live grant the human authored never becomes invisible.
 * `LocalPeerState` declares `pubkey_ed25519_base64` and `first_seen`
 * non-nullable with no default, so decoding that arm into it throws and the
 * WHOLE list fails. Every field the degraded arm can omit is optional here.
 */
@Serializable
data class Contact(
    @SerialName("key_id")
    val keyId: String,
    @SerialName("pubkey_ed25519_base64")
    val pubkeyEd25519Base64: String? = null,
    @SerialName("pubkey_ml_dsa_65_base64")
    val pubkeyMlDsa65Base64: String? = null,
    val canonical: Boolean = false,
    /** Null when the node sent none: a 0.6 contact row has no `trust` member, and absent is not "undecided" (CIRISClient#372). */
    val trust: PeerTrustState? = null,
    @SerialName("first_seen")
    val firstSeen: Instant? = null,
    val appearance: PeerAppearance? = null,
    @SerialName("alias_override")
    val aliasOverride: String? = null,
    /**
     * Server 0.6.7 (CIRISServer#964): the name to show for this person, already
     * resolved by the node: the owner's own label for them, else the name the
     * person states in a room both share. Null when there is none, and absent
     * on 0.6.6. A label, never an identity.
     */
    @SerialName("display_name")
    val servedName: String? = null,
    /** Server 0.6.7: the owner's OWN label for this person (`PUT /v1/contacts/{key_id}/name`); null when none. */
    val alias: String? = null,
    /** Server 0.6.7: the name the person states for themselves, once it reached a room both share; null until then. */
    @SerialName("given_name")
    val givenName: String? = null,
    /**
     * The row carries a `display_name` member at all (null counts): the node serves names (0.6.7+,
     * `src/names.rs`), so it also takes a label for this person. Read off the row, never off a version
     * string; set by the list read ([servedMember]), not a wire member.
     */
    @kotlinx.serialization.Transient
    val nameServed: Boolean = false,
    /** The person's fedID when the node knows it (`fed_id`); absent on a node that does not send it. */
    @SerialName("fed_id")
    val fedId: String? = null,
    val notes: String? = null,
    val source: ContactSource? = null,
    @SerialName("last_seen")
    val lastSeen: Instant? = null,
    /** Always `true` on this route — the discriminator against a bare peer card. */
    val contact: Boolean = true,
    /**
     * Has this person added the owner back (CIRISServer 0.5.237, #820)? False is
     * a request still waiting on them (CSD-109); null on an older node.
     */
    val mutual: Boolean? = null,
    /**
     * The DERIVED two-party community id for a chat with this contact. Present
     * whether or not the room exists yet; [chatStarted] is what says it does.
     */
    @SerialName("chat_community_id")
    val chatCommunityId: String = "",
    /**
     * The pair community already exists on this node (the room has been opened): true or false as the node
     * said. NULL when the row carries no `chat_started`: a 0.6.6 row has none, and 0.6.7 leaves it out
     * when it could not read the pair ("unreadable: null, never false", `list_contacts`). Absent was read as
     * false, so a contact with nine messages both ways said "No messages yet" (CIRISClient#372).
     */
    @SerialName("chat_started")
    val chatStarted: Boolean? = null,
    /** The devices this contact actually speaks from. Reported, never required. */
    @SerialName("occurrence_key_ids")
    val occurrenceKeyIds: List<String> = emptyList(),
    /**
     * The consent grant this row IS, as its envelope (CIRISServer#616, since
     * ciris-server 0.5.213). Absent on an older node, and `null` on the wire
     * when the node holds no readable receipt for the key; either way the
     * receipt says "not sent" rather than filling the facts in by rule.
     */
    val grant: ContactGrant? = null,
    /**
     * How far adding this person got (CIRISServer 0.5.245,
     * `contacts_chat.rs::contact_reach`): `connected`, `sent` or
     * `waiting_to_reach`. Null on an older node, which then says nothing. Read
     * as text so a word added later never fails the list: [reachState] maps it.
     */
    val reach: String? = null,
    /**
     * When this person or one of their devices last signed a row held here
     * (RFC 3339, 0.5.245). Text, parsed by [lastHeard], so a format surprise
     * loses one label and never the list. Null when nothing is held.
     */
    @SerialName("last_heard_at")
    val lastHeardAt: String? = null,
    /** Not heard from in 14 days (0.5.245). A label only: nothing is removed for the person. */
    val stale: Boolean? = null,
    /**
     * 0.6 (CIRISServer `contacts_chat.rs`): `user` or `node`, the kind of code
     * the contact was added from. Only a 0.6 row carries it, and a 0.6 row
     * names no keys (it is a dial-hint record), so its absence of a key is
     * not [projectionMissing].
     */
    val kind: String? = null,
    /** 0.6: the node this record is for. One record per node a code named. */
    val node: String? = null,
    /** 0.6: the person's identity, the row's `key_id` when it has one. */
    val identity: String? = null,
    /** 0.6: when the record was written (RFC 3339), as the node said it. */
    @SerialName("recorded_at")
    val recordedAt: String? = null,
    /**
     * Not on the wire. Set by [mergeContactsByKey] when several 0.6 records of
     * one `key_id` became this row: every node they named, in list order.
     */
    @Transient
    val nodes: List<String> = emptyList(),
    /** Not on the wire. Every distinct `kind` the merged records carried (more than one means they disagreed). */
    @Transient
    val kinds: List<String> = emptyList(),
    /** Not on the wire. Every distinct `recorded_at` the merged records carried. */
    @Transient
    val recordedAts: List<String> = emptyList(),
) {
    /** [reach] as a state; a word this client does not know reads as [ContactReach.WAITING_TO_REACH] (CSD-005). */
    val reachState: ContactReach? get() = reach?.let { ContactReach.of(it) }

    /** [lastHeardAt] parsed, or null when absent or unreadable. */
    val lastHeard: Instant? get() = lastHeardAt?.let { runCatching { Instant.parse(it) }.getOrNull() }

    /**
     * The row says "not heard from since" only on `stale: true` WITH a date:
     * `last_heard_at: null` is not stale (CSD-005), whatever the flag says.
     */
    val staleSince: Instant? get() = if (stale == true) lastHeard else null

    /**
     * The key material this node can project for the contact is missing — the
     * de-admitted-but-still-consented arm above. Rendered as a warning rather
     * than hidden, because the grant is real and only the human can retract it.
     */
    val projectionMissing: Boolean get() = kind == null && pubkeyEd25519Base64.isNullOrBlank()

    /**
     * Every record of this row is `kind: node`: a device this node can dial, and no
     * person (CSD-005 §3.1). There is no one to chat with, so the row says so and
     * draws no Open chat. A row with any `user` record, or with no kind at all, is not one.
     */
    val deviceOnly: Boolean
        get() = kinds.ifEmpty { listOfNotNull(kind) }.let { all -> all.isNotEmpty() && all.all { it == KIND_NODE } }

    companion object {
        const val KIND_NODE = "node"
    }
}

/**
 * One person is one row (CSD-005, gap `dup-rows-0-6`). A 0.6 node answers one
 * record per node a code named, each with the person's identity as `key_id`;
 * this folds the records of one `key_id` into the first, in list order.
 *
 * Nothing is dropped. The nodes, kinds and recorded-at times of every record
 * are kept as lists ([Contact.nodes], [Contact.kinds], [Contact.recordedAts]),
 * so a field the records disagree on keeps both values. Every other member
 * takes the first record's value that is present; a flag the node sent true on
 * any record stays true. A list with no repeated key comes back unchanged.
 */
fun mergeContactsByKey(rows: List<Contact>): List<Contact> {
    if (rows.map { it.keyId }.toSet().size == rows.size) return rows
    val out = LinkedHashMap<String, Contact>()
    for (r in rows) {
        val have = out[r.keyId]
        val node = listOfNotNull(r.node)
        if (have == null) {
            out[r.keyId] = r.copy(
                nodes = (r.nodes + node).distinct(),
                kinds = (r.kinds + listOfNotNull(r.kind)).distinct(),
                recordedAts = (r.recordedAts + listOfNotNull(r.recordedAt)).distinct(),
            )
        } else {
            out[r.keyId] = have.copy(
                nodes = (have.nodes + r.nodes + node).distinct(),
                kinds = (have.kinds + r.kinds + listOfNotNull(r.kind)).distinct(),
                recordedAts = (have.recordedAts + r.recordedAts + listOfNotNull(r.recordedAt)).distinct(),
                pubkeyEd25519Base64 = have.pubkeyEd25519Base64 ?: r.pubkeyEd25519Base64,
                pubkeyMlDsa65Base64 = have.pubkeyMlDsa65Base64 ?: r.pubkeyMlDsa65Base64,
                canonical = have.canonical || r.canonical,
                firstSeen = have.firstSeen ?: r.firstSeen,
                appearance = have.appearance ?: r.appearance,
                aliasOverride = have.aliasOverride ?: r.aliasOverride,
                notes = have.notes ?: r.notes,
                lastSeen = have.lastSeen ?: r.lastSeen,
                mutual = have.mutual ?: r.mutual,
                alias = have.alias ?: r.alias,
                givenName = have.givenName ?: r.givenName,
                nameServed = have.nameServed || r.nameServed,
                chatCommunityId = have.chatCommunityId.ifBlank { r.chatCommunityId },
                chatStarted = if (have.chatStarted == true || r.chatStarted == true) true else have.chatStarted ?: r.chatStarted,
                occurrenceKeyIds = (have.occurrenceKeyIds + r.occurrenceKeyIds).distinct(),
                grant = have.grant ?: r.grant,
                reach = have.reach ?: r.reach,
                lastHeardAt = have.lastHeardAt ?: r.lastHeardAt,
                stale = have.stale ?: r.stale,
                identity = have.identity ?: r.identity,
            )
        }
    }
    return out.values.toList()
}

/** CSD-005 `x_private:contact_reach`. */
enum class ContactReach {
    /** Mutual: nothing to say. */
    CONNECTED,
    /** A node of theirs is known, so the grant can travel. Not that it arrived. */
    SENT,
    /** No node of theirs is known here; nothing has left this node. */
    WAITING_TO_REACH;

    companion object {
        fun of(wire: String): ContactReach = when (wire) {
            "connected" -> CONNECTED
            "sent" -> SENT
            else -> WAITING_TO_REACH
        }
    }
}

/**
 * **The grant as a receipt** — `peer.rs::grant_receipt` on ciris-server, the
 * CC 2.1 envelope members of the `consent:replication:v1` row a contact is,
 * read off the row and never inferred.
 *
 * [attestingKeyId] is whoever actually SIGNED the grant. Since 0.5.211 that is
 * the owner's federation identity — the PERSON who consented — not this node
 * (consent is by humans), which is why the client is sent it rather than
 * assuming CC 3.3.7's `G` is the node.
 *
 * Every member is optional: a field a given node cannot compute (an
 * unparseable payload, a pre-v44.6 persist without `for_key_id`) is reported
 * as absent, and the receipt says so for that one row.
 */
@Serializable
data class ContactGrant(
    @SerialName("attestation_id")
    val attestationId: String? = null,
    @SerialName("attesting_key_id")
    val attestingKeyId: String? = null,
    val dimension: String? = null,
    @SerialName("subject_key_ids")
    val subjectKeyIds: List<String> = emptyList(),
    @SerialName("cohort_scope")
    val cohortScope: String? = null,
    /** The one agent of mine this consent is FOR (persist v44.6.0). */
    @SerialName("for_key_id")
    val forKeyId: String? = null,
    /**
     * What the grant covers. The server folds an unparseable payload into
     * `[]`, so an empty list cannot be told apart from "not read".
     */
    @SerialName("consent_prefixes")
    val consentPrefixes: List<String> = emptyList(),
    @SerialName("asserted_at")
    val assertedAt: String? = null,
    /** The POLICY's expiry the person chose — distinct from [rowExpiresAt]. */
    @SerialName("valid_until")
    val validUntil: String? = null,
    @SerialName("row_expires_at")
    val rowExpiresAt: String? = null,
)

/** ``GET /v1/contacts`` → `{ "contacts": [...], "total": N }`. */
@Serializable
data class ContactListResponse(
    val contacts: List<Contact> = emptyList(),
    val total: Int = 0,
    /** This device is still getting the person's contacts from their other device: a short list is not the whole one. */
    @SerialName("catching_up") val catchingUp: ai.ciris.mobile.shared.api.CatchingUp? = null,
)

/**
 * How this person became a contact (`contacts:source`, from CIRISServer 0.7.8). Absent for one added before that:
 * then nothing is said. [how] is read as text, so a word added later loses one line and never the list.
 */
@Serializable
data class ContactSource(
    val how: String? = null,
    val at: String? = null,
    /** The other device it was added on, by name, where the node has one. */
    val device: String? = null,
)

/** ``POST /v1/contacts`` body. */
@Serializable
data class AddContactRequest(
    @SerialName("key_id")
    val keyId: String,
)

/** ``POST /v1/contacts`` → the emitted (or already-standing) consent grant. */
@Serializable
data class AddContactResponse(
    /**
     * The key the contact is held under. Defaulted, not required: a typed
     * NOT-YET (see [reasonId]) is built by `refuse_with` and carries whatever
     * the stall knew, and a 202 that failed to DECODE would render as a
     * generic error over a state the node described precisely.
     */
    @SerialName("key_id")
    val keyId: String = "",
    @SerialName("consent_attestation_id")
    val consentAttestationId: String = "",
    /**
     * **A 2xx that carries a `reason_id` is a typed NOT-YET, never an add**
     * (CIRISClient#188; CIRISServer `auth/refusal.rs::answer_class`). `POST
     * /v1/contacts` answers 202 `contacts.awaiting_key_body` for a v3 code
     * whose key body the node does not hold yet, 202 `contacts.unreachable` /
     * `contacts.awaiting_consent` for a contact still converging — each built by
     * `refuse_with(StatusCode::ACCEPTED, …)`, writing nothing. The success body
     * (`AddContactResponse` in `contacts_chat.rs`) has no `reason_id`, so its
     * presence is the one test; the HTTP status is kept beside it ([httpStatus])
     * for the log line.
     */
    @SerialName("reason_id")
    val reasonId: String? = null,
    /** The node's English for a not-yet — the detail line under the localized id. */
    val error: String? = null,
    /** The person's federation id, on a not-yet that resolved the code (`fed_id`). */
    @SerialName("fed_id")
    val fedId: String? = null,
    /**
     * The node's cue that the state resolves without another request (the key
     * body arrives on the mesh's own cadence). Since ciris-server 0.5.231 the
     * node also COMPLETES the contact itself when it does (`pending_contacts`,
     * CIRISServer#777) — in memory, for 24 h, dropped by a restart — so the
     * client's re-POST is a fallback on that node and the contract on an older
     * one (0.5.221, which shipped with client 0.5.228, never completed it).
     */
    @SerialName("converges_on_its_own")
    val convergesOnItsOwn: Boolean = false,
    /** The HTTP status that carried this body; not on the wire. 0 when unknown (a fake). */
    @Transient
    val httpStatus: Int = 0,
    /**
     * A grant row was WRITTEN — first grant OR a widening of a narrower standing
     * one (CIRISServer#458). `false` is the true no-op: the standing grant already
     * covered everything this add needed.
     *
     * Note the meaning changed with the widening fix: it no longer means "the
     * first grant", so it must not be read as "this contact is new".
     */
    @SerialName("freshly_emitted")
    val freshlyEmitted: Boolean = false,
    /**
     * 0.6: `user` or `node`. A 0.6 answer says nothing about whether the row
     * is new, so [freshlyEmitted] is false on every 0.6 add; [readsAsAdded]
     * does not read that as "already".
     */
    val kind: String? = null,
    /** 0.6 (d05e8183): true when the code named a node not already recorded. */
    @SerialName("freshly_added")
    val freshlyAdded: Boolean? = null,
    /**
     * The narrower grant this add SUPERSEDED, when adding widened one.
     * Omitted when nothing was superseded — absence is the common case, not an
     * error.
     */
    @SerialName("superseded_attestation_id")
    val supersededAttestationId: String? = null,
    /**
     * What the LIVE grant actually covers.
     *
     * The one field that answers "can I message this person": `"chat:"` present
     * means messages to this contact are eligible to replicate. Its ABSENCE is
     * the failure #458 stayed invisible for — the contact is added, the row is
     * green, and nothing ever leaves the room. Read it through [chatEligible]
     * and say so in the UI rather than letting silence stand.
     */
    @SerialName("consent_prefixes")
    val consentPrefixes: List<String> = emptyList(),
    @SerialName("occurrence_key_ids")
    val occurrenceKeyIds: List<String> = emptyList(),
    @SerialName("chat_community_id")
    val chatCommunityId: String = "",
    /** The request the node keeps for this person, where the add asked for one (`contacts:connect-request`); else null. */
    val request: ConnectRequest? = null,
) {
    /**
     * Does the standing grant cover chat?
     *
     * Absent `consent_prefixes` (an older node that does not send the field) is
     * NOT treated as ineligible — that would show every contact on a lagging
     * node as broken. Only an explicitly-returned list that lacks the prefix is
     * a negative answer.
     */
    /** Say "added" unless the node said this row was already there (0.5 only says so). */
    val readsAsAdded: Boolean get() = freshlyEmitted || (freshlyAdded ?: (kind != null))

    /**
     * The code named a device and no person (`kind: node`). The node recorded it and
     * answered 200, and People draws "that is a device's code", never "is saved as a contact".
     */
    val namesADevice: Boolean get() = kind == Contact.KIND_NODE

    val chatEligible: Boolean
        get() = consentPrefixes.isEmpty() || consentPrefixes.any { it.startsWith(CHAT_PREFIX) }

    /**
     * Nothing was written: the node answered a not-yet (see [reasonId]). A
     * screen that reads this as "added" shows an empty list under an "added"
     * line and a chat that fails `chat.not_a_contact` (CIRISClient#188).
     */
    val pending: Boolean
        get() = reasonId != null

    companion object {
        /** The attestation-prefix the chat plane replicates under. */
        const val CHAT_PREFIX = "chat:"

        /** The not-yet a v3 code answers until the node holds the key body it names. */
        const val AWAITING_KEY_BODY = "contacts.awaiting_key_body"
    }
}

/**
 * For each object of the JSON array [array] in [raw]: does it carry [member] at all? A member sent as null
 * is present; a member left out is not. This is how the client tells a node that SERVES names (0.6.7+: every
 * contact and room row has `display_name`, null when there is none) from one that has never heard of them,
 * without reading a version string (CIRISClient#380). Unreadable JSON answers an empty list.
 */
fun servedMember(raw: String, array: String, member: String): List<Boolean> = runCatching {
    val root = kotlinx.serialization.json.Json.parseToJsonElement(raw) as? kotlinx.serialization.json.JsonObject
    (root?.get(array) as? kotlinx.serialization.json.JsonArray)?.map { (it as? kotlinx.serialization.json.JsonObject)?.containsKey(member) == true }
}.getOrNull() ?: emptyList()

/** [servedMember] for one object: the single-room read. */
fun servedMemberOfObject(raw: String, member: String): Boolean = runCatching {
    (kotlinx.serialization.json.Json.parseToJsonElement(raw) as? kotlinx.serialization.json.JsonObject)?.containsKey(member) == true
}.getOrDefault(false)

/**
 * WHO IS RINGING (CIRISClient#380). `call_ringing` names the caller by the key they hold IN THE ROOM, which
 * in a private room is a room key and no contact's key. So: the contact with that key, else a name this
 * device learned for it (a room's `members[].display_name`), else, in a two-person chat, the contact whose
 * chat the ringing room is. Null when none: the banner says "Someone", never a key.
 */
fun ringCallerName(person: String?, room: String, contacts: List<Contact>): String? =
    person?.takeIf { it.isNotBlank() }?.let { p ->
        contacts.firstOrNull { it.keyId == p || it.fedId == p || it.identity == p }?.knownName()
            ?: ai.ciris.mobile.shared.ceg.PersonNames.known(p)
    } ?: contacts.firstOrNull { room.isNotBlank() && it.chatCommunityId == room }?.knownName()

/**
 * What a call's room is called NOW: the other person's name where it is a contact's chat ([contactKeyId], or the contact
 * whose chat [room] is), from what names their tile in the call; else [label], which the room was opened with. On a device
 * that was just added the name comes after the chat, and it can come during the call.
 *
 * A room of more than two people has its own name, as [rooms] lists it: a call answered from a ring opens with the
 * caller's name for a label, since the ring says who calls and not where.
 */
fun callTitle(label: String, contactKeyId: String?, room: String, contacts: List<Contact>, rooms: List<CommunityRoom> = emptyList()): String {
    rooms.firstOrNull { room.isNotBlank() && it.communityId == room && !it.isPair && it.peopleCount > 2 }
        ?.let { listOf(it.servedName, it.name) }?.firstOrNull { !it.isNullOrBlank() && !it.startsWith("urn:") }?.let { return it }
    val other = contacts.firstOrNull { contactKeyId != null && it.keyId == contactKeyId }
        ?: contacts.firstOrNull { room.isNotBlank() && it.chatCommunityId == room }
    return other?.knownName() ?: (contactKeyId ?: other?.keyId)?.let { ai.ciris.mobile.shared.ceg.PersonNames.known(it) } ?: label
}

/**
 * What the row says about the conversation it opens (CIRISClient#372): open, none yet, or nothing at all
 * where the node did not say. Never "No messages yet" for a chat this device was not told about.
 */
enum class ContactChatLine { OPEN, NONE }

fun Contact.chatLine(): ContactChatLine? = when (chatStarted) {
    true -> ContactChatLine.OPEN
    false -> ContactChatLine.NONE
    null -> null
}

/**
 * The contacts with what the ROOMS say about their chats, for the rows whose `chat_started` the node left
 * out: a two-person room whose `chat_with` is the contact (or whose id is the contact's
 * `chat_community_id`) is that contact's open conversation. A contact with no such room stays unsaid:
 * the rooms list is the rooms this person is active in, not proof that none was ever opened.
 */
fun List<Contact>.withChatsFrom(rooms: List<CommunityRoom>): List<Contact> = map { c ->
    if (c.chatStarted != null) return@map c
    // A room left over from a lost attempt is no open conversation.
    val real = rooms.filterNot { it.unfinishedChat }
    val room = oneChatOf(real.filter { r -> r.isPair && !r.chatWith.isNullOrBlank() && (r.chatWith == c.keyId || r.chatWith == c.fedId || r.chatWith == c.identity) }, c.chatCommunityId)
        ?: real.firstOrNull { r -> c.chatCommunityId.isNotBlank() && r.inviterProven == true && r.communityId == c.chatCommunityId }
        ?: return@map c
    c.copy(chatStarted = true, chatCommunityId = c.chatCommunityId.ifBlank { room.communityId })
}

/**
 * The saved name, else a fed ID a person can read, else null: the caller falls
 * back to the short key (CIRISClient#373). `fed_id` is server 0.6.7's member and
 * `identity` is 0.6.6's. On 0.6 either may itself be a key URN, and a URN is
 * exactly what a name line must not show, so one is never returned as a name.
 */
fun Contact.knownName(): String? = servedName?.takeIf { it.isNotBlank() && !it.startsWith("urn:") } ?:
    listOf(aliasOverride, fedId, identity).firstOrNull { !it.isNullOrBlank() && !it.startsWith("urn:") }

/**
 * The row with the node's served name standing where a saved name would, so
 * every screen that reads [Contact.aliasOverride] shows it. A name the owner
 * saved on an older node is kept.
 */
fun Contact.withServedName(): Contact =
    if (aliasOverride.isNullOrBlank() && !servedName.isNullOrBlank() && !servedName.startsWith("urn:")) copy(aliasOverride = servedName) else this


/** What this contact is called on screen: never their key (CIRISClient#406); the key is behind the row's receipt. */
fun Contact.displayName(): String = knownName() ?: ai.ciris.mobile.shared.ceg.unnamedPersonTitle()
