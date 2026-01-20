package com.example.bleprojectnew.util

object PacketType {
    const val GPS: Byte = 0x01          // Absolute anchor
    const val TEXT: Byte = 0x02
    const val GPS_REL: Byte = 0x03      // Relative GPS
}
