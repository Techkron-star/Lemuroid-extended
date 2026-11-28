package com.swordfish.lemuroid.app.mobile.shared.compose.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Lightweight visual design system. No frame loop, blur, shader or GPU effects. */
object NebulaMini {
    val dark = darkColorScheme(
        primary = Color(0xFFFF6B80), onPrimary = Color(0xFF310009),
        primaryContainer = Color(0xFF702032), onPrimaryContainer = Color(0xFFFFDFE4),
        secondary = Color(0xFFE4ACBA), onSecondary = Color(0xFF43252E),
        secondaryContainer = Color(0xFF4C2837), onSecondaryContainer = Color(0xFFFFD9E3),
        tertiary = Color(0xFFCBB8FF), onTertiary = Color(0xFF34205B),
        tertiaryContainer = Color(0xFF49356D), onTertiaryContainer = Color(0xFFECE1FF),
        background = Color(0xFF100C12), onBackground = Color(0xFFF5E9EF),
        surface = Color(0xFF18121B), onSurface = Color(0xFFF5E9EF),
        surfaceVariant = Color(0xFF302530), onSurfaceVariant = Color(0xFFD9C5D0),
        outline = Color(0xFF9E8394), outlineVariant = Color(0xFF4E3949),
        surfaceTint = Color(0xFFFF6B80), inverseSurface = Color(0xFFF5E9EF),
        inverseOnSurface = Color(0xFF30232D), inversePrimary = Color(0xFFAA173B),
    )

    val light = lightColorScheme(
        primary = Color(0xFFAA173B), onPrimary = Color.White,
        primaryContainer = Color(0xFFFFD9E2), onPrimaryContainer = Color(0xFF410015),
        secondary = Color(0xFF795260), onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFD9E3), onSecondaryContainer = Color(0xFF2F1420),
        tertiary = Color(0xFF64518E), onTertiary = Color.White,
        background = Color(0xFFFFF8FB), onBackground = Color(0xFF251B23),
        surface = Color(0xFFFFF8FB), onSurface = Color(0xFF251B23),
        surfaceVariant = Color(0xFFF2DFE8), onSurfaceVariant = Color(0xFF51414C),
        outline = Color(0xFF826D7B), outlineVariant = Color(0xFFD7C2CE),
        surfaceTint = Color(0xFFAA173B), inverseSurface = Color(0xFF372A35),
        inverseOnSurface = Color(0xFFFCEAF4), inversePrimary = Color(0xFFFFA9BB),
    )

    val shapes = Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(30.dp),
    )

    val libraryBackdrop = Brush.verticalGradient(
        0f to Color(0xFF100C12),
        0.48f to Color(0xFF1C111E),
        1f to Color(0xFF300D1B),
    )
}
