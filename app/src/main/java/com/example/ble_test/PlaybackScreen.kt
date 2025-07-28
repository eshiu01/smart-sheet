package com.example.ble_test.ui

import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ble_test.HeatmapView
import com.example.ble_test.HistoryViewModel
import com.example.ble_test.MainActivity.Companion.COLS
import com.example.ble_test.MainActivity.Companion.ROWS
import com.example.ble_test.GradientBar
import com.example.ble_test.GradientLabels


@Composable
fun PlaybackControls(
    current: Int,
    total:   Int,
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onSeek: (Int) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        IconButton(onClick = onPlayPause) {
            Text(if (isPlaying) "⏸" else "▶️")
        }
        Slider(
            value        = current.toFloat(),
            onValueChange= { onSeek(it.toInt()) },
            valueRange   = 0f..(maxOf(0, total - 1)).toFloat(),
            modifier     = Modifier.weight(1f)
        )
        Text(
            text = "${current + 1} / $total",
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}


@Composable
fun PlaybackScreen(
    historyViewModel: HistoryViewModel = viewModel()
) {
    val frames by historyViewModel.frames.collectAsState()
    val timestamps by historyViewModel.timestamps.collectAsState()

    var currentFrame by remember { mutableStateOf(0) }
    var isPlaying   by remember { mutableStateOf(false) }
    var speed       by remember { mutableStateOf(1f) }
    var is3D        by remember { mutableStateOf(false) }

    // Auto-play coroutine
    LaunchedEffect(isPlaying, speed) {
        while (isPlaying && frames.isNotEmpty()) {
            delay((1000 / speed).toLong())
            currentFrame = (currentFrame + 1).coerceAtMost(frames.lastIndex)
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        // 1) Play/Pause + Slider + Frame count
        PlaybackControls(
            current     = currentFrame,
            total       = frames.size,
            isPlaying   = isPlaying,
            onPlayPause = { isPlaying = !isPlaying },
            onSeek      = { currentFrame = it }
        )

        // 2) Speed buttons
        Row(
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(onClick = { speed = (speed / 2f).coerceAtLeast(0.25f) }) {
                Text("½×")
            }
            Spacer(Modifier.width(24.dp))
            IconButton(onClick = { speed *= 2f }) {
                Text("2×")
            }
        }

        Spacer(Modifier.height(8.dp))

        // 3) Timestamp
        Text(
            text = timestamps.getOrNull(currentFrame) ?: "",
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Spacer(Modifier.height(8.dp))

        // 4) Debug log (optional)
        LaunchedEffect(currentFrame) {
            frames.getOrNull(currentFrame)?.let { data ->
                val nonNull = data.count { it != null }
                val sample  = data.take(5)
                Log.d("PlaybackData", "Frame $currentFrame: nonNull=$nonNull, sample=$sample")
            }
        }

        Spacer(Modifier.height(8.dp))

        // 5) The shared HeatmapView
        val frameArray: Array<Int?> =
            frames.getOrNull(currentFrame)
            // correctly typed fallback if null:
                ?: arrayOfNulls<Int?>(ROWS * COLS)

        // 5) Shared heatmap view
        HeatmapView(
//            frameData     = frameArray,
            frameData = frames.getOrNull(currentFrame) ?: Array(ROWS * COLS) { null },
            rows          = ROWS,
            cols          = COLS,
            modifier      = Modifier
                .height(360.dp)
                .fillMaxWidth(),
            initialMode3D = is3D
        )
        Spacer(modifier = Modifier.height(8.dp))

        GradientBar()
        Spacer(Modifier.height(10.dp))
        GradientLabels()

    }
}
