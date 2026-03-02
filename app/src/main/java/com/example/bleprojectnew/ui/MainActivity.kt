package com.example.bleprojectnew.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.example.bleprojectnew.service.MeshForegroundService
import com.example.bleprojectnew.util.*

private const val ACTION_MESH_PAYLOAD =
    "com.example.bleprojectnew.MESH_PAYLOAD"

class MainActivity : ComponentActivity() {

    private var meshStarted by mutableStateOf(false)
    private var logText by mutableStateOf("")

    private val btAdapter: BluetoothAdapter? by lazy {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    }

    private val requestPerms =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    private val enableBt =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    // ================= RX =================
    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action != ACTION_MESH_PAYLOAD) return

            val bytes = i.getByteArrayExtra("bytes") ?: return
            if (bytes.isEmpty()) return

            when (bytes[0]) {

                PacketType.TEXT -> {
                    TextCodec.decode(bytes)?.let {
                        logText += "📨 RX TEXT: $it\n"
                    }
                }

                PacketType.GPS -> {
                    GpsCodec.decode(bytes)?.let { (lat, lon) ->
                        logText += "📍 RX GPS: $lat, $lon\n"
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val gpsProvider = GpsProvider(this)

        requestPerms.launch(PermissionHelper.required())

        setContent {
            EmergencyHomeScreen(
                meshActive = meshStarted,
                internetAvailable = isInternetAvailable(),
                logs = logText,

                onToggleMesh = { enabled ->
                    if (enabled) {
                        if (!ensureAllPreconditions()) return@EmergencyHomeScreen
                        MeshForegroundService.start(this)
                        meshStarted = true
                        logText += "▶ Mesh started\n"
                    } else {
                        MeshForegroundService.stop(this)
                        meshStarted = false
                        logText += "⏹ Mesh stopped\n"
                    }
                },

                onSendText = { text ->
                    val packet = TextCodec.encode(text)
                    MeshForegroundService.inject(this, packet, ttl = 4)
                    logText += "📤 TEXT sent: $text\n"
                },

                onSendGps = {

                    if (!meshStarted) {
                        logText += "⚠ Start mesh first\n"
                        return@EmergencyHomeScreen
                    }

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
                            300
                        )
                        logText += "⚠ Location permission required\n"
                        return@EmergencyHomeScreen
                    }

                    gpsProvider.getOnce { loc ->
                        runOnUiThread {
                            if (loc == null) {
                                logText += "❌ GPS unavailable\n"
                                return@runOnUiThread
                            }

                            val packet = GpsCodec.encode(
                                loc.latitude,
                                loc.longitude
                            )

                            MeshForegroundService.inject(this, packet, ttl = 4)

                            logText +=
                                "📤 GPS sent: ${loc.latitude}, ${loc.longitude}\n"
                        }
                    }
                }
            )
        }
    }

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

    // ================= Internet Check =================
    private fun isInternetAvailable(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager

        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network)
            ?: return false

        return capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        )
    }

    // ================= BLE Checks =================
    private fun ensureAllPreconditions(): Boolean {

        if (!packageManager.hasSystemFeature(
                PackageManager.FEATURE_BLUETOOTH_LE
            )
        ) return false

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
}