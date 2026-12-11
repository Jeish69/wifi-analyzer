package com.wifianalyzer.app.ui

import android.app.Application
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wifianalyzer.app.data.ConnectResult
import com.wifianalyzer.app.data.CurrentConnection
import com.wifianalyzer.app.data.SavedNetworksStore
import com.wifianalyzer.app.data.WifiConnector
import com.wifianalyzer.app.data.WifiNetwork
import com.wifianalyzer.app.data.WifiScanner
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Transient state of an in-progress or finished connection attempt. */
sealed interface ConnectionState {
    data object Idle : ConnectionState
    data class Connecting(val ssid: String) : ConnectionState
    data class Result(val ssid: String, val success: Boolean, val message: String) : ConnectionState
}

data class WifiUiState(
    val hasPermission: Boolean = false,
    val wifiEnabled: Boolean = true,
    val locationServiceOn: Boolean = true,
    val androidSdk: Int = Build.VERSION.SDK_INT,
    /** Raw ScanResult count the framework returns (-1 = read failed, -2 = not read yet). */
    val rawScanCount: Int = -2,
    val isScanning: Boolean = false,
    val networks: List<WifiNetwork> = emptyList(),
    /** SSIDs the user has saved as their own networks. */
    val savedSsids: Set<String> = emptySet(),
    val current: CurrentConnection? = null,
    val lastScanMessage: String? = null,
    val connection: ConnectionState = ConnectionState.Idle
) {
    /**
     * Show the "turn on Location" guidance whenever Location is off. Although
     * Android 13+ can scan with NEARBY_WIFI_DEVICES alone, many OEM builds
     * (Samsung, Xiaomi, etc.) still return empty scan results while the system
     * Location toggle is off — so guide the user on every version.
     */
    val locationBlocksScanning: Boolean
        get() = hasPermission && !locationServiceOn
}

class WifiViewModel(app: Application) : AndroidViewModel(app) {

    private val scanner = WifiScanner(app)
    private val connector = WifiConnector(app)
    private val savedStore = SavedNetworksStore(app)

    private val _uiState = MutableStateFlow(WifiUiState(savedSsids = savedStore.savedSsids()))
    val uiState: StateFlow<WifiUiState> = _uiState.asStateFlow()

    private var observeJob: Job? = null
    private var pollJob: Job? = null

    // Rolling view of networks seen recently, keyed by BSSID. The framework's
    // scanResults flickers (it briefly returns partial/empty lists during a
    // scan), so we merge reads over a short window instead of overwriting — a
    // single flickery read can never blank the list.
    private val seen = LinkedHashMap<String, Pair<WifiNetwork, Long>>()

    fun onPermissionResult(granted: Boolean) {
        val wifiOn = runCatching { scanner.isWifiEnabled }.getOrDefault(true)
        val locOn = runCatching { scanner.isLocationServiceEnabled() }.getOrDefault(true)
        _uiState.update {
            it.copy(
                hasPermission = granted,
                wifiEnabled = wifiOn,
                locationServiceOn = locOn
            )
        }
        if (granted) {
            startObserving()
            startPolling()
            scan()
        }
    }

    /** Immediate updates whenever the system broadcasts new scan results. */
    private fun startObserving() {
        if (observeJob != null) return
        observeJob = viewModelScope.launch {
            try {
                scanner.scanResults().collect { networks ->
                    applyResults(networks, networks.size)
                }
            } catch (e: Exception) {
                // Never let a framework quirk take down the app.
                _uiState.update { it.copy(isScanning = false) }
            }
        }
    }

    /**
     * Merge a scan read into the rolling view and publish a stable, deduped,
     * signal-sorted list. Entries not seen for [STALE_MS] are dropped, so
     * genuinely vanished networks still disappear after a short delay.
     */
    private fun applyResults(nets: List<WifiNetwork>, raw: Int) {
        val now = SystemClock.elapsedRealtime()
        nets.forEach { n ->
            val key = n.bssid.ifBlank { "${n.ssid}@${n.frequencyMhz}" }
            seen[key] = n to now
        }
        seen.entries.removeAll { now - it.value.second > STALE_MS }
        val merged = seen.values.map { it.first }.sortedByDescending { it.rssi }
        // Read scanner state here, safely — NEVER inside the update{} lambda.
        // update{} may re-run its lambda, and a throw there (e.g. from
        // currentConnection() on some devices) silently aborts the whole state
        // update, which is what was wiping the list despite a correct merge.
        val current = runCatching { scanner.currentConnection() }.getOrNull()
        val wifiOn = runCatching { scanner.isWifiEnabled }.getOrDefault(true)
        val locOn = runCatching { scanner.isLocationServiceEnabled() }.getOrDefault(true)
        Log.w("WifiAnalyzer", "applyResults: read=${nets.size} merged=${merged.size}")
        _uiState.update {
            it.copy(
                networks = merged,
                rawScanCount = raw,
                current = current,
                wifiEnabled = wifiOn,
                locationServiceOn = locOn,
                isScanning = false
            )
        }
    }

