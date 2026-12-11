package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A five-step first run built from the first-run parts and nothing else: the
 * preview's subject, and a worked example for whoever assembles the real one.
 * The words are sample words (test code), not the shipped wording.
 */
internal object Sample {
    const val FLOW = "step_first_run_setup"
    const val AGE = "opt_first_run_you_age"
    const val NAME = "input_first_run_you_name"
    const val USERNAME = "input_first_run_you_username"
    const val PASSWORD = "input_first_run_you_password"
    const val CONFIRM = "input_first_run_you_confirm"
    const val SIGNIN = "opt_first_run_secure_signin"
    const val ADVANCED_SECURE = "btn_first_run_secure_advanced"
    const val DEVICE = "input_first_run_secure_device"
    const val HARDWARE = "opt_first_run_secure_hardware"
    const val VISIBLE = "opt_first_run_private_visible"
    const val ADVANCED_PRIVATE = "btn_first_run_private_advanced"
    const val ASSISTANT = "opt_first_run_agent_want"
    const val PROVIDER = "opt_first_run_agent_provider"
    const val KEY = "input_first_run_agent_key"
    const val TRACES = "opt_first_run_agent_traces"
    const val REVIEW = "row_first_run_review"
    const val APPLY = "row_first_run_apply"
    val STEPS = listOf("you", "secure", "private", "agent", "review")
}

