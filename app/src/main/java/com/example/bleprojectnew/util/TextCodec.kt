package com.example.bleprojectnew.util

object TextCodec {

    fun encode(text: String): ByteArray {
        val data = text.toByteArray()
        return byteArrayOf(PacketType.TEXT) + data
    }

    fun decode(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        if (bytes[0] != PacketType.TEXT) return null
        return String(bytes, 1, bytes.size - 1)
    }
}
