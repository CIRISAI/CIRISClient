package ai.ciris.mobile.shared.models

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * What an edition-2 device says of itself: `GET /v1/node/state` since server 0.6 (CIRISServer `src/operator_surface.rs`),
 * one block for each part of it. 0.5's reading of the same route is [NodeOperatorState].
 *
 * A block the answer did not carry is null, and so is a fact in one. A page draws neither, and never a 0 or a "no" in its
 * place (CSD-025, CSD/5 L4).
 */
data class NodePlanes(
    val node: NodePlane<NodeFacts>? = null,
    val owner: NodePlane<OwnerFacts>? = null,
    val mesh: NodePlane<MeshFacts>? = null,
    val rooms: NodePlane<RoomsFacts>? = null,
    val disk: NodePlane<DiskFacts>? = null,
    val lifecycle: NodePlane<LifecycleFacts>? = null,
) {
    /** The blocks that came without facts, by the answer's own names: for the log. */
    val unread: List<String>
        get() = listOf("node" to node, "owner" to owner, "mesh" to mesh, "rooms" to rooms, "disk" to disk, "lifecycle" to lifecycle)
            .filter { it.second is NodePlane.Unread }.map { it.first }
}

/** One block of the answer: its facts, or that they could not be read. */
sealed interface NodePlane<out T> {
    data class Read<out T>(val facts: T) : NodePlane<T>

    /** [why]: the device's own reason, in its English; null where it gave none that is true. */
    data class Unread(val why: String? = null) : NodePlane<Nothing>
}

/** `node`: what runs here, and since when (RFC 3339). Its key and its ids are not kept: the page draws none. */
data class NodeFacts(val version: String? = null, val startedAt: String? = null)

/** `owner`: whether somebody owns this device. Who, by key, is not kept. */
data class OwnerFacts(val owned: Boolean)

/** `mesh`: [connections] and those whose other end is [identified] are null where the network does not run. */
data class MeshFacts(val running: Boolean? = null, val connections: Long? = null, val identified: Long? = null)

/** `rooms`: the rooms the owner is in. [count] is null on a device without an owner: there is nobody to count for. */
data class RoomsFacts(val count: Long?)

/** `disk`: how short of space the device says it is ([level]), and the sizes it measured, in bytes. */
data class DiskFacts(
    val level: String? = null,
    val free: Long? = null,
    /** What CIRIS may still write: the free space, or less where a [limit] is set. */
    val left: Long? = null,
    /** The limit the owner set for CIRIS; null where none is set. */
    val limit: Long? = null,
    /** Everything CIRIS keeps here, and its four parts. */
    val used: Long? = null,
    val database: Long? = null,
    /** What waits to be filed in the database (its write-ahead log). */
    val journal: Long? = null,
    val logs: Long? = null,
    val other: Long? = null,
)

/** `lifecycle`: whether the device's app is in the background, the regular jobs at work now, and the device's own words for its load. */
data class LifecycleFacts(val phase: String? = null, val jobs: Long? = null, val load: String? = null, val cpu: String? = null)

/**
 * The blocks of [raw], or null where it is no edition-2 answer: 0.5's names a band and has none of them. JSON that breaks
 * off throws.
 */
fun parseNodePlanes(raw: String): NodePlanes? {
    val body = Json.parseToJsonElement(raw) as? JsonObject ?: return null
    val answer = body["data"] as? JsonObject ?: body
    if ("band" in answer) return null
    // With an AI assistant in the home a server up to 0.7.9 looks for the owner of the assistant's key, not of the device's,
    // and says "no owner" of a device that has one. That "no" is about something else: neither it nor the rooms are drawn.
    val said = answer.plane("owner") { block -> block.flag("owned")?.let(::OwnerFacts) }
    val ofAnotherKey = said == NodePlane.Read(OwnerFacts(owned = false)) && answer.keysDiffer()
    val owner = said.takeUnless { ofAnotherKey }
    return NodePlanes(
        node = answer.plane("node") { block ->
            NodeFacts(block.text("version"), (block["identity"] as? JsonObject)?.text("started_at")).takeIf { it != NodeFacts() }
        },
        owner = owner,
        mesh = answer.plane("mesh") { block ->
            val running = block.flag("started")
            // A network that does not run has no connections, and nobody counted them.
            if (running == false) MeshFacts(running = false)
            else MeshFacts(running, block.count("links"), block.count("attributed_peers")).takeIf { it != MeshFacts() }
        },
        rooms = if (ofAnotherKey) null else answer.rooms(owner),
        disk = answer.plane("disk") { block ->
            val kept = block["footprint"] as? JsonObject
            // All three at 0: the device has not gone through its files yet. A home is never empty, so that is no count.
            val counted = kept == null || listOf("database", "logs", "other").any { kept.count(it) != 0L }
            DiskFacts(
                level = block.text("level"), free = block.count("free_bytes"), left = block.count("left_bytes"), limit = block.count("cap_bytes"),
                used = block.count("footprint_bytes")?.takeIf { counted }, database = kept?.count("database")?.takeIf { counted },
                journal = kept?.count("wal"), logs = kept?.count("logs")?.takeIf { counted }, other = kept?.count("other")?.takeIf { counted },
            ).takeIf { it != DiskFacts() }
        },
        lifecycle = answer.plane("lifecycle") { block ->
            LifecycleFacts(block.text("phase"), block.count("loops_in_pass"), block.text("load_pressure"), block.text("cpu_level"))
                .takeIf { it != LifecycleFacts() }
        },
    ).takeIf { it != NodePlanes() }
}

/** The key the answer was made for (`node.key_id`) is another than the device's own (`node.identity.key_id`). */
private fun JsonObject.keysDiffer(): Boolean {
    val node = this["node"] as? JsonObject ?: return false
    val asked = node.text("key_id") ?: return false
    val own = (node["identity"] as? JsonObject)?.text("key_id") ?: return false
    return asked != own
}

/** The block [name], or null where it was not sent. One without a fact this app knows was sent and could not be read. */
private fun <T : Any> JsonObject.plane(name: String, facts: (JsonObject) -> T?): NodePlane<T>? {
    val sent = this[name]?.takeUnless { it is JsonNull } ?: return null
    val block = sent as? JsonObject ?: return NodePlane.Unread()
    if ("unreadable" in block) return NodePlane.Unread(block.text("unreadable"))
    return facts(block)?.let { NodePlane.Read(it) } ?: NodePlane.Unread()
}

/**
 * The rooms. A 0 with a reason beside it is no count: the device sends its "no owner" where it has none, and also where it
 * could not read its owner. The first is a fact and the second is not, and only the owner's own block tells them apart.
 */
private fun JsonObject.rooms(owner: NodePlane<OwnerFacts>?): NodePlane<RoomsFacts>? = plane("rooms") { block ->
    val count = block.count("count")
    when {
        count == 0L && "why" in block -> if (owner == NodePlane.Read(OwnerFacts(owned = false))) RoomsFacts(null) else null
        else -> count?.let(::RoomsFacts)
    }
}

private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }

private fun JsonObject.count(name: String): Long? = (this[name] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull?.takeIf { it >= 0 }

private fun JsonObject.flag(name: String): Boolean? = (this[name] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
