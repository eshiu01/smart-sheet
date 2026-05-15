package com.example.ble_test

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


    val darkRed = Color(0xFF790606)  // Dark Red
    val red = Color(0xFFFF0000)      // Red
    val orange = Color(0xFFFFA500)   // Orange
    val yellow = Color(0xFFFAD200)   // Yellow
    val green = Color(0xFF00E209)    // Green
    val blue = Color(0xFF0074C9)     // Blue
    val lightBlue = Color(0xFF1FBCFF) // Light Blue
    val white = Color(0xFFFFFFFF)    // White


    fun interpolateColor(colorStart: Color, colorEnd: Color, fraction: Float): Color {
        val r = colorStart.red + (colorEnd.red - colorStart.red) * fraction
        val g = colorStart.green + (colorEnd.green - colorStart.green) * fraction
        val b = colorStart.blue + (colorEnd.blue - colorStart.blue) * fraction
        val a = colorStart.alpha + (colorEnd.alpha - colorStart.alpha) * fraction
        return Color(r, g, b, a)
    }

//    fun mapValueToColor(value: Int?): Color {
//        if (value == null) return Color.White
//
//        // Define range boundaries, using relative change in sensor value
//        // value = int[(sensorData- BaselineData)/ BaselineData *10e6]
//        val slope = 129.5
//        val maxp = 400 //mmHg
//
//        val whiteStart =  (slope*maxp*0.03).toInt() //~below 3% 1554
//        val lightBlueStart = (slope*maxp*0.15).toInt()
//        val blueStart = (slope*maxp*0.3).toInt()
//        val greenStart = (slope*maxp*0.45).toInt()
//        val yellowStart = (slope*maxp*0.6).toInt()
//        val orangeStart = (slope*maxp*0.75).toInt()
//        val redStart = (slope*maxp*0.9).toInt()
//        val darkRedStart = (slope*maxp*1.0).toInt()
//
//        return when {
//            value < whiteStart -> white
//            value in whiteStart until lightBlueStart -> {
//                val fraction = (value - whiteStart) / (lightBlueStart - whiteStart).toFloat()
//                interpolateColor(white, lightBlue, fraction)
//            }
//            value in lightBlueStart until blueStart -> {
//                val fraction = (value - lightBlueStart) / (blueStart - lightBlueStart).toFloat()
//                interpolateColor(lightBlue, blue, fraction)
//            }
//            value in blueStart until greenStart -> {
//                val fraction = (value - blueStart) / (greenStart - blueStart).toFloat()
//                interpolateColor(blue, green, fraction)
//            }
//            value in greenStart until yellowStart -> {
//                val fraction = (value - greenStart) / (yellowStart - greenStart).toFloat()
//                interpolateColor(green, yellow, fraction)
//            }
//            value in yellowStart until orangeStart -> {
//                val fraction = (value - yellowStart) / (orangeStart - yellowStart).toFloat()
//                interpolateColor(yellow, orange, fraction)
//            }
//            value in orangeStart until redStart -> {
//                val fraction = (value - orangeStart) / (redStart - orangeStart).toFloat()
//                interpolateColor(orange, red, fraction)
//            }
//            value in redStart until darkRedStart -> {
//                val fraction = (value - redStart) / (darkRedStart - redStart).toFloat()
//                interpolateColor(red, darkRed, fraction)
//            }
//            else -> darkRed
//        }
//    }
fun mapValueToColor(value: Int?): Color {
    if (value == null || value < 30) return Color.White  // ✅ cut off everything <30mmHg

    val mmHg = value.coerceIn(30, 200)

    return when (mmHg) {
//        in 0..5 -> interpolateColor(white, lightBlue, mmHg / 5f)
//        in 6..15 -> interpolateColor(lightBlue, blue, (mmHg - 5) / 10f)
//        in 16..25 -> interpolateColor(blue, green, (mmHg - 15) / 10f)
//        in 26..40 -> interpolateColor(green, yellow, (mmHg - 25) / 15f)
//        in 41..60 -> interpolateColor(yellow, orange, (mmHg - 40) / 20f)
//        in 61..80 -> interpolateColor(orange, red, (mmHg - 60) / 20f)
//        in 81..100 -> interpolateColor(red, darkRed, (mmHg - 80) / 20f)
//        else -> darkRed

        in 30..60 -> interpolateColor(lightBlue, blue, (mmHg - 30) / 30f)
        in 61..90 -> interpolateColor(blue, green, (mmHg - 60) / 30f)
        in 91..120 -> interpolateColor(green, yellow, (mmHg - 90) / 30f)
        in 121..150 -> interpolateColor(yellow, orange, (mmHg - 120) / 30f)
        in 151..180 -> interpolateColor(orange, red, (mmHg - 150) / 30f)
        in 181..200 -> interpolateColor(red, darkRed, (mmHg - 180) / 20f)
        else -> darkRed
    }
}



    @Composable
    fun GradientBar() {
        Box(
            modifier = Modifier
                .requiredHeight(height = 15.dp)
                .padding(horizontal = 15.dp) // Left and right padding
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape = RoundedCornerShape(5.dp))
                    .background(
                        brush = Brush.linearGradient(
                            0f to Color(0xFFFFFFFF),
                            0.15f to Color(0xFF1FBCFF),
                            0.30f to Color(0xFF0074C9),
                            0.45f to Color(0xFF00E209),
                            0.60f to Color(0xFFFFEB3B),
                            0.75f to Color(0xFFFF5722),
                            0.90f to Color(0xFFFF0000),
                            1f to Color(0xFF790606),
                        )
                    )
            )
        }
    }

    @Composable
    fun GradientLabels() {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp), //left and right padding
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
//            Text("0", fontSize = 10.sp)
//            Text("20", fontSize = 10.sp)
//            Text("40", fontSize = 10.sp)
//            Text("60", fontSize = 10.sp)
//            Text("80", fontSize = 10.sp)
//            Text("100+", fontSize = 10.sp)
            Text("0", fontSize = 10.sp)
            Text("40", fontSize = 10.sp)
            Text("80", fontSize = 10.sp)
            Text("120", fontSize = 10.sp)
            Text("160", fontSize = 10.sp)
            Text("200+", fontSize = 10.sp)

        }
    }