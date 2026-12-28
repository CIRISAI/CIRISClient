package ai.ciris.mobile.shared.testing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json

/**
 * Pure handler logic for test automation endpoints.
 * Platform-independent — operates on TestAutomation shared state.
 * Used by Ktor server (JVM) and POSIX server (iOS).
 */
object TestAutomationHandler {

    /** How long a single /input may wait for a field to apply it. */
    private const val APPLY_TIMEOUT_MS = 3_000L
    private const val APPLY_POLL_MS = 20L

    /**
     * Wait until no text-input request is outstanding, i.e. every screen that
     * was going to collect one has, and cleared it. False on timeout.
     */
    private suspend fun awaitFlowIdle(
        ta: ai.ciris.mobile.shared.platform.TestAutomation,
    ): Boolean {
        var waited = 0L
        while (ta.textInputRequests.value != null && waited < APPLY_TIMEOUT_MS) {
            kotlinx.coroutines.delay(APPLY_POLL_MS)
            waited += APPLY_POLL_MS
        }
        return ta.textInputRequests.value == null
    }

    /** How long an action waits for its element to come into view before it acts anyway. */
    private const val REVEAL_TIMEOUT_MS = 1_500L

    /**
     * Bring [testTag] into view before an action on it (`/input`, `/click`), as a person scrolls to a field before
     * typing in it, and answer once it is there ([TestAutomationState.revealRequests]). An element already in view
     * does not move, and one that answers no reveal (a plain tag, a popup's button before its layout) is not waited on.
     *
     * The action does not depend on it: a reveal not answered within [REVEAL_TIMEOUT_MS] is taken back and the action
     * goes ahead, as it did before there were reveals. What it changes is what a recording shows: the field being
     * filled, not the top of a page while the username and password are typed below the fold.
     */
    suspend fun reveal(testTag: String) {
        if (!TestAutomationState.hasRevealer(testTag)) return
        val request = TestAutomationState.requestReveal(testTag)
        var waited = 0L
        while (TestAutomationState.revealRequests.value == request && waited < REVEAL_TIMEOUT_MS) {
            kotlinx.coroutines.delay(APPLY_POLL_MS)
            waited += APPLY_POLL_MS
        }
        TestAutomationState.clearRevealRequest(request)
    }

    private suspend fun awaitScrollIdle(): Boolean {
        var waited = 0L
        while (TestAutomationState.scrollRequests.value != null && waited < APPLY_TIMEOUT_MS) {
            kotlinx.coroutines.delay(APPLY_POLL_MS)
            waited += APPLY_POLL_MS
        }
        return TestAutomationState.scrollRequests.value == null
    }

    private val json = Json {
        prettyPrint = true
        isLenient = true
        ignoreUnknownKeys = true
    }

    fun getJson(): Json = json

    fun handleHealth(): HealthResponse {
        return HealthResponse(status = "ok", testMode = true)
    }

    fun handleTree(): TreeResponse {
        val screen = TestAutomationState.currentScreen
        val elements = TestAutomationState.getAllElements().values.toList().map { withDrivability(it) }
        return TreeResponse(screen = screen, elements = elements, count = elements.size)
    }

    /** Stamp an element with what automation can actually do to it. */
    private fun withDrivability(e: ElementInfo): ElementInfo {
        val ta = ai.ciris.mobile.shared.platform.TestAutomation
        // A sensitive field (a PIN) is present and drivable, and holds nothing here.
        val held = if (ai.ciris.mobile.shared.platform.SensitiveInputs.isSensitive(e.testTag)) null else ta.inputValue(e.testTag)
        return e.copy(
            canClick = ta.hasClickHandler(e.testTag),
            canInput = ta.hasInputSink(e.testTag),
            // The field's CURRENT value, so /input can be verified from outside
            // (#31). `text` already carries a label for display elements, so a
            // separate field keeps the two meanings apart.
            inputValue = held,
            // AND MIRRORED INTO `text`, WHICH IS WHERE CONSUMERS ALREADY LOOK.
            //
            // Exposing the value under a new name only would have closed this on
            // paper. The driver that reported the defect polls `text` and, when
            // it reads null, gives up on the FIRST read by design -- "a client
            // that omits text for input elements will omit it however long we
            // poll". So a consumer would have seen `unverifiable: element
            // exposes no text` against this release exactly as against the last
            // one, and learned nothing.
            //
            // `?:` and not an overwrite: a display element's label is its own
            // meaning and outranks this. Only a field with a registered sink and
            // a CONFIRMED apply has a non-null value here, so nothing else can
            // be touched.
            text = e.text ?: held,
        )
    }

