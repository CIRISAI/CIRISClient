package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.viewmodels.FedIdAdd
import ai.ciris.mobile.shared.viewmodels.NodeSwitcherViewModel
import androidx.compose.material3.AlertDialog
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier

/**
 * What adding a federation ID came to, once, for a person who is not on its page any more (CSD-086): the page leaves on a
 * clean end, and Back leaves it while the chain is out. Opened from sign-in or by the catch-up at start, nothing said it
 * afterwards. The app draws this over whatever screen is there.
 *
 * [onItsPage]: that page is drawn, and says it itself. [onManageNodes]: so does Manage Nodes, of a clean end only.
 */
@Composable
fun FedIdResultSheet(viewModel: NodeSwitcherViewModel, onItsPage: Boolean, onManageNodes: Boolean) {
    val add by viewModel.fedIdAdd.collectAsState()
    val ownerHasFedId by viewModel.ownerHasFedId.collectAsState()
    if (onItsPage) return
    val outcome = add
    if (outcome is FedIdAdd.Done && onManageNodes) {
        LaunchedEffect(outcome) { viewModel.fedIdAddSaid(outcome) }
        return
    }
    val said = fedIdAddText(outcome, ownerHasFedId) ?: return
    val close = {
        viewModel.fedIdAddSaid(outcome)
        // The line Manage Nodes would draw of it: said here, so not there again.
        if (outcome is FedIdAdd.Done) viewModel.clearNotice()
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(localizedString("mobile.add_fedid_title")) },
        text = { Text(said, modifier = Modifier.testable("txt_fedid_result", said)) },
        confirmButton = {
            TextButton(onClick = close, modifier = Modifier.testableClickable("btn_fedid_result_close") { close() }) {
                Text(localizedString("mobile.common_ok"))
            }
        },
        modifier = Modifier.testable("sheet_fedid_result"),
    )
}
