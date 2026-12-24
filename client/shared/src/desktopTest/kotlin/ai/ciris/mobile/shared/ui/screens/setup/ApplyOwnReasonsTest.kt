package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.models.OwnClaimRefusal
import ai.ciris.mobile.shared.models.OwnedNodeClaim
import ai.ciris.mobile.shared.platform.ClaimPinFile
import ai.ciris.mobile.shared.ui.primitives.ApplyStatus
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ApplyItem
import ai.ciris.mobile.shared.viewmodels.ItemOutcome
import ai.ciris.mobile.shared.viewmodels.SetupApplyRunner
import ai.ciris.mobile.shared.viewmodels.SetupBuild
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **Every reason id the app makes itself has words** (CIRISClient#642: `claim.did_not_land` had none, and its line said
 * "No answer came back"). The ids are read from the compiled constants, so a new one fails here until it is listed as
 * drawn or as not drawn; each drawn one goes through the line's own words ([applyStatus]) and the real bundle.
 */
class ApplyOwnReasonsTest {

    /** The constant's line: the item it lands on, how, and why the generic sentence is right where it is the one drawn. */
    private class Line(val item: ApplyItem, val refused: Boolean = false, val generic: String? = null)

    private val drawn = mapOf(
        "SetupApplyRunner.CLAIM_NOT_CONFIRMED" to Line(ApplyItem.CLAIM, refused = true, generic = "the device answered and named no owner's role"),
        "SetupApplyRunner.CLAIM_DID_NOT_LAND" to Line(ApplyItem.CLAIM),
        "SetupApplyRunner.CLAIM_WAITS" to Line(ApplyItem.CLAIM, refused = true),
        "SetupApplyRunner.DID_NOT_HAPPEN" to Line(ApplyItem.AGE),
        "SetupApplyRunner.ADD_DEVICE_ADULT_REQUIRED" to Line(ApplyItem.OWNER_SESSION, refused = true),
        "SetupApplyRunner.JOIN_NO_CONTACT" to Line(ApplyItem.JOIN),
        "SetupApplyRunner.JOIN_CANCELLED" to Line(ApplyItem.JOIN, refused = true),
        "SetupApplyRunner.ADD_DEVICE_SESSION_UNAVAILABLE" to Line(ApplyItem.OWNER_SESSION),
        "SetupApplyRunner.ADD_DEVICE_SIGN_IN_WITH_KEY" to Line(ApplyItem.OWNER_SESSION),
        "SetupViewModel.ALIAS_HELD" to Line(ApplyItem.IDENTITY, refused = true),
        "SetupViewModel.CLAIM_NOT_KNOWN" to Line(ApplyItem.CLAIM),
        "SetupViewModel.NO_OWNER_SESSION" to Line(ApplyItem.OWNER_SESSION),
        "SetupViewModel.STEP_TIMED_OUT" to Line(ApplyItem.AGE),
        "SetupViewModel.ADD_DEVICE_JOIN_IN_FLIGHT" to Line(ApplyItem.JOIN, refused = true),
        "SetupViewModel.ADD_DEVICE_NO_TRANSPORT" to Line(ApplyItem.JOIN, refused = true),
        "SetupViewModel.ADD_DEVICE_UNREACHABLE" to Line(ApplyItem.JOIN, refused = true),
        "SetupViewModel.ADD_DEVICE_OWNER_ROUTE_PENDING" to Line(ApplyItem.JOIN, refused = true),
        "SetupViewModel.HOLD_EXPIRED" to Line(ApplyItem.OWNER_SESSION, refused = true),
        "SetupViewModel.HOLD_UNKNOWN" to Line(ApplyItem.OWNER_SESSION, refused = true),
        "SetupViewModel.HOLD_WRONG_PROVIDER" to Line(ApplyItem.OWNER_SESSION, refused = true),
        "SetupStateKt.ANCHOR_STILL_PENDING" to Line(ApplyItem.ANCHOR),
        "SetupStateKt.ANALYSIS_NOT_GRANTED" to Line(ApplyItem.SCORING),
        "SetupStateKt.ANALYSIS_EDITION_UNKNOWN" to Line(ApplyItem.SCORING, generic = "the edition read got no answer"),
        "OwnedNodeClaim.ALREADY_CLAIMED" to Line(ApplyItem.CLAIM, refused = true),
        "OwnedNodeClaim.OWNER_UPGRADE" to Line(ApplyItem.CLAIM, refused = true),
        "OwnedNodeClaim.NODE_TOO_OLD" to Line(ApplyItem.CLAIM, refused = true),
        "ClaimPinFile.PIN_FILE_ABSENT" to Line(ApplyItem.CLAIM),
    )

