package ai.ciris.desktop.testing

import ai.ciris.mobile.shared.platform.TestAutomation
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.awt.Rectangle
import java.awt.Robot
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO

/**
 * Test Automation Server for CIRIS Desktop App
 *
 * Provides HTTP endpoints for UI automation:
 * - GET /health - Server health check
 * - GET /tree - Get UI element tree (testTags and positions)
 * - POST /click - Click element by testTag
 * - POST /input - Input text to element
 * - GET /screen - Get current screen name
 * - POST /navigate - Navigate to a screen
 *
 * Enable by setting CIRIS_TEST_MODE=true environment variable.
 */
class TestAutomationServer(
    private val port: Int = 9091
) {
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    // Registry of UI elements with their positions and testTags
    // Updated by Compose via registerElement() calls
    private val elements = ConcurrentHashMap<String, ElementInfo>()

    // Window position offset (for converting window coords to screen coords).
    //
    // NODE VENDOR DRIFT #19 (restored after the 2.9.28 re-vendor dropped it):
    // these are only the LAST-KNOWN values. `Main.kt` seeds them from a
    // `LaunchedEffect(Unit)` that reads `frame.x/frame.y` before the window
    // manager has placed the window, and its `componentMoved` listener never
    // fires for that initial placement — so on any WM that positions windows
    // itself (i.e. every tiling/desktop Linux WM) they stayed 0 and every
    // Robot-driven click landed off-target by the window origin, silently.
    // `originX`/`originY` below therefore prefer the LIVE AWT bounds and treat
    // these as a fallback for the window-not-yet-attached case.
    @Volatile
    var windowX: Int = 0
    @Volatile
    var windowY: Int = 0

    /**
     * NODE VENDOR DRIFT #19: the screen origin of the Compose CONTENT area, read
     * live so a WM-placed or user-dragged window cannot desynchronise the element
     * registry.
     *
     * Compose reports element positions via `positionInWindow()`, which is
     * relative to the content area — so the frame's decoration insets have to
     * be added too, or every click is short by the title-bar height. Insets are
     * zero for an undecorated window, which makes this a no-op there.
     */
    private fun contentOrigin(): Pair<Int, Int> {
        val w = awtWindow ?: return windowX to windowY
        return runCatching {
            val ins = w.insets
            (w.x + (ins?.left ?: 0)) to (w.y + (ins?.top ?: 0))
        }.getOrDefault(windowX to windowY)
    }

    private val originX: Int get() = contentOrigin().first
    private val originY: Int get() = contentOrigin().second

    /**
     * Where `/screenshot`'s image sits in `/tree`'s coordinates: the content
     * area's origin (the one [registerElement] adds) and its size in the
     * image's pixels. An element's `x - origin.x` is its x in the image, so a
     * harness can mask a still by test tag (CIRISHarness#83, the host's
     * `locate` part in testing/gate/host_adapters.py). Null before the window
     * is attached.
     */
    private fun contentFrame(): ContentFrame? {
        val w = awtWindow ?: return null
        return runCatching {
            val ins = w.insets
            val scale = w.graphicsConfiguration?.defaultTransform?.scaleX ?: 1.0
            ContentFrame(
                x = originX,
                y = originY,
                width = ((w.width - (ins?.left ?: 0) - (ins?.right ?: 0)) * scale).toInt(),
                height = ((w.height - (ins?.top ?: 0) - (ins?.bottom ?: 0)) * scale).toInt(),
            )
        }.getOrNull()
    }

    // Current screen name
    @Volatile
    var currentScreen: String = "unknown"

    // AWT window reference for screenshot capture
    @Volatile
    var awtWindow: java.awt.Window? = null

    // AWT Robot for screen capture (lazy init)
    private val robot: Robot by lazy { Robot() }

    /**
     * NODE VENDOR DRIFT #19 (restored after the 2.9.28 re-vendor dropped it).
     *
     * Bring the app window to the front and let the compositor settle.
     *
     * `Robot.createScreenCapture` grabs a REGION OF THE SCREEN, not the window's
     * own buffer — so whatever is stacked above the app is what lands in the
     * PNG. Before this, `/screenshot` could return a pixel-perfect capture of
     * somebody else's terminal while reporting `success: true`, which makes it
     * worse than no screenshot at all: a green automation run with evidence
     * attached that is not evidence of the app. Raising here keeps the endpoint
     * self-sufficient, so a walk-test needs no external window manager tooling.
     */
    private fun raiseWindow() {
        val w = awtWindow ?: return
        runCatching {
            javax.swing.SwingUtilities.invokeAndWait {
                w.toFront()
                w.requestFocus()
                (w as? java.awt.Frame)?.let { f ->
                    if (f.state == java.awt.Frame.ICONIFIED) f.state = java.awt.Frame.NORMAL
                }
            }
            // The WM raise is asynchronous to the AWT call; without a settle the
            // capture can still catch the previous stacking order.
            Thread.sleep(450)
        }
    }

    /**
     * THE WINDOW'S OWN PIXELS, NOT THE SCREEN'S (CIRISClient#60).
     *
     * [raiseWindow] was the first answer to "a screenshot of somebody else's
     * terminal", and it is not enough: a window manager with focus-stealing
     * prevention may decline the raise, and then `Robot` captures whatever is
     * stacked on top — while reporting success. It happened again on
     * 2026-09-22, on a developer desktop, mid-atlas.
     *
     * Compose draws into a skiko `SkiaLayer`, and the layer can read back its
     * own last frame. That frame is the app and nothing else, whatever the
     * stacking order, on any display. The screen capture remains only as a
     * fallback, and the response says which one it was, so a caller never
     * mistakes a region of the screen for evidence of the app.
     */
    private fun captureWindow(window: java.awt.Window): Pair<java.awt.image.BufferedImage, String> {
        val layer = findSkiaLayer(window)
        if (layer != null) {
            // THE PIXELS ARE COPIED OUT BEFORE THE BITMAP CAN GO AWAY. The first
            // version returned the skia Bitmap from invokeAndWait and converted
            // it afterwards, on this thread, with nothing keeping the native
            // bitmap alive. The JVM crashed reading freed memory
            // (EXCEPTION_ACCESS_VIOLATION in ScopedMemoryAccess.getByte,
            // Windows leg, 2026-09-25 11:16). It was a race, so it passed on
            // other runs. Now the copy into a Java array and the close both
            // happen inside the one block that owns the bitmap.
            val own = runCatching {
                var copied: java.awt.image.BufferedImage? = null
                javax.swing.SwingUtilities.invokeAndWait {
                    val bitmap = layer.screenshot() ?: return@invokeAndWait
                    try {
                        copied = copyToArgb(bitmap)
                    } finally {
                        bitmap.close()
                    }
                }
                copied
            }.getOrNull()
            if (own != null && own.width > 0 && own.height > 0) return own to "window"
        }
        println("[TestAutomation] screenshot: no readable render layer — falling back to a SCREEN capture, which may include other windows")
        raiseWindow()
        val b = window.bounds
        return robot.createScreenCapture(Rectangle(b.x, b.y, b.width, b.height)) to "screen"
    }

    /**
     * The window's own last frame as BGRA bytes (unpremultiplied), with its width and height: [captureWindow]'s
     * readback without the conversion to an image or the PNG encode, which are most of a frame's cost (about 30 ms
     * of 66 on xvfb). What the desktop recorder films from (`testing/gate/capture_parts.py`, `?format=raw`). Null when
     * the window has no readable render layer: the screen capture is not offered raw, so a caller takes a PNG.
     */
    private fun captureRawBgra(window: java.awt.Window): Triple<ByteArray, Int, Int>? {
        val layer = findSkiaLayer(window) ?: return null
        return runCatching {
            var out: Triple<ByteArray, Int, Int>? = null
            javax.swing.SwingUtilities.invokeAndWait {
                val bitmap = layer.screenshot() ?: return@invokeAndWait
                try {
                    val w = bitmap.width
                    val h = bitmap.height
                    if (w > 0 && h > 0) {
                        val info = org.jetbrains.skia.ImageInfo(
                            w, h, org.jetbrains.skia.ColorType.BGRA_8888, org.jetbrains.skia.ColorAlphaType.UNPREMUL,
                        )
                        // Copied out inside the block that owns the bitmap, as captureWindow does.
                        bitmap.readPixels(info, w * 4, 0, 0)?.let { out = Triple(it, w, h) }
                    }
                } finally {
                    bitmap.close()
                }
            }
            out
        }.getOrNull()
    }

    /**
     * The bitmap's pixels as a plain ARGB image on the Java heap. It is read
     * as BGRA unpremultiplied bytes, a copy the bitmap no longer owns. Plain
     * ARGB also suits ImageIO's PNG writer, which rejects skiko's own layout
     * mid-file ("Index -1 out of bounds").
     */
    private fun copyToArgb(bitmap: org.jetbrains.skia.Bitmap): java.awt.image.BufferedImage? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val info = org.jetbrains.skia.ImageInfo(
            w, h, org.jetbrains.skia.ColorType.BGRA_8888, org.jetbrains.skia.ColorAlphaType.UNPREMUL,
        )
        val bytes = bitmap.readPixels(info, w * 4, 0, 0) ?: return null
        val argb = IntArray(w * h)
        for (i in argb.indices) {
            val o = i * 4
            val b = bytes[o].toInt() and 0xFF
            val g = bytes[o + 1].toInt() and 0xFF
            val r = bytes[o + 2].toInt() and 0xFF
            val a = bytes[o + 3].toInt() and 0xFF
            argb[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        return java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB).apply {
            setRGB(0, 0, w, h, argb, 0, w)
        }
    }

    private fun findSkiaLayer(c: java.awt.Component): org.jetbrains.skiko.SkiaLayer? {
        if (c is org.jetbrains.skiko.SkiaLayer) return c
        if (c is java.awt.Container) {
            for (child in c.components) findSkiaLayer(child)?.let { return it }
        }
        return null
    }

    // Callback for navigation requests
    var onNavigationRequest: ((String) -> Unit)? = null

    /**
     * Perform a real mouse click at screen coordinates using java.awt.Robot.
     * This works for ALL UI elements including dropdowns, menus, and popups
     * that don't have programmatic click handlers.
     */
    private fun performMouseClick(screenX: Int, screenY: Int) {
        robot.mouseMove(screenX, screenY)
        Thread.sleep(50)
        robot.mousePress(java.awt.event.InputEvent.BUTTON1_DOWN_MASK)
        Thread.sleep(30)
        robot.mouseRelease(java.awt.event.InputEvent.BUTTON1_DOWN_MASK)
    }

    /**
     * Update window position (call when window moves)
     */
    fun updateWindowPosition(x: Int, y: Int) {
        windowX = x
        windowY = y
    }

    /**
     * Register a UI element for automation
     * Call this from Compose modifiers when elements are positioned
     * Coordinates are converted to absolute screen position using window offset
     */
    fun registerElement(testTag: String, x: Int, y: Int, width: Int, height: Int, text: String? = null) {
        // Convert window-relative to screen-absolute coordinates, against the
        // window's LIVE origin (see originX/originY — NODE VENDOR DRIFT #19).
        val screenX = x + originX
        val screenY = y + originY
        elements[testTag] = ElementInfo(
            testTag = testTag,
            x = screenX,
            y = screenY,
            width = width,
            height = height,
            text = text,
            centerX = screenX + width / 2,
            centerY = screenY + height / 2,
            visible = ai.ciris.mobile.shared.testing.isOnScreen(width, height),
        )
    }

    /** What a harness could act on right now: on screen, with a handler. */
    private fun onScreenHint(): String {
        val usable = elements.values
            .filter { it.visible && TestAutomation.hasClickHandler(it.testTag) }
            .map { it.testTag }.sorted()
        return "on screen and drivable now: [${usable.take(40).joinToString(", ")}" +
            (if (usable.size > 40) ", … (${usable.size - 40} more)]" else "]")
    }

    /**
     * Unregister a UI element (when it leaves composition)
     */
    fun unregisterElement(testTag: String) {
        elements.remove(testTag)
    }

    /**
     * Clear all registered elements (on screen transition)
     */
    fun clearElements() {
        elements.clear()
    }

    /**
     * Start the automation server
     */
    fun start() {
        // Bind to localhost only - never expose to LAN (security)
        embeddedServer(CIO, port = port, host = "127.0.0.1") {
            install(ContentNegotiation) {
                json(Json {
                    prettyPrint = true
                    isLenient = true
                    ignoreUnknownKeys = true
                })
            }

            // Global exception handling
            install(io.ktor.server.plugins.statuspages.StatusPages) {
                exception<Throwable> { call, cause ->
                    println("[TestAutomation] Error: ${cause.message}")
                    cause.printStackTrace()
                    call.respondText(
                        text = """{"error": "${cause.message?.replace("\"", "'")}"}""",
                        contentType = io.ktor.http.ContentType.Application.Json,
                        status = io.ktor.http.HttpStatusCode.InternalServerError
                    )
                }
            }

            routing {
                // Health check
                get("/health") {
                    call.respond(HealthResponse(status = "ok", testMode = true))
                }

                // Get UI element tree
                get("/tree") {
                    val tree = elements.values.toList().sortedBy { it.testTag }.map {
                        it.copy(
                            canClick = TestAutomation.hasClickHandler(it.testTag),
                            canInput = TestAutomation.hasInputSink(it.testTag),
                        )
                    }
                    call.respond(TreeResponse(
                        screen = currentScreen,
                        elements = tree,
                        count = tree.size,
                        content = contentFrame(),
                    ))
                }

                /**
                 * THE INVARIANT: every interactive control on screen is drivable.
                 *
                 * Returns the tagged elements automation can see but not drive.
                 * `btn_*` needs a click handler; `input_*`/`field_*` needs a
                 * listening text sink. Display tags (`txt_*`, `text_*`,
                 * `screen_*`, `card_*`) are exempt — being readable IS their job.
                 *
                 * A QA gate asserts this is empty on each screen it visits. That
                 * turns "tagged but not drivable" from something discovered by a
                 * flaky click into something a build can fail on.
                 */
                get("/undrivable") {
                    val offenders = elements.values
                        .filter { e ->
                            val t = e.testTag
                            when {
                                t.startsWith("btn_") || t.startsWith("chip_") || t.startsWith("menu_") ->
                                    !TestAutomation.hasClickHandler(t)
                                // A Field's slot (`input_x__reveal`, Show/Hide) is driven by a click. The same rule
                                // as the shared handler (TestAutomationHandler.handleUndrivable), kept in step by hand.
                                t.startsWith("input_") && t.contains("__") ->
                                    !TestAutomation.hasClickHandler(t) && !TestAutomation.hasInputSink(t)
                                t.startsWith("input_") || t.startsWith("quick_input_") || t.startsWith("field_") ->
                                    !TestAutomation.hasInputSink(t)
                                else -> false
                            }
                        }
                        .map { it.testTag }
                        .sorted()
                    call.respond(UndrivableResponse(
                        screen = currentScreen,
                        undrivable = offenders,
                        count = offenders.size,
                    ))
                }

                // The app's own account of its gates -- see StateResponse.
                get("/state") {
                    call.respond(ai.ciris.mobile.shared.testing.StateResponse(
                        screen = currentScreen,
                        testMode = true,
                        clientMode = ai.ciris.mobile.shared.testing.TestAutomationState.clientMode,
                        nodeUrl = ai.ciris.mobile.shared.testing.TestAutomationState.nodeUrl,
                        circle = ai.ciris.mobile.shared.testing.TestAutomationState.circle,
                        tab = ai.ciris.mobile.shared.testing.TestAutomationState.tab,
                        destination = ai.ciris.mobile.shared.testing.TestAutomationState.destination,
                        displayName = ai.ciris.mobile.shared.testing.TestDisplayName.current().orEmpty(),
                        variants = ai.ciris.mobile.shared.testing.UxVariants.reported(),
                        onDeviceModel = ai.ciris.mobile.shared.viewmodels.onDeviceModelOffered(),
                    ))
                }

                // The name the app shows for its owner, test mode only (the harness's display_name part).
                post("/display-name") {
                    val request = call.receive<ai.ciris.mobile.shared.testing.DisplayNameRequest>()
                    val r = ai.ciris.mobile.shared.testing.TestAutomationHandler.handleDisplayName(request)
                    val resp = ActionResponse(success = r.success, action = r.action, text = r.text, error = r.error)
                    call.respond(if (r.success) HttpStatusCode.OK else HttpStatusCode.BadRequest, resp)
                }

                // Get current screen
                get("/screen") {
                    call.respond(ScreenResponse(screen = currentScreen))
                }

                // Click element by testTag (programmatic - no mouse movement)
                post("/click") {
                    val request = call.receive<ClickRequest>()
                    val element = elements[request.testTag]

                    // COMPOSED IS NOT SHOWN (CIRISClient#33): a closed drawer's item
                    // has a live handler and no on-screen pixels. Refuse rather than
                    // drive a control the person cannot see.
                    if (element != null && !element.visible) {
                        call.respond(ActionResponse(
                            success = false,
                            element = request.testTag,
                            action = "click",
                            error = "${request.testTag} is composed but off screen (inside a closed drawer or sheet?); " +
                                onScreenHint()
                        ))
                        return@post
                    }

                    // Try the programmatic click handler FIRST. `testableClickable`
                    // registers handlers the moment its modifier composes, so dialog /
                    // sheet buttons that live inside a Compose Popup (AlertDialog,
                    // ModalBottomSheet) ARE dispatchable from the main process even
                    // though their layout positions never reach this server's element
                    // map — the popup's layout pass happens in a separate window.
                    // A positioned one comes into view first, as a person scrolls to a button before pressing it.
                    if (element != null) ai.ciris.mobile.shared.testing.TestAutomationHandler.reveal(request.testTag)
                    val clicked = ai.ciris.mobile.shared.platform.UiThreadClick.trigger(request.testTag)
                    if (clicked) {
                        call.respond(ActionResponse(
                            success = true,
                            element = request.testTag,
                            action = "click",
                            coordinates = element?.let { "${it.centerX},${it.centerY}" }
                        ))
                        return@post
                    }

                    // DISABLED: REFUSED, NOT COORDINATE-CLICKED. A disabled
                    // `testableClickable` has no handler by design, and the
                    // fallback below used to click the greyed-out button and
                    // answer success — while iOS and Android answered "No click
                    // handler" for the same control (run 36733112700). All three
                    // now say what it is (ai.ciris.mobile.shared.platform.DisabledControls).
                    if (ai.ciris.mobile.shared.platform.DisabledControls.isDisabled(request.testTag)) {
                        call.respond(
                            HttpStatusCode.Conflict,
                            ActionResponse(
                                success = false,
                                element = request.testTag,
                                action = ai.ciris.mobile.shared.platform.DisabledControls.REFUSED_ACTION,
                                error = ai.ciris.mobile.shared.platform.DisabledControls.refusal(request.testTag),
                            )
                        )
                        return@post
                    }

                    if (element == null) {
                        call.respond(
                            HttpStatusCode.NotFound,
                            ActionResponse(success = false, error = "Element not found: ${request.testTag}; " + onScreenHint())
                        )
                        return@post
                    }

                    // NO HANDLER: STILL CLICKED, BUT NO LONGER SILENTLY.
                    //
                    // Falling back to a Robot click at the element's centre is luck
                    // about DPI, window size and platform scaling. It worked on
                    // Linux and Windows and missed on macOS five times running, and
                    // the miss was invisible — no verdict, no client log line, and a
                    // screenshot identical to a working screen (CIRISClient#28).
                    //
                    // The fallback stays, because removing it would break flows that
                    // work today. What changes is that the response SAYS it was used,
                    // so a harness can treat a coordinate click as the defect it is
                    // rather than as a pass. GET /undrivable lists these ahead of time.
                    println("[TestAutomation] No programmatic handler for ${request.testTag}, falling back to mouse click at (${element.centerX}, ${element.centerY})")
                    performMouseClick(element.centerX, element.centerY)

                    call.respond(ActionResponse(
                        error = "no programmatic handler for ${request.testTag}; " +
                            "used a coordinate click, which is not reliable across DPI or platform",
                        success = true,
                        element = element.testTag,
                        action = "mouse-click",
                        coordinates = "${element.centerX},${element.centerY}"
                    ))
                }

                // Input text to element (programmatic - no keyboard input)
                post("/input") {
                    val request = call.receive<InputRequest>()
                    val element = elements[request.testTag]

                    if (element == null) {
                        call.respond(
                            HttpStatusCode.NotFound,
                            ActionResponse(success = false, error = "Element not found: ${request.testTag}")
                        )
                        return@post
                    }

                    // A TAGGED FIELD IS NOT NECESSARILY A LISTENING ONE.
                    //
                    // Text entry is collected per screen by hand, so a field can
                    // carry an `input_*` tag with nothing subscribed. This used to
                    // fire the request, sleep 100ms and answer `success: true`
                    // regardless — reporting text that was never typed, which a
                    // harness cannot distinguish from text that was. 124 of the
                    // 127 `input_*` tags had no sink when this was written.
                    if (!TestAutomation.hasInputSink(request.testTag)) {
                        call.respond(
                            HttpStatusCode.UnprocessableEntity,
                            ActionResponse(
                                success = false,
                                element = element.testTag,
                                action = "input",
                                error = "no text sink is listening for ${request.testTag}; " +
                                    "the field is tagged but not drivable (see GET /undrivable)"
                            )
                        )
                        return@post
                    }

                    // ACKNOWLEDGE ON APPLY, AS MOBILE DOES (CIRISClient#240). This
                    // posted, slept a fixed 100 ms and answered success. On a cold
                    // first launch (CIRISAgent run 40192130788, macOS) the UI
                    // thread had not collected the username before the password
                    // request replaced it in the conflating flow; every call said
                    // success and the wizard sat on "Username is required". The
                    // shared applyInput waits for the previous request to drain,
                    // posts, and waits for a screen to apply it — or says it did not.
                    val r = ai.ciris.mobile.shared.testing.TestAutomationHandler
                        .applyInput(request.testTag, request.text, request.clearFirst)
                    val applied = ActionResponse(
                        success = r.success, element = r.element, action = r.action,
                        text = r.text, error = r.error,
                    )
                    if (applied.success) {
                        call.respond(applied)
                    } else {
                        call.respond(HttpStatusCode.Conflict, applied)
                    }
                }

                // Navigate to screen
                post("/navigate") {
                    val request = call.receive<NavigateRequest>()
                    val callback = onNavigationRequest

                    if (callback == null) {
                        call.respond(
                            HttpStatusCode.ServiceUnavailable,
                            ActionResponse(success = false, error = "Navigation callback not configured")
                        )
                        return@post
                    }

                    callback(request.screen)

                    // Wait for navigation to complete
                    delay(500)

                    call.respond(ActionResponse(
                        success = true,
                        action = "navigate",
                        screen = request.screen
                    ))
                }

                // Wait for element to appear
                post("/wait") {
                    val request = call.receive<WaitRequest>()
                    val startTime = System.currentTimeMillis()
                    val timeoutMs = request.timeoutMs ?: 5000

                    while (System.currentTimeMillis() - startTime < timeoutMs) {
                        // Position OR click-handler is a positive signal. Dialog buttons
                        // register their click handler when their `testableClickable`
                        // modifier composes inside the popup content; the layout pass
                        // for the popup window doesn't deliver a position event back to
                        // the main window, so accepting the handler signal lets
                        // `wait_for_element("btn_mode_confirm")` resolve as soon as the
                        // confirm-button is composed and ready to click.
                        // A POSITIONED element must also be on screen (CIRISClient#33);
                        // handler-only entries keep the popup allowance.
                        val el = elements[request.testTag]
                        val usable = if (el != null) el.visible else TestAutomation.hasClickHandler(request.testTag)
                        if (usable) {
                            call.respond(ActionResponse(
                                success = true,
                                element = request.testTag,
                                action = "wait"
                            ))
                            return@post
                        }
                        delay(100)
                    }

                    call.respond(
                        HttpStatusCode.NotFound,
                        ActionResponse(
                            success = false,
                            error = (if (elements[request.testTag]?.visible == false)
                                "${request.testTag} is composed but off screen (inside a closed drawer or sheet?)"
                            else "Element not found within ${timeoutMs}ms: ${request.testTag}") +
                                "; " + onScreenHint()
                        )
                    )
                }

                // Mouse click - real AWT Robot click at element or coordinates
                // Works for dropdowns, popup menus, and any element
                post("/mouse-click") {
                    val request = call.receive<ClickRequest>()
                    val element = elements[request.testTag]

                    if (element == null) {
                        call.respond(
                            HttpStatusCode.NotFound,
                            ActionResponse(success = false, error = "Element not found: ${request.testTag}")
                        )
                        return@post
                    }

                    performMouseClick(element.centerX, element.centerY)

                    call.respond(ActionResponse(
                        success = true,
                        element = element.testTag,
                        action = "mouse-click",
                        coordinates = "${element.centerX},${element.centerY}"
                    ))
                }

                // Mouse click at raw screen coordinates
                post("/mouse-click-xy") {
                    val body = call.receiveText()
                    val json = kotlinx.serialization.json.Json.parseToJsonElement(body)
                    val x = json.jsonObject["x"]?.jsonPrimitive?.int ?: 0
                    val y = json.jsonObject["y"]?.jsonPrimitive?.int ?: 0

                    performMouseClick(x, y)

                    call.respond(ActionResponse(
                        success = true,
                        action = "mouse-click-xy",
                        coordinates = "$x,$y"
                    ))
                }

                // Scroll - programmatic scroll on an element (uses Robot mouse wheel)
                post("/scroll") {
                    val body = call.receiveText()
                    val json = kotlinx.serialization.json.Json.parseToJsonElement(body)
                    val testTag = json.jsonObject["testTag"]?.jsonPrimitive?.content ?: ""
                    val direction = json.jsonObject["direction"]?.jsonPrimitive?.content ?: "down"
                    val amount = json.jsonObject["amount"]?.jsonPrimitive?.int ?: 300
                    // Optional: WHICH scrollable to move. Absent, the
                    // dispatcher guesses; present, the named one wins.
                    val container = json.jsonObject["container"]?.jsonPrimitive?.content

                    // THE SHARED HANDLER FIRST, and it answers for whether the
                    // screen MOVED (CIRISClient#33). This used to post to a
                    // flow nothing collected and reply success:true always,
                    // with a Robot wheel at the element's centre as the only
                    // thing that could really scroll -- and for an OFF-SCREEN
                    // element, which is exactly when a harness scrolls now,
                    // that centre is a clipped zero-size rect, so the wheel
                    // turned somewhere meaningless and the reply still said
                    // success.
                    val resp = ai.ciris.mobile.shared.testing.TestAutomationHandler.handleScroll(
                        ai.ciris.mobile.shared.testing.ScrollRequest(
                            testTag, direction, amount, container
                        )
                    )
                    if (resp.success) {
                        call.respond(resp)
                        return@post
                    }

                    // Nothing Compose-side could take it. Fall back to the
                    // wheel over a POSITIONED element -- native scroll areas
                    // and anything not wrapped in testableVerticalScroll --
                    // and say which path ran, so a caller is never told a
                    // no-op succeeded.
                    val element = elements[testTag]
                    if (element == null || !element.visible) {
                        call.respond(HttpStatusCode.NotFound, resp)
                        return@post
                    }
                    robot.mouseMove(element.centerX, element.centerY)
                    Thread.sleep(50)
                    val wheelAmount = if (direction == "up") -(amount / 30) else (amount / 30)
                    robot.mouseWheel(wheelAmount)
                    call.respond(ai.ciris.mobile.shared.testing.ActionResponse(
                        success = true,
                        element = testTag,
                        action = "mouse-wheel",
                        text = "$direction:$amount"
                    ))
                }

                // Act and View - combined action + tree fetch in one call
                // Reduces 3 API calls (action + sleep + tree) to 1
                post("/act") {
                    val request = call.receive<ai.ciris.mobile.shared.testing.ActAndViewRequest>()

                    // 1. Perform the action
                    val actionResult: ai.ciris.mobile.shared.testing.ActionResponse = when (request.action.lowercase()) {
                        "click" -> {
                            val element = elements[request.testTag]
                            // Try the programmatic click handler FIRST (same reasoning as
                            // the /click route — popup / dialog buttons register handlers
                            // when their modifier composes, even though the popup's layout
                            // pass never delivers a position event back to this server).
                            val clicked = ai.ciris.mobile.shared.platform.UiThreadClick.trigger(request.testTag)
                            when {
                                clicked -> ai.ciris.mobile.shared.testing.ActionResponse(
                                    success = true,
                                    element = request.testTag,
                                    action = "click",
                                    coordinates = element?.let { "${it.centerX},${it.centerY}" }
                                )
                                element == null -> ai.ciris.mobile.shared.testing.ActionResponse(
                                    success = false,
                                    error = "Element not found: ${request.testTag}"
                                )
                                else -> {
                                    // Element is positioned but has no programmatic handler.
                                    performMouseClick(element.centerX, element.centerY)
                                    ai.ciris.mobile.shared.testing.ActionResponse(
                                        success = true,
                                        element = request.testTag,
                                        action = "mouse-click",
                                        coordinates = "${element.centerX},${element.centerY}"
                                    )
                                }
                            }
                        }
                        "input" -> {
                            val element = elements[request.testTag]
                            if (element == null) {
                                ai.ciris.mobile.shared.testing.ActionResponse(
                                    success = false,
                                    error = "Element not found: ${request.testTag}"
                                )
                            } else if (!TestAutomation.hasInputSink(request.testTag)) {
                                ai.ciris.mobile.shared.testing.ActionResponse(
                                    success = false, element = request.testTag, action = "input",
                                    error = "no text sink is listening for ${request.testTag}; " +
                                        "the field is tagged but not drivable (see GET /undrivable)",
                                )
                            } else {
                                // Same acknowledge-on-apply as /input (CIRISClient#240).
                                ai.ciris.mobile.shared.testing.TestAutomationHandler
                                    .applyInput(request.testTag, request.text ?: "", request.clearFirst)
                            }
                        }
                        else -> ai.ciris.mobile.shared.testing.ActionResponse(
                            success = false,
                            error = "Unknown action: ${request.action}"
                        )
                    }

                    // 2. Wait for UI to settle
                    if (request.waitMs > 0) {
                        delay(request.waitMs.toLong())
                    }

                    // 3. Get filtered elements
                    val allElements = elements.values.toList()
                    val filterPatterns = request.filterTags
                    val filteredElements = if (filterPatterns.isNullOrEmpty()) {
                        allElements
                    } else {
                        allElements.filter { element ->
                            filterPatterns.any { pattern ->
                                element.testTag.contains(pattern, ignoreCase = true)
                            }
                        }
                    }

                    call.respond(ai.ciris.mobile.shared.testing.ActAndViewResponse(
                        actionResult = actionResult,
                        screen = currentScreen,
                        elements = filteredElements.map { e ->
                            ai.ciris.mobile.shared.testing.ElementInfo(
                                testTag = e.testTag,
                                x = e.x,
                                y = e.y,
                                width = e.width,
                                height = e.height,
                                text = e.text,
                                centerX = e.centerX,
                                centerY = e.centerY,
                                visible = e.visible,
                            )
                        },
                        elementCount = filteredElements.size
                    ))
                }

                // Inject a file attachment (bypasses native file picker for test automation)
                post("/inject-file") {
                    val request = call.receive<InjectFileRequest>()
                    // The shared handler, as on iOS and Android (CIRISClient#222):
                    // it answers once the chat screen has taken the file, where
                    // this answered success after a fixed 200 ms either way.
                    val r = ai.ciris.mobile.shared.testing.TestAutomationHandler.handleInjectFile(
                        ai.ciris.mobile.shared.testing.InjectFileRequest(
                            request.filename, request.mediaType, request.dataBase64, request.sizeBytes,
                            request.target,
                        )
                    )
                    val resp = ActionResponse(success = r.success, action = r.action, text = r.text, error = r.error)
                    call.respond(
                        when {
                            r.success -> HttpStatusCode.OK
                            request.sizeBytes > ai.ciris.mobile.shared.testing.TestAutomationHandler.INJECT_MAX_BYTES -> HttpStatusCode.BadRequest
                            else -> HttpStatusCode.Conflict
                        },
                        resp,
                    )
                }

                // A runner's own clip or recording for a call's camera, microphone or
                // screen share (H22). The shared handler, as on Android and iOS: it reads
                // and checks the file, and a refusal names its reason (400).
                post("/inject-media") {
                    val request = call.receive<ai.ciris.mobile.shared.testing.InjectMediaRequest>()
                    val r = ai.ciris.mobile.shared.testing.TestAutomationHandler.handleInjectMedia(request)
                    val resp = ActionResponse(success = r.success, element = r.element, action = r.action, text = r.text, error = r.error)
                    call.respond(if (r.success) HttpStatusCode.OK else HttpStatusCode.BadRequest, resp)
                }

                // Clear all injected file attachments
                post("/clear-attachments") {
                    // Trigger clear by injecting a sentinel (ViewModel checks for this)
                    // Actually, we just clear the injection request
                    TestAutomation.clearFileInjectionRequest()

                    call.respond(ActionResponse(
                        success = true,
                        action = "clear-attachments"
                    ))
                }

                // Get element info
                get("/element/{testTag}") {
                    val testTag = call.parameters["testTag"] ?: ""
                    val element = elements[testTag]

                    if (element == null) {
                        call.respond(HttpStatusCode.NotFound, mapOf("error" to "Element not found"))
                        return@get
                    }

                    call.respond(element)
                }

                // Screenshot - capture the CIRIS window as PNG (test mode only)
                get("/screenshot") {
                    if (!isTestModeEnabled()) {
                        call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Screenshots require CIRIS_TEST_MODE=true"))
                        return@get
                    }
                    val window = awtWindow
                    if (window == null) {
                        call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "Window not available"))
                        return@get
                    }

                    try {
                        // RAW: the pixels and their size, for the recorder (one frame of a clip). A window with no
                        // readable layer answers 503 here, and the recorder takes PNGs.
                        if (call.request.queryParameters["format"] == "raw") {
                            val raw = captureRawBgra(window)
                            if (raw == null) {
                                call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "no readable render layer for a raw frame"))
                                return@get
                            }
                            call.response.headers.append("X-Frame-Width", raw.second.toString())
                            call.response.headers.append("X-Frame-Height", raw.third.toString())
                            call.response.headers.append("X-Frame-Format", "bgra")
                            call.respondBytes(bytes = raw.first, contentType = ContentType.Application.OctetStream, status = HttpStatusCode.OK)
                            return@get
                        }

                        val (image, source) = captureWindow(window)

                        val format = call.request.queryParameters["format"] ?: "png"

                        // Check if caller wants base64 JSON response
                        if (call.request.queryParameters["base64"] == "true") {
                            val baos = ByteArrayOutputStream()
                            ImageIO.write(image, format, baos)
                            val encoded = java.util.Base64.getEncoder().encodeToString(baos.toByteArray())
                            call.respond(mapOf(
                                "success" to true,
                                "width" to image.width,
                                "height" to image.height,
                                "format" to format,
                                "source" to source,
                                "data" to encoded
                            ))
                        } else {
                            // Return raw PNG bytes
                            val baos = ByteArrayOutputStream()
                            ImageIO.write(image, format, baos)
                            call.respondBytes(
                                bytes = baos.toByteArray(),
                                contentType = ContentType.Image.PNG,
                                status = HttpStatusCode.OK
                            )
                        }
                    } catch (e: Exception) {
                        call.respond(
                            HttpStatusCode.InternalServerError,
                            mapOf("error" to "Screenshot failed: ${e.message}")
                        )
                    }
                }

                // Save screenshot to file path (test mode only)
                post("/screenshot") {
                    if (!isTestModeEnabled()) {
                        call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Screenshots require CIRIS_TEST_MODE=true"))
                        return@post
                    }
                    val window = awtWindow
                    if (window == null) {
                        call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "Window not available"))
                        return@post
                    }

                    try {
                        val request = call.receive<ScreenshotRequest>()
                        val (image, source) = captureWindow(window)
                        println("[TestAutomation] screenshot -> ${request.path} (source=$source)")

                        val file = java.io.File(request.path)
                        file.parentFile?.mkdirs()
                        ImageIO.write(image, request.format ?: "png", file)

                        call.respond(ActionResponse(
                            success = true,
                            action = "screenshot",
                            text = request.path
                        ))
                    } catch (e: Exception) {
                        call.respond(ActionResponse(
                            success = false,
                            action = "screenshot",
                            error = "Screenshot failed: ${e.message}"
                        ))
                    }
                }
            }
        }.also {
            it.start(wait = false)
            server = it
        }

        println("[TestAutomation] Server started on http://localhost:$port")
    }

    /**
     * Stop the automation server
     */
    fun stop() {
        server?.stop(1000, 2000)
        server = null
        println("[TestAutomation] Server stopped")
    }

    companion object {
        @Volatile
        private var instance: TestAutomationServer? = null

        /**
         * Get or create the singleton instance
         */
        fun getInstance(port: Int = 9091): TestAutomationServer {
            return instance ?: synchronized(this) {
                instance ?: TestAutomationServer(port).also { instance = it }
            }
        }

        /**
         * Check if test mode is enabled
         */
        fun isTestModeEnabled(): Boolean {
            return System.getenv("CIRIS_TEST_MODE")?.lowercase() in listOf("true", "1", "yes")
        }
    }
}