    /**
     * THE INVARIANT, AS A PRE-FLIGHT: everything interactive on screen is drivable.
     *
     * Shared, so the answer is identical on all five platforms. A harness that
     * can only ask this on desktop cannot depend on it (CIRISClient#30).
     */
    fun handleUndrivable(): UndrivableResponse {
        val offenders = TestAutomationState.getAllElements().values
            .map { it.testTag }
            .filter { isUndrivable(it) }
            .sorted()
        return UndrivableResponse(
            screen = TestAutomationState.currentScreen,
            undrivable = offenders,
            count = offenders.size,
        )
    }

    /**
     * Is [tag], on screen now, a control that automation can see and not drive? The one rule behind `/undrivable`,
     * for the desktop's own server too.
     *
     * `btn_*`/`chip_*`/`menu_*` need a click handler; `input_*`/`quick_input_*`/
     * `field_*` need a listening text sink. Display tags — `txt_`, `text_`,
     * `screen_`, `card_`, `dialog_` — are exempt, because being readable IS
     * their job.
     *
     * THREE KINDS ARE NAMED LIKE A CONTROL AND ARE NO FAULT. The line under a button that says why it is grey
     * (`btn_x__reason`) is a sentence. A chip that only shows something carries `testableResting`. And a control the
     * screen has greyed has no press for anyone: `/click` answers "disabled" (409) until the screen enables it.
     */
    fun isUndrivable(tag: String): Boolean {
        val ta = ai.ciris.mobile.shared.platform.TestAutomation
        return when {
            tag.endsWith("__reason") -> false
            ai.ciris.mobile.shared.platform.RestingElements.isResting(tag) -> false
            ai.ciris.mobile.shared.platform.DisabledControls.isDisabled(tag) -> false
            tag.startsWith("btn_") || tag.startsWith("chip_") || tag.startsWith("menu_") ->
                !ta.hasClickHandler(tag)
            // A slot of a Field (`input_x__reveal`, the Show/Hide control) is a control of that Field,
            // driven by a click: it needs a click handler, not a text sink.
            tag.startsWith("input_") && tag.contains("__") ->
                !ta.hasClickHandler(tag) && !ta.hasInputSink(tag)
            tag.startsWith("input_") || tag.startsWith("quick_input_") || tag.startsWith("field_") ->
                !ta.hasInputSink(tag)
            else -> false
        }
    }

    /** The app's own account of its gates — see [StateResponse]. */
    fun handleState(): StateResponse = StateResponse(
        screen = TestAutomationState.currentScreen,
        testMode = true,
        clientMode = TestAutomationState.clientMode,
        nodeUrl = TestAutomationState.nodeUrl,
        circle = TestAutomationState.circle,
        tab = TestAutomationState.tab,
        destination = TestAutomationState.destination,
        hostOverlay = TestAutomationState.hostOverlay?.invoke().orEmpty(),
        displayName = TestDisplayName.current().orEmpty(),
        variants = UxVariants.reported(),
        onDeviceModel = ai.ciris.mobile.shared.viewmodels.onDeviceModelOffered(),
    )

