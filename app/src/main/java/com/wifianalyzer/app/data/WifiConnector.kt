package com.wifianalyzer.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Outcome of a connection attempt — always reflects a real framework result. */
sealed interface ConnectResult {
    data object Success : ConnectResult
    data class Failed(val reason: String) : ConnectResult
    data object TimedOut : ConnectResult
}

/**
 * Connects to a user-authorized network using the official
 * [WifiNetworkSpecifier] + [ConnectivityManager.requestNetwork] API.
 *
 * This is the platform-sanctioned, user-consented connection flow:
 *  - The OS shows its own confirmation dialog before joining.
 *  - The passphrase is the one the user typed for a network they control.
 *  - The result (onAvailable / onUnavailable) is reported verbatim; nothing
 *    is simulated and no "success" is ever faked.
 *
 * It deliberately does NOT iterate password lists or attempt to recover an
 * unknown passphrase — the framework neither allows nor exposes that.
 */
class WifiConnector(context: Context) {

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private var activeCallback: ConnectivityManager.NetworkCallback? = null

    suspend fun connect(
        ssid: String,
        passphrase: String,
        security: SecurityType,
        timeoutMs: Long = 25_000L
    ): ConnectResult {
        releaseActive()

        val specifierBuilder = WifiNetworkSpecifier.Builder().setSsid(ssid)
        when {
            security.isOpen -> { /* no passphrase */ }
            security == SecurityType.WPA3 ->
                specifierBuilder.setWpa3Passphrase(passphrase)
            else ->
                specifierBuilder.setWpa2Passphrase(passphrase)
        }

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifierBuilder.build())
            .build()

        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        if (cont.isActive) cont.resume(ConnectResult.Success)
                    }

                    override fun onUnavailable() {
                        if (cont.isActive) {
                            cont.resume(
                                ConnectResult.Failed(
                                    "Connection unavailable — the password may be wrong, " +
                                        "or the request was declined."
                                )
                            )
                        }
                    }
                }
                activeCallback = callback
                try {
                    connectivityManager.requestNetwork(request, callback)
                } catch (e: Exception) {
                    if (cont.isActive) cont.resume(ConnectResult.Failed(e.message ?: "Request failed"))
                }
                cont.invokeOnCancellation { releaseActive() }
            }
        }

        return result ?: ConnectResult.TimedOut
    }

    /** Drops the app-scoped network request, if any. */
    fun releaseActive() {
        activeCallback?.let { runCatching { connectivityManager.unregisterNetworkCallback(it) } }
        activeCallback = null
    }
}
