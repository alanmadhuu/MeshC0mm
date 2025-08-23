package com.example.bleprojectnew.data

import android.bluetooth.BluetoothAdapter
import com.example.bleprojectnew.ble.FloodAdvertiser
import com.example.bleprojectnew.ble.FloodScanner
import com.example.bleprojectnew.ble.Frame
import com.example.bleprojectnew.ble.FrameCodec
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

class Repository(adapter: BluetoothAdapter) {
    private val scanner = FloodScanner()
    private val advertiser = FloodAdvertiser(adapter)
    private val seen = ConcurrentHashMap.newKeySet<Int>()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    var onPayload: ((Frame) -> Unit)? = null

    fun startMesh() {
        scanner.start { bytes ->
            val frame = FrameCodec.parse(bytes) ?: return@start
            if (seen.add(frame.id)) {
                onPayload?.invoke(frame)

                scope.launch {
                    delay(Random.nextLong(80, 220)) // jitter to avoid bursts
                    FrameCodec.decrementTtl(bytes)?.let { advertiser.update(it) }
                }
            }
        }
    }

    fun stopMesh() {
        scanner.stop()
        advertiser.stop()
        seen.clear()
        scope.coroutineContext.cancelChildren()
    }

    /** Inject a new payload from this phone. */
    fun inject(payload: ByteArray, ttl: Int = 4) {
        val bytes = FrameCodec.make(payload, ttl)
        advertiser.update(bytes)
        FrameCodec.parse(bytes)?.let { seen.add(it.id) }
    }
}
