package com.example.bleprojectnew.network

import android.content.Context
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
import java.util.UUID

class UploadWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    private val client = OkHttpClient()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {

        try {

            // Raw BLE packet bytes
            val bytes = inputData.getByteArray("packet")
                ?: return@withContext Result.failure()

            // 🔹 Check packet type
            if (bytes[0] != PacketType.GPS) {
                // Ignore non-GPS packets
                return@withContext Result.success()
            }

            // 🔹 Decode GPS packet
            val gps = GpsCodec.decode(bytes)
                ?: return@withContext Result.failure()

            val (latitude, longitude) = gps

            // 🔹 Build server JSON
            val json = JSONObject().apply {
                put("message_id", UUID.randomUUID().toString())
                put("device_id", android.os.Build.MODEL)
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
                    return@withContext Result.retry()
                }
            }

            Result.success()

        } catch (e: Exception) {
            Result.retry()
        }
    }
}
