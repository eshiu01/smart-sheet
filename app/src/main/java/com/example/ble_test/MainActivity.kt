/* Application: SmartSheet Android App
*  Author: Ruth Tau (37100518) @2024-08-16
*  Supervisor: Justin Wyss
*/
@file:OptIn(ExperimentalMaterial3Api::class)
package com.example.ble_test

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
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
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ble_test.ui.theme.BLE_TESTTheme
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.LinkedList
import java.util.Queue
import java.util.UUID
import java.io.File
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import java.io.BufferedWriter
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import com.example.ble_test.ui.MainContent
import com.example.ble_test.ui.MatrixGrid
import com.example.ble_test.ui.HeatmapSwitcher
import com.example.ble_test.MainActivity.Companion.COLS
import com.example.ble_test.MainActivity.Companion.ROWS
import kotlin.math.roundToInt
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import java.time.LocalDate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import com.example.ble_test.ui.PlaybackScreen
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import com.google.firebase.ktx.Firebase
import com.google.firebase.storage.ktx.storage
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.sign
import kotlin.math.max



var isScanning by mutableStateOf(false)
var connect_successful_flag by mutableStateOf(false)
var isCapturingBaseline by mutableStateOf(false)
var sensorData by mutableStateOf(Array<UInt?>(ROWS * COLS) { null })
var baselineData by mutableStateOf(Array<UInt?>(ROWS * COLS) { null })
var heatmapData by mutableStateOf(Array<Int?>(ROWS * COLS) { null })   //TODO do we need 3200?

// Noise filtering pipeline (ported from smart-sheet-filter): wavelet denoise + Kalman smoothing,
// gated by a per-taxel stability check so only noisy/unstable readings get filtered.
private const val DWT_LEVELS = 8 // 2^3=8 level DWT
private const val STABILITY_WINDOW = 8
val texelHistory = Array(ROWS * COLS) { ArrayDeque<UInt>(DWT_LEVELS) }
val texelStabilityBuffer = Array(ROWS * COLS) { ArrayDeque<UInt>(STABILITY_WINDOW) }
var waveletfilteredData by mutableStateOf(Array<UInt?>(ROWS * COLS) { null })

