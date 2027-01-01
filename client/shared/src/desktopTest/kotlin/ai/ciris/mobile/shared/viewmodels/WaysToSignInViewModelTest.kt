package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.auth.SeenWays
import ai.ciris.mobile.shared.auth.SignInWay
import ai.ciris.mobile.shared.auth.SignInWays
import ai.ciris.mobile.shared.auth.WaysAnswer
import ai.ciris.mobile.shared.auth.WaysApi
import ai.ciris.mobile.shared.auth.WaysOffer
import ai.ciris.mobile.shared.models.HeldHandoff
import ai.ciris.mobile.shared.models.OAuthHandoffPoll
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A device with a list of ways, that changes it as it is asked. */
internal class FakeWays(var ways: SignInWays = SignInWays(listOf(GOOGLE))) : WaysApi {
    var offers: WaysOffer? = WaysOffer(listOf("apple", "google"), password = true, endOthers = true, endEverybody = true)
    var unread: Exception? = null
    var answer: WaysAnswer = WaysAnswer.Done()
    var reads = 0
    val asked = mutableListOf<String>()
    var poll: OAuthHandoffPoll = OAuthHandoffPoll.Held(HeldHandoff(hold = "hold-1", provider = "apple", externalId = "x"))
    /** What stands there once a sign-in was added. */
    var adds = listOf(APPLE)
    private fun did(what: String, then: () -> Unit = {}): WaysAnswer { asked += what; if (answer is WaysAnswer.Done) then(); return answer }
    override suspend fun offer() = offers
    override suspend fun list(): SignInWays { reads++; unread?.let { throw it }; return ways }
    override suspend fun remove(id: String) = did("remove $id") { ways = ways.copy(links = ways.links.filter { it.id != id }) }
    override suspend fun add(provider: String, hold: String?, idToken: String?) = did("add $provider hold=$hold token=$idToken") { ways = ways.copy(links = ways.links + adds) }
    override suspend fun password(password: String, username: String?) = did("password for $username") { ways = ways.copy(password = true) }
    override suspend fun endOthers(everybody: Boolean) = did("end everybody=$everybody")
    override fun holdUrl(provider: String, nonce: String) = "http://127.0.0.1/$provider?$nonce"
    override suspend fun poll(nonce: String) = poll

    companion object {
        val GOOGLE = SignInWay("g1", "google", "e…c@example.com", "2026-12-20T10:00:00Z")
        val APPLE = SignInWay("a1", "apple", null, "2026-12-25T10:00:00Z")
    }
}

internal class FakeSeen(var ids: Set<String>? = null) : SeenWays {
    var fails = false
    override suspend fun read(): Set<String>? { check(!fails); return ids }
    override suspend fun write(ids: Set<String>) { check(!fails); this.ids = ids }
}

