package com.example.bleprojectnew.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.*
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean

class FloodAdvertiser(adapter: BluetoothAdapter) {

    private val advertiser: BluetoothLeAdvertiser? =
        adapter.bluetoothLeAdvertiser

    private var advSet: AdvertisingSet? = null
    private val isAdvertising = AtomicBoolean(false)

    companion object {
        private const val TAG = "MeshAdv"
        const val COMPANY_ID = 0x1234
    }

    private fun params() =
        AdvertisingSetParameters.Builder()
            .setLegacyMode(true)
            .setScannable(true)
            .setConnectable(false)
            .setInterval(AdvertisingSetParameters.INTERVAL_HIGH)
            .build()

    // ================= DTN PATH =================

    /**
     * Update advertising payload.
     * If advertising is not running yet, it will be started automatically.
     */
    @SuppressLint("MissingPermission")
    fun update(bytes: ByteArray) {
        if (!isAdvertising.get()) {
            Log.d(TAG, "Advertising not active, starting now")
            start(bytes)
            return
        }

        val s = advSet ?: return

        val scanRsp = AdvertiseData.Builder()
            .addManufacturerData(COMPANY_ID, bytes)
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

    // ================= START =================

    @SuppressLint("MissingPermission")
    private fun start(bytes: ByteArray) {
        val a = advertiser ?: return

        val primary = AdvertiseData.Builder()
            .addManufacturerData(COMPANY_ID, bytes)
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()

        a.startAdvertisingSet(
            params(),
            primary,
            null,
            null,
            null,
            object : AdvertisingSetCallback() {

                override fun onAdvertisingSetStarted(
                    set: AdvertisingSet?,
                    txPower: Int,
                    status: Int
                ) {
                    if (status != AdvertisingSetCallback.ADVERTISE_SUCCESS) {
                        Log.w(TAG, "Advertising start failed status=$status")
                        return
                    }

                    advSet = set
                    isAdvertising.set(true)
                    Log.d(TAG, "Advertising started")
                }

                override fun onAdvertisingSetStopped(
                    advertisingSet: AdvertisingSet?
                ) {
                    advSet = null
                    isAdvertising.set(false)
                    Log.d(TAG, "Advertising stopped")
                }
            }
        )
    }

    // ================= STOP =================

    fun stop() {
        advSet = null
        isAdvertising.set(false)
    }
}
