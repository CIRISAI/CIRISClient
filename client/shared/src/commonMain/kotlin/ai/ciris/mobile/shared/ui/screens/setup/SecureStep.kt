package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.auth.SignInLock
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.ui.primitives.ChoiceYesNo
import ai.ciris.mobile.shared.ui.primitives.Disclosure
import ai.ciris.mobile.shared.ui.primitives.Field
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState

/**
 * Step 2, Secure: one switch, "Require sign-in every time". Under Advanced, the device's name and one box
 * for a hardware key or a stored identity; the hardware controls themselves are on Review, and only there.
 */
@Composable
internal fun SecureStep(s: SetupUiState, env: SetupEnv) {
    val vm = env.vm
    val c = s.changes
    SetupStep(
        s = s, env = env, tag = SetupTags.STEP_SECURE,
        eyebrow = localizedString("mobile.setup_secure_eyebrow"),
        title = localizedString("mobile.setup_secure_title"),
        lead = localizedString("mobile.setup_secure_lead"),
        missing = null,
    ) {
        ChoiceYesNo(
            tag = SetupTags.REQUIRE_SIGNIN,
            question = localizedString("mobile.signin_lock_title"),
            value = s.requireSignInEveryTime,
            onChange = { v -> vm.edit { it.copy(requireSignInEveryTime = v) } },
            detail = if (s.requireSignInChangeable) localizedString(ai.ciris.mobile.shared.auth.signInLockDescKey(ai.ciris.mobile.shared.platform.getPlatform())) else null,
            locked = if (s.requireSignInChangeable) null else localizedString(fixedReasonKey()),
        )
        val name = c.deviceName.trim()
        Disclosure(
            tag = SetupTags.SECURE_ADVANCED,
            summary = localizedString(
                if (c.useHardwareOrStoredIdentity) "mobile.setup_secure_summary_hardware" else "mobile.setup_secure_summary",
                mapOf("name" to name.ifEmpty { localizedString("mobile.setup_secure_unnamed") }),
            ),
        ) {
            Field(
                tag = SetupTags.DEVICE_NAME,
                label = localizedString("mobile.setup_secure_device_name"),
                value = c.deviceName,
                onValueChange = { v -> vm.edit { it.copy(deviceName = v) } },
                placeholder = localizedString("mobile.setup_device_name_hint"),
                hint = localizedString("mobile.setup_secure_device_name_hint"),
                optional = true,
            )
            ChoiceYesNo(
                tag = SetupTags.HARDWARE,
                question = localizedString("mobile.setup_secure_hardware"),
                value = c.useHardwareOrStoredIdentity,
                onChange = { v -> vm.edit { it.copy(useHardwareOrStoredIdentity = v) } },
                detail = localizedString("mobile.setup_secure_hardware_detail"),
            )
        }
    }
}

/** The sentence that says why sign-in is fixed on here: the device's own setting when it is loaded, else the platform's. */
@Composable
private fun fixedReasonKey(): String {
    val lock = SignInLock.shared?.state.readOr(null)
    lock?.fixedReason?.let { return it.key }
    return when (getPlatform()) {
        Platform.DESKTOP -> "mobile.signin_lock_fixed_shared_computer"
        Platform.WEB -> "mobile.signin_lock_fixed_web"
        else -> "mobile.signin_lock_fixed_remote"
    }
}
