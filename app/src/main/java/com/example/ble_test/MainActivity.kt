/* Application: SmartSheet Android App
*  Author: Ruth Tau (37100518) @2024-08-16
*  Supervisor: Justin Wyss
*/

package com.example.ble_test

//import androidx.recyclerview.widget.LinearLayoutManager
//import androidx.recyclerview.widget.RecyclerView
//import androidx.recyclerview.widget.SimpleItemAnimator
//import kotlinx.android.synthetic.main.row_scan_result.device_name
import android.Manifest
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.ble_test.ui.theme.BLE_TESTTheme
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.LinkedList
import java.util.Queue
import java.util.UUID
import java.io.File
import java.io.FileWriter
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import android.os.Environment
import android.webkit.WebView
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import java.io.BufferedWriter
import android.bluetooth.le.ScanFilter as LeScanFilter
import androidx.compose.material3.Switch
import androidx.compose.runtime.remember
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.example.ble_test.pressureThreshold
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import com.example.ble_test.ui.MainContent
import com.example.ble_test.ui.MatrixGrid
import com.example.ble_test.ui.Heatmap3DView
import com.example.ble_test.CsvLogger
import com.example.ble_test.GradientBar
import com.example.ble_test.GradientLabels
import com.example.ble_test.mapValueToColor



var isScanning by mutableStateOf(false)
var connect_successful_flag by mutableStateOf(false)
var isCapturingBaseline by mutableStateOf(false)
var isSavingData by mutableStateOf(false) // Track saving state
var sensorData by mutableStateOf(Array<UInt?>(1600) { null })
var baselineData by mutableStateOf(Array<UInt?>(1600) { null })
var heatmapData by mutableStateOf(Array<Int?>(3200) { null })   //TODO do we need 3200?



@Suppress("DEPRECATION")
@SuppressLint("MissingPermission")

class MainActivity : ComponentActivity() {


    companion object {
        const val ROWS = 40
        const val COLS = 40
        const val CSV_DT_SEC = 0.5f
        const val PERMISSION_REQUEST_CODE = 1
        const val SCALING_FACTOR_PPM = 1_000_000

    }
    // guarantee it will be initialized before use, and the variable is not nullable
    private lateinit var csvLogger: CsvLogger


    private var isSubscriptionComplete = false
    private val characteristicQueue: Queue<BluetoothGattCharacteristic> = LinkedList()
    private var is3DMode by mutableStateOf(false)

