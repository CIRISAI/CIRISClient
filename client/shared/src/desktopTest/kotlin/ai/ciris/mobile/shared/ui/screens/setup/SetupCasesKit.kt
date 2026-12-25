package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.api.AddDeviceSetupApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.CommunicationAdapter
import ai.ciris.mobile.shared.models.ConsentDisclosure
import ai.ciris.mobile.shared.models.OwnerSigninOffer
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.SetupOptionsWrite
import ai.ciris.mobile.shared.models.SigninState
import ai.ciris.mobile.shared.models.federation.AddDeviceProgress
import ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant
import ai.ciris.mobile.shared.models.federation.KeysetInspection
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.AgeAnswer
import ai.ciris.mobile.shared.viewmodels.ApplyItem
import ai.ciris.mobile.shared.viewmodels.FakeCIRISApiClientForBilling
import ai.ciris.mobile.shared.viewmodels.IdentityPath
import ai.ciris.mobile.shared.viewmodels.OwnerSession
import ai.ciris.mobile.shared.viewmodels.RecordingOptions
import ai.ciris.mobile.shared.viewmodels.RecordingSetupNode
import ai.ciris.mobile.shared.viewmodels.SetupNode
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import ai.ciris.mobile.shared.viewmodels.SignInChoice
import ai.ciris.mobile.shared.viewmodels.TraceAnswers
import ai.ciris.mobile.shared.viewmodels.WizardStep
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeSceneContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlinx.serialization.json.Json
import org.jetbrains.skia.Surface
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/** The build first run runs on: the `mode` the setup page (CSD-083) hands to the end of setup it embeds (CSD-147). */
internal enum class SetupMode(val hasAgent: Boolean) { NODE(false), AGENT(true) }

/** The three calls of the add-a-device path, answered from a script and written into the node's one list of calls. */
internal class ScriptedJoin(private val calls: MutableList<String>) : AddDeviceSetupApi {
    /** The code and the name each request carried. */
    val asked = mutableListOf<Pair<String, String?>>()
    @Volatile var onAsk: () -> AddDeviceProgress = { AddDeviceProgress(state = "dialling", person = "ada-v1", sessionPickup = "pickup") }
    @Volatile var onRead: () -> AddDeviceProgress = { AddDeviceProgress(state = "idle") }
    @Volatile var onCollect: () -> ClaimedSessionGrant = { ClaimedSessionGrant(accessToken = "tok-joined", role = "SYSTEM_ADMIN") }
    @Volatile var onCancel: () -> AddDeviceProgress = { AddDeviceProgress(state = "cancelled") }
    override suspend fun startSix(code: String, label: String?, deviceClass: String): AddDeviceProgress { calls += "join"; asked += code to label; return onAsk() }
    override suspend fun status(): AddDeviceProgress { calls += JOIN_READ; return onRead() }
    override suspend fun collectAddDeviceSession(pickup: String): ClaimedSessionGrant { calls += "join-session"; return onCollect() }
    override suspend fun cancel(): AddDeviceProgress { calls += "join-cancel"; return onCancel() }

    companion object {
        const val JOIN_READ = "join-state"
        /** What the node says once the other device confirmed and this one is seated. */
        val SEATED = AddDeviceProgress(state = "seated", person = "ada-v1", nodeOwner = "bound", session = "waiting")
    }
}

/**
 * A page whose words can be read. A sentence on a page has no tag, and [FirstRunKit.Scene] gives none of the text back;
 * this one keeps the page's own semantics (what a screen reader is told), so a test can say which sentence stands where.
 */
@OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
internal class ReadableScene(width: Int, height: Int, content: @Composable () -> Unit) : AutoCloseable {
    private val owners = mutableListOf<SemanticsOwner>()
    // Laid out at its full size and drawn onto one pixel: nobody looks at the picture.
    private val surface = Surface.makeRasterN32Premul(1, 1)
    private val platform = object : PlatformContext by PlatformContext.Empty {
        override val windowInfo: WindowInfo = object : WindowInfo {
            override val isWindowFocused = true
            override val containerSize = IntSize(width, height)
        }
        override val semanticsOwnerListener: PlatformContext.SemanticsOwnerListener = object : PlatformContext.SemanticsOwnerListener {
            override fun onSemanticsOwnerAppended(semanticsOwner: SemanticsOwner) { owners += semanticsOwner }
            override fun onSemanticsOwnerRemoved(semanticsOwner: SemanticsOwner) { owners -= semanticsOwner }
            override fun onSemanticsChange(semanticsOwner: SemanticsOwner) = Unit
            override fun onLayoutChange(semanticsOwner: SemanticsOwner, semanticsNodeId: Int) = Unit
        }
    }
    private val scene = PageThread.run {
        CanvasLayersComposeScene(
            density = Density(1f),
            size = IntSize(width, height),
            coroutineContext = PageThread,
            composeSceneContext = object : ComposeSceneContext { override val platformContext: PlatformContext get() = platform },
        ).also { it.setContent(content) }
    }
    private var at = 0L

    /** Draw on, about 16 ms of the page's own clock a frame. */
    fun frames(n: Int) = repeat(n) {
        PageThread.run {
            surface.canvas.clear(0)
            scene.render(surface.canvas.asComposeCanvas(), at)
        }
        at += 16_000_000L
    }

    /** What the page says inside [tag], or all over when it is null, from top to bottom. */
    fun words(tag: String?): List<String> = buildList {
        fun read(node: SemanticsNode, within: Boolean) {
            val here = within || node.config.getOrNull(SemanticsProperties.TestTag) == tag
            if (here) node.config.getOrNull(SemanticsProperties.Text)?.forEach { add(it.text) }
            node.children.forEach { read(it, here) }
        }
        owners.forEach { read(it.unmergedRootSemanticsNode, within = tag == null) }
    }

    /** How each text inside [tag] was laid out, from top to bottom. */
    fun layouts(tag: String): List<TextLayoutResult> = buildList {
        fun read(node: SemanticsNode, within: Boolean) {
            val here = within || node.config.getOrNull(SemanticsProperties.TestTag) == tag
            if (here) node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(this)
            node.children.forEach { read(it, here) }
        }
        owners.forEach { read(it.unmergedRootSemanticsNode, within = false) }
    }

    /** The tags that start with [prefix], in the page's own order: a row scrolled out of sight has no place to sort it by. */
    fun tagged(prefix: String): List<String> = buildList {
        fun read(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.TestTag)?.let { if (it.startsWith(prefix)) add(it) }
            node.children.forEach { read(it) }
        }
        owners.forEach { read(it.unmergedRootSemanticsNode) }
    }

    override fun close() {
        PageThread.run { scene.close() }
        surface.close()
    }
}

/**
 * The drawn wizard over a node that records every call in one list and answers from the test's script, for the tests
 * that perform the cards' cases.
 */
