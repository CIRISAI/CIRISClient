package ai.ciris.mobile.shared.models

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * **The six blocks an edition-2 device answers its state in** (CSD-025 §2.1), in the shape a 0.7.8 device sends them
 * (CIRISServer `src/operator_surface.rs`). What was not sent, could not be read or was never counted is no fact, and no 0.
 */
class NodePlanesTest {

    private fun read(raw: String): NodePlanes = assertNotNull(parseNodePlanes(raw), raw)

    private val owned = """{
        "node":{"key_id":"dev-key","version":"0.7.8","identity":{"standing":"identified","instance_id":"dev-run","started_at":"2026-12-20T08:15:30.125Z","key_id":"dev-key","home_id":"dev-home"}},
        "owner":{"owned":true,"owner":"owner-key"},
        "mesh":{"started":true,"key_id":"dev-key","destination":"00ff","links":3,"attributed_peers":2,"peers":["a-key","b-key"],"counters":{"frames_in":12}},
        "rooms":{"count":5},
        "disk":{"path":"home","level":"low","free_bytes":40867368960,"left_bytes":3400000000,"cap_bytes":5000000000,"reserve_bytes":524288000,
                "footprint":{"database":4349952,"wal":564472,"logs":169646,"other":1336360},"footprint_bytes":6420430},
        "lifecycle":{"phase":"foreground","loops_in_pass":1,"transport_sleep_bound":true,"load_pressure":"normal","load_sink_bound":true,"cpu_level":"warning","cpu_reported_to_edge":false}}"""

    @Test
    fun every_block_is_read_and_no_key_is_kept() {
        assertEquals(
            NodePlanes(
                node = NodePlane.Read(NodeFacts(version = "0.7.8", startedAt = "2026-12-20T08:15:30.125Z")),
                owner = NodePlane.Read(OwnerFacts(owned = true)),
                mesh = NodePlane.Read(MeshFacts(running = true, connections = 3, identified = 2)),
                rooms = NodePlane.Read(RoomsFacts(5)),
                disk = NodePlane.Read(DiskFacts(level = "low", free = 40867368960, left = 3400000000, limit = 5000000000,
                    used = 6420430, database = 4349952, journal = 564472, logs = 169646, other = 1336360)),
                lifecycle = NodePlane.Read(LifecycleFacts(phase = "foreground", jobs = 1, load = "normal", cpu = "warning")),
            ),
            read(owned),
        )
        assertEquals(read(owned), read("""{"data":$owned}"""), "a wrapped answer is the same answer")
        assertEquals(emptyList(), read(owned).unread)
    }

    @Test
    fun a_block_the_device_could_not_read_says_why_and_takes_no_other_with_it() {
        val planes = read("""{"node":{"version":"0.7.8"},"rooms":{"unreadable":"no rooms host on this listener"},"disk":{"unreadable":"the free disk space could not be read"}}""")
        assertEquals(NodePlane.Unread("no rooms host on this listener"), planes.rooms)
        assertEquals(NodePlane.Unread("the free disk space could not be read"), planes.disk)
        assertEquals(NodePlane.Read(NodeFacts("0.7.8")), planes.node)
        assertEquals(listOf("rooms", "disk"), planes.unread)
    }

    @Test
    fun what_was_not_sent_is_neither_a_block_nor_a_zero() {
        val planes = read("""{"disk":{"free_bytes":1000,"cap_bytes":null},"mesh":{"started":true},"owner":null,"rooms":{},"lifecycle":{"phase":3,"loops_in_pass":"2"}}""")
        assertNull(planes.node)
        assertNull(planes.owner, "null is not sent")
        assertEquals(NodePlane.Read(DiskFacts(free = 1000)), planes.disk)
        assertEquals(NodePlane.Read(MeshFacts(running = true)), planes.mesh)
        assertEquals(NodePlane.Unread(), planes.rooms, "it was sent, and nothing in it could be read")
        assertEquals(NodePlane.Unread(), planes.lifecycle, "a word where a number belongs is no number")
    }

