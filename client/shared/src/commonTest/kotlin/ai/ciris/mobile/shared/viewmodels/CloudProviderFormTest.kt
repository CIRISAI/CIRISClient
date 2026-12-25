package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CheckState
import ai.ciris.mobile.shared.api.LlmConfigCheck
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CSD-021's cloud form: a check is about one provider and one key, and goes with either of them (CIRISClient#80, #706). */
@OptIn(ExperimentalCoroutinesApi::class)
class CloudProviderFormTest {
    private fun model(id: String, compatible: Boolean = false, recommended: Boolean = false) = ModelInfo(id, id, compatible, recommended)
    private val live = LlmConfigCheck(
        key = CheckState.OK, models = CheckState.OK,
        availableModels = listOf(model("a"), model("b", compatible = true), model("c", recommended = true)),
    )
    private val saved = live.copy(key = CheckState.UNKNOWN, models = CheckState.DEGRADED)

    private fun TestScope.form(ask: suspend (CloudProvider, String) -> LlmConfigCheck) = CloudProviderForm(this, ask)

    @Test
    fun whatACheckBroughtGoesWithTheKeyAndWithTheProvider() = runTest(UnconfinedTestDispatcher()) {
        for (change in listOf<CloudProviderForm.() -> Unit>({ typeKey("sk-2") }, { typeKey("") }, { pickProvider("groq") })) {
            val form = form { _, _ -> live }
            form.typeKey("sk-1"); form.runCheck()
            assertEquals(live, form.check.answer())
            assertEquals("c", form.model, "the provider's own recommended one is picked for the person")
            form.change()
            assertEquals(LlmRead.Idle, form.check, "a verdict on a key that is no longer there")
            assertTrue(form.models.isEmpty())
            assertNull(form.model)
            assertNull(form.take(), "nothing is added without a model of the key that is there")
        }
    }

    /** CIRISClient#744: the key of one provider was checked with the next one. */
    @Test
    fun aKeyGoesWithTheProviderItWasTypedFor() = runTest(UnconfinedTestDispatcher()) {
        val asked = mutableListOf<Pair<String, String>>()
        val form = form { provider, key -> asked += provider.id to key; live }
        form.typeKey("sk-openai")
        form.pickProvider("mistral")
        assertEquals("", form.key)
        assertFalse(form.canCheck, "there is no key for this provider")
        form.runCheck()
        form.typeKey("sk-mistral"); form.runCheck()
        form.pickProvider("openai")
        assertEquals("", form.key, "going back brings no key back either")
        form.runCheck()
        assertEquals(listOf("mistral" to "sk-mistral"), asked)
    }

    @Test
    fun anAnswerThatComesAfterTheChangeIsNotTaken() = runTest(UnconfinedTestDispatcher()) {
        val answer = CompletableDeferred<LlmConfigCheck>()
        val form = form { _, _ -> answer.await() }
        form.typeKey("sk-1"); form.runCheck()
        assertEquals(LlmRead.Loading, form.check)
        assertFalse(form.canCheck, "one check at a time")
        form.typeKey("sk-2")
        answer.complete(live)
        assertEquals(LlmRead.Idle, form.check)
        assertNull(form.model)
        assertTrue(form.canCheck)
    }

    @Test
    fun typingTheSameAgainKeepsTheAnswer() = runTest(UnconfinedTestDispatcher()) {
        val form = form { _, _ -> live }
        form.typeKey("sk-1"); form.runCheck()
        form.typeKey("sk-1"); form.pickProvider(form.provider.id)
        assertEquals(live, form.check.answer())
    }

    /** A saved list is no proof that the provider serves any of it: the person chooses (CIRISAgent#1062). */
    @Test
    fun noModelIsPickedFromASavedListAndNoneThatIsNotOffered() = runTest(UnconfinedTestDispatcher()) {
        val form = form { _, _ -> saved }
        form.typeKey("sk-1"); form.runCheck()
        assertNull(form.model)
        form.pickModel("gpt-imagined")
        assertNull(form.model)
        form.pickModel("a")
        assertEquals("a", form.model)
    }

    @Test
    fun aCheckThatFailedIsAFailureAndCanBeMadeAgain() = runTest(UnconfinedTestDispatcher()) {
        var asked = 0
        val form = form { _, _ -> asked++; throw RuntimeException("no route to host") }
        form.typeKey("sk-1"); form.runCheck()
        assertEquals("error", form.check.stateWord())
        assertEquals(1, asked, "asked once, not again by itself")
        assertTrue(form.canCheck)
    }

    @Test
    fun whatIsTakenIsWhatWasOnTheScreenAndTheKeyIsGoneAfterIt() = runTest(UnconfinedTestDispatcher()) {
        var checked: Pair<String, String>? = null
        val form = form { provider, key -> checked = provider.id to key; live }
        form.toggle()
        form.pickProvider("mistral"); form.typeKey("  sk-secret\n"); form.runCheck()
        assertEquals("mistral" to "sk-secret", checked)
        form.pickModel("b")
        val taken = form.take()!!
        assertEquals(Triple("mistral", "sk-secret", "b"), Triple(taken.provider.id, taken.key, taken.model))
        assertFalse("sk-secret" in taken.toString())
        assertEquals("", form.key)
        assertFalse(form.isOpen)
        assertEquals(LlmRead.Idle, form.check)
        assertNull(form.take(), "it is sent once")
    }

    /** The AI assistant asks api.openai.com for an id it has no address for, with whatever key it was given. */
    @Test
    fun everyProviderHasAnAddressOfItsOwn() {
        assertEquals(CLOUD_PROVIDERS.size, CLOUD_PROVIDERS.map { it.baseUrl }.toSet().size)
        assertEquals(CLOUD_PROVIDERS.size, CLOUD_PROVIDERS.map { it.id }.toSet().size)
        for (provider in CLOUD_PROVIDERS) {
            assertTrue(provider.baseUrl.startsWith("https://"), provider.id)
            assertEquals(provider.id == "openai", "api.openai.com" in provider.baseUrl, provider.id)
        }
    }
}