    /**
     * POST /display-name (the harness's `display_name` part): the name the app SHOWS for its owner, in test mode
     * only. Never sent to the node and never stored ([TestDisplayName]); the CI label on the network record stays.
     * Every route of this server runs only in test mode already; this asks again, so the override cannot be set
     * by any other caller of the handler either.
     */
    fun handleDisplayName(
        request: DisplayNameRequest,
        testMode: Boolean = ai.ciris.mobile.shared.platform.TestAutomation.isEnabled(),
    ): ActionResponse {
        val refused = TestDisplayName.apply(request.name, testMode)
        return if (refused == null) {
            ActionResponse(success = true, action = "display-name", text = TestDisplayName.current(testMode).orEmpty())
        } else {
            ActionResponse(success = false, action = "display-name", error = refused)
        }
    }

    fun handleScreen(): ScreenResponse {
        return ScreenResponse(screen = TestAutomationState.currentScreen)
    }

    /** Suffix for a refusal: what IS usable on this screen. */
    private fun onScreenHint(): String {
        val usable = TestAutomationState.onScreenDrivable()
        val shown = usable.take(40).joinToString(", ")
        val more = if (usable.size > 40) ", … (${usable.size - 40} more)" else ""
        return "on screen and drivable now: [$shown$more]"
    }

    suspend fun handleClick(request: ClickRequest): ActionResponse {
        val element = TestAutomationState.getElement(request.testTag)

        // COMPOSED IS NOT SHOWN. A closed drawer's items are positioned off
        // screen with live handlers; firing one would drive a control the
        // person cannot see, and the harness would record a pass for a path
        // no user can take (CIRISClient#33).
        if (element != null && !element.visible) {
            return ActionResponse(
                success = false,
                element = request.testTag,
                action = "click",
                error = "${request.testTag} is composed but off screen (inside a closed drawer or sheet?); " +
                    onScreenHint()
            )
        }

        // Try the programmatic click handler FIRST, before requiring an
        // element-position entry. `testableClickable` registers the handler the
        // moment its modifier composes — popup / dialog content composes its
        // modifiers and registers handlers even though their layout positions
        // never reach the main-window `onGloballyPositioned` callback. Gating
        // on a position entry would 404 the click for handlers that are live
        // and dispatchable.
        // ON THE MAIN THREAD, BECAUSE A HANDLER WRITES COMPOSE STATE
        // (CIRISClient#30).
        //
        // A registered handler is a composable's lambda, and most of them assign
        // to a `remember { mutableStateOf(...) }`. iOS serves this request from a
        // Kotlin/Native `Worker` — a separate native thread — and a snapshot
        // write from there did not schedule recomposition. The click SUCCEEDED
        // and the UI never changed:
        //
        //   [OK]   reveal_local_login
        //   [FAIL] enter_username: no text sink is listening for input_username
        //   [FAIL] click_login_button: Element not found: btn_login_submit
        //
        // `LocalLoginForm` had never composed, so of course it registered no
        // sinks and no submit button. The screenshot from that run shows the
        // login chooser with "Local Login" still an unexpanded button.
        //
        // WHY THIS WAS iOS-ONLY, WHICH IS WHAT MADE IT HARD TO SEE. The setup
        // wizard passes 6/6 on the same run and its buttons work — because
        // SetupScreen's step state is `viewModel.state.collectAsState()`, a
        // StateFlow whose collector resumes on the main thread. Text input works
        // for the same reason: it goes through a StateFlow. The ONLY broken path
        // was a handler writing a composable's own snapshot state directly, and
        // the login form's toggle is exactly that. Android and desktop serve
        // from background threads too and recompose anyway, so the platform
        // difference is Kotlin/Native, not the architecture.
        //
        // A previous fix for this issue (the iOS `testable()` disposal, 0.5.201)
        // addressed a real defect and not this one; the symptom was unchanged,
        // which is what said the diagnosis was wrong.
        if (element != null) reveal(request.testTag)
        val clicked = withContext(Dispatchers.Main) {
            TestAutomationState.triggerClick(request.testTag)
        }
        if (clicked) {
            return ActionResponse(
                success = true,
                element = request.testTag,
                action = "click",
                coordinates = element?.let { "${it.centerX},${it.centerY}" }
            )
        }

        // DISABLED IS AN ANSWER, NOT A MISSING HANDLER. A `testableClickable`
        // with `enabled = false` has no handler by design (CIRISClient#69);
        // say so, the same way on every platform (HTTP 409 via the action).
        if (ai.ciris.mobile.shared.platform.DisabledControls.isDisabled(request.testTag)) {
            return ActionResponse(
                success = false,
                element = request.testTag,
                action = ai.ciris.mobile.shared.platform.DisabledControls.REFUSED_ACTION,
                error = ai.ciris.mobile.shared.platform.DisabledControls.refusal(request.testTag),
            )
        }

        if (element == null) {
            return ActionResponse(
                success = false,
                error = "Element not found: ${request.testTag}; " + onScreenHint()
            )
        }
        // Element is positioned but has no programmatic handler (e.g. a plain
        // `testable()` text). Caller can fall back to a coordinate-based click.
        return ActionResponse(
            success = false,
            error = "No click handler for: ${request.testTag}",
            element = request.testTag,
            coordinates = "${element.centerX},${element.centerY}"
        )
    }

