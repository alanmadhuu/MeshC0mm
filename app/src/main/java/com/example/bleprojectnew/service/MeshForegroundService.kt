package com.example.bleprojectnew.service

import android.app.*
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.bleprojectnew.R
import com.example.bleprojectnew.data.Repository
import com.example.bleprojectnew.network.DeliveryBridge
import com.example.bleprojectnew.network.InternetFallbackManager

class MeshForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "mesh_fgs_channel"
        private const val CHANNEL_NAME = "Mesh Foreground Service"
        private const val NOTIF_ID = 1001

        private const val ACTION_INJECT = "mesh.inject"
        private const val EXTRA_BYTES = "bytes"
        private const val EXTRA_TTL = "ttl"

        const val ACTION_MESH_PAYLOAD =
            "com.example.bleprojectnew.MESH_PAYLOAD"

        private var fallback: InternetFallbackManager? = null


        fun start(context: Context) {
            context.startForegroundService(
                Intent(context, MeshForegroundService::class.java)
            )
        }

        fun stop(context: Context) {
            context.stopService(
                Intent(context, MeshForegroundService::class.java)
            )
        }

        fun inject(context: Context, bytes: ByteArray, ttl: Int) {
            context.startService(
                Intent(context, MeshForegroundService::class.java)
                    .setAction(ACTION_INJECT)
                    .putExtra(EXTRA_BYTES, bytes)
                    .putExtra(EXTRA_TTL, ttl)
            )
        }
    }

    private val adapter by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    private var repo: Repository? = null

    // ✅ FIX: Create notification channel before startForeground
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Foreground service for BLE mesh networking"
            }

            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        // ✅ MUST create channel before building notification
        createNotificationChannel()

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground) // safer than system icon
            .setContentTitle(applicationInfo.loadLabel(packageManager))
            .setContentText("BLE mesh running")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }

        // 🔥 Ensure repo is ready BEFORE handling inject
        if (repo == null) {
            fallback = InternetFallbackManager(
                context = this,
                deviceId = android.os.Build.MODEL
            )

            repo = Repository(adapter).also { r ->

                r.onPayload = { frame ->

                    // 1️⃣ UI broadcast (existing behavior)
                    sendBroadcast(
                        Intent(ACTION_MESH_PAYLOAD)
                            .setPackage(packageName)
                            .putExtra("bytes", frame.payload)
                    )

                    // 2️⃣ Internet fallback trigger (NEW)
                    fallback?.onFrameReceived(frame)
                }

                r.startMesh()
            }

        }

        DeliveryBridge.onDelivered = { frameId ->
            Log.d("DeliveryBridge", "Frame $frameId delivered to server")
            repo?.markDelivered(frameId)
        }

        if (intent?.action == ACTION_INJECT) {
            intent.getByteArrayExtra(EXTRA_BYTES)?.let {
                Log.d("MeshService", "Inject received (${it.size} bytes)")
                repo?.inject(it, intent.getIntExtra(EXTRA_TTL, 4))
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        repo?.stopMesh()
        repo = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
