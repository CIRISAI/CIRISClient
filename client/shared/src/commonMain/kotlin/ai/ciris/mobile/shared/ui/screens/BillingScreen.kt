package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ProductInfo
import ai.ciris.mobile.shared.PurchaseResultType
import ai.ciris.mobile.shared.api.CreditStatusData
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.getAppBuildNumber
import ai.ciris.mobile.shared.platform.getAppVersion
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.BillingCredentialBanner
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.components.SessionExpiredBanner
import ai.ciris.mobile.shared.ui.components.billingWaitingLine
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.OutcomeLine
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import ai.ciris.mobile.shared.viewmodels.BillingAccount
import ai.ciris.mobile.shared.viewmodels.BillingState
import ai.ciris.mobile.shared.viewmodels.StorePackages
import ai.ciris.mobile.shared.viewmodels.lineKey
import ai.ciris.mobile.shared.viewmodels.word
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Billing (CSD-056): what is left to spend on the AI assistant, and what the platform's store sells.
 *
 * Every line is an answer somebody gave. The balance is the paid credits as the AI assistant sent them, with the free uses on
 * lines of their own; the packages and their prices are the store's; what a purchase came to is a line that says whether the
 * person was charged and whether the credits were added. The next Buy takes it away, and a later answer takes its place, also
 * one about an earlier payment.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillingScreen(
    state: BillingState,
    onBuy: (productId: String) -> Unit,
    onRefresh: () -> Unit,
    onNavigateBack: () -> Unit,
    /** The SESSION's door: only a sign-in renews it (CIRISClient#59). */
    onSignInAgain: () -> Unit = {},
    /** The credits' door: renews the billing credential and leaves the session alone (CIRISClient#171, #172). */
    onRefreshBillingCredential: () -> Unit = {},
    /** The sign-in provider billing rides on, for the sentences that name it: Google, or Apple on iOS. */
    billingProvider: String = "Google",
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_billing")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_billing_back") { onNavigateBack() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.common_back")
                            )
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = {
                    // Nothing to ask again on a device without an AI assistant.
                    if (!state.noBilling) RefreshAction("btn_billing_refresh", reading = state.reading, onRefresh = onRefresh)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                )
            )
        },
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
                .testableVerticalScroll("billing_list"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // The two credentials are told apart: the session's door is the shell's sign-in, the credits' door renews the
            // token the AI assistant spends and nothing else (CIRISClient#171).
            if (state.sessionExpired) {
                SessionExpiredBanner(
                    onSignInAgain = onSignInAgain,
                    tag = "btn_billing_sign_in_again",
                    modifier = Modifier.testable("txt_billing_session_expired", localizedString("auth.session_expired")),
                )
            }
            if (state.stale) {
                val staleLine = localizedString("mobile.billing_credential_stale", "provider", billingProvider)
                val waiting = billingWaitingLine(billingProvider)
                BillingCredentialBanner(
                    onRefresh = onRefreshBillingCredential,
                    refreshing = state.renewing,
                    tag = "btn_billing_refresh_signin",
                    provider = billingProvider,
                    modifier = Modifier
                        .testable("txt_billing_stale_line", staleLine)
                        .then(if (state.renewing) Modifier.testable("txt_billing_waiting", waiting) else Modifier),
                )
            }
            state.renewLine?.let { OutcomeLine(localizedString(it), tag = "txt_billing_renew_outcome") }

            AccountBlock(state.account)

            state.purchase?.let { result ->
                val added = (result as? PurchaseResultType.Success)?.creditsAdded ?: 0
                result.lineKey()?.let {
                    OutcomeLine(
                        localizedString(it, mapOf("provider" to billingProvider, "count" to added.toString())),
                        tag = "txt_billing_purchase_outcome",
                        // Paid, and no credits for it.
                        urgent = result is PurchaseResultType.NotCredited || result == PurchaseResultType.CreditUnknown,
                    )
                }
            }

            if (state.shop) Packages(state.packages, buying = state.buying, onBuy = onBuy)

            Text(
                text = "CIRIS v${getAppVersion()} (${getAppBuildNumber()})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 8.dp)
                    .testable("txt_billing_version")
            )
        }
    }
}

