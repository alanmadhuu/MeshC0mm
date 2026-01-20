package com.example.bleprojectnew.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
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
import com.example.bleprojectnew.util.*

private const val ACTION_MESH_PAYLOAD = "com.example.bleprojectnew.MESH_PAYLOAD"

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var meshStarted = false

    private val btAdapter: BluetoothAdapter? by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    private val requestPerms = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { maybeRequestNotifications() }

    private val enableBt = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {}

    // ================= RX =================
    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action != ACTION_MESH_PAYLOAD) return

            val payload = i.getByteArrayExtra("bytes") ?: return
            if (payload.isEmpty()) return

            val type = payload[0]

            binding.textLogs.append(
                "📦 RX packet type=$type len=${payload.size}\n"
            )

            when (type) {

                PacketType.TEXT -> {
                    TextCodec.decode(payload)?.let {
                        binding.textLogs.append("📨 RX TEXT: $it\n")
                    } ?: binding.textLogs.append("❌ TEXT decode failed\n")
                }

                PacketType.GPS -> {
                    ReferenceCodec.decode(payload)?.let { (lat, lon) ->
                        GpsReferenceManager.updateIfBetter(
                            lat, lon, System.currentTimeMillis()
                        )
                        binding.textLogs.append(
                            "📌 GPS ANCHOR RX: $lat, $lon\n"
                        )
                    } ?: binding.textLogs.append("❌ GPS REF decode failed\n")
                }

                PacketType.GPS_REL -> {
                    RelativeGpsCodec.decode(payload)?.let { (lat, lon) ->
                        binding.textLogs.append(
                            "📍 GPS REL RX: $lat, $lon\n"
                        )
                    } ?: binding.textLogs.append("❌ GPS REL decode failed\n")
                }

                else -> {
                    binding.textLogs.append(
                        "⚠️ Unknown packet type=$type (ignored)\n"
                    )
                }
            }
        }
    }

    // ================= onCreate =================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val gpsProvider = GpsProvider(this)

        binding.textStatusValue.text = getString(R.string.status_idle)
        requestPerms.launch(PermissionHelper.required())

        // ▶ START MESH
        binding.btnStart.setOnClickListener {
            if (!ensureAllPreconditions()) return@setOnClickListener
            MeshForegroundService.start(this)
            meshStarted = true
            binding.textStatusValue.text = getString(R.string.status_running)
            binding.textLogs.append("▶ Mesh started\n")
        }

        // ⏹ STOP MESH
        binding.btnStop.setOnClickListener {
            MeshForegroundService.stop(this)
            meshStarted = false
            binding.textStatusValue.text = getString(R.string.status_stopped)
            binding.textLogs.append("⏹ Mesh stopped\n")
        }

        // 📡 SEND GPS
        binding.btnSend.setOnClickListener {

            binding.textLogs.append("🛰 SEND GPS clicked\n")

            if (!meshStarted) {
                Toast.makeText(this, "Start mesh first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (ContextCompat.checkSelfPermission(
                    this, Manifest.permission.ACCESS_FINE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    ), 300
                )
                return@setOnClickListener
            }

            binding.textLogs.append("🛰 Requesting GPS fix...\n")

            gpsProvider.getOnce { loc ->
                runOnUiThread {

                    if (loc == null) {
                        binding.textLogs.append(
                            "❌ GPS fix timeout / unavailable\n"
                        )
                        return@runOnUiThread
                    }

                    binding.textLogs.append("✅ GPS fix acquired\n")

                    val lat = loc.latitude
                    val lon = loc.longitude
                    val now = System.currentTimeMillis()

                    // 📌 Anchor first
                    if (!GpsReferenceManager.isSet()) {
                        MeshForegroundService.inject(
                            this,
                            ReferenceCodec.encode(lat, lon),
                            ttl = 12
                        )
                        GpsReferenceManager.updateIfBetter(lat, lon, now)
                        binding.textLogs.append("📌 Anchor broadcast\n")
                    }

                    // 📍 Relative GPS
                    RelativeGpsCodec.encode(lat, lon)?.let {
                        MeshForegroundService.inject(this, it, ttl = 4)
                        binding.textLogs.append(
                            "📡 Sent GPS: $lat, $lon\n"
                        )
                    } ?: binding.textLogs.append("❌ GPS out of range\n")
                }
            }
        }

        // 📨 SEND TEXT
        binding.btnSendText.setOnClickListener {
            if (!meshStarted) {
                Toast.makeText(this, "Start mesh first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val text = binding.editPayload.text.toString().ifEmpty { "HI" }

            MeshForegroundService.inject(
                this,
                TextCodec.encode(text),
                ttl = 4
            )

            binding.textLogs.append("📨 Sent TEXT: $text\n")
            binding.editPayload.text?.clear()
        }
    }

    // ================= Lifecycle =================
    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(ACTION_MESH_PAYLOAD)

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(rx, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(rx, filter)
        }
    }

    override fun onPause() {
        runCatching { unregisterReceiver(rx) }
        super.onPause()
    }

    // ================= Helpers =================
    private fun deviceSupportsBle(): Boolean =
        packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    private fun ensureAllPreconditions(): Boolean {
        if (!deviceSupportsBle()) return false

        val adapter = btAdapter ?: return false
        if (!adapter.isEnabled) {
            enableBt.launch(
                if (Build.VERSION.SDK_INT >= 33)
                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                else
                    Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            )
            return false
        }

        if (!hasNearbyDevicesPermissions()) {
            requestPerms.launch(PermissionHelper.required())
            return false
        }

        if (!hasNotificationsPermission()) {
            maybeRequestNotifications()
            return false
        }

        return true
    }

    private fun hasNearbyDevicesPermissions(): Boolean =
        if (Build.VERSION.SDK_INT >= 31) {
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(
                        this, Manifest.permission.BLUETOOTH_ADVERTISE
                    ) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(
                        this, Manifest.permission.BLUETOOTH_CONNECT
                    ) == PackageManager.PERMISSION_GRANTED
        } else true

    private fun hasNotificationsPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= 33)
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        else true

    private fun maybeRequestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS), 200
            )
        }
    }
}
