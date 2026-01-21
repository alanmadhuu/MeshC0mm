package com.example.bleprojectnew.data

import android.bluetooth.BluetoothAdapter
import android.util.Log
import com.example.bleprojectnew.ble.*
import com.example.bleprojectnew.data.dtn.DTNManager
import kotlinx.coroutines.*

private const val TAG = "MeshRepo"

class Repository(adapter: BluetoothAdapter) {

    private val scanner = FloodScanner()
    private val advertiser = FloodAdvertiser(adapter)

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    // ✅ DTN brain (INSTANCE, not static)
    private val dtnManager = DTNManager(
        scope = scope,
        advertise = { bytes ->
            advertiser.update(bytes)
        }
    )

    /** UI callback (fires ONLY on first delivery) */
    var onPayload: ((Frame) -> Unit)? = null

    fun startMesh() {
        Log.d(TAG, "Mesh start")

        // ✅ start DTN scheduler
        dtnManager.start()

        // ✅ BLE scan → DTN
        scanner.start { bytes ->
            val frame = FrameCodec.parse(bytes) ?: return@start

            scope.launch {
                val delivered = dtnManager.onReceive(frame)
                if (delivered) {
                    onPayload?.invoke(frame)
                }
            }
        }
    }

    fun stopMesh() {
        Log.d(TAG, "Mesh stop")

        scanner.stop()
        advertiser.stop()
        dtnManager.stop()

        scope.coroutineContext.cancelChildren()
    }

    /** Inject local payload into DTN */
    fun inject(payload: ByteArray, ttl: Int = 4, priority: Int = 1) {
        val frameBytes = FrameCodec.make(payload, ttl, priority)
        val frame = FrameCodec.parse(frameBytes) ?: return

        dtnManager.inject(frame)

        Log.d(TAG, "INJECT id=${frame.id} ttl=$ttl prio=$priority")
    }
}
