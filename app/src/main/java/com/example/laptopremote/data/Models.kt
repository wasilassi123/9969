package com.example.laptopremote.data

data class LaptopDevice(
    val id: String = "",
    val name: String = "Laptop",
    val os: String = "windows",
    val online: Boolean = false,
    val pinHash: String = "",
    val lastSeen: Any? = null
)

data class RemoteSession(
    val id: String,
    val deviceId: String,
    val uid: String,
    val status: String
)

enum class ConnectionState { IDLE, CONNECTING, CONNECTED, FAILED, DISCONNECTED }
