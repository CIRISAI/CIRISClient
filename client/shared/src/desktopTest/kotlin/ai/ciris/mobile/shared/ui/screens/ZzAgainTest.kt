package ai.ciris.mobile.shared.ui.screens

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals

/** Not to stay: the new tests again and again on a busy machine. */
class ZzAgainTest {
    @Test
    fun againOnABusyMachine() {
        val stop = AtomicBoolean()
        repeat(8) { thread(isDaemon = true) { var x = 1L; while (!stop.get()) x = x * 31 + 7; if (x == 0L) println(x) } }
        val failed = mutableListOf<String>()
        fun <T> again(name: String, times: Int, make: () -> T, before: (T) -> Unit, after: (T) -> Unit, test: (T) -> Unit) {
            val from = System.nanoTime()
            repeat(times) { round ->
                val t = make()
                before(t)
                try { test(t) } catch (e: Throwable) { failed += "$name, round $round: ${e.message?.take(300)}"; println("AGAIN failed $name round $round ${e.message}") } finally { after(t) }
            }
            println("AGAIN $name x$times ${(System.nanoTime() - from) / 1_000_000} ms")
        }
        fun founding(name: String, times: Int, test: (NewGroupDrawnTest) -> Unit) = again(name, times, ::NewGroupDrawnTest, { it.setUp() }, { it.tearDown() }, test)
        fun inbox(name: String, times: Int, test: (InvitationsInboxDrawnTest) -> Unit) = again(name, times, ::InvitationsInboxDrawnTest, { it.setUp() }, { it.tearDown() }, test)
        fun page(name: String, times: Int, test: (GroupPageDrawnTest) -> Unit) = again(name, times, ::GroupPageDrawnTest, { it.setUp() }, { it.tearDown() }, test)
        try {
            founding("scrolled", 25) { it.theCardOnPeopleKeepsItsNameWhileItIsOutOfView() }
            founding("founded", 6) { it.aGroupIsFoundedAfterAYesAndStandsInThePagesOwnList() }
            founding("given up", 6) { it.givingUpTheQuestionKeepsWhatWasTyped() }
            founding("refused", 6) { it.aGroupThatWasNotFoundedSaysWhy() }
            founding("no answer", 6) { it.aFoundingWithNoAnswerIsNotKnownUntilTheListIsReadAgain() }
            page("asks", 5) { it.itAsksForTheOneGroupItWasOpenedForAndDrawsItsPeople() }
            page("too small", 5) { it.aGroupTooSmallToRemoveAnybodySaysSo() }
            page("own notes", 5) { it.theOwnNotesAreLeftByNobody() }
            page("leave refused", 5) { it.aRefusedLeaveSaysWhyAndTheGroupStays() }
            page("leave no answer", 5) { it.aLeaveWithNoAnswerIsNotKnownAndTheGroupIsReadAgain() }
            inbox("means", 4) { it.anInvitationSaysIntoWhatAndWhatDecliningMeans() }
            inbox("every group's", 6) { it.everyGroupsInvitationStandsHereAndNothingElse() }
            inbox("who", 3) { it.whoInvitedIsSaidOnlyWhereItCanBeTold() }
            inbox("0.5", 4) { it.whatDecliningMeansIsWhatThisNodeMakesOfIt() }
            inbox("none", 4) { it.noInvitationSaysNothing() }
            inbox("why", 4) { it.invitationsThatDidntComeSayWhy() }
            inbox("accept", 5) { it.acceptingAsksFirstAndIsNotYetBeingIn() }
            inbox("decline", 5) { it.decliningIsOnePress() }
            inbox("nobody heard", 4) { it.aNoThatNobodyHeardOfSaysSo() }
            inbox("second press", 6) { it.aSecondPressDeclinesNoOther() }
            inbox("one visit", 6) { it.whatAnAnswerCameToIsSaidForOneVisit() }
            inbox("small phone", 3) { it.aLongNameAndBothAnswersAreWholeOnASmallPhone() }
            inbox("not taken", 3) { it.anAnswerThatWasNotTakenSaysWhyAndTheInvitationIsReadAgain() }
            inbox("no list", 5) { it.noAnswerAndNoListIsNotCalledReadAgain() }
        } finally {
            stop.set(true)
        }
        assertEquals(emptyList(), failed)
    }
}