    suspend fun handleInput(request: InputRequest): ActionResponse {
        val element = TestAutomationState.getElement(request.testTag)
            ?: return ActionResponse(
                success = false,
                error = "Element not found: ${request.testTag}; " + onScreenHint()
            )
        if (!element.visible) {
            return ActionResponse(
                success = false,
                element = request.testTag,
                action = "input",
                error = "${request.testTag} is composed but off screen (inside a closed drawer or sheet?); " +
                    onScreenHint()
            )
        }

        // A TAGGED FIELD IS NOT NECESSARILY A LISTENING ONE.
        //
        // Text entry is collected per screen, so a field can carry an input_*
        // tag with nothing subscribed. This used to fire the request and answer
        // success:true regardless — telling a harness it had typed something it
        // had not. Desktop stopped doing that in 0.5.197; mobile kept doing it,
        // which is why Android and iOS could report a green setup step that had
        // entered nothing (CIRISClient#28).
        if (!ai.ciris.mobile.shared.platform.TestAutomation.hasInputSink(request.testTag)) {
            return ActionResponse(
                success = false,
                element = request.testTag,
                action = "input",
                error = "no text sink is listening for ${request.testTag}; the field is " +
                    "tagged but not drivable (see GET /undrivable)"
            )
        }

        return applyInput(request.testTag, request.text, request.clearFirst)
    }

    /**
     * Post [text] to [testTag]'s sink and answer only once a screen has
     * applied it — the part of `/input` after "is there a field, and is it
     * listening". Shared with desktop's own server (CIRISClient#240): it used to
     * post, sleep a fixed 100 ms and answer success, so on a cold first launch
     * the password request replaced a username the UI thread had not collected
     * yet, every call said success, and the wizard sat on "Username is required".
     */
    suspend fun applyInput(testTag: String, text: String, clearFirst: Boolean): ActionResponse {
        val ta = ai.ciris.mobile.shared.platform.TestAutomation

        // ACKNOWLEDGE ON APPLY, NOT ON POST (CIRISClient#31).
        //
        // requestTextInput drops the request into a CONFLATING StateFlow and
        // this used to return success:true immediately. Two consequences, both
        // observed by the CIRISAgent gate:
        //
        //   1. A second request replaces a first the field has not collected
        //      yet. Typing username, password and confirm back-to-back left the
        //      password applied to nothing while all three calls reported
        //      success — the product then said "Password is required".
        //   2. Even alone, success meant "posted", never "changed".
        //
        // Every screen's dispatch calls clearTextInputRequest() after applying,
        // so the flow returning to null IS the apply signal. Waiting for it
        // serialises the requests (fixing 1) and makes the acknowledgement mean
        // what a caller assumes it means (fixing 2) — without touching any of
        // the six screens that collect.
        //
        // A timeout is reported as a failure, because "I could not confirm this
        // landed" is not success. That is the whole lesson of #30 and of the
        // handleInput sink check.
        if (!awaitFlowIdle(ta)) {
            return ActionResponse(
                success = false, element = testTag, action = "input",
                error = "a previous /input was still unapplied after ${APPLY_TIMEOUT_MS}ms; " +
                    "posting now would silently replace it",
            )
        }

        // The field comes into view first, so the text is typed where it can be seen.
        reveal(testTag)
        ta.requestTextInput(testTag, text, clearFirst)

        if (!awaitFlowIdle(ta)) {
            return ActionResponse(
                success = false, element = testTag, action = "input",
                error = "the field did not apply the text within ${APPLY_TIMEOUT_MS}ms; " +
                    "it is registered as a sink but its dispatch did not run",
            )
        }

        // Record what the field now holds, so /element and /tree can be read
        // back. Without this a consumer had no witness but a screenshot.
        // A sensitive field (a PIN) is acknowledged without being stored or echoed.
        val sensitive = ai.ciris.mobile.shared.platform.SensitiveInputs.isSensitive(testTag)
        if (!sensitive) ta.setInputValue(testTag, text)

        return ActionResponse(
            success = true,
            element = testTag,
            action = "input",
            text = if (sensitive) null else text
        )
    }

