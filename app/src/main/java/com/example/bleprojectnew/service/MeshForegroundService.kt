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
        // App-scoped broadcast action consumed by MainActivity
        private const val ACTION_MESH_PAYLOAD = "com.example.bleprojectnew.MESH_PAYLOAD"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, MeshForegroundService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MeshForegroundService::class.java))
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

        // Launch intent for tapping the notification
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            PendingIntent.getActivity(
                this, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        // On Android 13+ ensure POST_NOTIFICATIONS is granted before posting FGS notif
        if (Build.VERSION.SDK_INT >= 33 && !canPostNotifications()) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted; stopping service before startForeground()")
            stopSelf()
            return START_NOT_STICKY
        }

        // Build the ongoing notification
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(appName())
            .setContentText("BLE mesh running — relaying data")
            .setOngoing(true)
            .setContentIntent(launch)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

        // Start as foreground immediately, explicitly selecting non-location types
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIF_ID,
                    notification,
                    // EXACTLY match manifest types; avoid 'location'
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                            or android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIF_ID, notification)
            }
            Log.d(TAG, "startForeground() posted")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to post foreground notification; stopping", t)
            stopSelf()
            return START_NOT_STICKY
        }

        // Start mesh once
        if (repo == null) {
            try {
                repo = Repository(adapter).also { r ->
                    Log.d(TAG, "Repository created, starting mesh...")
                    r.onPayload = { f ->
                        try {
                            if (canPostNotifications()) {
                                NotificationManagerCompat.from(this).notify(
                                    NOTIF_ID,
                                    NotificationCompat.Builder(this, CHANNEL_ID)
                                        .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                                        .setContentTitle(appName())
                                        .setContentText("Rx ttl=${f.ttl} bytes=${f.payload.size}")
                                        .setOngoing(true)
                                        .setContentIntent(launch)
                                        .build()
                                )
                            }
                            // UI broadcast to MainActivity
                            sendBroadcast(
                                Intent(ACTION_MESH_PAYLOAD)
                                    .setPackage(packageName)
                                    .putExtra("bytes", f.payload)
                            )
                        } catch (t: Throwable) {
                            Log.w(TAG, "Notify/broadcast failed", t)
                        }
                    }
                    r.startMesh()
                    Log.d(TAG, "Repository.startMesh() invoked")
                }
            } catch (se: SecurityException) {
                Log.e(TAG, "Repository init SecurityException (permissions?)", se)
            } catch (t: Throwable) {
                Log.e(TAG, "Repository init failed", t)
            }
        }

        // Handle "inject" action
        if (intent?.action == ACTION_INJECT) {
            val bytes = intent.getByteArrayExtra(EXTRA_BYTES)
            val ttl = intent.getIntExtra(EXTRA_TTL, 4)
            Log.d(TAG, "Inject request: ttl=$ttl len=${bytes?.size ?: -1}")
            try {
                if (bytes != null) repo?.inject(bytes, ttl)
            } catch (se: SecurityException) {
                Log.e(TAG, "Inject SecurityException", se)
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        Log.d(TAG, "onDestroy()")
        try {
            repo?.stopMesh()
        } catch (t: Throwable) {
            Log.w(TAG, "stopMesh() threw", t)
        }
        repo = null
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val nm = NotificationManagerCompat.from(this)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = CHANNEL_DESC
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun appName(): CharSequence {
        val appInfo = applicationInfo
        val labelRes = appInfo.labelRes
        return if (labelRes != 0) getString(labelRes) else appInfo.nonLocalizedLabel ?: "App"
    }

    /** True if it's safe to call NotificationManagerCompat.notify(...) */
    private fun canPostNotifications(): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
