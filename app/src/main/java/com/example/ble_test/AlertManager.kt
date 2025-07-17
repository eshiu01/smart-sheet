package com.example.ble_test

import android.util.Log

object AlertManager {
    private const val ROWS = 40
    private const val COLS = 40
    private const val CSV_DT_SEC = 1.0f
    private const val ALERT_DURATION_SEC = 3f

    // Continuous exceedance time per grid cell (seconds)
    private val exceedTime = Array(ROWS) { FloatArray(COLS) { 0f } }
    // Whether each grid cell has already issued an alert
    private val alerted    = Array(ROWS) { BooleanArray(COLS) { false } }

    fun reset() {
        for (r in 0 until ROWS) {
            for (c in 0 until COLS) {
                exceedTime[r][c] = 0f
                alerted[r][c] = false
            }
        }
    }

    fun checkAlerts
                (
        frame: Array<Float>,
        onAlert: (row: Int, col: Int, duration: Float, pressure: Float) -> Unit
    )
//                (frame: Array<Int?>, onAlert: (row: Int, col: Int, duration: Float) -> Unit)
    {
        for (r in 0 until ROWS) {
            for (c in 0 until COLS) {
                // 1) Get current pressure value at this cell (treat null as 0)
//                val P = frame[r * COLS + c] ?: 0
                val P: Float = frame[r * COLS + c]

                // 2) Calculate the new time assuming this cell stays over threshold
                val tNew = exceedTime[r][c] + CSV_DT_SEC
                val tMin = tNew / 60f


                // 3) Compute the safe pressure threshold for the current time
                val safeP = pressureThreshold(tMin)

                // 4) compare with the threshold
                //TODO:calibrate frame[] to be kPa?(done) add avg pressure= for .. sec?

                if (P >= safeP) {
                    exceedTime[r][c] = tNew
                    Log.d("DEBUG", "Cell ($r,$c) accumulating: ${exceedTime[r][c]}")
                } else {
                    exceedTime[r][c] = 0f
                    alerted[r][c] = false
                    continue
                }

                // compute how long we *should* wait at this pressure
                val injSec = timeToInjurySec(P)
                // 5) If pressure has exceeded threshold long enough and not yet alerted, trigger
                if (injSec != null &&
                    exceedTime[r][c] >= injSec &&
                    !alerted[r][c]
                ) {
                    onAlert(r, c, exceedTime[r][c], P)
                    alerted[r][c] = true
                }
            }
        }
    }
}
