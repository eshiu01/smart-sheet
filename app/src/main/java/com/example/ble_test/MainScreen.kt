package com.example.ble_test.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ble_test.isCapturingBaseline
import android.util.Log
// where is heat map reading csv file from playback rn but just want real time data
@Composable
fun MainContent(
    connectionStatus: String,
    isCollectingData: Boolean,
    onConnectClick: () -> Unit,
    onToggleDataCollection: () -> Unit,
    onResetClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
//        Text(
//            text = "SmartSheet App V2",
//            fontSize = 18.sp,
//            fontWeight = FontWeight.Bold,
//            modifier = Modifier.padding(bottom = 10.dp, top = 40.dp)
//        )
        Text(
            text = "Connection Status: $connectionStatus",
            fontSize = 14.sp,
            modifier = Modifier.padding(bottom = 20.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            CustomButton(text = "Baseline") {
                isCapturingBaseline = true
                Log.d("Baseline Capture", "Baseline started")
            }
            CustomButton(text = "Scan", onClick = onConnectClick)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            CustomButton(
                text = if (isCollectingData) "Saving Data" else "Save Data",
                onClick = onToggleDataCollection
            )
            CustomButton(text = "Reset", onClick = onResetClick)
        }
    }
}

@Composable
fun CustomButton(text: String, onClick: () -> Unit = {}) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF164a7e)),
        modifier = Modifier.size(150.dp, 45.dp)
    ) {
        Text(text = text, color = Color.White)
    }
}
