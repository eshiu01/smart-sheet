package com.example.ble_test

import kotlin.math.roundToInt
import com.example.ble_test.MainActivity.Companion.SCALING_FACTOR_PPM

object HeatmapDataHelper {
    /** Compute raw %‑delta from baseline (null if baseline==0) */
    fun computeDeltas(
        raw:      List<Int>,
        baseline: List<Int>,
        scale:    Float = SCALING_FACTOR_PPM.toFloat()
    ): Array<Int?> = Array(raw.size) { i ->
        val b = baseline[i]
        if (b == 0) null
        else ((((raw[i] - b) / b.toFloat()) * scale).roundToInt())
    }

    /** Apply gaussian blur to a sparse Int?[] */
    fun smooth(
        deltas: Array<Int?>,
        rows:   Int,
        cols:   Int,
        sigma:  Float = 1.0f
    ): Array<Int?> {
//        val filled  = deltas.map { it ?: 0 }
//        val blurred = gaussianSmooth(filled, cols, rows, sigma)
        val blurred: Array<Float?> = gaussianSmooth(deltas, cols, rows, sigma)
        return blurred.map { it?.roundToInt() }.toTypedArray()
    }
}