package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.HOME_ADDRESS_EXAMPLE
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.CodeLeads
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Where a device's code leads, above the button that goes there; for an address the app doesn't connect to, why not. */
@Composable
fun CodeLeadsLine(leads: CodeLeads, tag: String) {
    val name = leads.name
    val says = when {
        leads.refused -> localizedString("mobile.address_not_encrypted", mapOf("address" to leads.address, "example" to HOME_ADDRESS_EXAMPLE))
        name != null -> localizedString("mobile.code_leads_to_named", mapOf("name" to name, "address" to leads.address))
        else -> localizedString("mobile.code_leads_to", "address", leads.address)
    }
    val t = CirisTheme.tokens
    Text(says, style = CirisTheme.type.body, color = if (leads.refused) t.danger else t.ink, modifier = Modifier.testable(tag, says))
}
