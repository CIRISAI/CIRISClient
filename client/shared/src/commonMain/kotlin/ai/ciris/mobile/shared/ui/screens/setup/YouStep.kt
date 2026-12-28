package ai.ciris.mobile.shared.ui.screens.setup

import androidx.compose.foundation.layout.heightIn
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
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.ui.theme.LocalGround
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
import ai.ciris.mobile.shared.ui.primitives.Text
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
    // Under 18: the question, the refusal under it, and nothing else of the step. No sign-in is offered, so
    // nothing can be sent for a person first run does not go on for; answering again in place lets go of it.
    val refused = s.changes.refusedAsMinor
    LaunchedEffect(surface, s.changes.signIn, refused) {
        if (!refused && surface == SignInSurface.LOCAL && s.changes.signIn == SignInChoice.None) vm.useLocalSignIn()
    }
    val providerWord = providerName(env.providerSignIn?.provider ?: s.webHoldProviders.singleOrNull())
    val local = surface == SignInSurface.LOCAL
    SetupStep(
        s = s, env = env, tag = SetupTags.STEP_YOU,
        eyebrow = localizedString("mobile.setup_you_eyebrow"),
        title = localizedString(if (local) "mobile.setup_you_title_local" else "mobile.setup_you_title"),
        lead = localizedString("mobile.setup_you_lead"),
        missing = firstMissing(s, YOU_ORDER),
        hero = true,
    ) {
        if (s.reads.released) {
            val line = localizedString("mobile.setup_you_released")
            StepNote(line, Modifier.testable(SetupTags.RELEASED, line))
        }
        if (ageAsked(s.changes)) AgeQuestion(s, env)
        if (refused) MinorRefusal(env)

        if (!refused) when (surface) {
            SignInSurface.PROVIDER -> ProviderBlock(s, env, providerWord)
            SignInSurface.WEB -> WebHoldBlock(s, env, providerWord)
            SignInSurface.CHECKING -> StepNote(localizedString("mobile.setup_you_checking"))
            SignInSurface.LOCAL -> LocalForm(s, env)
            SignInSurface.EXTERNAL -> NameField(s, env, prefilledFrom = null)
        }

        Column {
            if (!refused && (surface == SignInSurface.PROVIDER || surface == SignInSurface.WEB) && s.changes.signIn == SignInChoice.None) {
                SecondaryLink(localizedString("mobile.setup_you_without_provider"), SetupTags.USE_LOCAL) { vm.useLocalSignIn() }
            }
            val nativeOffered = env.providerSignIn != null && s.build.nativeProviderSignIn &&
                s.reads.signin?.providers?.any { it.equals(env.providerSignIn.provider, true) } == true
            if (!refused && local && (nativeOffered || s.webHoldProvider != null)) {
                SecondaryLink(
                    localizedString("mobile.setup_you_use_provider", mapOf("provider" to providerWord)),
                    SetupTags.USE_PROVIDER,
                ) { vm.edit { it.copy(signIn = SignInChoice.None) } }
            }
            if (!refused) SecondaryLink(localizedString("mobile.setup_you_other_device"), SetupTags.ADD_DEVICE) {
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
            ChoiceOption("minor", localizedString("mobile.age_range_minor"), cost = localizedString("mobile.setup_you_age_minor_refused_cost")),
        ),
        selected = when (s.changes.age) {
            AgeAnswer.ADULT -> "adult"
            AgeAnswer.UNDER_18 -> "minor"
            null -> null
        },
        onSelect = { key ->
            env.vm.setAge(
                if (key == "adult") AgeAnswer.ADULT else AgeAnswer.UNDER_18
            )
        },
    )
}

/**
 * **Under 18: first run is refused** (Eric 2026-12-11, CIRISClient#357). A refusal, never a failure or a retry:
 * nothing on it tries again, because there is nothing to try again. It says why (the person responsible for a node or an
 * agent has to be an adult) and that nothing was created or sent, and it keeps the documentation in reach. The
 * question stays above it and may be answered again. The words are the app's own until CIRISConstitution names
 * the refusal.
 */
@Composable
private fun MinorRefusal(env: SetupEnv) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    CardShell(modifier = Modifier.stepAnswer(SetupTags.REFUSED), tag = SetupTags.REFUSED, accent = t.brand) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val title = localizedString("mobile.adult_steward_refused_title")
            Text(title, style = type.title, color = t.ink, modifier = Modifier.testable(SetupTags.REFUSED_TITLE, title))
            StepNote(localizedString("mobile.setup_you_minor_refused_body"))
            // The documentation stays in reach. Not the issue tracker: it is no place to send a child (Eric 2026-12-11).
            SecondaryLink(localizedString("mobile.help_documentation"), SetupTags.REFUSED_HELP) {
                env.openBrowser(ai.ciris.mobile.shared.ui.screens.HelpLinks.DOCS)
            }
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
 * The held browser sign-in (CIRISServer#980): a button for each provider the node can hold one of. It opens the browser on the node's sign-in, which verifies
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
        for (provider in s.webHoldProviders) {
            val start = { env.vm.startHeldSignIn(provider, env.openBrowser) }
            if (provider == "apple") ai.ciris.mobile.shared.ui.components.AppleButton(
                SetupTags.PROVIDER_SIGNIN_WEB_APPLE, white = LocalGround.current == Ground.INSTRUMENT, corner = CirisShape.inputRadius, modifier = Modifier.fillMaxWidth(), onClick = start,
            )
            else CirisButton(label = localizedString("mobile.login_signin_google"), tag = SetupTags.PROVIDER_SIGNIN_WEB, onClick = start, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
        }
        if (h.phase == HeldSignInPhase.WAITING) {
            StepNote(localizedString("auth.browser_signin.waiting", "provider", providerName(h.provider)))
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
    s.previousNameLine?.let { key ->
        val line = localizedString(key)
        val changed = key == ai.ciris.mobile.shared.auth.NAME_MAKES_NEW_ID
        Text(
            line,
            style = CirisTheme.type.body,
            color = if (changed) CirisTheme.tokens.ink else CirisTheme.tokens.dim,
            modifier = Modifier.testable(SetupTags.NAME_BEFORE, line),
        )
    }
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
