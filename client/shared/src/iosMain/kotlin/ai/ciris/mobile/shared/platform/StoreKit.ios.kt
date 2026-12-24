package ai.ciris.mobile.shared.platform

import platform.Foundation.NSLog

/**
 * iOS StoreKit product information
 */
data class StoreKitProduct(
    val id: String,
    val displayName: String,
    val description: String,
    val displayPrice: String,
    val price: Double
)

/**
 * Result of a StoreKit purchase
 */
sealed class StoreKitPurchaseResult {
    data class Success(val creditsAdded: Int, val newBalance: Int) : StoreKitPurchaseResult()
    object Cancelled : StoreKitPurchaseResult()
    object Pending : StoreKitPurchaseResult()
    /** The App Store said no, or its sheet never opened: nothing was charged. */
    object NotTaken : StoreKitPurchaseResult()
    /** The App Store gave no answer. */
    object StoreSilent : StoreKitPurchaseResult()
    /** Paid, and the credits were not added. [status] is the redeem's HTTP status, 0 for no answer. */
    data class NotRedeemed(val status: Int) : StoreKitPurchaseResult()
}

/**
 * Callback interface for StoreKit operations.
 * Implemented in Swift and passed to Kotlin.
 */
interface StoreKitCallback {
    /**
     * Load available products
     */
    fun loadProducts(onResult: (List<StoreKitProduct>) -> Unit)

    /**
     * Purchase a product
     * @param productId The product ID to purchase
     * @param appleIDToken The Apple ID token for authentication with billing backend
     * @param onResult Callback with purchase result
     */
    fun purchase(productId: String, appleIDToken: String, onResult: (StoreKitPurchaseResult) -> Unit)

    /**
     * Check if products are loading
     */
    fun isLoading(): Boolean

    /**
     * Get current error message if any
     */
    fun getErrorMessage(): String?
}

/**
 * Bridge class for StoreKit results from Swift.
 * This class is visible to Swift and provides a simple interface for passing results.
 */
class StoreKitProductBridge private constructor(
    val id: String,
    val displayName: String,
    val description: String,
    val displayPrice: String,
    val price: Double
) {
    companion object {
        fun create(
            id: String,
            displayName: String,
            description: String,
            displayPrice: String,
            price: Double
        ): StoreKitProductBridge {
            return StoreKitProductBridge(id, displayName, description, displayPrice, price)
        }
    }

    fun toProduct(): StoreKitProduct {
        return StoreKitProduct(
            id = id,
            displayName = displayName,
            description = description,
            displayPrice = displayPrice,
            price = price
        )
    }
}

/**
 * Bridge class for StoreKit purchase results from Swift.
 */
class StoreKitPurchaseResultBridge private constructor(
    val type: String,  // "success", "cancelled", "pending", "not_taken", "store_silent", "not_redeemed"
    val creditsAdded: Int = 0,
    val newBalance: Int = 0,
    val status: Int = 0
) {
    companion object {
        fun success(creditsAdded: Int, newBalance: Int): StoreKitPurchaseResultBridge {
            return StoreKitPurchaseResultBridge(
                type = "success",
                creditsAdded = creditsAdded,
                newBalance = newBalance
            )
        }

        fun cancelled(): StoreKitPurchaseResultBridge {
            return StoreKitPurchaseResultBridge(type = "cancelled")
        }

        fun pending(): StoreKitPurchaseResultBridge {
            return StoreKitPurchaseResultBridge(type = "pending")
        }

        fun notTaken(): StoreKitPurchaseResultBridge {
            return StoreKitPurchaseResultBridge(type = "not_taken")
        }

        fun storeSilent(): StoreKitPurchaseResultBridge {
            return StoreKitPurchaseResultBridge(type = "store_silent")
        }

        fun notRedeemed(status: Int): StoreKitPurchaseResultBridge {
            return StoreKitPurchaseResultBridge(type = "not_redeemed", status = status)
        }
    }

    fun toResult(): StoreKitPurchaseResult {
        return when (type) {
            "success" -> StoreKitPurchaseResult.Success(creditsAdded, newBalance)
            "cancelled" -> StoreKitPurchaseResult.Cancelled
            "pending" -> StoreKitPurchaseResult.Pending
            "not_taken" -> StoreKitPurchaseResult.NotTaken
            "not_redeemed" -> StoreKitPurchaseResult.NotRedeemed(status)
            else -> StoreKitPurchaseResult.StoreSilent
        }
    }
}
