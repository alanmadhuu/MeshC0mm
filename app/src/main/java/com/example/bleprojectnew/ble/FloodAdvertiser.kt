package com.example.bleprojectnew.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.*
import android.os.ParcelUuid
import android.util.Log
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * FloodAdvertiser (Option B)
 *
 * Primary ADV: contains only the 128-bit Service UUID (so packets are small and reliable).
 * Scan Response: contains Service Data (svcUuid + payload). This gives ~13 bytes payload
 * in the legacy 31-byte advertisement budget (better than ~10 bytes when Service Data is in primary).
 *
 * Updates are applied in-place via AdvertisingSet.setScanResponseData(...) when possible.
 */
class FloodAdvertiser(adapter: BluetoothAdapter) {

    private val advertiser: BluetoothLeAdvertiser? = adapter.bluetoothLeAdvertiser
    private val svcUuid = ParcelUuid(UUID.fromString("f3641400-00b0-4240-ba50-05ca45bf8abc"))
    private var cb: AdvertisingSetCallback? = null
    private val isAdvertising = AtomicBoolean(false)

    // Keep a reference to the active AdvertisingSet so we can update scan response in-place
    private var advSet: AdvertisingSet? = null

    // LEGACY: when using primary UUID + scan response Service Data, safe payload ~13 bytes
    private companion object {
        const val TAG = "MeshAdv"
        const val MAX_PAYLOAD_IN_SCAN_RESPONSE = 13
    }

    private fun params() = AdvertisingSetParameters.Builder()
        .setLegacyMode(true)
        .setScannable(true)         // we DO want a scan response to carry service data
        .setConnectable(false)
        .setInterval(AdvertisingSetParameters.INTERVAL_HIGH)
        .build()

    @SuppressLint("MissingPermission")
    fun start(frame: ByteArray) {
        val a = advertiser
        if (a == null) {
            Log.w(TAG, "BLE advertiser is null (BT off or not supported)")
            safeReset()
            return
        }

        // If already advertising, we attempt an in-place update instead of stop/start.
        if (!isAdvertising.compareAndSet(false, true)) {
            // already advertising — try to update in place
            try {
                update(frame)
                return
            } catch (t: Throwable) {
                // fallback to restart if update fails
                Log.w(TAG, "in-place update failed, restarting advertising", t)
                stopInternal(a)
            }
        }

        // Primary advertise data: only UUID list (keeps primary packet small)
        val primary = AdvertiseData.Builder()
            .addServiceUuid(svcUuid)
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()

        // Scan response: service data (uuid + payload). Clamp to safe legacy size.
        val scanRsp = AdvertiseData.Builder()
            .addServiceData(svcUuid, frame.safeClamp(MAX_PAYLOAD_IN_SCAN_RESPONSE))
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()

        val callback = object : AdvertisingSetCallback() {
            override fun onAdvertisingSetStarted(set: AdvertisingSet?, txPower: Int, status: Int) {
                Log.d(TAG, "onAdvertisingSetStarted status=$status set=${set != null}")
                advSet = set
            }
            override fun onAdvertisingSetStopped(advertisingSet: AdvertisingSet?) {
                Log.d(TAG, "onAdvertisingSetStopped")
                advSet = null
                safeReset()
            }
            override fun onAdvertisingEnabled(advertisingSet: AdvertisingSet?, enabled: Boolean, status: Int) {
                Log.d(TAG, "onAdvertisingEnabled enabled=$enabled status=$status")
            }
        }
        cb = callback

        try {
            a.startAdvertisingSet(params(), primary, scanRsp, null, null, callback)
            Log.d(TAG, "startAdvertisingSet OK (scanRspLen=${scanRsp.toString().length} payloadLen=${frame.size})")
        } catch (se: SecurityException) {
            Log.e(TAG, "startAdvertisingSet SecurityException (Nearby devices denied?)", se)
            safeReset()
        } catch (ise: IllegalStateException) {
            Log.e(TAG, "startAdvertisingSet IllegalStateException", ise)
            safeReset()
        } catch (t: Throwable) {
            Log.e(TAG, "startAdvertisingSet unexpected", t)
            safeReset()
        }
    }

    @SuppressLint("MissingPermission")
    fun update(frame: ByteArray) {
        // Try an in-place update on the active AdvertisingSet (scan response).
        val s = advSet
        val a = advertiser
        val bytes = frame.safeClamp(MAX_PAYLOAD_IN_SCAN_RESPONSE)

        if (s != null) {
            try {
                val scanRsp = AdvertiseData.Builder()
                    .addServiceData(svcUuid, bytes)
                    .setIncludeDeviceName(false)
                    .setIncludeTxPowerLevel(false)
                    .build()
                s.setScanResponseData(scanRsp)
                Log.d(TAG, "setScanResponseData OK (len=${bytes.size})")
                return
            } catch (ise: IllegalStateException) {
                Log.w(TAG, "setScanResponseData IllegalStateException, will fallback to restart", ise)
            } catch (se: SecurityException) {
                Log.w(TAG, "setScanResponseData SecurityException, will fallback to restart", se)
            } catch (t: Throwable) {
                Log.w(TAG, "setScanResponseData unexpected, will fallback to restart", t)
            }
        }

        // If no active set or in-place update failed, restart advertising (safe path).
        if (a == null) {
            Log.w(TAG, "BLE advertiser null during update")
            safeReset()
            return
        }
        stopInternal(a)
        start(bytes)
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        advertiser?.let { stopInternal(it) } ?: safeReset()
    }

    private fun stopInternal(a: BluetoothLeAdvertiser) {
        val c = cb
        try {
            if (c != null) {
                a.stopAdvertisingSet(c)
                Log.d(TAG, "stopAdvertisingSet OK")
            } else {
                Log.d(TAG, "stopAdvertisingSet called but callback null")
            }
        } catch (se: SecurityException) {
            Log.e(TAG, "stopAdvertisingSet SecurityException", se)
        } catch (ise: IllegalStateException) {
            Log.e(TAG, "stopAdvertisingSet IllegalStateException", ise)
        } catch (t: Throwable) {
            Log.e(TAG, "stopAdvertisingSet unexpected", t)
        } finally {
            advSet = null
            safeReset()
        }
    }

    private fun safeReset() {
        cb = null
        isAdvertising.set(false)
    }

    // Helper: clamp to safe legacy scan-response payload size
    private fun ByteArray.safeClamp(max: Int): ByteArray =
        if (size > max) copyOf(max) else this
}
