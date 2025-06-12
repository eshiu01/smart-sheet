package com.example.ble_test

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.material3.Switch       // or androidx.compose.material.Switch if you’re on M2
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.geometry.Size



@Composable
fun SampleHeatmapScreen(
    rawCounts: List<Int>,               // length = 1 600
    onNextFrame: () -> Unit             // lambda to call when “Next” is pressed
) {
    // State for whether we are in 2D or 3D view
    var is3D by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1) Top row: toggle 2D/3D + Next Frame
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("2D", fontSize = 18.sp)
            Switch(
                modifier = Modifier.padding(horizontal = 8.dp),
                checked = is3D,
                onCheckedChange = { is3D = it }
            )
            Text("3D", fontSize = 18.sp)

            Spacer(modifier = Modifier.weight(1f))

            // “Next Frame” button (call onNextFrame if CSV has more rows)
            Button(onClick = { onNextFrame() }) {
                Text("Next Frame")
            }
        }

        HorizontalDivider(color = Color.LightGray, thickness = 1.dp)


        // 2) The visualization area (fills the rest of the screen)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            if (!is3D) {
                // 2D Mode: re‐use your existing MatrixGrid (just feed rawCounts as the data)
                MatrixGrid(heatmapData = rawCounts
                    .map { it as Int? }   // make each element nullable
                    .toTypedArray()       // turn List<Int?> into Array<Int?>
                )
            } else {
                // 3D Mode: call a new composable that draws “bars” or a simple perspective surface
                ThreeDHeatmap(heatmapData = rawCounts)
            }
        }
    }
}


@Composable
fun ThreeDHeatmap(
    heatmapData: List<Int>    // length must be exactly 1600
) {
    // Convert raw counts to a 2D array [row][col] if you prefer:
    val grid2D: List<List<Int>> = List(40) { row ->
        heatmapData.slice(row * 40 until row * 40 + 40)
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        // We want some padding on all sides so bars don't touch the edge
        val paddingPx = 16.dp.toPx()
        val canvasWidth = size.width - (paddingPx * 2)
        val canvasHeight = size.height - (paddingPx * 2)

        // Each “cell” is a 4% × 4% block of the canvas (since 40×40)
        val cellWidth = canvasWidth / 40f
        val cellDepth = canvasWidth / 40f   // same as cellWidth, for “square footprint”

        // Y-axis “zero baseline” is at bottom of canvas
        val zeroY = paddingPx + canvasHeight

        // Find the maximum raw value to scale heights
        val maxRaw = (heatmapData.maxOrNull() ?: 1).toFloat()

        for (row in 0 until 40) {
            for (col in 0 until 40) {
                val rawValue = grid2D[row][col].toFloat()

                // Proportional height:
                //   (rawValue / maxRaw) * (some fraction of canvasHeight)
                val heightPx = (rawValue / maxRaw) * (canvasHeight * 0.8f)

                // Compute the top‐left X,Y for this cell’s vertical bar
                val x = paddingPx + col * cellWidth
                val barLeft = x
                val barRight = x + cellWidth * 0.8f   // leave a tiny gap between columns
                val barBottom = zeroY - row * (cellDepth * 0.2f)  // stagger with slight offset to mimic perspective
                val barTop = barBottom - heightPx

                // Color can be based on rawValue / maxRaw
                val fraction = rawValue / maxRaw
                val barColor = lerp(Color.Blue, Color.Red, fraction)

                drawRect(
                    color = barColor,
                    topLeft = Offset(barLeft, barTop),
                    size = Size(barRight - barLeft, heightPx)
                )
            }
        }
    }
}

// Helper function to linearly interpolate between two colors
fun lerp(start: Color, end: Color, fraction: Float): Color {
    return Color(
        red = (start.red + (end.red - start.red) * fraction),
        green = (start.green + (end.green - start.green) * fraction),
        blue = (start.blue + (end.blue - start.blue) * fraction),
        alpha = 1f
    )
}

