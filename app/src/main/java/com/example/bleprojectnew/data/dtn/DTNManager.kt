package com.example.bleprojectnew.data.dtn

import android.util.Log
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

    /* =========================
       Time-based safety limits
       ========================= */

    private val SEEN_TTL_MS = 2 * 60 * 1000L       // dedup window
    private val BUNDLE_LIFETIME_MS = 60 * 1000L   // emergency-safe expiry

    /* =========================
       Scheduler Parameters
       ========================= */

    private val BASE_INTERVAL_MS = 300L
    private val JITTER_MS = 200L
    private val P_PERSISTENCE = 0.7

    /* =========================
       Public API
       ========================= */

    /**
     * Called when a BLE frame is received.
     * Returns true ONLY if this is the first valid delivery.
     */
    suspend fun onReceive(frame: Frame): Boolean {
        mutex.withLock {
            cleanupSeen()

            // 🔒 Dedup
            if (seen.containsKey(frame.id)) {
                Log.d("DTN", "DROP duplicate id=${frame.id}")
                return false
            }

            // ⛔ TTL exhausted
            if (frame.ttl <= 1) {
                Log.d("DTN", "DROP ttl-expired id=${frame.id}")
                seen[frame.id] = System.currentTimeMillis()
                return false
            }

            // ✅ First delivery
            Log.d("DTN", "DELIVER to app id=${frame.id} ttl=${frame.ttl}")

            seen[frame.id] = System.currentTimeMillis()

            // 🔑 TTL is consumed HERE (on receive, not transmit)
            val forwardedTtl = frame.ttl - 1

            enqueueInternal(
                DTNBundle(
                    frameId = frame.id,
                    ttl = forwardedTtl,
                    priority = frame.priority,
                    payload = frame.payload
                )
            )

            return true
        }
    }

    /**
     * Inject locally created frame.
     * TTL is NOT decremented here.
     */
    fun inject(frame: Frame, priority: Int = 1) {
        val now = System.currentTimeMillis()

        scope.launch {
            mutex.withLock {
                // Prevent self-loop
                seen[frame.id] = now

                enqueueInternal(
                    DTNBundle(
                        frameId = frame.id,
                        ttl = frame.ttl,
                        priority = priority,
                        payload = frame.payload,
                        createdAt = now
                    )
                )

                Log.d("DTN", "INJECT id=${frame.id} ttl=${frame.ttl}")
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

    /** Stop everything */
    fun stop() {
        scope.cancel()
    }

    /* =========================
       Core DTN Logic
       ========================= */

    private suspend fun transmitOnce() {
        val bundle = pickNextBundle() ?: return

        // Probabilistic flooding
        if (Random.nextDouble() > P_PERSISTENCE) return

        // Time-based safety expiry
        if (System.currentTimeMillis() - bundle.createdAt > BUNDLE_LIFETIME_MS) {
            Log.d("DTN", "DROP time-expired id=${bundle.frameId}")
            mutex.withLock { queue.remove(bundle.frameId) }
            return
        }

        Log.d(
            "DTN",
            "TX id=${bundle.frameId} ttl=${bundle.ttl} prio=${bundle.priority}"
        )

        val frameBytes = FrameCodec.make(
            payload = bundle.payload,
            ttl = bundle.ttl,
            priority = bundle.priority,
            id = bundle.frameId
        )

        advertise(frameBytes)

        mutex.withLock {
            bundle.lastTxAt = System.currentTimeMillis()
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

        worst?.let {
            Log.d("DTN", "DROP queue-full id=${it.frameId}")
            queue.remove(it.frameId)
        }
    }

    private fun cleanupSeen() {
        val now = System.currentTimeMillis()
        seen.entries.removeIf { now - it.value > SEEN_TTL_MS }
    }
}
