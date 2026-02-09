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

    private val dtnManager = DTNManager(
        scope = scope,
        advertise = { bytes ->
            advertiser.update(bytes)
        }
    )

    /** UI callback */
    var onPayload: ((Frame) -> Unit)? = null

    fun startMesh() {
        Log.d(TAG, "Mesh start")

        // 🔥 start advertising once
        advertiser.update(ByteArray(0))

        // start DTN scheduler
        dtnManager.start()

        // scan → DTN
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

    /** 🔥 FIXED: local echo + DTN inject */
    fun inject(payload: ByteArray, ttl: Int = 4, priority: Int = 1) {
        val frameBytes = FrameCodec.make(payload, ttl, priority)
        val frame = FrameCodec.parse(frameBytes) ?: return

        // 🔥 LOCAL DELIVERY (UI feedback)
        onPayload?.invoke(frame)

        dtnManager.inject(frame)

        Log.d(TAG, "INJECT id=${frame.id} ttl=$ttl prio=$priority")
    }

    // ================= PHASE 3 ADDITION =================
    /**
     * Called when a frame is successfully delivered to the server.
     * No existing DTN logic is modified — TTL & dedup already handle suppression.
     */
    fun markDelivered(frameId: Int) {
        Log.d(TAG, "PHASE3 delivered frameId=$frameId")
        // Intentionally minimal: DTNManager already limits rebroadcasting
    }
}
