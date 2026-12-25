package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ProductInfo
import ai.ciris.mobile.shared.PurchaseLauncher
import ai.ciris.mobile.shared.PurchaseResultType
import ai.ciris.mobile.shared.api.CIRISApiClientProtocol
import ai.ciris.mobile.shared.auth.BillingCredentialRefreshOutcome
import ai.ciris.mobile.shared.auth.TokenManager
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * The money page (CSD-056): what the AI assistant says is left, what the platform's store sells, and what the last
 * purchase and the last renewal of the billing credential came to. Every line is somebody's answer: the balance is the
 * AI assistant's, a price is the store's, and a purchase says whose answer it was.
 *
 * The page's visit is [enter]. The view model lives as long as the app, so nothing the last visit read is drawn in the
 * next one; what a purchase came to is, because a payment that was taken and not credited stays so. Only that credits were
 * added goes with the visit, once the balance can't be the old one any more.
 */
class BillingViewModel(
    private val apiClient: CIRISApiClientProtocol,
    /** A provider token a purchase can be redeemed with, renewed silently where that works; null when a person has to. */
    private val validToken: suspend () -> String? = { TokenManager.shared?.ensureValidToken() },
    /** The billing credential was refused: renew it silently where that works. Never the session's door. */
    private val credentialRejected: () -> Unit = { TokenManager.shared?.onBillingCredentialRejected() },
) : ViewModel() {

    companion object {
        private const val TAG = "BillingViewModel"
        /** How long the platform's store may take to list its packages before the page says it did not answer. */
        const val STORE_ANSWER_MS = 30_000L
        /**
         * How long after a purchase a balance from before it can still come: the AI assistant answers from its copy for 15 s,
         * also after a redeem that added credits, and a read that was out when they were added may take 5 s.
         */
        const val KEPT_BALANCE_MS = 20_000L
    }

    private val _state = MutableStateFlow(BillingState())
    val state: StateFlow<BillingState> = _state.asStateFlow()

    /** The platform's store, as this visit was given it; null on a platform without one. */
    private var store: PurchaseLauncher? = null
    private var balanceJob: Job? = null
    /** After a purchase: waits until no balance from before it is kept, and asks once more. Neither Refresh nor a new visit ends it. */
    private var laterBalanceJob: Job? = null
    private var packagesJob: Job? = null

    /** The page opens: it has asked nothing yet, and asks. A purchase or a renewal that is still out goes on. */
    fun enter(store: PurchaseLauncher?) {
        this.store = store
        _state.update {
            it.copy(
                account = BillingAccount.Idle, packages = StorePackages.Idle, renewLine = null,
                purchase = it.purchase.takeUnless { last -> last is PurchaseResultType.Success && laterBalanceJob?.isActive != true },
            )
        }
        refresh()
    }

    /** Refresh: ask the balance and the store again. */
    fun refresh() {
        loadBalance()
        loadPackages()
    }

    /**
     * Ask the AI assistant for the balance. While it is out nothing of an earlier answer is drawn. When it says that the
     * billing credential has lapsed, that is renewed silently where that works, and the balance is asked once more.
     */
    fun loadBalance() {
        balanceJob?.cancel()
        _state.update { it.copy(account = BillingAccount.Loading) }
        balanceJob = viewModelScope.launch {
            var account = readBalance()
            if ((account as? BillingAccount.NotRead)?.expired == true) {
                PlatformLogger.w(TAG, "[loadBalance] the billing credential has lapsed: renewing it and asking once more")
                credentialRejected()
                delay(2000)
                account = readBalance()
            }
            PlatformLogger.i(TAG, "[loadBalance] ${account.word}")
            _state.update { it.copy(account = account) }
        }
    }

    private suspend fun readBalance(): BillingAccount =
        try {
            BillingAccount.Read(apiClient.getCredits())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[readBalance] ${errorForLog(e)}")
            billingAccountOf(e)
        }

    /** Ask the platform's store what it sells and for how much. */
    private fun loadPackages() {
        packagesJob?.cancel()
        val store = store
        if (store == null) {
            _state.update { it.copy(packages = StorePackages.NoStore) }
            return
        }
        _state.update { it.copy(packages = StorePackages.Loading) }
        packagesJob = viewModelScope.launch {
            val rows: List<ProductInfo>? = withTimeoutOrNull(STORE_ANSWER_MS) {
                suspendCancellableCoroutine { answer -> store.loadProducts { if (answer.isActive) answer.resume(it) } }
            }
            val packages = if (rows == null || (rows.isEmpty() && store.getErrorMessage() != null)) StorePackages.NotRead else StorePackages.Listed(rows)
            PlatformLogger.i(TAG, "[loadPackages] ${packages.word} rows=${rows?.size}")
            _state.update { it.copy(packages = packages) }
        }
    }

    /**
     * Buy: open the platform store's own sheet over the app. Nothing is charged before the person confirms there. The
     * redeem needs a valid provider token, so without one the store is not opened and the page says so. One purchase at a
     * time: Buy is off, and says why, until this one is answered.
     */
    fun buy(productId: String) {
        val store = store ?: return
        if (_state.value.buying) return
        _state.update { it.copy(buying = true, purchase = null) }
        viewModelScope.launch {
            var token = tokenOrNull()
            if (token == null) {
                // A credits state, never a session sign-in (CIRISClient#171, #386).
                credentialRejected()
                delay(2000)
                token = tokenOrNull()
            }
            if (token == null) {
                handlePurchaseResult(PurchaseResultType.SignInFirst)
                return@launch
            }
            PlatformLogger.i(TAG, "[buy] opening the store for $productId")
            try {
                store.launchPurchaseWithAuth(productId, token)
            } catch (e: Exception) {
                // The sheet never opened.
                PlatformLogger.e(TAG, "[buy] the store did not open: ${e::class.simpleName}")
                handlePurchaseResult(PurchaseResultType.NotTaken)
            }
        }
    }

    private suspend fun tokenOrNull(): String? =
        try {
            validToken()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    /**
     * What a purchase came to: the one just made, or an earlier one that was redeemed again. Only the balance shows
     * whether credits arrived, so it is asked again where they did or may have: at once, and once more when the AI assistant
     * no longer answers from a copy that is older than they are. The redeem's own balance is never drawn.
     */
    fun handlePurchaseResult(result: PurchaseResultType) {
        PlatformLogger.i(TAG, "[handlePurchaseResult] ${result::class.simpleName}")
        _state.update {
            it.copy(
                buying = false,
                // Closing the store's sheet says nothing about an earlier payment, whose redeem may have answered meanwhile.
                purchase = if (result == PurchaseResultType.Cancelled) it.purchase else result,
            )
        }
        when (result) {
            is PurchaseResultType.Success, PurchaseResultType.CreditUnknown,
            PurchaseResultType.StoreSilent, PurchaseResultType.Pending -> {
                loadBalance()
                laterBalanceJob?.cancel()
                laterBalanceJob = viewModelScope.launch {
                    delay(KEPT_BALANCE_MS)
                    loadBalance()
                }
            }
            // The credits' door, so that a fresh sign-in can redeem what was paid.
            is PurchaseResultType.NotCredited -> if (result.credentialLapsed) credentialRejected()
            PurchaseResultType.Cancelled, PurchaseResultType.NotTaken, PurchaseResultType.SignInFirst -> Unit
        }
    }

    /** The token layer's conclusion about the SESSION, which only a sign-in renews (CIRISClient#59). */
    fun onSessionExpired() = _state.update { it.copy(sessionExpired = true) }

    fun onSessionRestored() = _state.update { it.copy(sessionExpired = false) }

    /**
     * The token layer's conclusion about the BILLING credential: a credits state with its own door, never the session's
     * (CIRISClient#171). The person is still signed in to an AI assistant that answers them.
     */
    fun onBillingCredentialStale() = _state.update { it.copy(credentialStale = true) }

    fun onBillingCredentialRefreshed() = _state.update { it.copy(credentialStale = false, renewLine = null) }

    /** A renewal is out: the browser on a computer, the phone's own sign-in elsewhere. */
    fun onBillingRefreshStarted() = _state.update { it.copy(renewing = true, renewLine = null) }

    /** The renewal ended. A fresh credential reads the balance again; anything else says which way it did not renew. */
    fun onBillingRefreshFinished(outcome: BillingCredentialRefreshOutcome) {
        PlatformLogger.i(TAG, "[onBillingRefreshFinished] ${outcome::class.simpleName}")
        val renewed = outcome == BillingCredentialRefreshOutcome.Refreshed
        _state.update {
            it.copy(renewing = false, renewLine = outcome.lineKey(), credentialStale = it.credentialStale && !renewed)
        }
        if (renewed) loadBalance()
    }
}

/**
 * Whenever a valid provider token arrives, have [store] redeem again what it has taken and nobody credited (CSD-056): a
 * redeem that failed, an app that was closed between the payment and the redeem, a parent's late approval. [isValid] is
 * false for a session token, which redeems nothing.
 */
suspend fun redeemWhenSignedIn(tokens: Flow<String?>, isValid: (String?) -> Boolean, store: PurchaseLauncher) =
    tokens.distinctUntilChanged().collect { token -> if (token != null && isValid(token)) store.redeemUnfinished(token) }
