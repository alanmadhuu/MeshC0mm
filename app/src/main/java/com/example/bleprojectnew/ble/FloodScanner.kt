package com.example.bleprojectnew.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.*
import android.os.ParcelUuid
import android.util.Log
import com.example.bleprojectnew.util.*
import java.util.UUID

class FloodScanner {

    private val scanner =
        BluetoothAdapter.getDefaultAdapter()?.bluetoothLeScanner

    private val svcUuid =
        ParcelUuid(UUID.fromString("f3641400-00b0-4240-ba50-05ca45bf8abc"))

    @SuppressLint("MissingPermission")
    fun start(onFrame: (ByteArray) -> Unit) {

        val filter = ScanFilter.Builder()
            .setServiceUuid(svcUuid)
            .build()

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()

        scanner?.startScan(
            listOf(filter),
            settings,
            object : ScanCallback() {

                override fun onScanResult(type: Int, result: ScanResult) {
                    val payload =
                        result.scanRecord?.getServiceData(svcUuid) ?: return

                    // ✅ CONTROL PLANE (NO DTN)
                    if (payload[0] == PacketType.GPS_REF_CTRL) {
                        ReferenceCodec.decode(payload)?.let { (lat, lon) ->
                            GpsReferenceManager.updateIfBetter(
                                lat, lon, System.currentTimeMillis()
                            )
                            Log.d("GPS_REF", "Anchor updated: $lat,$lon")
                        }
                        return
                    }

                    // ✅ DTN payloads only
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
