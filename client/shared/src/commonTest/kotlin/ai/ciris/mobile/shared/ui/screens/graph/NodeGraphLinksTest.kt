package ai.ciris.mobile.shared.ui.screens.graph

import ai.ciris.mobile.shared.models.NodeProfile
import ai.ciris.mobile.shared.models.federation.DelegationDto
import ai.ciris.mobile.shared.viewmodels.ConsentObjectsState
import ai.ciris.mobile.shared.viewmodels.GrantDirectionState
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** CSD-035: a line in the graph says that something was answered. What was not asked, or not granted, draws none. */
class NodeGraphLinksTest {
    private val home = NodeProfile(id = "home", name = "Home", baseUrl = "http://127.0.0.1:4243", isLocal = true, isOwned = true)
    private val cabin = NodeProfile(id = "cabin", name = "Cabin", baseUrl = "", isOwned = true)

    private fun graph(
        rows: List<NodeProfile> = listOf(home, cabin),
        delegations: List<DelegationDto>? = null,
        consent: ConsentObjectsState = ConsentObjectsState(),
    ) = buildNodeGraph(rows, "home", delegations, consent, you = "Sie")

    private fun NodeGraphData.lines(category: EdgeCategory) =
        edges.filter { it.category == category }.map { "${byId.getValue(it.source).label} > ${byId.getValue(it.target).label}" }

    @Test
    fun a_pair_that_is_only_named_is_no_consent() {
        for (state in GrantDirectionState.entries.filter { it != GrantDirectionState.GRANTED }) {
            val pair = ConsentObjectsState(nodeA = home, nodeB = cabin, aToB = state, bToA = state)
            assertEquals(emptyList(), graph(consent = pair).lines(EdgeCategory.CONSENT), "$state is no consent")
        }
        val one = ConsentObjectsState(nodeA = home, nodeB = cabin, aToB = GrantDirectionState.GRANTED)
        assertEquals(listOf("Home > Cabin"), graph(consent = one).lines(EdgeCategory.CONSENT))
    }

    @Test
    fun a_device_the_answer_does_not_list_is_not_drawn_as_the_persons() {
        val unlisted = home.copy(isOwned = false)
        assertEquals(listOf("Sie > Cabin"), graph(rows = listOf(unlisted, cabin)).lines(EdgeCategory.STEWARDSHIP))
    }

    @Test
    fun an_assistant_is_drawn_from_an_answer_only() {
        assertEquals(emptyList(), graph(delegations = null).vertices.filter { it.kind == NodeVertexKind.AGENT })
        val answered = graph(delegations = listOf(DelegationDto(clientId = "scout", scope = "owner:act-on-behalf")))
        assertEquals(listOf("scout"), answered.vertices.filter { it.kind == NodeVertexKind.AGENT }.map { it.label })
        assertEquals(listOf("Sie > scout"), answered.lines(EdgeCategory.PARTNERSHIP))
    }

    @Test
    fun the_arrow_of_a_link_points_the_same_way_where_one_reads_from_the_right() {
        // The other end's name stands to the right of the arrow, or, in Arabic, to the left of it.
        assertEquals("→", linkArrow(outgoing = true, LayoutDirection.Ltr))
        assertEquals("←", linkArrow(outgoing = false, LayoutDirection.Ltr))
        assertEquals("←", linkArrow(outgoing = true, LayoutDirection.Rtl))
        assertEquals("→", linkArrow(outgoing = false, LayoutDirection.Rtl))
    }

    @Test
    fun the_person_is_called_what_the_page_calls_them() {
        assertEquals("Sie", graph(rows = emptyList()).vertices.single().label)
        assertEquals("ada", ownerShortName("ada-1a2b3c"))
        assertNull(ownerShortName(null))
        assertNull(ownerShortName(" "))
    }
}
