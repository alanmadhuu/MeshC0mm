package com.example.bleprojectnew.util

import java.nio.ByteBuffer
import java.nio.ByteOrder

object GpsCodec {

    fun encode(lat: Double, lon: Double): ByteArray {
        val bb = ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(PacketType.GPS)
        bb.putInt((lat * 1_000_000).toInt())
        bb.putInt((lon * 1_000_000).toInt())
        return bb.array()
    }

    fun decode(bytes: ByteArray): Pair<Double, Double>? {
        if (bytes.size != 9) return null
        if (bytes[0] != PacketType.GPS) return null

        val bb = ByteBuffer.wrap(bytes, 1, 8)
            .order(ByteOrder.LITTLE_ENDIAN)

        val lat = bb.int / 1_000_000.0
        val lon = bb.int / 1_000_000.0
        return lat to lon
    }
}
