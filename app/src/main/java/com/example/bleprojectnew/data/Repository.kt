package com.example.bleprojectnew.data

import android.bluetooth.BluetoothAdapter
import android.util.Log
import com.example.bleprojectnew.ble.FloodAdvertiser
import com.example.bleprojectnew.ble.FloodScanner
import com.example.bleprojectnew.ble.Frame
import com.example.bleprojectnew.ble.FrameCodec
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

private const val TAG = "MeshRepo"

class Repository(adapter: BluetoothAdapter) {

    private val scanner = FloodScanner()
    private val advertiser = FloodAdvertiser(adapter)

    // Deduplication (frameId -> lastSeenTimestamp)
    private val seenSet = ConcurrentHashMap<Int, Long>()

    // Last time this node rebroadcasted this frame
    private val lastFlood = ConcurrentHashMap<Int, Long>()

    // Retry state
    data class RetryState(
        var nextDelay: Long = INITIAL_BACKOFF_MS,
        @Volatile var scheduled: Boolean = false,
        val frameBytes: ByteArray
    )
    private val retryMap = ConcurrentHashMap<Int, RetryState>()

    // DTN queue (store frames for later forwarding)
    private val dtnQueue = ConcurrentHashMap<Int, ByteArray>()

    var onPayload: ((Frame) -> Unit)? = null
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    fun startMesh() {
        Log.d(TAG, "Mesh start: starting scanner")

        scanner.start { bytes ->
            val frame = FrameCodec.parse(bytes) ?: run {
                Log.w(TAG, "Failed to parse incoming frame")
                return@start
            }

            val now = System.currentTimeMillis()
            cleanupSeenSet(now)

            // -------------------------------------------------
            // TRUE DEDUP: markSeen FIRST **before touching UI**
            // -------------------------------------------------
            val prev = seenSet.putIfAbsent(frame.id, now)
            val isNew = prev == null

            val fromSelf = dtnQueue.containsKey(frame.id)

            // -------------------------------------------------
            // UI ONLY for NEW external messages
            // -------------------------------------------------
            if (isNew && !fromSelf) {
                onPayload?.invoke(frame)
                Log.d(TAG, "UI: FIRST external id=${frame.id}")
            }

            if (frame.ttl <= 0) {
                Log.d(TAG, "TTL zero → drop id=${frame.id}")
                return@start
            }

            if (isNew) {
                // -------------------------------------------------
                // FIRST SEEN → always rebroadcast once
                // -------------------------------------------------
                Log.d(TAG, "FIRST SEEN → rebroadcast id=${frame.id}")
                rebroadcast(frame.id, bytes)
                return@start
            }

            // -----------------------------------------------------
            // DUPLICATE PATH (UI suppressed completely)
            // -----------------------------------------------------
            val passedP = rollPersistence(frame.id)

            if (!passedP) {
                Log.d(TAG, "DUPLICATE → p-skip id=${frame.id}")

                retryMap.putIfAbsent(frame.id, RetryState(frameBytes = bytes))
                dtnQueue[frame.id] = bytes

                scheduleRetry(frame.id)
                return@start
            }

            // -----------------------------------------------------
            // DUPLICATE but p passed → rebroadcast once
            // -----------------------------------------------------
            Log.d(TAG, "DUPLICATE → p passed → rebroadcast id=${frame.id}")
            rebroadcast(frame.id, bytes)

            retryMap.remove(frame.id)
            dtnQueue.remove(frame.id)
        }
    }

    fun stopMesh() {
        scanner.stop()
        advertiser.stop()
        seenSet.clear()
        lastFlood.clear()
        retryMap.clear()
        dtnQueue.clear()
        scope.coroutineContext.cancelChildren()
    }

    fun inject(payload: ByteArray, ttl: Int = 4) {
        val msgId = Random.nextInt()
        val bytes = FrameCodec.make(payload, ttl, msgId)

        val now = System.currentTimeMillis()

        // mark as seen immediately
        seenSet[msgId] = now
        lastFlood[msgId] = now
        dtnQueue[msgId] = bytes

        advertiser.update(bytes)
        Log.d(TAG, "INJECT id=$msgId ttl=$ttl")

        retryMap[msgId] = RetryState(frameBytes = bytes)
    }

    // -------------------------------------------------------------------
    // Rebroadcast helpers
    // -------------------------------------------------------------------
    private fun rebroadcast(id: Int, bytes: ByteArray) {
        scope.launch {
            val jitter = Random.nextLong(JITTER_MIN_MS, JITTER_MAX_MS)
            delay(jitter)

            FrameCodec.decrementTtlCopy(bytes)?.let { next ->
                advertiser.update(next)
                lastFlood[id] = System.currentTimeMillis()
                Log.d(TAG, "REBROADCAST id=$id jitter=${jitter}ms")

                retryMap.remove(id)
                dtnQueue.remove(id)
            } ?: Log.d(TAG, "REBROADCAST aborted id=$id ttl<=1")
        }
    }

    private fun rollPersistence(id: Int): Boolean {
        val roll = Random.nextDouble()
        val allow = roll < P_PERSISTENCE
        Log.d(TAG, "p-persist id=$id roll=$roll result=$allow")
        return allow
    }

    // -------------------------------------------------------------------
    // Retry logic
    // -------------------------------------------------------------------
    private fun scheduleRetry(id: Int) {
        val state = retryMap.getOrPut(id) {
            val bytes = dtnQueue[id] ?: return
            RetryState(frameBytes = bytes)
        }

        if (state.scheduled) {
            Log.d(TAG, "Retry already scheduled id=$id")
            return
        }

        val last = lastFlood[id] ?: 0L
        val now = System.currentTimeMillis()

        if (now - last < MIN_RETRY_SUPPRESSION_MS) {
            Log.d(TAG, "Recent flood → skip retry id=$id")
            retryMap.remove(id)
            dtnQueue.remove(id)
            return
        }

        state.scheduled = true

        scope.launch {
            delay(state.nextDelay)

            state.scheduled = false

            Log.d(TAG, "RETRY execute id=$id delay=${state.nextDelay}")

            rebroadcast(id, state.frameBytes)

            state.nextDelay = (state.nextDelay * BACKOFF_MULTIPLIER).toLong()
                .coerceAtMost(MAX_BACKOFF_MS)
        }
    }

    private fun cleanupSeenSet(now: Long) {
        val cutoff = now - SEEN_TTL_MS
        val iterator = seenSet.entries.iterator()
        while (iterator.hasNext()) {
            val e = iterator.next()
            if (e.value < cutoff) iterator.remove()
        }
    }
    private companion object {
        // ---------------------------------------------
// Flooding constants
// ---------------------------------------------
        private const val P_PERSISTENCE = 0.5        // 50% chance for duplicates
        private const val JITTER_MIN_MS = 50L
        private const val JITTER_MAX_MS = 250L

        // ---------------------------------------------
// Retry / Backoff constants
// ---------------------------------------------
        private const val INITIAL_BACKOFF_MS = 1000L       // 1 sec
        private const val BACKOFF_MULTIPLIER = 2.0         // exponential growth
        private const val MAX_BACKOFF_MS = 15000L          // cap at 15 sec
        private const val MIN_RETRY_SUPPRESSION_MS = 3000L // don't retry if rebroadcasted recently

        // ---------------------------------------------
// TTL Enforcement
// ---------------------------------------------
        private const val SEEN_TTL_MS = 7

    }
}
