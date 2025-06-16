package com.example.ble_test

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.*

class BLEManager(
    private val activity: Activity,
    private val bluetoothEnablingResult: ActivityResultLauncher<Intent>
) {

    companion object {
        const val PERMISSION_REQUEST_CODE = 1
        const val SERVICE_UUID_STRING = "89248E86-48D1-43DF-B25C-5E0E3DFB858F"
        val SERVICE_UUID = ParcelUuid(UUID.fromString(SERVICE_UUID_STRING))

        // Android 12+ 需要的权限
        private val ANDROID_12_PERMS = arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT
        )
        // Android <12 需要的位置权限
        private val LEGACY_PERMS = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION
        )
    }

    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        val bluetoothManager = activity.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothManager.adapter
    }



//    private var isScanning = false
    private var bleScanner: BluetoothLeScanner? = null
    private lateinit var scanCallback: ScanCallback


    private val scanSettings = ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
        .build()

    private val nameFilter = ScanFilter.Builder()
        .setDeviceName("NS")
        .build()

    private val serviceUuidFilter = ScanFilter.Builder()
        .setServiceUuid(SERVICE_UUID)
        .build()

    // 同时应用两个过滤器：
    private val filters = listOf(nameFilter, serviceUuidFilter)


//    private val deviceNameFilter = ScanFilter.Builder()
//        .setDeviceName("NS") // Replace with your device name
//        .build()
//
//    private val filters = listOf(deviceNameFilter)


    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled ?: false


    fun showBluetoothNotSupportedDialog() {
        AlertDialog.Builder(activity)
            .setTitle("Bluetooth not supported")
            .setMessage("This device does not support Bluetooth.")
            .setCancelable(false)
            .setPositiveButton(android.R.string.ok) { _, _ -> activity.finish() }
            .show()
    }

    fun promptEnableBluetooth() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        ) return

        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
        bluetoothEnablingResult.launch(intent)
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(activity, permission) ==
                PackageManager.PERMISSION_GRANTED
    }

    fun hasRequiredBluetoothPermissions(): Boolean
    {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ANDROID_12_PERMS else LEGACY_PERMS
        return perms.all { ContextCompat.checkSelfPermission(activity, it) == PackageManager.PERMISSION_GRANTED }
    }
//    {
//        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
//            hasPermission(Manifest.permission.BLUETOOTH_SCAN) &&
//                    hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
//        } else {
//            hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
//        }
//    }

    fun requestRelevantRuntimePermissions() {
        if (hasRequiredBluetoothPermissions()) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestBluetoothPermissions()
        } else {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                PERMISSION_REQUEST_CODE
            )
        }
    }

    /** Activity 需要请求的权限数组 */
    fun requiredPermissionsList(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ANDROID_12_PERMS else LEGACY_PERMS
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun requestBluetoothPermissions() {
        AlertDialog.Builder(activity)
            .setTitle("Bluetooth permission required")
            .setMessage("Please allow Bluetooth permissions for BLE scan and connection.")
            .setCancelable(false)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                ActivityCompat.requestPermissions(
                    activity,
                    arrayOf(
                        Manifest.permission.BLUETOOTH_SCAN,
                        Manifest.permission.BLUETOOTH_CONNECT
                    ),
                    PERMISSION_REQUEST_CODE
                )
            }.show()
    }

    @SuppressLint("MissingPermission")
    fun startScan(onDeviceFound: (BluetoothDevice) -> Unit): Boolean {

        if (!hasRequiredBluetoothPermissions()) {
            Log.w("BLEManager", "Missing permissions to start scan.")
            return false
        }

        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null) {
            Log.e("BLEManager", "BLE scanner not available.")
            return false
        }

        scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                Log.i("BLEManager", "Found device: ${device.name} @ ${device.address}")
                onDeviceFound(device)
            }

            override fun onScanFailed(errorCode: Int) {
                Log.e("BLEManager", "Scan failed with error: $errorCode")
            }
        }

        scanner.startScan(filters, scanSettings, scanCallback)
        Log.d("BLEManager", "BLE scan started.")
        return true
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice, callback: BluetoothGattCallback): BluetoothGatt? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_CONNECT)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.e("BLEManager", "No BLUETOOTH_CONNECT permission, cannot connectGatt()")
            return null
        }
        return device.connectGatt(activity, false, callback).also {
            Log.d("BLEManager", "connectGatt() called to ${device.address}")
        }
    }

//    @SuppressLint("MissingPermission")
//    fun connect(device: BluetoothDevice, callback: BluetoothGattCallback): BluetoothGatt? {
//        if (!hasRequiredBluetoothPermissions()) return null
//        // false = no autoConnect
//        return device.connectGatt(activity, false, callback).also { gatt ->
//            Log.i("BLEManager", "Connecting to ${device.address}")
//        }
//    }

    @SuppressLint("MissingPermission")
    fun stopScan(): Boolean {
        if (!isScanning) {
            Log.w("BLEManager", "Missing permissions to stop scan.")
            return false
        }

        bleScanner?.stopScan(scanCallback)
        Log.d("BLEManager", "BLE scan stopped.")
        return true
    }



}
