package com.example.bleprojectnew.util

import kotlin.math.cos

object RelativeGpsCodec {

    private const val METERS_PER_DEG = 111_000.0

    fun encode(lat: Double, lon: Double): ByteArray? {
        val ref = GpsReferenceManager.get() ?: return null
        val (refLat, refLon) = ref

        val dNorth = ((lat - refLat) * METERS_PER_DEG).toInt()
        val dEast = ((lon - refLon) *
                METERS_PER_DEG *
                cos(Math.toRadians(refLat))).toInt()

        if (dNorth !in Short.MIN_VALUE..Short.MAX_VALUE) return null
        if (dEast !in Short.MIN_VALUE..Short.MAX_VALUE) return null

        return byteArrayOf(
            PacketType.GPS_REL,
            (dNorth shr 8).toByte(),
            dNorth.toByte(),
            (dEast shr 8).toByte(),
            dEast.toByte(),
            checksum(dNorth, dEast)
        )
    }

    fun decode(bytes: ByteArray): Pair<Double, Double>? {
        if (bytes.size < 6) return null
        if (bytes[0] != PacketType.GPS_REL) return null

        val ref = GpsReferenceManager.get() ?: return null
        val (refLat, refLon) = ref

        val dNorth =
            ((bytes[1].toInt() shl 8) or (bytes[2].toInt() and 0xFF))
                .toShort().toInt()

        val dEast =
            ((bytes[3].toInt() shl 8) or (bytes[4].toInt() and 0xFF))
                .toShort().toInt()

        val lat = refLat + dNorth / 111_000.0
        val lon = refLon + dEast /
                (111_000.0 * kotlin.math.cos(Math.toRadians(refLat)))

        return lat to lon
    }


    private fun checksum(n: Int, e: Int): Byte =
        ((n xor e) and 0xFF).toByte()
}
