package com.example.ble_test

import android.content.Context
import android.os.Environment
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ble_test.MainActivity.Companion.COLS
import com.example.ble_test.MainActivity.Companion.ROWS
import com.example.ble_test.MainActivity.Companion.SCALING_FACTOR_PPM
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import com.google.firebase.ktx.Firebase
import com.google.firebase.storage.ktx.storage

class HistoryViewModel : ViewModel() {
    // --- 1) Available dates scanned from Downloads ---
    private val _availableDates = MutableStateFlow<Set<LocalDate>>(emptySet())
    val availableDates: StateFlow<Set<LocalDate>> = _availableDates

    fun scanCloudFolder() {
        // 1) Reference your “sensor_uploads” folder in Firebase Storage
        val storageRef = Firebase.storage.reference.child("sensor_uploads")

        // 2) Asynchronously list all files under that folder
        storageRef.listAll()
            .addOnSuccessListener { listResult ->
                // 3) Parse yyyyMMdd out of filenames like "sensorData_20250717_142530.csv"
                val dates = listResult.items
                    .mapNotNull { ref ->
                        ref.name
                            .removePrefix("sensorData_")
                            .take(8)
                            .runCatching {
                                LocalDate.parse(this, DateTimeFormatter.BASIC_ISO_DATE)
                            }.getOrNull()
                    }
                    .toSet()

                // 4) Publish to your StateFlow
                _availableDates.value = dates
            }
            .addOnFailureListener { e ->
                Log.e("HistoryViewModel", "Cloud scan failed", e)
            }
    }
//    fun scanLogFolder(context: Context) {
//        viewModelScope.launch(Dispatchers.IO) {
//            val downloads = Environment
//                .getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
//            val dates = downloads.listFiles { f ->
//                f.name.startsWith("sensorData_") && f.extension == "csv"
//            }!!.mapNotNull { file ->
//                file.name
//                    .drop("sensorData_".length)
//                    .take(8)
//                    .runCatching {
//                        LocalDate.parse(this, DateTimeFormatter.BASIC_ISO_DATE)
//                    }.getOrNull()
//            }.toSet()
//            _availableDates.value = dates
//        }
//    }

    // --- 2) Frames + timestamps for playback ---
    private val _frames = MutableStateFlow<List<Array<Int?>>>(emptyList())
    val frames: StateFlow<List<Array<Int?>>> = _frames

    private val _timestamps = MutableStateFlow<List<String>>(emptyList())
    val timestamps: StateFlow<List<String>> = _timestamps

    /**
     * Load *all* data rows (multi-frame) from each CSV file of the given date.
     */
    fun loadForDate(date: LocalDate, context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val downloads = Environment
                .getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val files = downloads.listFiles { f ->
                f.name.startsWith(date.format(DateTimeFormatter.BASIC_ISO_DATE))
            }?.sorted() ?: emptyList()

            val csvReader = HeatmapCsvReader(context)
            // Flatten: each data row across all files becomes one frame
            val loadedFrames = files.flatMap { file ->
                val rows: List<List<Int>> = csvReader.loadSampleHeatmapDataFromFile(file)
                val baseline = rows.firstOrNull() ?: return@flatMap emptyList()
                rows.drop(1).map { row ->
                    Array(ROWS * COLS) { idx ->
                        val b = baseline.getOrNull(idx) ?: 0
                        val s = row.getOrNull(idx) ?: 0
                        if (b != 0) (((b - s).toDouble() / b) * SCALING_FACTOR_PPM).toInt() else null
                    }
                }
            }

            _frames.value = loadedFrames
            _timestamps.value = files.flatMap { file ->
                // Repeat filename for each frame from that file
                List(csvReader.loadSampleHeatmapDataFromFile(file).size - 1) { file.name }
            }
        }
    }
}

//package com.example.ble_test
//
//import android.content.Context
//import android.os.Environment
//import androidx.lifecycle.ViewModel
//import androidx.lifecycle.viewModelScope
//import com.example.ble_test.MainActivity.Companion.COLS
//import com.example.ble_test.MainActivity.Companion.ROWS
//import com.example.ble_test.MainActivity.Companion.SCALING_FACTOR_PPM
//import kotlinx.coroutines.Dispatchers
//import kotlinx.coroutines.flow.MutableStateFlow
//import kotlinx.coroutines.flow.StateFlow
//import kotlinx.coroutines.launch
//import java.time.LocalDate
//import java.time.format.DateTimeFormatter
//
//class HistoryViewModel : ViewModel() {
//    private val _availableDates = MutableStateFlow<Set<LocalDate>>(emptySet())
//    val availableDates: StateFlow<Set<LocalDate>> = _availableDates
//
//    fun scanLogFolder(context: Context) {
//        viewModelScope.launch(Dispatchers.IO) {
//            val downloads = Environment
//                .getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
//            val dates = downloads.listFiles { f ->
//                f.name.startsWith("sensorData_") && f.extension=="csv"
//            }!!.mapNotNull { file ->
//                // parse “sensorData_yyyyMMdd_HHmmss.csv”
//                file.name.drop("sensorData_".length).take(8).runCatching {
//                    LocalDate.parse(this, DateTimeFormatter.BASIC_ISO_DATE)
//                }.getOrNull()
//            }.toSet()
//            _availableDates.value = dates
//        }
//    }
//
//    // --- 2) Frames + timestamps for the selected date
//    private val _frames = MutableStateFlow<List<Array<Int?>>>(emptyList())
//    val frames: StateFlow<List<Array<Int?>>> = _frames
//
//    private val _timestamps = MutableStateFlow<List<String>>(emptyList())
//    val timestamps: StateFlow<List<String>> = _timestamps
//
//    /**
//     * Load all the CSV files for a given date (yyyyMMdd)
//     * into a list of heatmap-frames, plus a list of their filenames.
//     */
//    fun loadForDate(date: LocalDate, context: Context) {
//        viewModelScope.launch(Dispatchers.IO) {
//            val downloads = Environment
//                .getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
//            val files = downloads.listFiles { f ->
//                f.name.startsWith(date.format(DateTimeFormatter.BASIC_ISO_DATE))
//            }?.sorted() ?: emptyList()
//
//            val csvReader = HeatmapCsvReader(context)
//            // for each file, parse into your Array<Int?> frame
//            val loadedFrames = files.map { file ->
//                val rows: List<List<Int>> = csvReader.loadSampleHeatmapDataFromFile(file)
//                // Drop the baseline row, then map each List<Int> to your Array<Int?>:
//                rows.drop(1).map { row ->
//                    Array(ROWS * COLS) { idx ->
//                        val b = rows.first().getOrNull(idx) ?: 0
//                        val s = row.getOrNull(idx) ?: 0
//                        if (b != 0) (((b - s).toDouble() / b) * SCALING_FACTOR_PPM).toInt() else null
//                    }
//                }.first() // or accumulate all frames if you want multi-frame playback
//            }
//
//            _frames.value = loadedFrames
//            _timestamps.value = files.map { it.name }
//        }
//    }
//}
//
//