    /** Constants that put no reason on a line, and why. */
    private val notDrawn = mapOf(
        "done: a landed line draws no reason" to listOf(
            "SetupApplyRunner.IDENTITY_LOADED", "SetupApplyRunner.IDENTITY_LINKED", "SetupApplyRunner.PRIVACY_DEVICE_ONLY",
            "SetupApplyRunner.LINK_LINKED", "SetupApplyRunner.LINK_PASSWORD_SET", "SetupApplyRunner.COMPLETE_READ_BACK",
        ),
        "working: a line in flight draws no reason" to listOf("SetupApplyRunner.JOIN_WAITING", "SetupApplyRunner.COMPLETE_WAITING"),
        "skipped: one sentence for every skipped line, and only the traces are skipped (the age is listed only once stated)" to
            listOf("SetupApplyRunner.TRACES_NO_AGENT", "SetupApplyRunner.AGE_NOT_STATED"),
        "the assistant's setup is worded by its phase, never by id" to listOf(
            "SetupApplyRunner.COMPLETE_NOT_KNOWN", "SetupApplyRunner.COMPLETE_STILL_REQUIRED",
            "SetupViewModel.OWNER_STANDING_UNREADABLE", "SetupViewModel.OWNER_STANDING_UNAVAILABLE", "SetupViewModel.NO_NODE",
        ),
        "step 1's held sign-in, drawn there and not by Apply" to listOf(
            "SetupViewModel.HELD_NOT_OFFERED", "SetupViewModel.HOLD_INTENT_INVALID", "SetupViewModel.HELD_TIMED_OUT", "SetupViewModel.HELD_NEVER_ARRIVED",
        ),
        "a detail beside the id, which the line does not draw" to
            listOf("SetupStateKt.HELD_UNVERIFIED", "SetupStateKt.HELD_NOT_ACTIVE", "SetupStateKt.HELD_WRONG_KIND"),
        "not a reason id" to listOf("SetupViewModel.PREF_DEVICE_NAME", "SetupStateKt.DEFAULT_TEMPLATE_ID", "SetupApplyRunner.AGE_NOT_ON_RECORD"),
    )

    private val constants: Map<String, String> = listOf(
        SetupApplyRunner::class.java, SetupViewModel::class.java, OwnedNodeClaim::class.java, ClaimPinFile::class.java,
        Class.forName("ai.ciris.mobile.shared.viewmodels.SetupStateKt"),
    ).flatMap { c ->
        c.declaredFields.filter { it.type == String::class.java && java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { it.isAccessible = true; "${c.simpleName}.${it.name}" to it.get(null) as String }
    }.toMap()

    private val state = SetupUiState(build = SetupBuild(hasAgent = false, signInAlwaysRequired = false, nativeProviderSignIn = false))

    private fun said(item: ApplyItem, o: ItemOutcome): String {
        var s: ApplyStatus? = null
        FirstRunKit.Scene(100, 100, 1f) { FirstRunKit.Themed { s = applyStatus(item, o, state) } }.use { it.frames(2) }
        return (s as ApplyStatus.Failed).reason
    }

    private fun english(key: String) = FirstRunKit.english.getString(key).also { assertFalse(it == key, "$key has no sentence") }

    @Test
    fun everyConstantIsListedAsDrawnOrNot() {
        assertTrue(constants.size > 30, "the constants were not read: $constants")
        val listed = drawn.keys + notDrawn.values.flatten()
        assertEquals(emptySet(), constants.keys - listed, "a new id of the app's own: give it a sentence and list it here")
        assertEquals(emptySet(), listed - constants.keys, "listed here and gone from the code")
    }

    @Test
    fun everyDrawnOneHasItsOwnSentence() {
        val generic = setOf(english("mobile.setup_apply_no_answer"), english("mobile.setup_apply_refused"))
        val bare = drawn.mapNotNull { (name, line) ->
            val id = constants[name] ?: return@mapNotNull "$name is gone"
            val words = said(line.item, if (line.refused) ItemOutcome.Refused(id) else ItemOutcome.Failed(id))
            when {
                id in words -> "$name draws its raw id"
                (words in generic) != (line.generic != null) -> "$name ($id) draws \"$words\""
                else -> null
            }
        }
        assertEquals(emptyList(), bare, "no sentence of its own")
        // The join's own ends, whose ids are made from the phase.
        for (phase in listOf("denied", "expired", "failed", "refused", "interrupted")) {
            assertFalse(said(ApplyItem.JOIN, ItemOutcome.Refused("add_device.$phase")) in generic, phase)
        }
    }

    @Test
    fun aClaimRefusalSpeaksOfThisDevice() {
        for (id in OwnClaimRefusal.ALL) {
            val words = said(ApplyItem.CLAIM, ItemOutcome.Refused(id))
            assertEquals(english(OwnClaimRefusal.key(id)!!), words)
            assertFalse("other device" in words || "node" in words.lowercase(), "$id: $words")
        }
    }
}
