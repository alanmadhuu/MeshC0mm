package com.example.bleprojectnew.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Context.RECEIVER_NOT_EXPORTED
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.bleprojectnew.R
import com.example.bleprojectnew.databinding.ActivityMainBinding
import com.example.bleprojectnew.service.MeshForegroundService
import com.example.bleprojectnew.util.GpsCodec
import com.example.bleprojectnew.util.GpsProvider
import com.example.bleprojectnew.util.PermissionHelper
import com.example.bleprojectnew.util.TextCodec

private const val ACTION_MESH_PAYLOAD = "com.example.bleprojectnew.MESH_PAYLOAD"
private const val REQ_GPS_PERMISSION = 300

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    // Bluetooth adapter
    private val btAdapter: BluetoothAdapter? by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    /* ---------------- Permissions ---------------- */

    private val requestPerms = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { !it }) {
            Toast.makeText(
                this,
                getString(R.string.toast_bt_perms_required),
                Toast.LENGTH_LONG
            ).show()
        }
        maybeRequestNotifications()
    }

    private val enableBt = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    /* ---------------- RX from Mesh ---------------- */

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action != ACTION_MESH_PAYLOAD) return

            val bytes = i.getByteArrayExtra("bytes") ?: return

            val gps = GpsCodec.decode(bytes)
            if (gps != null) {
                binding.textLogs.append(
                    "📍 RX GPS: ${gps.first}, ${gps.second}\n"
                )
                return
            }

            val text = TextCodec.decode(bytes)
            if (text != null) {
                binding.textLogs.append("📨 RX TEXT: $text\n")
                return
            }

            binding.textLogs.append(
                "📦 RX Unknown packet (${bytes.size} bytes)\n"
            )
        }
    }

    /* ---------------- Lifecycle ---------------- */

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val gpsProvider = GpsProvider(this)

        binding.textStatusValue.text = getString(R.string.status_idle)

        // Ask permissions early
        requestPerms.launch(PermissionHelper.required())

        /* -------- Start mesh -------- */
        binding.btnStart.setOnClickListener {
            if (!ensureAllPreconditions()) return@setOnClickListener

            MeshForegroundService.start(this)
            binding.textStatusValue.text = getString(R.string.status_running)
            binding.textLogs.append(getString(R.string.log_started) + "\n")
        }

        /* -------- Stop mesh -------- */
        binding.btnStop.setOnClickListener {
            MeshForegroundService.stop(this)
            binding.textStatusValue.text = getString(R.string.status_stopped)
            binding.textLogs.append(getString(R.string.log_stopped) + "\n")
        }

        /* -------- Send TEXT packet -------- */
        binding.btnSendText.setOnClickListener {
            val text = binding.editPayload.text.toString()
            if (text.isBlank()) return@setOnClickListener

            val payload = TextCodec.encode(text)
            MeshForegroundService.inject(this, payload, ttl = 4)

            binding.textLogs.append("📤 Sent TEXT: $text\n")
            binding.editPayload.text?.clear()
        }

        /* -------- Send GPS packet -------- */
        binding.btnSend.setOnClickListener {

            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ),
                    REQ_GPS_PERMISSION
                )
                Toast.makeText(this, "Grant location permission to send GPS", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            gpsProvider.getOnce { loc ->
                if (loc == null) {
                    Toast.makeText(this, "GPS not available", Toast.LENGTH_SHORT).show()
                    return@getOnce
                }

                val payload = GpsCodec.encode(loc.latitude, loc.longitude)
                MeshForegroundService.inject(this, payload, ttl = 4)

                binding.textLogs.append(
                    "📡 Sent GPS: ${loc.latitude}, ${loc.longitude}\n"
                )
            }
        }
    }

    /* ✅ ADDED: permission result handler (minimal & safe) */
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == REQ_GPS_PERMISSION) {
            if (grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                Toast.makeText(
                    this,
                    "Location permission granted. Tap Send GPS again.",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    this,
                    "Location permission denied. GPS sending disabled.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(ACTION_MESH_PAYLOAD)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(rx, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(rx, filter)
        }
    }

    override fun onPause() {
        runCatching { unregisterReceiver(rx) }
        super.onPause()
    }

    /* ---------------- Preconditions ---------------- */

    private fun deviceSupportsBle(): Boolean =
        packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    private fun ensureAllPreconditions(): Boolean {
        if (!deviceSupportsBle()) {
            Toast.makeText(this, "BLE not supported", Toast.LENGTH_LONG).show()
            return false
        }

        val adapter = btAdapter ?: run {
            Toast.makeText(this, "Bluetooth adapter unavailable", Toast.LENGTH_LONG).show()
            return false
        }

        if (!adapter.isEnabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                enableBt.launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            } else {
                enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
            Toast.makeText(this, getString(R.string.toast_turn_on_bt), Toast.LENGTH_SHORT).show()
            return false
        }

        if (!hasNearbyDevicesPermissions()) {
            requestPerms.launch(PermissionHelper.required())
            Toast.makeText(this, getString(R.string.toast_grant_nearby), Toast.LENGTH_SHORT).show()
            return false
        }

        if (!hasNotificationsPermission()) {
            maybeRequestNotifications()
            Toast.makeText(this, getString(R.string.toast_allow_notifications), Toast.LENGTH_SHORT).show()
            return false
        }

        return true
    }

    private fun hasNearbyDevicesPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= 31) {
            val scan = ContextCompat.checkSelfPermission(
                this, Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED
            val adv = ContextCompat.checkSelfPermission(
                this, Manifest.permission.BLUETOOTH_ADVERTISE
            ) == PackageManager.PERMISSION_GRANTED
            val conn = ContextCompat.checkSelfPermission(
                this, Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
            scan && adv && conn
        } else true
    }

    private fun hasNotificationsPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    private fun maybeRequestNotifications() {
        if (
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 200)
        }
    }
}
