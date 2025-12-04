package com.example.bleprojectnew.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

data class Frame(val id: Int, val ttl: Int, val payload: ByteArray)

object FrameCodec {
    private const val VERSION: Byte = 1

    /** Make a frame with a given id (for stable deduplication) */
    fun make(payload: ByteArray, ttl: Int, id: Int? = null): ByteArray {
        val frameId = id ?: Random.nextInt()
        val bb = ByteBuffer.allocate(1 + 4 + 1 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(VERSION)
        bb.putInt(frameId)
        bb.put(ttl.toByte())
        bb.put(payload)
        return bb.array()
    }

    fun parse(bytes: ByteArray): Frame? {
        if (bytes.size < 6) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bb.get() != VERSION) return null
        val id = bb.int
        val ttl = bb.get().toInt() and 0xFF
        val payload = ByteArray(bb.remaining()).also { bb.get(it) }
        return Frame(id, ttl, payload)
    }

    /**
     * Decrement TTL and return a **new** byte array with updated ttl.
     * Returns null when ttl <= 1 (i.e. should not rebroadcast).
     */
    fun decrementTtlCopy(bytes: ByteArray): ByteArray? {
        val f = parse(bytes) ?: return null
        if (f.ttl <= 1) return null
        val newBytes = bytes.copyOf()
        // position for ttl is 1 + 4
        val pos = 1 + 4
        newBytes[pos] = (f.ttl - 1).toByte()
        return newBytes
    }
}
