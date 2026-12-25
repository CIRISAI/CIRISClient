package ai.ciris.mobile.shared.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals

/** Not to stay: the new tests again and again, beside whatever else runs on the machine. */
class ZzAgainTest {
    private val failed = mutableListOf<String>()

    private fun <T> again(name: String, times: Int, make: () -> T, before: (T) -> Unit, after: (T) -> Unit, test: (T) -> Unit) {
        val from = System.nanoTime()
        repeat(times) { round ->
            val t = make()
            before(t)
            try { test(t) } catch (e: Throwable) { failed += "$name, round $round: ${e.message?.take(400)}" } finally { after(t) }
        }
        println("AGAIN $name x$times ${(System.nanoTime() - from) / 1_000_000} ms")
    }
    private fun founding(name: String, times: Int, test: (NewGroupDrawnTest) -> Unit) = again(name, times, ::NewGroupDrawnTest, { it.setUp() }, { it.tearDown() }, test)
    private fun inbox(name: String, times: Int, test: (InvitationsInboxDrawnTest) -> Unit) = again(name, times, ::InvitationsInboxDrawnTest, { it.setUp() }, { it.tearDown() }, test)
    private fun page(name: String, times: Int, test: (GroupPageDrawnTest) -> Unit) = again(name, times, ::GroupPageDrawnTest, { it.setUp() }, { it.tearDown() }, test)

    @Test
    fun scrolled() {
        founding("scrolled", 20) { it.theCardOnPeopleKeepsItsNameWhileItIsOutOfView() }
        assertEquals(emptyList(), failed)
    }

    @Test
    fun founded() {
        founding("founded", 6) { it.aGroupIsFoundedAfterAYesAndStandsInThePagesOwnList() }
        founding("given up", 6) { it.givingUpTheQuestionKeepsWhatWasTyped() }
        founding("refused", 6) { it.aGroupThatWasNotFoundedSaysWhy() }
        founding("no answer", 6) { it.aFoundingWithNoAnswerIsNotKnownUntilTheListIsReadAgain() }
        assertEquals(emptyList(), failed)
    }

    @Test
    fun left() {
        page("asks", 6) { it.itAsksForTheOneGroupItWasOpenedForAndDrawsItsPeople() }
        page("too small", 6) { it.aGroupTooSmallToRemoveAnybodySaysSo() }
        page("own notes", 6) { it.theOwnNotesAreLeftByNobody() }
        page("leave refused", 6) { it.aRefusedLeaveSaysWhyAndTheGroupStays() }
        page("leave no answer", 6) { it.aLeaveWithNoAnswerIsNotKnownAndTheGroupIsReadAgain() }
        assertEquals(emptyList(), failed)
    }

    @Test
    fun waiting() {
        inbox("means", 5) { it.anInvitationSaysIntoWhatAndWhatDecliningMeans() }
        inbox("every group's", 6) { it.everyGroupsInvitationStandsHereAndNothingElse() }
        inbox("who", 3) { it.whoInvitedIsSaidOnlyWhereItCanBeTold() }
        inbox("0.5", 5) { it.whatDecliningMeansIsWhatThisNodeMakesOfIt() }
        inbox("none", 5) { it.noInvitationSaysNothing() }
        inbox("why", 5) { it.invitationsThatDidntComeSayWhy() }
        assertEquals(emptyList(), failed)
    }

    @Test
    fun answered() {
        inbox("accept", 5) { it.acceptingAsksFirstAndIsNotYetBeingIn() }
        inbox("decline", 5) { it.decliningIsOnePress() }
        inbox("nobody heard", 5) { it.aNoThatNobodyHeardOfSaysSo() }
        inbox("second press", 6) { it.aSecondPressDeclinesNoOther() }
        inbox("one visit", 6) { it.whatAnAnswerCameToIsSaidForOneVisit() }
        inbox("small phone", 3) { it.aLongNameAndBothAnswersAreWholeOnASmallPhone() }
        inbox("not taken", 3) { it.anAnswerThatWasNotTakenSaysWhyAndTheInvitationIsReadAgain() }
        inbox("no list", 5) { it.noAnswerAndNoListIsNotCalledReadAgain() }
        assertEquals(emptyList(), failed)
    }
}
