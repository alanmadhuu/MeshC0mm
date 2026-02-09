package com.example.bleprojectnew.util

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import android.util.Base64

object HmacUtil {

    fun hmacSha256(key: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        val secretKey = SecretKeySpec(key.toByteArray(), "HmacSHA256")
        mac.init(secretKey)
        val rawHmac = mac.doFinal(data.toByteArray())
        return Base64.encodeToString(rawHmac, Base64.NO_WRAP)
    }
}
