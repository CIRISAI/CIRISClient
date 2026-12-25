package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.viewmodels.AccordRead
import androidx.compose.runtime.compositionLocalOf
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.AccordHolderDto
import ai.ciris.mobile.shared.platform.DirectoryPickerDialog
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.icons.CIRISMaterialIcons
import ai.ciris.mobile.shared.ui.icons.Visibility
import ai.ciris.mobile.shared.ui.icons.VisibilityOff
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.testableWithHandler

/**
 * The one form an accord holder signs with, defined ONCE: a drill and a halt both open
 * [HardwareScrubSheet].
 *
 * The no-crypto posture is a property of this form (stated once): the app holds
 * NO keys, the node re-opens the holder's YubiKey + USB-wrapped ML-DSA, and the
 * YubiKey touch is the human consent.
 */

/**
 * How the roster read went, for the holder picker: an empty list says "none" only
 * when the node answered; a failed or unserved read says so instead.
 */
val LocalAccordRosterRead = compositionLocalOf { AccordRead.ANSWERED }

/**
 * On a 0.6 node a halt or drill names the holder's label on the token (`A1`) beside the
 * `identity_ref` picked from the roster. Provided only there; null elsewhere.
 */
class AccordKeyLabelInput(val value: String, val onChange: (String) -> Unit)

val LocalAccordKeyLabel = compositionLocalOf<AccordKeyLabelInput?> { null }

/** What the holder picker says when it has nobody to offer: "none" only for a roster the node answered. */
private fun nobodyToPickKey(read: AccordRead): String = when (read) {
    AccordRead.ASKING -> "mobile.state_loading"
    AccordRead.FAILED, AccordRead.REFUSED -> "mobile.accord_section_error"
    AccordRead.NOT_ON_NODE -> "mobile.accord_section_not_on_node"
    AccordRead.NOT_JUDGED -> "mobile.accord_holders_not_judged"
    AccordRead.ANSWERED -> "mobile.accord_scrub_no_holders"
}

/** Asks for the roster again; called when the holder picker opens on a roster that was not answered. */
val LocalAccordRosterReread = compositionLocalOf<() -> Unit> { {} }