/** **Nobody's way in stands there unseen, and every change is the device's list read again** (CSD-154). */
class WaysToSignInViewModelTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun vm(api: FakeWays, seen: FakeSeen = FakeSeen(setOf("g1"))) =
        WaysToSignInViewModel(api, seen, intervalMs = 1, nonce = { "n" }).also { made += it }
    private fun until(what: () -> Boolean) { var n = 0; while (!what()) { check(n++ < 400) { "never happened" }; Thread.sleep(5) } }
    private fun WaysToSignInViewModel.links() = assertIs<WaysList.Loaded>(list.value).ways.links.map { it.id }

    @Test
    fun theFirstReadingOnlyFillsTheMemoryAndALaterWayIsToldUntilItIsAnswered() {
        val api = FakeWays(); val seen = FakeSeen()
        val vm = vm(api, seen).also { it.sessionStarted() }
        assertNull(vm.news.value); assertEquals(setOf("g1"), seen.ids)
        api.ways = SignInWays(listOf(FakeWays.GOOGLE, FakeWays.APPLE))
        vm.sessionStarted(); assertEquals("a1", vm.news.value?.id)
        // Not answered: told again, also by another start of the app.
        assertEquals("a1", vm(api, seen).also { it.sessionStarted() }.news.value?.id)
        vm.thatWasMe(); assertNull(vm.news.value); assertEquals(setOf("g1", "a1"), seen.ids)
        vm.sessionStarted(); assertNull(vm.news.value)
    }

    @Test
    fun thatWasntMeAsksAndThenRemovesIt() {
        val api = FakeWays(SignInWays(listOf(FakeWays.GOOGLE, FakeWays.APPLE)))
        val vm = vm(api).also { it.sessionStarted(); it.thatWasntMe() }
        assertEquals(WaysAsk.Remove(FakeWays.APPLE, unknown = true), vm.ask.value); assertTrue(api.asked.isEmpty(), "asked first")
        vm.dismissAsk(); assertEquals("a1", vm.news.value?.id, "not answered")
        vm.thatWasntMe(); vm.confirm()
        assertEquals(listOf("remove a1"), api.asked); assertNull(vm.news.value); assertEquals(listOf("g1"), vm.links())
    }

    @Test
    fun theOneJustAddedIsntToldAndAnotherThatCameWithItIs() {
        val api = FakeWays(); val vm = vm(api).also { it.open() }
        var opened = ""
        vm.add("apple") { opened = it; true }
        until { api.asked.isNotEmpty() && vm.links().size == 2 }
        assertEquals("http://127.0.0.1/apple?n", opened); assertEquals(listOf("add apple hold=hold-1 token=null"), api.asked)
        assertNull(vm.news.value); assertNull(vm.adding.value)
        // Two of that provider at once: which one was theirs can't be told apart, so neither is taken for it.
        val two = FakeWays().also { it.adds = listOf(FakeWays.APPLE, FakeWays.APPLE.copy(id = "a2")) }
        val vm2 = vm(two).also { it.open(); it.addWithToken("apple", "tok") }
        assertEquals(listOf("add apple hold=null token=tok"), two.asked); assertEquals("a1", vm2.news.value?.id)
        vm2.thatWasMe(); assertEquals("a2", vm2.news.value?.id)
    }

    @Test
    fun whatTheBrowserEndsInIsSaidAndNothingIsAdded() {
        for ((poll, want) in listOf(
            OAuthHandoffPoll.Failed("auth.oauth.cancelled", "failed") to WaysSaid(reasonId = "auth.oauth.cancelled", wrong = true),
            OAuthHandoffPoll.Ready(ai.ciris.mobile.shared.models.OAuthHandoff(accessToken = "s")) to WaysSaid(listOf("mobile.setup_you_signin_failed"), wrong = true),
        )) {
            val api = FakeWays().also { it.poll = poll }; val vm = vm(api).also { it.open() }
            vm.add("apple") { false }
            until { vm.said.value != null }
            assertEquals(want, vm.said.value); assertTrue(api.asked.isEmpty(), "${api.asked}")
        }
    }

    /** A change the device refused, or nobody knows of, changes nothing here: the list says what is. */
    @Test
    fun aNoIsSaidAndNoAnswerIsNotANo() {
        for ((answer, want) in listOf(
            WaysAnswer.Refused("auth.oauth.link_last_way_in") to WaysSaid(reasonId = "auth.oauth.link_last_way_in", wrong = true),
            WaysAnswer.NoAnswer to WaysSaid(listOf("mobile.invites_no_answer"), wrong = true),
        )) {
            val api = FakeWays().also { it.answer = answer }; val vm = vm(api).also { it.open() }
            val before = api.reads
            vm.askRemove(FakeWays.GOOGLE); vm.confirm()
            assertEquals(want, vm.said.value); assertEquals(before + 1, api.reads); assertEquals(listOf("g1"), vm.links())
        }
    }

    @Test
    fun whatEndedIsSaidAndEverybodyIsAskedAboutFirst() {
        val api = FakeWays().also { it.answer = WaysAnswer.Done(othersEnded = true) }
        val vm = vm(api).also { it.open(); it.endOthers() }
        assertEquals(WaysSaid(listOf("mobile.signin_ways_out_else_done")), vm.said.value)
        vm.askEverybody(); assertEquals(1, api.asked.size, "asked first"); vm.confirm()
        assertEquals(listOf("end everybody=false", "end everybody=true"), api.asked)
        vm.askPassword(); assertEquals(WaysAsk.Password(change = false), vm.ask.value); vm.setPassword("long enough", " eric ")
        assertEquals("password for eric", api.asked.last()); assertEquals(WaysSaid(listOf("mobile.signin_ways_out_else_done")), vm.said.value)
    }

    // csd-case: CSD-154 ways=failed
    @Test
    fun whoeverIsntItsOwnerSeesNothingAndAReadThatFailedIsSaid() {
        for ((status, want) in listOf(401 to WaysList.NotOffered, 403 to WaysList.NotOffered, 404 to WaysList.NotOffered, 503 to WaysList.Unread)) {
            assertEquals(want, vm(FakeWays().also { it.unread = NodeRefusal(null, null, status) }).also { it.open() }.list.value, "$status")
        }
        val none = FakeWays().also { it.offers = null }
        assertEquals(WaysList.NotOffered, vm(none).also { it.open() }.list.value); assertEquals(0, none.reads, "nothing is asked of a device that has no such list")
    }

    /** Each change with each of its ends: what goes out, what is said, that no question stays open, and that the list is read again. */
    // csd-case: CSD-154 remove=done:ended
    // csd-case: CSD-154 remove=done:kept
    // csd-case: CSD-154 remove=refused
    // csd-case: CSD-154 remove=failed
    // csd-case: CSD-154 add=done
    // csd-case: CSD-154 add=refused
    // csd-case: CSD-154 add=failed
    // csd-case: CSD-154 end_mine=done
    // csd-case: CSD-154 end_mine=refused
    // csd-case: CSD-154 end_mine=failed
    // csd-case: CSD-154 end_all=done
    // csd-case: CSD-154 end_all=refused
    // csd-case: CSD-154 end_all=failed
    // csd-case: CSD-154 write.password=done:ended
    // csd-case: CSD-154 write.password=done:kept
    // csd-case: CSD-154 write.password=refused
    // csd-case: CSD-154 write.password=failed
    // csd-case: CSD-154 first_password=done:ended
    // csd-case: CSD-154 first_password=done:kept
    // csd-case: CSD-154 first_password=refused
    // csd-case: CSD-154 first_password=failed
    // csd-case: CSD-154 result=ended
    // csd-case: CSD-154 result=kept
    // csd-case: CSD-154 result=refused
    // csd-case: CSD-154 result=failed
    @Test
    fun everyChangeEndsInWhatTheDeviceSaid() {
        val done = "mobile.signin_ways_out_else_done"
        class Change(val sends: String, val ended: List<String>, val kept: String?, val password: Boolean = false, val press: (WaysToSignInViewModel) -> Unit)
        for (c in listOf(
            Change("remove g1", listOf(done), kept = "remove") { it.askRemove(FakeWays.GOOGLE); it.confirm() },
            Change("add apple hold=null token=t", listOf(done), kept = null) { it.addWithToken("apple", "t") },
            Change("end everybody=false", listOf(done), kept = null) { it.endOthers() },
            Change("end everybody=true", listOf("mobile.signin_ways_out_all_done", done), kept = null) { it.askEverybody(); it.confirm() },
            Change("password for eric", listOf(done), kept = "password") { it.askPassword(); it.setPassword("long enough", "eric") },
            Change("password for null", listOf(done), kept = "password", password = true) { it.askPassword(); it.setPassword("another one", null) },
        )) for ((answer, said) in listOfNotNull(
            WaysAnswer.Done(othersEnded = true) to WaysSaid(c.ended),
            (WaysAnswer.Done(othersEnded = false) to WaysSaid(listOf("mobile.signin_ways_${c.kept}_others_kept"), wrong = true, othersKept = true)).takeIf { c.kept != null },
            // A device that doesn't say what became of the others: nothing is said of them.
            (WaysAnswer.Done(othersEnded = null) to null).takeIf { c.kept != null },
            WaysAnswer.Refused("auth.loopback_only") to WaysSaid(reasonId = "auth.loopback_only", wrong = true),
            WaysAnswer.NoAnswer to WaysSaid(listOf("mobile.invites_no_answer"), wrong = true),
        )) {
            val api = FakeWays(SignInWays(listOf(FakeWays.GOOGLE), password = c.password)).also { it.answer = answer }
            val vm = vm(api).also { it.open() }
            val before = api.reads
            c.press(vm)
            assertEquals(listOf(c.sends), api.asked, "$answer"); assertEquals(said, vm.said.value, "${c.sends} $answer")
            assertNull(vm.ask.value); assertEquals(false, vm.working.value); assertEquals(before + 1, api.reads, "${c.sends} $answer: the list is read again")
        }
    }

    /** Whose device it is isn't known, or the memory can't be read: nothing is told, and nothing is written over it. */
    @Test
    fun withoutItsMemoryNothingIsTold() {
        val seen = FakeSeen(setOf("other")).also { it.fails = true }
        val vm = vm(FakeWays(), seen).also { it.sessionStarted() }
        assertNull(vm.news.value); assertEquals(setOf("other"), seen.ids); assertEquals(listOf("g1"), vm.links())
        vm.clearSessionState(); assertEquals(WaysList.NotOffered, vm.list.value)
    }
}
