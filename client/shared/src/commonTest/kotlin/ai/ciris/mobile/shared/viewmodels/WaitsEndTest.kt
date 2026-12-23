package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.models.chat.PairPhase
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** No wait in the open chat lasts without the screen saying so and offering something (CSD-091 section 2.3.1). */
class WaitsEndTest {
    private val dispatcher = StandardTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private var says = FoundChat(ChatWithPerson.WAITING_FOR_THEM, "room")
    private var looks = 0
    private var sent = 0
    private val opens by lazy { ContactOpens(find = { _, _ -> looks++; says }) { _, _, _ -> sent++; error("nothing is sent") }.also { made += it } }
    private val vm by lazy { UserChatViewModel(CIRISApiClient(baseUrl = "http://node.invalid:4243"), { "http://node.invalid:4243" }, opens = opens).also { made += it } }

    @Test
    fun aWaitThatLastsSaysSoAndLookAgainBeginsItAnew() = runTest(dispatcher) {
        vm.enter("room", "ann"); runCurrent()
        assertEquals(PairPhase.WAITING_FOR_THEM, vm.pairPhase.value)
        assertFalse(vm.waitedLong.value)
        // The screen's own looks do not start the wait again.
        repeat(7) { advanceTimeBy(15_000); vm.recheck(); runCurrent() }
        assertFalse(vm.waitedLong.value)
        advanceTimeBy(15_001)
        assertTrue(vm.waitedLong.value, "two minutes")
        val before = looks
        vm.lookAgain(); runCurrent()
        assertEquals(before + 1, looks)
        assertFalse(vm.waitedLong.value)
        advanceTimeBy(WAIT_SAYS_MS + 1)
        assertTrue(vm.waitedLong.value)
        assertEquals(0, sent)
        // Under the test's own clock: the last clean-up can only join what has already ended.
        made.forEach { it.viewModelScope.cancel() }; runCurrent()
    }

    @Test
    fun joiningEndsTheSameWayAndAnOpenChatIsNoWait() = runTest(dispatcher) {
        says = FoundChat(ChatWithPerson.NOT_KNOWN)
        opens.accepted("http://node.invalid:4243", "ann", "theirs")
        vm.enter("theirs", "ann"); runCurrent()
        assertEquals(PairPhase.JOINING, vm.pairPhase.value)
        advanceTimeBy(WAIT_SAYS_MS + 1)
        assertTrue(vm.waitedLong.value)
        // Another person's chat begins its own wait.
        says = FoundChat(ChatWithPerson.GETTING_CHATS)
        vm.enter("", "bob"); runCurrent()
        assertEquals(ChatWithPerson.GETTING_CHATS, vm.looked.value?.state)
        assertFalse(vm.waitedLong.value)
        vm.enterRoom("garden", "Garden", 5); runCurrent()
        assertNull(vm.looked.value)
        advanceTimeBy(WAIT_SAYS_MS + 1)
        assertFalse(vm.waitedLong.value, "a room that is open waits for nobody")
        assertEquals(0, sent)
        // Under the test's own clock: the last clean-up can only join what has already ended.
        made.forEach { it.viewModelScope.cancel() }; runCurrent()
    }
}