    @Test
    fun a_network_that_does_not_run_has_no_connections_to_count() {
        assertEquals(NodePlane.Read(MeshFacts(running = false)), read("""{"mesh":{"started":false}}""").mesh)
        assertEquals(NodePlane.Read(MeshFacts(running = false)), read("""{"mesh":{"started":false,"links":0,"attributed_peers":0}}""").mesh)
    }

    /** The device sends "no owner" also where it could not read who owns it; that would call an owned device nobody's. */
    @Test
    fun without_an_owner_no_rooms_were_counted() {
        val none = """"rooms":{"count":0,"why":"no owner: rooms are a person's"}"""
        assertEquals(NodePlane.Read(RoomsFacts(null)), read("""{"owner":{"owned":false},$none}""").rooms)
        assertEquals(NodePlane.Unread(), read("""{"owner":{"unreadable":"store: closed"},$none}""").rooms)
        assertEquals(NodePlane.Unread(), read("{$none}").rooms, "nobody said that there is no owner")
        assertEquals(NodePlane.Read(RoomsFacts(0)), read("""{"owner":{"owned":true},"rooms":{"count":0}}""").rooms, "a counted 0 is a 0")
    }

    @Test
    fun files_the_device_has_not_gone_through_yet_are_no_zero() {
        fun disk(database: Int, other: Int) = read("""{"disk":{"free_bytes":9,"footprint":{"database":$database,"wal":4,"logs":0,"other":$other},"footprint_bytes":${database + 4 + other}}}""").disk
        assertEquals(NodePlane.Read(DiskFacts(free = 9, journal = 4)), disk(0, 0))
        assertEquals(NodePlane.Read(DiskFacts(free = 9, used = 11, database = 0, journal = 4, logs = 0, other = 7)), disk(0, 7))
    }

    @Test
    fun an_answer_with_a_band_or_without_a_block_is_not_one_in_blocks() {
        listOf("""{"data":{"band":"green"}}""", """{"band":"green","node":{"version":"0.5.5"}}""", "{}", """{"data":{}}""", """{"status":"ok"}""", "[]")
            .forEach { assertNull(parseNodePlanes(it), it) }
        assertFails("an answer that broke off") { parseNodePlanes("""{"node":{"version":"0.7.8""") }
    }

    /** Server 0.7.9 on a device with an AI assistant (2026-12-25): claimed, and `owned: false`, because it asked about the assistant's key. */
    @Test
    fun aNoOwnerAboutAnotherKeyIsNotSaidOfThisDevice() {
        fun says(asked: String, own: String, owner: String, rooms: String) = parseNodePlanes(
            """{"node":{"key_id":"$asked","version":"0.7.9","identity":{"key_id":"$own"}},"owner":$owner,"rooms":$rooms}""",
        )!!
        val no = """{"owned":false}"""; val none = """{"count":0,"why":"no owner: rooms are a person's"}"""
        val withAssistant = says("assistant", "device", no, none)
        assertNull(withAssistant.owner); assertNull(withAssistant.rooms, "nobody was counted for")
        assertEquals("0.7.9", (withAssistant.node as NodePlane.Read).facts.version, "the rest of the answer stands")
        val alone = says("device", "device", no, none)
        assertEquals(NodePlane.Read(OwnerFacts(owned = false)), alone.owner)
        assertEquals(NodePlane.Read(RoomsFacts(null)), alone.rooms)
        // A server that asks about the right owner is believed, whatever its keys are called.
        val mended = says("assistant", "device", """{"owned":true,"owner":"somebody"}""", """{"count":3}""")
        assertEquals(NodePlane.Read(OwnerFacts(owned = true)), mended.owner)
        assertEquals(NodePlane.Read(RoomsFacts(3)), mended.rooms)
    }
}
