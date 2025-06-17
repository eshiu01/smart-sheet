package com.example.ble_test.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ble_test.mapValueToColor

@Composable
fun MatrixGrid(heatmapData: Array<Int?>,
               modifier: Modifier = Modifier
               ) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        for (column in 0 until 40) {
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                for (row in 0 until 40) {
                    val index = row * 40 + column
                    val value = heatmapData.getOrNull(index)
                    val color = mapValueToColor(value)
                    MatrixCell(color)
                }
            }
        }
    }
}

@Composable
fun MatrixCell(color: Color) {
    Box(
        modifier = Modifier
            .size(8.dp)
            .background(color)
            .border(0.5.dp, Color(0xFF808080))
    )
}
