package com.example.ble_test.ui

import android.util.Log
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.zIndex



@Composable
fun HeatmapSwitcher(
    data: List<Int?>,
    is3D: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // 1) Create a single WebView, only once
    val plotWebView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
    }

    // 2) Whenever `data` changes, rebuild & reload the HTML
    LaunchedEffect(data) {
        Log.d("HeatmapSwitcher", "Loading HTML for ${data.size} cells")
        // build jsonZ exactly as you did before (or with your mmHg conversion)
        val slope = 129.5
        val zMmHg = data.chunked(40)
            .map { row ->
                JSONArray(row.map { ppm -> (ppm ?: 0).toDouble() / slope })
            }
            .let { JSONArray(it) } //glues 40 separate JSONArray objects together into a single 2-D JSON structure
            .toString()
        // 2) Load your HTML & replace __DATA_Z__ with the mmHg JSON
        val html = withContext(Dispatchers.IO) {
            context.assets
                .open("heatmap3d.html")
                .bufferedReader()
                .use { it.readText() }
                .replace("__DATA_Z__", zMmHg)
        }
        // 3) Finally hand it off to the WebView
        plotWebView.loadDataWithBaseURL(
            /* baseUrl = */ null,
            /* data    = */ html,
            /* mime    = */ "text/html",
            /* encoding= */ "utf-8",
            /* historyUrl= */ null
        )
    }

    // 3) Cross-fade between 2D & 3D
    val alpha3D by animateFloatAsState(if (is3D) 1f else 0f) //fully opaque for 3D
    val alpha2D by animateFloatAsState(if (is3D) 0f else 1f)

    Box(modifier = modifier.fillMaxSize()) {
        // 3D WebView
        AndroidView(
            factory = { plotWebView },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = alpha3D }
                .zIndex(if (is3D) 1f else 0f)   // ← bring WebView to front in 3D mode
                            )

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
