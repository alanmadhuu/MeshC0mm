package com.example.bleprojectnew.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.bleprojectnew.data.Repository
import com.example.bleprojectnew.ble.Frame

/**
 * Foreground service that runs the phone-only BLE flooding mesh.
 *
 * AndroidManifest (inside <application>):
 *
 * <service
 *     android:name=".service.MeshForegroundService"
 *     android:exported="false"
 *     android:foregroundServiceType="location|connectedDevice|dataSync" />
 */
class MeshForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "mesh_fgs_channel"
        private const val CHANNEL_NAME = "Disaster Mesh"
        private const val CHANNEL_DESC = "Foreground service for BLE Mesh"
        private const val NOTIF_ID = 1001

        private const val ACTION_INJECT = "mesh.inject"
        private const val EXTRA_BYTES = "bytes"
        private const val EXTRA_TTL = "ttl"

        /** Start this foreground service (after runtime permissions granted). */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, MeshForegroundService::class.java))
        }

        /** Stop this foreground service. */
        fun stop(context: Context) {
            context.stopService(Intent(context, MeshForegroundService::class.java))
        }

        /** Inject a small payload to be flooded by the mesh. */
        fun inject(context: Context, bytes: ByteArray, ttl: Int = 4) {
            val i = Intent(context, MeshForegroundService::class.java)
                .setAction(ACTION_INJECT)
                .putExtra(EXTRA_BYTES, bytes)
                .putExtra(EXTRA_TTL, ttl)
            context.startForegroundService(i)
        }
    }

    private val adapter: BluetoothAdapter by lazy { BluetoothAdapter.getDefaultAdapter() }
    private var repo: Repository? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Build a persistent notification
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            PendingIntent.getActivity(
                this, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(appName())
            .setContentText("BLE mesh running — relaying data")
            .setOngoing(true)
            .setContentIntent(launch)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

        // Enter foreground immediately (required on Android O+).
        startForeground(NOTIF_ID, notification)

        // Start mesh once
        if (repo == null) {
            repo = Repository(adapter).also { r ->
                r.onPayload = { f: Frame ->
                    // Hook for UI/DB/telemetry if you want.
                    // e.g., post a LocalBroadcast or update the notification text.
                }
                r.startMesh()
            }
        }

        // Handle "inject" action
        if (intent?.action == ACTION_INJECT) {
            val bytes = intent.getByteArrayExtra(EXTRA_BYTES)
            val ttl = intent.getIntExtra(EXTRA_TTL, 4)
            if (bytes != null) repo?.inject(bytes, ttl)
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
        val nm = NotificationManagerCompat.from(this)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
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
}
