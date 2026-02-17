package com.example.bleprojectnew.network

import android.content.Context
import android.util.Log
import androidx.work.*
import com.example.bleprojectnew.ble.Frame
import java.util.concurrent.TimeUnit

class InternetFallbackManager(
    private val context: Context,
    private val deviceId: String
) {

    fun onFrameReceived(frame: Frame) {

        Log.d("IFM", "Frame ${frame.id} queued for internet fallback")

        val input = workDataOf(
            "frame_id" to frame.id,
            "device_id" to deviceId,
            "ttl" to frame.ttl,
            "priority" to frame.priority,
            "payload" to frame.payload
        )

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request =
            OneTimeWorkRequestBuilder<UploadWorker>()
                .setInputData(input)
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.LINEAR,     // ✅ CHANGED
                    10,
                    TimeUnit.SECONDS
                )
                .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                "upload_${frame.id}",
                ExistingWorkPolicy.REPLACE,
                request
            )
    }
}
