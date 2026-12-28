package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.rememberInputSinks
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation

/**
 * The password, masked, `/input`-drivable through a SENSITIVE sink: the
 * automation layer applies it and never stores or echoes it.
 */
@Composable
internal fun SessionPasswordField(tag: String, value: String, onValueChange: (String) -> Unit, enabled: Boolean) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    if (enabled) rememberInputSinks(tag, sensitive = true)
    val request by TestAutomation.textInputRequests.collectAsState()
    LaunchedEffect(request, enabled) {
        val r = request ?: return@LaunchedEffect
        if (enabled && r.testTag == tag) {
            onValueChange(if (r.clearFirst) r.text else value + r.text)
            TestAutomation.clearTextInputRequest()
        }
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        textStyle = type.body,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        placeholder = { Text(localizedString("mobile.login_password_label"), style = type.body, color = t.mute) },
        shape = CirisShape.input,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = t.ink,
            unfocusedTextColor = t.ink,
            disabledTextColor = t.mute,
            cursorColor = t.brand,
            focusedBorderColor = t.brand,
            unfocusedBorderColor = t.hairlineStrong,
            disabledBorderColor = t.hairline,
            focusedContainerColor = t.sunken,
            unfocusedContainerColor = t.sunken,
            disabledContainerColor = t.sunken,
            focusedPlaceholderColor = t.mute,
            unfocusedPlaceholderColor = t.mute,
        ),
        modifier = Modifier.fillMaxWidth().testable(tag),
    )
}
