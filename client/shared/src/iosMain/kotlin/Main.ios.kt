package ai.ciris.mobile.shared

import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSLog
import platform.UIKit.UIViewController

// StoreKit bridge imports
import ai.ciris.mobile.shared.platform.StoreKitCallback
import ai.ciris.mobile.shared.platform.StoreKitProduct
import ai.ciris.mobile.shared.platform.StoreKitPurchaseResult
import ai.ciris.mobile.shared.platform.StoreKitProductBridge
import ai.ciris.mobile.shared.platform.StoreKitPurchaseResultBridge
import ai.ciris.mobile.shared.platform.nsLogVerbatim

/**
 * iOS entry point for the CIRIS app.
 * Creates a UIViewController that hosts the Compose Multiplatform UI.
 *
 * This function is called from SwiftUI via UIViewControllerRepresentable.
 */
fun MainViewController(): UIViewController = ComposeUIViewController {
    ai.ciris.mobile.shared.platform.CrashRecorder.install()
    CIRISApp(
        accessToken = "",  // Empty initially, will be populated after login
        apiBaseUrl = "http://127.0.0.1:4243"  // Not read for routes: every route goes to the node (CIRISServer#1041)
    )
}

/**
 * iOS entry point with Apple Sign-In callback.
 * This version accepts a callback for Apple Sign-In integration.
 *
 * @param onAppleSignInRequested Callback triggered when user taps "Sign in with Apple"
 * @param onSilentSignInRequested Callback triggered for silent sign-in attempt
 */
fun MainViewControllerWithAuth(
    onAppleSignInRequested: (callback: (AppleSignInResultBridge) -> Unit) -> Unit,
    onSilentSignInRequested: (callback: (AppleSignInResultBridge) -> Unit) -> Unit
): UIViewController {
    ai.ciris.mobile.shared.platform.CrashRecorder.install()
    NSLog("[Main.ios][INFO] MainViewControllerWithAuth called, creating NativeSignInCallback")

    val callback = object : NativeSignInCallback {
        override fun onGoogleSignInRequested(
            forceAccountChooser: Boolean,
            onResult: (NativeSignInResult) -> Unit,
        ) {
            nsLogVerbatim("[Main.ios][INFO] onGoogleSignInRequested called (forceAccountChooser=$forceAccountChooser) - invoking Swift onAppleSignInRequested")
            // 2.9.2 — forceAccountChooser is honored by the Swift side
            // (ASAuthorizationAppleIDProvider does not cache the
            // selection across calls, so the platform behavior is
            // already correct; the flag is wired through for parity
            // with Android and any future Google-on-iOS path).
            onAppleSignInRequested { bridgeResult ->
                nsLogVerbatim("[Main.ios][INFO] Got bridgeResult from Swift: type=${bridgeResult.type}")
                onResult(bridgeResult.toNativeResult())
            }
        }

        override fun onSilentSignInRequested(onResult: (NativeSignInResult) -> Unit) {
            NSLog("[Main.ios][INFO] onSilentSignInRequested called - invoking Swift onSilentSignInRequested")
            onSilentSignInRequested { bridgeResult ->
                nsLogVerbatim("[Main.ios][INFO] Got silent bridgeResult from Swift: type=${bridgeResult.type}")
                onResult(bridgeResult.toNativeResult())
            }
        }
    }

    NSLog("[Main.ios][INFO] NativeSignInCallback created successfully")

    return ComposeUIViewController {
        NSLog("[Main.ios][INFO] ComposeUIViewController content lambda executing, passing callback to CIRISApp")
        CIRISApp(
            accessToken = "",
            apiBaseUrl = "http://127.0.0.1:4243",
            googleSignInCallback = callback
        )
    }
}

/** What the App Store and the redeem answered, as the Billing page takes it (CSD-056). */
private fun StoreKitPurchaseResultBridge.toPurchaseResultType(): PurchaseResultType = when (val result = toResult()) {
    is StoreKitPurchaseResult.Success -> PurchaseResultType.Success(result.creditsAdded, result.newBalance)
    StoreKitPurchaseResult.Cancelled -> PurchaseResultType.Cancelled
    StoreKitPurchaseResult.Pending -> PurchaseResultType.Pending
    StoreKitPurchaseResult.NotTaken -> PurchaseResultType.NotTaken
    StoreKitPurchaseResult.StoreSilent -> PurchaseResultType.StoreSilent
    // This redeem goes to the billing service itself with the Apple token alone, so its 401 is about that token.
    is StoreKitPurchaseResult.NotRedeemed -> notRedeemed(result.status, credentialLapsed = result.status == 401)
}

