package com.example.ble_test

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.TabRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import com.example.ble_test.ui.HeatmapSwitcher
import com.example.ble_test.ui.MatrixGrid
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue



@Composable
fun HeatmapView(
    frameData: Array<Int?>,
    rows: Int,
    cols: Int,
    modifier: Modifier = Modifier,
    initialMode3D: Boolean = false
) {
    var show3D by remember { mutableStateOf(initialMode3D) }
    Column(modifier) {
        TabRow(selectedTabIndex = if (show3D) 1 else 0) {
            Tab(
                text     = { Text("2D") },
                selected = !show3D,
                onClick  = { show3D = false }
            )
            Tab(
                text     = { Text("3D") },
                selected = show3D,
                onClick  = { show3D = true }
            )
        }
        if (show3D) {
            HeatmapSwitcher(
                data     = frameData.toList(),
                is3D     = show3D,
                modifier = Modifier
                    .fillMaxSize()
            )
        } else {
            MatrixGrid(
                heatmapData = frameData,
                modifier    = Modifier
                    .fillMaxSize()
            )

        }
    }
}
