// HeatmapCsvReader.kt
package com.example.ble_test

import android.content.Context
import com.example.ble_test.MainActivity.Companion.ROWS
import com.example.ble_test.MainActivity.Companion.COLS
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

/**
 * Reads “Centre_sensorData.csv” from assets and returns
 * a List<List<Int>> where each inner list is exactly 1 600 raw counts.
 */
class HeatmapCsvReader(private val context: Context) {

    fun loadSampleHeatmapData(): List<List<Int>> {
        val result = mutableListOf<List<Int>>()
//        val assetFileName = "Centre_sensorData.csv"
        val assetFileName = "150K Instron.csv"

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
    /**
     * Reads the given CSV file from storage and returns
     * a List<List<Int>>, where each inner list is one 1 600-element frame.
     */
    fun loadSampleHeatmapDataFromFile(file: File): List<List<Int>> {
        val result = mutableListOf<List<Int>>()
        // you may not have a header in these device-generated files;
        // if you do, call reader.readLine() once to skip it.
        file.bufferedReader().use { reader ->
            // Optional: skip the first line if it's a header
            // reader.readLine()
            reader.lineSequence().forEach { line ->
                val tokens = line.split(",")
                if (tokens.size < 1602) return@forEach
                // Drop the first two columns, keep the 1 600 data points
                val rawCountsOnly = tokens.slice(2 until 2 + ROWS * COLS)
                val rowInts = rawCountsOnly.map { it.trim().toIntOrNull() ?: 0 }
                if (rowInts.size == ROWS * COLS) {
                    result.add(rowInts)
                }
            }
        }
        return result
    }
}

