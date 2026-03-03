package com.example.bleprojectnew.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun EmergencyHomeScreen(
    meshActive: Boolean,
    internetAvailable: Boolean,
    logs: String,
    onToggleMesh: (Boolean) -> Unit,
    onSendText: (String) -> Unit,
    onSendGps: () -> Unit
) {

    var message by remember { mutableStateOf("") }

    Scaffold(containerColor = Color.Black) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

            // 🔝 TOP ROW
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {

                // Mesh Toggle
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Mesh",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Switch(
                        checked = meshActive,
                        onCheckedChange = { onToggleMesh(it) }
                    )
                }

                // Internet Indicator
                Row(verticalAlignment = Alignment.CenterVertically) {

                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(
                                color = if (internetAvailable) Color.Green else Color.Red,
                                shape = CircleShape
                            )
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    Text(
                        text = "Internet",
                        color = Color.White
                    )
                }
            }

            // 📝 Message Input
            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Enter message") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White,
                    focusedTextColor = Color.Black,
                    unfocusedTextColor = Color.Black
                )
            )

            // 📤 Send Message Button
            Button(
                onClick = {
                    if (message.isNotBlank()) {
                        onSendText(message)
                        message = ""
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Send Message")
            }

            // 🔵 Round GPS Button
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Button(
                    onClick = { onSendGps() },
                    shape = CircleShape,
                    modifier = Modifier.size(90.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Red
                    )
                ) {
                    Text("GPS", color = Color.White)
                }
            }

            // 📜 Activity Log
            Text(
                text = "Activity Log",
                color = Color.White,
                fontWeight = FontWeight.Bold
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color.White)
                    .border(1.dp, Color.Gray)
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = logs,
                    color = Color.Black,
                    fontSize = 14.sp
                )
            }
        }
    }
}