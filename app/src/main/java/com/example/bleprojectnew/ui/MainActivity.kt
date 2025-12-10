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
import com.example.bleprojectnew.util.PermissionHelper

private const val ACTION_MESH_PAYLOAD = "com.example.bleprojectnew.MESH_PAYLOAD"

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    // BluetoothManager -> Adapter
    private val btAdapter: BluetoothAdapter? by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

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
    ) { /* optional re-check */ }

    // Receive frames from service, append to UI log
    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == ACTION_MESH_PAYLOAD) {
                val bytes = i.getByteArrayExtra("bytes") ?: return
                val s = runCatching { String(bytes) }.getOrElse { bytes.joinToString(",") }
                binding.textLogs.append(getString(R.string.log_rx_ui, s) + "\n")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.textStatusValue.text = getString(R.string.status_idle)

        // Request runtime permissions early
        requestPerms.launch(PermissionHelper.required())

        binding.btnStart.setOnClickListener {
            if (!ensureAllPreconditions()) return@setOnClickListener
            MeshForegroundService.start(this)
            binding.textStatusValue.text = getString(R.string.status_running)
            binding.textLogs.append(getString(R.string.log_started) + "\n")
        }

        binding.btnStop.setOnClickListener {
            MeshForegroundService.stop(this)
            binding.textStatusValue.text = getString(R.string.status_stopped)
            binding.textLogs.append(getString(R.string.log_stopped) + "\n")
        }

        binding.btnSend.setOnClickListener {
            val payload = binding.editPayload.text.toString().ifEmpty { "HI" }
            MeshForegroundService.inject(this, payload.toByteArray(), ttl = 4)
            binding.textLogs.append(getString(R.string.log_sending, payload) + "\n")
            binding.editPayload.text?.clear()
        }
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(ACTION_MESH_PAYLOAD)
        if (Build.VERSION.SDK_INT >= 33) {
            // API 33+: must specify export flag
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

    // ---------- Preconditions & permission helpers ----------

    private fun deviceSupportsBle(): Boolean =
        packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    private fun ensureAllPreconditions(): Boolean {
        // 1) Device capability
        if (!deviceSupportsBle()) {
            Toast.makeText(this, "BLE not supported on this device", Toast.LENGTH_LONG).show()
            return false
        }

        // 2) Adapter presence (very rare null, but defensive)
        val adapter = btAdapter
        if (adapter == null) {
            Toast.makeText(this, "Bluetooth adapter not available", Toast.LENGTH_LONG).show()
            return false
        }

        // 3) Bluetooth ON
        if (!adapter.isEnabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                enableBt.launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            } else {
                enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
            Toast.makeText(this, getString(R.string.toast_turn_on_bt), Toast.LENGTH_SHORT).show()
            return false
        }

        // 4) Nearby Devices permissions
        if (!hasNearbyDevicesPermissions()) {
            requestPerms.launch(PermissionHelper.required())
            Toast.makeText(this, getString(R.string.toast_grant_nearby), Toast.LENGTH_SHORT).show()
            return false
        }

        // 5) Notifications (for updating the ongoing FGS notification on Rx)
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
        } else {
            // On <31 you may rely on legacy BT + (optionally) fine location if scanning
            true
        }
    }

    private fun hasNotificationsPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    private fun maybeRequestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 200)
        }
    }
}
