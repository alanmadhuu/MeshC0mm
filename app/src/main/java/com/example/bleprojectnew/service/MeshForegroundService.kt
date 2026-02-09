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
import com.example.bleprojectnew.network.InternetFallbackManager

class MeshForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "mesh_fgs_channel"
        private const val NOTIF_ID = 1001

        private const val ACTION_INJECT = "mesh.inject"
        private const val EXTRA_BYTES = "bytes"
        private const val EXTRA_TTL = "ttl"

        const val ACTION_MESH_PAYLOAD =
            "com.example.bleprojectnew.MESH_PAYLOAD"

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
    private var fallbackManager: InternetFallbackManager? = null

    // ✅ CREATE CHANNEL
    override fun onCreate() {
        super.onCreate()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "BLE Mesh Service",
                NotificationManager.IMPORTANCE_LOW
            )
            channel.description = "BLE Mesh foreground service"

            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("BLE Mesh Active")
            .setContentText("Mesh network running")
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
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

        if (repo == null) {
            repo = Repository(adapter).also { r ->

                fallbackManager = InternetFallbackManager(
                    context = this,
                    deviceId = Build.MODEL,
                    markDelivered = { frameId ->
                        r.markDelivered(frameId)
                    }
                )

                r.onPayload = { frame ->

                    sendBroadcast(
                        Intent(ACTION_MESH_PAYLOAD)
                            .setPackage(packageName)
                            .putExtra("bytes", frame.payload)
                    )

                    fallbackManager?.onFrameReceived(frame)
                }

                r.startMesh()
            }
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
        fallbackManager = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
