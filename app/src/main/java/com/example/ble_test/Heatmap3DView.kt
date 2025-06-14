package com.example.ble_test.ui

import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray

@Composable
fun Heatmap3DView(
    data: Array<Int?>,
    modifier: Modifier = Modifier
) {
    val zData: List<List<Int>> = remember(data) {
        List(40) { row ->
            List(40) { col ->
                data.getOrNull(row * 40 + col) ?: 0
            }
        }
    }

    val jsonZ = remember(zData) {
        JSONArray(zData.map { JSONArray(it) }).toString()
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                val html = ctx.assets.open("heatmap3d.html").bufferedReader().use { it.readText() }
                    .replace("__DATA_Z__", jsonZ)
                loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
            }
        },
        modifier = modifier
    )
}
