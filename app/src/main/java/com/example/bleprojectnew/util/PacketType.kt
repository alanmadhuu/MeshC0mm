package com.example.bleprojectnew.util

object PacketType {
    const val TEXT: Byte = 0x01
    const val GPS_REL: Byte = 0x02

    // ✅ NEW: control-only packet
    const val GPS_REF_CTRL: Byte = 0x10
}