    /** The largest file `/inject-file` takes: the paperclip's own per-file ceiling. */
    const val INJECT_MAX_BYTES = 10L * 1024 * 1024
    /** The largest one armed for Files or Photo: they have no such ceiling, so this is only what a request may hold. */
    const val INJECT_ARMED_MAX_BYTES = 64L * 1024 * 1024
    fun injectCeiling(target: String): Long = if (target == InjectFileRequest.TARGET_FILES) INJECT_ARMED_MAX_BYTES else INJECT_MAX_BYTES

    /**
     * `POST /inject-file` — hand [request]'s file to the chat paperclip as if
     * picked, and answer once the chat screen has taken it (CIRISClient#222).
     *
     * iOS and Android had no such route, so the with-AI attachment flow
     * (csd_010_interact_files) could run only on desktop; desktop's own route
     * posted and answered success after a fixed 200 ms. The injection flow is
     * cleared by the chat screen's collector (`InteractViewModel`'s
     * file-injection observer) when it takes the file, so that clear is the
     * apply signal, as for `/input`. Whether the paperclip ACCEPTED the file is
     * the screen's to say (its chip or its refusal), not this route's.
     */
    suspend fun handleInjectFile(request: InjectFileRequest): ActionResponse {
        if (request.sizeBytes > injectCeiling(request.target)) {
            return ActionResponse(
                success = false, action = "inject-file",
                error = "File too large: ${request.sizeBytes} bytes (max ${injectCeiling(request.target) / (1024 * 1024)}MB)",
            )
        }
        when (request.target) {
            InjectFileRequest.TARGET_CHAT -> {}
            InjectFileRequest.TARGET_FILES -> return armFilesAdd(request)
            else -> return ActionResponse(
                success = false, action = "inject-file",
                error = "target is ${InjectFileRequest.TARGET_CHAT} or ${InjectFileRequest.TARGET_FILES}, not ${request.target}",
            )
        }
        val ta = ai.ciris.mobile.shared.platform.TestAutomation
        if (!awaitFileIdle(ta)) {
            return ActionResponse(
                success = false, action = "inject-file",
                error = "a previous file was still untaken after ${APPLY_TIMEOUT_MS}ms; injecting now would replace it",
            )
        }
        ta.injectFile(request.filename, request.mediaType, request.dataBase64, request.sizeBytes)
        if (!awaitFileIdle(ta)) {
            ta.clearFileInjectionRequest()
            return ActionResponse(
                success = false, action = "inject-file",
                error = "nothing took ${request.filename} within ${APPLY_TIMEOUT_MS}ms: " +
                    "is the chat screen (Interact) open? " + onScreenHint(),
            )
        }
        return ActionResponse(
            success = true, action = "inject-file",
            text = "${request.filename} (${request.mediaType}, ${request.sizeBytes} bytes)",
        )
    }

