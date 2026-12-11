package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.NativeAppleSignInButton
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.Choice
import ai.ciris.mobile.shared.ui.primitives.ChoiceOption
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.ErrorLine
import ai.ciris.mobile.shared.ui.primitives.Field
import ai.ciris.mobile.shared.ui.primitives.rememberStepMark
import ai.ciris.mobile.shared.ui.primitives.stepAnswer
import ai.ciris.mobile.shared.ui.screens.AddThisDeviceSection
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.AgeAnswer
import ai.ciris.mobile.shared.viewmodels.HeldSignInPhase
import ai.ciris.mobile.shared.viewmodels.IdentityPath
import ai.ciris.mobile.shared.viewmodels.ReadStatus
import ai.ciris.mobile.shared.viewmodels.SetupUiState
import ai.ciris.mobile.shared.viewmodels.SignInChoice
import ai.ciris.mobile.shared.viewmodels.ageAsked
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Where step 1 stands on sign-in: the provider's control, the held browser sign-in, the local form, or a read still out. */
internal enum class SignInSurface { PROVIDER, WEB, LOCAL, CHECKING, EXTERNAL }

/**
 * Step 1 shows provider sign-in only where the node offers it ON THIS BUILD: the platform has the native
 * control, the app handed one over ([ProviderSignIn]), and `signin-state` lists that provider. A platform with
 * no native control (desktop, web) offers the node's HELD browser sign-in (CIRISServer#980) for a provider in
 * `signin-state` `web_hold`, and only there: its ordinary browser flow would write to the node before Apply.
 * Everywhere else it is the local form.
 */
internal fun signInSurface(s: SetupUiState, provider: ProviderSignIn?): SignInSurface {
    val c = s.changes.signIn
    val reading = s.reads.signinRead == ReadStatus.IDLE || s.reads.signinRead == ReadStatus.LOADING
    return when {
        c == SignInChoice.External || s.build.haAddon -> SignInSurface.EXTERNAL
        c is SignInChoice.Provider -> SignInSurface.PROVIDER
        c is SignInChoice.Local -> SignInSurface.LOCAL
        !s.build.nativeProviderSignIn -> when {
            reading -> SignInSurface.CHECKING
            s.webHoldProvider != null -> SignInSurface.WEB
            else -> SignInSurface.LOCAL
        }
        provider == null -> SignInSurface.LOCAL
        s.reads.signinRead == ReadStatus.IDLE || s.reads.signinRead == ReadStatus.LOADING -> SignInSurface.CHECKING
        s.reads.signin?.providers?.any { it.equals(provider.provider, ignoreCase = true) } == true -> SignInSurface.PROVIDER
        else -> SignInSurface.LOCAL
    }
}

@Composable
internal fun YouStep(s: SetupUiState, env: SetupEnv) {
    if (s.changes.path == IdentityPath.EXISTING) return AddDeviceStep(s, env)
    val vm = env.vm
    val surface = signInSurface(s, env.providerSignIn)
    // No provider here: the form is the answer, so nobody has to choose it.
    LaunchedEffect(surface, s.changes.signIn) {
        if (surface == SignInSurface.LOCAL && s.changes.signIn == SignInChoice.None) vm.useLocalSignIn()
    }
    val providerWord = providerName(env.providerSignIn?.provider ?: s.webHoldProvider)
    val local = surface == SignInSurface.LOCAL
    SetupStep(
        s = s, env = env, tag = SetupTags.STEP_YOU,
        eyebrow = localizedString("mobile.setup_you_eyebrow"),
        title = localizedString(if (local) "mobile.setup_you_title_local" else "mobile.setup_you_title"),
        lead = localizedString("mobile.setup_you_lead"),
        missing = firstMissing(s, YOU_ORDER),
        hero = true,
    ) {
        if (ageAsked(s.changes)) AgeQuestion(s, env)
        if (s.changes.isMinorPath) MinorCard(s, env)

        when (surface) {
            SignInSurface.PROVIDER -> ProviderBlock(s, env, providerWord)
            SignInSurface.WEB -> WebHoldBlock(s, env, providerWord)
            SignInSurface.CHECKING -> StepNote(localizedString("mobile.setup_you_checking"))
            SignInSurface.LOCAL -> LocalForm(s, env)
            SignInSurface.EXTERNAL -> NameField(s, env, prefilledFrom = null)
        }

        Column {
            if ((surface == SignInSurface.PROVIDER || surface == SignInSurface.WEB) && s.changes.signIn == SignInChoice.None) {
                SecondaryLink(localizedString("mobile.setup_you_without_provider"), SetupTags.USE_LOCAL) { vm.useLocalSignIn() }
            }
            val nativeOffered = env.providerSignIn != null && s.build.nativeProviderSignIn &&
                s.reads.signin?.providers?.any { it.equals(env.providerSignIn.provider, true) } == true
            if (local && (nativeOffered || s.webHoldProvider != null)) {
                SecondaryLink(
                    localizedString("mobile.setup_you_use_provider", mapOf("provider" to providerWord)),
                    SetupTags.USE_PROVIDER,
                ) { vm.edit { it.copy(signIn = SignInChoice.None) } }
            }
            SecondaryLink(localizedString("mobile.setup_you_other_device"), SetupTags.ADD_DEVICE) {
                vm.chooseIdentityPath(IdentityPath.EXISTING)
            }
        }
    }
}

