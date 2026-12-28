package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.auth.LoginOutcome
import ai.ciris.mobile.shared.auth.LoginProgress
import ai.ciris.mobile.shared.auth.OwnerSaid
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.localization.drawn
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.getOAuthProviderName
import ai.ciris.mobile.shared.platform.isDesktop
import ai.ciris.mobile.shared.platform.isIOS
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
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
import ai.ciris.mobile.shared.ui.theme.PaperTokens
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
import androidx.compose.foundation.text.selection.SelectionContainer
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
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
}

@Composable
fun LoginScreen(
    onGoogleSignIn: () -> Unit,
    onLocalLogin: () -> Unit,
    onLocalLoginSubmit: (username: String, password: String) -> Unit = { _, _ -> },
    /** Opens [PRIVACY_POLICY_URL] in the browser; the screen stays. */
    onPrivacyPolicy: () -> Unit = {},
    onServerSettings: () -> Unit = {},
    onChooseDifferentAccount: () -> Unit = {},
    onResetSetup: () -> Unit = {},
    connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    // The sign-in or the erase that is out: only its progress is drawn, neither the buttons nor the form. Null: none is.
    progress: LoginProgress? = null,
    // What the last sign-in, or the last erase, left. Null: nothing.
    outcome: LoginOutcome? = null,
    // Who owns this device, as its node says without a session (GET /v1/auth/owner-hint). Null: the node has not
    // answered, and nothing is said. A node that answered is always quoted, one that names nobody too.
    ownerSaid: OwnerSaid? = null,
    showLocalLoginForm: Boolean = false,
    isFirstRun: Boolean = true,
    // Whether this deployment actually has Google OAuth credentials wired
    // (node's /v1/auth/oauth/providers lists "google"; the PKCE secret is baked
    // by CI). When false the Google button renders GREYED/disabled instead of
    // offering a sign-in that can only fail with redirect_uri_mismatch. False only
    // when the node ANSWERED and does not list it: a read that failed is not a no.
    googleOAuthAvailable: Boolean = true,
    /**
     * On a computer: the sign-ins its node can complete in the browser, to be drawn from the top down
     * ([ai.ciris.mobile.shared.viewmodels.signInsToOffer]). Null on a phone, which has its own, and where the node says
     * nothing of it: the one button then, as [googleOAuthAvailable] has it.
     */
    browserSignIns: List<String>? = null,
    onBrowserSignIn: (provider: String) -> Unit = {},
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
    /** The device a sign-in goes to, where it isn't this one. It answers a provider's sign-in only on itself. */
    elsewhere: ai.ciris.mobile.shared.ui.shell.InHand.Elsewhere? = null,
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
    val providerName = browserSignIns?.takeIf { it.isNotEmpty() }?.joinToString("/") { nameOfProvider(it) } ?: getOAuthProviderName()
    val signinProvider = localizedString("mobile.login_signin_provider", "provider", providerName)
    val localLoginText = localizedString("mobile.login_local")
    val hostedInfo = localizedString("mobile.login_ciris_hosted_info", "provider", providerName)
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
                    // Clear of the clock and of a phone's camera, which the language stood under.
                    .statusBarsPadding()
                    .testableVerticalScroll()
                    .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
            ) {
                // Language selector - first element, inside Column to avoid overlap
                LanguageSelector(
                    modifier = Modifier.testable("login_language_selector"),
                    compact = false,
                    centered = true,
                    saysScope = elsewhere == null,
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

                elsewhere?.let {
                    Spacer(modifier = Modifier.height(16.dp))
                    val line = localizedString("mobile.login_device", "name", it.name)
                    Text(
                        line, color = LoginColors.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                        modifier = Modifier.width(300.dp).testable("txt_login_device", line),
                    )
                    // Without it a person whose other device is silent had no way on from here, on a phone.
                    if (progress == null) TextButton(onClick = it.back, modifier = Modifier.testableClickable("btn_login_this_device", onClick = it.back)) {
                        Text(localizedString("mobile.this_device_only_back"), color = LoginColors.White, fontSize = 14.sp, textAlign = TextAlign.Center)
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
                if (progress == null && federationProbed && elsewhere == null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    FederationIdentitySection(
                        keyId = federationIdentityKeyId,
                        onCreate = onCreateFederationIdentity,
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }

                if (progress != null) {
                    // Progress indicator
                    CircularProgressIndicator(
                        color = LoginColors.White,
                        modifier = Modifier.size(48.dp)
                    )
                    val said = progress.words.drawn()
                    // Which one it is, and not which part of the screen was open: this may be a later visit.
                    val named = if (progress.erasing) Modifier.testable("txt_login_erasing", said)
                        else Modifier.testable(if (progress.withPassword) "txt_login_signing_in" else "txt_login_waiting", said)
                    // Where no browser opens, this line is the address to open by hand: it can be selected and copied.
                    SelectionContainer {
                        Text(
                            text = said,
                            color = LoginColors.White.copy(alpha = 0.9f),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(280.dp).padding(top = 16.dp).then(named)
                        )
                    }
                    return@Column
                }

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
                if (!showLoginForm) ai.ciris.mobile.shared.ui.components.BackendBannerCentered()

                // WHO OWNS THIS DEVICE, beside whatever the last sign-in left, over the form as over the buttons: it is
                // the whole difference between a wrong door and a broken lock (CSD-081 section 1). The recovery card
                // names the owner itself.
                val recoveryCard = elsewhere == null && !showLoginForm && (outcome as? LoginOutcome.Refused)?.wrongAccount == true
                if (elsewhere != null) OwnerLine(ownerNamed(ownerSaid?.hint)?.let { Words("mobile.login_device_owner", mapOf("owner" to it)) } ?: Words("mobile.login_device_account"), "txt_login_device_whom")
                else if (ownerSaid != null && !recoveryCard) OwnerLine(ownerLine(ownerSaid))
                if (outcome != null) OutcomeLine(outcome)

                if (showLoginForm) {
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
                        focusManager = focusManager
                    )
                } else {
                    // Mobile mode - show OAuth buttons

                    // "Wrong account", who owns this device, and two ways out: for the one refusal that has a remedy.
                    // Drawn under the refusal's own line, also when the node names no owner: the person needs the ways
                    // out all the more.
                    if (recoveryCard) {
                        WrongAccountCard(
                            ownerSaid = ownerSaid,
                            onChooseDifferentAccount = onChooseDifferentAccount,
                            onEraseEverything = { showResetConfirm = true },
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                    // Said BEFORE the attempt, from the node's own predicate
                    // (signin-state), not inferred from the provider list and
                    // the owner hint: "a new account would be refused here".
                    if (outcome == null && elsewhere == null) {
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

                    if (elsewhere != null) Unit
                    else if (browserSignIns != null) BrowserSignIns(browserSignIns, onBrowserSignIn)
                    else if (isIOS() && ai.ciris.mobile.shared.platform.hasNativeAppleSignInButton) {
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
                    if (!googleOAuthAvailable && elsewhere == null && browserSignIns == null) {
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

                    if (browserSignIns?.isEmpty() != true) Spacer(modifier = Modifier.height(12.dp))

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

                    // Info text - compact for small screens. Of this device's AI assistant and its ways to sign in.
                    if (elsewhere == null && browserSignIns?.isEmpty() != true) Text(
                        text = hostedInfo,
                        color = LoginColors.White.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 15.sp,
                        modifier = Modifier.width(280.dp)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Privacy link + 2.9.3 always-on Erase everything escape hatch.
                    // The button was previously only inside the recovery card,
                    // which doesn't render on a bugged install (#794). Putting it
                    // in the footer means there's an always-reachable recovery
                    // affordance for any future "totally stuck" state without
                    // relying on that card.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = privacyText,
                            color = LoginColors.White,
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
                        // It erases the device in the person's hand, and this page is then about another one: go back first.
                        if (elsewhere == null) Text(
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
                    if (elsewhere == null) Text(
                        text = startOverHint,
                        color = LoginColors.White.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(280.dp).padding(top = 8.dp).testable("txt_login_start_over_hint", startOverHint),
                    )

                    HelpLink(color = LoginColors.White)

                    // Log export lives in the footer, NOT behind an error branch.
                    //
                    // It was error-gated first, and that was wrong. The install this was
                    // asked for happened to show a token-exchange 503, but the state that
                    // really strands a user is the one with NO error on screen. Someone who
                    // cannot sign in cannot reach Settings or the logs screen either, so if
                    // it is not here it is nowhere.
                    //
                    // What the screen says goes along with the log, which has what was behind it.
                    DebugLogsBlock(
                        extra = mapOf(
                            "screen" to "login",
                            "error (full)" to (outcome?.now() ?: "(none on screen)"),
                        ),
                        ink = LoginColors.White,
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

            // Connection status badge (top-right, desktop only). Not over an erase: Server connection can start CIRIS again.
            if (isDesktopMode && progress?.erasing != true) {
                ConnectionStatusBadge(
                    connectionStatus = connectionStatus,
                    onClick = onServerSettings,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 24.dp, end = 16.dp)
                )
            }

            if (showResetConfirm && elsewhere == null) {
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
        modifier = Modifier.testable("sheet_login_reset"),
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
    focusManager: androidx.compose.ui.focus.FocusManager
) {
    // Localized strings
    val usernameLabel = localizedString("mobile.login_username")
    val passwordLabel = localizedString("mobile.login_password_label")
    val loginText = localizedString("mobile.login_submit")
    val backText = localizedString("mobile.login_back")
    val credentialsHint = localizedString("mobile.login_credentials_hint")

    val complete = username.isNotBlank() && password.isNotBlank()
    rememberTextInputDriver("input_username", username, onValueChange = onUsernameChange)
    rememberTextInputDriver("input_password", password, sensitive = true, onValueChange = onPasswordChange)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(280.dp)
    ) {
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
                onDone = { if (complete) onSubmit() }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testable("input_password")
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Login button - use testableClickable for programmatic click support
        Button(
            onClick = onSubmit,
            enabled = complete,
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
                .testableClickable("btn_login_submit", enabled = complete) { onSubmit() }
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
        modifier = modifier.testableWithHandler("btn_server_status") { onClick() },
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


// ─── Who owns this device, and what the last sign-in left (CSD-081 section 2.1) ───────────────────────────────────────
//
// Privacy: what is said of the owner was returned by the node's /v1/auth/owner-hint, which only ever serialises a masked
// email and a first name. We never concatenate or de-mask client-side.

/** Who the device belongs to: its owner by name and masked email, either alone, or that it does not say; of another device its own words. */
@Composable
private fun OwnerLine(words: Words, tag: String = "txt_owner_hint") {
    val line = words.drawn()
    Text(
        text = line,
        color = LoginColors.White.copy(alpha = 0.7f),
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        lineHeight = 16.sp,
        modifier = Modifier.width(280.dp).padding(bottom = 12.dp).testable(tag, line),
    )
}

/**
 * One outcome, one line: whole, as the sentence it names, under a name that says which outcome it is. On a light panel:
 * red on this page's own violet-blue stood at 1.3 to 1, and this is the sentence that says why nobody is signed in.
 */
@Composable
private fun OutcomeLine(outcome: LoginOutcome) {
    val line = outcome.words?.drawn() ?: outcome.now()
    val tag = when (outcome) {
        is LoginOutcome.Refused -> "txt_login_refusal"
        is LoginOutcome.NoAnswer -> "txt_login_no_answer"
        LoginOutcome.NotLinked -> "txt_login_not_linked"
        is LoginOutcome.ResetFailed -> "txt_login_reset_failed"
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = PaperTokens.raised,
        modifier = Modifier.padding(bottom = 16.dp).width(280.dp).testable(tag, line),
    ) {
        Text(
            text = line,
            color = PaperTokens.danger,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(12.dp),
        )
    }
}

/** The recovery card: whose device this is, and two ways out. Also where the node named nobody, or did not answer. */
@Composable
private fun WrongAccountCard(
    ownerSaid: OwnerSaid?,
    onChooseDifferentAccount: () -> Unit,
    /** Opens the same confirm as the footer link; never erases at once. */
    onEraseEverything: () -> Unit,
) {
    val title = localizedString("mobile.login_wrong_account_title")
    val whose = ownerSaid?.takeIf { ownerNamed(it.hint) != null }?.let { ownerLine(it).drawn() }
        ?: localizedString("mobile.login_wrong_account_body_generic")
    val body = localizedString("mobile.login_wrong_account_ways_out", "owner", whose)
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
 * The owner as the node names them, or null where it names nobody: "Eric (eri***@gmail.com)" for most, the masked email
 * alone where the provider gave no name, the name alone for an owner with a password.
 */
internal fun ownerNamed(hint: ai.ciris.mobile.shared.models.OwnerHint?): String? {
    val name = hint?.first_name?.trim()?.takeIf { it.isNotEmpty() }?.let { ai.ciris.mobile.shared.ceg.friendlyNameOrNull(it) }
    val email = hint?.masked_email?.trim()?.takeIf { it.isNotEmpty() }
    return if (name != null && email != null) "$name ($email)" else name ?: email
}

/** Who this device belongs to, once its node has answered. It may name nobody: that is said, and never left blank. */
internal fun ownerLine(said: OwnerSaid): Words =
    ownerNamed(said.hint)?.let { Words("mobile.login_owner", mapOf("owner" to it)) } ?: Words("mobile.login_owner_unnamed")

/** The privacy policy the footer's link opens. */
const val PRIVACY_POLICY_URL = "https://ciris.ai/privacy"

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

internal fun nameOfProvider(id: String): String = if (id == "apple") "Apple" else "Google"

/**
 * A button for each sign-in this computer's node can complete, all of one size, each with a tag and an act of its own. The
 * first is white on the page's colour. Under it Google's is quieter, in outline; Apple's stays white: black or outlined isn't
 * allowed on a ground of this colour (Human Interface Guidelines).
 */
@Composable
private fun BrowserSignIns(providers: List<String>, onSignIn: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    providers.forEachIndexed { n, provider ->
        val first = n == 0
        val shape = RoundedCornerShape(24.dp)
        if (provider == "apple") ai.ciris.mobile.shared.ui.components.AppleButton("btn_apple_signin", white = true, corner = 24.dp, modifier = Modifier.width(280.dp)) { onSignIn(provider) }
        else Button(
            onClick = { onSignIn(provider) }, shape = shape, elevation = null,
            border = if (first) null else androidx.compose.foundation.BorderStroke(1.dp, LoginColors.White),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (first) LoginColors.White else Color.Transparent,
                contentColor = if (first) LoginColors.Primary else LoginColors.White,
            ),
            modifier = Modifier.width(280.dp).heightIn(min = 48.dp).testableClickable("btn_google_signin") { onSignIn(provider) },
        ) { Text(localizedString("mobile.login_signin_google"), fontSize = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center) }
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
