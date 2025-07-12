// CloudStorageHelper.kt
package com.example.ble_test

import android.net.Uri
import java.io.File
import com.google.firebase.ktx.Firebase
import com.google.firebase.storage.ktx.storage

object CloudStorageHelper {
    private val storage = Firebase.storage
    /** Uploads a file to “sensor_uploads/<filename>” */
    fun uploadCsv(file: File, onSuccess: ()->Unit = {}, onFailure:(Exception)->Unit = {}) {
        val uri = Uri.fromFile(file)
        val ref = storage.reference.child("sensor_uploads/${file.name}")
        ref.putFile(uri)
            .addOnSuccessListener { onSuccess() }
            .addOnFailureListener { e -> onFailure(e) }
    }
}
