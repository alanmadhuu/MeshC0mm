package com.example.bleprojectnew.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.bleprojectnew.data.Repository
import com.example.bleprojectnew.ble.FrameCodec


class MeshForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "mesh_fgs_channel"
        private const val CHANNEL_NAME = "Disaster Mesh"
        private const val CHANNEL_DESC = "Foreground service for BLE Mesh"
        private const val NOTIF_ID = 1001

        private const val ACTION_INJECT = "mesh.inject"
        private const val EXTRA_BYTES = "bytes"
        private const val EXTRA_TTL = "ttl"

        private const val TAG = "MeshFGS"
        private const val ACTION_MESH_PAYLOAD =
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

        fun inject(context: Context, bytes: ByteArray, ttl: Int = 4) {
            val i = Intent(context, MeshForegroundService::class.java)
                .setAction(ACTION_INJECT)
                .putExtra(EXTRA_BYTES, bytes)
                .putExtra(EXTRA_TTL, ttl)
            context.startForegroundService(i)
        }
    }

    private val adapter: BluetoothAdapter by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    private var repo: Repository? = null

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "onCreate()")
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand() action=${intent?.action}")

        val launch = packageManager.getLaunchIntentForPackage(packageName)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        if (Build.VERSION.SDK_INT >= 33 && !canPostNotifications()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(appName())
            .setContentText("BLE mesh running — relaying data")
            .setOngoing(true)
            .setContentIntent(launch)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }

        if (repo == null) {
            repo = Repository(adapter).also { r ->
                // inside onStartCommand()

                r.onPayload = { frame ->
                    sendBroadcast(
                        Intent(ACTION_MESH_PAYLOAD)
                            .setPackage(packageName)
                            .putExtra("bytes",
                                FrameCodec.make(
                                    payload = frame.payload,
                                    ttl = frame.ttl,
                                    priority = frame.priority,
                                    id = frame.id
                                )
                            )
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

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        repo?.stopMesh()
        repo = null
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = CHANNEL_DESC
            }
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private fun appName(): CharSequence =
        applicationInfo.loadLabel(packageManager)

    private fun canPostNotifications(): Boolean =
        if (Build.VERSION.SDK_INT >= 33)
            ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        else true
}
