package com.example.model

enum class ConnectionType {
    WIFI,
    MOBILE,
    ETHERNET,
    NONE
}

data class NetworkInfo(
    val isConnected: Boolean = false,
    val connectionType: ConnectionType = ConnectionType.NONE,
    val ssid: String = "Not Connected",
    val bssid: String = "N/A",
    val deviceIp: String = "0.0.0.0",
    val gatewayIp: String = "0.0.0.0",
    val subnetMask: String = "255.255.255.0",
    val dns1: String = "8.8.8.8",
    val dns2: String = "8.8.4.4",
    val linkSpeedMbps: Int = 0,
    val frequencyMhz: Int = 0,
    val rssi: Int = -100,
    val signalLevel: Int = 0, // 0 to 4
    val broadcastIp: String = "0.0.0.0"
) {
    val wifiBand: String
        get() = when {
            frequencyMhz in 2400..2500 -> "2.4 GHz"
            frequencyMhz in 4900..5900 -> "5 GHz"
            frequencyMhz in 5925..7125 -> "6 GHz (Wi-Fi 6E/7)"
            else -> "Standard"
        }
}

data class PublicIpInfo(
    val ip: String = "—",
    val isp: String = "—",
    val city: String = "—",
    val country: String = "—",
    val querySuccess: Boolean = false
)

enum class SpeedPhase {
    IDLE,
    PINGING,
    DOWNLOADING,
    UPLOADING,
    COMPLETED,
    ERROR
}

data class SpeedTestState(
    val phase: SpeedPhase = SpeedPhase.IDLE,
    val currentSpeedMbps: Float = 0f,
    val downloadSpeedMbps: Float = 0f,
    val uploadSpeedMbps: Float = 0f,
    val peakDownloadMbps: Float = 0f,
    val peakUploadMbps: Float = 0f,
    val pingMs: Long = 0L,
    val minPingMs: Long = 0L,
    val jitterMs: Long = 0L,
    val packetLossPercent: Int = 0,
    val dataUsedMb: Float = 0f,
    val serverLabel: String = "Auto Server",
    val downloadSamples: List<Float> = emptyList(),
    val uploadSamples: List<Float> = emptyList(),
    val progress: Float = 0f,
    val statusMessage: String = "Ready to test"
)

data class SpeedHistoryItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val networkName: String,
    val downloadMbps: Float,
    val uploadMbps: Float,
    val pingMs: Long,
    val jitterMs: Long = 0L,
    val serverLabel: String = "Auto"
)

data class LanDevice(
    val ip: String,
    val hostname: String = "Device",
    val responseTimeMs: Long = 0,
    val isGateway: Boolean = false,
    val isCurrentDevice: Boolean = false
)

data class ScannedRouterConfig(
    val rawContent: String,
    val formatLabel: String,
    val ssid: String? = null,
    val password: String? = null,
    val securityType: String? = null,
    val isHidden: Boolean = false,
    val adminUrl: String? = null,
    val adminUsername: String? = null,
    val adminPassword: String? = null,
    val routerModel: String? = null,
    val macAddress: String? = null,
    val wpsPin: String? = null,
    val extraFields: Map<String, String> = emptyMap(),
    val scannedAt: Long = System.currentTimeMillis()
) {
    val hasWifiCredentials: Boolean
        get() = !ssid.isNullOrBlank() || !password.isNullOrBlank()
}
