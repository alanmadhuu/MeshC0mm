package com.example.bleprojectnew.ble

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

data class Frame(val id: Int, val ttl: Int,val priority:Int, val payload: ByteArray)

object FrameCodec {
    private const val VERSION: Byte = 1

    /*
     Frame layout:
     [ VERSION | FRAME_ID | TTL | PRIORITY | PAYLOAD ]
        1B        4B        1B      1B         N
    */

    /** Make a frame with a given id (for stable deduplication) */
    fun make(payload: ByteArray, ttl: Int, priority: Int, id: Int? = null): ByteArray {
        val frameId = id ?: Random.nextInt()
        val bb = ByteBuffer.allocate(1 + 4 + 1 + 1 +payload.size).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(VERSION)
        bb.putInt(frameId)
        bb.put(ttl.toByte())
        bb.put(priority.toByte())
        bb.put(payload)
        return bb.array()
    }

    fun parse(bytes: ByteArray): Frame? {
        if (bytes.size < 7) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bb.get() != VERSION) return null
        val id = bb.int
        val ttl = bb.get().toInt() and 0xFF
        val priority = bb.get().toInt() and 0xFF
        val payload = ByteArray(bb.remaining()).also { bb.get(it) }
        return Frame(id, ttl, priority,payload)
    }

    /**
     * Decrement TTL and return a **new** byte array with updated ttl.
     * Returns null( drops packet ) when ttl <= 1 (i.e. should not rebroadcast).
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
