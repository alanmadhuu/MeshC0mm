package com.example.bleprojectnew.service

import android.app.*
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.bleprojectnew.data.Repository
import com.example.bleprojectnew.ble.FloodAdvertiser

class MeshForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "mesh_fgs_channel"
        private const val NOTIF_ID = 1001

        private const val ACTION_INJECT = "mesh.inject"
        private const val ACTION_CTRL = "mesh.ctrl"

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
            context.startForegroundService(
                Intent(context, MeshForegroundService::class.java)
                    .setAction(ACTION_INJECT)
                    .putExtra(EXTRA_BYTES, bytes)
                    .putExtra(EXTRA_TTL, ttl)
            )
        }

        // 🔧 FIX: Control-plane sender
        fun sendControl(context: Context, bytes: ByteArray) {
            context.startForegroundService(
                Intent(context, MeshForegroundService::class.java)
                    .setAction(ACTION_CTRL)
                    .putExtra(EXTRA_BYTES, bytes)
            )
        }
    }

    private val adapter by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    private var repo: Repository? = null
    private lateinit var advertiser: FloodAdvertiser

    override fun onCreate() {
        super.onCreate()
        advertiser = FloodAdvertiser(adapter)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(applicationInfo.loadLabel(packageManager))
            .setContentText("BLE mesh running")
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
                r.onPayload = { frame ->
                    sendBroadcast(
                        Intent(ACTION_MESH_PAYLOAD)
                            .setPackage(packageName)
                            .putExtra("bytes", frame.payload)
                    )
                }
                r.startMesh()
            }
        }

        if (intent?.action == ACTION_INJECT) {
            intent.getByteArrayExtra(EXTRA_BYTES)?.let {
                repo?.inject(it, intent.getIntExtra(EXTRA_TTL, 4))
            }
        }

        // 🔧 FIX: GPS reference control path (NO DTN)
        if (intent?.action == ACTION_CTRL) {
            intent.getByteArrayExtra(EXTRA_BYTES)?.let {
                advertiser.sendControl(it)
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