/**
 * iOS entry point with Apple Sign-In and StoreKit callbacks.
 * This is the full-featured entry point for production use.
 *
 * @param onAppleSignInRequested Callback triggered when user taps "Sign in with Apple"
 * @param onSilentSignInRequested Callback triggered for silent sign-in attempt
 * @param onLoadProducts Callback to load StoreKit products
 * @param onPurchase Callback to purchase a product
 * @param onRedeemUnfinished Callback to redeem again what the App Store has taken and nobody credited; it answers once per purchase
 * @param isStoreLoading Callback to check if store is loading
 * @param getStoreError Callback to get store error message
 */
fun MainViewControllerWithAuthAndStore(
    onAppleSignInRequested: (callback: (AppleSignInResultBridge) -> Unit) -> Unit,
    onSilentSignInRequested: (callback: (AppleSignInResultBridge) -> Unit) -> Unit,
    onLoadProducts: (callback: (List<StoreKitProductBridge>) -> Unit) -> Unit,
    onPurchase: (productId: String, appleIDToken: String, callback: (StoreKitPurchaseResultBridge) -> Unit) -> Unit,
    onRedeemUnfinished: (appleIDToken: String, callback: (StoreKitPurchaseResultBridge) -> Unit) -> Unit,
    isStoreLoading: () -> Boolean,
    getStoreError: () -> String?,
    onDeviceAttestationRequested: ((callback: (DeviceAttestationResultBridge) -> Unit) -> Unit)? = null
): UIViewController {
    ai.ciris.mobile.shared.platform.CrashRecorder.install()
    NSLog("[Main.ios][INFO] MainViewControllerWithAuthAndStore called")

    val signInCallback = object : NativeSignInCallback {
        override fun onGoogleSignInRequested(
            forceAccountChooser: Boolean,
            onResult: (NativeSignInResult) -> Unit,
        ) {
            nsLogVerbatim("[Main.ios][INFO] onGoogleSignInRequested called (forceAccountChooser=$forceAccountChooser) - invoking Swift onAppleSignInRequested")
            // 2.9.2 — forceAccountChooser is honored by the Swift side
            // (ASAuthorizationAppleIDProvider does not cache the
            // selection across calls, so the platform behavior is
            // already correct; the flag is wired through for parity
            // with Android and any future Google-on-iOS path).
            onAppleSignInRequested { bridgeResult ->
                nsLogVerbatim("[Main.ios][INFO] Got bridgeResult from Swift: type=${bridgeResult.type}")
                onResult(bridgeResult.toNativeResult())
            }
        }

        override fun onSilentSignInRequested(onResult: (NativeSignInResult) -> Unit) {
            NSLog("[Main.ios][INFO] onSilentSignInRequested called - invoking Swift onSilentSignInRequested")
            onSilentSignInRequested { bridgeResult ->
                nsLogVerbatim("[Main.ios][INFO] Got silent bridgeResult from Swift: type=${bridgeResult.type}")
                onResult(bridgeResult.toNativeResult())
            }
        }
    }

    // Create a PurchaseLauncher that wraps the StoreKit callbacks
    // Store the purchase result callback to be invoked when Swift returns results
    var purchaseResultCallback: PurchaseResultCallback? = null
    var currentAuthToken: String? = null

    val purchaseLauncher = object : PurchaseLauncher {
        override fun launchPurchase(productId: String) {
            nsLogVerbatim("[Main.ios][INFO] launchPurchase called for $productId (no auth token)")
            purchaseResultCallback?.onResult(PurchaseResultType.SignInFirst)
        }

        override fun launchPurchaseWithAuth(productId: String, authToken: String) {
            nsLogVerbatim("[Main.ios][INFO] launchPurchaseWithAuth called for $productId")
            currentAuthToken = authToken
            onPurchase(productId, authToken) { bridgeResult ->
                nsLogVerbatim("[Main.ios][INFO] Got purchase result from Swift: type=${bridgeResult.type}")
                purchaseResultCallback?.onResult(bridgeResult.toPurchaseResultType())
            }
        }

        override fun redeemUnfinished(authToken: String) {
            onRedeemUnfinished(authToken) { bridgeResult ->
                nsLogVerbatim("[Main.ios][INFO] An unfinished purchase was redeemed: type=${bridgeResult.type}")
                purchaseResultCallback?.onResult(bridgeResult.toPurchaseResultType())
            }
        }

        override fun loadProducts(onResult: (List<ProductInfo>) -> Unit) {
            NSLog("[Main.ios][INFO] loadProducts called")
            onLoadProducts { bridgeProducts ->
                nsLogVerbatim("[Main.ios][INFO] Got ${bridgeProducts.size} products from Swift")
                val products = bridgeProducts.map { bp ->
                    ProductInfo(
                        id = bp.id,
                        displayName = bp.displayName,
                        description = bp.description,
                        displayPrice = bp.displayPrice,
                        price = bp.price
                    )
                }
                onResult(products)
            }
        }

        override fun isLoading(): Boolean = isStoreLoading()
        override fun getErrorMessage(): String? = getStoreError()

        override fun setOnPurchaseResult(callback: PurchaseResultCallback) {
            purchaseResultCallback = callback
        }
    }

    // Create DeviceAttestationCallback if Swift provided one
    val attestationCallback = if (onDeviceAttestationRequested != null) {
        object : DeviceAttestationCallback {
            override fun onDeviceAttestationRequested(onResult: (DeviceAttestationResult) -> Unit) {
                NSLog("[Main.ios][INFO] Device attestation requested - invoking Swift App Attest")
                onDeviceAttestationRequested { bridgeResult ->
                    nsLogVerbatim("[Main.ios][INFO] Got App Attest result: type=${bridgeResult.type}")
                    onResult(bridgeResult.toResult())
                }
            }
        }
    } else null

    nsLogVerbatim("[Main.ios][INFO] Callbacks created successfully (attestation=${if (attestationCallback != null) "PRESENT" else "NULL"})")

    return ComposeUIViewController {
        NSLog("[Main.ios][INFO] ComposeUIViewController content lambda executing with auth, store, and attestation callbacks")
        CIRISApp(
            accessToken = "",
            apiBaseUrl = "http://127.0.0.1:4243",
            googleSignInCallback = signInCallback,
            purchaseLauncher = purchaseLauncher,
            deviceAttestationCallback = attestationCallback
        )
    }
}

