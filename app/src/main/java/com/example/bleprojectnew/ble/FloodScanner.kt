package com.example.bleprojectnew.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.*
import android.os.ParcelUuid
import android.util.Log
import java.util.UUID

/**
 * FloodScanner (Option B)
 *
 * Filter on the 128-bit Service UUID (present in the *primary* ADV).
 * Extract payload from Service Data (delivered via SCAN_RSP on active scan).
 */
class FloodScanner {

    private val scanner: BluetoothLeScanner? =
        BluetoothAdapter.getDefaultAdapter()?.bluetoothLeScanner

    private val svcUuid = ParcelUuid(UUID.fromString("f3641400-00b0-4240-ba50-05ca45bf8abc"))
    private var internalCb: ScanCallback? = null

    // Primary advert contains this UUID — perfect for filtering.
    private val filter = ScanFilter.Builder()
        .setServiceUuid(svcUuid)
        .build()

    // Aggressive, active scanning with no batching.
    private val settings = ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
        .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
        .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
        .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
        .build()


    @SuppressLint("MissingPermission")
    fun start(onFrame: (ByteArray) -> Unit) {
        val s = scanner
        if (s == null) {
            Log.w(TAG, "BLE scanner is null (BT off or not supported)")
            return
        }
        if (internalCb != null) {
            // already running; stop then restart cleanly
            stop()
        }

        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val sr = result.scanRecord ?: return
                // Payload lives in Service Data (usually delivered with SCAN_RSP)
                val payload = sr.getServiceData(svcUuid)
                if (payload != null) {
                    Log.d(TAG, "hit addr=${result.device.address} rssi=${result.rssi} len=${payload.size}")
                    onFrame(payload)
                }
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                // We disabled batching; this won’t generally fire, but be defensive:
                for (r in results) onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, r)
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "onScanFailed code=$errorCode")
            }
        }
        internalCb = cb

        try {
            s.startScan(listOf(filter), settings, cb)
            Log.d(TAG, "startScan OK (OptionB UUID filter)")
        } catch (se: SecurityException) {
            Log.e(TAG, "startScan SecurityException (Nearby devices denied?)", se)
            internalCb = null
        } catch (t: Throwable) {
            Log.e(TAG, "startScan unexpected", t)
            internalCb = null
        }
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        val s = scanner
        val cb = internalCb
        if (s != null && cb != null) {
            try {
                s.stopScan(cb)
                Log.d(TAG, "stopScan OK")
            } catch (t: Throwable) {
                Log.w(TAG, "stopScan exception", t)
            }
        }
        internalCb = null
    }

    private companion object { const val TAG = "MeshScanner" }
}
