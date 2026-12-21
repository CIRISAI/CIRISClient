package ai.ciris.mobile.shared.ui.screens.files

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.ShellDestination
import ai.ciris.mobile.shared.destinationOf
import ai.ciris.mobile.shared.destinationsBack
import ai.ciris.mobile.shared.firstPage
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * EVERY CIRCLE'S FILES ARE REACHED FROM THE FILES DESTINATION (CSD-007; CSD-149 gap `files-one-list`; CIRISClient#547).
 *
 * The old grid opened the household's and the community rooms' files from Family's and Communities' Files tabs. With
 * the grid gone, the Files destination's cohort switch is the way to each: it opens on Just me, and a choice opens
 * `Screen.Files(cohort)`, still on Files, with no back arrow between them.
 */
class FilesCohortReachTest {

    private val community = CommunityRoom(communityId = "chat:room:v1:b", name = "Bakery", tier = "community", memberCount = 3)
    private val pair = CommunityRoom(communityId = "chat:pair:v1:a", name = "Ada", tier = "community", kind = "pair")

    @Test
    fun eachCohortIsAChoiceWhereTheNodeHasThatCircle() {
        assertEquals(
            listOf(FilesCohorts.SELF, FilesCohorts.FAMILY, FilesCohorts.COMMUNITY),
            FilesCohorts.choices(FilesCohorts.SELF, hasHousehold = true, communityRooms = listOf(community)),
        )
        assertEquals(listOf(FilesCohorts.SELF, FilesCohorts.COMMUNITY), FilesCohorts.choices(FilesCohorts.SELF, hasHousehold = false, communityRooms = listOf(community)))
        assertEquals(listOf(FilesCohorts.SELF, FilesCohorts.FAMILY), FilesCohorts.choices(FilesCohorts.SELF, hasHousehold = true, communityRooms = null))
        // A two-person chat is not a community; with Just me alone there is nothing to choose, and no row.
        assertEquals(emptyList(), FilesCohorts.choices(FilesCohorts.SELF, hasHousehold = false, communityRooms = listOf(pair)))
        // The circle being looked at is always a choice, even before its read answers again.
        assertTrue(FilesCohorts.FAMILY in FilesCohorts.choices(FilesCohorts.FAMILY, hasHousehold = false, communityRooms = null))
    }

    @Test
    fun eachCohortOpensOnTheFilesDestinationWithNoBackArrow() {
        assertEquals(Screen.Files(FilesCohorts.SELF), firstPage(ShellDestination.FILES))
        for (cohort in listOf(FilesCohorts.SELF, FilesCohorts.FAMILY, FilesCohorts.COMMUNITY)) {
            assertEquals(ShellDestination.FILES, destinationOf(Screen.Files(cohort)), cohort)
            assertNull(destinationsBack(Screen.Files(cohort), hasAgent = false), "$cohort: a cohort is Files' first page")
        }
    }

    /** CIRISApp's Files arm draws the switch, and a choice opens that cohort's screen. */
    @Test
    fun theFilesDestinationDrawsTheSwitch() {
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        val app = roots.map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.first { it.exists() }.readText()
        val arm = app.substringAfter("is Screen.Files -> ").substringBefore("} // close filesScreens")
        assertTrue("FilesCohortSwitch(" in arm, "the Files destination draws no cohort switch")
        assertTrue("onPick = { picked -> currentScreen = Screen.Files(picked) }" in arm, "a choice does not open its cohort")
        for (c in listOf("\"family\" ->", "\"community\" ->")) assertTrue(c in arm, "the Files arm draws no $c cohort")
    }
}
