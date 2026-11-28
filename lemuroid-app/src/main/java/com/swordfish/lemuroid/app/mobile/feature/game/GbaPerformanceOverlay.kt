package com.swordfish.lemuroid.app.mobile.feature.game

import android.os.SystemClock
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.game.BaseGameScreenViewModel
import com.swordfish.libretrodroid.GLRetroView
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun GbaPerformanceOverlay(
    viewModel: BaseGameScreenViewModel,
    modifier: Modifier = Modifier,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val speed = viewModel.activeFastForwardSpeed.collectAsState().value
    var fps by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            fps = null
            val view = viewModel.retroGameView.retroGameViewFlow()
            coroutineScope {
                var frames = 0
                var start = SystemClock.elapsedRealtime()
                // FrameRendered tracks GL draw callbacks, not individual retro_run calls.
                // Do not treat the requested multiplier as a measured core speed.
                launch {
                    view.getGLRetroEvents().filterIsInstance<GLRetroView.GLRetroEvents.FrameRendered>()
                        .collect { frames++ }
                }
                while (true) {
                    delay(1000)
                    val now = SystemClock.elapsedRealtime()
                    val elapsed = (now - start).coerceAtLeast(1)
                    fps = (frames * 1000.0 / elapsed).roundToInt()
                    start = now
                    frames = 0
                }
            }
        }
    }

    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
        shape = MaterialTheme.shapes.small,
    ) {
        Text(
            stringResource(R.string.gba_performance_readout, fps?.toString() ?: "—", speed),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}
