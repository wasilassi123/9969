package com.example.laptopremote.data

import java.security.MessageDigest

object PinHasher {
    /** Must match host util.py: sha256_hex(deviceId + ':' + pin). */
    fun hash(deviceId: String, pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("$deviceId:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