    // Continuous exceedance time per grid cell (seconds)
    private val exceedTime = Array(ROWS) { FloatArray(COLS) { 0f } }
    // Whether each grid cell has already issued an alert
    private val alerted    = Array(ROWS) { BooleanArray(COLS) { false } }


    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothManager.adapter
    }

    // --- 1) Keep your existing states for BLE:
    private var connect_successful_flag = false
    private var isSavingData           = false
    // (and any others you already have)...

    // You can toggle between BLE vs. CSV-mode. For now, set this true for CSV testing:
    private var useCsvDeltaMode = true

    // Use `state` to store the current CSV frame for Compose
    private var csvFrame by mutableStateOf<Array<Int?>>(Array(1600) { null })


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // ✅ Initialize logger right after super.onCreate
        csvLogger = CsvLogger(this)

        // 1) Load all rows from the CSV
        val reader = HeatmapCsvReader(this)
        val sampleRows: List<List<Int>> = reader.loadSampleHeatmapData()

        //ADDING NEW FOR LIVE CSV DATA
        val baselineRow = sampleRows.first()

        // 2) Treat the remaining rows as playback frames
        val csvPlaybackFrames: List<Array<Int?>> = sampleRows
            .drop(1)                                       // drop the baseline
            .map { sensorRow ->
                // Each row becomes a frame represented by an Array<Int?>
                Array(1600) { i ->
                    val b = baselineRow.getOrNull(i) ?: 0
                    val s = sensorRow.getOrNull(i) ?: 0
                    if (b != 0) (((b - s).toDouble() / b) * SCALING_FACTOR_PPM).toInt() else null
                }
            }

        csvFrame = csvPlaybackFrames.first()  // Display the first frame by default, one frame represent 1 full sensor map snapshot


        lifecycleScope.launchWhenStarted {
            while (useCsvDeltaMode) {
                for (frame in csvPlaybackFrames) {
                    csvFrame = frame          // Update state, triggers Compose UI redraw
//                    checkAlerts(frame)            // trigger alert checking
                    AlertManager.checkAlerts(csvFrame) { row, col, duration ->
                        triggerAlert(row, col, duration)
                    }


                    delay((CSV_DT_SEC * 1000).toLong())
                    if (!useCsvDeltaMode) break  // Stop loop if switching back to real-time mode
                }
            }
        }


        // 5) Set up the Compose UI, swapping MatrixGrid’s data based on useCsvDeltaMode
        setContent {
            BLE_TESTTheme {
                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        val scrollState = rememberScrollState()
                        Column(
                            modifier = Modifier
                                .verticalScroll(scrollState)
                                .padding(top = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // — Your existing BLE controls (buttons, etc.) —
                            MainContent(
                                connectionStatus = if (connect_successful_flag) "Connected" else "Disconnected",
                                isCollectingData = isSavingData,
                                onConnectClick = { toggleScanAndConnection() },
                                onToggleDataCollection = { toggleSavingData() },
                                onResetClick = { resetBluetoothConnection() }
                            )
                            Spacer(modifier = Modifier.size(20.dp))

                            // ** NEW: 2D / 3D toggle row **
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("2D", fontSize = 12.sp)
                                Switch(
                                    checked = is3DMode,
                                    onCheckedChange = { is3DMode = it },
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                Text("3D", fontSize = 12.sp)
                            }

                            Spacer(modifier = Modifier.size(10.dp))

                            // — Swap between live BLE vs. CSV-delta —
                            val frameToShow: Array<Int?> =
                                if (useCsvDeltaMode) csvFrame else heatmapData

                            // ** CONDITIONAL RENDERING **
                            if (is3DMode) {
                                Heatmap3DView(data = frameToShow, modifier = Modifier.height(360.dp).fillMaxWidth())
                            } else {
                                Box(
                                    modifier = Modifier.height(360.dp).fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    MatrixGrid(heatmapData = frameToShow)
                                }
                            }

                            // ** Extra breathing room **
                            Spacer(Modifier.height(10.dp))

                            // pick a slightly different caption depending on mode
                            val legendText = if (is3DMode) {
                                "Surface height (∆-from-baseline × 10⁶)"
                            } else {
                                "Pressure (∆-from-baseline × 10⁶)"
                            }
                            Text(
                                text = legendText,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )

                            GradientBar()
                            Spacer(Modifier.height(10.dp))
                            GradientLabels()
                        }
                    }
                }
            }
        }
    }

    /**
     * Simple alert trigger function: logs a warning and (optionally) updates UI state.
     *
     * @param row the row index of the triggered cell
     * @param col the column index of the triggered cell
     */
    private fun triggerAlert(row: Int, col: Int, duration: Float) {
        Log.w("CSV-ALERT", "✅ Triggered alert at ($row,$col) — duration = $duration seconds")
        // TODO: If UI highlighting is needed, store (row, col) in a State variable,
        //       and apply border or blinking effect in Compose for that cell
    }


    var currentBluetoothGatt: BluetoothGatt? = null // Store the current Bluetooth GATT instance

    private fun startBleScan() {
        if (!hasRequiredBluetoothPermissions()) {
            requestRelevantRuntimePermissions()
        } else {
            blescan()
        }
    }

    private fun toggleScanAndConnection() {
        if (!isScanning) {
            // Clear any previous GATT connection if it exists
            currentBluetoothGatt = null

            // Restart the scanning process
            startBleScan()
        }
    }


    private fun hasRequiredBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasPermission(Manifest.permission.BLUETOOTH_SCAN) &&
                    hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) ==
                PackageManager.PERMISSION_GRANTED
    }

    private fun requestRelevantRuntimePermissions() {
        if (hasRequiredBluetoothPermissions()) return

        when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                    PERMISSION_REQUEST_CODE
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                requestBluetoothPermissions()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    fun requestBluetoothPermissions() {
        AlertDialog.Builder(this)
            .setTitle("Bluetooth permission required")
            .setMessage(
                "Starting from Android 12, the system requires apps to be granted " +
                        "Bluetooth access in order to scan for and connect to BLE devices."
            )
            .setCancelable(false)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(
                        Manifest.permission.BLUETOOTH_SCAN,
                        Manifest.permission.BLUETOOTH_CONNECT
                    ),
                    PERMISSION_REQUEST_CODE
                )
            }
            .show()
    }

    override fun onResume() {
        val bluetoothAdapter: BluetoothAdapter? by lazy {
            val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            bluetoothManager.adapter
        }
        super.onResume()
        if (bluetoothAdapter == null) {
            // Show a message and gracefully handle devices that don't support Bluetooth
            showBluetoothNotSupportedDialog()
        } else if (!bluetoothAdapter!!.isEnabled) {
            promptEnableBluetooth()
        }
    }

    override fun onPause(){
        super.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d("BLE", "Disconnecting from all BLE devices...")
        val bluetoothGatt: BluetoothGatt? = null
        bluetoothGatt?.close()
    }

    private fun showBluetoothNotSupportedDialog() {
        AlertDialog.Builder(this)
            .setTitle("Bluetooth not supported")
            .setMessage("This device does not support Bluetooth.")
            .setCancelable(false)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                finish() // Close the app since Bluetooth is not supported
            }
            .show()
    }

    private fun promptEnableBluetooth() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
        ) {
            // Insufficient permission to prompt for Bluetooth enabling
            return
        }

        Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE).apply {
            bluetoothEnablingResult.launch(this)
        }
    }

    private val bluetoothEnablingResult = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            // User dismissed or denied Bluetooth prompt
            promptEnableBluetooth()
        }
    }

    //scanning settings (b4 scnanning)
    private val scanSettings = ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
        .build()



    private val scanCallback = object : ScanCallback(){

        override fun onScanResult(callbackType: Int, result: android.bluetooth.le.ScanResult) {
            val device = result.device
            val name = result.device.name ?: "Unnamed"
            val address = result.device.address
            Log.i("ScanCallback", "Found BLE device! Name: $name, address: $address")
            // handle GATT scan result
            gatt_scan_process(device)
        }

        override fun onBatchScanResults(results: List<android.bluetooth.le.ScanResult>) {
            // This callback is for batch scanning, handle it if needed
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e("ScanCallback", "onScanFailed: code $errorCode")
        }
    }

    //BLE Scanning Partttttt.......

    private fun blescan() {

        // From the previous section:
        val bluetoothAdapter: BluetoothAdapter by lazy {
            val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            bluetoothManager.adapter
        }

        //Scan filter settings, with device name and UUID
        val deviceName = "NS"
        //val serviceUuid = UUID.fromString("89248E86-48D1-43DF-B25C-5C0E3DFB858F")
        val filter = LeScanFilter.Builder().setDeviceName(deviceName).build()
        val devfilters: MutableList<LeScanFilter> = ArrayList()

        val bleScanner by lazy {
            bluetoothAdapter.bluetoothLeScanner
        }

        if (!hasRequiredBluetoothPermissions()) {
            requestRelevantRuntimePermissions()
            isScanning = false
        } else {
            //scan with specific device name
            devfilters.add(filter)
            //Set filter type as NUll to test and dev_filter to fitler scan
            bleScanner.startScan(devfilters, scanSettings, scanCallback)
            isScanning = true
            Log.d("BleScan", "Started BLE scan at ${System.currentTimeMillis()}")
        }
    }

    private fun stopBleScan() {
        val bleScanner = bluetoothAdapter?.bluetoothLeScanner
        bleScanner?.stopScan(scanCallback)

        // Disconnect from any connected GATT server
        currentBluetoothGatt?.disconnect()
        currentBluetoothGatt?.close()
        currentBluetoothGatt = null // Reset the GATT instance
        connect_successful_flag = false
        Log.d("BLE", "Stopping BLE scan")
    }

    //Service UUID and GATT Connection Parttttttt.....
    private val GATT_MAX_MTU_SIZE = 517

    private fun gatt_scan_process(device: BluetoothDevice) {
        val address = device.address
        Log.w("ScanResultAdapter", "Connecting to $address")

        device.connectGatt(this, false, gattCallback)

        //proceed to find services if connection is successful
    }

    //Connecting to device using GATT

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            val deviceAddress = gatt.device.address
            if (status == BluetoothGatt.GATT_SUCCESS) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {

                    connect_successful_flag = true
                    Log.w("BluetoothGattCallback", "Successfully connected to $deviceAddress")

                    val bluetoothGatt = gatt
                    Handler(Looper.getMainLooper()).post {
                        bluetoothGatt.requestMtu(GATT_MAX_MTU_SIZE)
                    }

                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    isScanning = false
                    connect_successful_flag = false
                    Log.w("BluetoothGattCallback", "Successfully disconnected from $deviceAddress")
                    gatt.close()
                    currentBluetoothGatt = null // Reset the GATT instance
                }
            } else {
                isScanning = false
                connect_successful_flag = false
                Log.w("BluetoothGattCallback", "Error $status encountered for $deviceAddress! Disconnecting...")
                gatt.close()
                currentBluetoothGatt = null // Reset the GATT instance
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            with(gatt) {
                Log.w("BluetoothGattCallback", "Discovered ${services.size} services for ${device.address}")
                printGattTable()
                setNotificationsForCharacteristics(gatt)
            }
        }
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            Log.w("BluetoothGattCallback", "ATT MTU changed to $mtu, success: ${status == BluetoothGatt.GATT_SUCCESS}")
            // After MTU request, discover services
            if (status == BluetoothGatt.GATT_SUCCESS) {
                gatt.discoverServices()
            }
        }

        //Characteristic callback overrides
        @Deprecated("Deprecated for Android 13+")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            with(characteristic) {
                when (status) {
                    BluetoothGatt.GATT_SUCCESS -> {
                        Log.i("BluetoothGattCallback", "Read characteristic $uuid:\n${value.toHexString()}")
                        subscribeToCharacteristic(gatt, characteristic)
                    }
                    BluetoothGatt.GATT_READ_NOT_PERMITTED -> {
                        Log.e("BluetoothGattCallback", "Read not permitted for $uuid!")
                    }
                    else -> {
                        Log.e("BluetoothGattCallback", "Characteristic read failed for $uuid, error: $status")
                    }
                }
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            val uuid = characteristic.uuid
            when (status) {
                BluetoothGatt.GATT_SUCCESS -> {
                    Log.i("BluetoothGattCallback", "Read characteristic $uuid:\n${value.toHexString()}")
                    subscribeToCharacteristic(gatt, characteristic)
                }
                BluetoothGatt.GATT_READ_NOT_PERMITTED -> {
                    Log.e("BluetoothGattCallback", "Read not permitted for $uuid!")
                }
                else -> {
                    Log.e("BluetoothGattCallback", "Characteristic read failed for $uuid, error: $status")
                }
            }
        }



        // when receive data change
        @Deprecated("Deprecated for Android 13+")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (!isSubscriptionComplete) {
                Log.w("onCharacteristicChanged", "Notification received before subscriptions are complete. Ignoring...")
                return // Ignore notifications until all subscriptions are done
            }else {
                with(characteristic) {
                    Log.i("BluetoothGattCallback", "Characteristic $uuid changed | value: ${value.toHexString()}")
                    updateSensorData(value, characteristic)

                    //then remove the first one in the queue
                    characteristicQueue.add(characteristicQueue.poll())  //originally was characteristicQueue.poll()
                    processNextCharacteristic(gatt) // Process the next characteristic in the queue

                }
                }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (!isSubscriptionComplete) {
                Log.w("onCharacteristicChanged", "Notification received before subscriptions are complete. Ignoring...")
                return // Ignore notifications until all subscriptions are done
            }

            Handler(Looper.getMainLooper()).post {
                // Update the sensorData to CSV file
                val newValueHex = value.toHexString()
                Log.i("BluetoothGattCallback", "Characteristic ${characteristic.uuid} changed | value: $newValueHex")
                updateSensorData(value, characteristic)

                // Then remove the first one in the queue and re-add it to the back of the queue
                characteristicQueue.add(characteristicQueue.poll()) //originally was characteristicQueue.poll()
                processNextCharacteristic(gatt) // Process the next characteristic in the queue
            }
        }


        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                Log.i("onDescriptorWrite", "Successfully subscribed to characteristic ${descriptor.characteristic.uuid}")
                characteristicQueue.poll() // Remove the head (the one just processed)

                // Check if all characteristics are subscribed
                if (characteristicQueue.isEmpty()) {
                    isSubscriptionComplete = true // All subscriptions are done
                    Log.i("onDescriptorWrite", "All characteristics subscribed. Now ready to receive notifications.")
                } else {
                    processNextCharacteristic(gatt) // Continue subscribing to the next characteristic
                }
            } else {
                Log.e("onDescriptorWrite", "Failed to subscribe to characteristic ${descriptor.characteristic.uuid}, retrying...")
                // Retry subscribing to the same characteristic (no removal from queue)
                subscribeToCharacteristic(gatt, descriptor.characteristic) // Retry the subscription
            }
        }


        fun writeDescriptor(descriptor: BluetoothGattDescriptor, payload: ByteArray,bluetoothGatt: BluetoothGatt) {
            bluetoothGatt.let { gatt ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(descriptor, payload)
                } else {
                    // Fall back to deprecated version of writeDescriptor for Android <13
                    gatt.legacyDescriptorWrite(descriptor, payload)
                }
            } ?: error("Not connected to a BLE device!")
        }

        @TargetApi(Build.VERSION_CODES.S)
        @Suppress("DEPRECATION")
        private fun BluetoothGatt.legacyDescriptorWrite(
            descriptor: BluetoothGattDescriptor,
            value: ByteArray
        ) {
            descriptor.value = value
            writeDescriptor(descriptor)
        }

        fun enableNotifications(characteristic: BluetoothGattCharacteristic, bluetoothGatt: BluetoothGatt) {
            val cccdUuid = UUID.fromString(CCC_DESCRIPTOR_UUID)
            val payload = when {
                characteristic.isIndicatable() -> BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                characteristic.isNotifiable() -> BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                else -> {
                    Log.e("ConnectionManager", "${characteristic.uuid} doesn't support notifications/indications")
                    return
                }
            }

            characteristic.getDescriptor(cccdUuid)?.let { cccDescriptor ->
                if (bluetoothGatt?.setCharacteristicNotification(characteristic, true) == false) {
                    Log.e("ConnectionManager", "setCharacteristicNotification failed for ${characteristic.uuid}")
                    return
                }
                writeDescriptor(cccDescriptor, payload, bluetoothGatt)
            } ?: Log.e("ConnectionManager", "${characteristic.uuid} doesn't contain the CCC descriptor!")
        }


        fun setNotificationsForCharacteristics(gatt: BluetoothGatt) {
                val serviceUUID = UUID.fromString("89248E86-48D1-43DF-B25C-5C0E3DFB858F")
                val characteristicUUIDs = listOf(
                    CHARACTERISTIC1_UUID,
                    CHARACTERISTIC2_UUID,
                    CHARACTERISTIC3_UUID,
                    CHARACTERISTIC4_UUID,
                    CHARACTERISTIC5_UUID,
                    CHARACTERISTIC6_UUID,
                    CHARACTERISTIC7_UUID
                )

                val service = gatt.getService(serviceUUID)
                if (service != null) {
                    characteristicQueue.clear() // Clear the queue to start fresh
                    for (characteristicUUID in characteristicUUIDs) {
                        val charValue = service.getCharacteristic(characteristicUUID)
                        if (charValue != null) {
                            characteristicQueue.add(charValue)
                        }
                    }
                    processNextCharacteristic(gatt)
                }
            }

        //Called after onChange
        fun processNextCharacteristic(gatt: BluetoothGatt) {
            if (characteristicQueue.isNotEmpty()) {
                val characteristic = characteristicQueue.peek() // Peek the next characteristic at header
                if (characteristic != null) {
                    if (characteristic.isReadable()) {
                        gatt.readCharacteristic(characteristic) // Initiate the read
                    }
                    else{
                        Log.d("processNextCharacteristic", "Characteristic ${characteristic.uuid} is not readable")
                    }
                }
            }
        }

        @Synchronized
        //called from onRead
         fun subscribeToCharacteristic(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            Log.d("subscribeToCharacteristic", "Attempting to subscribe to characteristic: ${characteristic.uuid}")
            if (characteristic.isNotifiable() || characteristic.isIndicatable()) {
                enableNotifications(characteristic, gatt)
                val result = gatt.setCharacteristicNotification(characteristic, true)
                Log.d("subscribeToCharacteristic", "setCharacteristicNotification result: $result for ${characteristic.uuid}")

            } else {
                Log.e("subscribeToCharacteristic", "Characteristic ${characteristic.uuid} is not notifiable")
                characteristicQueue.poll() // Remove the head
                processNextCharacteristic(gatt) // Process the next characteristic in the queue
            }
        }

        ///////////END
    }

    //  For UUID values to string conversion
    fun ByteArray.toHexString(): String =
        joinToString(separator = " ", prefix = "0x") { String.format("%02X", it) }


    //Discovering Services & Print Parttttt... (Main thread should be responsible for discover service)

    private fun BluetoothGatt.printGattTable() {
        if (services.isEmpty()) {
            Log.i("printGattTable", "No service and characteristic available, call discoverServices() first?")
            return
        }
        services.forEach { service ->
            val characteristicsTable = service.characteristics.joinToString(
                separator = "\n|--",
                prefix = "|--"
            ) { it.uuid.toString() }
            Log.i("printGattTable", "\nService ${service.uuid}\nCharacteristics:\n$characteristicsTable"
            )
        }
    }

    //Reading the characteristics of the device (there are >7 characteristics in total)
    private fun BluetoothGattCharacteristic.isReadable(): Boolean =
        containsProperty(BluetoothGattCharacteristic.PROPERTY_READ)

    private fun BluetoothGattCharacteristic.isWritable(): Boolean =
        containsProperty(BluetoothGattCharacteristic.PROPERTY_WRITE)

    private fun BluetoothGattCharacteristic.isWritableWithoutResponse(): Boolean =
        containsProperty(BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)

    private fun BluetoothGattCharacteristic.isIndicatable(): Boolean =
        containsProperty(BluetoothGattCharacteristic.PROPERTY_INDICATE)

    private fun BluetoothGattCharacteristic.isNotifiable(): Boolean =
        containsProperty(BluetoothGattCharacteristic.PROPERTY_NOTIFY)

    private fun BluetoothGattCharacteristic.containsProperty(property: Int): Boolean {
        return properties and property != 0
    }

    // Public array to store all data from characteristics (0 to 1599)
    private var bufferedWriter: BufferedWriter? = null // Keep a global reference to BufferedWriter

    private lateinit var csvFile: File
    private var isFileOpen = false // Track whether the file is open

    // UUIDs for the characteristics
    private val CHARACTERISTIC1_UUID = UUID.fromString("F81E56D4-54D5-4DD4-BE72-8291A336F21E")
    private val CHARACTERISTIC2_UUID = UUID.fromString("63F4D870-88DD-4CEE-81D7-B91245FF0FE1")
    private val CHARACTERISTIC3_UUID = UUID.fromString("799F3510-2155-4003-9FA9-5D65F3A42C49")
    private val CHARACTERISTIC4_UUID = UUID.fromString("0A682E51-E630-478D-A6B3-26D0E5F09A58")
    private val CHARACTERISTIC5_UUID = UUID.fromString("0D2B5229-2DB1-4290-A808-6100FEC791A2")
    private val CHARACTERISTIC6_UUID = UUID.fromString("60ED833E-C3D9-4711-93E8-F1C26E0AA3A9")
    private val CHARACTERISTIC7_UUID = UUID.fromString("BDBDF97D-4278-471F-9E53-267FAB4E6114")

    private val CCC_DESCRIPTOR_UUID = "00002902-0000-1000-8000-00805f9b34fb"

    private fun writeDescriptor(descriptor: BluetoothGattDescriptor, payload: ByteArray, bluetoothGatt: BluetoothGatt) {
        bluetoothGatt.let { gatt ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(descriptor, payload)
            } else {
                // Fall back to deprecated version of writeDescriptor for Android <13
                gatt.legacyDescriptorWrite(descriptor, payload)
            }
        }?: error("Not connected to a BLE device!")
    }

    @TargetApi(Build.VERSION_CODES.S)
    @Suppress("DEPRECATION")
    private fun BluetoothGatt.legacyDescriptorWrite(
        descriptor: BluetoothGattDescriptor,
        value: ByteArray
    ) {
        descriptor.value = value
        writeDescriptor(descriptor)
        return
    }



    private fun disableNotifications(characteristic: BluetoothGattCharacteristic, bluetoothGatt: BluetoothGatt) {
        if (!characteristic.isNotifiable() && !characteristic.isIndicatable()) {
            Log.e("ConnectionManager", "${characteristic.uuid} doesn't support indications/notifications")
            return
        }

        val cccdUuid = UUID.fromString(CCC_DESCRIPTOR_UUID)
        characteristic.getDescriptor(cccdUuid)?.let { cccDescriptor ->
            if (bluetoothGatt?.setCharacteristicNotification(characteristic, false) == false) {
                Log.e("ConnectionManager", "setCharacteristicNotification failed for ${characteristic.uuid}")
                return
            }
            writeDescriptor(cccDescriptor, BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE,bluetoothGatt)
        } ?: Log.e("ConnectionManager", "${characteristic.uuid} doesn't contain the CCC descriptor!")
    }


    private fun ByteArray.toUInt16List(): List<UInt> {
        val uint16List = mutableListOf<UInt>()
        val buffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)

        while (buffer.remaining() >= 2) { // Ensure there are at least 2 bytes left in the buffer
            val uintValue = buffer.short.toUShort().toUInt() // Read the next 2 bytes as a 16-bit unsigned integer
            uint16List.add(uintValue)
        }

        return uint16List
    }


    // Function to update the sensorData array based on the characteristic
    @Synchronized
    private fun updateSensorData(byteArray: ByteArray, characteristic: BluetoothGattCharacteristic) {
        //Log.d("Sensor Data Update", "Starting update for characteristic: ${characteristic.uuid}")

        // Convert the byte array to a list of UInt16 values
        val uint16Values = byteArray.toUInt16List()
        //Log.d("Sensor Data Update", "Converted ByteArray to UInt16: $uint16Values")

        // Determine the starting index based on the characteristic UUID
        val startIndex: Int = when (characteristic.uuid) {
            CHARACTERISTIC1_UUID -> {
                Log.d("Sensor Data Update", "Characteristic 1 detected. Start index: 0")
                0
            }
            CHARACTERISTIC2_UUID -> {
                Log.d("Sensor Data Update", "Characteristic 2 detected. Start index: 254")
                254
            }
            CHARACTERISTIC3_UUID -> {
                Log.d("Sensor Data Update", "Characteristic 3 detected. Start index: 508")
                508
            }
            CHARACTERISTIC4_UUID -> {
                Log.d("Sensor Data Update", "Characteristic 4 detected. Start index: 762")
                762
            }
            CHARACTERISTIC5_UUID -> {
                Log.d("Sensor Data Update", "Characteristic 5 detected. Start index: 1016")
                1016
            }
            CHARACTERISTIC6_UUID -> {
                Log.d("Sensor Data Update", "Characteristic 6 detected. Start index: 1270")
                1270
            }
            CHARACTERISTIC7_UUID -> {
                Log.d("Sensor Data Update", "Characteristic 7 detected. Start index: 1524")
                1524
            }
            else -> {
                Log.e("Sensor Data Update", "Unknown characteristic UUID: ${characteristic.uuid}")
                return // Unknown characteristic, do nothing
            }
        }

        // Make a copy of the sensorData array to ensure Compose detects the changes
        val updatedSensorData = sensorData.copyOf()

        // Update the sensorData array starting from the startIndex
        for ((index, value) in uint16Values.withIndex()) {
            if (startIndex + index < updatedSensorData.size) { // Ensure we do not exceed the array bounds
                updatedSensorData[startIndex + index] = value
            }
        }

        //Log.d("Sensor Data Update", "Sensor data updated from index $startIndex to ${startIndex + uint16Values.size - 1}")

        // Assign the updated array back to sensorData to trigger recomposition
        sensorData = updatedSensorData

        // Check if the last characteristic (starting at 1524) has finished filling its values
        if (startIndex == 1524) {  //change this to 1524 when fully implemented
            Log.d("Sensor Data Update", "All sensor data collected, ready to write to CSV.")
            // This indicates the last set of data for characteristic 7 is filled
            // Only write to CSV if saving is enabled
            if (isSavingData) {
                Log.d("Sensor Data Update", "Saving data to CSV.")
//                writeDataToCSV()
                csvLogger.logSensorData(sensorData)
            }
        } else {
            Log.d("Sensor Data Update", "Data update complete. Waiting for more data.")
        }

        // Capture the baseline data if the flag is set
        if (isCapturingBaseline) {
            baselineData = sensorData.copyOf()
            isCapturingBaseline = false // Reset the flag after capturing the baseline
        }

        // Calculate the delta values and update heatmapData
        updateHeatmapData()
    }


    @Synchronized
    private fun updateHeatmapData() {
        // Create an array of nullable Ints to store the calculated heatmap data
        val updatedHeatmapData = Array<Int?>(3200) { null } //TODO do we need 3200?

        for (i in sensorData.indices) {
            val baselineValue = baselineData[i]?.toInt() ?: 0
            val sensorValue = sensorData[i]?.toInt() ?: 0

            updatedHeatmapData[i] = if (baselineValue != 0) {
                ((baselineValue - sensorValue) / baselineValue.toDouble() * SCALING_FACTOR_PPM).toInt()
            } else {
                null
            }
        }

        heatmapData = updatedHeatmapData

//        checkAlerts(heatmapData)
        AlertManager.checkAlerts(heatmapData) { row, col, duration ->
            triggerAlert(row, col, duration)
        }

    }

    //CSV Modules Parttt...
