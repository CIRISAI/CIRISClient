package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.platform.NeverReadBack
import ai.ciris.mobile.shared.platform.SensitiveInputs
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.rememberInputSinks
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/**
 * TOKEN-STYLED CONTROLS. Not primitives — the atoms the primitives and the
 * screens compose from, so no screen ever styles a Material button or field
 * itself. Brand fill, no elevation, 5dp radius, hairline outlines.
 */

@Composable
fun CirisButton(
    label: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val t = CirisTheme.tokens
    val fill = if (danger) t.danger else t.brand
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CirisShape.input,
        elevation = null,
        colors = ButtonDefaults.buttonColors(
            containerColor = fill,
            contentColor = t.onAccent,
            disabledContainerColor = t.sunken,
            disabledContentColor = t.mute,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        modifier = modifier.testableWithHandler(tag, enabled = enabled) { if (enabled) onClick() },
    ) {
        Text(label, style = CirisTheme.type.body)
    }
}

@Composable
fun CirisTextButton(
    label: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    /**
     * A glyph before the label, for a header action that must read as an
     * action: a bare glyph in a top bar is furniture to most people (the
     * People header's add-contact glyph went unfound, CIRISClient#187).
     */
    glyph: GlyphName? = null,
) {
    val t = CirisTheme.tokens
    val tint = if (!enabled) t.mute else if (danger) t.danger else t.brand
    TextButton(
        onClick = onClick,
        enabled = enabled,
        shape = CirisShape.input,
        colors = ButtonDefaults.textButtonColors(
            contentColor = if (danger) t.danger else t.brand,
            disabledContentColor = t.mute,
        ),
        modifier = modifier.testableWithHandler(tag, enabled = enabled) { if (enabled) onClick() },
    ) {
        if (glyph != null) {
            Glyph(glyph, tint = tint, size = 18.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = CirisTheme.type.body)
    }
}

/**
 * What makes a text field `/input`-drivable, for a field that is not a
 * [CirisTextField] (it needs a label, a keyboard type, a weight in a Row):
 * declares the sink for [tag], applies the automation request addressed to it
 * through the SAME [onValueChange] a keystroke uses, and reports what the field
 * holds. Call it beside the field; tag the field `.testable(tag, value)`.
 *
 * A field carrying only the `testable` tag, with none of this, is visible to `/tree` and
 * types nothing — `/input` refuses it with 422 (CIRISClient#30), so a flow
 * cannot fill it at all. `check_ui_drivable.py` counts this call as the sink.
 *
 * A disabled field declares no sink, so `/input` refuses it the way a person's
 * keyboard is refused, instead of typing into a field the screen has locked.
 */
@Composable
fun rememberTextInputDriver(
    tag: String,
    value: String,
    enabled: Boolean = true,
    /** A secret: typed into, and never read back, a greyed field included ([SensitiveInputs]). */
    sensitive: Boolean = false,
    onValueChange: (String) -> Unit,
) {
    if (enabled) rememberInputSinks(tag, sensitive = sensitive) else if (sensitive) NeverReadBack(tag)
    val request by TestAutomation.textInputRequests.collectAsState()
    LaunchedEffect(request, enabled) {
        val r = request ?: return@LaunchedEffect
        if (enabled && r.testTag == tag) {
            onValueChange(if (r.clearFirst) r.text else value + r.text)
            TestAutomation.clearTextInputRequest()
        }
    }
    LaunchedEffect(value) { if (!sensitive && !SensitiveInputs.isSensitive(tag)) TestAutomation.setInputValue(tag, value) }
}

/**
 * A text field that is `/input`-drivable BY CONSTRUCTION: it declares its own
 * sink, consumes the automation request addressed to its tag, and reports what
 * it holds. A screen built on this cannot ship a field the gate cannot type
 * into (CIRISClient#28/#31).
 */
@Composable
fun CirisTextField(
    tag: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    mono: Boolean = false,
    /** Masking, for a password ([Field] passes it). */
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    /** Draws the outline in `danger`; the message itself is the caller's ([Field]'s `__error`). */
    isError: Boolean = false,
    /**
     * A secret (a password): `/input` still types into it, but its value is
     * never echoed to `/tree` or `/element` ([SensitiveInputs]).
     */
    sensitive: Boolean = false,
    /** Inside the field at its end: [Field]'s Show/Hide. */
    trailing: (@Composable () -> Unit)? = null,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    rememberTextInputDriver(tag, value, enabled, sensitive, onValueChange)
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = singleLine,
        textStyle = if (mono) type.signed else type.body,
        placeholder = placeholder?.let { { Text(it, style = type.body, color = t.mute) } },
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        isError = isError,
        trailingIcon = trailing,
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
            errorBorderColor = t.danger,
            errorContainerColor = t.sunken,
            errorTextColor = t.ink,
            errorCursorColor = t.danger,
            errorPlaceholderColor = t.mute,
        ),
        // Position-tracked with the field's current text, so `/element` reads it back.
        // A secret is tracked without it.
        modifier = modifier.fillMaxWidth().testable(tag, if (sensitive) null else value),
    )
}

/** A hairline the primitives share; one place, one width, one token. */
@Composable
fun hairlineStroke(strong: Boolean = false): BorderStroke =
    BorderStroke(CirisShape.hairlineWidth, if (strong) CirisTheme.tokens.hairlineStrong else CirisTheme.tokens.hairline)
