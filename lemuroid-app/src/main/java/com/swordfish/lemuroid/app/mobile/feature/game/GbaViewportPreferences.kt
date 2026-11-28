package com.swordfish.lemuroid.app.mobile.feature.game

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.utils.android.settings.LemuroidSettingsList
import com.swordfish.lemuroid.app.utils.android.settings.indexPreferenceState

@Composable
fun GbaViewportPreferences() {
    LemuroidSettingsList(
        title = { Text(stringResource(R.string.gba_viewport_mode)) },
        items = listOf(
            stringResource(R.string.gba_viewport_fit),
            stringResource(R.string.gba_viewport_integer),
            stringResource(R.string.gba_viewport_expanded),
        ),
        state = indexPreferenceState("gba_viewport_mode_v1", "fit", listOf("fit", "integer", "expanded")),
    )
    val scales = listOf("50", "60", "70", "80", "90", "100")
    LemuroidSettingsList(
        title = { Text(stringResource(R.string.gba_viewport_scale)) },
        items = scales.map { "$it%" },
        state = indexPreferenceState("gba_viewport_scale_v1", "100", scales),
    )
}
