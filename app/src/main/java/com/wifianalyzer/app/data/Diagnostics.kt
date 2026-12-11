package com.wifianalyzer.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Process
import androidx.core.content.ContextCompat

/**
 * Gathers a human-readable snapshot of everything that affects Wi-Fi scanning,
 * plus the app's own recent log lines. Intended to be copied and shared when a
 * scan returns nothing, so the exact cause is visible without a USB cable.
 */
object Diagnostics {

    fun collect(context: Context): String {
        val sb = StringBuilder()
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lm = context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

        sb.appendLine("=== Wi-Fi Analyzer diagnostics ===")
        sb.appendLine("App version: ${com.wifianalyzer.app.BuildConfig.VERSION_NAME} (build ${com.wifianalyzer.app.BuildConfig.VERSION_CODE})")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine()

        sb.appendLine("Wi-Fi enabled: ${safe { wifi.isWifiEnabled }}")
        sb.appendLine("Scan always available: ${safe { wifi.isScanAlwaysAvailable }}")
        sb.appendLine("Location service on: ${safe { lm.isLocationEnabled }}")
        sb.appendLine()

        val fine = isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = isGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        sb.appendLine("Permission ACCESS_FINE_LOCATION (Precise): ${state(fine)}")
        sb.appendLine("Permission ACCESS_COARSE_LOCATION (Approx): ${state(coarse)}")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            sb.appendLine(
                "Permission NEARBY_WIFI_DEVICES: " +
                    state(isGranted(context, Manifest.permission.NEARBY_WIFI_DEVICES))
            )
        }
        sb.appendLine("Permission ACCESS_WIFI_STATE: ${state(isGranted(context, Manifest.permission.ACCESS_WIFI_STATE))}")
        sb.appendLine("Permission CHANGE_WIFI_STATE: ${state(isGranted(context, Manifest.permission.CHANGE_WIFI_STATE))}")
        sb.appendLine()

        val started = runCatching { wifi.startScan() }
        sb.appendLine(
            "startScan() returned: ${started.getOrNull()}" +
                (started.exceptionOrNull()?.let { " (${it.javaClass.simpleName}: ${it.message})" } ?: "")
        )

        runCatching { wifi.scanResults }.fold(
            onSuccess = { list ->
                sb.appendLine("scanResults count: ${list.size}")
                list.sortedByDescending { it.level }.take(10).forEach {
                    @Suppress("DEPRECATION")
                    sb.appendLine("  • ${it.SSID.ifBlank { "(hidden)" }}  ${it.level} dBm  ${it.frequency} MHz")
                }
            },
            onFailure = { sb.appendLine("scanResults EXCEPTION: ${it.javaClass.simpleName}: ${it.message}") }
        )
        sb.appendLine()

        // Most likely actionable cause.
        if (!fine && coarse) {
            sb.appendLine("HINT: Only APPROXIMATE location is granted. Wi-Fi scanning requires")
            sb.appendLine("      PRECISE location. In Settings → Apps → Wi-Fi Analyzer →")
            sb.appendLine("      Permissions → Location, enable 'Use precise location'.")
            sb.appendLine()
        }

        sb.appendLine("=== recent app logs (this process) ===")
        runCatching {
            val proc = Runtime.getRuntime().exec(
                arrayOf("logcat", "-d", "-v", "time", "-t", "250", "--pid=${Process.myPid()}")
            )
            proc.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { sb.appendLine(it) }
            }
        }.onFailure { sb.appendLine("(logcat unavailable: ${it.message})") }

        return sb.toString()
    }

    private fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun state(granted: Boolean) = if (granted) "granted" else "DENIED"

    private inline fun <T> safe(block: () -> T): String =
        runCatching { block().toString() }.getOrDefault("?")
}