    /** The largest file `/inject-media` takes as bytes: under the iOS server's 16 MB body once base64. Larger goes by path. */
    const val INJECT_MEDIA_MAX_BYTES = 11L * 1024 * 1024

    /**
     * `POST /inject-media` — name or carry a runner's file for a call's camera,
     * microphone or screen share (H22, CSD-134 test-mode sources). Answers once
     * the file is read and checked: success says what it holds, a refusal says
     * why (`<reason>: <detail>`), and a refused file supplies nothing. The call
     * opens the file when it opens that device, so supply before joining (or
     * turn the camera off and on).
     *
     * [media] is the app's one [ai.ciris.mobile.shared.calls.media.SuppliedMedia];
     * a test passes its own. Outside test mode it refuses everything.
     */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun handleInjectMedia(
        request: InjectMediaRequest,
        media: ai.ciris.mobile.shared.calls.media.SuppliedMedia = ai.ciris.mobile.shared.calls.media.SuppliedMedia.shared,
    ): ActionResponse {
        fun refused(reason: String) = ActionResponse(success = false, action = "inject-media", element = request.kind, error = reason)
        if (!media.testMode()) return refused("not_test_mode: supplied media is for test mode only")
        val kind = ai.ciris.mobile.shared.calls.media.SuppliedKind.of(request.kind)
            ?: return refused("unknown_kind: kind is camera, microphone or screen, not '${request.kind}'")
        if (request.clear) {
            media.clear(kind)
            return ActionResponse(success = true, action = "inject-media", element = kind.wire, text = "cleared")
        }
        if ((request.path == null) == (request.bytes == null)) return refused("bad_request: give one of path or bytes")
        return try {
            val (path, description) = if (request.path != null) {
                request.path to media.supplyPath(kind, request.path)
            } else {
                val raw = try {
                    kotlin.io.encoding.Base64.decode(request.bytes!!)
                } catch (e: IllegalArgumentException) {
                    return refused("bad_request: bytes is not base64: ${e.message}")
                }
                if (raw.size > INJECT_MEDIA_MAX_BYTES) {
                    return refused("too_large: ${raw.size} bytes over $INJECT_MEDIA_MAX_BYTES; put the file in place and send its path")
                }
                media.supplyBytes(kind, raw)
            }
            ActionResponse(success = true, action = "inject-media", element = kind.wire, text = "$path: $description")
        } catch (e: ai.ciris.mobile.shared.calls.media.SuppliedMediaException) {
            refused(e.message ?: e.reason.token)
        }
    }

    /** The Files screen's add (CSD-007 `add`): the tag its press is registered under (FilesTags.ADD). */
    const val FILES_ADD_TAG = "btn_files_add"
    /** Photo in a chat's paperclip (CSD-091 section 2.6): it takes an armed file in place of the system's picker too. */
    const val CHAT_PHOTO_TAG = "btn_chat_photo"
    /** The same in Notes to self (CSD-008 section 2.1). */
    const val NOTES_PHOTO_TAG = "btn_notes_photo"

