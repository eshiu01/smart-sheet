package com.example.ble_test

import kotlin.math.exp

    /**
     * Time-dependent injury threshold σ(t) from Gefen et al. 2009.
     *
     * @param tMin elapsed time in minutes
     * @return  threshold pressure in kPa
     */
    fun pressureThreshold(tMin: Float): Float {
        val K = 23f            // scale (kPa)
        val alpha = -0.15f     // slope (min⁻¹)
        val t0 = 95f           // inflection (min)
        val C = 8f             // offset (kPa)

        // Eq. (1): σ = K / [1 + e^{α (t - t0)}] + C
        return K / (1 + exp(alpha * (tMin - t0))) + C
    }