class AppleSignInResultBridge private constructor(
    val type: String,  // "success", "error", "cancelled"
    val idToken: String? = null,
    val userId: String? = null,
    val email: String? = null,
    val displayName: String? = null,
    val errorMessage: String? = null
) {
    companion object {
        fun success(idToken: String, userId: String, email: String?, displayName: String?): AppleSignInResultBridge {
            return AppleSignInResultBridge(
                type = "success",
                idToken = idToken,
                userId = userId,
                email = email,
                displayName = displayName
            )
        }

        fun error(message: String): AppleSignInResultBridge {
            return AppleSignInResultBridge(type = "error", errorMessage = message)
        }

        fun cancelled(): AppleSignInResultBridge {
            return AppleSignInResultBridge(type = "cancelled")
        }
    }

    fun toNativeResult(): NativeSignInResult {
        return when (type) {
            "success" -> NativeSignInResult.Success(
                idToken = idToken ?: "",
                userId = userId ?: "",
                email = email,
                displayName = displayName,
                provider = "apple"
            )
            "cancelled" -> NativeSignInResult.Cancelled
            else -> NativeSignInResult.Error(errorMessage ?: "Unknown error")
        }
    }
}

/**
 * Bridge class for App Attest device attestation results from Swift.
 * Maps to KMP DeviceAttestationResult sealed class.
 */
class DeviceAttestationResultBridge private constructor(
    val type: String,  // "success", "error", "not_supported"
    val verified: Boolean = false,
    val verdict: String? = null,
    val meetsStrongIntegrity: Boolean = false,
    val meetsDeviceIntegrity: Boolean = false,
    val meetsBasicIntegrity: Boolean = false,
    val errorMessage: String? = null
) {
    companion object {
        fun success(
            verified: Boolean,
            verdict: String,
            meetsStrongIntegrity: Boolean = false,
            meetsDeviceIntegrity: Boolean = false,
            meetsBasicIntegrity: Boolean = false
        ): DeviceAttestationResultBridge {
            return DeviceAttestationResultBridge(
                type = "success",
                verified = verified,
                verdict = verdict,
                meetsStrongIntegrity = meetsStrongIntegrity,
                meetsDeviceIntegrity = meetsDeviceIntegrity,
                meetsBasicIntegrity = meetsBasicIntegrity
            )
        }

        fun error(message: String): DeviceAttestationResultBridge {
            return DeviceAttestationResultBridge(type = "error", errorMessage = message)
        }

        fun notSupported(): DeviceAttestationResultBridge {
            return DeviceAttestationResultBridge(type = "not_supported")
        }
    }

    fun toResult(): DeviceAttestationResult {
        return when (type) {
            "success" -> DeviceAttestationResult.Success(
                verified = verified,
                verdict = verdict ?: "UNKNOWN",
                meetsStrongIntegrity = meetsStrongIntegrity,
                meetsDeviceIntegrity = meetsDeviceIntegrity,
                meetsBasicIntegrity = meetsBasicIntegrity
            )
            "not_supported" -> DeviceAttestationResult.NotSupported
            else -> DeviceAttestationResult.Error(errorMessage ?: "Unknown error")
        }
    }
}
