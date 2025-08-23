package com.example.bleprojectnew.ui // Or com.example.bleprojectnew.ui based on your actual structure

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.bleproject.databinding.ActivityMainBinding // Ensure this import matches your package

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Now you can access views directly using the binding object:
        binding.textStatusValue.text = "Initializing..."
        binding.btnStart.setOnClickListener {
            // Handle start button click
            binding.textLogs.append("Start button clicked\n")
        }

        binding.btnStop.setOnClickListener {
            // Handle stop button click
            binding.textLogs.append("Stop button clicked\n")
        }

        binding.btnSend.setOnClickListener {
            val payload = binding.editPayload.text.toString()
            // Handle send button click
            binding.textLogs.append("Sending: $payload\n")
            binding.editPayload.text.clear() // Clear input after sending
        }
    }
}
