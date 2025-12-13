package com.example.bleprojectnew.data
import com.example.bleprojectnew.data.dtn.DTNManager

import android.bluetooth.BluetoothAdapter
import android.util.Log
import com.example.bleprojectnew.ble.*
import kotlinx.coroutines.*

private const val TAG = "MeshRepo"

class Repository(adapter: BluetoothAdapter) {

    private val scanner = FloodScanner()
    private val advertiser = FloodAdvertiser(adapter)

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /** DTN brain */
    private val dtnManager = DTNManager(
        scope = scope,
        advertise = { bytes : ByteArray ->
            advertiser.update(bytes)
        }
    )

    /** UI callback */
    var onPayload: ((Frame) -> Unit)? = null

    fun startMesh() {
        Log.d(TAG, "Mesh start")

        // Start DTN scheduler
        dtnManager.start()

        // Start BLE scanning
        scanner.start { bytes ->
            val frame = FrameCodec.parse(bytes) ?: run{
                Log.w(TAG, "Failed to parse incoming frame")
                return@start
            }

            // Forward to DTN layer
            scope.launch {
                dtnManager.onReceive(frame)
            }
            // UI gets only FIRST external deliveries
            onPayload?.invoke(frame)

        }
    }

    fun stopMesh() {
        Log.d(TAG, "Mesh stop")

        scanner.stop()
        advertiser.stop()
        dtnManager.stop()

        scope.coroutineContext.cancelChildren()
    }

    /** Inject local payload into DTN (same pipeline as remote frames) */
    fun inject(payload: ByteArray, ttl: Int = 4, priority: Int = 1) {
        val frameBytes = FrameCodec.make(payload, ttl, priority)
        val frame = FrameCodec.parse(frameBytes) ?: return

        dtnManager.inject(frame, priority)

        Log.d(TAG, "INJECT id=${frame.id} ttl=$ttl prio=$priority")
    }
}
