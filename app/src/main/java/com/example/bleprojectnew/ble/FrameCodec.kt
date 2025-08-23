package com.example.bleprojectnew.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

data class Frame(val id: Int, val ttl: Int, val payload: ByteArray)

object FrameCodec {
    private const val VERSION: Byte = 1

    fun make(payload: ByteArray, ttl: Int): ByteArray {
        val id = Random.nextInt()
        val bb = ByteBuffer.allocate(1 + 4 + 1 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(VERSION); bb.putInt(id); bb.put(ttl.toByte()); bb.put(payload)
        return bb.array()
    }

    fun parse(bytes: ByteArray): Frame? {
        if (bytes.size < 6) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bb.get() != VERSION) return null
        val id = bb.int
        val ttl = bb.get().toInt() and 0xFF
        return Frame(id, ttl, ByteArray(bb.remaining()).also { bb.get(it) })
    }

    fun decrementTtl(bytes: ByteArray): ByteArray? {
        val f = parse(bytes) ?: return null
        if (f.ttl <= 1) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        bb.position(1 + 4)
        bb.put((f.ttl - 1).toByte())
        return bytes
    }
}
