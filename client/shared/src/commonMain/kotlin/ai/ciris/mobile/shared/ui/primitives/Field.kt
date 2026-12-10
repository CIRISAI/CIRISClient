package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.theme.CirisShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/**
 * PRIMITIVE · Field (CSD/5 B13, prefix `input`, slot `error`) — one labelled
 * text input: its label, the input, an optional hint, and an error line under
 * it when there is something wrong.
 *
 * Built on [CirisTextField], so `/input` can type into it by construction. A
 * [password] field is masked with a Show/Hide control beside its label, and is
 * a secret to automation: typed into, never echoed back.
 *
 * Two kinds of message, one line: [error] is the caller's own check ("The two
 * passwords differ") and shows whenever it is set; the step's missing-answer
 * sentence shows once Next was pressed against this field (see [StepFlow]).
 *
 * Tags, from [tag] (`input_<surface>_<instance>`): the input `tag`, the line
 * `tag__error`, and the Show/Hide control `tag__reveal` (a proposed slot).
 */
@Composable
fun Field(
    tag: String,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    error: String? = null,
    placeholder: String? = null,
    password: Boolean = false,
    optional: Boolean = false,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val mark = rememberStepMark(tag)
    val message = error ?: mark
    var revealed by remember { mutableStateOf(false) }
    Column(modifier = modifier.fillMaxWidth().stepAnswer(tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = type.body.copy(fontWeight = FontWeight.SemiBold),
                color = t.ink,
                modifier = Modifier.weight(1f),
            )
            if (optional) {
                Text(localizedString("mobile.common_optional").uppercase(), style = type.label, color = t.mute)
            }
        }
        CirisTextField(
            tag = tag,
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            enabled = enabled,
            visualTransformation = if (password && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType),
            isError = message != null,
            sensitive = password,
            trailing = if (!password) null else {
                {
                    val word = localizedString(if (revealed) "mobile.settings_hide" else "mobile.settings_show")
                    Text(
                        word,
                        style = type.body.copy(fontWeight = FontWeight.Medium),
                        color = if (enabled) t.brand else t.mute,
                        modifier = Modifier
                            .clip(CirisShape.input)
                            .testableClickable("${tag}__reveal", word, enabled = enabled) { revealed = !revealed }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            },
        )
        if (message != null) {
            ErrorLine(message, tag = "${tag}__error")
        } else if (hint != null) {
            Text(hint, style = type.body, color = t.dim)
        }
    }
}
