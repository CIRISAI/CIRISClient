package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField as MaterialOutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit

/** Where a text that has a direction of its own stands: on the page's side, except code in lines, whose indents count. */
private fun side(asked: TextAlign?, own: LayoutDirection, page: LayoutDirection, lines: Boolean): TextAlign? = when (asked) {
    null, TextAlign.Unspecified, TextAlign.Start -> if ((page == LayoutDirection.Rtl) && !(lines && own == LayoutDirection.Ltr)) TextAlign.Right else TextAlign.Left
    TextAlign.End -> if (page == LayoutDirection.Rtl) TextAlign.Left else TextAlign.Right
    else -> asked
}

private fun LayoutDirection.ofText() = if (this == LayoutDirection.Rtl) TextDirection.Rtl else TextDirection.Ltr

@Composable
private fun ownOf(text: CharSequence, style: TextStyle): LayoutDirection? {
    val page = LocalLayoutDirection.current
    return remember(text, page, style.textDirection) { if (style.textDirection == TextDirection.Unspecified) ownDirection(text, page) else null }
}

/**
 * **The text of every page.** On a page that reads from the right, a text of the page's language is right by itself. One
 * without a single letter of a right-to-left script is not: a key, an address, a line of a log, a code of two halves
 * ("482 915" would be read "915 482"), a message in English. Such a text keeps its own order and stands on the page's side
 * ([ownDirection]). The other way round, a message in Arabic reads from the right on an English page. Every other text is
 * handed to Material as it came. `client/tools/check_reading_direction.py` holds the pages to [Text] and [OutlinedTextField] here.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    val own = ownOf(text, style)
    MaterialText(
        text, modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration,
        if (own == null) textAlign else side(textAlign ?: style.textAlign, own, LocalLayoutDirection.current, '\n' in text),
        lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout,
        if (own == null) style else style.copy(textDirection = own.ofText()),
    )
}

/** The same for words with parts of their own look. */
@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, InlineTextContent> = mapOf(),
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    val own = ownOf(text, style)
    MaterialText(
        text, modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration,
        if (own == null) textAlign else side(textAlign ?: style.textAlign, own, LocalLayoutDirection.current, '\n' in text.text),
        lineHeight, overflow, softWrap, maxLines, minLines, inlineContent, onTextLayout,
        if (own == null) style else style.copy(textDirection = own.ofText()),
    )
}

/**
 * The look of what is typed. A password is always typed from the left, so that its direction says nothing of its
 * letters; so is an address, also while it is empty.
 *
 * [keyboard] has no default value: with one, Kotlin/Native 2.0.21 writes a call here that its own reader refuses ("Invalid record"),
 * and no iPhone framework links in debug.
 */
@Composable
internal fun typedStyle(value: String, style: TextStyle, keyboard: KeyboardType): TextStyle {
    if (style.textDirection != TextDirection.Unspecified) return style
    val page = LocalLayoutDirection.current
    val machine = keyboard in setOf(KeyboardType.Password, KeyboardType.NumberPassword, KeyboardType.Uri, KeyboardType.Email, KeyboardType.Phone, KeyboardType.Ascii)
    val own = if (machine) LayoutDirection.Ltr.takeIf { page != it } else ownDirection(value, page)
    return if (own == null) style else style.copy(textDirection = own.ofText(), textAlign = side(style.textAlign, own, page, '\n' in value) ?: style.textAlign)
}

/** Material's `OutlinedTextField`, reading the way of what is typed. */
@Composable
fun OutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
) {
    MaterialOutlinedTextField(
        value, onValueChange, modifier, enabled, readOnly, typedStyle(value, textStyle, keyboardOptions.keyboardType), label, placeholder,
        leadingIcon, trailingIcon, prefix, suffix, supportingText, isError, visualTransformation, keyboardOptions, keyboardActions,
        singleLine, maxLines, minLines, interactionSource, shape, colors,
    )
}

/** The same for a field that keeps where its cursor is. */
@Composable
fun OutlinedTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
) {
    MaterialOutlinedTextField(
        value, onValueChange, modifier, enabled, readOnly, typedStyle(value.text, textStyle, keyboardOptions.keyboardType), label, placeholder,
        leadingIcon, trailingIcon, prefix, suffix, supportingText, isError, visualTransformation, keyboardOptions, keyboardActions,
        singleLine, maxLines, minLines, interactionSource, shape, colors,
    )
}
