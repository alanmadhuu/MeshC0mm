package com.example.bleprojectnew.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.*
import android.os.ParcelUuid
import java.util.UUID

class FloodAdvertiser(adapter: BluetoothAdapter) {
    private val advertiser = adapter.bluetoothLeAdvertiser
    private val svcUuid = ParcelUuid(UUID.fromString("0000abcd-0000-1000-8000-00805f9b34fb"))
    private var cb: AdvertisingSetCallback? = null

    @SuppressLint("MissingPermission")
    fun start(frame: ByteArray) {
        val params = AdvertisingSetParameters.Builder()
            .setLegacyMode(true)  // best background compatibility
            .setScannable(true)
            .setConnectable(false)
            .setInterval(AdvertisingSetParameters.INTERVAL_MEDIUM)
            .build()

        val data = AdvertiseData.Builder()
            .addServiceUuid(svcUuid)
            .addServiceData(svcUuid, frame) // keep small (<= ~20 bytes ideal)
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()

        val callback = object : AdvertisingSetCallback() {}
        cb = callback
        advertiser.startAdvertisingSet(params, data, null, null, null, callback)
    }

    @SuppressLint("MissingPermission")
    fun update(frame: ByteArray) { stop(); start(frame) }

    @SuppressLint("MissingPermission")
    fun stop() {
        cb?.let { advertiser.stopAdvertisingSet(it) }
        cb = null
    }
}
