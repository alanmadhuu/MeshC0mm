package com.example.bleprojectnew.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.bleprojectnew.R
import com.example.bleprojectnew.databinding.ActivityMainBinding
import com.example.bleprojectnew.service.MeshForegroundService
import com.example.bleprojectnew.util.*

private const val ACTION_MESH_PAYLOAD =
    "com.example.bleprojectnew.MESH_PAYLOAD"

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var meshStarted = false

    private val btAdapter: BluetoothAdapter? by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    private val requestPerms =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            maybeRequestNotifications()
        }

    private val enableBt =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    // ================= RX =================
    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action != ACTION_MESH_PAYLOAD) return

            val bytes = i.getByteArrayExtra("bytes") ?: return
            if (bytes.isEmpty()) return

            binding.textLogs.append(
                "HEX: ${bytes.joinToString(" ") { "%02X".format(it) }}\n"
            )

            when (bytes[0]) {

                PacketType.TEXT -> {
                    TextCodec.decode(bytes)?.let {
                        binding.textLogs.append("📨 RX TEXT: $it\n")
                    } ?: binding.textLogs.append("❌ TEXT decode failed\n")
                }

                PacketType.GPS -> {
                    GpsCodec.decode(bytes)?.let { (lat, lon) ->
                        binding.textLogs.append("📍 RX GPS: $lat, $lon\n")
                    } ?: binding.textLogs.append("❌ GPS decode failed\n")
                }

                else -> {
                    binding.textLogs.append(
                        "❓ Unknown packet type=${bytes[0]}\n"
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

            gpsProvider.getOnce { loc ->
                runOnUiThread {
                    if (loc == null) {
                        binding.textLogs.append("❌ GPS unavailable\n")
                        return@runOnUiThread
                    }

                    val packet = GpsCodec.encode(
                        loc.latitude,
                        loc.longitude
                    )

                    MeshForegroundService.inject(this, packet, ttl = 4)
                    binding.textLogs.append("📍 GPS sent\n")
                }
            }
        }

        // 📨 SEND TEXT
        binding.btnSendText.setOnClickListener {

            if (!meshStarted) {
                Toast.makeText(this, "Start mesh first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val text = binding.editPayload.text.toString().trim()
            if (text.isEmpty()) {
                Toast.makeText(this, "Enter text payload", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val packet = TextCodec.encode(text)
            MeshForegroundService.inject(this, packet, ttl = 4)

            binding.textLogs.append("📨 TEXT sent: $text\n")
            binding.editPayload.text?.clear()
        }
    }

    // ================= Lifecycle =================
    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(ACTION_MESH_PAYLOAD)
        if (Build.VERSION.SDK_INT >= 33)
            registerReceiver(rx, filter, Context.RECEIVER_NOT_EXPORTED)
        else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(rx, filter)
        }
    }

    override fun onPause() {
        runCatching { unregisterReceiver(rx) }
        super.onPause()
    }

    // ================= Helpers =================
    private fun ensureAllPreconditions(): Boolean {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE))
            return false

        val adapter = btAdapter ?: return false
        if (!adapter.isEnabled) {
            enableBt.launch(
                Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            )
            return false
        }

        if (!hasNearbyDevicesPermissions()) {
            requestPerms.launch(PermissionHelper.required())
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
