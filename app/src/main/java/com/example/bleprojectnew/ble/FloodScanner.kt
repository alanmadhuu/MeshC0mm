package com.example.bleprojectnew.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.*
import android.os.ParcelUuid
import java.util.UUID

class FloodScanner {
    private val scanner = BluetoothAdapter.getDefaultAdapter().bluetoothLeScanner
    private val svcUuid = ParcelUuid(UUID.fromString("0000abcd-0000-1000-8000-00805f9b34fb"))
    private var internalCb: ScanCallback? = null

    private val filter = ScanFilter.Builder().setServiceUuid(svcUuid).build()
    private val settings = ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
        .build()

    @SuppressLint("MissingPermission")
    fun start(onFrame: (ByteArray) -> Unit) {
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                result.scanRecord?.getServiceData(svcUuid)?.let(onFrame)
            }
        }
        internalCb = cb
        scanner.startScan(listOf(filter), settings, cb)
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        internalCb?.let { scanner.stopScan(it) }
        internalCb = null
    }
}
