package com.wifianalyzer.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.wifianalyzer.app.R
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wifianalyzer.app.data.SecurityType
import com.wifianalyzer.app.data.WifiNetwork

@Composable
fun NetworkCard(
    network: WifiNetwork,
    isSaved: Boolean,
    onConnect: (WifiNetwork) -> Unit,
    onConnectSaved: (WifiNetwork) -> Unit,
    onToggleSave: (WifiNetwork) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        onClick = { expanded = !expanded },
        colors = CardDefaults.cardColors(
            containerColor = if (network.isConnected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            }
        ),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = network.displaySsid,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (network.isConnected) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                painter = painterResource(R.drawable.ic_check_circle),
                                contentDescription = "Connected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.height(18.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${network.rssi} dBm · ${network.band.label} · Ch ${network.channel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    SignalBars(level = network.signalLevel, rssi = network.rssi)
                    Spacer(Modifier.height(4.dp))
                    SecurityBadge(network.security)
                }
                IconButton(onClick = { onToggleSave(network) }) {
                    Icon(
                        painter = painterResource(
                            if (isSaved) R.drawable.ic_star else R.drawable.ic_star_border
                        ),
                        contentDescription = if (isSaved) "Remove from my networks" else "Save as my network",
                        tint = if (isSaved) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        },
                        modifier = Modifier.height(22.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column {
                    Spacer(Modifier.height(12.dp))
                    DetailRow("Security", network.security.label)
                    DetailRow("BSSID", network.bssid.ifBlank { "—" })
                    DetailRow("Frequency", "${network.frequencyMhz} MHz")
                    DetailRow("Band", network.band.label)
                    DetailRow("Channel", network.channel.toString())
                    DetailRow("Signal", "${network.rssi} dBm (${network.signalLevel}/4)")
                    DetailRow("Status", if (network.isConnected) "Connected" else "Not connected")

                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = { if (isSaved) onConnectSaved(network) else onConnect(network) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                isSaved -> "Connect (saved)"
                                network.isConnected -> "Reconnect"
                                else -> "Connect"
                            }
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (isSaved) {
                            "One-tap connect using your saved password. Tap the star to remove it."
                        } else {
                            "You'll enter the password for a network you own. Tap the star to " +
                                "save it as yours for one-tap connect."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SecurityBadge(security: SecurityType) {
    val icon = if (security.isOpen) {
        painterResource(R.drawable.ic_lock_open)
    } else {
        painterResource(R.drawable.ic_lock)
    }
    AssistChip(
        onClick = {},
        enabled = false,
        label = { Text(security.label, style = MaterialTheme.typography.labelMedium) },
        leadingIcon = {
            Icon(icon, contentDescription = null, modifier = Modifier.height(14.dp))
        },
        colors = AssistChipDefaults.assistChipColors(
            disabledContainerColor = Color.Transparent,
            disabledLabelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            disabledLeadingIconContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
        )
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}
