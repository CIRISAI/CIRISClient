package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.PhotoPickerDialog
import ai.ciris.mobile.shared.platform.PickedPhoto
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.photosCanBePicked
import ai.ciris.mobile.shared.platform.whole
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.viewmodels.ChosenPhoto
import ai.ciris.mobile.shared.viewmodels.PHOTOS_AT_ONCE
import ai.ciris.mobile.shared.viewmodels.PhotosToSend
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch

/**
 * What "Photo" at a field does (CSD-091 section 2.6), for the chat and for Notes to self: the system's picker, and what was picked is
 * chosen in [toSend], which stands over the field ([ChatPhotosStrip]). Null where no photo can go: [copies] is false on a node that
 * makes no copies of pictures, and nobody would see one.
 */
@Composable
internal fun photoPick(toSend: PhotosToSend?, copies: Boolean): (() -> Unit)? {
    var picking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (toSend != null) PhotoPickerDialog(
        show = picking, atMost = PHOTOS_AT_ONCE,
        onPicked = { photos, unread -> picking = false; toSend.choose(photos, unread) }, onDismiss = { picking = false },
    )
    if (toSend == null || !copies || !photosCanBePicked) return null
    return {
        // A file armed by `/inject-file` stands in for the picker on this one press, as in Files; only a test-mode server arms one.
        val armed = if (TestAutomation.isEnabled()) TestAutomationState.takeArmedDriveFile() else null
        if (armed == null) picking = true
        else scope.launch { toSend.choose(listOf(PickedPhoto(armed.name, armed.whole())), 0) }
    }
}

/** While photos wait for the choice how to send them, the field's own Send is away. */
@Composable
internal fun photosWait(toSend: PhotosToSend?): Boolean = toSend?.photos.readOr(emptyList()).any { it.state == ChosenPhoto.State.Chosen }
