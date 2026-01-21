package com.example.bleprojectnew.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.*
import android.os.ParcelUuid
import android.util.Log
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class FloodAdvertiser(adapter: BluetoothAdapter) {

    private val advertiser: BluetoothLeAdvertiser? = adapter.bluetoothLeAdvertiser
    private val svcUuid =
        ParcelUuid(UUID.fromString("f3641400-00b0-4240-ba50-05ca45bf8abc"))

    private var advSet: AdvertisingSet? = null
    private val isAdvertising = AtomicBoolean(false)

    companion object {
        private const val TAG = "MeshAdv"
        private const val MAX_SCAN_RSP_PAYLOAD = 13
    }

    private fun params() =
        AdvertisingSetParameters.Builder()
            .setLegacyMode(true)
            .setScannable(true)
            .setConnectable(false)
            .setInterval(AdvertisingSetParameters.INTERVAL_HIGH)
            .build()

    // ================= DTN PATH =================

    @SuppressLint("MissingPermission")
    fun update(bytes: ByteArray) {
        val s = advSet ?: return

        val scanRsp = AdvertiseData.Builder()
            .addServiceData(svcUuid, bytes.safeClamp(MAX_SCAN_RSP_PAYLOAD))
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()

        try {
            s.setScanResponseData(scanRsp)
            Log.d(TAG, "DTN update len=${bytes.size}")
        } catch (t: Throwable) {
            Log.w(TAG, "DTN update failed", t)
        }
    }

    // ================= CONTROL PLANE =================

    @SuppressLint("MissingPermission")
    fun sendControl(bytes: ByteArray) {
        val a = advertiser ?: return

        val primary = AdvertiseData.Builder()
            .addServiceUuid(svcUuid)
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()

        val scanRsp = AdvertiseData.Builder()
            .addServiceData(
                svcUuid,
                bytes.safeClamp(MAX_SCAN_RSP_PAYLOAD) // ✅ CRITICAL FIX
            )
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()

        a.startAdvertisingSet(
            params(),
            primary,
            scanRsp,
            null,
            null,
            object : AdvertisingSetCallback() {
                override fun onAdvertisingSetStarted(
                    set: AdvertisingSet?,
                    txPower: Int,
                    status: Int
                ) {
                    advSet = set
                    Log.d(TAG, "GPS REF advertised (len=${bytes.size})")
                }

                override fun onAdvertisingSetStopped(advertisingSet: AdvertisingSet?) {
                    advSet = null
                    isAdvertising.set(false)
                }
            }
        )
    }

    fun stop() {
        advSet = null
        isAdvertising.set(false)
    }

    // ================= HELPERS =================

    private fun ByteArray.safeClamp(max: Int): ByteArray =
        if (size > max) copyOf(max) else this
}
