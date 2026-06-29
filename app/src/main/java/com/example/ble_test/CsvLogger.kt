package com.example.ble_test

import android.content.Context
import java.io.BufferedWriter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.io.FileWriter
import java.io.IOException
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Environment
import java.io.OutputStream
import java.io.OutputStreamWriter

// CsvLogger.kt
class CsvLogger(private val context: Context) {
    // private var csvFile: File? = null
    private var bufferedWriter: BufferedWriter? = null
    private var isFileOpen = false
    private var lastTimeStamp: Long = System.currentTimeMillis()

    private var outputStream: OutputStream? = null

//    fun startLogging() {
//        val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
//        val currentTime = dateFormat.format(Date())
//        val csvFileName = "sensorData_$currentTime.csv"
//        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
//        val file = File(downloadsDir, csvFileName)
//
//        try {
//            if (!file.exists()) file.createNewFile()
//            csvFile = file
//            bufferedWriter = BufferedWriter(FileWriter(file, true))
//            isFileOpen = true
//
//            val headerRow = "Timestamp,Time Interval (s)," + (0..1599).joinToString(",") { "Index$it" }
//            bufferedWriter?.apply {
//                append(headerRow)
//                newLine()
//                flush()
//            }
//        } catch (e: IOException) {
//            Log.e("CsvLogger", "Failed to create file: ${e.message}")
//        }
//    }

    fun startLogging() {

        if (isFileOpen) return

        lastTimeStamp = System.currentTimeMillis()

        val dateFormat =
            SimpleDateFormat(
                "yyyyMMdd_HHmmss",
                Locale.getDefault()
            )

        val currentTime =
            dateFormat.format(Date())

        val fileName =
            "sensorData_$currentTime.csv"

        val values = ContentValues().apply {
            put(
                MediaStore.MediaColumns.DISPLAY_NAME,
                fileName
            )

            put(
                MediaStore.MediaColumns.MIME_TYPE,
                "text/csv"
            )

            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOCUMENTS +
                        "/SmartSheet"
            )
        }

        val uri =
            context.contentResolver.insert(
                MediaStore.Files.getContentUri("external"),
                values
            )

        if (uri != null) {

            outputStream =
                context.contentResolver.openOutputStream(uri)

            if (outputStream == null) {
                Log.e("CsvLogger", "Failed to open output stream.")
                return
            }

            bufferedWriter =
                BufferedWriter(
                    OutputStreamWriter(outputStream!!)
                )

            isFileOpen = true

            val headerRow =
                "Timestamp,Time Interval (s)," +
                        (0..1599)
                            .joinToString(",") {
                                "Index$it"
                            }

            bufferedWriter?.apply {
                append(headerRow)
                newLine()
                flush()
            }

            Log.d(
                "CsvLogger",
                "File created successfully."
            )
        } else {
            Log.e("CsvLogger", "Failed to create MediaStore file.")
        }
    }

//    fun stopLogging() {
//        try {
//            // 1. close the file’s writer
//            bufferedWriter?.close()
//            isFileOpen = false
//            csvFile?.let { file ->
//                CloudStorageHelper.uploadCsv(file,
//                    onSuccess = {
//                        Log.d("CsvLogger","✔ Upload succeeded for ${file.name}")
//                        // file.delete()
//                    },
//                    onFailure = { e ->
//                        Log.e("CsvLogger","✖ Upload failed: $e")
//                    }
//                )
//            }
//
//        } catch (e: IOException) {
//            Log.e("CsvLogger", "Error closing file: ${e.message}")
//        }
//    }

    fun stopLogging() {
        try {
            bufferedWriter?.close()
            outputStream?.close()

            // isFileOpen = false
            isFileOpen = false
            bufferedWriter = null
            outputStream = null

            Log.d(
                "CsvLogger",
                "File saved successfully."
            )

        } catch (e: IOException) {
            Log.e(
                "CsvLogger",
                e.message ?: ""
            )
        }
    }

    @Synchronized
    fun logSensorData(sensorData: Array<UInt?>) {
        if (!isFileOpen) return

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val currentTime = System.currentTimeMillis()
                val interval = (currentTime - lastTimeStamp) / 1000.0
                lastTimeStamp = currentTime

                val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date(currentTime))
                val intervalStr = String.format(Locale.getDefault(), "%.4f", interval)

                val row = "$time,$intervalStr," +
                        sensorData.joinToString(",") { (it ?: "0u").toString() }

                bufferedWriter?.apply {
                    append(row)
                    newLine()
                    flush()
                }
            } catch (e: IOException) {
                Log.e("CsvLogger", "Error writing data: ${e.message}")
            }
        }
    }
}