//    private var lastTimeStamp: Long = System.currentTimeMillis()

    private fun toggleSavingData() {
        isSavingData = !isSavingData
        if (isSavingData) csvLogger.startLogging() else csvLogger.stopLogging()
//        if (isSavingData) {
//            createCSVFile()
//        } else {
//            closeCSVFile()
//        }
    }
//
//    private fun createCSVFile() {
//        Log.d("CSV File","Creating CSV file")
//        val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
//        val currentTime = dateFormat.format(Date())
//        val csvFileName = "sensorData_$currentTime.csv"
//
//        // Path to Android device's storage
//        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
//
//        // Create the CSV file in the Downloads directory
//        csvFile = File(downloadsDir, csvFileName)
//
//        try {
//            if (!csvFile.exists()) {
//                csvFile.createNewFile()
//            }
//            isFileOpen = true // Mark the file as open
//            bufferedWriter = BufferedWriter(FileWriter(csvFile, true)) // Open the file for writing
//
//            // Write the header row, now with Timestamp and Time Interval
//            bufferedWriter?.apply {
//                val headerRow = "Timestamp,Time Interval (s)," + (0..1599).joinToString(separator = ",") { "Index$it" }
//                append(headerRow)
//                newLine() // Move to the next row in the CSV file
//                flush() // Ensure the header is written immediately
//            }
//
//            Log.d("CSV File", "Wrote the header row to CSV file")
//        } catch (e: IOException) {
//            e.printStackTrace()
//            Log.e("CSV File", "Error creating CSV file: ${e.message}")
//        }
//    }
//
//    private fun closeCSVFile() {
//        try {
//            bufferedWriter?.close() // Close the BufferedWriter
//            isFileOpen = false // Mark the file as closed
//            Log.d("CSV Write", "CSV file closed")
//        } catch (e: IOException) {
//            e.printStackTrace()
//        }
//    }
//
//    @Synchronized
//    private fun writeDataToCSV() {
//        CoroutineScope(Dispatchers.IO).launch {
//            try {
//                if (isFileOpen) {
//                    val currentTimeStamp = System.currentTimeMillis()
//                    // how many seconds passed since previous row was written
//                    val timeInterval = (currentTimeStamp - lastTimeStamp) / 1000.0 // Convert milliseconds to seconds
//                    lastTimeStamp = currentTimeStamp
//
//                    val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())
//                    val formattedTimestamp = dateFormat.format(Date(currentTimeStamp))
//
//                    val formattedTimeInterval = String.format(Locale.getDefault(), "%.4f", timeInterval) // Format to 4 decimal places
//
//                    val csvLine = "$formattedTimestamp,$formattedTimeInterval," +
//                            sensorData.joinToString(separator = ",") { (it ?: "0u").toString() }
//
//
//                    bufferedWriter?.let { writer ->
//                        writer.append(csvLine)
//                        writer.newLine() // Move to the next row in the CSV file
//                        writer.flush() // Ensure the data is written immediately
//                    }
//                    Log.d("CSV Write", "Successfully wrote data to CSV")
//                }
//            } catch (e: IOException) {
//                e.printStackTrace()
//                Log.e("CSV Write", "Error writing to CSV file: ${e.message}")
//            }
//        }
//    }

    // OTHER STUFF PART

    private fun resetBluetoothConnection() {
        Log.d("Reset", "Resetting Bluetooth connection and stopping notifications.")

        // Stop BLE scanning if it's active
        if (isScanning) {
            stopBleScan()
        }

        // Disable notifications for all subscribed characteristics
        currentBluetoothGatt?.let { gatt ->
            gatt.services?.forEach { service ->
                service.characteristics.forEach { characteristic ->
                    if (characteristic.isNotifiable() || characteristic.isIndicatable()) {
                        disableNotifications(characteristic, gatt)
                    }
                }
            }
        }

        // Disconnect and close GATT connection
        currentBluetoothGatt?.disconnect()
        currentBluetoothGatt?.close()
        currentBluetoothGatt = null // Ensure this is null after resetting

        // Reset states and flags
        isScanning = false
        connect_successful_flag = false
        isSubscriptionComplete = false
        characteristicQueue.clear() // Clear the characteristic queue

        Log.d("Reset", "Bluetooth connection reset and resources released.")
    }




}

