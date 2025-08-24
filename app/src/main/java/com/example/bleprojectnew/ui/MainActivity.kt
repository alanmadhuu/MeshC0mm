package com.example.bleprojectnew.ui

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.bleprojectnew.databinding.ActivityMainBinding
import com.example.bleprojectnew.service.MeshForegroundService
import com.example.bleprojectnew.util.PermissionHelper

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val btAdapter by lazy {
        val bm = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bm.adapter
    }

    private val requestPerms = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result: Map<String, Boolean> ->
        if (result.values.any { !it }) {
            Toast.makeText(this, "Bluetooth permissions are required.", Toast.LENGTH_LONG).show()
        }
    }

    private val enableBt = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* optional re-check */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // request runtime permissions
        requestPerms.launch(PermissionHelper.required())

        binding.textStatusValue.text = "Idle"

        binding.btnStart.setOnClickListener {
            if (!ensureBluetoothOn()) return@setOnClickListener
            MeshForegroundService.start(this)
            binding.textStatusValue.text = "Running"
            binding.textLogs.append("Started mesh service\n")
        }

        binding.btnStop.setOnClickListener {
            MeshForegroundService.stop(this)
            binding.textStatusValue.text = "Stopped"
            binding.textLogs.append("Stopped mesh service\n")
        }

        binding.btnSend.setOnClickListener {
            val payload = binding.editPayload.text.toString().ifEmpty { "HI" }
            MeshForegroundService.inject(this, payload.toByteArray(), ttl = 4)
            binding.textLogs.append("Sending: $payload\n")
            binding.editPayload.text?.clear()
        }
    }

    private fun ensureBluetoothOn(): Boolean {
        val enabled = btAdapter?.isEnabled == true
        if (!enabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                enableBt.launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            } else {
                enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
        }
        return enabled
    }
}