@Composable
private fun AgeQuestion(s: SetupUiState, env: SetupEnv) {
    Choice(
        tag = SetupTags.AGE,
        question = localizedString("mobile.setup_you_age_question"),
        help = localizedString("mobile.setup_you_age_help"),
        options = listOf(
            ChoiceOption("adult", localizedString("mobile.age_range_adult")),
            ChoiceOption("minor", localizedString("mobile.age_range_minor"), cost = localizedString("mobile.setup_you_age_minor_cost")),
            ChoiceOption("declined", localizedString("mobile.age_range_decline"), cost = localizedString("mobile.setup_you_age_decline_cost")),
        ),
        selected = when (s.changes.age) {
            AgeAnswer.ADULT -> "adult"
            AgeAnswer.UNDER_18 -> "minor"
            AgeAnswer.DECLINED -> "declined"
            null -> null
        },
        onSelect = { key ->
            env.vm.setAge(
                when (key) {
                    "adult" -> AgeAnswer.ADULT
                    "minor" -> AgeAnswer.UNDER_18
                    else -> AgeAnswer.DECLINED
                }
            )
        },
    )
}

/** Under 18 (or not said): an adult looks after the account. The one request sent before Apply, and it says so. */
@Composable
private fun MinorCard(s: SetupUiState, env: SetupEnv) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val st = s.steward
    val mark = rememberStepMark(SetupTags.STEWARD)
    CardShell(modifier = Modifier.stepAnswer(SetupTags.STEWARD), tag = "card_setup_you_minor", accent = t.brand) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(localizedString("mobile.setup_you_minor_title"), style = type.title, color = t.ink)
            StepNote(localizedString("mobile.setup_you_minor_body"))
            when {
                st.requested -> {
                    Text(localizedString("mobile.setup_minor_handoff_title"), style = type.body.copy(fontWeight = FontWeight.SemiBold), color = t.ink)
                    StepNote(localizedString("mobile.setup_you_minor_handoff"))
                    st.requestPin?.let { pin ->
                        Text(localizedString("mobile.setup_minor_pin_label").uppercase(), style = type.label, color = t.mute)
                        Text(pin, style = type.signed, color = t.ink, modifier = Modifier.testable("txt_setup_you_minor_pin", pin))
                    }
                    st.requestUrl?.let { url ->
                        Text(localizedString("mobile.setup_minor_url_label").uppercase(), style = type.label, color = t.mute)
                        Text(url, style = type.signed, color = t.ink, modifier = Modifier.testable("txt_setup_you_minor_url", url))
                    }
                    StepNote(localizedString("mobile.setup_you_minor_waiting"))
                }
                st.notAvailableHere -> {
                    val line = localizedString("mobile.setup_you_minor_unavailable")
                    StepNote(line, Modifier.testable("txt_setup_you_minor_unavailable", line))
                }
                else -> {
                    if (st.editionUnread) StepNote(localizedString("mobile.setup_minor_edition_unread"))
                    if (st.error != null) ErrorLine(localizedString("mobile.setup_you_minor_error"), tag = "txt_setup_you_minor_error")
                    StepNote(localizedString("mobile.setup_you_minor_now"))
                    CirisButton(
                        label = localizedString(if (st.inProgress) "mobile.setup_you_minor_asking" else "mobile.setup_you_minor_ask"),
                        tag = SetupTags.STEWARD,
                        enabled = !st.inProgress,
                        onClick = { env.vm.requestSteward() },
                    )
                }
            }
            if (mark != null) ErrorLine(mark, tag = SetupTags.STEWARD_MISSING)
        }
    }
}

