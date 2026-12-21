package ai.ciris.mobile.shared.ui.screens.files

import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.nav.CohortScope
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipKind
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.circleName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * WHICH CIRCLE'S FILES (CSD-007; CSD-149 §2.7, gap `files-one-list`): the interim on the Files destination until Files
 * is the one list across every circle that §2.7 places there. The old grid opened one circle's files from each circle's
 * Files tab (Just me, Family, Communities); with the grid gone (CIRISClient#547) this row is the way to the household's
 * and the community rooms' files. Each choice opens `Screen.Files(cohort)`, the screen the grid's tab opened.
 *
 * A choice is drawn only where this device's node has that circle for the person: Family once the households read
 * answered with a household, Communities once the rooms read answered with a room that is not a two-person chat. Just me
 * is always there. The circle being looked at is always drawn, so the row never hides where the person stands. With one
 * choice the row is not drawn at all.
 */
object FilesCohorts {
    const val SELF = "self"
    const val FAMILY = "family"
    const val COMMUNITY = "community"

    /** The row's tag, and each choice's (`opt_files_cohort.<cohort>`). */
    const val TAG = "opt_files_cohort"

    /** The circle each cohort is, for its name (`nav.circle.*`). */
    fun circleOf(cohort: String): CohortScope = when (cohort) {
        FAMILY -> CohortScope.FAMILY
        COMMUNITY -> CohortScope.GLOBAL_COMMUNITIES
        else -> CohortScope.AGENT
    }

    /** The choices to draw, in circle order; empty when there is only one. */
    fun choices(current: String, hasHousehold: Boolean, communityRooms: List<CommunityRoom>?): List<String> {
        val all = listOfNotNull(
            SELF,
            FAMILY.takeIf { hasHousehold || current == FAMILY },
            COMMUNITY.takeIf { communityRooms.orEmpty().any { !it.isTwoPersonChat } || current == COMMUNITY },
        )
        return if (all.size > 1) all else emptyList()
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun FilesCohortSwitch(choices: List<String>, current: String, onPick: (String) -> Unit) {
    if (choices.isEmpty()) return
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testable(FilesCohorts.TAG, current),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (cohort in choices) {
            Chip(
                ChipSpec(
                    circleName(FilesCohorts.circleOf(cohort)), tag = "${FilesCohorts.TAG}.$cohort",
                    kind = ChipKind.FILTER, selected = cohort == current, onClick = { onPick(cohort) },
                ),
            )
        }
    }
}
