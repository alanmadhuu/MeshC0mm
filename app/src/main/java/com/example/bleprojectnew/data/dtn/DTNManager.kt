package com.example.bleprojectnew.data.dtn

import com.example.bleprojectnew.ble.Frame
import com.example.bleprojectnew.ble.FrameCodec
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

class DTNManager(
    private val scope: CoroutineScope,
    private val advertise: suspend (ByteArray) -> Unit,
    private val maxQueueSize: Int = 100
) {

    /* =========================
       Internal Data Structures
       ========================= */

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
    private val seen = HashMap<Int, Long>()

    private val SEEN_TTL_MS = 2 * 60 * 1000L

    /* =========================
       Scheduler Parameters
       ========================= */

    private val BASE_INTERVAL_MS = 300L
    private val JITTER_MS = 200L
    private val P_PERSISTENCE = 0.7

    /* =========================
       Public API
       ========================= */

    /** Call this when a BLE frame is received */
    suspend fun onReceive(frame: Frame) {
        mutex.withLock {
            cleanupSeen()

            if (seen.containsKey(frame.id)) return
            seen[frame.id] = System.currentTimeMillis()

            if (!queue.containsKey(frame.id)) {
                enqueueInternal(
                    DTNBundle(
                        frameId = frame.id,
                        ttl = frame.ttl,
                        priority = frame.priority,
                        payload = frame.payload
                    )
                )
            }
        }
    }

    /** Inject locally generated frame into DTN (USED BY Repository) */
    fun inject(frame: Frame, priority: Int = 1) {
        val now = System.currentTimeMillis()

        scope.launch {
            mutex.withLock {
                // Mark as seen immediately (prevents self-loop)
                seen[frame.id] = now

                if (!queue.containsKey(frame.id)) {
                    enqueueInternal(
                        DTNBundle(
                            frameId = frame.id,
                            ttl = frame.ttl,
                            priority = priority,
                            payload = frame.payload,
                            createdAt = now
                        )
                    )
                }
            }
        }
    }

    /** Start DTN rebroadcast scheduler */
    fun start() {
        scope.launch {
            while (isActive) {
                transmitOnce()
                delay(BASE_INTERVAL_MS + Random.nextLong(JITTER_MS))
            }
        }
    }

    /** Stop everything (optional) */
    fun stop() {
        scope.cancel()
    }

    /* =========================
       Core DTN Logic
       ========================= */

    private suspend fun transmitOnce() {
        val bundle = pickNextBundle() ?: return

        if (Random.nextDouble() > P_PERSISTENCE) return

        val frameBytes = FrameCodec.make(
            payload = bundle.payload,
            ttl = bundle.ttl,
            priority = bundle.priority,
            id = bundle.frameId
        )

        val updated = FrameCodec.decrementTtlCopy(frameBytes)

        if (updated != null) {
            advertise(updated)

            mutex.withLock {
                bundle.ttl -= 1
                bundle.lastTxAt = System.currentTimeMillis()
            }
        } else {
            mutex.withLock {
                queue.remove(bundle.frameId)
            }
        }
    }

    private suspend fun pickNextBundle(): DTNBundle? = mutex.withLock {
        queue.values
            .filter { it.ttl > 0 }
            .sortedWith(
                compareByDescending<DTNBundle> { it.priority }
                    .thenByDescending { it.ttl }
                    .thenBy { it.lastTxAt }
            )
            .firstOrNull()
    }

    private fun enqueueInternal(bundle: DTNBundle) {
        if (queue.size >= maxQueueSize) {
            dropLowestPriority()
        }
        queue[bundle.frameId] = bundle
    }

    private fun dropLowestPriority() {
        val worst = queue.values
            .sortedWith(
                compareBy<DTNBundle> { it.priority }
                    .thenBy { it.ttl }
            )
            .firstOrNull()

        worst?.let { queue.remove(it.frameId) }
    }

    private fun cleanupSeen() {
        val now = System.currentTimeMillis()
        seen.entries.removeIf { now - it.value > SEEN_TTL_MS }
    }
}
