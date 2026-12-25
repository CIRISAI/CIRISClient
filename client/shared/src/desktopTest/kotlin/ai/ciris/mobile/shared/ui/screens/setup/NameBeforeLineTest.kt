package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.auth.PreviousName
import ai.ciris.mobile.shared.auth.PreviousNameStore
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The line under the name on step 1 after a Start over: drawn, in the person's words, and only then. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class NameBeforeLineTest {
    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private val seen get() = FirstRunKit.registered

    private fun store(name: PreviousName?) = object : PreviousNameStore {
        override suspend fun load() = name
        override suspend fun clear() = Unit
    }

    private fun lineFor(before: PreviousName?, typed: String? = null): String? =
        SetupRig(nativeProvider = false, before = store(before)).use { r ->
            r.node.signin = { ai.ciris.mobile.shared.models.SigninState(claimed = false, providers = emptyList()) }
            r.scene().use { s ->
                s.frames(30)
                r.vm.setAge(ai.ciris.mobile.shared.viewmodels.AgeAnswer.ADULT)
                if (typed != null) r.vm.setName(typed)
                s.frames(30)
                assertNotNull(seen[SetupTags.NAME], "the name field is drawn")
                seen[SetupTags.NAME_BEFORE]?.text
            }
        }

    @Test
    fun itSaysWhatTheNameMeansForTheCirisId() {
        val before = PreviousName("Ada", leads = true)
        assertEquals("This is the name you used before. Keep it to keep your CIRIS ID.", lineFor(before))
        assertEquals("With another name you get a new CIRIS ID, and the people you know won't recognize you.", lineFor(before, "Bob"))
        assertNull(lineFor(before, ""))
        assertNull(lineFor(null))
        assertNull(lineFor(null, "Ada"))
    }

    /** Apply over a node that refuses the CIRIS ID with [reasonId] and [held]. */
    private fun <T> stopped(reasonId: String, held: String, check: (SetupRig, FirstRunKit.Scene) -> T): T =
        SetupRig(hasAgent = false, nativeProvider = false).use { r ->
            r.node.signin = { ai.ciris.mobile.shared.models.SigninState(claimed = false, providers = emptyList()) }
            r.node.mint = { _, _, _ ->
                throw ai.ciris.mobile.shared.viewmodels.RecordingSetupNode.refusal(409, reasonId, """{"reason_id":"$reasonId"$held}""")
            }
            r.scene().use { s ->
                s.frames(30)
                r.vm.setAge(ai.ciris.mobile.shared.viewmodels.AgeAnswer.ADULT)
                r.vm.setName("Anna")
                r.vm.edit { it.copy(signIn = ai.ciris.mobile.shared.viewmodels.SignInChoice.Local("anna", "correct-horse", "correct-horse")) }
                while (!r.vm.state.value.isReview) check(r.vm.next()) { "${r.vm.state.value.missing}" }
                check(r.vm.apply(claimPin = { "PIN-1234" }))
                s.frames(60)
                check(r, s)
            }
        }

    private val back = "step_setup_review__back.review"

    /** The sentence the line of the CIRIS ID draws for how it stands: the line gives its reason no tag. */
    private fun reason(r: SetupRig): String? {
        var said: String? = null
        FirstRunKit.Scene(390, 200, 1f) {
            FirstRunKit.Themed {
                val s = r.vm.state.value
                val item = ai.ciris.mobile.shared.viewmodels.ApplyItem.IDENTITY
                said = (applyStatus(item, s.apply.outcome(item), s) as? ai.ciris.mobile.shared.ui.primitives.ApplyStatus.Failed)?.reason
            }
        }.use { it.frames(10) }
        return said
    }

    @Test
    fun aTakenNameSaysWhatToDoAndBackLeadsToTheName() =
        stopped("self_identity.alias_held", ""","held":{"alias":"anna","backend":"software","key_id":"k","active":false}""") { r, s ->
            assertEquals("This name was used on this device before, with a CIRIS ID it can't go back to. Choose another name.", reason(r))
            assertNotNull(seen[back], "no way back: ${seen.keys}")
            kotlin.test.assertTrue(ai.ciris.mobile.shared.platform.TestAutomation.triggerClick(back))
            s.frames(40)
            assertEquals("Anna", seen[SetupTags.NAME]?.text)
            assertEquals("claim" in r.node.calls, false)
        }

    @Test
    fun anotherRefusalKeepsItsSentenceAndBackLeadsToTheNameToo() =
        stopped("self_identity.owner_unreadable", "") { r, s ->
            assertNotNull(seen[SetupTags.FINISH_UNCLAIMED])
            // CSD-147's `review_back`: nothing was made or claimed, so the way back is open whatever the reason.
            kotlin.test.assertTrue(ai.ciris.mobile.shared.platform.TestAutomation.triggerClick(back), "no way back: ${seen.keys}")
            s.frames(40)
            assertEquals("Anna", seen[SetupTags.NAME]?.text)
            assertEquals("claim" in r.node.calls, false)
        }
}
