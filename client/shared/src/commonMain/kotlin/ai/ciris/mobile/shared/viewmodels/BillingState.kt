package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ProductInfo
import ai.ciris.mobile.shared.PurchaseResultType
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CreditStatusData
import ai.ciris.mobile.shared.api.bundleHas
import ai.ciris.mobile.shared.auth.BillingCredentialRefreshOutcome
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.stateWord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The plan the AI assistant names where no credit provider is configured. Its counts (999) are made up. */
internal const val UNLIMITED_PLAN = "unlimited"

/** What the balance read came to on this visit (CSD-056 `credits`). */
sealed interface BillingAccount {
    data object Idle : BillingAccount
    data object Loading : BillingAccount

    /** The AI assistant's answer, as it sent it: nothing is added up. */
    data class Read(val credits: CreditStatusData) : BillingAccount {
        val unlimited: Boolean get() = credits.planName == UNLIMITED_PLAN
    }

    /** No balance, and why. [expired]: the AI assistant itself named the billing credential (`billing_auth_expired`). */
    data class NotRead(val failure: ReadFailure, val expired: Boolean = false) : BillingAccount
}

/** The word of the block's state tag. */
val BillingAccount.word: String
    get() = when (this) {
        BillingAccount.Idle -> "idle"
        BillingAccount.Loading -> "loading"
        is BillingAccount.Read -> "populated"
        is BillingAccount.NotRead -> failure.stateWord()
    }

/**
 * The billing routes' own name for an error: `detail.error` of `{"detail": {"error": "billing_auth_expired", …}}`
 * (CIRISAgent `routes/billing.py`), or null. It is no `reason_id`, so [ReadFailure.of] doesn't know it.
 */
internal fun billingErrorId(e: Throwable): String? {
    val body = (e as? AnsweredError)?.refusal?.body ?: return null
    val detail = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()?.get("detail") as? JsonObject
    return (detail?.get("error") as? JsonPrimitive)?.takeIf { it.isString }?.content
}

/** A 401 that names the billing credential: about credits, and not about the session. Any other 401 is the session's. */
internal fun isBillingCredentialRefusal(e: Throwable): Boolean =
    (e as? AnsweredError)?.status == 401 && billingErrorId(e) == "billing_auth_expired"

/**
 * Why a balance read gave no balance. Two of the AI assistant's answers mean something the status alone does not say:
 * the 401 about the billing credential, and a 503 that names the outage, which leaves the balance as it was.
 */
internal fun billingAccountOf(e: Throwable): BillingAccount.NotRead = when {
    isBillingCredentialRefusal(e) ->
        BillingAccount.NotRead(ReadFailure.Refused("mobile.billing_balance_needs_sign_in", e.message), expired = true)
    (e as? AnsweredError)?.status == 503 && billingErrorId(e) == "billing_unavailable" ->
        BillingAccount.NotRead(ReadFailure.Refused("mobile.billing_unavailable", e.message))
    else -> BillingAccount.NotRead(ReadFailure.of(e))
}

/** What the platform's store sells, as it says it (CSD-056 `store`). */
sealed interface StorePackages {
    data object Idle : StorePackages
    data object Loading : StorePackages

    /** The store's own list: names, descriptions and prices are its words. */
    data class Listed(val rows: List<ProductInfo>) : StorePackages

    /** The store did not answer. */
    data object NotRead : StorePackages

    /** A platform without a store (desktop, web): there is nothing to list. */
    data object NoStore : StorePackages
}

/** The word of the list's state tag; null where the list is not drawn. */
val StorePackages.word: String?
    get() = when (this) {
        StorePackages.Idle -> "idle"
        StorePackages.Loading -> "loading"
        is StorePackages.Listed -> if (rows.isEmpty()) "empty" else "populated"
        StorePackages.NotRead -> "error"
        StorePackages.NoStore -> null
    }

/** The line a purchase leaves on the page, or null where it leaves none: closed by the person. */
fun PurchaseResultType.lineKey(): String? = when (this) {
    // A redeem that had been done before names no number.
    is PurchaseResultType.Success -> if (creditsAdded > 0) "mobile.billing_purchase_credited_count" else "mobile.billing_purchase_credited"
    PurchaseResultType.Cancelled -> null
    PurchaseResultType.NotTaken -> "mobile.billing_purchase_not_taken"
    PurchaseResultType.SignInFirst -> "mobile.billing_purchase_sign_in_first"
    PurchaseResultType.StoreSilent -> "mobile.billing_purchase_store_silent"
    PurchaseResultType.Pending -> "mobile.billing_purchase_pending"
    is PurchaseResultType.NotCredited -> "mobile.billing_purchase_not_credited"
    PurchaseResultType.CreditUnknown -> "mobile.billing_purchase_credit_unknown"
}

/** The line a renewal of the billing credential leaves when it did not renew it; null when it did. */
fun BillingCredentialRefreshOutcome.lineKey(known: (String) -> Boolean = ::bundleHas): String? = when (this) {
    BillingCredentialRefreshOutcome.Refreshed -> null
    is BillingCredentialRefreshOutcome.Refused -> reasonId.takeIf(known) ?: "mobile.billing_refresh_not_done"
    BillingCredentialRefreshOutcome.Cancelled -> "mobile.billing_refresh_cancelled"
    BillingCredentialRefreshOutcome.NodeTooOld -> "mobile.billing_refresh_node_too_old"
    is BillingCredentialRefreshOutcome.WriteFailed -> "mobile.billing_refresh_not_saved"
    // The browser sign-in's own sentence for a timeout offers a local account, which renews no credits.
    is BillingCredentialRefreshOutcome.TimedOut, is BillingCredentialRefreshOutcome.Failed -> "mobile.billing_refresh_not_done"
}

/** Everything the Billing page draws (CSD-056). */
data class BillingState(
    val account: BillingAccount = BillingAccount.Idle,
    val packages: StorePackages = StorePackages.Idle,
    /** The SESSION is dead and only a sign-in renews it (CIRISClient#59). */
    val sessionExpired: Boolean = false,
    /** This device's token layer says that the billing credential has lapsed (CIRISClient#171, #172). */
    val credentialStale: Boolean = false,
    /** A renewal of the billing credential is out. */
    val renewing: Boolean = false,
    /** What the last renewal came to, as a bundle key; null when it renewed. */
    val renewLine: String? = null,
    /** A purchase is out: from the press until the store and the redeem have answered. */
    val buying: Boolean = false,
    /**
     * What the store or the redeem answered last, about the purchase just made or an earlier one that was redeemed again.
     * Kept until the next Buy or the next answer, over visits too, because it is about money ([BillingViewModel.enter]).
     */
    val purchase: PurchaseResultType? = null,
) {
    /** The credits banner: the token layer says so, or the balance read did. */
    val stale: Boolean get() = credentialStale || (account as? BillingAccount.NotRead)?.expired == true

    /** This device has no AI assistant, so there is no balance to ask for. */
    val noBilling: Boolean get() = (account as? BillingAccount.NotRead)?.failure is ReadFailure.NotOnThisNode

    /** Something can be bought: not where nothing is billed, and not on a platform without a store. */
    val shop: Boolean
        get() = !noBilling && (account as? BillingAccount.Read)?.unlimited != true && packages != StorePackages.NoStore

    /** A read is out: Refresh waits for it. */
    val reading: Boolean
        get() = account == BillingAccount.Idle || account == BillingAccount.Loading || (shop && packages == StorePackages.Loading)
}
