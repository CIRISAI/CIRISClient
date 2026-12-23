package ai.ciris.mobile.shared.platform

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Who has a home open, from the two files a home keeps of its processes (CSD-080 section 2.3). */
class HomeHolderTest {
    private val home = Files.createTempDirectory("ciris-holder").toFile()

    @AfterTest fun clean() { home.deleteRecursively() }

    private fun write(path: String, text: String) = File(home, path).apply { parentFile.mkdirs() }.writeText(text)
    private fun holder(s: HomeHolder.Started) = HomeHolder.of(home) { s }

    @Test
    fun theAssistantsRecordCountsWhenItsProcessIsTheOneThatWroteIt() {
        assertNull(holder(HomeHolder.Started.At(1000.0)), "an empty home")
        write("run/ciris-agent.json", """{"pid": 77, "started": 1000.25, "argv": ["python"]}""")
        assertEquals("the AI assistant (process 77)", holder(HomeHolder.Started.At(1000.0)))
        assertNotNull(holder(HomeHolder.Started.Unknown), "alive, and nobody says since when: wait")
        assertNull(holder(HomeHolder.Started.At(5000.0)), "a later program with the same pid")
        assertNull(holder(HomeHolder.Started.NotRunning), "left by one that crashed")
    }

    @Test
    fun aServingNodeCountsWhenItsProcessBeganBeforeItServed() {
        write("data/serving.json", """{"pid": 88, "instance_id": "i", "started_at": "2026-12-23T00:00:10Z"}""")
        val served = java.time.Instant.parse("2026-12-23T00:00:10Z").epochSecond.toDouble()
        assertEquals("another CIRIS (process 88)", holder(HomeHolder.Started.At(served - 60)))
        assertNull(holder(HomeHolder.Started.At(served + 60)))
    }

    @Test
    fun aFileThatIsNotARecordHoldsNothing() {
        write("run/ciris-agent.json", "not json"); write("data/serving.json", """{"pid": 1, "instance_id": "i"}""")
        assertNull(holder(HomeHolder.Started.Unknown))
    }
}