/** The balance block: one state, and the balance only when the AI assistant sent one. */
@Composable
private fun AccountBlock(account: BillingAccount) {
    Column(modifier = Modifier.fillMaxWidth().testable("state_billing_account", account.word)) {
        when (account) {
            BillingAccount.Idle -> Unit
            BillingAccount.Loading -> StateBlock(ListState.Loading, tag = "state_billing_account__loading")
            is BillingAccount.NotRead -> ReadFailureBlock(
                failure = account.failure,
                tagPrefix = "state_billing_account_",
                refusedTag = "state_billing_account__refused",
                notOnThisNode = localizedString("mobile.billing_not_on_this_node"),
            )
            is BillingAccount.Read -> Balance(account.credits, unlimited = account.unlimited)
        }
    }
}

/**
 * The paid credits as sent, the free uses and the daily ones on their own lines, and the plan. Where nothing is billed the
 * counts are made up (999), so the plan stands alone.
 */
@Composable
private fun Balance(credits: CreditStatusData, unlimited: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val ink = MaterialTheme.colorScheme.onPrimaryContainer
            Text(localizedString("mobile.billing_balance"), style = MaterialTheme.typography.titleMedium, color = ink)
            if (unlimited) {
                val plan = localizedString("mobile.billing_plan_unlimited")
                Text(plan, style = MaterialTheme.typography.bodyLarge, color = ink, modifier = Modifier.testable("txt_billing_plan", plan))
            } else {
                val paid = localizedString("mobile.billing_credits", "count", credits.creditsRemaining.toString())
                Text(
                    text = paid,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = ink,
                    modifier = Modifier.testable("stat_billing_balance", paid),
                )
                val free = listOfNotNull(
                    localizedString("mobile.billing_free_uses", "count", credits.freeUsesRemaining.toString()),
                    credits.dailyFreeUsesRemaining?.let { localizedString("mobile.billing_daily_free_uses", "count", it.toString()) },
                )
                Column(
                    modifier = Modifier.testable("stat_billing_free_uses", free.joinToString("\n")),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    free.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = ink) }
                }
                credits.planName?.takeIf { it.isNotBlank() }?.let { name ->
                    val plan = localizedString("mobile.billing_plan", "plan", name)
                    Text(plan, style = MaterialTheme.typography.bodyMedium, color = ink, modifier = Modifier.testable("txt_billing_plan", plan))
                }
            }
        }
    }
}

/** What the store sells, in its own words and at its own prices. */
@Composable
private fun Packages(packages: StorePackages, buying: Boolean, onBuy: (productId: String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().testable("state_billing_packages", packages.word),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(localizedString("mobile.billing_packages"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OffReason("btn_billing_buy", off = buying, reason = localizedString("mobile.billing_purchase_running"))
        when (packages) {
            StorePackages.Idle, StorePackages.NoStore -> Unit
            StorePackages.Loading -> StateBlock(ListState.Loading, tag = "state_billing_packages__loading")
            StorePackages.NotRead -> StateBlock(
                ListState.Error(localizedString("mobile.state_read_failed"), localizedString("mobile.state_read_failed_body")),
                tag = "state_billing_packages__error",
            )
            is StorePackages.Listed ->
                if (packages.rows.isEmpty()) {
                    StateBlock(ListState.Empty(localizedString("mobile.billing_no_products")), tag = "state_billing_packages__empty")
                } else packages.rows.forEach { PackageRow(it, buying = buying, onBuy = { onBuy(it.id) }) }
        }
    }
}

/** One package. The row only shows; Buy is the one control that opens the store's sheet. */
@Composable
private fun PackageRow(product: ProductInfo, buying: Boolean, onBuy: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().testable("row_billing_package.${product.id}", "${product.displayName}\n${product.displayPrice}"),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(product.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (product.description.isNotBlank()) {
                    Text(
                        product.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    product.displayPrice,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Button(
                    onClick = onBuy,
                    enabled = !buying,
                    modifier = Modifier.testableWithHandler("btn_billing_buy.${product.id}", enabled = !buying) { onBuy() },
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(localizedString("mobile.billing_buy"))
                }
            }
        }
    }
}