@Composable
private fun ProviderBlock(s: SetupUiState, env: SetupEnv, providerWord: String) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val held = s.changes.signIn as? SignInChoice.Provider
    if (held != null) {
        // A native sign-in and a held browser one are drawn alike: who signed in, and the way to undo it.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val line = localizedString("mobile.setup_you_signed_in", mapOf("provider" to providerName(held.provider)))
            Text(line, style = type.body.copy(fontWeight = FontWeight.SemiBold), color = t.ink, modifier = Modifier.testable(SetupTags.SIGNED_IN, line))
            held.email?.let { StepNote(it) }
            SecondaryLink(localizedString("mobile.setup_you_signin_other"), SetupTags.PROVIDER_OTHER) {
                env.vm.clearProviderSignIn()
            }
        }
        NameField(s, env, prefilledFrom = providerName(held.provider))
        return
    }
    val p = env.providerSignIn ?: return
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val mark = rememberStepMark(SetupTags.PROVIDER_SIGNIN)
    val start = {
        if (!busy) {
            busy = true
            error = null
            p.start { r ->
                busy = false
                error = (r as? ProviderSignInResult.Failed)?.message
            }
        }
    }
    Column(Modifier.fillMaxWidth().stepAnswer(SetupTags.PROVIDER_SIGNIN), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(localizedString("mobile.setup_you_signin_question"), style = type.title, color = t.ink)
        StepNote(localizedString("mobile.setup_you_signin_help", mapOf("provider" to providerWord)))
        if (p.nativeApple) {
            // Apple's own control: App Review requires it (Guideline 4); it owns its touches.
            NativeAppleSignInButton(
                onClick = { start() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(48.dp).clip(CirisShape.input)
                    .testableWithHandler(SetupTags.PROVIDER_SIGNIN, enabled = !busy) { start() },
            )
        } else {
            CirisButton(
                label = localizedString(if (p.provider == "apple") "mobile.login_signin_apple" else "mobile.login_signin_google"),
                tag = SetupTags.PROVIDER_SIGNIN,
                enabled = !busy,
                onClick = { start() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        error?.let { ErrorLine(it, tag = SetupTags.SIGNIN_ERROR) }
        if (mark != null) ErrorLine(mark, tag = SetupTags.SIGNIN_MISSING)
    }
}

/**
 * The held browser sign-in (CIRISServer#980): one button opens the browser on the node's sign-in, which verifies
 * the person and creates nothing; this step waits for the node's answer and keeps it for Apply. While it waits,
 * one sentence says to finish in the browser (and the address, when no browser opened); pressing again starts over.
 */
@Composable
private fun WebHoldBlock(s: SetupUiState, env: SetupEnv, providerWord: String) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val h = s.held
    val mark = rememberStepMark(SetupTags.PROVIDER_SIGNIN_WEB)
    Column(Modifier.fillMaxWidth().stepAnswer(SetupTags.PROVIDER_SIGNIN_WEB), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(localizedString("mobile.setup_you_signin_question"), style = type.title, color = t.ink)
        StepNote(localizedString("mobile.setup_you_signin_help", mapOf("provider" to providerWord)))
        CirisButton(
            label = localizedString(if (s.webHoldProvider == "apple") "mobile.login_signin_apple" else "mobile.login_signin_google"),
            tag = SetupTags.PROVIDER_SIGNIN_WEB,
            onClick = { env.vm.startHeldSignIn(env.openBrowser) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (h.phase == HeldSignInPhase.WAITING) {
            StepNote(localizedString("auth.browser_signin.waiting"))
            if (!h.browserOpened && h.url != null) {
                StepNote(localizedString("auth.browser_signin.no_browser", mapOf("url" to h.url)))
            }
        }
        if (h.phase == HeldSignInPhase.FAILED) {
            ErrorLine(heldReason(h.reasonId), tag = SetupTags.SIGNIN_ERROR)
        }
        if (mark != null) ErrorLine(mark, tag = SetupTags.SIGNIN_MISSING)
    }
}

/** A held sign-in's end, in the client's words: the node's `auth.oauth.hold_*` ids are English on the wire. */
@Composable
private fun heldReason(id: String?): String {
    val key = when {
        id == null -> "mobile.setup_you_signin_failed"
        id.startsWith("auth.oauth.") -> "mobile." + id.replace('.', '_')
        else -> id
    }
    // The client's own sentence first; else the server's id, which the bundle carries under its own name (every
    // emitted id has an entry, check_localization_sync's server-id-coverage); else the general line. The first live
    // held sign-in (0.6.8) hit auth.oauth.flow_expired, which has no mobile.* sentence, and fell to the general line.
    for (k in listOfNotNull(key, id?.takeIf { it != key })) {
        val v = localizedString(k)
        if (v != k && v.isNotBlank()) return v
    }
    return localizedString("mobile.setup_you_signin_failed")
}

@Composable
private fun NameField(s: SetupUiState, env: SetupEnv, prefilledFrom: String?) {
    Field(
        tag = SetupTags.NAME,
        label = localizedString("mobile.setup_you_name"),
        value = s.changes.name,
        onValueChange = { env.vm.setName(it) },
        hint = if (s.namePrefilled && prefilledFrom != null) {
            localizedString("mobile.setup_you_name_prefilled", mapOf("provider" to prefilledFrom))
        } else localizedString("mobile.setup_you_name_hint"),
    )
}

@Composable
private fun LocalForm(s: SetupUiState, env: SetupEnv) {
    val local = s.changes.signIn as? SignInChoice.Local ?: SignInChoice.Local()
    fun set(f: (SignInChoice.Local) -> SignInChoice.Local) = env.vm.edit { c ->
        c.copy(signIn = f(c.signIn as? SignInChoice.Local ?: SignInChoice.Local()))
    }
    NameField(s, env, prefilledFrom = null)
    Field(
        tag = SetupTags.USERNAME,
        label = localizedString("mobile.setup_you_username"),
        value = local.username,
        onValueChange = { v -> set { it.copy(username = v.trim()) } },
        hint = localizedString("mobile.setup_you_username_hint"),
    )
    Field(
        tag = SetupTags.PASSWORD,
        label = localizedString("mobile.setup_you_password"),
        value = local.password,
        onValueChange = { v -> set { it.copy(password = v) } },
        password = true,
        hint = localizedString("mobile.setup_you_password_hint"),
    )
    Field(
        tag = SetupTags.CONFIRM,
        label = localizedString("mobile.setup_you_confirm"),
        value = local.confirm,
        onValueChange = { v -> set { it.copy(confirm = v) } },
        password = true,
        error = if (local.confirm.isNotEmpty() && local.confirm.length >= local.password.length && local.confirm != local.password) {
            localizedString("mobile.setup_missing_password_mismatch")
        } else null,
    )
}

/** "Already use CIRIS on another device?": this device joins the CIRIS ID the person has. */
@Composable
private fun AddDeviceStep(s: SetupUiState, env: SetupEnv) {
    val vm = env.vm
    val a = s.addDevice
    SetupStep(
        s = s, env = env, tag = SetupTags.STEP_YOU,
        eyebrow = localizedString("mobile.setup_you_eyebrow"),
        title = localizedString("mobile.setup_join_title"),
        lead = localizedString("mobile.setup_join_lead"),
        missing = firstMissing(s, YOU_ORDER),
        hero = true,
    ) {
        val mark = rememberStepMark(SetupTags.CONTACT)
        Column(Modifier.fillMaxWidth().stepAnswer(SetupTags.CONTACT).testable(SetupTags.CONTACT), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AddThisDeviceSection(
                state = a,
                deviceName = s.changes.deviceName,
                onDeviceName = { v -> vm.edit { it.copy(deviceName = v) } },
                onContact = { vm.setAddDeviceContact(it) },
                onSend = { vm.sendAddDeviceRequest() },
                onAskCancel = { vm.askCancelAddDevice() },
                onConfirmCancel = { vm.confirmCancelAddDevice() },
                onDismissCancel = { vm.dismissCancelAddDevice() },
            )
            if (mark != null) ErrorLine(mark, tag = SetupTags.CONTACT_MISSING)
        }
        StepNote(localizedString("mobile.setup_join_now"))
        Column {
            if (a.pathLocked) StepNote(localizedString("mobile.setup_path_locked"))
            SecondaryLink(localizedString("mobile.setup_join_new_instead"), SetupTags.NEW_ID, enabled = !a.pathLocked) {
                vm.chooseIdentityPath(IdentityPath.NEW)
            }
        }
    }
}

internal fun providerName(provider: String?): String = when (provider?.lowercase()) {
    "apple" -> "Apple"
    "google" -> "Google"
    null -> "Apple/Google"
    else -> provider.replaceFirstChar { it.uppercase() }
}
