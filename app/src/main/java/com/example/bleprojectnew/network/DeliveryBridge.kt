package com.example.bleprojectnew.network

object DeliveryBridge {
    var onDelivered: ((Int) -> Unit)? = null
}