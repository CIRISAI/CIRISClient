package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * "Leave the call in {room} and join this one?" (CSD-134 §2.3): asked when Call is pressed in
 * another room while this device is in a call. Nothing is left until the person answers.
 *
 * Its own file because the call card's model has one room and so never two calls to choose
 * between; the card describes it in prose ("What the model leaves out").
 */
@Composable
fun SecondCallConfirm(
    currentRoom: String,
    onLeaveAndJoin: () -> Unit,
    onStay: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onStay,
        modifier = Modifier.testable("sheet_call_second"),
        text = {
            Text(
                localizedString(
                    "mobile.call_second_confirm", "room",
                    currentRoom.ifBlank { localizedString("mobile.call_title") },
                ),
            )
        },
        confirmButton = {
            Button(
                onClick = onLeaveAndJoin,
                modifier = Modifier.testableWithHandler("btn_call_second_confirm") { onLeaveAndJoin() },
            ) { Text(localizedString("mobile.call_second_leave_and_join")) }
        },
        dismissButton = {
            TextButton(
                onClick = onStay,
                modifier = Modifier.testableWithHandler("btn_call_second_cancel") { onStay() },
            ) { Text(localizedString("mobile.call_second_stay")) }
        },
    )
}
