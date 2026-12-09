package com.wifianalyzer.app.data

/** Wi-Fi security protocol inferred from a scan result's capabilities. */
enum class SecurityType(val label: String) {
    OPEN("Open"),
    ENHANCED_OPEN("Enhanced Open (OWE)"),
    WEP("WEP"),
    WPA("WPA"),
    WPA2("WPA2"),
    WPA3("WPA3"),
    WPA2_WPA3("WPA2/WPA3"),
    EAP("Enterprise (EAP)"),
    UNKNOWN("Unknown");

    /** True when a passphrase can be supplied for a personal (PSK/SAE) network. */
    val isPersonalEncrypted: Boolean
        get() = this == WEP || this == WPA || this == WPA2 || this == WPA3 || this == WPA2_WPA3

    val isOpen: Boolean
        get() = this == OPEN || this == ENHANCED_OPEN
}

/** Radio band derived from the AP frequency. */
enum class Band(val label: String) {
    BAND_2_4("2.4 GHz"),
    BAND_5("5 GHz"),
    BAND_6("6 GHz"),
    UNKNOWN("—")
}

/**
 * A single scanned Wi-Fi network. All values come from the Android Wi-Fi
 * framework — nothing here is fabricated or simulated.
 */
data class WifiNetwork(
    val ssid: String,
    val bssid: String,
    val rssi: Int,              // signal strength in dBm
    val frequencyMhz: Int,
    val security: SecurityType,
    val capabilities: String,
    val isConnected: Boolean,
    val channel: Int,
    /** 0..4 signal bars, computed by WifiManager.calculateSignalLevel. */
    val signalLevel: Int
) {
    val band: Band
        get() = when (frequencyMhz) {
            in 2400..2500 -> Band.BAND_2_4
            in 4900..5900 -> Band.BAND_5
            in 5925..7125 -> Band.BAND_6
            else -> Band.UNKNOWN
        }

    val displaySsid: String
        get() = ssid.ifBlank { "(hidden network)" }

    /** Rough signal quality as a 0..1 fraction for progress indicators. */
    val signalFraction: Float
        get() = when {
            rssi >= -50 -> 1f
            rssi <= -100 -> 0f
            else -> (rssi + 100) / 50f
        }
}

/** The device's current Wi-Fi association, if any. */
data class CurrentConnection(
    val ssid: String,
    val bssid: String?,
    val rssi: Int,
    val linkSpeedMbps: Int,
    val frequencyMhz: Int
)