    /**
     * `POST /inject-file` with `target: files`: arm the Files screen's add
     * with [request]'s file (CIRISClient#395).
     *
     * On Files the PRESS is the act, so this does not take the file for the
     * screen: it arms it, and the runner then presses `btn_files_add` as a
     * person would. That press takes the armed file in place of opening the
     * platform picker and hands it to the same `onPicked` the picker feeds, so
     * the upload is the screen's own, to the node, with the screen's own
     * progress and outcome. Refused, and nothing armed, when no add is drawn:
     * a file armed for a press that cannot happen would wait for whichever
     * Files screen opened next.
     */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    private fun armFilesAdd(request: InjectFileRequest): ActionResponse {
        val ta = ai.ciris.mobile.shared.platform.TestAutomation
        val taker = listOf(FILES_ADD_TAG, CHAT_PHOTO_TAG, NOTES_PHOTO_TAG).firstOrNull { ta.hasClickHandler(it) }
        if (taker == null) {
            return ActionResponse(
                success = false, action = "inject-file",
                error = "neither the Files screen's add ($FILES_ADD_TAG) nor Photo in a chat ($CHAT_PHOTO_TAG) or in Notes to self ($NOTES_PHOTO_TAG) is drawn, so nothing could take " +
                    "${request.filename}: open Files in a circle that can add, or the paperclip. " + onScreenHint(),
            )
        }
        val bytes = try {
            kotlin.io.encoding.Base64.decode(request.dataBase64)
        } catch (e: IllegalArgumentException) {
            return ActionResponse(
                success = false, action = "inject-file",
                error = "dataBase64 is not base64: ${e.message}",
            )
        }
        TestAutomationState.armDriveFile(
            ai.ciris.mobile.shared.platform.PickedFileStream.ofBytes(request.filename, request.mediaType, bytes),
        )
        return ActionResponse(
            success = true, action = "inject-file", element = taker,
            text = "armed: the next press of $taker adds ${request.filename} " +
                "(${request.mediaType}, ${bytes.size} bytes)",
        )
    }

    private suspend fun awaitFileIdle(ta: ai.ciris.mobile.shared.platform.TestAutomation): Boolean {
        var waited = 0L
        while (ta.fileInjectionRequests.value != null && waited < APPLY_TIMEOUT_MS) {
            kotlinx.coroutines.delay(APPLY_POLL_MS)
            waited += APPLY_POLL_MS
        }
        return ta.fileInjectionRequests.value == null
    }

    suspend fun handleWait(request: WaitRequest): ActionResponse {
        val timeoutMs = request.timeoutMs ?: 5000
        val startTime = currentTimeMs()

        while (currentTimeMs() - startTime < timeoutMs) {
            // Element-position OR click-handler is a positive signal. Dialog /
            // sheet buttons register click handlers when their modifiers
            // compose (before the popup window's layout pass reaches them), so
            // `wait_for_element("btn_mode_confirm")` resolves the moment the
            // confirm-button's modifier composes inside the dialog content —
            // it does NOT have to wait for a position entry that may never
            // arrive through the popup's separate layout tree.
            //
            // But a POSITIONED element must be on screen. An off-screen entry
            // (a closed drawer's item) is a positive "composed" signal and a
            // negative "usable" one, and a wait is asking about usable
            // (CIRISClient#33). Handler-only entries have no position to judge
            // and keep the popup allowance above.
            val el = TestAutomationState.getElement(request.testTag)
            val usable = if (el != null) el.visible else TestAutomationState.hasClickHandler(request.testTag)
            if (usable) {
                return ActionResponse(success = true, element = request.testTag, action = "wait")
            }
            delay(100)
        }

        val why = if (TestAutomationState.isOffScreen(request.testTag)) {
            "${request.testTag} is composed but off screen (inside a closed drawer or sheet?)"
        } else {
            "Element not found within ${timeoutMs}ms: ${request.testTag}"
        }
        return ActionResponse(success = false, error = "$why; " + onScreenHint())
    }

    fun handleGetElement(testTag: String): ElementInfo? {
        // Stamped exactly as /tree does: one element must never disagree with
        // the list it appears in.
        return TestAutomationState.getElement(testTag)?.let { withDrivability(it) }
    }

