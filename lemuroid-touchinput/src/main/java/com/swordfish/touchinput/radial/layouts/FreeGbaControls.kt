package com.swordfish.touchinput.radial.layouts

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swordfish.touchinput.radial.controls.LemuroidControlCross
import com.swordfish.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.swordfish.touchinput.radial.settings.FreeButtonPlacement
import com.swordfish.touchinput.radial.settings.FreeGbaButton
import com.swordfish.touchinput.radial.settings.TouchControllerSettingsManager
import com.swordfish.touchinput.radial.ui.LemuroidButtonForeground
import com.swordfish.touchinput.radial.ui.LemuroidControlBackground
import gg.padkit.PadKitScope
import gg.padkit.controls.ControlButton
import gg.padkit.ids.Id

// The same normalized bounds are used by the preview editor and real PadKit controls.
data class FreeButtonBounds(val left: Dp, val top: Dp, val size: Dp)

fun freeButtonBounds(p: FreeButtonPlacement, width: Dp, height: Dp): FreeButtonBounds {
    val shortSide = minOf(width, height)
    val size = shortSide * (p.size.takeIf { it.isFinite() } ?: 0.19f).coerceIn(0.10f, 0.48f)
    val x = (p.x.takeIf { it.isFinite() } ?: 0.5f).coerceIn(0f, 1f)
    val y = (p.y.takeIf { it.isFinite() } ?: 0.5f).coerceIn(0f, 1f)
    return FreeButtonBounds(
        (width * x - size / 2f).coerceIn(0.dp, (width - size).coerceAtLeast(0.dp)),
        (height * y - size / 2f).coerceIn(0.dp, (height - size).coerceAtLeast(0.dp)),
        size,
    )
}

@Composable
fun PadKitScope.FreeGbaControls(
    settings: TouchControllerSettingsManager.Settings,
    landscape: Boolean,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        for (button in FreeGbaButton.entries) {
            if (!button.visible(settings.showExtraButtons)) continue
            val placement = button.placement(settings, landscape)
            if (placement.hidden) continue
            val bounds = freeButtonBounds(placement, maxWidth, maxHeight)
            val opacity = (placement.opacity ?: settings.opacity).takeIf { it.isFinite() } ?: 1f
            val controlModifier = Modifier.absoluteOffset(bounds.left, bounds.top)
                .size(bounds.size)
                .alpha(opacity.coerceIn(0.15f, 1f))
            if (button == FreeGbaButton.DPAD) {
                LemuroidControlCross(
                    modifier = controlModifier,
                    id = Id.DiscreteDirection(ComposeTouchLayouts.MOTION_SOURCE_DPAD),
                )
            } else {
                ControlButton(
                    modifier = controlModifier,
                    id = Id.Key(requireNotNull(button.keyCode)),
                    foreground = { LemuroidButtonForeground(pressed = it, label = button.label) },
                    background = { LemuroidControlBackground() },
                )
            }
        }
    }
}
