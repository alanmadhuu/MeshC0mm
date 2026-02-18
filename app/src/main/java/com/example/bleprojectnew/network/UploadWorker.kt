package com.example.bleprojectnew.network

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.bleprojectnew.util.GpsCodec
import com.example.bleprojectnew.util.PacketType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class UploadWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    private val client = OkHttpClient()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {

        val frameId = inputData.getInt("frame_id", -1)

        try {
            Log.d("UploadWorker", "Worker started for frame $frameId")

            val bytes = inputData.getByteArray("payload")
                ?: return@withContext Result.failure()

            if (bytes.isEmpty()) {
                Log.e("UploadWorker", "Empty payload")
                return@withContext Result.failure()
            }

            // 🔹 Check packet type
            if (bytes[0] != PacketType.GPS) {
                Log.d("UploadWorker", "Non-GPS packet ignored")
                return@withContext Result.success()
            }

            // 🔹 Decode GPS
            val gps = GpsCodec.decode(bytes)
                ?: return@withContext Result.retry()

            val (latitude, longitude) = gps

            val json = JSONObject().apply {
                // ✅ CHANGED: stable ID instead of random UUID
                put("message_id", frameId.toString())

                put("frame_id", frameId)
                put("device_id", inputData.getString("device_id"))
                put("latitude", latitude)
                put("longitude", longitude)
                put("timestamp", System.currentTimeMillis() / 1000)
            }

            val body = json.toString()
                .toRequestBody("application/json".toMediaType())

            val request = Request.Builder()
                .url("https://meshc0mm-server.onrender.com/api/messages/receive/")
                .post(body)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.e("UploadWorker", "Server error ${response.code}")
                    return@withContext Result.retry()
                }
            }

            Log.d("UploadWorker", "Upload success for frame $frameId")

            // 🔥 Mark delivered ONLY after ACK
            DeliveryBridge.onDelivered?.invoke(frameId)

            Result.success()

        } catch (e: Exception) {
            Log.e("UploadWorker", "Upload failed", e)
            Result.retry()
        }
    }
}
