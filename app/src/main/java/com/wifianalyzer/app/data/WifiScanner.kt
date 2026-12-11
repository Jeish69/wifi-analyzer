package com.wifianalyzer.app.data

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Thin wrapper over the official Android Wi-Fi framework. Reads live scan
 * results and the current association. Does not store, transmit, or fabricate
 * anything.
 */
class WifiScanner(context: Context) {

    private val appContext = context.applicationContext
    private val wifiManager =
        appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    val isWifiEnabled: Boolean
        get() = wifiManager.isWifiEnabled

    /**
     * Whether the system Location toggle is on. On Android 10–12, Wi-Fi scan
     * results are EMPTY while Location services are off, even with the location
     * permission granted — this is the most common cause of "scanning shows
     * nothing". On Android 13+ (with NEARBY_WIFI_DEVICES) it is not required.
     */
    fun isLocationServiceEnabled(): Boolean =
        runCatching { locationManager.isLocationEnabled }.getOrDefault(true)

    /** A direct, immediate read of the latest cached scan results. */
    @SuppressLint("MissingPermission")
    fun currentResults(): List<WifiNetwork> = mapResults()

    /** Raw count of ScanResults the framework returns (-1 if the read fails). */
    @SuppressLint("MissingPermission")
    fun rawScanCount(): Int = runCatching { wifiManager.scanResults?.size ?: 0 }.getOrDefault(-1)

    /**
     * Ask the framework to perform a scan. Note: Android throttles
     * startScan() (roughly 4 calls / 2 min in the foreground), so callers
     * should fall back to the last cached results when this returns false.
     */
    @Suppress("DEPRECATION")
    fun requestScan(): Boolean = try {
        val ok = wifiManager.startScan()
        Log.d(TAG, "startScan() -> $ok")
        ok
    } catch (e: SecurityException) {
        Log.w(TAG, "startScan() SecurityException: ${e.message}")
        false
    }

    /**
     * Emits mapped scan results whenever the system broadcasts new ones, plus
     * one immediate emission of the currently cached results.
     */
    @SuppressLint("MissingPermission")
    fun scanResults(): Flow<List<WifiNetwork>> = callbackFlow {
        fun emitCurrent() {
            runCatching { trySend(mapResults()) }
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                emitCurrent()
            }
        }

        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            appContext.registerReceiver(receiver, filter)
        }

        // Prime with whatever is already cached so the UI isn't empty.
        emitCurrent()

        awaitClose { runCatching { appContext.unregisterReceiver(receiver) } }
    }

    @SuppressLint("MissingPermission")
    private fun mapResults(): List<WifiNetwork> {
        val results: List<ScanResult> = runCatching { wifiManager.scanResults }
            .onFailure { Log.w(TAG, "scanResults read failed: ${it.javaClass.simpleName}: ${it.message}") }
            .getOrDefault(emptyList())
        val current = runCatching { currentConnection() }.getOrNull()
        // Map each result defensively: one malformed entry must never wipe the
        // whole list (this was dropping all results on some devices).
        val mapped = results.mapNotNull { sr ->
            runCatching { sr.toWifiNetwork(current) }
                .onFailure { Log.w(TAG, "map failed for ${sr.BSSID}: ${it.javaClass.simpleName}: ${it.message}") }
                .getOrNull()
        }.sortedByDescending { it.rssi }
        Log.d(TAG, "scanResults=${results.size}, mapped=${mapped.size}, wifiEnabled=${wifiManager.isWifiEnabled}")
        return mapped
    }

    @Suppress("DEPRECATION")
    private fun ScanResult.toWifiNetwork(current: CurrentConnection?): WifiNetwork {
        val ssidText = resolveSsid()
        val connected = current != null &&
            (current.bssid.equals(BSSID, ignoreCase = true) ||
                (current.ssid.isNotBlank() && current.ssid == ssidText))
        return WifiNetwork(
            ssid = ssidText,
            bssid = BSSID ?: "",
            rssi = level,                       // dBm, straight from the framework
            frequencyMhz = frequency,
            security = parseSecurity(capabilities),
            capabilities = capabilities ?: "",
            isConnected = connected,
            channel = frequencyToChannel(frequency),
            signalLevel = rssiToBars(level) // 0..4 bars, computed locally
        )
    }

    @Suppress("DEPRECATION")
    private fun ScanResult.resolveSsid(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val info = runCatching { wifiSsid }.getOrNull()
            if (info != null) {
                // WifiSsid.toString() yields a quoted UTF-8 string; strip quotes.
                return info.toString().trim('"')
            }
        }
        return SSID ?: ""
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun currentConnection(): CurrentConnection? {
        // Prefer ConnectivityManager on modern APIs.
        val network = connectivityManager.activeNetwork ?: return legacyConnection()
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return legacyConnection()
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null

        val wifiInfo: WifiInfo? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                caps.transportInfo as? WifiInfo
            } else {
                legacyWifiInfo()
            }
        return wifiInfo?.toCurrentConnection() ?: legacyConnection()
    }

    @Suppress("DEPRECATION")
    private fun legacyWifiInfo(): WifiInfo? = runCatching { wifiManager.connectionInfo }.getOrNull()

    @Suppress("DEPRECATION")
    private fun legacyConnection(): CurrentConnection? =
        legacyWifiInfo()?.takeIf { it.networkId != -1 }?.toCurrentConnection()

    @Suppress("DEPRECATION")
    private fun WifiInfo.toCurrentConnection(): CurrentConnection? {
        val name = ssid?.trim('"').orEmpty()
        if (name.isBlank() || name == "<unknown ssid>") return null
        return CurrentConnection(
            ssid = name,
            bssid = bssid,
            rssi = rssi,
            linkSpeedMbps = linkSpeed,
            frequencyMhz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) frequency else 0
        )
    }

    companion object {
        private const val TAG = "WifiAnalyzer"

        /** Map an RSSI (dBm) to a 0..4 bar level without any framework call. */
        fun rssiToBars(rssi: Int): Int = when {
            rssi >= -55 -> 4
            rssi >= -66 -> 3
            rssi >= -77 -> 2
            rssi >= -88 -> 1
            else -> 0
        }

        /** Infer the security protocol from the capabilities descriptor. */
        fun parseSecurity(capabilities: String?): SecurityType {
            val caps = capabilities?.uppercase() ?: return SecurityType.UNKNOWN
            val hasWpa3 = caps.contains("SAE") || caps.contains("WPA3")
            val hasWpa2 = caps.contains("RSN") || caps.contains("WPA2") ||
                (caps.contains("PSK") && !caps.contains("WPA-"))
            return when {
                caps.contains("EAP") -> SecurityType.EAP
                hasWpa3 && hasWpa2 -> SecurityType.WPA2_WPA3
                hasWpa3 -> SecurityType.WPA3
                hasWpa2 -> SecurityType.WPA2
                caps.contains("WPA") -> SecurityType.WPA
                caps.contains("WEP") -> SecurityType.WEP
                caps.contains("OWE") -> SecurityType.ENHANCED_OPEN
                caps.contains("ESS") -> SecurityType.OPEN
                else -> SecurityType.UNKNOWN
            }
        }

        fun frequencyToChannel(freqMhz: Int): Int = when (freqMhz) {
            2484 -> 14
            in 2412..2472 -> (freqMhz - 2412) / 5 + 1
            in 5160..5885 -> (freqMhz - 5000) / 5
            in 5955..7115 -> (freqMhz - 5950) / 5
            else -> 0
        }
    }
}
