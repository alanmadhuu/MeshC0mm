package com.example.bleprojectnew.util

import kotlin.math.abs

object GpsReferenceManager {

    private const val MAX_ACCEPTABLE_DRIFT_METERS = 200.0

    private var refLat: Double? = null
    private var refLon: Double? = null
    private var timestamp: Long = 0L

    fun isSet(): Boolean = refLat != null && refLon != null

    fun get(): Pair<Double, Double>? {
        val lat = refLat ?: return null
        val lon = refLon ?: return null
        return lat to lon
    }

    fun updateIfBetter(
        lat: Double,
        lon: Double,
        ts: Long
    ): Boolean {

        // First reference always wins
        if (!isSet()) {
            set(lat, lon, ts)
            return true
        }

        // Prefer newer reference
        if (ts <= timestamp) return false

        // Reject insane jumps
        val drift = distanceMeters(
            refLat!!, refLon!!,
            lat, lon
        )

        if (drift > MAX_ACCEPTABLE_DRIFT_METERS) {
            return false
        }

        set(lat, lon, ts)
        return true
    }

    private fun set(lat: Double, lon: Double, ts: Long) {
        refLat = lat
        refLon = lon
        timestamp = ts
    }

    private fun distanceMeters(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        val dLat = (lat2 - lat1) * 111_000.0
        val dLon = (lon2 - lon1) *
                111_000.0 *
                kotlin.math.cos(Math.toRadians(lat1))
        return kotlin.math.sqrt(dLat * dLat + dLon * dLon)
    }
}
