// HeatmapCsvReader.kt
package com.example.ble_test

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Reads “Centre_sensorData.csv” from assets and returns
 * a List<List<Int>> where each inner list is exactly 1 600 raw counts.
 */
class HeatmapCsvReader(private val context: Context) {

    fun loadSampleHeatmapData(): List<List<Int>> {
        val result = mutableListOf<List<Int>>()
        val assetFileName = "Centre_sensorData.csv"

        context.assets.open(assetFileName).use { inputStream ->
            BufferedReader(InputStreamReader(inputStream)).use { reader ->
                // Discard header
                reader.readLine() ?: return result

                reader.lineSequence().forEach { line ->
                    val tokens = line.split(",")
                    if (tokens.size != 1602) return@forEach

                    // Drop tokens[0], tokens[1], keep tokens[2..1601]
                    val rawCountsOnly = tokens.slice(2 until tokens.size)
                    val rowInts = rawCountsOnly.map { it.toIntOrNull() ?: 0 }
                    if (rowInts.size == 1600) {
                        result.add(rowInts)
                    }
                }
            }
        }
        return result
    }
}
