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
import kotlinx.coroutines.tasks.await
import java.io.File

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
    fun loadCloudForDate(date: LocalDate, context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val prefix = date.format(DateTimeFormatter.BASIC_ISO_DATE)  // “20250717”
            val storageRef = Firebase.storage.reference.child("sensor_uploads")

            // 1) list only the files for our date
            val listResult = storageRef.listAll().await()  // you can use .await() from ktx coroutines
            Log.d("HistoryVM", "listAll found ${listResult.items.size} total items")

            val refsForDate = listResult.items
                .filter { it.name.startsWith("sensorData_$prefix") }
                .sortedBy { it.name }
            Log.d("HistoryVM", "after filter, ${refsForDate.size} files for $date")


            val reader = HeatmapCsvReader(context)
            val allFrames = mutableListOf<Array<Int?>>()
            val allTimestamps = mutableListOf<String>()

            for (fileRef in refsForDate) {
                Log.d("HistoryVM", "→ downloading ${fileRef.name}")
                // 2) download each CSV into a temp file
                val tmp = File(context.cacheDir, fileRef.name)
                fileRef.getFile(tmp).await()

                // 3) read and transform
                val rows = reader.loadSampleHeatmapDataFromFile(tmp)
                Log.d("HistoryVM", "${fileRef.name} has ${rows.size} rows (1 baseline + ${rows.size - 1} frames)")

                val baseline = rows.firstOrNull() ?: continue
                rows.drop(1).forEach { row ->
                    val frame = Array(ROWS*COLS) { i ->
                        val b = baseline.getOrNull(i) ?: 0
                        val s = row.getOrNull(i) ?: 0
                        if (b != 0) (((b - s).toDouble()/b) * SCALING_FACTOR_PPM).toInt() else null
                    }
                    allFrames += frame
                    allTimestamps += fileRef.name
                }
                tmp.delete()
            }

            Log.d("HistoryVM", "parsed total ${allFrames.size} frames")
            // 4) publish into your flows
            _frames.value = allFrames
            _timestamps.value = allTimestamps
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
