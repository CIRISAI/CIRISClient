package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.AgentCondition
import ai.ciris.mobile.shared.models.AgentConditions
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * THE NOTICE (CSD-146), in the destinations shell's place under the top bar (CSD-149 §2.1, 2): every app's shell since
 * CIRISClient#547. The old grid (`CIRIS_VARIANT_SHELL=circles`, test mode only) has no place for it.
 *
 * One kind is drawn: `notice_stop`, the owner's stop, from the agent's conditions read. A notice is present only while
 * the read says the state holds (L3): a failed read draws nothing and no "all clear". It has no order and no control
 * that puts it away, and sends no notification: the ruling leaves those open (CSD-149 §6.3, 13), so the halt and the
 * ring are not drawn here, and no read says a newer build exists (CSD-146 §2.1).
 */
object Notice {
    /** The shell's tag for the owner's stop (registry draft 7, the `notice` prefix). */
    const val NOTICE_STOP_TAG = "notice_stop"
    const val NOTICE_RESUME_TAG = "btn_notice_resume"
    const val NOTICE_NOT_RESUMED_TAG = "txt_notice_not_resumed"
    const val TEXT_KEY = "notice.stop.text"
    const val NOT_RESUMED_KEY = "notice.stop.not_resumed"
    /** "Resume", which every locale already has. */
    const val RESUME_KEY = "mobile.runtime_resume"
    /** How often the read is asked while the shell is drawn: a standing state can begin while a screen is open. */
    const val READ_EVERY_MS = 10_000L
}

/** The owner's stop, as the conditions read says it; null when nothing stops the agent. */
data class StopNotice(
    /** The agent's key reference, the resume's target; null when its engine is not up. */
    val agent: String?,
    /** The agent gives `by` to the owner's session only, so a non-null `by` is the read's word that this reader may resume. */
    val owner: Boolean,
) {
    /** Resume is offered to the owner, with a target to name (L5). */
    val canResume: Boolean get() = owner && !agent.isNullOrBlank()
}

/** A null answer (no read yet, or a failed read) and an answer that lists no owner's stop both draw nothing. */
fun stopNoticeOf(answer: AgentConditions?): StopNotice? {
    val stop = answer?.conditions?.firstOrNull { it.kind == AgentCondition.STOPPED_BY_OWNER } ?: return null
    return StopNotice(agent = answer.agent, owner = !stop.by.isNullOrBlank())
}

/** What a press of Resume can be: nothing pressed, in flight, or refused or unanswered. */
enum class ResumeState { IDLE, PENDING, NOT_RESUMED }

/**
 * One press of Resume (CSD-146 §2.2): accepted is [ResumeState.IDLE] (the read is asked again and the notice goes when
 * the stop no longer holds); refused, at the node or the agent, and no answer are [ResumeState.NOT_RESUMED].
 */
suspend fun pressResume(agent: String, resume: suspend (String) -> Unit): ResumeState =
    try {
        resume(agent); ResumeState.IDLE
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        ResumeState.NOT_RESUMED
    }

/**
 * The notice place. [read] is the conditions read (it throws on a refusal or no answer); [resume] composes and posts the
 * owner's resume for an agent (it throws when refused or unanswered). Draws nothing without an AI assistant.
 */
@Composable
internal fun NoticePlace(
    hasAgent: Boolean,
    read: suspend () -> AgentConditions,
    resume: suspend (agent: String) -> Unit,
) {
    if (!hasAgent) return
    var answer by remember { mutableStateOf<AgentConditions?>(null) }
    var resumeState by remember { mutableStateOf(ResumeState.IDLE) }
    var reread by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(reread) {
        while (true) {
            // A failed read forgets the last answer: an old "stopped" is not drawn as if it still held, and no failure is
            // drawn as "nothing holds" (L3, L11).
            answer = runCatching { read() }.getOrNull()
            delay(Notice.READ_EVERY_MS)
        }
    }
    val notice = stopNoticeOf(answer) ?: return
    StopNoticeRow(
        notice = notice,
        state = resumeState,
        onResume = {
            val agent = notice.agent ?: return@StopNoticeRow
            resumeState = ResumeState.PENDING
            scope.launch {
                resumeState = pressResume(agent, resume)
                reread++
            }
        },
    )
}

@Composable
private fun StopNoticeRow(notice: StopNotice, state: ResumeState, onResume: () -> Unit) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(CirisShape.card)
            .background(t.danger.copy(alpha = 0.10f).compositeOver(t.ground))
            .border(CirisShape.hairlineWidth, t.danger.copy(alpha = 0.45f).compositeOver(t.ground), CirisShape.card)
            .testable(Notice.NOTICE_STOP_TAG, localizedString(Notice.TEXT_KEY))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glyph(GlyphName.STOP, tint = t.danger, size = 18.dp)
            Text(localizedString(Notice.TEXT_KEY), style = type.body, color = t.ink, modifier = Modifier.weight(1f))
            if (notice.canResume) {
                val label = localizedString(Notice.RESUME_KEY)
                val enabled = state != ResumeState.PENDING
                Text(
                    label,
                    style = type.label,
                    color = t.brand,
                    modifier = Modifier
                        .clip(CirisShape.chip)
                        .border(CirisShape.hairlineWidth, t.brand, CirisShape.chip)
                        .testableClickable(Notice.NOTICE_RESUME_TAG, label) { if (enabled) onResume() }
                        .alpha(if (enabled) 1f else 0.5f)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        if (state == ResumeState.NOT_RESUMED) {
            Text(
                localizedString(Notice.NOT_RESUMED_KEY),
                style = type.label,
                color = t.danger,
                modifier = Modifier.testable(Notice.NOTICE_NOT_RESUMED_TAG),
            )
        }
    }
}
