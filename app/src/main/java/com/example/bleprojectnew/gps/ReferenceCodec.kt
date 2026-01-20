package com.example.bleprojectnew.util

import kotlin.math.roundToInt

object ReferenceCodec {

    fun encode(lat: Double, lon: Double): ByteArray {
        val latI = (lat * 1e6).toInt()
        val lonI = (lon * 1e6).toInt()

        return byteArrayOf(
            PacketType.GPS,

            ((latI ushr 24) and 0xFF).toByte(),
            ((latI ushr 16) and 0xFF).toByte(),
            ((latI ushr 8) and 0xFF).toByte(),
            (latI and 0xFF).toByte(),

            ((lonI ushr 24) and 0xFF).toByte(),
            ((lonI ushr 16) and 0xFF).toByte(),
            ((lonI ushr 8) and 0xFF).toByte(),
            (lonI and 0xFF).toByte()
        )
    }


    fun decode(bytes: ByteArray): Pair<Double, Double>? {
        if (bytes.size < 9) return null
        if (bytes[0] != PacketType.GPS) return null

        val latI =
            ((bytes[1].toInt() and 0xFF) shl 24) or
                    ((bytes[2].toInt() and 0xFF) shl 16) or
                    ((bytes[3].toInt() and 0xFF) shl 8) or
                    (bytes[4].toInt() and 0xFF)

        val lonI =
            ((bytes[5].toInt() and 0xFF) shl 24) or
                    ((bytes[6].toInt() and 0xFF) shl 16) or
                    ((bytes[7].toInt() and 0xFF) shl 8) or
                    (bytes[8].toInt() and 0xFF)

        return Pair(
            latI / 1e6,
            lonI / 1e6
        )
    }


}
