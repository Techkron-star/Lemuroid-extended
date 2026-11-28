package com.swordfish.lemuroid.app.mobile.shared.compose.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

@Composable
fun AppTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    // Retain Racoon's visual identity instead of overriding it with wallpaper colors.
    MaterialTheme(
        colorScheme = if (darkTheme) NebulaMini.dark else NebulaMini.light,
        shapes = NebulaMini.shapes,
        content = content,
    )
}
