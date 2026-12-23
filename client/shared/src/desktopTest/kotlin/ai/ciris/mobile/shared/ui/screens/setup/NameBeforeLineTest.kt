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
}
