package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.rememberInputSinks
import ai.ciris.mobile.shared.platform.getOAuthProviderName
import ai.ciris.mobile.shared.platform.isDesktop
import ai.ciris.mobile.shared.platform.isIOS
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.components.CIRISSignet
import ai.ciris.mobile.shared.ui.components.LanguageSelector
import ai.ciris.mobile.shared.viewmodels.ConnectionStatus
import ai.ciris.mobile.shared.ui.components.DebugLogsBlock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.testableVerticalScroll

/**
 * Login Screen - Cross-platform login for Android, iOS, and Desktop
 *
 * Shows different options based on platform:
 * - Mobile: OAuth buttons (Google/Apple) + Local Login button
 * - Desktop (first run): Shows setup wizard directly
 * - Desktop (existing user): Shows username/password form
 *
 * Uses dark branded background (#667eea) matching Android exactly.
 */

// Colors from android/app/src/main/res/values/colors.xml
private object LoginColors {
    val Background = Color(0xFF667eea)  // ciris_background
    val Primary = Color(0xFF667eea)     // ciris_primary
    val Accent = Color(0xFF00d4aa)      // ciris_accent
    val White = Color.White
    val Error = SemanticColors.Default.error  // Use semantic error color
}

@Composable
fun LoginScreen(
    onGoogleSignIn: () -> Unit,
    onLocalLogin: () -> Unit,
    onLocalLoginSubmit: (username: String, password: String) -> Unit = { _, _ -> },
    onPrivacyPolicy: () -> Unit = {
        PlatformLogger.i("LoginScreen", "[onPrivacyPolicy] Privacy policy link clicked - opening https://ciris.ai/privacy")
    },
    onServerSettings: () -> Unit = {},
    onChooseDifferentAccount: () -> Unit = {},
    onResetSetup: () -> Unit = {},
    connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    isLoading: Boolean = false,
    statusMessage: String? = null,
    errorMessage: String? = null,
    // 2.9.2 personal-install owner hint (see GET /v1/auth/owner-hint).
    // null on multi-tenant servers or pre-setup devices — caller treats
    // null as "render no hint" and the screen omits the row.
    ownerHint: ai.ciris.mobile.shared.models.OwnerHint? = null,
    // 2.9.2 personal-install observer-blocked recovery flag. When the
    // last sign-in attempt failed with the 403
    // auth_personal_install_observer_blocked code, CIRISApp sets this
    // and we render the structured recovery dialog instead of the
    // small red error line.
    observerBlocked: Boolean = false,
    showLocalLoginForm: Boolean = false,
    isFirstRun: Boolean = true,
    // Whether this deployment actually has Google OAuth credentials wired
    // (node's /v1/auth/oauth/providers lists "google"; the PKCE secret is baked
    // by CI). When false the Google button renders GREYED/disabled instead of
    // offering a sign-in that can only fail with redirect_uri_mismatch. Defaults
    // true so callers that don't (yet) probe providers keep the button live.
    googleOAuthAvailable: Boolean = true,
    // NODE VENDOR DRIFT #25 (restored after the 2.9.28 re-vendor dropped it):
    // true when setup JUST completed and the node restarted — the banner below
    // explaining why a SUCCESSFUL setup lands back on this screen
    // (CIRISServer#393). Defaulted so a caller that does not track it still
    // compiles and simply renders no banner.
    justCompletedSetup: Boolean = false,
    // CIRISClient#408: the sentence for a setup that ended WITHOUT an owner
    // session on this device (adding it to an existing CIRIS ID: there were no
    // credentials to sign back in "with the same" ones). Replaces the banner
    // above's text when set; a bundle key, never a sentence.
    setupNoticeKey: String? = null,
    // Federation-ID-first startup (CIRISAgent#887). The owner's federation
    // identity lives in the LOCAL node's keyring, not the app. CIRISApp probes
    // the node's self-key-record once and passes the result here: absent ->
    // "Create a new federation ID", which runs the FEDERATION_IDENTITY_SETUP
    // wizard. Present -> nothing; the fedID is reached through the account
    // session, so there is no sign-in counterpart to offer (CIRISClient#23).
    // The classic OAuth/local options remain below, unchanged.
    // The OWNER's fed-ID (owned-nodes `owner`), never the node's own signer.
    federationIdentityKeyId: String? = null,
    // The probe REACHED the node and got an answer. False also covers "could not
    // ask" — a cold launch can compose before the node is up, and a question that
    // was never answered must not render as "you have no identity" and invite the
    // owner to create a second one.
    federationProbed: Boolean = false,
    onCreateFederationIdentity: () -> Unit = {},
    // What an account this node has never seen would get if it signed in now,
    // from GET /v1/auth/signin-state (CSD-081). Null = the node did not say.
    newIdentityOutcome: ai.ciris.mobile.shared.models.NewIdentityOutcome? = null,
    // Asked when the confirm of Erase everything opens (CSD-081): this device's own node, no session.
    readHalted: suspend () -> Boolean = { false },
    modifier: Modifier = Modifier
) {
    var marketingOptIn by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showLoginForm by remember { mutableStateOf(showLocalLoginForm) }
    // The confirm before Erase everything (CSD-039 section 1.1, CIRISClient#643), for the footer link and for the
    // recovery card alike: it takes the device's key too, so no press starts it at once.
    var showResetConfirm by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    // Desktop USED to mean "local login only", because there was no native
    // Google SDK and nothing could complete a browser sign-in. ciris-server
    // 0.5.165 changed that: the node serves the browser flow and the app polls
    // /v1/auth/oauth/handoff for the session (CIRISAgent#1028). The handler
    // behind `onGoogleSignIn` already implements it — see CIRISApp's desktop
    // branch — so this flag no longer decides whether OAuth is POSSIBLE, only
    // whether the local form starts expanded.
    val isDesktopMode = isDesktop()

    // Localized strings
    val loginTitle = localizedString("mobile.login_title")
    val loginTagline = localizedString("mobile.login_tagline")
    val providerName = getOAuthProviderName()
    val signinProvider = localizedString("mobile.login_signin_provider", "provider", providerName)
    val localLoginText = localizedString("mobile.login_local")
    val hostedInfo = localizedString("mobile.login_ciris_hosted_info", "provider", providerName)
    val marketingText = localizedString("mobile.login_marketing_optin")
    val privacyText = localizedString("mobile.login_privacy")
    val footerText = localizedString("mobile.login_footer")

    Surface(
        modifier = modifier.fillMaxSize(),
        color = LoginColors.Background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .testableVerticalScroll()
                    .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
            ) {
                // Language selector - first element, inside Column to avoid overlap
                LanguageSelector(
                    modifier = Modifier.testable("login_language_selector"),
                    compact = false,
                    centered = true
                )

                // CIRIS Signet — slow rotation + gentle pulse for ambient motion
                val infiniteTransition = rememberInfiniteTransition(label = "signet")
                val rotation by infiniteTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 8000, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "signet_rotation"
                )
                val scale by infiniteTransition.animateFloat(
                    initialValue = 0.96f,
                    targetValue = 1.04f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 3000, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "signet_pulse"
                )
                CIRISSignet(
                    tintColor = LoginColors.White,
                    modifier = Modifier
                        .size(56.dp)
                        .graphicsLayer {
                            rotationZ = rotation
                            scaleX = scale
                            scaleY = scale
                        }
                )

                // App name
                Text(
                    text = loginTitle,
                    color = LoginColors.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold
                )

                // Tagline — show first-run welcome or returning user tagline
                Text(
                    text = if (isFirstRun) localizedString("mobile.login_first_run_welcome") else loginTagline,
                    color = LoginColors.White.copy(alpha = 0.8f),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(280.dp)
                )

                // NODE VENDOR DRIFT #25 (restored after the 2.9.28 re-vendor
                // dropped it): JUST FINISHED SETUP? SAY SO (CIRISServer#393).
                //
                // Completing setup restarts the node, and a restart invalidates
                // the session by design — the secret that signs it is per-process.
                // So landing back on this screen is CORRECT, but it looks exactly
                // like a failure: the user has just spent several minutes proving
                // who they are and is being asked again, with no explanation.
                //
                // A banner is the whole difference between "it worked, sign back
                // in" and "something broke". Same credentials, not new ones —
                // people reach for the wrong door when a screen is silent about
                // which one they used.
                if (justCompletedSetup || setupNoticeKey != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val bannerText = localizedString(setupNoticeKey ?: "mobile.login_setup_complete_relogin")
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = LoginColors.White.copy(alpha = 0.12f),
                        modifier = Modifier.width(300.dp).testable("banner_setup_complete_relogin", bannerText),
                    ) {
                        Text(
                            text = bannerText,
                            color = LoginColors.White,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // NOTE: there is deliberately NO federation-identity sign-in option
                // on the login screen. The fedID is NOT a login method — it is the
                // founder's identity, MINTED in the first-run wizard (account + fedID
                // bound together) and accessed ONLY via the associated user-account
                // session (log in below → that session unlocks the fedID). A
                // credential-less "sign in as <fedID>" door was a security hole.
                // First-run users are auto-routed to the setup wizard upstream.

                // Above the classic OAuth/local options, so the founder's
                // long-lived identity is the primary way in. Only once the probe
                // has landed, and never while a login is in flight, so it does
                // not compete with the progress indicator.
                if (!isLoading && federationProbed) {
                    Spacer(modifier = Modifier.height(16.dp))
                    FederationIdentitySection(
                        keyId = federationIdentityKeyId,
                        onCreate = onCreateFederationIdentity,
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }

                if (isLoading) {
                    // Progress indicator
                    CircularProgressIndicator(
                        color = LoginColors.White,
                        modifier = Modifier.size(48.dp)
                    )

                    if (statusMessage != null) {
                        Text(
                            text = statusMessage,
                            color = LoginColors.White.copy(alpha = 0.9f),
                            fontSize = 14.sp,
                            // The name and password are sent from the form, a provider's sign-in from the buttons.
                            modifier = Modifier.padding(top = 16.dp)
                                .testable(if (showLoginForm) "txt_login_signing_in" else "txt_login_waiting", statusMessage)
                        )
                    }
                } else if (showLoginForm) {
                    // Local Login form - show username/password fields.
                    // `isDesktopMode` deliberately NOT part of this condition: it
                    // short-circuited desktop straight here, making the OAuth branch
                    // below unreachable, so the Google button never rendered on
                    // desktop even though its handler was fully implemented.
                    LocalLoginForm(
                        username = username,
                        onUsernameChange = { username = it },
                        password = password,
                        onPasswordChange = { password = it },
                        onSubmit = {
                            if (username.isNotBlank() && password.isNotBlank()) {
                                onLocalLoginSubmit(username, password)
                            }
                        },
                        // Back is available everywhere now. It was null on desktop
                        // because the form was the only screen there and there was
                        // nothing to go back TO; with OAuth buttons present there is.
                        onBack = { showLoginForm = false },
                        errorMessage = errorMessage,
                        focusManager = focusManager
                    )
                } else {
                    // Mobile mode - show OAuth buttons

                    // 2.9.2/2.9.3 — Personal-install observer-blocked recovery
                    // card. Surfaces when the *last* sign-in attempt failed
                    // with 403 auth_personal_install_observer_blocked. The
                    // card renders even when ownerHint is null: bugged
                    // installs (CIRISAgent#794 — config-complete with no
                    // SYSTEM_ADMIN) return owner_hint=null AND 403 on every
                    // sign-in, and the pre-2.9.3 gate of `&& ownerHint != null`
                    // meant the user saw nothing happen. Card body falls back
                    // to login_wrong_account_body_generic when there's no
                    // hint to display.
                    // THE BACKEND SPEAKS FOR ITSELF, ABOVE THE LOGIN ERRORS.
                    //
                    // This spot showed "Cannot connect to server. Please check
                    // your connection." for every failure, including a local
                    // backend the app had stopped itself. A user read it as a
                    // login problem — which is the natural reading, because an
                    // unreachable backend surfaces HERE — restarted their phone
                    // and asked why their Google account no longer worked.
                    //
                    // The banner renders BackendSupervisor's state, where every
                    // case is required by the compiler to carry a true message
                    // and a working action. It shows nothing when the backend is
                    // healthy, and nothing at all when no supervisor is
                    // installed: an un-instrumented build must not invent a
                    // status (CIRISClient#28-adjacent, and the Esu thread).
                    ai.ciris.mobile.shared.ui.components.BackendBannerCentered()

                    if (observerBlocked) {
                        ObserverBlockedRecoveryCard(
                            ownerHint = ownerHint,
                            onChooseDifferentAccount = onChooseDifferentAccount,
                            onEraseEverything = { showResetConfirm = true },
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    } else if (errorMessage != null) {
                        // Error message for OAuth failures (Google/Apple sign-in errors)
                        val displayError = when {
                            errorMessage.contains("12500", ignoreCase = true) ->
                                localizedString("mobile.login_error_google_config")
                            errorMessage.contains("10:", ignoreCase = true) ->
                                localizedString("mobile.login_error_google_config")
                            errorMessage.contains("7:", ignoreCase = true) ->
                                localizedString("mobile.login_error_connection")
                            errorMessage.contains("timeout", ignoreCase = true) ||
                            errorMessage.contains("connect", ignoreCase = true) ->
                                localizedString("mobile.login_error_connection")
                            errorMessage.contains("cancel", ignoreCase = true) ->
                                localizedString("mobile.login_error_cancelled")
                            else -> errorMessage.take(100)
                        }
                        Text(
                            text = displayError,
                            color = LoginColors.Error,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .width(280.dp)
                                .padding(bottom = 16.dp)
                                .testable("txt_oauth_error")
                        )
                    } else if (ownerHint != null) {
                        // Steady-state hint above the sign-in buttons — no
                        // failed attempt yet, just letting the user confirm
                        // which Google account this device is paired with.
                        OwnerHintRow(
                            ownerHint = ownerHint,
                            modifier = Modifier
                                .width(280.dp)
                                .padding(bottom = 12.dp)
                                .testable("txt_owner_hint")
                        )
                    }
                    // Said BEFORE the attempt, from the node's own predicate
                    // (signin-state), not inferred from the provider list and
                    // the owner hint: "a new account would be refused here".
                    if (errorMessage == null && !observerBlocked) {
                        newIdentityOutcome?.let { o ->
                            val line = preAttemptLineKey(o)?.let { localizedString(it) }
                            line?.let {
                                Text(
                                    text = it,
                                    color = LoginColors.White.copy(alpha = 0.85f),
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .width(280.dp)
                                        .padding(bottom = 12.dp)
                                        .testable("txt_login_signin_outcome")
                                )
                            }
                        }
                    }

                    if (isIOS() && ai.ciris.mobile.shared.platform.hasNativeAppleSignInButton) {
                        // APPLE'S OWN CONTROL, NOT OURS. App Review rejected
                        // 3.0.2 (399) under Guideline 4: the generic button
                        // below — brand-blue text, no Apple logo — was not
                        // recognisable as Sign in with Apple. The system control
                        // carries the logo, styling and localized title Apple
                        // requires, so none of it can drift. testableWithHandler,
                        // not testableClickable: the native view owns its touches,
                        // and a Compose clickable on top would add a second target.
                        ai.ciris.mobile.shared.platform.NativeAppleSignInButton(
                            onClick = { if (googleOAuthAvailable) onGoogleSignIn() },
                            enabled = googleOAuthAvailable,
                            modifier = Modifier
                                .width(280.dp)
                                .height(48.dp)
                                // The same pill as the buttons beside it. The
                                // native view fills its rectangle, so the
                                // rounding is clipped here.
                                .clip(RoundedCornerShape(24.dp))
                                .testableWithHandler("btn_apple_signin", enabled = googleOAuthAvailable) {
                                    if (googleOAuthAvailable) onGoogleSignIn()
                                }
                        )
                    } else {
                        Button(
                            onClick = onGoogleSignIn,
                            enabled = googleOAuthAvailable,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LoginColors.White,
                                contentColor = LoginColors.Primary,
                                // Greyed when this build has no Google credentials wired.
                                disabledContainerColor = LoginColors.White.copy(alpha = 0.35f),
                                disabledContentColor = LoginColors.Primary.copy(alpha = 0.5f)
                            ),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .width(280.dp)
                                .height(48.dp)
                                .testableClickable(if (isIOS()) "btn_apple_signin" else "btn_google_signin", enabled = googleOAuthAvailable) {
                                    onGoogleSignIn()
                                }
                        ) {
                            Text(
                                text = signinProvider,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Explain the greyed button rather than leaving a dead control.
                    if (!googleOAuthAvailable) {
                        Text(
                            // The string is "Sign-in with {provider} isn't available
                            // on this install." — and this call passed no params, so
                            // the brace survived into the rendered sentence and the
                            // user was told the provider is literally named
                            // "{provider}". Same half of the same defect as the
                            // "Sign in with Desktop" button label: the provider was
                            // never named at the point where the user reads it. Uses
                            // the `providerName` the button above already resolved,
                            // so the explanation names the account the button offered.
                            text = localizedString(
                                "mobile.login_google_unavailable",
                                "provider",
                                providerName,
                            ),
                            color = LoginColors.White.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .width(280.dp)
                                .padding(top = 6.dp)
                                .testable("txt_google_unavailable")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Local Login button (outlined)
                    OutlinedButton(
                        onClick = {
                            if (isFirstRun) {
                                // First run - go to setup wizard for BYOK setup
                                onLocalLogin()
                            } else {
                                // Existing user - show login form
                                showLoginForm = true
                            }
                        },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = LoginColors.White
                        ),
                        border = ButtonDefaults.outlinedButtonBorder.copy(
                            brush = androidx.compose.ui.graphics.SolidColor(LoginColors.White)
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .width(280.dp)
                            .height(48.dp)
                            .testableClickable("btn_local_login") {
                                if (isFirstRun) onLocalLogin() else { showLoginForm = true }
                            }
                    ) {
                        Text(
                            text = localLoginText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Info text - compact for small screens
                    Text(
                        text = hostedInfo,
                        color = LoginColors.White.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 15.sp,
                        modifier = Modifier.width(280.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Marketing checkbox - compact layout for small screens
                    Row(
                        modifier = Modifier.width(280.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Checkbox(
                            checked = marketingOptIn,
                            onCheckedChange = { marketingOptIn = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = LoginColors.White,
                                uncheckedColor = LoginColors.White.copy(alpha = 0.8f),
                                checkmarkColor = LoginColors.Primary
                            ),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = marketingText,
                            color = LoginColors.White.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            modifier = Modifier.padding(start = 8.dp, top = 2.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Privacy link + 2.9.3 always-on Erase everything escape hatch.
                    // The button was previously only inside the
                    // ObserverBlockedRecoveryCard, which doesn't render on a
                    // bugged install (#794). Putting it in the footer means
                    // there's an always-reachable recovery affordance for any
                    // future "totally stuck" state without relying on the
                    // observer-blocked render path.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = privacyText,
                            color = LoginColors.Accent,
                            fontSize = 12.sp,
                            // `testableClickable`, NOT `clickable` + `testable`
                            // (CIRISClient#30). The latter registers the element's
                            // POSITION and no click handler, so the tag is visible
                            // to a harness and cannot be driven by it — which is
                            // what GET /undrivable reports and what the
                            // five-platform gate caught here on macOS and Windows
                            // alike. Outside test mode this is still a plain
                            // `clickable`, so nothing about the shipped behaviour
                            // changes.
                            modifier = Modifier
                                .testableClickable("btn_privacy_policy") {
                                    PlatformLogger.i("LoginScreen", "[PrivacyPolicy] Privacy policy link clicked")
                                    onPrivacyPolicy()
                                }
                        )
                        Text(
                            text = localizedString("mobile.data_erase_all"),
                            color = LoginColors.White.copy(alpha = 0.55f),
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clickable {
                                    PlatformLogger.i(
                                        "LoginScreen",
                                        "[EraseEverything] link clicked from Login footer"
                                    )
                                    showResetConfirm = true
                                }
                                // testableWithHandler, not testable: `testable` only
                            // TAGS. The tag appeared in /tree so the link looked
                            // automatable, but the test server had no action to
                            // invoke — a driven click returned (False, coords) and
                            // no UI test could exercise the reset flow at all.
                            .testableWithHandler("btn_login_reset_device") {
                                showResetConfirm = true
                            }
                        )
                    }

                    // Only Erase everything is here. Start over would leave the owner's key on the device for someone
                    // who has not proved who they are, so it is on the Data page, behind the sign-in; said here.
                    val startOverHint = localizedString("mobile.login_start_over_hint")
                    Text(
                        text = startOverHint,
                        color = LoginColors.White.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(280.dp).padding(top = 8.dp).testable("txt_login_start_over_hint", startOverHint),
                    )

                    // Log export lives in the footer, NOT behind an error branch.
                    //
                    // It was error-gated first, and that was wrong. The install this was
                    // asked for happened to show a token-exchange 503, but the state that
                    // really strands a user is the one with NO error on screen. Someone who
                    // cannot sign in cannot reach Settings or the logs screen either, so if
                    // it is not here it is nowhere.
                    //
                    // The error rendered above is truncated to 100 chars to fit; the bundle
                    // carries the whole thing.
                    DebugLogsBlock(
                        extra = mapOf(
                            "screen" to "login",
                            "error (full)" to (errorMessage ?: "(none on screen)"),
                        ),
                        modifier = Modifier
                            .width(280.dp)
                            .padding(top = 12.dp),
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Footer - inside Column so it scrolls with content (no overlap on small screens)
                    Text(
                        text = footerText,
                        color = LoginColors.White.copy(alpha = 0.6f),
                        fontSize = 11.sp
                    )
                }
            }

            // Connection status badge (top-right, desktop only)
            if (isDesktopMode) {
                ConnectionStatusBadge(
                    connectionStatus = connectionStatus,
                    onClick = onServerSettings,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 24.dp, end = 16.dp)
                )
            }

            if (showResetConfirm) {
                EraseEverythingDialog(
                    // Android and iOS delete the whole CIRIS home, imported skills with it. A computer keeps them.
                    skillsStay = isDesktopMode,
                    onConfirm = {
                        showResetConfirm = false
                        onResetSetup()
                    },
                    onDismiss = { showResetConfirm = false },
                    readHalted = readHalted,
                )
            }
        }
    }
}

/** Erase everything, from the sign-in screen: what goes (the key too), what stays, and that it can't be undone. */
@Composable
internal fun EraseEverythingDialog(
    skillsStay: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    /** Is a halt in force on this device? An erase keeps its records, so it is said, and only then. */
    readHalted: suspend () -> Boolean = { false },
) {
    val halted by androidx.compose.runtime.produceState(false) { value = readHalted() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            val title = localizedString("mobile.data_erase_all_confirm")
            Text(title, modifier = Modifier.testable("txt_erase_dialog_title", title))
        },
        text = {
            val said = listOfNotNull(
                if (skillsStay) localizedString("mobile.data_imported_skills_stay") else null,
                localizedString("mobile.login_erase_all_body"),
            ).joinToString(" ") + if (halted) "\n\n" + localizedString("mobile.constitutional_halt_active") else ""
            Column(Modifier.testableVerticalScroll(name = "erase_dialog")) {
                Text(said, modifier = Modifier.testable("txt_erase_dialog_body", said))
            }
        },
        confirmButton = {
            // testableWithHandler: TextButton handles its own click, so the test server needs a registered handler.
            TextButton(onClick = onConfirm, modifier = Modifier.testableWithHandler("btn_reset_device_confirm") { onConfirm() }) {
                Text(localizedString("mobile.data_erase_all"), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testableWithHandler("btn_reset_device_cancel") { onDismiss() }) {
                Text(localizedString("mobile.confirm_cancel"))
            }
        },
    )
}

/**
 * Local login form with username and password fields.
 * Used for desktop mode and when "Local Login" is clicked on mobile.
 */
@Composable
private fun LocalLoginForm(
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: (() -> Unit)?,
    errorMessage: String?,
    focusManager: androidx.compose.ui.focus.FocusManager
) {
    // Localized strings
    val usernameLabel = localizedString("mobile.login_username")
    val passwordLabel = localizedString("mobile.login_password_label")
    val loginText = localizedString("mobile.login_submit")
    val backText = localizedString("mobile.login_back")
    val credentialsHint = localizedString("mobile.login_credentials_hint")

    // Observe text input requests for test automation
    val textInputRequest by TestAutomation.textInputRequests.collectAsState()

    // The tags the dispatch below handles. Registration lives HERE, on the
    // line after the collector, so it cannot be forgotten separately —
    // check_ui_drivable.py fails the build if a dispatched tag is missing.
    rememberInputSinks("input_username")
    rememberInputSinks("input_password", sensitive = true)
    // Handle incoming text input requests
    LaunchedEffect(textInputRequest) {
        textInputRequest?.let { request ->
            when (request.testTag) {
                "input_username" -> {
                    if (request.clearFirst) {
                        onUsernameChange(request.text)
                    } else {
                        onUsernameChange(username + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
                "input_password" -> {
                    if (request.clearFirst) {
                        onPasswordChange(request.text)
                    } else {
                        onPasswordChange(password + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(280.dp)
    ) {
        // Error message — show user-friendly text, not raw exceptions
        if (errorMessage != null) {
            val displayError = when {
                errorMessage.contains("Invalid credentials", ignoreCase = true) ||
                errorMessage.contains("LoginResponse", ignoreCase = true) ||
                errorMessage.contains("missing at path", ignoreCase = true) ->
                    localizedString("mobile.login_error_invalid_credentials")
                errorMessage.contains("timeout", ignoreCase = true) ||
                errorMessage.contains("connect", ignoreCase = true) ->
                    localizedString("mobile.login_error_connection")
                else -> errorMessage.take(100)
            }
            Text(
                text = displayError,
                color = LoginColors.Error,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 16.dp).testable("txt_login_refusal", displayError)
            )
        }

        // Username field
        OutlinedTextField(
            value = username,
            onValueChange = onUsernameChange,
            label = { Text(usernameLabel, color = LoginColors.White.copy(alpha = 0.7f)) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = LoginColors.White,
                unfocusedTextColor = LoginColors.White,
                focusedBorderColor = LoginColors.White,
                unfocusedBorderColor = LoginColors.White.copy(alpha = 0.5f),
                cursorColor = LoginColors.White,
                focusedLabelColor = LoginColors.White,
                unfocusedLabelColor = LoginColors.White.copy(alpha = 0.7f)
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testable("input_username")
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Password field
        OutlinedTextField(
            value = password,
            onValueChange = onPasswordChange,
            label = { Text(passwordLabel, color = LoginColors.White.copy(alpha = 0.7f)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = LoginColors.White,
                unfocusedTextColor = LoginColors.White,
                focusedBorderColor = LoginColors.White,
                unfocusedBorderColor = LoginColors.White.copy(alpha = 0.5f),
                cursorColor = LoginColors.White,
                focusedLabelColor = LoginColors.White,
                unfocusedLabelColor = LoginColors.White.copy(alpha = 0.7f)
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = { onSubmit() }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testable("input_password")
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Login button - use testableClickable for programmatic click support
        Button(
            onClick = onSubmit,
            enabled = username.isNotBlank() && password.isNotBlank(),
            colors = ButtonDefaults.buttonColors(
                containerColor = LoginColors.White,
                contentColor = LoginColors.Primary,
                disabledContainerColor = LoginColors.White.copy(alpha = 0.5f),
                disabledContentColor = LoginColors.Primary.copy(alpha = 0.5f)
            ),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testableClickable("btn_login_submit", enabled = username.isNotBlank() && password.isNotBlank()) { onSubmit() }
        ) {
            Text(
                text = loginText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium
            )
        }

        // Back button (only on mobile when showing login form)
        if (onBack != null) {
            Spacer(modifier = Modifier.height(12.dp))

            TextButton(
                onClick = onBack,
                modifier = Modifier.testableWithHandler("btn_login_back") { onBack() }
            ) {
                Text(
                    text = backText,
                    color = LoginColors.White.copy(alpha = 0.8f),
                    fontSize = 14.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Info text
        Text(
            text = credentialsHint,
            modifier = Modifier.testable("btn_login_submit__reason", credentialsHint),
            color = LoginColors.White.copy(alpha = 0.7f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Connection status badge for the login screen.
 * Shows the current connection status and allows clicking to open server settings.
 */
@Composable
private fun ConnectionStatusBadge(
    connectionStatus: ConnectionStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColor = when (connectionStatus) {
        ConnectionStatus.CONNECTED_LOCAL -> Color(0xFF10B981) // Green
        ConnectionStatus.CONNECTED_REMOTE -> Color(0xFF3B82F6) // Blue
        ConnectionStatus.CONNECTING -> Color(0xFFF59E0B) // Amber
        ConnectionStatus.DISCONNECTED, ConnectionStatus.ERROR -> Color(0xFFEF4444) // Red
    }

    val statusText = when (connectionStatus) {
        ConnectionStatus.CONNECTED_LOCAL,
        ConnectionStatus.CONNECTED_REMOTE -> localizedString("mobile.server_status_connected")
        ConnectionStatus.CONNECTING -> localizedString("mobile.server_status_connecting")
        ConnectionStatus.DISCONNECTED,
        ConnectionStatus.ERROR -> localizedString("mobile.server_status_disconnected")
    }

    Surface(
        onClick = onClick,
        // Same defect as btn_privacy_policy above: `Surface(onClick = …)` gives a
        // human something to press and `testable` gives a harness only a
        // rectangle. The handler has to be registered for /click to reach it.
        modifier = modifier.testableClickable("btn_server_status") { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = LoginColors.White.copy(alpha = 0.15f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Status indicator dot
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(statusColor, CircleShape)
            )

            // Status text
            Text(
                text = statusText,
                color = LoginColors.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}


// ---------------------------------------------------------------------------
// 2.9.2 — Personal-install owner-hint UI
// ---------------------------------------------------------------------------
//
// Two surfaces, driven by the same OwnerHint data class:
//
//   1) OwnerHintRow — small steady-state line above the sign-in buttons
//      ("Last signed in as Eric — eri***@gmail.com"). Tells the user
//      which account they paired the device with so they don't pick the
//      wrong one in Google's account chooser.
//
//   2) ObserverBlockedRecoveryCard — full recovery card shown after a
//      sign-in attempt failed with 403 auth_personal_install_observer_-
//      blocked. Pairs the hint with primary "Choose different account"
//      and secondary "Erase everything" buttons.
//
// Privacy: every field rendered here was returned by the server's
// /v1/auth/owner-hint endpoint, which only ever serialises a masked
// email + first name on the personal-install code path. We never
// concatenate or de-mask client-side.

@Composable
private fun OwnerHintRow(
    ownerHint: ai.ciris.mobile.shared.models.OwnerHint,
    modifier: Modifier = Modifier
) {
    val hintLine = buildOwnerHintLine(ownerHint)
    if (hintLine.isBlank()) return
    Text(
        text = hintLine,
        color = LoginColors.White.copy(alpha = 0.7f),
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        lineHeight = 16.sp,
        modifier = modifier
    )
}

@Composable
private fun ObserverBlockedRecoveryCard(
    // 2.9.3 — nullable. On a bugged install (no SYSTEM_ADMIN) the
    // server returns owner_hint=null, but the user still needs the
    // recovery card to render so they can act. Body falls back to
    // login_wrong_account_body_generic when hint is unavailable.
    ownerHint: ai.ciris.mobile.shared.models.OwnerHint?,
    onChooseDifferentAccount: () -> Unit,
    /** Opens the same confirm as the footer link; never erases at once. */
    onEraseEverything: () -> Unit,
) {
    val title = localizedString("mobile.login_wrong_account_title")
    val ownerString = if (ownerHint != null) {
        buildOwnerHintLine(ownerHint).ifBlank {
            localizedString("mobile.login_wrong_account_body_generic")
        }
    } else {
        localizedString("mobile.login_wrong_account_body_generic")
    }
    val body = localizedString("mobile.login_wrong_account_ways_out", "owner", ownerString)
    val chooseAccountLabel = localizedString("mobile.login_choose_different_account")
    val eraseLabel = localizedString("mobile.data_erase_all")

    Surface(
        color = LoginColors.White.copy(alpha = 0.10f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(280.dp)
            .testable("card_observer_blocked")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                color = LoginColors.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = body,
                color = LoginColors.White.copy(alpha = 0.85f),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onChooseDifferentAccount,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LoginColors.White,
                    contentColor = LoginColors.Primary,
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testableClickable("btn_choose_different_account") {
                        onChooseDifferentAccount()
                    },
            ) {
                Text(text = chooseAccountLabel, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onEraseEverything,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = LoginColors.White,
                ),
                border = ButtonDefaults.outlinedButtonBorder.copy(
                    brush = androidx.compose.ui.graphics.SolidColor(LoginColors.White.copy(alpha = 0.7f))
                ),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .testableClickable("btn_reset_setup") {
                        onEraseEverything()
                    },
            ) {
                Text(text = eraseLabel, fontSize = 13.sp)
            }
        }
    }
}

/**
 * Build the single hint line we render in both UI variants. Falls back
 * gracefully when only one of (name, masked email) is present so the
 * local-login owner (name only, no email) still gets a usable line.
 *
 *   "Eric (eri***@gmail.com)"   — typical OAuth owner
 *   "eri***@gmail.com"          — OAuth owner with no display name
 *   "Eric"                      — local-login (password) owner
 *   "" (blank)                  — no usable identity data — caller skips render
 */
@Composable
internal fun buildOwnerHintLine(ownerHint: ai.ciris.mobile.shared.models.OwnerHint): String {
    val name = ownerHint.first_name?.trim()?.takeIf { it.isNotEmpty() }?.let { ai.ciris.mobile.shared.ceg.friendlyNameOrNull(it) }
    val email = ownerHint.masked_email?.trim()?.takeIf { it.isNotEmpty() }
    val ownerString = when {
        name != null && email != null -> "$name ($email)"
        email != null -> email
        name != null -> name
        else -> return ""
    }
    return localizedString("mobile.login_owner_hint", "owner", ownerString)
}

/**
 * Offers to CREATE a federation identity when this device has none. There is
 * deliberately no counterpart that signs in as an existing one: the fedID is
 * not a login method, and a "sign in as <key_id>" button could never do
 * anything but refuse (CIRISClient#23).
 */
@Composable
private fun FederationIdentitySection(
    keyId: String?,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Nothing to offer once the device HAS an identity: it is reached through
    // the account session below, not from here. Returning early rather than
    // rendering an empty Column keeps the "or" separator from floating alone
    // under nothing.
    if (keyId != null) return

    Column(
        modifier = modifier.width(280.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = localizedString("mobile.login_federation_none"),
            color = LoginColors.White.copy(alpha = 0.8f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
        Button(
            onClick = onCreate,
            colors = ButtonDefaults.buttonColors(
                containerColor = LoginColors.Accent,
                contentColor = LoginColors.White,
            ),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testableClickable("btn_federation_create") { onCreate() },
        ) {
            Text(
                text = localizedString("mobile.login_federation_create"),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Text(
            text = localizedString("mobile.login_federation_or"),
            color = LoginColors.White.copy(alpha = 0.5f),
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * The line shown under the sign-in buttons BEFORE any attempt, from
 * `GET /v1/auth/signin-state`'s `new_identity` outcome. That outcome is the
 * node's answer for a NEW, unknown identity: the endpoint cannot know who is
 * about to sign in. So a refusal is said hypothetically ("an account it has
 * never seen would be refused here"), never with the outcome's `reason_id` —
 * `auth.oauth.no_local_identity` is the sentence for a sign-in that already
 * happened and was refused, and showing it up front told the node's own owner
 * their account was refused before they had tried (CIRISClient#174). The
 * reason id is still rendered when a real attempt is refused.
 */
internal fun preAttemptLineKey(o: ai.ciris.mobile.shared.models.NewIdentityOutcome): String? = when {
    o.isRefused -> "mobile.login_new_account_refused"
    o.outcome == "admitted_as_observer" -> "mobile.login_new_account_observer"
    o.outcome == "claims_this_node" -> "mobile.login_new_account_claims"
    else -> null
}