internal class SetupCase(
    val mode: SetupMode = SetupMode.NODE,
    nativeProvider: Boolean = false,
    disclosure: (suspend () -> ConsentDisclosure)? = null,
    adapters: (suspend () -> List<CommunicationAdapter>)? = null,
    pollMs: Long = 5,
    /** How long a step may stay without an answer: far more than any of it takes, but in a test about just that. */
    itemTimeoutMs: Long = 5_000,
) : AutoCloseable {
    // The add-a-device poll records from its own thread, the test from this one.
    val node = RecordingSetupNode(CopyOnWriteArrayList())
    val join = ScriptedJoin(node.calls)
    /** What a look into a keyset folder answers; null is no answer. */
    var keyset: suspend (String) -> KeysetInspection? = { null }
    /** The name and password the last owner sign-in sent. */
    var signedInWith: Pair<String, String>? = null
    /** What the platform's own sign-in does with a press: it answers through the callback it is given. */
    var onProvider: ((ProviderSignInResult) -> Unit) -> Unit = {}
    var optionsAnswer: () -> SetupOptionsWrite = { SetupOptionsWrite.Kept("next_start") }
    val options = RecordingOptions(SetupOptions.fromBody(Json.parseToJsonElement(SetupRig.OPTIONS)))
        .also { it.onWrite = { node.calls += "options"; optionsAnswer() } }

    /** Every time the app was opened, with the owner session it was handed. */
    val opened = mutableListOf<OwnerSession?>()
    /** How often the wizard was left by Back from its first step. */
    var left = 0

    val vm = SetupViewModel(
        FakeCIRISApiClientForBilling(),
        hasAgent = mode.hasAgent,
        nodeOverride = object : SetupNode by node {
            override suspend fun inspectKeyset(dir: String): KeysetInspection? { node.calls += "inspect"; return keyset(dir) }
            override suspend fun loginOwner(username: String, password: String): String { signedInWith = username to password; return node.loginOwner(username, password) }
        },
        addDeviceApiOverride = join,
        setupOptionsOverride = options,
        deviceStore = { _, _ -> },
        signInAlwaysRequired = false,
        nativeProviderSignIn = nativeProvider,
        addDevicePollMs = pollMs,
        itemTimeoutMs = itemTimeoutMs,
        ownerStandingAskMs = 1,
        ownerStandingMaxAskMs = 2,
        ownerStandingWindowMs = 6,
    )
    private val provider = if (!nativeProvider) null else ProviderSignIn("google", nativeApple = false) { onProvider(it) }
    private val sources = SetupSources(consentDisclosure = disclosure, adapters = adapters)
    private val scene by lazy {
        ReadableScene(390, 844) {
            FirstRunKit.Themed {
                SetupWizard(
                    viewModel = vm, sources = sources, onFinished = { opened += it }, providerSignIn = provider,
                    claimPin = { "PIN-1234" }, onOwnerSignIn = {}, openBrowser = { false }, onLeave = { left++ },
                )
            }
        }
    }

    /** The calls so far, copied: the add-a-device poll goes on writing. */
    val calls: List<String> get() = node.calls.toList()
    /** What was sent, in order: the calls that are not reads. */
    val sent: List<String> get() = calls.filter { it !in RecordingSetupNode.READS && it != ScriptedJoin.JOIN_READ }
    fun count(call: String) = calls.count { it == call }

    // ── The answers, as the steps before Review give them ────────────────────────────────────────

    /** Every question answered for a new CIRIS ID, with a local account or the provider's sign-in, and Review open. */
    fun newId(provider: Boolean = false, traces: Boolean = true) {
        if (provider) holdProvider() else vm.useLocalSignIn()
        vm.setName("Ada Lovelace")
        vm.setAge(AgeAnswer.ADULT)
        if (!provider) vm.edit { it.copy(signIn = SignInChoice.Local("ada", "correct-horse", "correct-horse")) }
        rest(traces)
    }

    /** The provider's sign-in, kept on this device as the platform's control does it. */
    fun holdProvider() = vm.holdProviderSignIn("google", "id-token", "sub-1", "ada@example.com", "Ada Lovelace")

    /**
     * The other device's code typed ([code]; null types none, as after a request that was already out) and nothing sent
     * yet, the other questions answered, and Review open.
     */
    fun joining(traces: Boolean = false, code: String? = CODE) {
        vm.chooseIdentityPath(IdentityPath.EXISTING)
        code?.let { vm.setAddDeviceContact(it) }
        rest(traces)
    }

    private fun rest(traces: Boolean) {
        vm.edit { it.copy(deviceName = "Desk", traces = if (traces) TraceAnswers(share = true, beScored = true) else TraceAnswers(share = false)) }
        if (mode.hasAgent) vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = false)) }
        vm.goTo(WizardStep.REVIEW)
        frames(30)
        assertTrue(drawn("step_setup_review.review"), "$mode: Review is open: ${tags()}")
    }

    // ── The screen ───────────────────────────────────────────────────────────────────────────────

    fun frames(n: Int = 20) { scene.frames(n) }
    fun tags() = FirstRunKit.registered.keys.sorted()
    fun drawn(tag: String) = tag in FirstRunKit.registered
    fun text(tag: String) = FirstRunKit.registered[tag]?.text
    /** What the page says inside [tag], or all over: every text drawn, tagged or not. */
    fun words(tag: String? = null) = scene.words(tag)
    /** Drawn, and it takes a press (a disabled control has no handler). */
    fun pressable(tag: String) = drawn(tag) && TestAutomation.hasClickHandler(tag)

    /** The wizard as it opens: on step 1, with the reads it makes then answered or not. */
    fun open() {
        frames(30)
        assertTrue(drawn("step_setup_you.you"), "$mode: the wizard opens on step 1: ${tags()}")
    }

    fun press(tag: String, frames: Int = 20) {
        assertTrue(TestAutomation.triggerClick(tag), "$mode: $tag takes no press; drawn: ${tags()}")
        frames(frames)
    }

    fun type(tag: String, text: String) {
        assertTrue(drawn(tag), "$mode: no field $tag; drawn: ${tags()}")
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        frames(10)
    }

    /** Draw on until [ready]: what the node answers on another thread is waited for, never slept for. */
    fun until(what: String, ready: () -> Boolean) {
        val end = System.nanoTime() + LIMIT_NS
        while (!ready()) {
            if (System.nanoTime() > end) fail("$mode: not in time: $what; apply=${vm.state.value.apply}; join=${vm.state.value.addDevice}; calls=$calls")
            Thread.sleep(5)
            frames(1)
        }
        frames(6)
    }

    // ── The lines of Apply ───────────────────────────────────────────────────────────────────────

    fun apply() = press(APPLY)
    fun tryAgain(item: ApplyItem) = "${SetupTags.APPLY}__act.${item.key}"
    /** The lines of Apply, top to bottom. */
    fun lines(): List<String> = scene.tagged("${SetupTags.APPLY}.").map { it.substringAfterLast('.') }

    /**
     * [item]'s line, whole: its state is [flag], in the word the person reads and in the value the automation reads; it
     * says the sentence of [key] and no other (null: none), and it offers Try again or doesn't.
     */
    fun says(case: String, item: ApplyItem, flag: String, key: String? = null, again: Boolean = false) {
        val at = "$mode, $case, ${item.key}"
        assertEquals(flag, text("${SetupTags.APPLY}.${item.key}"), "$at: its state")
        assertEquals(flag, text("${SetupTags.APPLY}__flag.${item.key}"), "$at: its state, beside the name")
        val said = words("${SetupTags.APPLY}.${item.key}")
        assertTrue(said.firstOrNull().orEmpty().isNotBlank(), "$at: the line names what is done: $said")
        assertEquals(
            listOfNotNull(english(STATE_WORDS.getValue(flag)).uppercase(), key?.let { english(it) }, if (again) english("mobile.common_try_again") else null),
            said.drop(1), "$at: what the line says",
        )
        assertEquals(again, pressable(tryAgain(item)), "$at: Try again")
    }

    override fun close() {
        vm.resetState()
        stopViewModels(listOf(vm))
        scene.close()
    }

    companion object {
        /** The bar's one button on Review: Apply before the press, Open once every line has settled. */
        const val APPLY = "step_setup_review__next.review"
        const val OPEN = APPLY
        const val BACK = "step_setup_review__back.review"
        /** The code of the other device, as [joining] types it. */
        const val CODE = "CIRIS-V4-OTHER"
        /** Far more than any of it takes: a busy machine is no failure. */
        private const val LIMIT_NS = 20_000_000_000L
        /** The word beside each line, by the line's state. */
        private val STATE_WORDS = mapOf(
            "waiting" to "mobile.apply_waiting", "pending" to "mobile.files_act_working", "done" to "mobile.common_done",
            "failed" to "status.failed", "skipped" to "mobile.apply_skipped",
        )

        /** A node that takes the sign-in chosen at setup for the owner (`owner_signin`). */
        val LINKS = SigninState(claimed = false, providers = listOf("google"), ownerSignin = OwnerSigninOffer(remember = true, link = true, ownerPassword = true))

        fun english(key: String, params: Map<String, String> = emptyMap()): String =
            FirstRunKit.english.getString(key, params).also { assertTrue(it != key && it.isNotBlank(), "the bundle has a sentence for $key") }

        /** A no with its reason id, as the node sends one. */
        fun refusal(status: Int, id: String): NodeRefusal = RecordingSetupNode.refusal(status, id)
        /** No answer at all: the connection broke. */
        fun noAnswer(): Nothing = throw RuntimeException("connection reset")
    }
}
