package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.auth.SignInLockState
import ai.ciris.mobile.shared.auth.SignInSheetOffer
import ai.ciris.mobile.shared.auth.SignInSheetReason
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.SignInMethod
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextField
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * THE SIGN-IN SHEET (CIRISClient#386, #388).
 *
 * When a phone's session ends and nothing can renew it without the person,
 * this sheet opens over the app instead of a bare Login screen. It says in
 * one sentence why, and offers the SAME way the person signed in at first run
 * ([SignInSheetOffer]): the Apple sheet, Google, or the password. The screens
 * behind it stay where they were.
 *
 * The same sheet confirms turning "Require sign-in every time" off, which
 * takes one sign-in ([SignInSheetReason.CONFIRM_TURN_OFF]).
 *
 * Every control is drivable: `btn_session_provider`, `input_session_username`,
 * `input_session_password` (sensitive: applied, never echoed),
 * `btn_session_sign_in`, `btn_session_open_login`, `btn_session_not_now`.
 */
/** The sheet's password field. A constant, so the field's own file declares its sink by name. */
internal const val PASSWORD_TAG = "input_session_password"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignInSheet(
    reason: SignInSheetReason,
    offer: SignInSheetOffer,
    busy: Boolean,
    status: String?,
    error: String?,
    onProvider: () -> Unit,
    onPassword: (username: String, password: String) -> Unit,
    onOpenLogin: () -> Unit,
    onDismiss: () -> Unit,
    username: String = "",
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    var user by remember(username) { mutableStateOf(username) }
    var password by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = t.raised,
        contentColor = t.ink,
        shape = CirisShape.sheet,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().testable("sheet_session_sign_in", reason.name)
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp).navigationBarsPadding(),
        ) {
            Text(localizedString(reason.titleKey), style = type.title, color = t.ink)
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                    .testableVerticalScroll(name = "sheet_session_sign_in"),
            ) {
                val body = localizedString(reason.bodyKey)
                Text(body, style = type.body, color = t.dim, modifier = Modifier.testable("txt_session_reason", body))
                Spacer(Modifier.height(16.dp))

                val provider = offer.provider
                if (provider == SignInMethod.APPLE && ai.ciris.mobile.shared.platform.hasNativeAppleSignInButton) {
                    // Apple's own control, as on Login: App Review rejected a
                    // generic button under Guideline 4 (3.0.2). The native view
                    // owns its touches, so the handler is testableWithHandler.
                    ai.ciris.mobile.shared.platform.NativeAppleSignInButton(
                        onClick = { if (!busy) onProvider() },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                            .clip(CirisShape.input)
                            .testableWithHandler("btn_session_provider", enabled = !busy) { if (!busy) onProvider() },
                    )
                } else if (provider != null) {
                    val label = localizedString(
                        if (provider == SignInMethod.APPLE) "mobile.login_signin_apple" else "mobile.login_signin_google",
                    )
                    CirisButton(label, tag = "btn_session_provider", onClick = onProvider, enabled = !busy, modifier = Modifier.fillMaxWidth())
                }
                if (offer.password) {
                    if (provider != null) Spacer(Modifier.height(16.dp))
                    CirisTextField(
                        tag = "input_session_username",
                        value = user,
                        onValueChange = { user = it },
                        placeholder = localizedString("mobile.login_username"),
                        enabled = !busy,
                    )
                    Spacer(Modifier.height(8.dp))
                    SessionPasswordField(
                        tag = PASSWORD_TAG,
                        value = password,
                        onValueChange = { password = it },
                        enabled = !busy,
                    )
                    Spacer(Modifier.height(10.dp))
                    CirisButton(
                        localizedString("mobile.session_sheet_sign_in"),
                        tag = "btn_session_sign_in",
                        onClick = { onPassword(user.trim(), password) },
                        enabled = !busy && user.isNotBlank() && password.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (offer.viaLogin) {
                    CirisButton(
                        localizedString("mobile.session_sheet_open_login"),
                        tag = "btn_session_open_login",
                        onClick = onOpenLogin,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (status != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(status, style = type.body, color = t.dim, modifier = Modifier.testable("txt_session_status", status))
                }
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error, style = type.body, color = t.danger, modifier = Modifier.testable("txt_session_error", error))
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                CirisTextButton(
                    localizedString("mobile.confirm_cancel"),
                    tag = "btn_session_not_now",
                    onClick = onDismiss,
                    enabled = !busy,
                )
            }
        }
    }
}

/**
 * "REQUIRE SIGN-IN EVERY TIME" (CIRISClient#387) — the Security row.
 *
 * Bound to [ai.ciris.mobile.shared.auth.SignInLock]: [state] is its state,
 * [onChange] asks it to turn on or off (off takes one sign-in, which the
 * caller opens). Where the setting is fixed it shows ON, cannot be changed,
 * and says why in one sentence. Tags: `opt_require_sign_in` (value `true`/`false`),
 * `txt_require_sign_in_desc`.
 */
@Composable
fun RequireSignInRow(state: SignInLockState, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val changeable = state.changeable && state.loaded
    CardShell(modifier = modifier, tag = "card_require_sign_in") {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(localizedString("mobile.signin_lock_title"), style = type.body, color = t.ink)
                Spacer(Modifier.height(4.dp))
                val desc = state.fixedReason?.let { localizedString(it.key) }
                    ?: localizedString(ai.ciris.mobile.shared.auth.signInLockDescKey(ai.ciris.mobile.shared.platform.getPlatform()))
                Text(desc, style = type.label, color = t.dim, modifier = Modifier.testable("txt_require_sign_in_desc", desc))
            }
            Spacer(Modifier.width(12.dp))
            // The switch draws; the modifier's one handler toggles. A Switch with
            // its own onCheckedChange under a clickable would answer one tap twice.
            Switch(
                checked = state.required,
                onCheckedChange = null,
                enabled = changeable,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = t.onAccent,
                    checkedTrackColor = t.brand,
                    checkedBorderColor = t.brand,
                    uncheckedThumbColor = t.mute,
                    uncheckedTrackColor = t.sunken,
                    uncheckedBorderColor = t.hairlineStrong,
                    disabledCheckedThumbColor = t.raised,
                    disabledCheckedTrackColor = t.mute,
                    disabledCheckedBorderColor = t.mute,
                    disabledUncheckedThumbColor = t.mute,
                    disabledUncheckedTrackColor = t.sunken,
                    disabledUncheckedBorderColor = t.hairline,
                ),
                modifier = Modifier.testableClickable("opt_require_sign_in", text = state.required.toString(), enabled = changeable) {
                    if (changeable) onChange(!state.required)
                },
            )
        }
    }
}
