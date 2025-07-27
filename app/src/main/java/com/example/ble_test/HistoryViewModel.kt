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
//                rows.drop(1).forEach { row ->
                rows.drop(1).forEachIndexed { frameIndex, row ->
                    if (frameIndex == 0) {
                        Log.d("PlaybackDebug",
                            "B[0..5]=${baseline.take(6)}  R[0..5]=${row.take(6)}  scale=$SCALING_FACTOR_PPM.toFloat()")
                    }
                    // 1) Compute normalized deltas (Int?[]) using our shared helper
                    val deltas = HeatmapDataHelper.computeDeltas(
                        raw      = row,
                        baseline = baseline,
                        scale    = SCALING_FACTOR_PPM.toFloat()
                    )

                    // 2) Apply Gaussian smoothing so playback matches live view
                    val smoothFrame = HeatmapDataHelper.smooth(
                        deltas = deltas,
                        rows   = ROWS,
                        cols   = COLS,
                        sigma  = 1f
                    )

                    val values = smoothFrame.filterNotNull()
                    Log.d(
                        "PlaybackFrame",
                        "frame $frameIndex: min=${values.minOrNull()} max=${values.maxOrNull()}"
                    )
                    Log.d(
                        "PlaybackFrame",
                        "frame $frameIndex: nonNull=${smoothFrame.count { it != null }}"
                                        )


                    allFrames     += smoothFrame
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
