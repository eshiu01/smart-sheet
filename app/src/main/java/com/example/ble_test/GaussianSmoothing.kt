// GaussianSmoothing.kt
package com.example.ble_test

import kotlin.math.ceil
import kotlin.math.exp

/**
 * Builds a normalized 2D Gaussian kernel for the given sigma.
 * Returns Pair(kernel: Array<FloatArray>, radius: Int).
 */
fun makeGaussianKernel(sigma: Float): Pair<Array<FloatArray>, Int> {
    val r = ceil(3 * sigma).toInt()
    val size = 2 * r + 1
    val kernel = Array(size) { FloatArray(size) }
    var sum = 0f

    for (dy in -r..r) {
        for (dx in -r..r) {
            val exponent = -(dx * dx + dy * dy) / (2 * sigma * sigma)
            val w = exp(exponent)
            kernel[dy + r][dx + r] = w //In a Gaussian, the weight at offset (dx,dy) is proportional to e^(..)
            sum += w
        }
    }

    // Normalize so sum of weights = 1
    for (y in 0 until size) {
        for (x in 0 until size) {
            kernel[y][x] /= sum
        }
    }

    return Pair(kernel, r)
}

/**
 * Convolves a flat pressure array with a Gaussian kernel.
 *
 * @param data     Flat array of size width*height (Int? here means null→0).
 * @param width    Number of columns.
 * @param height   Number of rows.
 * @param sigma    Standard deviation of Gaussian.
 * @return         A new Array<Float?> of smoothed values.
 */
fun gaussianSmooth(
    data: Array<Int?>,
    width: Int,
    height: Int,
    sigma: Float
): Array<Float?> {
    val (kernel, r) = makeGaussianKernel(sigma)
    val out = Array<Float?>(data.size) { null }

    for (y in 0 until height) {
        for (x in 0 until width) {
            var acc = 0f
            var wsum = 0f

            for (ky in -r..r) {
                for (kx in -r..r) {
                    val yy = y + ky
                    val xx = x + kx
                    if (yy in 0 until height && xx in 0 until width) {
                        val v = data[yy * width + xx]?.toFloat() ?: 0f // If there’s an integer at that cell, you get its Float value. • If there’s null (no reading), you get 0.0f.
                        val w = kernel[ky + r][kx + r]
                        acc += v * w //gathers up value×weight contributions from all valid neighbors.
                        wsum += w
                    }
                }
            }
            out[y * width + x] = if (wsum > 0f) acc / wsum else 0f //Normalize by wsum to ensure the result is a proper weighted average
        }
    }

    return out
}