@Composable
internal fun SampleWizard(
    start: String = "you",
    applying: Boolean = false,
    steps: List<String> = Sample.STEPS,
    onFinish: () -> Unit = {},
    prefill: Boolean = false,
) {
    var step by remember { mutableStateOf(start) }
    var name by remember { mutableStateOf(if (prefill) "Ada Lovelace" else "") }
    var username by remember { mutableStateOf(if (prefill) "ada" else "") }
    var password by remember { mutableStateOf(if (prefill) "correct horse" else "") }
    var confirm by remember { mutableStateOf(if (prefill) "correct horse" else "") }
    var age by remember { mutableStateOf<String?>(if (prefill) "adult" else null) }
    var signIn by remember { mutableStateOf<Boolean?>(false) }
    var device by remember { mutableStateOf("Mac mini") }
    var hardware by remember { mutableStateOf<Boolean?>(false) }
    var visible by remember { mutableStateOf<String?>("visible") }
    var hideActive by remember { mutableStateOf<Boolean?>(false) }
    var assistant by remember { mutableStateOf<Boolean?>(true) }
    var provider by remember { mutableStateOf<String?>("own") }
    var key by remember { mutableStateOf("") }
    var traces by remember { mutableStateOf<Boolean?>(null) }

    val i = steps.indexOf(step)
    val back: (() -> Unit)? = if (i > 0) ({ step = steps[i - 1] }) else null
    val next: () -> Unit = { if (i < steps.size - 1) step = steps[i + 1] else onFinish() }

    when (step) {
        "you" -> StepFlow(
            tag = Sample.FLOW, steps = steps, current = step,
            eyebrow = "Welcome to CIRIS", title = "Tell us about yourself",
            lead = "This sets up your CIRIS ID on this device. Nothing is sent until the last step.",
            onNext = next, onBack = back,
            missing = when {
                age == null -> StepMissing(Sample.AGE, "Choose one to continue.")
                name.isBlank() -> StepMissing(Sample.NAME, "Add your name to continue.")
                else -> null
            },
            hero = { SchoolBand() },
        ) {
            Choice(
                tag = Sample.AGE,
                question = "How old are you?",
                options = listOf(
                    ChoiceOption("adult", "18 or older"),
                    ChoiceOption("minor", "Under 18", cost = "A parent or guardian is asked to look after this account with you."),
                ),
                selected = age,
                onSelect = { age = it },
            )
            Field(tag = Sample.NAME, label = "Your name", value = name, onValueChange = { name = it }, hint = "Shown to people you connect with.")
            Field(tag = Sample.USERNAME, label = "Username", value = username, onValueChange = { username = it })
            Field(tag = Sample.PASSWORD, label = "Password", value = password, onValueChange = { password = it }, password = true, hint = "At least 8 characters.")
            Field(
                tag = Sample.CONFIRM, label = "Confirm password", value = confirm, onValueChange = { confirm = it }, password = true,
                error = if (confirm.isNotEmpty() && confirm != password) "The two passwords differ." else null,
            )
            Column(Modifier.offset(x = (-12).dp)) {
                CirisTextButton("Already use CIRIS on another device?", tag = "btn_first_run_you_add_device", onClick = {})
            }
        }
        "secure" -> StepFlow(
            tag = Sample.FLOW, steps = steps, current = step,
            eyebrow = "Secure", title = "Keep this device yours",
            lead = "Choose how this device asks who you are.",
            onNext = next, onBack = back,
        ) {
            ChoiceYesNo(
                tag = Sample.SIGNIN, question = "Require sign-in every time", value = signIn, onChange = { signIn = it },
                detail = "Off, this phone opens straight to CIRIS once you have unlocked it.",
            )
            Disclosure(tag = Sample.ADVANCED_SECURE, summary = "Device name: $device · no hardware key") {
                Field(tag = Sample.DEVICE, label = "Device name", value = device, onValueChange = { device = it })
                ChoiceYesNo(
                    tag = Sample.HARDWARE, question = "Use a hardware key or load an existing identity from storage",
                    value = hardware, onChange = { hardware = it },
                    detail = "You choose the key on the last step.",
                )
            }
        }
        "private" -> StepFlow(
            tag = Sample.FLOW, steps = steps, current = step,
            eyebrow = "Private", title = "Who can find you",
            onNext = next, onBack = back,
        ) {
            Choice(
                tag = Sample.VISIBLE,
                question = "Can people on the network find this device?",
                options = listOf(
                    ChoiceOption(
                        "visible", "Yes, visible to the network", recommended = true,
                        cost = "You get help and updates from the network; others can see that this device exists.",
                    ),
                    ChoiceOption(
                        "hidden", "No, keep it to myself",
                        cost = "Nobody can find this device, and the network cannot help it.",
                    ),
                ),
                selected = visible,
                onSelect = { visible = it },
            )
            Disclosure(tag = Sample.ADVANCED_PRIVATE, summary = "Shown when active · no location") {
                ChoiceYesNo(
                    tag = "opt_first_run_private_hide_active", question = "Hide when I'm active",
                    value = hideActive, onChange = { hideActive = it },
                )
            }
        }
        "agent" -> StepFlow(
            tag = Sample.FLOW, steps = steps, current = step,
            eyebrow = "Your agent · optional", title = "Want an AI assistant?",
            onNext = next, onBack = back,
            missing = if (assistant == true && traces == null) StepMissing(Sample.TRACES, "Choose yes or no to continue.") else null,
        ) {
            ChoiceYesNo(tag = Sample.ASSISTANT, question = "Set up an assistant now", value = assistant, onChange = { assistant = it })
            if (assistant == true) {
                Choice(
                    tag = Sample.PROVIDER,
                    question = "Where it thinks",
                    options = listOf(
                        ChoiceOption(
                            "hosted", "CIRIS hosted",
                            unavailable = "Needs sign-in with Apple or Google; you set up with a username.",
                        ),
                        ChoiceOption("own", "My own provider", cost = "Bring a key from a provider you already use."),
                    ),
                    selected = provider,
                    onSelect = { provider = it },
                )
                Field(tag = Sample.KEY, label = "API key", value = key, onValueChange = { key = it }, password = true, optional = true)
                ChoiceYesNo(
                    tag = Sample.TRACES, question = "Share its traces?", value = traces, onChange = { traces = it },
                    detail = "Helps others check how agents reason. You can stop at any time.",
                )
            }
        }
        else -> StepFlow(
            tag = Sample.FLOW, steps = steps, current = step,
            eyebrow = "Review", title = if (applying) "Setting up" else "Ready when you are",
            lead = if (applying) null else "Check your answers. Nothing is sent until you press Apply.",
            onNext = next, onBack = if (applying) null else back,
            nextLabel = "Apply", showNext = !applying,
            hero = { SchoolBand() },
        ) {
            if (!applying) {
                Column {
                    ReviewLine(Sample.REVIEW, "name", "Name", name.ifBlank { "Ada Lovelace" }, onChange = { step = "you" })
                    ReviewLine(Sample.REVIEW, "signin", "Sign-in", if (signIn == true) "Every time" else "Once, then stays open", onChange = { step = "secure" })
                    ReviewLine(Sample.REVIEW, "visible", "Visible to the network", if (visible == "hidden") "No" else "Yes", onChange = { step = "private" })
                    ReviewLine(Sample.REVIEW, "agent", "Assistant", if (assistant == true) "Your own provider" else "None", onChange = { step = "agent" }, divider = false)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ApplyLine(Sample.APPLY, "identity", "Create your CIRIS ID", ApplyStatus.Done, onRetry = null)
                    ApplyLine(Sample.APPLY, "claim", "Make this device yours", ApplyStatus.Done, onRetry = null)
                    ApplyLine(Sample.APPLY, "session", "Sign you in", ApplyStatus.Working, onRetry = null)
                    ApplyLine(Sample.APPLY, "visibility", "Set who can find you", ApplyStatus.Failed("The node did not answer in time."), onRetry = {})
                    ApplyLine(Sample.APPLY, "agent", "Set up your assistant", ApplyStatus.Waiting, onRetry = null)
                }
                Text("You can leave this screen open; it moves on when the node confirms.", style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
