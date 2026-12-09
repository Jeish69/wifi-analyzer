package com.wifianalyzer.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.wifianalyzer.app.ui.theme.signalMedium
import com.wifianalyzer.app.ui.theme.signalNone
import com.wifianalyzer.app.ui.theme.signalStrong
import com.wifianalyzer.app.ui.theme.signalWeak

/** Colour for a given RSSI, used consistently across the dashboard. */
fun signalColor(rssi: Int): Color = when {
    rssi >= -60 -> signalStrong
    rssi >= -70 -> signalMedium
    rssi >= -80 -> signalWeak
    else -> signalNone
}

/** Four-bar strength indicator driven by a 0..4 level. */
@Composable
fun SignalBars(level: Int, rssi: Int, modifier: Modifier = Modifier) {
    val active = signalColor(rssi)
    val inactive = MaterialTheme.colorScheme.surfaceVariant
    Row(
        modifier = modifier.height(24.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        val heights = listOf(8.dp, 13.dp, 18.dp, 24.dp)
        heights.forEachIndexed { index, h ->
            Spacer(
                modifier = Modifier
                    .width(5.dp)
                    .height(h)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (index < level) active else inactive)
            )
        }
    }
}
