package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.QrCameraPreview
import ai.ciris.mobile.shared.platform.QrScanEvent
import ai.ciris.mobile.shared.platform.QrScanState
import ai.ciris.mobile.shared.platform.messageKey
import ai.ciris.mobile.shared.platform.on
import ai.ciris.mobile.shared.platform.qrScanInitial
import ai.ciris.mobile.shared.platform.rememberQrScanPlatform
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * PRIMITIVE · QrScanAction — "scan it instead of pasting it", placed BESIDE a
 * [CirisTextField] paste field, never in place of one.
 *
 * [onScanned] should be the SAME handler the paste field feeds, so a scan and
 * a paste are one path: the test server drives that path by `/input` on the
 * field, and a device that cannot scan loses a shortcut, not the flow.
 *
 * Every state is visible and says what it is (platform/QrScanner.kt holds the
 * machine): a scan button; the permission prompt; a live preview with a stop
 * button; permission refused — its own sentence, and a retry for after the
 * person changes it in Settings; the camera failing; and, where there is no
 * camera to scan with (the web, a desktop without one), one sentence saying to
 * paste instead, with no button to press.
 *
 * Tags, all under [tag]: `[tag]` the scan / retry button, `[tag]_cancel`,
 * `[tag]_status` the sentence (its text is the sentence, for `/tree`),
 * `[tag]_preview` the camera.
 */
@Composable
fun QrScanAction(
    onScanned: (String) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    /**
     * The sentence's tag. `[tag]_status` unless the caller names it, which a screen whose card claims the
     * sentence does: the card gate reads tags from the screen's own file, and a name built in here is one
     * it cannot see (CIRISClient#415).
     */
    statusTag: String = "${tag}_status",
    /**
     * Whether this device can scan, SETTLED BEFORE THE SCREEN OPENED (CSD-005 `camera`, CIRISConstitution#282 ruling
     * 1): given, the control asks the platform nothing when it is composed or tapped, and starts from this. Null is
     * today's behaviour: the control asks the platform itself (CSD-005 gap `camera-asked-inside-the-card`).
     */
    settled: ai.ciris.mobile.shared.platform.QrCameraAccess? = null,
    /** With [settled]: the person answered the permission prompt, so access is now this. The caller owns what follows. */
    onAccess: (ai.ciris.mobile.shared.platform.QrCameraAccess) -> Unit = {},
) {
    val platform = rememberQrScanPlatform()
    var state by remember(platform) {
        mutableStateOf(if (settled != null) qrScanInitial(settled) else qrScanInitial(platform.access()))
    }
    // What is known of access since: the settled value, then the person's own answer to the prompt.
    var known by remember(platform) { mutableStateOf(settled) }
    val latestOnAccess by rememberUpdatedState(onAccess)
    val latestOnScanned by rememberUpdatedState(onScanned)
    val t = CirisTheme.tokens
    val type = CirisTheme.type

    if (state == QrScanState.Asking) {
        LaunchedEffect(Unit) {
            platform.requestAccess { granted ->
                state = state.on(QrScanEvent.PermissionResult(granted))
                if (settled != null) {
                    val now = if (granted) ai.ciris.mobile.shared.platform.QrCameraAccess.Granted
                    else ai.ciris.mobile.shared.platform.QrCameraAccess.Denied
                    known = now
                    latestOnAccess(now)
                }
            }
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val s = state
        s.messageKey()?.let { key ->
            val sentence = localizedString(key)
            val warns = s == QrScanState.PermissionDenied || s == QrScanState.CameraFailed
            Text(
                sentence,
                style = type.body,
                color = if (warns) t.danger else t.dim,
                modifier = Modifier.testable(statusTag, sentence),
            )
        }
        when (s) {
            QrScanState.Idle, QrScanState.PermissionDenied, QrScanState.CameraFailed -> CirisTextButton(
                label = localizedString(if (s == QrScanState.Idle) "mobile.qr_scan_button" else "mobile.qr_scan_retry"),
                tag = tag,
                onClick = { state = state.on(QrScanEvent.Tap(known ?: platform.access())) },
            )
            QrScanState.Asking -> Unit
            QrScanState.Scanning -> {
                QrCameraPreview(
                    onScanned = { text ->
                        state = state.on(QrScanEvent.Scanned)
                        latestOnScanned(text)
                    },
                    onFailed = { state = state.on(QrScanEvent.CameraFailed) },
                    modifier = Modifier
                        .size(PREVIEW_SIDE)
                        .clip(CirisShape.card)
                        .border(CirisShape.hairlineWidth, t.hairlineStrong, CirisShape.card)
                        .testable("${tag}_preview"),
                )
                CirisTextButton(
                    label = localizedString("mobile.qr_scan_cancel"),
                    tag = "${tag}_cancel",
                    onClick = { state = state.on(QrScanEvent.Cancel) },
                )
            }
            is QrScanState.Unavailable -> Unit // the sentence is the whole of it
        }
    }
}

private val PREVIEW_SIDE = 240.dp
