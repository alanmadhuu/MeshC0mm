package com.example.bleprojectnew.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * Foreground service for BLE Mesh + GPS.
 *
 * Manifest (inside <application>):
 * <service
 *     android:name="com.example.bleprojectnew.service.MeshForegroundService"
 *     android:exported="false"
 *     android:foregroundServiceType="location|connectedDevice|dataSync" />
 */
class MeshForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "mesh_fgs_channel"
        private const val CHANNEL_NAME = "Disaster Mesh"
        private const val CHANNEL_DESC = "Foreground service for BLE Mesh & GPS"
        private const val NOTIF_ID = 1001

        /** Start this FGS from anywhere after runtime permissions are granted. */
        fun start(context: Context) {
            val intent = Intent(context, MeshForegroundService::class.java)
            // For Android O+ you must use startForegroundService
            context.startForegroundService(intent)
        }

        /** Stop this FGS. */
        fun stop(context: Context) {
            context.stopService(Intent(context, MeshForegroundService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // PendingIntent to open your app when notification is tapped
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        // Build a persistent notification (uses a built-in small icon)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(appName())
            .setContentText("Relaying GPS & BLE mesh data…")
            .setOngoing(true)
            .setContentIntent(launchIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

        // IMPORTANT: enter foreground immediately
        startForeground(NOTIF_ID, notification)

        // TODO: Start your components here:
        //  - Mesh: init MeshManagerApi, start scanning/advertising
        //  - GPS: start FusedLocationProviderClient updates
        //  - Upload: enqueue WorkManager job when connectivity is available

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        // TODO: stop BLE & GPS updates, close resources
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

    /** Safe way to get app label without importing R (works even if namespace changes). */
    private fun appName(): CharSequence {
        val appInfo = applicationInfo
        val labelRes = appInfo.labelRes
        return if (labelRes != 0) getString(labelRes) else appInfo.nonLocalizedLabel ?: "App"
    }
}
