package com.wifianalyzer.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wifianalyzer.app.R
import com.wifianalyzer.app.data.Band
import com.wifianalyzer.app.data.WifiNetwork
import com.wifianalyzer.app.ui.components.ChannelGraph
import com.wifianalyzer.app.ui.components.ConnectDialog
import com.wifianalyzer.app.ui.components.NetworkCard

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    state: WifiUiState,
    onScan: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onConnect: (WifiNetwork, String) -> Unit,
    onConnectSaved: (WifiNetwork) -> Unit,
    onSaveNetwork: (String, String) -> Unit,
    onUnsaveNetwork: (String) -> Unit,
    onDismissResult: () -> Unit
) {
    var dialogNetwork by remember { mutableStateOf<WifiNetwork?>(null) }
    var saveDialogNetwork by remember { mutableStateOf<WifiNetwork?>(null) }
    var showDiagnostics by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Wi-Fi Analyzer")
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "v${com.wifianalyzer.app.BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                actions = {
                    TextButton(onClick = { showDiagnostics = true }) { Text("Logs") }
                }
            )
        },
        floatingActionButton = {
            if (state.hasPermission) {
                ExtendedFloatingActionButton(
                    onClick = onScan,
                    icon = {
                        if (state.isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        } else {
                            Icon(painterResource(R.drawable.ic_refresh), contentDescription = null)
                        }
                    },
                    text = { Text(if (state.isScanning) "Scanning…" else "Scan networks") }
                )
            }
        }
    ) { inner ->
        Box(modifier = Modifier.fillMaxSize().padding(inner)) {
            when {
                !state.hasPermission -> PermissionPrompt(onRequestPermission)
                !state.wifiEnabled -> WifiDisabledPrompt()
                else -> MainContent(
                    state = state,
                    onCardConnect = { dialogNetwork = it },
                    onCardConnectSaved = onConnectSaved,
                    onCardToggleSave = { net ->
                        if (state.savedSsids.contains(net.ssid)) {
                            onUnsaveNetwork(net.ssid)
                        } else {
                            saveDialogNetwork = net
                        }
                    },
                    onOpenLocationSettings = onOpenLocationSettings
                )
            }

            AnimatedVisibility(
                visible = state.isScanning,
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }

    dialogNetwork?.let { net ->
        ConnectDialog(
            network = net,
            onDismiss = { dialogNetwork = null },
            onConnect = { pwd ->
                onConnect(net, pwd)
                dialogNetwork = null
            }
        )
    }

    saveDialogNetwork?.let { net ->
        ConnectDialog(
            network = net,
            confirmLabel = "Save",
            titlePrefix = "Save",
            onDismiss = { saveDialogNetwork = null },
            onConnect = { pwd ->
                onSaveNetwork(net.ssid, pwd)
                saveDialogNetwork = null
            }
        )
    }

    when (val conn = state.connection) {
        is ConnectionState.Connecting -> ConnectingDialog(conn.ssid)
        is ConnectionState.Result -> ResultDialog(conn, onDismissResult)
        ConnectionState.Idle -> Unit
    }

    if (showDiagnostics) {
        DiagnosticsScreen(onClose = { showDiagnostics = false })
    }
}

@Composable
private fun MainContent(
    state: WifiUiState,
    onCardConnect: (WifiNetwork) -> Unit,
    onCardConnectSaved: (WifiNetwork) -> Unit,
    onCardToggleSave: (WifiNetwork) -> Unit,
    onOpenLocationSettings: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) }
    var myNetworksOnly by remember { mutableStateOf(false) }
    // null = Both bands (the default).
    var selectedBand by remember { mutableStateOf<Band?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            SummaryHeader(state)

            if (state.locationBlocksScanning) {
                Spacer(Modifier.height(10.dp))
                LocationBanner(onOpenLocationSettings)
            }

            state.lastScanMessage?.let { msg ->
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = Color.Transparent,
            modifier = Modifier.padding(top = 8.dp)
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Networks") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Channels") }
            )
        }

        when (selectedTab) {
            0 -> NetworkList(
                state = state,
                myNetworksOnly = myNetworksOnly,
                onToggleMyNetworksOnly = { myNetworksOnly = it },
                onCardConnect = onCardConnect,
                onCardConnectSaved = onCardConnectSaved,
                onCardToggleSave = onCardToggleSave
            )
            else -> ChannelTab(
                state = state,
                selectedBand = selectedBand,
                onBandChange = { selectedBand = it }
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ChannelTab(
    state: WifiUiState,
    selectedBand: Band?,
    onBandChange: (Band?) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp, 12.dp, 16.dp, 96.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selectedBand == null,
                onClick = { onBandChange(null) },
                label = { Text("Both") }
            )
            listOf(Band.BAND_2_4, Band.BAND_5).forEach { band ->
                FilterChip(
                    selected = selectedBand == band,
                    onClick = { onBandChange(band) },
                    label = { Text(band.label) }
                )
            }
        }

        if (selectedBand == null) {
            // Both bands, stacked.
            BandGraphSection(state, Band.BAND_2_4)
            Spacer(Modifier.height(20.dp))
            BandGraphSection(state, Band.BAND_5)
        } else {
            ChannelGraph(
                networks = state.networks,
                band = selectedBand,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun BandGraphSection(state: WifiUiState, band: Band) {
    val count = state.networks.count { it.band == band }
    Text(
        "${band.label}  ·  $count network${if (count == 1) "" else "s"}",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
    )
    ChannelGraph(
        networks = state.networks,
        band = band,
        modifier = Modifier.fillMaxWidth()
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun NetworkList(
    state: WifiUiState,
    myNetworksOnly: Boolean,
    onToggleMyNetworksOnly: (Boolean) -> Unit,
    onCardConnect: (WifiNetwork) -> Unit,
    onCardConnectSaved: (WifiNetwork) -> Unit,
    onCardToggleSave: (WifiNetwork) -> Unit
) {
    val visible = if (myNetworksOnly) {
        state.networks.filter { state.savedSsids.contains(it.ssid) }
    } else {
        state.networks
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            FilterChip(
                selected = myNetworksOnly,
                onClick = { onToggleMyNetworksOnly(!myNetworksOnly) },
                label = { Text("My networks only") },
                leadingIcon = {
                    Icon(
                        painter = painterResource(
                            if (myNetworksOnly) R.drawable.ic_star else R.drawable.ic_star_border
                        ),
                        contentDescription = null,
                        modifier = Modifier.height(18.dp)
                    )
                }
            )
        }

        if (visible.isEmpty()) {
            item {
                if (myNetworksOnly) {
                    Text(
                        "No saved networks yet. Tap the ☆ on a network to save it as yours.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.padding(top = 40.dp)
                    )
                } else {
                    EmptyState(state)
                }
            }
        } else {
            items(visible, key = { it.bssid.ifBlank { it.ssid } }) { net ->
                NetworkCard(
                    network = net,
                    isSaved = state.savedSsids.contains(net.ssid),
                    onConnect = onCardConnect,
                    onConnectSaved = onCardConnectSaved,
                    onToggleSave = onCardToggleSave
                )
            }
        }
    }
}

@Composable
private fun SummaryHeader(state: WifiUiState) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(R.drawable.ic_wifi),
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(0.dp))
            Column(modifier = Modifier.padding(start = 14.dp).weight(1f)) {
                Text(
                    "${state.networks.size} networks found",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                val connected = state.current
                Text(
                    text = if (connected != null) {
                        "Connected to ${connected.ssid} · ${connected.rssi} dBm · ${connected.linkSpeedMbps} Mbps"
                    } else {
                        "Not connected to any network"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun EmptyState(state: WifiUiState) {
    val message = when {
        state.locationBlocksScanning ->
            "Turn on Location (above) — Android hides Wi-Fi scan results while it's off."
        state.isScanning -> "Scanning for nearby networks…"
        else -> "No networks found yet. Tap Scan networks, and make sure Wi-Fi and Location are on."
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            painterResource(R.drawable.ic_wifi),
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Spacer(Modifier.height(20.dp))
        Text(
            "Diagnostics",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        )
        Text(
            "Android API ${state.androidSdk} · Wi-Fi ${onOff(state.wifiEnabled)} · " +
                "Location ${onOff(state.locationServiceOn)} · Permission " +
                (if (state.hasPermission) "granted" else "denied"),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            modifier = Modifier.padding(horizontal = 24.dp)
        )
        Text(
            "Scan read: raw=${state.rawScanCount} · shown=${state.networks.size}",
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        )
    }
}

private fun onOff(value: Boolean): String = if (value) "on" else "off"

@Composable
private fun LocationBanner(onOpenLocationSettings: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "Location is off",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Wi-Fi scan results stay hidden until the system Location toggle is on — " +
                    "this is an Android rule, and most phones enforce it. Turn Location on, " +
                    "then come back and tap Scan.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(10.dp))
            Button(onClick = onOpenLocationSettings) { Text("Open Location settings") }
        }
    }
}

@Composable
private fun PermissionPrompt(onRequestPermission: () -> Unit) {
    CenteredMessage(
        icon = { Icon(painterResource(R.drawable.ic_wifi), null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary) },
        title = "Location & nearby-device access needed",
        body = "Android requires this permission to read Wi-Fi scan results (SSIDs and signal). " +
            "The app uses it only to list networks — nothing is uploaded.",
        action = {
            Button(onClick = onRequestPermission) { Text("Grant permission") }
        }
    )
}

@Composable
private fun WifiDisabledPrompt() {
    CenteredMessage(
        icon = { Icon(painterResource(R.drawable.ic_wifi_off), null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.error) },
        title = "Wi-Fi is turned off",
        body = "Turn on Wi-Fi in your device settings, then tap Scan networks. " +
            "Android 10+ no longer lets apps toggle Wi-Fi on your behalf.",
        action = {}
    )
}

@Composable
private fun CenteredMessage(
    icon: @Composable () -> Unit,
    title: String,
    body: String,
    action: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon()
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
        Spacer(Modifier.height(24.dp))
        action()
    }
}

@Composable
private fun ConnectingDialog(ssid: String) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        title = { Text("Connecting to $ssid") },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                Text(
                    "  Waiting for Android to join the network…",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    )
}

@Composable
private fun ResultDialog(result: ConnectionState.Result, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("OK") }
        },
        title = { Text(if (result.success) "Connected" else "Couldn't connect") },
        text = { Text("${result.ssid}\n\n${result.message}") }
    )
}
