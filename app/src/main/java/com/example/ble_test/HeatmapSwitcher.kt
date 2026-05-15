package com.example.ble_test.ui

import android.util.Log
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex



@Composable
fun HeatmapSwitcher(
    data: List<Int?>,
    is3D: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // 1) Create a single WebView, only once
//    val plotWebView = remember {
//        WebView(context).apply {
//            settings.javaScriptEnabled = true
//            layoutParams = ViewGroup.LayoutParams(
//                ViewGroup.LayoutParams.MATCH_PARENT,
//                ViewGroup.LayoutParams.MATCH_PARENT
//            )
//        }
//    }
//    val plotWebView = WebView(context).apply {
//        settings.javaScriptEnabled = true
//        layoutParams = ViewGroup.LayoutParams(
//            ViewGroup.LayoutParams.MATCH_PARENT,
//            ViewGroup.LayoutParams.MATCH_PARENT
//        )
//    }


    // 2) Whenever `data` changes, rebuild & reload the HTML
//    LaunchedEffect(data) {
//        Log.d("HeatmapSwitcher", "Loading HTML for ${data.size} cells")
//        // build jsonZ exactly as you did before (or with your mmHg conversion)
//        val slope = 129.5
//        val zMmHg = data.chunked(40)
//            .map { row ->
//                JSONArray(row.map { ppm -> (ppm ?: 0).toDouble() / slope })
//            }
//            .let { JSONArray(it) } //glues 40 separate JSONArray objects together into a single 2-D JSON structure
//            .toString()
//        // 2) Load your HTML & replace __DATA_Z__ with the mmHg JSON
//        val html = withContext(Dispatchers.IO) {
//            context.assets
//                .open("heatmap3d.html")
//                .bufferedReader()
//                .use { it.readText() }
//                .replace("__DATA_Z__", zMmHg)
//        }
//        // 3) Finally hand it off to the WebView
////        plotWebView.loadDataWithBaseURL(
////            /* baseUrl = */ null,
////            /* data    = */ html,
////            /* mime    = */ "text/html",
////            /* encoding= */ "utf-8",
////            /* historyUrl= */ null
////        )
////        try {
////            plotWebView.loadDataWithBaseURL(
////                null,
////                html,
////                "text/html",
////                "utf-8",
////                null
////            )
////        } catch (e: Exception) {
////            Log.e("HeatmapSwitcher", "WebView load failed", e)
////        }
//
//    }

    // 3) Cross-fade between 2D & 3D
    val alpha3D by animateFloatAsState(if (is3D) 1f else 0f) //fully opaque for 3D
    val alpha2D by animateFloatAsState(if (is3D) 0f else 1f)

    Box(modifier = modifier.fillMaxSize()) {
        // 3D WebView
//        if (is3D) {
//            Box(
//                modifier = Modifier
//                    .fillMaxSize()
//                    .graphicsLayer { alpha = alpha3D }
//                    .zIndex(1f),
//                contentAlignment = Alignment.Center
//            ) {
//                Text("3D view placeholder", color = androidx.compose.ui.graphics.Color.White)
//            }
//        }

        var webView: WebView? = null  // <- hold for disposal

        AndroidView(
            factory = {
                WebView(it).apply {
                    settings.javaScriptEnabled = true
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }.also {
                    webView = it // save reference
                }
            },
            update = { view ->
                try {
                    val slope = 129.5
//                    val chunkedData = if (data.size == 1600) data.chunked(40) else List(40) { List(40) { 0.0 } }
                    val chunkedData = if (data.size == 1600) {
                        data.map { v -> if ((v ?: 0) < 30) 0 else v } // filter values <30
                            .chunked(40)
                    } else {
                        List(40) { List(40) { 0.0 } }
                    }

                    val maxVal = data.maxOfOrNull { it ?: 0 } ?: 0
                    Log.d("HeatmapSwitcher", "💡 Max raw input: $maxVal")

                    Log.d("HeatmapSwitcher", "🔥 Raw input sample: ${data.take(10)}")

                    val autoSlope = if (maxVal > 1000) slope else 1.0

                    val zMmHg = chunkedData
                        .map { JSONArray(it.map { ppm -> (ppm ?: 0).toDouble() / autoSlope }) }
                        .let { JSONArray(it) }
                        .toString()
//                    val zMmHg = chunkedData
//                        .map { JSONArray(it.map { ppm -> (ppm ?: 0).toDouble() / slope }) }
//                        .let { JSONArray(it) }
//                        .toString()

                    val html = context.assets
                        .open("heatmap3d.html")
                        .bufferedReader()
                        .use { it.readText() }
                        .replace("__DATA_Z__", zMmHg)

                    view.loadDataWithBaseURL(
                        null,
                        html,
                        "text/html",
                        "utf-8",
                        null
                    )
                } catch (e: Exception) {
                    Log.e("HeatmapSwitcher", "WebView load failed", e)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = alpha3D }
                .zIndex(if (is3D) 1f else 0f)
        )

        DisposableEffect(Unit) {
            onDispose {
                Log.d("HeatmapSwitcher", "Disposing WebView manually")
                webView?.destroy()
                webView = null
            }
        }


//        AndroidView(
//            factory = { plotWebView },
//            modifier = Modifier
//                .fillMaxSize()
//                .graphicsLayer { alpha = alpha3D }
//                .zIndex(if (is3D) 1f else 0f)   // ← bring WebView to front in 3D mode
//                            )

        // 2D Compose MatrixGrid
        MatrixGrid(
            heatmapData = data.toTypedArray(), //convert the List<Int?> into an Array<Int?> so it matches MatrixGrid’s parameter signature
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = alpha2D }
                .zIndex(if (is3D) 0f else 1f)   // ← keep MatrixGrid above in 2D mode
            //Elements with a higher zIndex value are drawn after (i.e. on top of) those with a lower one
                            )
    }

}