val kalmanFilters = Array(ROWS * COLS) { OptimizedKalmanFilter() }
private const val FILTER_GAIN = 1_000_000
private const val FILTER_SLOPE = 100.9 // RAW COUNTS/mmHg, calibrated for 300K excitation
private const val FILTER_MAXP = 200 // mmHg
private val stabilityThreshold = FILTER_SLOPE * FILTER_MAXP * 0.2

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

    // Placeholder choices for now – later you’ll swap in your ML-recommended positions
    private val positionOptions = listOf(
        "Shift forward", "Lean left", "Tilt right", "Sit upright"
    )
    private var expanded by mutableStateOf(false)
    private var selectedOption by mutableStateOf(positionOptions.first())

    // guarantee it will be initialized before use, and the variable is not nullable
    private lateinit var csvLogger: CsvLogger
    private lateinit var bleManager: BLEManager

    private var isSubscriptionComplete = false
    private val characteristicQueue: Queue<BluetoothGattCharacteristic> = LinkedList()
    private var is3DMode by mutableStateOf(false)

    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothManager.adapter
    }

    // --- 1) Keep your existing states for BLE:
    private var connect_successful_flag = false
    private var isSavingData by mutableStateOf(false)

    // You can toggle between BLE vs. CSV-mode. Set false to display live BLE sensor data on the heatmap.
    private var useCsvDeltaMode = false

    // Use `state` to store the current CSV frame for Compose
    private var csvFrame by mutableStateOf<Array<Int?>>(Array(ROWS * COLS) { null })

    // 1) Hold your alert text and a flag to show the dialog
    private var showPressureDialog by mutableStateOf(false)
    private var pressureDialogMessage by mutableStateOf("")

    private fun loadSlopeMap(context: Context): Array<FloatArray> {
        // Slopes measured at ten spot taxels; index = row*COLS + col
        val measured = mapOf(
            897  to 1.56f,  // C23R17 TODO need to confirm the cell starting from 0 or 1
            741  to 2.19f,  // C19R21
            395  to 1.01f,  // C10R35
            435  to 1.20f,  // C11R35
            1514 to 1.94f,  // C38R34
            1313 to 1.25f,  // C33R33
            1287 to 1.63f,  // C33R7
            1291 to 1.80f,  // C33R11
            367  to 3.08f,  // C10R7
            370  to 3.08f   // C10R10
        )
        val defaultSlope = measured.values.average().toFloat()

        // Build full 40×40 map, default→average, override measured
        return Array(ROWS) { row ->
            FloatArray(COLS) { col ->
                measured[row * COLS + col] ?: defaultSlope
            }
        }
    }

    private val requestPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results: Map<String, Boolean> ->
        // 如果所有权限都被授予，就开始扫描
        if (results.values.all { it }) {
            tryScanning()
        } else {
            // 否则给用户一个提示
            Toast.makeText(this, "BLE 权限未授予，无法扫描", Toast.LENGTH_SHORT).show()
        }
    }
    private fun tryScanning() {
        if (!isScanning) {
            // 2) Pass in a lambda that both logs AND connects
            val started = bleManager.startScan { device ->
                Log.i("MainActivity", "Found device: ${device.address}")

                // a) Stop the scan now that we've found our target
                if (bleManager.stopScan()) {
                    isScanning = false
                    Log.d("MainActivity", "Scan stopped after finding device")
                }

                // b) Kick off the GATT connection, using your class‐level gattCallback
                val gatt = bleManager.connect(device, gattCallback)
                if (gatt == null) {
                    Log.e("MainActivity", "Failed to initiate GATT connect")
                } else {
                    Log.d("MainActivity", "connectGatt returned non-null, waiting for callback…")
                }
            }

            // 3) Only flip the UI state if startScan() reported success
            if (started) {
                isScanning = true
            } else {
                Toast.makeText(this, "启动扫描失败", Toast.LENGTH_SHORT).show()
            }

        } else {
            // If already scanning, just stop
            val stopped = bleManager.stopScan()
            if (stopped) {
                isScanning = false
            } else {
                Toast.makeText(this, "停止扫描失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Only in debug/emulator builds:
        Firebase.storage.useEmulator("10.0.2.2", 9199)

        // ✅ Initialize logger
        csvLogger = CsvLogger(this)
        bleManager = BLEManager(
            activity = this,
            bluetoothEnablingResult = bluetoothEnablingResult
        )

//        // ✅ Start logging immediately (or whenever BLE is ready)
//        isSavingData = true
//        csvLogger.startLogging()
        // Only start once, if we're in CSV playback mode:
        if (useCsvDeltaMode) {
            isSavingData = true
            csvLogger.startLogging()
        }

        // 1) Load all rows from the CSV
        val reader = HeatmapCsvReader(this)
        val sampleRows: List<List<Int>> = reader.loadSampleHeatmapData() //each inner List<Int> is one line of raw sensor counts
        //ADDING NEW FOR LIVE CSV DATA
        val baselineRow = sampleRows.first()

        // 2) Load slope map for conversion from raw delta to mmHg
        val slopeMap = loadSlopeMap(this)

// 3) Convert remaining rows to mmHg (for display) and kPa (for alerts)
        val csvPlaybackMmHg: List<Array<Float>> = sampleRows.drop(1).map { sensorRow ->
            Array(ROWS * COLS) { idx ->
                val b = baselineRow[idx].toFloat()
                val s = sensorRow[idx].toFloat()
                val delta = b - s
                val r = idx / COLS
                val c = idx % COLS
                if (slopeMap[r][c] != 0f) delta / slopeMap[r][c] else 0f // mmHg
            }
        }

        val csvPlaybackKpa: List<Array<Float>> = csvPlaybackMmHg.map { frame ->
            frame.map { it * 0.133322f }.toTypedArray() // mmHg → kPa
        }

        // ----------------------------------------------------------------------------
        // 3) In your playback loop, switch from csvPlaybackFrames to csvPlaybackKpa
        // ----------------------------------------------------------------------------
        lifecycleScope.launchWhenStarted {
            while (useCsvDeltaMode) {
                // zip display & alert frames by index
                for ((frameMmHg, frameKpa) in csvPlaybackMmHg.zip(csvPlaybackKpa)) {
                    // — 3a) update the UI
                    csvFrame = frameMmHg.map { it.toInt() }.toTypedArray()

                    // 2) Write this frame into the CSV
                    //    Convert Int? → UInt? so it matches CsvLogger signature
                    val uFrame: Array<UInt?> = frameMmHg.map { it?.toUInt() }.toTypedArray()
                    csvLogger.logSensorData(uFrame)

                    // 3) Alert using true kPa
                    AlertManager.checkAlerts(frameKpa) { row, col, duration, pressureKpa ->
                        triggerAlert(row, col, duration, pressureKpa)
                    }

                    // — 3b) blur the CSV frame too, so for smoothDsvFloats: length (1,600). Each entry is the weighted average of its local neighborhood, or 0 if nothing overlapped.
                    val smoothCsvFloats = gaussianSmooth(
                        csvFrame,     // Array<Int?> exactly matches your function
                        COLS, ROWS,
                        sigma = 1.0f
                    )

// — 3c) round back to Int?[] so your MatrixGrid never changes:
                    csvFrame = smoothCsvFloats
                        .map { it?.roundToInt() }
                        .toTypedArray()
                    Log.d("GAUSS", "csv raw[237]=${csvFrame[800]}, blur=${smoothCsvFloats[800]}")


                    // 3c) wait before next frame
                    delay((CSV_DT_SEC * 1000).toLong())
                }
                // At the end, stop (and upload) exactly once:
                if (useCsvDeltaMode) {
                    csvLogger.stopLogging()
                    isSavingData = false
                    break
                }
            }
        }

        val historyVM: HistoryViewModel by viewModels()
        historyVM.scanCloudFolder()

        // 5) Set up the Compose UI, swapping MatrixGrid’s data based on useCsvDeltaMode
        setContent {
            // 1) Create your NavController
            val navController = rememberNavController()

            // 2) Wrap everything in your app’s theme
            BLE_TESTTheme {
                // 3) Swap your single-screen Scaffold for a NavHost
                NavHost(
                    navController = navController,
                    startDestination = "main"
                ) {
                    // “main” shows your existing UI
                    composable("main") {
                        MainScreen(navController)
                    }
                    // “history” is the calendar + playback
                    composable("history") {
                        // ← here is where you pull in availableDates…
                        val availableDates by historyVM
                            .availableDates               // StateFlow<Set<LocalDate>>
                            .collectAsState(initial = emptySet())

                        HistoryScreen(
                            navController      = navController,
                            availableDates = availableDates,
                            onDateSelected = { date ->
                                // e.g. load frames and navigate on selection
                                historyVM.loadCloudForDate(date, this@MainActivity)
                                navController.navigate("playback")
                            }
                        )
                    }

                    composable("playback") { PlaybackScreen(historyVM) }

                }
            }
        }
    }


    @Composable fun MainScreen(navController: NavController) {
                Scaffold(
                    topBar = {
                        CenterAlignedTopAppBar(
                            title = {
                                Text(
                                    "SmartSheet App V2",
                                    fontWeight = FontWeight.Bold,
                                    fontSize   = 20.sp      // optional tweak
                                )
                            },
                            actions = {
                                TextButton(onClick = { navController.navigate("history") }) {
                                    Text("History")
                                }
                            }
                        )
                    }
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
                                .padding(top = 0.dp),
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
                            Spacer(modifier = Modifier.size(10.dp))

                            HeatmapView(
                                frameData     = if (useCsvDeltaMode) csvFrame else heatmapData,
                                rows          = ROWS,
                                cols          = COLS,
                                modifier      = Modifier
                                    .height(480.dp)
                                    .fillMaxWidth(),
                                initialMode3D = is3DMode
                            )


                            // ** Extra breathing room **
                            Spacer(Modifier.height(10.dp))

                            // pick a slightly different caption depending on mode
                            val legendText = if (is3DMode) {
                                "Surface height (mmHg)"
                            } else {
                                "Pressure (mmHg)"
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


                    if (showPressureDialog) {
                        AlertDialog(
                            onDismissRequest = { showPressureDialog = false },
                            title            = { Text("Pressure Alert") },
                            text             = {
                                Column {
                                    Text(pressureDialogMessage)
                                    Spacer(modifier = Modifier.height(16.dp))

                                    ExposedDropdownMenuBox(
                                        expanded = expanded,
                                        onExpandedChange = { expanded = !expanded }
                                    ) {
                                        TextField(
                                            value = selectedOption,
                                            onValueChange = { /* no-op; read-only */ },
                                            readOnly = true,
                                            label = { Text("Suggested position") },
                                            trailingIcon = {
                                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .menuAnchor() // required for Material3
                                        )
                                        ExposedDropdownMenu(
                                            expanded = expanded,
                                            onDismissRequest = { expanded = false }
                                        ) {
                                            positionOptions.forEach { option ->
                                                DropdownMenuItem(
                                                    text = { Text(option) },
                                                    onClick = {
                                                        selectedOption = option
                                                        expanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    // TODO: send selectedOption to your ML backend or record it
                                    showPressureDialog = false
                                }) {
                                    Text("I’ve adjusted")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showPressureDialog = false }) {
                                    Text("Ignore")
                                }
                            }
                        )
                    }


                }
            }
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun HistoryScreen(
        navController: NavController,
        availableDates: Set<LocalDate>,
        onDateSelected: (LocalDate) -> Unit
    ) {
        val state = rememberDatePickerState()
        val ctx = LocalContext.current

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("History") },
                    navigationIcon = {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                DatePicker(state = state, showModeToggle = false)

                LaunchedEffect(state.selectedDateMillis) {
                    state.selectedDateMillis?.let { ms ->
                        // convert via UTC so you don't get shifted by your local offset
                        val chosen = Instant.ofEpochMilli(ms)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()

                        if (chosen in availableDates) {
                            onDateSelected(chosen)
                        } else {
                            Toast
                                .makeText(ctx, "No data for $chosen", Toast.LENGTH_SHORT)
                                .show()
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
    private fun triggerAlert(row: Int, col: Int, duration: Float, pressureKpa: Float) {
        // 1) Build a single message string
        val formattedPressure = String.format("%.1f", pressureKpa)
        val formattedDuration = String.format("%.1f", duration)
        val msg = "✅ Alert at ($row,$col): pressure=${formattedPressure}kPa for ${formattedDuration}s"

        // 2) Log it (you can drop the 'val w =' if you don't use the return value)
        Log.w("CSV-ALERT", msg)

        pressureDialogMessage =
            "We’ve detected sustained high pressure on your seat (≈${"%.1f".format(pressureKpa)} kPa for ${"%.1f".format(duration)} s)." +
                    "\n\nWould you like to ignore this, or confirm you’ve adjusted your position?"
        showPressureDialog = true
        // TODO: If UI highlighting is needed, store (row, col) in a State variable,
        //       and apply border or blinking effect in Compose for that cell
    }

    var currentBluetoothGatt: BluetoothGatt? = null // Store the current Bluetooth GATT instance

    private fun toggleScanAndConnection() {
        if (!bleManager.hasRequiredBluetoothPermissions()) {
            // 请求所有必要的权限；授权结果会回到 requestPermissionsLauncher
            requestPermissionsLauncher.launch(bleManager.requiredPermissionsList())
        } else {
            // 已有权限，直接执行扫描或停止
            tryScanning()
        }
    }

    override fun onResume() {
        super.onResume()

        if (!bleManager.isBluetoothSupported()) {
            bleManager.showBluetoothNotSupportedDialog()
        } else if (!bleManager.isBluetoothEnabled()) {
            bleManager.promptEnableBluetooth()
        }

    }

    override fun onPause() {
        super.onPause()
        // 如果正在扫描，先停止
        if (isScanning) {
            val stopped = bleManager.stopScan()
            if (stopped) {
                isScanning = false
                Log.d("MainActivity", "Scanning stopped in onPause()")
            } else {
                Log.w("MainActivity", "Failed to stop scan in onPause()")
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (isScanning) {
            val stopped = bleManager.stopScan()
            if (stopped) {
                isScanning = false
                Log.d("MainActivity", "Scanning stopped in onStop()")
            }
        }
    }


    override fun onDestroy() {
        super.onDestroy()
        // ✅ Stop logging cleanly
        if (isSavingData) {
            csvLogger.stopLogging()
            isSavingData = false
        }
        Log.d("BLE", "Disconnecting from all BLE devices...")
        val bluetoothGatt: BluetoothGatt? = null
        bluetoothGatt?.close()
    }

    private
    val bluetoothEnablingResult = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) {
            // User dismissed or denied Bluetooth prompt
            bleManager.promptEnableBluetooth()
        }
    }

    //scanning settings (b4 scnanning)
    private
    val scanSettings = ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
        .build()


    private
    val scanCallback = object : ScanCallback() {

        override fun onScanResult(
            callbackType: Int,
            result: android.bluetooth.le.ScanResult
        ) {
            val device = result.device
            val name = result.device.name ?: "Unnamed"
            val address = result.device.address
            Log.i(
                "ScanCallback",
                "Found BLE device! Name: $name, address: $address"
            )
            // handle GATT scan result
            gatt_scan_process(device)
        }

        override fun onBatchScanResults(results: List<android.bluetooth.le.ScanResult>) {
            // This callback is for batch scanning, handle it if needed
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e(
                "ScanCallback",
                "onScanFailed: code $errorCode"
            )
        }
    }

    private fun stopBleScan() {
        val bleScanner =
            bluetoothAdapter?.bluetoothLeScanner
        bleScanner?.stopScan(scanCallback)

        // Disconnect from any connected GATT server
        currentBluetoothGatt?.disconnect()
        currentBluetoothGatt?.close()
        currentBluetoothGatt =
            null // Reset the GATT instance
        connect_successful_flag = false
        Log.d("BLE", "Stopping BLE scan")
    }

    //Service UUID and GATT Connection Parttttttt.....
    private
    val GATT_MAX_MTU_SIZE = 517

    private fun gatt_scan_process(device: BluetoothDevice) {
        val address = device.address
        Log.w(
            "ScanResultAdapter",
            "Connecting to $address"
        )

    }

    //Connecting to device using GATT

    private
    val gattCallback = object :
        BluetoothGattCallback() {

        override fun onConnectionStateChange(
            gatt: BluetoothGatt,
            status: Int,
            newState: Int
        ) {
            val deviceAddress =
                gatt.device.address
            if (status == BluetoothGatt.GATT_SUCCESS) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {

                    connect_successful_flag =
                        true
                    Log.w(
                        "BluetoothGattCallback",
                        "Successfully connected to $deviceAddress"
                    )

                    val bluetoothGatt = gatt
                    Handler(Looper.getMainLooper()).post {
                        bluetoothGatt.requestMtu(
                            GATT_MAX_MTU_SIZE
                        )
                    }

                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    isScanning = false
                    connect_successful_flag =
                        false
                    Log.w(
                        "BluetoothGattCallback",
                        "Successfully disconnected from $deviceAddress"
                    )
                    gatt.close()
                    currentBluetoothGatt =
                        null // Reset the GATT instance
                }
            } else {
                isScanning = false
                connect_successful_flag =
                    false
                Log.w(
                    "BluetoothGattCallback",
                    "Error $status encountered for $deviceAddress! Disconnecting..."
                )
                gatt.close()
                currentBluetoothGatt =
                    null // Reset the GATT instance
            }
        }

        override fun onServicesDiscovered(
            gatt: BluetoothGatt,
            status: Int
        ) {
            with(gatt) {
                Log.w(
                    "BluetoothGattCallback",
                    "Discovered ${services.size} services for ${device.address}"
                )
                printGattTable()
                setNotificationsForCharacteristics(
                    gatt
                )
            }
        }

        override fun onMtuChanged(
            gatt: BluetoothGatt,
            mtu: Int,
            status: Int
        ) {
            Log.w(
                "BluetoothGattCallback",
                "ATT MTU changed to $mtu, success: ${status == BluetoothGatt.GATT_SUCCESS}"
            )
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
                        Log.i(
                            "BluetoothGattCallback",
                            "Read characteristic $uuid:\n${value.toHexString()}"
                        )
                        subscribeToCharacteristic(
                            gatt,
                            characteristic
                        )
                    }

                    BluetoothGatt.GATT_READ_NOT_PERMITTED -> {
                        Log.e(
                            "BluetoothGattCallback",
                            "Read not permitted for $uuid!"
                        )
                    }

                    else -> {
                        Log.e(
                            "BluetoothGattCallback",
                            "Characteristic read failed for $uuid, error: $status"
                        )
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
                    Log.i(
                        "BluetoothGattCallback",
                        "Read characteristic $uuid:\n${value.toHexString()}"
                    )
                    subscribeToCharacteristic(
                        gatt,
                        characteristic
                    )
                }

                BluetoothGatt.GATT_READ_NOT_PERMITTED -> {
                    Log.e(
                        "BluetoothGattCallback",
                        "Read not permitted for $uuid!"
                    )
                }

                else -> {
                    Log.e(
                        "BluetoothGattCallback",
                        "Characteristic read failed for $uuid, error: $status"
                    )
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
                Log.w(
                    "onCharacteristicChanged",
                    "Notification received before subscriptions are complete. Ignoring..."
                )
                return // Ignore notifications until all subscriptions are done
            } else {
                with(characteristic) {
                    Log.i(
                        "BluetoothGattCallback",
                        "Characteristic $uuid changed | value: ${value.toHexString()}"
                    )
                    updateSensorData(
                        value,
                        characteristic
                    )

                    //then remove the first one in the queue
                    characteristicQueue.add(
                        characteristicQueue.poll()
                    )  //originally was characteristicQueue.poll()
                    processNextCharacteristic(
                        gatt
                    ) // Process the next characteristic in the queue

                }
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (!isSubscriptionComplete) {
                Log.w(
                    "onCharacteristicChanged",
                    "Notification received before subscriptions are complete. Ignoring..."
                )
                return // Ignore notifications until all subscriptions are done
            }

            Handler(Looper.getMainLooper()).post {
                // Update the sensorData to CSV file
                val newValueHex =
                    value.toHexString()
                Log.i(
                    "BluetoothGattCallback",
                    "Characteristic ${characteristic.uuid} changed | value: $newValueHex"
                )
                updateSensorData(
                    value,
                    characteristic
                )

                // Then remove the first one in the queue and re-add it to the back of the queue
                characteristicQueue.add(
                    characteristicQueue.poll()
                ) //originally was characteristicQueue.poll()
                processNextCharacteristic(
                    gatt
                ) // Process the next characteristic in the queue
            }
        }


        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                Log.i(
                    "onDescriptorWrite",
                    "Successfully subscribed to characteristic ${descriptor.characteristic.uuid}"
                )
                characteristicQueue.poll() // Remove the head (the one just processed)

                // Check if all characteristics are subscribed
                if (characteristicQueue.isEmpty()) {
                    isSubscriptionComplete =
                        true // All subscriptions are done
                    Log.i(
                        "onDescriptorWrite",
                        "All characteristics subscribed. Now ready to receive notifications."
                    )
                } else {
                    processNextCharacteristic(
                        gatt
                    ) // Continue subscribing to the next characteristic
                }
            } else {
                Log.e(
                    "onDescriptorWrite",
                    "Failed to subscribe to characteristic ${descriptor.characteristic.uuid}, retrying..."
                )
                // Retry subscribing to the same characteristic (no removal from queue)
                subscribeToCharacteristic(
                    gatt,
                    descriptor.characteristic
                ) // Retry the subscription
            }
        }


        fun writeDescriptor(
            descriptor: BluetoothGattDescriptor,
            payload: ByteArray,
            bluetoothGatt: BluetoothGatt
        ) {
            bluetoothGatt.let { gatt ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(
                        descriptor,
                        payload
                    )
                } else {
                    // Fall back to deprecated version of writeDescriptor for Android <13
                    gatt.legacyDescriptorWrite(
                        descriptor,
                        payload
                    )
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

        fun enableNotifications(
            characteristic: BluetoothGattCharacteristic,
            bluetoothGatt: BluetoothGatt
        ) {
            val cccdUuid = UUID.fromString(
                CCC_DESCRIPTOR_UUID
            )
            val payload = when {
                characteristic.isIndicatable() -> BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                characteristic.isNotifiable() -> BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                else -> {
                    Log.e(
                        "ConnectionManager",
                        "${characteristic.uuid} doesn't support notifications/indications"
                    )
                    return
                }
            }

            characteristic.getDescriptor(
                cccdUuid
            )?.let { cccDescriptor ->
                if (bluetoothGatt?.setCharacteristicNotification(
                        characteristic,
                        true
                    ) == false
                ) {
                    Log.e(
                        "ConnectionManager",
                        "setCharacteristicNotification failed for ${characteristic.uuid}"
                    )
                    return
                }
                writeDescriptor(
                    cccDescriptor,
                    payload,
                    bluetoothGatt
                )
            } ?: Log.e(
                "ConnectionManager",
                "${characteristic.uuid} doesn't contain the CCC descriptor!"
            )
        }


        fun setNotificationsForCharacteristics(
            gatt: BluetoothGatt
        ) {
            val serviceUUID =
                UUID.fromString("89248E86-48D1-43DF-B25C-5C0E3DFB858F")
            val characteristicUUIDs =
                listOf(
                    CHARACTERISTIC1_UUID,
                    CHARACTERISTIC2_UUID,
                    CHARACTERISTIC3_UUID,
                    CHARACTERISTIC4_UUID,
                    CHARACTERISTIC5_UUID,
                    CHARACTERISTIC6_UUID,
                    CHARACTERISTIC7_UUID
                )

            val service = gatt.getService(
                serviceUUID
            )
            if (service != null) {
                characteristicQueue.clear() // Clear the queue to start fresh
                for (characteristicUUID in characteristicUUIDs) {
                    val charValue =
                        service.getCharacteristic(
                            characteristicUUID
                        )
                    if (charValue != null) {
                        characteristicQueue.add(
                            charValue
                        )
                    }
                }
                processNextCharacteristic(
                    gatt
                )
            }
        }

        //Called after onChange
        fun processNextCharacteristic(
            gatt: BluetoothGatt
        ) {
            if (characteristicQueue.isNotEmpty()) {
                val characteristic =
                    characteristicQueue.peek() // Peek the next characteristic at header
                if (characteristic != null) {
                    if (characteristic.isReadable()) {
                        gatt.readCharacteristic(
                            characteristic
                        ) // Initiate the read
                    } else {
                        Log.d(
                            "processNextCharacteristic",
                            "Characteristic ${characteristic.uuid} is not readable"
                        )
                    }
                }
            }
        }

        @Synchronized
        //called from onRead
        fun subscribeToCharacteristic(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            Log.d(
                "subscribeToCharacteristic",
                "Attempting to subscribe to characteristic: ${characteristic.uuid}"
            )
            if (characteristic.isNotifiable() || characteristic.isIndicatable()) {
                enableNotifications(
                    characteristic,
                    gatt
                )
                val result =
                    gatt.setCharacteristicNotification(
                        characteristic,
                        true
                    )
                Log.d(
                    "subscribeToCharacteristic",
                    "setCharacteristicNotification result: $result for ${characteristic.uuid}"
                )

            } else {
                Log.e(
                    "subscribeToCharacteristic",
                    "Characteristic ${characteristic.uuid} is not notifiable"
                )
                characteristicQueue.poll() // Remove the head
                processNextCharacteristic(
                    gatt
                ) // Process the next characteristic in the queue
            }
        }

        ///////////END
    }

    //  For UUID values to string conversion
    fun ByteArray.toHexString(): String =
        joinToString(separator = " ", prefix = "0x") {
            String.format(
                "%02X",
                it
            )
        }


    //Discovering Services & Print Parttttt... (Main thread should be responsible for discover service)

    private fun BluetoothGatt.printGattTable() {
        if (services.isEmpty()) {
            Log.i(
                "printGattTable",
                "No service and characteristic available, call discoverServices() first?"
            )
            return
        }
        services.forEach { service ->
            val characteristicsTable = service.characteristics.joinToString(
                separator = "\n|--",
                prefix = "|--"
            ) { it.uuid.toString() }
            Log.i(
                "printGattTable",
                "\nService ${service.uuid}\nCharacteristics:\n$characteristicsTable"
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

    private fun BluetoothGattCharacteristic.containsProperty(
        property: Int
    ): Boolean {
        return properties and property != 0
    }

    // Public array to store all data from characteristics (0 to 1599)
    private
    var bufferedWriter: BufferedWriter? =
        null // Keep a global reference to BufferedWriter

    private lateinit var csvFile: File
    private
    var isFileOpen = false // Track whether the file is open

    // UUIDs for the characteristics
    private
    val CHARACTERISTIC1_UUID =
        UUID.fromString("F81E56D4-54D5-4DD4-BE72-8291A336F21E")
    private
    val CHARACTERISTIC2_UUID =
        UUID.fromString("63F4D870-88DD-4CEE-81D7-B91245FF0FE1")
    private
    val CHARACTERISTIC3_UUID =
        UUID.fromString("799F3510-2155-4003-9FA9-5D65F3A42C49")
    private
    val CHARACTERISTIC4_UUID =
        UUID.fromString("0A682E51-E630-478D-A6B3-26D0E5F09A58")
    private
    val CHARACTERISTIC5_UUID =
        UUID.fromString(
            "0D2B5229-2DB1-4290-A808-6100FEC791A2"
        )
    private
    val CHARACTERISTIC6_UUID =
        UUID.fromString(
            "60ED833E-C3D9-4711-93E8-F1C26E0AA3A9"
        )
    private
    val CHARACTERISTIC7_UUID =
        UUID.fromString(
            "BDBDF97D-4278-471F-9E53-267FAB4E6114"
        )

    private
    val CCC_DESCRIPTOR_UUID =
        "00002902-0000-1000-8000-00805f9b34fb"

    private fun writeDescriptor(
        descriptor: BluetoothGattDescriptor,
        payload: ByteArray,
        bluetoothGatt: BluetoothGatt
    ) {
        bluetoothGatt.let { gatt ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(
                    descriptor,
                    payload
                )
            } else {
                // Fall back to deprecated version of writeDescriptor for Android <13
                gatt.legacyDescriptorWrite(
                    descriptor,
                    payload
                )
            }
        } ?: error(
            "Not connected to a BLE device!"
        )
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


    private fun disableNotifications(
        characteristic: BluetoothGattCharacteristic,
        bluetoothGatt: BluetoothGatt
    ) {
        if (!characteristic.isNotifiable() && !characteristic.isIndicatable()) {
            Log.e(
                "ConnectionManager",
                "${characteristic.uuid} doesn't support indications/notifications"
            )
            return
        }

        val cccdUuid = UUID.fromString(CCC_DESCRIPTOR_UUID)
        characteristic.getDescriptor(cccdUuid)?.let { cccDescriptor ->
            if (bluetoothGatt?.setCharacteristicNotification(
                    characteristic,
                    false
                ) == false
            ) {
                Log.e(
                    "ConnectionManager",
                    "setCharacteristicNotification failed for ${characteristic.uuid}"
                )
                return
            }
            writeDescriptor(
                cccDescriptor,
                BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE,
                bluetoothGatt
            )
        } ?: Log.e(
            "ConnectionManager",
            "${characteristic.uuid} doesn't contain the CCC descriptor!"
        )
    }


    private fun ByteArray.toUInt16List(): List<UInt> {
        val uint16List = mutableListOf<UInt>()
        val buffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)

        while (buffer.remaining() >= 2) { // Ensure there are at least 2 bytes left in the buffer
            val uintValue = buffer.short.toUShort()
                .toUInt() // Read the next 2 bytes as a 16-bit unsigned integer
            uint16List.add(uintValue)
        }

        return uint16List
    }


    // Function to update the sensorData array based on the characteristic
    @Synchronized
    private fun updateSensorData(
        byteArray: ByteArray,
        characteristic: BluetoothGattCharacteristic
    ) {
        //Log.d("Sensor Data Update", "Starting update for characteristic: ${characteristic.uuid}")

        // Convert the byte array to a list of UInt16 values
        val uint16Values = byteArray.toUInt16List()
        //Log.d("Sensor Data Update", "Converted ByteArray to UInt16: $uint16Values")

        // Determine the starting index based on the characteristic UUID
        val startIndex: Int = when (characteristic.uuid) {
            CHARACTERISTIC1_UUID -> {
                Log.d(
                    "Sensor Data Update",
                    "Characteristic 1 detected. Start index: 0"
                )
                0
            }

            CHARACTERISTIC2_UUID -> {
                Log.d(
                    "Sensor Data Update",
                    "Characteristic 2 detected. Start index: 254"
                )
                254
            }

            CHARACTERISTIC3_UUID -> {
                Log.d(
                    "Sensor Data Update",
                    "Characteristic 3 detected. Start index: 508"
                )
                508
            }

            CHARACTERISTIC4_UUID -> {
                Log.d(
                    "Sensor Data Update",
                    "Characteristic 4 detected. Start index: 762"
                )
                762
            }

            CHARACTERISTIC5_UUID -> {
                Log.d(
                    "Sensor Data Update",
                    "Characteristic 5 detected. Start index: 1016"
                )
                1016
            }

            CHARACTERISTIC6_UUID -> {
                Log.d(
                    "Sensor Data Update",
                    "Characteristic 6 detected. Start index: 1270"
                )
                1270
            }

            CHARACTERISTIC7_UUID -> {
                Log.d(
                    "Sensor Data Update",
                    "Characteristic 7 detected. Start index: 1524"
                )
                1524
            }

            else -> {
                Log.e(
                    "Sensor Data Update",
                    "Unknown characteristic UUID: ${characteristic.uuid}"
                )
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
            Log.d(
                "Sensor Data Update",
                "All sensor data collected, ready to write to CSV."
            )
            // This indicates the last set of data for characteristic 7 is filled
            // Only write to CSV if saving is enabled
            if (isSavingData) {
                Log.d("Sensor Data Update", "Saving data to CSV.")
//                writeDataToCSV()
                csvLogger.logSensorData(sensorData)
            }

            // Denoise the raw sensor data (wavelet + Kalman) before it reaches the heatmap
            filterNoise(sensorData)
        } else {
            Log.d(
                "Sensor Data Update",
                "Data update complete. Waiting for more data."
            )
        }

        // Capture the baseline data if the flag is set
        if (isCapturingBaseline) {
            baselineData = sensorData.copyOf()
            AlertManager.reset()
            isCapturingBaseline = false // Reset the flag after capturing the baseline
        }

        // Calculate the delta values and update heatmapData
        updateHeatmapData()
    }

    // Noise filtering pipeline: for each taxel, only run the wavelet+Kalman denoise if the
    // recent readings are "stable" (i.e. not an outlier/noise spike); otherwise pass the raw value through.
    @Synchronized
    private fun filterNoise(rawSensorData: Array<UInt?>) {
        for (i in rawSensorData.indices) {
            val value = rawSensorData[i] ?: 0u

            val stabilityBuffer = texelStabilityBuffer[i]
            if (stabilityBuffer.size >= STABILITY_WINDOW) stabilityBuffer.removeFirst()
            stabilityBuffer.addLast(value)

            val filterBuffer = texelHistory[i]
            if (filterBuffer.size >= DWT_LEVELS) filterBuffer.removeFirst()
            filterBuffer.addLast(value)

            if (stabilityBuffer.size == STABILITY_WINDOW) {
                val current = stabilityBuffer.last().toInt()

                val isStable = stabilityBuffer.take(STABILITY_WINDOW - 1).all { pastValue ->
                    val delta = abs(current - pastValue.toInt()) / max(pastValue.toInt(), 1).toDouble() * FILTER_GAIN
                    delta <= stabilityThreshold
                }

                if (isStable && filterBuffer.size == DWT_LEVELS) {
                    if (kalmanFilters[i].x == 0.0 && texelHistory[i].isNotEmpty()) {
                        kalmanFilters[i].x = texelHistory[i].last().toDouble()
                    }

                    val input = filterBuffer.map { it.toDouble() }.toDoubleArray()

                    val (a1, d1) = dwtDb4(input)
                    val (a2, d2) = dwtDb4(a1)
                    val (a3, d3) = dwtDb4(a2)

                    val d1Clean = softThreshold(d1, bayesShrinkThreshold(d1))
                    val d2Clean = softThreshold(d2, bayesShrinkThreshold(d2))
                    val d3Clean = softThreshold(d3, bayesShrinkThreshold(d3))

                    val a2Re = idwtDb4(a3, d3Clean)
                    val a1Re = idwtDb4(a2Re, d2Clean)
                    val denoised = idwtDb4(a1Re, d1Clean)

                    val kalmanSmoothed = kalmanFilters[i].update(denoised.last())
                    val clamped = kalmanSmoothed.coerceIn(0.0, UInt.MAX_VALUE.toDouble())
                    waveletfilteredData[i] = clamped.toUInt()
                } else {
                    waveletfilteredData[i] = value
                }
            } else {
                waveletfilteredData[i] = value
            }
        }
    }


    @Synchronized
    private fun updateHeatmapData() {
        Log.d("GAUSS", "updateHeatmapData() started")

        val slopeMap = loadSlopeMap(this)

        // --- 1) Compute mmHg and kPa arrays (using noise-filtered sensor data) ---
        val pressureMmHg = Array(ROWS * COLS) { i ->
            val b = baselineData[i]?.toFloat() ?: 0f
            val s = (waveletfilteredData[i] ?: sensorData[i])?.toFloat() ?: 0f
            val delta = b - s
            val slope = slopeMap[i / COLS][i % COLS]
            if (slope != 0f) delta / slope else 0f // mmHg
        }

        val pressureKpa = Array(ROWS * COLS) { i ->
            pressureMmHg[i] * 0.133322f // mmHg → kPa
        }

        // --- 2) Update heatmap for display (in mmHg) ---
        heatmapData = pressureMmHg.map { it.toInt() }.toTypedArray()

        // --- 3) Check alerts (in kPa) ---
        AlertManager.checkAlerts(pressureKpa) { row, col, duration, pressure ->
            triggerAlert(row, col, duration, pressure)
        }
    }

//    private fun updateHeatmapData() {
//        Log.e("GAUSS", "🔥 updateHeatmapData() ENTERED")
//        // Create an array of nullable Ints to store the calculated heatmap data
//        // 1) Convert your two UInt?[] arrays into List<Int>
//        val rawCounts: List<Int> = sensorData.map { it?.toInt() ?: 0 }
//        val baselineCounts: List<Int> = baselineData.map { it?.toInt() ?: 0 }
//
//        // 2) Compute %‑deltas and gaussian‑smooth them
//        val deltas = HeatmapDataHelper.computeDeltas(
//            raw      = rawCounts,
//            baseline = baselineCounts,
//            scale    = SCALING_FACTOR_PPM.toFloat()
//        )
//        heatmapData = HeatmapDataHelper.smooth(
//            deltas = deltas,
//            rows   = ROWS,
//            cols   = COLS,
//            sigma  = 1f
//        )
//        // 1) Recompute a real‐pressure frame:
//        val slopeMap = loadSlopeMap(this)   // your counts→mmHg map
//        val pressureFrame: Array<Float> = sensorData.indices.map { i ->
//            val b = baselineData[i]?.toFloat() ?: 0f
//            val s = sensorData[i]?.toFloat() ?: 0f
//            val delta = b - s
//            // to mmHg:
//            val mmHg = if (slopeMap[i / COLS][i % COLS] != 0f) delta / slopeMap[i / COLS][i % COLS] else 0f
//            // …or to kPa, if your thresholds expect kPa:
//            mmHg * 0.133322f
//        }.toTypedArray()
//
//// 2) Call the alert logic on REAL pressure values:
//        AlertManager.checkAlerts(pressureFrame) { row, col, duration, pressure ->
//            triggerAlert(row, col, duration, pressure)
//        }
//
//    }

    private fun toggleSavingData() {
        isSavingData = !isSavingData
        if (isSavingData) {
            AlertManager.reset()
            csvLogger.startLogging()
        } else csvLogger.stopLogging()

    }
    // OTHER STUFF PART

    private fun resetBluetoothConnection() {
        Log.d(
            "Reset",
            "Resetting Bluetooth connection and stopping notifications."
        )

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

// -- Optimized Kalman Filter (OKF): zero-delay smoothing applied after wavelet denoising --
class OptimizedKalmanFilter(
    var x: Double = 0.0,   // Estimated value
    var P: Double = 1.0,   // Estimation error variance
    var Q: Double = 15.0,  // Process noise
    var R: Double = 3.0,   // Measurement noise (adaptive)
    val alpha: Double = 0.00 // Learning rate for R
) {
    @Synchronized
    fun update(z: Double): Double {
        val P_pred = P + Q
        val K = P_pred / (P_pred + R)
        val x_pred = x
        val residual = z - x_pred

        x = x_pred + K * residual
        P = (1 - K) * P_pred
        R = (1 - alpha) * R + alpha * (residual * residual)

        return x
    }
}

// DB4 Wavelet Part...
val db4ScalingFilter = doubleArrayOf(
    0.2303778133088964,
    0.7148465705529154,
    0.6308807679298587,
    -0.027983769416859854,
    -0.18703481171888114,
    0.030841381835560763,
    0.0328830116668852,
    -0.010597401784997278
)

val db4WaveletFilter = DoubleArray(8) { i ->
    val coeff = db4ScalingFilter[7 - i]
    if (i % 2 == 0) coeff else -coeff
}

fun dwtDb4(input: DoubleArray): Pair<DoubleArray, DoubleArray> {
    val n = input.size
    val half = n / 2
    val approx = DoubleArray(half)
    val detail = DoubleArray(half)

    for (i in 0 until half) {
        for (k in db4ScalingFilter.indices) {
            val j = (2 * i + k) % n // circular convolution
            approx[i] += db4ScalingFilter[k] * input[j]
            detail[i] += db4WaveletFilter[k] * input[j]
        }
    }
    return Pair(approx, detail)
}

fun bayesShrinkThreshold(detail: DoubleArray): Double {
    val median = detail.map { abs(it) }.sorted()[detail.size / 2]
    val sigma = median / 0.6745
    val varY = detail.map { it * it }.average()
    return if (varY == 0.0) 0.0 else (sigma * sigma / sqrt(max(varY - sigma * sigma, 1e-12)))
}

fun softThreshold(data: DoubleArray, threshold: Double): DoubleArray {
    return data.map {
        if (abs(it) < threshold) 0.0 else sign(it) * (abs(it) - threshold)
    }.toDoubleArray()
}

fun idwtDb4(approx: DoubleArray, detail: DoubleArray): DoubleArray {
    val n = approx.size * 2
    val output = DoubleArray(n)

    for (i in approx.indices) {
        for (k in db4ScalingFilter.indices) {
            val j = (2 * i + k) % n // circular overlap
            output[j] += db4ScalingFilter[k] * approx[i] + db4WaveletFilter[k] * detail[i]
        }
    }
    return output
}

//@Preview(showBackground = true)
//@Composable
//fun MainContentPreview() {
//    BLE_TESTTheme {
//        Box(
//            modifier = Modifier.fillMaxSize(),
//            contentAlignment = Alignment.TopCenter
//        ) {
//            Column(
//                horizontalAlignment = Alignment.CenterHorizontally,
//                modifier = Modifier.padding(top = 30.dp)
//            ) {
//                MainContent(
//                    connectionStatus = if (connect_successful_flag) "Connected" else "Disconnected",
//                    isCollectingData = false,
//                    onConnectClick = {/* any functin here */ },
//                    onToggleDataCollection = { /* Handle data collection toggle */ },
//                    onResetClick = { /* Handle reset click */ }
//                )
//                Spacer(modifier = Modifier.size(30.dp)) // Add space between buttons and matrix
//                MatrixGrid(heatmapData = heatmapData)
//                Spacer(modifier = Modifier.size(2.dp)) //space between pressure and matrix
//                Text(
//                    text = "Pressure (mmHg)",
//                    fontSize = 12.sp,
//                    fontWeight = FontWeight.Bold,
//                    modifier = Modifier.padding(bottom = 10.dp, top = 10.dp)
//                )
//                GradientBar()
//                Spacer(modifier = Modifier.size(5.dp))
//                GradientLabels()
//            }
//        }
//    }
//}
