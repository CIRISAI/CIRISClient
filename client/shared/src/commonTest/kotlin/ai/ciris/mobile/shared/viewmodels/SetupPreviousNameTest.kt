package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.federation.MintedIdentity
import ai.ciris.mobile.shared.auth.AppStore
import ai.ciris.mobile.shared.auth.NAME_KEEPS_ID
import ai.ciris.mobile.shared.auth.NAME_MAKES_NEW_ID
import ai.ciris.mobile.shared.auth.PreviousName
import ai.ciris.mobile.shared.auth.PreviousNameStore
import ai.ciris.mobile.shared.auth.aliasOf
import ai.ciris.mobile.shared.auth.forgetEndedSession
import ai.ciris.mobile.shared.auth.previousNameLine
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.models.SetupOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * AFTER START OVER THE NAME LEADS BACK TO THE SAME CIRIS ID (CSD-039 section 1.1, CSD-083).
 *
 * One device: what the app keeps ([Kept]) and what the node keeps of keys ([Home], the server's own rule for an alias)
 * both outlive a Start over, as they do on a real one. Each setup is a new wizard, which is also what a restart of the
 * app is.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SetupPreviousNameTest {
    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); PersonNames.forgetAll() }
    private val made = mutableListOf<SetupViewModel>()
    @AfterTest fun tearDown() {
        made.forEach { it.resetState() }
        stopViewModels(made)
        PersonNames.forgetAll()
        Dispatchers.resetMain()
    }

    private class Kept : AppStore {
        val m = mutableMapOf<String, String>()
        override suspend fun get(key: String) = m[key]
        override suspend fun save(key: String, value: String) { m[key] = value }
        override suspend fun clear() = m.clear()
    }

    /** The keys a home holds, by alias, and the one a claim signs with. */
    private class Home {
        val keys = mutableMapOf<String, String>()
        var active: String? = null
        fun node() = RecordingSetupNode().also { n ->
            n.mint = { label, _, _ ->
                val alias = aliasOf(label.orEmpty()).ifEmpty { "node-user" }
                keys[alias]?.let { held ->
                    throw RecordingSetupNode.refusal(
                        409, SetupViewModel.ALIAS_HELD,
                        """{"reason_id":"self_identity.alias_held","held":{"alias":"$alias","backend":"software","key_id":"$held","active":${active == alias}}}""",
                    )
                }
                active = alias
                MintedIdentity(keyId = "id-of-$alias".also { keys[alias] = it }, fedcode = "CIRIS-V2-X")
            }
        }
    }

    private val kept = Kept()
    private val home = Home()
    private lateinit var node: RecordingSetupNode

    /** The wizard opened: a new view model, as after a restart of the app. */
    private suspend fun wizard(here: Boolean = true): SetupViewModel {
        node = home.node()
        val vm = SetupViewModel(
            FakeCIRISApiClientForBilling(),
            hasAgent = false,
            nodeOverride = node,
            addDeviceApiOverride = RecordingAddDevice(),
            setupOptionsOverride = RecordingOptions(SetupOptions.fromBody(Json.parseToJsonElement("{}"))),
            deviceStore = { k, v -> kept.save(k, v) },
            previousNameStore = object : PreviousNameStore {
                override suspend fun load() = if (here) PreviousName.of(kept.get(PreviousName.NEXT_KEY)) else null
                override suspend fun clear() { if (here) kept.m.remove(PreviousName.NEXT_KEY) }
            },
            signInAlwaysRequired = false,
            nativeProviderSignIn = true,
            itemTimeoutMs = 5_000,
        ).also { made += it }
        vm.loadPreviousName()
        return vm
    }

    private val SetupViewModel.name get() = state.value.changes.name
    private val SetupViewModel.line get() = state.value.previousNameLine

    /** Set up with the name in the field, or [name] typed over it. Returns how Apply stood. */
    private suspend fun SetupViewModel.setUp(name: String? = null): ApplyState {
        useLocalSignIn()
        if (name != null) setName(name)
        setAge(AgeAnswer.ADULT)
        edit { it.copy(signIn = SignInChoice.Local("me", "correct-horse", "correct-horse")) }
        while (!state.value.isReview) assertTrue(next(), "${state.value.step}: ${state.value.missing}")
        assertTrue(apply(claimPin = { "PIN-1234" }))
        repeat(500) {
            if (state.value.apply.phase !in setOf(ApplyPhase.NOT_STARTED, ApplyPhase.RUNNING)) return state.value.apply
            delay(10)
        }
        error("apply did not settle: ${state.value.apply}")
    }

    private suspend fun startOver() = forgetEndedSession(kept, everything = false)

    @Test
    fun theNameTypedAtSetupIsFilledInAndTheSameIdIsClaimed() = runBlocking<Unit> {
        val first = wizard()
        assertEquals("", first.name, "a first setup knows no name")
        assertNull(first.line)
        assertEquals("id-of-ada-lovelace", first.setUp("Ada Lovelace").identity?.keyId)
        // A name changed later is another thing: the key is filed under the one typed at setup.
        PersonNames.learnOwn("id-of-ada-lovelace", "Countess")
        startOver()

        val again = wizard()
        assertEquals("Ada Lovelace", again.name)
        assertEquals(NAME_KEEPS_ID, again.line)
        assertFalse(again.state.value.namePrefilled, "it is not said to come from an account")
        val applied = again.setUp()
        assertEquals("id-of-ada-lovelace", applied.identity?.keyId)
        assertTrue("claim" in node.calls)
        assertEquals(ApplyPhase.FINISHED, applied.phase)
        assertNull(kept.get(PreviousName.NEXT_KEY), "used once")

        // And a second Start over still knows it, though no key was made in between.
        startOver()
        assertEquals("Ada Lovelace", wizard().name)
    }

    @Test
    fun aRestartInTheMiddleOfSetupKeepsItAndOneClearedByHandStaysCleared() = runBlocking<Unit> {
        wizard().setUp("Ada"); startOver()
        assertEquals("Ada", wizard().name)
        val again = wizard()
        assertEquals("Ada", again.name, "the app restarted before setup had ended")
        again.setName("")
        assertNull(again.line)
        again.useLocalSignIn()
        assertEquals("", again.name)
        again.setName("Bob")
        assertEquals(NAME_MAKES_NEW_ID, again.line, "the choice is still one to know about")
        assertEquals("", wizard().name, "not filled in again after a restart")
    }

    @Test
    fun aChangedNameIsWarnedAboutOnlyWhenItMakesAnotherId() = runBlocking<Unit> {
        wizard().setUp("Ada Lovelace"); startOver()
        val vm = wizard()
        for (same in listOf("ada lovelace", "  Ada  Lovelace ", "Ada-Lovelace!")) {
            vm.setName(same); assertEquals(NAME_KEEPS_ID, vm.line, same)
        }
        for (other in listOf("Ada", "Ada Lovelace 2", "Анна")) {
            vm.setName(other); assertEquals(NAME_MAKES_NEW_ID, vm.line, other)
        }
        assertEquals("id-of-bob", vm.setUp("Bob").identity?.keyId)
    }

    @Test
    fun aProviderSignInDoesNotPutItsOwnNameOverIt() = runBlocking<Unit> {
        wizard().setUp("Ada"); startOver()
        val vm = wizard()
        vm.holdProviderSignIn("google", "t", "s", null, "Ada Augusta King")
        assertEquals("Ada", vm.name)
        vm.holdProviderSignIn("apple", "t", "s", null, null)
        assertEquals("Ada", vm.name)
    }

    @Test
    fun twoPeopleInTurnAndTheClaimNeverSignsWithTheOthersKey() = runBlocking<Unit> {
        wizard().setUp("Ada"); startOver()
        wizard().setUp("Bob"); startOver()
        val vm = wizard()
        assertEquals("Bob", vm.name, "the last setup's name")
        // Ada comes back and types hers: her key is held, and it is not the one a claim would sign with.
        val applied = vm.setUp("Ada")
        assertEquals(HELD_NOT_ACTIVE, (applied.outcome(ApplyItem.IDENTITY) as ItemOutcome.Refused).detailId)
        assertEquals(ApplyPhase.STOPPED, applied.phase)
        assertFalse("claim" in node.calls)
        // Nor on a retry, nor when setup is finished without it.
        assertTrue(vm.retry(ApplyItem.IDENTITY))
        delay(100)
        vm.retry(ApplyItem.CLAIM)
        delay(100)
        vm.finishWithoutClaim()
        delay(100)
        assertFalse("claim" in node.calls, "Bob's key would have made him the owner: ${node.calls}")
    }

    /** Anna, Start over, Berta, Start over, "Anna" typed again: the claim is refused, and there is a way on. */
    private suspend fun annaTypedAgain(): SetupViewModel {
        wizard().setUp("Anna"); startOver()
        wizard().setUp("Berta"); startOver()
        val vm = wizard()
        vm.edit { it.copy(visibility = Visibility.NOT_VISIBLE, deviceName = "Mac mini", privacy = it.privacy.copy(relayOff = true)) }
        assertTrue(vm.setUp("Anna").nameTaken)
        return vm
    }

    @Test
    fun aTakenNameLeadsBackToTheNameWithEveryOtherAnswerKept() = runBlocking<Unit> {
        for ((next, id) in listOf("Clara" to "id-of-clara", "Berta" to "id-of-berta")) {
            kept.m.clear(); home.keys.clear(); home.active = null
            val vm = annaTypedAgain()
            val answers = vm.state.value.changes
            val before = node.writes
            vm.back()
            assertEquals(WizardStep.YOU, vm.state.value.step)
            assertEquals(ApplyState(), vm.state.value.apply, "nothing of the stopped Apply is left")
            assertEquals(answers, vm.state.value.changes)
            assertEquals(before, node.writes, "going back tells the node nothing")

            // A third name, or the one that was filled in: to a finished setup.
            vm.setName(next)
            assertEquals(if (next == "Berta") NAME_KEEPS_ID else NAME_MAKES_NEW_ID, vm.line)
            while (!vm.state.value.isReview) assertTrue(vm.next(), "${vm.state.value.missing}")
            assertTrue(vm.apply(claimPin = { "PIN-1234" }))
            repeat(500) { if (vm.state.value.apply.phase in setOf(ApplyPhase.NOT_STARTED, ApplyPhase.RUNNING)) delay(10) }
            val done = vm.state.value.apply
            assertEquals(ApplyPhase.FINISHED, done.phase, "$done")
            assertEquals(id, done.identity?.keyId)
            assertEquals(1, node.calls.count { it == "claim" })
            assertEquals(answers.copy(name = next), vm.state.value.changes)
            assertNull(kept.get(PreviousName.NEXT_KEY))
        }
    }

    @Test
    fun aSetupFinishedWithoutAnOwnerKeepsTheNameForTheNextStart() = runBlocking<Unit> {
        val vm = annaTypedAgain()
        assertTrue(vm.finishWithoutClaim())
        repeat(500) { if (vm.state.value.apply.phase == ApplyPhase.RUNNING) delay(10) }
        assertEquals(ApplyPhase.FINISHED, vm.state.value.apply.phase)
        assertFalse(vm.state.value.apply.claimed)

        val next = wizard()
        assertEquals("Berta", next.name, "no owner, so setup begins again, with the name that keeps the CIRIS ID")
        assertEquals(NAME_KEEPS_ID, next.line)
        val done = next.setUp()
        assertEquals("id-of-berta", done.identity?.keyId)
        assertTrue(done.claimed)
        assertEquals("", wizard().name, "with an owner it is gone")
    }

    @Test
    fun anotherRefusalHasNoWayBack() = runBlocking<Unit> {
        val vm = wizard()
        node.mint = { _, _, _ -> throw RecordingSetupNode.refusal(503, "self_identity.owner_unreadable") }
        val stopped = vm.setUp("Anna")
        assertEquals(ApplyPhase.STOPPED, stopped.phase)
        assertFalse(stopped.nameTaken)
        assertTrue(vm.retry(ApplyItem.IDENTITY), "Try again as before")
    }

    @Test
    fun aNameWithoutLatinLettersIsFilledInAndNothingIsPromised() = runBlocking<Unit> {
        assertEquals("", aliasOf("Анна")); assertEquals("", aliasOf("花子")); assertEquals("jos", aliasOf("José"))
        wizard().setUp("Анна"); startOver()
        val vm = wizard()
        assertEquals("Анна", vm.name)
        assertNull(vm.line, "the node files every such name under one of its own")
        vm.setName("Борис"); assertNull(vm.line)
        vm.setName("Anna"); assertNull(vm.line)
    }

    @Test
    fun eraseEverythingAndAnotherDevicesNodeKnowNoName() = runBlocking<Unit> {
        wizard().setUp("Ada"); startOver()
        assertEquals("", wizard(here = false).name, "another device's CIRIS")
        assertEquals("Ada", wizard().name, "which has not used it up")
        forgetEndedSession(kept, everything = true)
        assertEquals("", wizard().name)
        assertTrue(kept.m.isEmpty())
    }

    @Test
    fun whatStartOverTakesAlong() = runBlocking<Unit> {
        // An older app kept the setup's name beside the CIRIS ID.
        kept.save(PersonNames.OWN_STORE_KEY, "k\nAda")
        assertEquals(PreviousName("Ada", leads = true), PreviousName.atStartOver(kept))
        // Only the name shown now: filled in, and nothing said about it.
        kept.m.clear()
        assertNull(PreviousName.atStartOver(kept))
        PersonNames.learnOwn("k", "Countess")
        val shown = PreviousName.atStartOver(kept)
        assertEquals(PreviousName("Countess", leads = false), shown)
        assertNull(previousNameLine(shown, "Countess"))
        // A key from a folder is not filed under the name typed beside it.
        val vm = wizard()
        vm.edit { it.copy(useHardwareOrStoredIdentity = true, hardware = HardwareChoices(importDir = "/keys")) }
        vm.setUp("Ada")
        assertEquals(PreviousName("Ada", leads = false), PreviousName.of(kept.get(PreviousName.SETUP_KEY)))
    }
}