    /**
     * Steady background refresh. Android's own periodic scans populate the cache
     * even when our startScan() is throttled, so re-reading every few seconds
     * keeps the list current without the user tapping Scan.
     */
    private fun startPolling() {
        if (pollJob != null) return
        pollJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                if (_uiState.value.hasPermission) {
                    runCatching {
                        // Only ask for a fresh scan occasionally — scanning too
                        // often is what makes the framework return flickery,
                        // partial result sets. Reading the cache is cheap and safe.
                        if (tick % 4 == 0) scanner.requestScan()
                        refreshNow()
                    }
                }
                tick++
                delay(5_000)
            }
        }
    }

    private fun refreshNow() {
        val nets = scanner.currentResults()
        applyResults(nets, scanner.rawScanCount())
    }

    companion object {
        /** How long a network stays in the list after its last sighting. */
        private const val STALE_MS = 25_000L
    }

    fun scan() {
        if (!_uiState.value.hasPermission) return
        val wifiOn = runCatching { scanner.isWifiEnabled }.getOrDefault(true)
        val locOn = runCatching { scanner.isLocationServiceEnabled() }.getOrDefault(true)
        _uiState.update {
            it.copy(
                isScanning = true,
                wifiEnabled = wifiOn,
                locationServiceOn = locOn
            )
        }
        val requested = scanner.requestScan()
        _uiState.update {
            it.copy(
                lastScanMessage = if (requested) {
                    null
                } else {
                    "Showing the most recent results — Android is rate-limiting new scans."
                }
            )
        }
        // Never let the UI get stuck on "Scanning…": refresh and clear after a bit.
        viewModelScope.launch {
            delay(5_000)
            runCatching { refreshNow() }
            _uiState.update { it.copy(isScanning = false) }
        }
    }

    fun connect(network: WifiNetwork, passphrase: String) {
        _uiState.update { it.copy(connection = ConnectionState.Connecting(network.displaySsid)) }
        viewModelScope.launch {
            val result = runCatching {
                connector.connect(
                    ssid = network.ssid,
                    passphrase = passphrase,
                    security = network.security
                )
            }.getOrElse { ConnectResult.Failed(it.message ?: "Connection error") }
            val state = when (result) {
                is ConnectResult.Success ->
                    ConnectionState.Result(network.displaySsid, true, "Connected successfully.")
                is ConnectResult.Failed ->
                    ConnectionState.Result(network.displaySsid, false, result.reason)
                is ConnectResult.TimedOut ->
                    ConnectionState.Result(network.displaySsid, false, "Timed out before the network became available.")
            }
            val current = runCatching { scanner.currentConnection() }.getOrNull()
            _uiState.update { it.copy(connection = state, current = current) }
        }
    }

    fun dismissConnectionResult() {
        _uiState.update { it.copy(connection = ConnectionState.Idle) }
    }

    /** Mark a network as the user's own and remember its password. */
    fun saveNetwork(ssid: String, password: String) {
        savedStore.save(ssid, password)
        _uiState.update { it.copy(savedSsids = savedStore.savedSsids()) }
    }

    fun unsaveNetwork(ssid: String) {
        savedStore.remove(ssid)
        _uiState.update { it.copy(savedSsids = savedStore.savedSsids()) }
    }

    fun hasSavedPassword(ssid: String): Boolean = savedStore.passwordFor(ssid) != null

    /** Connect to a saved network using its stored password (one tap). */
    fun connectSaved(network: WifiNetwork) {
        val password = savedStore.passwordFor(network.ssid) ?: ""
        connect(network, password)
    }

    override fun onCleared() {
        super.onCleared()
        connector.releaseActive()
    }
}
