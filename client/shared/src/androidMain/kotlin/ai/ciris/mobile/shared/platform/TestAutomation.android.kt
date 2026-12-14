package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.testing.AndroidTestAutomationServer
import ai.ciris.mobile.shared.testing.TestAutomationState
import androidx.compose.foundation.clickable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.flow.StateFlow

/**
 * Android implementation of test automation.
 * Delegates to shared TestAutomationState when test mode is enabled.
 * In test mode (AndroidTestAutomationServer.isTestModeEnabled: on a debuggable
 * build only, the host's own force or a switch outside the app), tracks
 * element positions for the Ktor HTTP server.
 */
actual object TestAutomation {
    actual val textInputRequests: StateFlow<TextInputRequest?> = TestAutomationState.textInputRequests
    actual val fileInjectionRequests: StateFlow<PickedFile?> = TestAutomationState.fileInjectionRequests

    /**
     * The server's one answer, remembered once it is yes. `TestAutomationState.isEnabled`
     * is a public var, so it is asked through the same gate as `forceTestMode`: on a
     * build that is not debuggable a yes left there counts for nothing (CIRISClient#473).
     */
    actual fun isEnabled(): Boolean {
        val enabled = AndroidTestAutomationServer.isTestModeEnabled()
        if (enabled) TestAutomationState.isEnabled = true
        return enabled
    }

    actual fun registerElement(testTag: String, x: Int, y: Int, width: Int, height: Int, text: String?) {
        if (!isEnabled()) return
        TestAutomationState.registerElement(testTag, x, y, width, height, text)
    }

    actual fun unregisterElement(testTag: String) {
        TestAutomationState.unregisterElement(testTag)
    }

    actual fun setCurrentScreen(screen: String) {
        TestAutomationState.currentScreen = screen
    }

    actual fun clearElements() {
        TestAutomationState.clearElements()
    }

    actual fun registerClickHandler(testTag: String, handler: () -> Unit) {
        if (!isEnabled()) return
        TestAutomationState.registerClickHandler(testTag, handler)
    }

    actual fun unregisterClickHandler(testTag: String) {
        TestAutomationState.unregisterClickHandler(testTag)
    }

    actual fun triggerClick(testTag: String): Boolean {
        return TestAutomationState.triggerClick(testTag)
    }

    /**
     * Whether automation can DRIVE this tag, as opposed to merely see it.
     *
     * THE SAME MAP THE HANDLER WENT INTO. [registerClickHandler] delegates to
     * [TestAutomationState]; this answered `false` unconditionally, so every
     * `btn_` on every screen of this platform read as "tagged but not
     * drivable" (CIRISClient#30's exact symptom) the first time a harness
     * reached a screen here and asked — the client's five-platform gate,
     * run 35359571538, on a Login that desktop reported clean.
     */
    actual fun hasClickHandler(testTag: String): Boolean = TestAutomationState.hasClickHandler(testTag)

    private val inputSinks = mutableSetOf<String>()

    /** A field declares itself text-drivable when it starts listening. */
    actual fun registerInputSink(testTag: String) { inputSinks.add(testTag) }

    actual fun unregisterInputSink(testTag: String) {
        inputSinks.remove(testTag)
        inputValues.remove(testTag)
    }

    actual fun hasInputSink(testTag: String): Boolean = inputSinks.contains(testTag)

    /** tag -> what the field currently holds. See the expect for why. */
    private val inputValues = mutableMapOf<String, String>()

    actual fun setInputValue(testTag: String, value: String) { inputValues[testTag] = value }

    actual fun inputValue(testTag: String): String? = inputValues[testTag]

    actual fun requestTextInput(testTag: String, text: String, clearFirst: Boolean) {
        TestAutomationState.requestTextInput(testTag, text, clearFirst)
    }

    actual fun clearTextInputRequest() {
        TestAutomationState.clearTextInputRequest()
    }

    actual fun injectFile(name: String, mediaType: String, dataBase64: String, sizeBytes: Long) {
        TestAutomationState.injectFile(name, mediaType, dataBase64, sizeBytes)
    }

    actual fun clearFileInjectionRequest() {
        TestAutomationState.clearFileInjectionRequest()
    }
}