/** The holder picker, the USB folder and the PIN: what every signature of a holder needs. */
@Composable
private fun ColumnScope.HolderSignInputs(
    holders: List<AccordHolderDto>,
    holderKeyId: String,
    onHolder: (String) -> Unit,
    usbPath: String,
    onUsb: (String) -> Unit,
    pin: String,
    onPin: (String) -> Unit,
    tagPrefix: String,
    /** The tag of the picker's sentence when it has nobody to offer. */
    rosterNoteTag: String,
) {
    val rosterRead = LocalAccordRosterRead.current
    val rosterReread = LocalAccordRosterReread.current
    var holderMenu by remember { mutableStateOf(false) }
    var showPin by remember { mutableStateOf(false) }
    var usbPicker by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        val openHolders = {
            if (rosterRead != AccordRead.ANSWERED && rosterRead != AccordRead.NOT_ON_NODE) rosterReread()
            holderMenu = true
        }
        OutlinedButton(
            onClick = openHolders,
            modifier = Modifier.fillMaxWidth().testableWithHandler("dd_scrub_holder_$tagPrefix") { openHolders() },
        ) {
            Text(holderKeyId.ifBlank { localizedString("mobile.accord_scrub_holder_select") })
        }
        DropdownMenu(expanded = holderMenu, onDismissRequest = { holderMenu = false }) {
            if (holders.isEmpty()) {
                DropdownMenuItem(
                    text = {
                        val note = localizedString(nobodyToPickKey(rosterRead))
                        Text(note, modifier = Modifier.testable(rosterNoteTag, note))
                    },
                    onClick = { holderMenu = false },
                )
            }
            holders.forEach { h ->
                DropdownMenuItem(
                    text = { Text(h.keyId, fontFamily = FontFamily.Monospace) },
                    onClick = { onHolder(h.keyId); holderMenu = false },
                    modifier = Modifier.testableClickable("mi_scrub_holder_${tagPrefix}_${h.keyId}") {
                        onHolder(h.keyId); holderMenu = false
                    },
                )
            }
        }
    }
    LocalAccordKeyLabel.current?.let { label ->
        Spacer(Modifier.height(6.dp))
        rememberTextInputDriver("input_scrub_key_label_$tagPrefix", label.value, onValueChange = label.onChange)
        OutlinedTextField(
            value = label.value,
            onValueChange = label.onChange,
            singleLine = true,
            label = { Text(localizedString("mobile.accord_key_label_label")) },
            modifier = Modifier.fillMaxWidth().testable("input_scrub_key_label_$tagPrefix", label.value),
        )
    }
    Spacer(Modifier.height(6.dp))
    rememberTextInputDriver("input_scrub_usb_$tagPrefix", usbPath, onValueChange = onUsb)
    OutlinedTextField(
        value = usbPath,
        onValueChange = onUsb,
        singleLine = true,
        label = { Text(localizedString("mobile.accord_scrub_usb_label")) },
        trailingIcon = {
            TextButton(
                onClick = { usbPicker = true },
                modifier = Modifier.testableClickable("btn_scrub_browse_$tagPrefix") { usbPicker = true },
            ) { Text(localizedString("mobile.accord_scrub_browse")) }
        },
        modifier = Modifier.fillMaxWidth().testable("input_scrub_usb_$tagPrefix", usbPath),
    )
    DirectoryPickerDialog(
        show = usbPicker,
        purpose = ai.ciris.mobile.shared.platform.DirectoryPickerPurpose.UsbCustody,
        onDirectoryPicked = { onUsb(it); usbPicker = false },
        onDismiss = { usbPicker = false },
    )
    Spacer(Modifier.height(6.dp))
    // The PIN takes no `/input`, on purpose. A halt and a drill are signed from this form and cannot be taken back;
    // without the PIN the button stays grey, so a test run cannot raise a real one.
    OutlinedTextField(
        value = pin,
        onValueChange = onPin,
        singleLine = true,
        label = { Text(localizedString("mobile.accord_scrub_pin_label")) },
        visualTransformation =
            if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            val word = localizedString(if (showPin) "mobile.settings_hide" else "mobile.settings_show")
            IconButton(
                onClick = { showPin = !showPin },
                modifier = Modifier.testableClickable("btn_scrub_pin_toggle_$tagPrefix", word) {
                    showPin = !showPin
                },
            ) {
                Icon(
                    if (showPin) CIRISMaterialIcons.Filled.VisibilityOff
                    else CIRISMaterialIcons.Filled.Visibility,
                    contentDescription = word,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        modifier = Modifier.fillMaxWidth().testable("input_scrub_pin_$tagPrefix"),
    )
}

/**
 * The one hardware-scrub sheet (§3.2/§3.3): holder + USB + PIN, plus one optional
 * [extras] block over them (a 0.5 node's drill id). A drill and a halt differ in their
 * words, in that block and in which view-model method [onSubmit] calls.
 */
@Composable
fun HardwareScrubSheet(
    title: String,
    subtitle: String,
    holders: List<AccordHolderDto>,
    busy: Boolean,
    submitLabel: String,
    submitBusyLabel: String,
    tagPrefix: String,
    rosterNoteTag: String,
    extraReady: Boolean = true,
    extras: (@Composable ColumnScope.() -> Unit)? = null,
    onSubmit: (holderKeyId: String, usbPath: String, pin: String?, modulePath: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var holderKeyId by remember { mutableStateOf("") }
    var usbPath by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    // Advanced, blank by default — a macOS/Windows holder whose ykcs11 lives off the
    // node's OS default path can override it here without a rebuild. Blank → omitted →
    // the node resolves the OS-appropriate default.
    var modulePath by remember { mutableStateOf("") }
    val keyLabelOk = LocalAccordKeyLabel.current?.value?.isNotBlank() ?: true
    // One cause at a time, in the order a person can do something about it.
    val offReason = when {
        busy -> "mobile.change_being_sent"
        holders.isEmpty() -> nobodyToPickKey(LocalAccordRosterRead.current)
        holderKeyId.isBlank() || usbPath.isBlank() || pin.isBlank() -> "mobile.accord_sign_as_holder_needed"
        !keyLabelOk -> "mobile.accord_key_label_needed"
        !extraReady -> "mobile.accord_form_incomplete"
        else -> null
    }
    val ready = offReason == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
          Column {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .weight(1f, fill = false)
                    .testableVerticalScroll()
                    .testable("scrub_sheet_$tagPrefix"),
            ) {
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                extras?.let {
                    it()
                    Spacer(Modifier.height(10.dp))
                }
                HolderSignInputs(
                    holders = holders,
                    holderKeyId = holderKeyId,
                    onHolder = { holderKeyId = it },
                    usbPath = usbPath,
                    onUsb = { usbPath = it },
                    pin = pin,
                    onPin = { pin = it },
                    tagPrefix = tagPrefix,
                    rosterNoteTag = rosterNoteTag,
                )
                Spacer(Modifier.height(6.dp))
                rememberTextInputDriver("input_scrub_module_$tagPrefix", modulePath) { modulePath = it }
                OutlinedTextField(
                    value = modulePath,
                    onValueChange = { modulePath = it },
                    singleLine = true,
                    label = { Text(localizedString("mobile.accord_scrub_module_label")) },
                    placeholder = { Text(localizedString("mobile.accord_scrub_module_hint")) },
                    modifier = Modifier.fillMaxWidth().testable("input_scrub_module_$tagPrefix", modulePath),
                )
            }
            // Below the fields that scroll, so it stands over the button it is about however long the form is.
            offReason?.let { key ->
                val said = localizedString(key)
                Text(
                    said,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp).testable("btn_scrub_submit_${tagPrefix}__reason", said),
                )
            }
          }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(holderKeyId, usbPath, pin.ifBlank { null }, modulePath.ifBlank { null })
                },
                enabled = ready,
                modifier = Modifier.testableClickable("btn_scrub_submit_$tagPrefix", enabled = ready) {
                    onSubmit(holderKeyId, usbPath, pin.ifBlank { null }, modulePath.ifBlank { null })
                },
            ) {
                Text(if (busy) submitBusyLabel else submitLabel)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testableClickable("btn_scrub_cancel_$tagPrefix") { onDismiss() },
            ) { Text(localizedString("mobile.accord_scrub_cancel")) }
        },
    )
}
