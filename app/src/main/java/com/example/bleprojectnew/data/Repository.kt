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

// Option B facts:
// - Primary ADV: Service UUID only
// - SCAN_RSP: Service Data (payload). FloodAdvertiser clamps to ~13 bytes.
class Repository(adapter: BluetoothAdapter) {

    private val scanner = FloodScanner()
    private val advertiser = FloodAdvertiser(adapter)

    // De-dup frame IDs we've seen
    private val seen = ConcurrentHashMap.newKeySet<Int>()

    // Simple cooldown so the same frame ID isn't re-flooded too rapidly
    private val cooldowns = ConcurrentHashMap<Int, Long>()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    var onPayload: ((Frame) -> Unit)? = null

    fun startMesh() {
        Log.d(TAG, "Mesh start: starting scanner")
        scanner.start { bytes ->
            val frame = FrameCodec.parse(bytes) ?: return@start

            val now = System.currentTimeMillis()
            val last = cooldowns[frame.id] ?: 0L
            val isNew = seen.add(frame.id)
            val cooledDown = now - last >= REFLOOD_COOLDOWN_MS

            if (isNew || cooledDown) {
                Log.d(TAG, "RECV id=${frame.id} ttl=${frame.ttl} len=${frame.payload.size} -> ${if (frame.ttl > 0) "rebroadcast" else "sink"}")
                onPayload?.invoke(frame)

                if (frame.ttl > 0) {
                    scope.launch {
                        // jitter to avoid bursts/collisions
                        delay(Random.nextLong(JITTER_MIN_MS, JITTER_MAX_MS))
                        FrameCodec.decrementTtl(bytes)?.let { next ->
                            cooldowns[frame.id] = System.currentTimeMillis()
                            advertiser.update(next) // FloodAdvertiser clamps for Option B
                        }
                    }
                }
            } else {
                Log.d(TAG, "DROP duplicate id=${frame.id}")
            }
        }
    }

    fun stopMesh() {
        Log.d(TAG, "Mesh stop: stopping scanner/advertiser")
        scanner.stop()
        advertiser.stop()
        seen.clear()
        cooldowns.clear()
        scope.coroutineContext.cancelChildren()
    }

    /** Inject a new payload from this phone. */
    fun inject(payload: ByteArray, ttl: Int = 4) {
        val bytes = FrameCodec.make(payload, ttl)
        advertiser.update(bytes) // FloodAdvertiser will clamp to ~13 bytes for Option B
        FrameCodec.parse(bytes)?.let { f ->
            seen.add(f.id)
            cooldowns[f.id] = System.currentTimeMillis()
            Log.d(TAG, "INJECT id=${f.id} ttl=${f.ttl} len=${f.payload.size}")
            // Optionally notify UI immediately:
            onPayload?.invoke(f)
        }
    }

    private companion object {
        const val REFLOOD_COOLDOWN_MS = 400L
        const val JITTER_MIN_MS = 80L
        const val JITTER_MAX_MS = 220L
    }
}
