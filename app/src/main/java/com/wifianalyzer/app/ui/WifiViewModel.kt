package com.wifianalyzer.app.ui

import android.app.Application
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wifianalyzer.app.data.ConnectResult
import com.wifianalyzer.app.data.CurrentConnection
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

    private val _uiState = MutableStateFlow(WifiUiState())
    val uiState: StateFlow<WifiUiState> = _uiState.asStateFlow()

    private var observeJob: Job? = null
    private var pollJob: Job? = null

    fun onPermissionResult(granted: Boolean) {
        _uiState.update {
            it.copy(
                hasPermission = granted,
                wifiEnabled = scanner.isWifiEnabled,
                locationServiceOn = scanner.isLocationServiceEnabled()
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
                    _uiState.update {
                        it.copy(
                            networks = networks,
                            rawScanCount = scanner.rawScanCount(),
                            current = scanner.currentConnection(),
                            wifiEnabled = scanner.isWifiEnabled,
                            locationServiceOn = scanner.isLocationServiceEnabled(),
                            isScanning = false
                        )
                    }
                }
            } catch (e: Exception) {
                // Never let a framework quirk take down the app.
                _uiState.update { it.copy(isScanning = false) }
            }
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
            while (isActive) {
                if (_uiState.value.hasPermission) {
                    runCatching {
                        scanner.requestScan()
                        refreshNow()
                    }
                }
                delay(6_000)
            }
        }
    }

    private fun refreshNow() {
        val raw = scanner.rawScanCount()
        val nets = scanner.currentResults()
        Log.w("WifiAnalyzer", "refresh: raw=$raw mapped=${nets.size} wifiEnabled=${scanner.isWifiEnabled}")
        _uiState.update {
            it.copy(
                networks = nets,
                rawScanCount = raw,
                current = scanner.currentConnection(),
                wifiEnabled = scanner.isWifiEnabled,
                locationServiceOn = scanner.isLocationServiceEnabled()
            )
        }
    }

    fun scan() {
        if (!_uiState.value.hasPermission) return
        _uiState.update {
            it.copy(
                isScanning = true,
                wifiEnabled = scanner.isWifiEnabled,
                locationServiceOn = scanner.isLocationServiceEnabled()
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
            _uiState.update { it.copy(connection = state, current = scanner.currentConnection()) }
        }
    }

    fun dismissConnectionResult() {
        _uiState.update { it.copy(connection = ConnectionState.Idle) }
    }

    override fun onCleared() {
        super.onCleared()
        connector.releaseActive()
    }
}