// Request/Response models
@Serializable
data class ElementInfo(
    val testTag: String,
    /**
     * Whether automation can DRIVE this element, not merely see it.
     *
     * A tag proves visibility. It does not prove drivability: `testable()`
     * registers no handler, so `/click` fell back to a blind mouse click at
     * fixed coordinates — luck about DPI and window size, which worked on two
     * platforms and missed on the third five times running (CIRISClient#28).
     *
     * Reported per element so a QA gate can assert the invariant instead of
     * discovering a gap through a flaky click.
     */
    val canClick: Boolean = false,
    /** Whether a field is listening for `/input`, rather than merely tagged. */
    val canInput: Boolean = false,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val text: String? = null,
    val centerX: Int,
    val centerY: Int,
    /** On screen, or composed-but-clipped-away. See the shared ElementInfo (CIRISClient#33). */
    val visible: Boolean = true
)

@Serializable
data class HealthResponse(
    val status: String,
    val testMode: Boolean
)

@Serializable
data class TreeResponse(
    val screen: String,
    val elements: List<ElementInfo>,
    val count: Int,
    val content: ContentFrame? = null,
)

/** The window's content area: its origin in `/tree`'s coordinates, its size in `/screenshot`'s pixels. */
@Serializable
data class ContentFrame(val x: Int, val y: Int, val width: Int, val height: Int)

@Serializable
data class UndrivableResponse(
    val screen: String,
    val undrivable: List<String>,
    val count: Int
)

@Serializable
data class ScreenResponse(
    val screen: String
)

@Serializable
data class ClickRequest(
    val testTag: String
)

@Serializable
data class InputRequest(
    val testTag: String,
    val text: String,
    val clearFirst: Boolean = true
)

@Serializable
data class NavigateRequest(
    val screen: String
)

@Serializable
data class WaitRequest(
    val testTag: String,
    val timeoutMs: Int? = 5000
)

@Serializable
data class InjectFileRequest(
    val filename: String,
    val mediaType: String,
    val dataBase64: String,
    val sizeBytes: Long,
    /** `chat` (the paperclip, the default) or `files` (arm the Files screen's add, CIRISClient#395). */
    val target: String = ai.ciris.mobile.shared.testing.InjectFileRequest.TARGET_CHAT,
)

@Serializable
data class ScreenshotRequest(
    val path: String,
    val format: String? = "png"
)

@Serializable
data class ActionResponse(
    val success: Boolean,
    val element: String? = null,
    val action: String? = null,
    val coordinates: String? = null,
    val text: String? = null,
    val screen: String? = null,
    val error: String? = null
)
