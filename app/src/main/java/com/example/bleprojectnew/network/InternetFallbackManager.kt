
package com.example.bleprojectnew.network

import android.content.Context
import android.util.Base64
import androidx.work.*
import com.example.bleprojectnew.ble.Frame
import com.example.bleprojectnew.util.GpsCodec
import java.util.concurrent.TimeUnit

class InternetFallbackManager(
    private val context: Context,
    private val deviceId: String,
    private val markDelivered: (Int) -> Unit
) {

    private val networkMonitor = NetworkStateMonitor(context)

    fun onFrameReceived(frame: Frame) {
        if (!networkMonitor.isOnline()) return
        tryUpload(frame)
    }

    private fun tryUpload(frame: Frame) {

        val json = GpsCodec.decode(frame.payload)

        val payloadBase64 =
            Base64.encodeToString(frame.payload, Base64.NO_WRAP)

        val input = workDataOf(
            "frame_id" to frame.id,
            "device_id" to deviceId,
            "ttl" to frame.ttl,
            "priority" to frame.priority,
            "payload_b64" to payloadBase64,
            "json" to json.toString()
        )

        val request =
            OneTimeWorkRequestBuilder<UploadWorker>()
                .setInputData(input)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    30,
                    TimeUnit.SECONDS
                )
                .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                "upload_${frame.id}",
                ExistingWorkPolicy.KEEP,
                request
            )

        markDelivered(frame.id)
    }
}
