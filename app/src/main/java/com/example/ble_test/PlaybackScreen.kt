package com.example.ble_test.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ble_test.HistoryViewModel

@Composable
fun PlaybackScreen(
    historyViewModel: HistoryViewModel = viewModel()
) {
    val frames by historyViewModel.frames.collectAsState()
    val timestamps by historyViewModel.timestamps.collectAsState()

    var currentFrame by remember { mutableStateOf(0) }
    var isPlaying   by remember { mutableStateOf(false) }
    var speed       by remember { mutableStateOf(1f) }

    // Auto-play coroutine
    LaunchedEffect(isPlaying, speed) {
        while (isPlaying && frames.isNotEmpty()) {
            delay((1000 / speed).toLong())
            currentFrame = (currentFrame + 1).coerceAtMost(frames.lastIndex)
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        // 1) Slider
        Slider(
            value = currentFrame.toFloat(),
            onValueChange = { currentFrame = it.toInt() },
            valueRange = 0f..frames.lastIndex.coerceAtLeast(0).toFloat(),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        // 2) Play/Pause + speed
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = { isPlaying = !isPlaying }) {
                Text(if (isPlaying) "⏸" else "▶️")
            }
            Row {
                IconButton(onClick = { speed = (speed / 2f).coerceAtLeast(0.25f) }) { Text("½×") }
                IconButton(onClick = { speed *= 2f }) { Text("2×") }
            }
        }

        Spacer(Modifier.height(4.dp))

        // 3) Timestamp
        Text(text = timestamps.getOrNull(currentFrame) ?: "")

        Spacer(Modifier.height(8.dp))

        // 4) Your heatmap display
        HeatmapSwitcher(
            data = frames.getOrNull(currentFrame)?.toList() ?: emptyList(),
            is3D = false,
            modifier = Modifier
                .height(360.dp)
                .fillMaxWidth()
        )
    }
}
