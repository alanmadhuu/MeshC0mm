package com.example.bleprojectnew.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.*
import android.util.Log

class FloodScanner {

    private val scanner =
        BluetoothAdapter.getDefaultAdapter()?.bluetoothLeScanner

    @SuppressLint("MissingPermission")
    fun start(onFrame: (ByteArray) -> Unit) {

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanner?.startScan(
            null, // ❗ no service filter in Option 1
            settings,
            object : ScanCallback() {

                override fun onScanResult(
                    callbackType: Int,
                    result: ScanResult
                ) {
                    val payload =
                        result.scanRecord
                            ?.getManufacturerSpecificData(
                                FloodAdvertiser.COMPANY_ID
                            )
                            ?: return

                    onFrame(payload)
                }

                override fun onScanFailed(errorCode: Int) {
                    Log.w("MeshScanner", "scan failed code=$errorCode")
                }
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        scanner?.stopScan(object : ScanCallback() {})
    }
}
