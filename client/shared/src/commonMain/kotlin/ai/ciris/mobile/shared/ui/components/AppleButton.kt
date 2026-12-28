package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.appleButtonPicture
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.theme.AppleColours
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Sign in with Apple on a Mac, over the browser. What is seen is Apple's own button, drawn by macOS ([appleButtonPicture]), of the
 * size of the sign-ins beside it: white where the ground is dark or strong in colour, else black, as Apple asks. App Review refused
 * a plain button of ours once (Guideline 4). Until it is drawn its place is empty in its colour; where the system can't draw it,
 * nobody is offered it ([ai.ciris.mobile.shared.platform.appleButtonIsDrawn]). Its words are in the language of the Mac.
 */
@Composable
fun AppleButton(tag: String, white: Boolean, corner: Dp, modifier: Modifier = Modifier, height: Dp = 48.dp, onClick: () -> Unit) {
    val says = localizedString("mobile.login_signin_apple")
    BoxWithConstraints(
        modifier.height(height).clip(RoundedCornerShape(corner)).testableClickable(tag, says) { onClick() }.semantics { role = Role.Button; contentDescription = says },
    ) {
        val density = LocalDensity.current
        // Drawn finer than the screen: the control lays itself out to any size, and stays sharp on every display.
        val finer = maxOf(1f, 2f / density.density)
        val wide = constraints.maxWidth; val high = constraints.maxHeight
        val round = with(density) { corner.toPx() }
        val picture by produceState<ImageBitmap?>(null, wide, high, white) { value = appleButtonPicture((wide * finer).toInt(), (high * finer).toInt(), (round * finer).toInt(), white) }
        val p = picture
        if (p != null) Image(p, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        else Box(Modifier.fillMaxSize().background(if (white) AppleColours.white else AppleColours.black))
    }
}