//HEAT MAP PARRTTTT...
//val darkRed = Color(0xFF790606)  // Dark Red
//val red = Color(0xFFFF0000)      // Red
//val orange = Color(0xFFFFA500)   // Orange
//val yellow = Color(0xFFFAD200)   // Yellow
//val green = Color(0xFF00E209)    // Green
//val blue = Color(0xFF0074C9)     // Blue
//val lightBlue = Color(0xFF1FBCFF) // Light Blue
//val white = Color(0xFFFFFFFF)    // White
//
//fun interpolateColor(colorStart: Color, colorEnd: Color, fraction: Float): Color {
//    val r = colorStart.red + (colorEnd.red - colorStart.red) * fraction
//    val g = colorStart.green + (colorEnd.green - colorStart.green) * fraction
//    val b = colorStart.blue + (colorEnd.blue - colorStart.blue) * fraction
//    val a = colorStart.alpha + (colorEnd.alpha - colorStart.alpha) * fraction
//    return Color(r, g, b, a)
//}
//
//fun mapValueToColor(value: Int?): Color {
//    if (value == null) return Color.White
//
//    // Define range boundaries, using relative change in sensor value
//    // value = int[(sensorData- BaselineData)/ BaselineData *10e6]
//    val slope = 129.5
//    val maxp = 400 //mmHg
//
//    val whiteStart =  (slope*maxp*0.03).toInt() //~below 3% 1554
//    val lightBlueStart = (slope*maxp*0.15).toInt()
//    val blueStart = (slope*maxp*0.3).toInt()
//    val greenStart = (slope*maxp*0.45).toInt()
//    val yellowStart = (slope*maxp*0.6).toInt()
//    val orangeStart = (slope*maxp*0.75).toInt()
//    val redStart = (slope*maxp*0.9).toInt()
//    val darkRedStart = (slope*maxp*1.0).toInt()
//
//    return when {
//        value < whiteStart -> white
//        value in whiteStart until lightBlueStart -> {
//            val fraction = (value - whiteStart) / (lightBlueStart - whiteStart).toFloat()
//            interpolateColor(white, lightBlue, fraction)
//        }
//        value in lightBlueStart until blueStart -> {
//            val fraction = (value - lightBlueStart) / (blueStart - lightBlueStart).toFloat()
//            interpolateColor(lightBlue, blue, fraction)
//        }
//        value in blueStart until greenStart -> {
//            val fraction = (value - blueStart) / (greenStart - blueStart).toFloat()
//            interpolateColor(blue, green, fraction)
//        }
//        value in greenStart until yellowStart -> {
//            val fraction = (value - greenStart) / (yellowStart - greenStart).toFloat()
//            interpolateColor(green, yellow, fraction)
//        }
//        value in yellowStart until orangeStart -> {
//            val fraction = (value - yellowStart) / (orangeStart - yellowStart).toFloat()
//            interpolateColor(yellow, orange, fraction)
//        }
//        value in orangeStart until redStart -> {
//            val fraction = (value - orangeStart) / (redStart - orangeStart).toFloat()
//            interpolateColor(orange, red, fraction)
//        }
//        value in redStart until darkRedStart -> {
//            val fraction = (value - redStart) / (darkRedStart - redStart).toFloat()
//            interpolateColor(red, darkRed, fraction)
//        }
//        else -> darkRed
//    }
//}
//
//
//@Composable
//fun GradientBar() {
//    Box(
//        modifier = Modifier
//            .requiredHeight(height = 15.dp)
//            .padding(horizontal = 15.dp) // Left and right padding
//    ) {
//        Box(
//            modifier = Modifier
//                .fillMaxSize()
//                .clip(shape = RoundedCornerShape(5.dp))
//                .background(
//                    brush = Brush.linearGradient(
//                        0f to Color(0xFFFFFFFF),
//                        0.15f to Color(0xFF1FBCFF),
//                        0.30f to Color(0xFF0074C9),
//                        0.45f to Color(0xFF00E209),
//                        0.60f to Color(0xFFFFEB3B),
//                        0.75f to Color(0xFFFF5722),
//                        0.90f to Color(0xFFFF0000),
//                        1f to Color(0xFF790606),
//                    )
//                )
//        )
//    }
//}
//
//@Composable
//fun GradientLabels() {
//    Row(
//        modifier = Modifier
//            .fillMaxWidth()
//            .padding(horizontal = 15.dp), //left and right padding
//        horizontalArrangement = Arrangement.SpaceBetween
//    ) {
//        Text(text = "0", fontSize = 10.sp)
//        Text(text = "100", fontSize = 10.sp)
//        Text(text = "200", fontSize = 10.sp)
//        Text(text = "300", fontSize = 10.sp)
//        Text(text = "400+", fontSize = 10.sp)
//    }
//}




@Preview(showBackground = true)
@Composable
fun MainContentPreview() {
    BLE_TESTTheme {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 30.dp)
            ) {
                MainContent(
                    connectionStatus = if (connect_successful_flag) "Connected" else "Disconnected",
                    isCollectingData = isSavingData,
                    onConnectClick = {/* any functin here */},
                    onToggleDataCollection = { /* Handle data collection toggle */ },
                    onResetClick = { /* Handle reset click */ }
                )
                Spacer(modifier = Modifier.size(30.dp)) // Add space between buttons and matrix
                MatrixGrid(heatmapData = heatmapData)
                Spacer(modifier = Modifier.size(2.dp)) //space between pressure and matrix
                Text(
                    text = "Pressure (mmHg)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 10.dp, top = 10.dp)
                )
                GradientBar()
                Spacer(modifier = Modifier.size(5.dp))
                GradientLabels()
            }
        }
    }
}