    /**
     * Scroll the screen, and answer for whether it MOVED.
     *
     * This used to post to a flow nothing collected and return success:true --
     * on every platform (CIRISClient#33). A harness recovering from an
     * off-screen refusal by scrolling was told the scroll worked and then hit
     * the identical refusal, which reads as a flaky app rather than a missing
     * feature. Acknowledged on apply, exactly like /input (#31): the consumer
     * clears the flow after scrolling, so the flow returning to null IS the
     * signal, and a timeout is a failure because "I could not confirm this
     * landed" is not success.
     */
    suspend fun handleScroll(request: ScrollRequest): ActionResponse {
        if (!TestAutomationState.hasScrollable()) {
            return ActionResponse(
                success = false,
                element = request.testTag,
                action = "scroll",
                error = "nothing on screen '${TestAutomationState.currentScreen}' can scroll " +
                    "(no testableVerticalScroll registered), so the request would move nothing; " +
                    onScreenHint()
            )
        }
        if (!awaitScrollIdle()) {
            return ActionResponse(
                success = false, element = request.testTag, action = "scroll",
                error = "a previous /scroll was still unapplied after ${APPLY_TIMEOUT_MS}ms",
            )
        }
        TestAutomationState.takeScrollOutcome()
        val posted = TestAutomationState.requestScroll(
            request.testTag, request.direction, request.amount, request.container,
        )
        if (!awaitScrollIdle()) {
            // Taken back: one step that was not applied must not refuse every later one.
            TestAutomationState.clearScrollRequest(posted)
            return ActionResponse(
                success = false, element = request.testTag, action = "scroll",
                error = "the screen did not apply the scroll within ${APPLY_TIMEOUT_MS}ms",
            )
        }

        // ACCEPTED IS NOT MOVED (CIRISClient#44). The offsets say which.
        val outcome = TestAutomationState.takeScrollOutcome()
            ?: return ActionResponse(
                success = false, element = request.testTag, action = "scroll",
                error = "the screen consumed the request but reported no outcome",
            )
        val moved = "moved ${outcome.from}\u2192${outcome.to} of ${outcome.max}"
        if (outcome.from == outcome.to) {
            val why = when {
                outcome.max == 0 ->
                    "the scrollable on screen '${TestAutomationState.currentScreen}' has NO overflow " +
                        "(maxValue=0), so this is not the container holding what you are looking for"
                request.direction.lowercase() == "up" && outcome.from == 0 ->
                    "already at the top"
                outcome.from >= outcome.max ->
                    "already at the bottom (${outcome.from} of ${outcome.max})"
                else -> "the scrollable did not move ($moved)"
            }
            return ActionResponse(
                success = false, element = request.testTag, action = "scroll",
                text = moved,
                error = "$why; " + onScreenHint(),
            )
        }
        return ActionResponse(
            success = true,
            element = request.testTag,
            action = "scroll",
            text = "${request.direction}:${request.amount} $moved"
        )
    }

    /**
     * Combined action + view handler.
     * Performs action, waits, returns updated UI state.
     * Reduces 3 API calls (action + sleep + tree) to 1.
     */
    suspend fun handleActAndView(request: ActAndViewRequest): ActAndViewResponse {
        // 1. Perform the action
        val actionResult = when (request.action.lowercase()) {
            "click" -> handleClick(ClickRequest(request.testTag))
            "input" -> handleInput(InputRequest(request.testTag, request.text ?: "", request.clearFirst))
            "wait" -> handleWait(WaitRequest(request.testTag, request.waitMs))
            else -> ActionResponse(success = false, error = "Unknown action: ${request.action}")
        }

        // 2. Wait for UI to settle
        if (request.waitMs > 0 && request.action.lowercase() != "wait") {
            delay(request.waitMs.toLong())
        }

        // 3. Get current screen
        val screen = TestAutomationState.currentScreen

        // 4. Get elements (optionally filtered)
        val allElements = TestAutomationState.getAllElements().values.toList()
        val filteredElements = if (request.filterTags.isNullOrEmpty()) {
            allElements
        } else {
            allElements.filter { element ->
                request.filterTags.any { pattern ->
                    element.testTag.contains(pattern, ignoreCase = true)
                }
            }
        }

        return ActAndViewResponse(
            actionResult = actionResult,
            screen = screen,
            elements = filteredElements,
            elementCount = filteredElements.size
        )
    }

    // Platform-independent time
    private fun currentTimeMs(): Long {
        return kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
    }
}
