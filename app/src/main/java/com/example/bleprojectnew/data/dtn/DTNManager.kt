package com.example.bleprojectnew.data.dtn

import android.util.Log
import com.example.bleprojectnew.ble.Frame
import com.example.bleprojectnew.ble.FrameCodec
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.selects.onTimeout
import kotlin.random.Random

class DTNManager(
    private val scope: CoroutineScope,
    private val advertise: suspend (ByteArray) -> Unit,
    private val maxQueueSize: Int = 100
) {

    data class DTNBundle(
        val frameId: Int,
        var ttl: Int,
        val priority: Int,
        val payload: ByteArray,
        val createdAt: Long = System.currentTimeMillis(),
        var lastTxAt: Long = 0L
    )

    private val mutex = Mutex()
    private val queue = LinkedHashMap<Int, DTNBundle>()
    private val seen = HashMap<Long, Long>()

    private val SEEN_TTL_MS = 2 * 60 * 1000L
    private val BUNDLE_LIFETIME_MS = 60 * 1000L

    private val TX_INTERVAL_MS = 300L
    private val RETRY_GUARD_MS = 800L
    private val P_PERSISTENCE = 0.7

    // 🔑 Wake-up signal for TX loop (NO logic change)
    private val txSignal = Channel<Unit>(Channel.CONFLATED)

    // ----------------- DEDUP -----------------

    private fun dedupKey(frame: Frame): Long =
        (frame.id.toLong() shl 32) xor frame.payload.contentHashCode().toLong()

    // ----------------- RX -----------------

    suspend fun onReceive(frame: Frame): Boolean = mutex.withLock {
        cleanupSeen()

        val key = dedupKey(frame)
        if (seen.containsKey(key)) {
            Log.d("DTN", "DROP duplicate key=$key id=${frame.id}")
            return false
        }

        if (frame.ttl <= 1) {
            seen[key] = System.currentTimeMillis()
            return false
        }

        seen[key] = System.currentTimeMillis()

        enqueueInternal(
            DTNBundle(
                frameId = frame.id,
                ttl = frame.ttl - 1,
                priority = frame.priority,
                payload = frame.payload
            )
        )

        // 🔑 wake TX loop
        txSignal.trySend(Unit)

        Log.d("DTN", "DELIVER id=${frame.id}")
        return true
    }

    // ----------------- INJECT -----------------
    // ❗ inject NEVER transmits directly (unchanged behavior)
    fun inject(frame: Frame) {
        scope.launch {
            mutex.withLock {
                seen[dedupKey(frame)] = System.currentTimeMillis()
                enqueueInternal(
                    DTNBundle(
                        frameId = frame.id,
                        ttl = frame.ttl,
                        priority = frame.priority,
                        payload = frame.payload
                    )
                )
            }

            // 🔑 wake TX loop
            txSignal.trySend(Unit)
        }
    }

    // ----------------- TX LOOP -----------------

    fun start() {
        scope.launch {
            while (isActive) {
                select<Unit> {
                    txSignal.onReceive { }
                    onTimeout(TX_INTERVAL_MS) { }
                }
                tryTransmit()
            }
        }
    }

    fun stop() {
        scope.cancel()
    }

    // ----------------- TRANSMIT -----------------

    private suspend fun tryTransmit() {
        val bundle = pickNextBundle() ?: return

        if (Random.nextDouble() > P_PERSISTENCE) return

        val now = System.currentTimeMillis()

        if (now - bundle.lastTxAt < RETRY_GUARD_MS) return

        if (now - bundle.createdAt > BUNDLE_LIFETIME_MS) {
            mutex.withLock { queue.remove(bundle.frameId) }
            return
        }

        val bytes = FrameCodec.make(
            payload = bundle.payload,
            ttl = bundle.ttl,
            priority = bundle.priority,
            id = bundle.frameId
        )

        advertise(bytes)

        mutex.withLock {
            bundle.lastTxAt = now
        }

        Log.d("DTN", "TX id=${bundle.frameId}")
    }

    private suspend fun pickNextBundle(): DTNBundle? = mutex.withLock {
        queue.values
            .filter { it.ttl > 0 }
            .sortedWith(
                compareByDescending<DTNBundle> { it.priority }
                    .thenBy { it.lastTxAt }
            )
            .firstOrNull()
    }

    private fun enqueueInternal(bundle: DTNBundle) {
        if (queue.size >= maxQueueSize) {
            queue.remove(queue.entries.first().key)
        }
        queue[bundle.frameId] = bundle
    }

    private fun cleanupSeen() {
        val now = System.currentTimeMillis()
        seen.entries.removeIf { now - it.value > SEEN_TTL_MS }
    }
}
