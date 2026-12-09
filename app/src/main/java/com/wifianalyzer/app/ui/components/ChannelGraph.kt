package com.wifianalyzer.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifianalyzer.app.data.Band
import com.wifianalyzer.app.data.WifiNetwork
import kotlin.math.max

/** Band ranges and the standard channels labelled on the X axis. */
private data class BandSpec(
    val freqMin: Int,
    val freqMax: Int,
    val labelChannels: List<Int>
) {
    fun channelFreq(ch: Int): Int = when {
        ch == 14 -> 2484
        ch <= 14 -> 2407 + ch * 5     // 2.4 GHz
        else -> 5000 + ch * 5         // 5 GHz
    }
}

private val spec24 = BandSpec(
    freqMin = 2401, freqMax = 2484,
    labelChannels = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14)
)
private val spec5 = BandSpec(
    freqMin = 5160, freqMax = 5885,
    labelChannels = listOf(36, 44, 52, 60, 100, 108, 116, 124, 132, 140, 149, 157, 165)
)

private const val RSSI_FLOOR = -100f
private const val RSSI_CEIL = -30f

/**
 * Draws signal-strength curves (dBm vs. channel) for every network in the chosen
 * band — the classic Wi-Fi analyzer view for spotting channel congestion. All data
 * is live scan data; peaks sit at each AP's real RSSI and centre frequency.
 */
@Composable
fun ChannelGraph(
    networks: List<WifiNetwork>,
    band: Band,
    modifier: Modifier = Modifier
) {
    val spec = if (band == Band.BAND_2_4) spec24 else spec5
    val inBand = networks.filter { it.band == band && it.frequencyMhz in (spec.freqMin - 30)..(spec.freqMax + 30) }

    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val axisTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    val palette = graphPalette()
    val density = LocalDensity.current
    val labelPx = with(density) { 11.sp.toPx() }

    if (inBand.isEmpty()) {
        Text(
            "No ${band.label} networks in range.",
            style = MaterialTheme.typography.bodyMedium,
            color = axisTextColor,
            modifier = modifier.padding(24.dp)
        )
        return
    }

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .padding(top = 8.dp)
        ) {
            val leftPad = 34f
            val bottomPad = 26f
            val topPad = 14f
            val plotW = size.width - leftPad
            val plotH = size.height - bottomPad - topPad

            fun freqToX(freq: Int): Float {
                val frac = (freq - spec.freqMin).toFloat() / (spec.freqMax - spec.freqMin)
                return leftPad + frac.coerceIn(-0.1f, 1.1f) * plotW
            }
            fun rssiToY(rssi: Int): Float {
                val frac = (rssi - RSSI_FLOOR) / (RSSI_CEIL - RSSI_FLOOR)
                return topPad + (1f - frac.coerceIn(0f, 1f)) * plotH
            }

            val bottomY = topPad + plotH

            // Horizontal gridlines + dBm labels.
            val dbmPaint = Paint().apply {
                color = axisTextColor.toArgb(); textSize = labelPx; isAntiAlias = true
            }
            for (dbm in intArrayOf(-90, -70, -50, -30)) {
                val y = rssiToY(dbm)
                drawLine(gridColor, start = androidx.compose.ui.geometry.Offset(leftPad, y),
                    end = androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 1f)
                drawContext.canvas.nativeCanvas.drawText("$dbm", 2f, y + labelPx / 3, dbmPaint)
            }

            // X-axis channel labels.
            val chPaint = Paint().apply {
                color = axisTextColor.toArgb(); textSize = labelPx; isAntiAlias = true
                textAlign = Paint.Align.CENTER
            }
            spec.labelChannels.forEach { ch ->
                val x = freqToX(spec.channelFreq(ch))
                if (x in leftPad..size.width) {
                    drawContext.canvas.nativeCanvas.drawText("$ch", x, size.height - 4f, chPaint)
                }
            }

            // One bell curve per network.
            val half = max(10f, plotW * 11f / (spec.freqMax - spec.freqMin)) // ~22 MHz footprint
            inBand.sortedBy { it.rssi }.forEachIndexed { index, net ->
                val peakX = freqToX(net.frequencyMhz)
                val peakY = rssiToY(net.rssi)
                val color = palette[index % palette.size]

                val path = Path().apply {
                    moveTo(peakX - half, bottomY)
                    cubicTo(peakX - half / 2, bottomY, peakX - half / 2, peakY, peakX, peakY)
                    cubicTo(peakX + half / 2, peakY, peakX + half / 2, bottomY, peakX + half, bottomY)
                    close()
                }
                drawPath(path, color.copy(alpha = 0.14f))
                drawPath(path, color.copy(alpha = 0.9f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f))

                // SSID label above the peak.
                val namePaint = Paint().apply {
                    this.color = color.toArgb(); textSize = labelPx; isAntiAlias = true
                    textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
                }
                val label = net.displaySsid.take(10)
                drawContext.canvas.nativeCanvas.drawText(label, peakX, peakY - 5f, namePaint)
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            "Channel (x) · signal dBm (y) — overlapping peaks on the same channel mean congestion.",
            style = MaterialTheme.typography.labelMedium,
            color = axisTextColor,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Spacer(Modifier.height(10.dp))
        Legend(networks = inBand.sortedBy { it.rssi }, palette = palette)
    }
}

@Composable
private fun Legend(networks: List<WifiNetwork>, palette: List<Color>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        networks.forEachIndexed { index, net ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                LegendDot(color = palette[index % palette.size])
                Spacer(Modifier.width(8.dp))
                Text(
                    "${net.displaySsid}  ·  Ch ${net.channel}  ·  ${net.rssi} dBm",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color) {
    Canvas(modifier = Modifier.height(14.dp).width(14.dp)) {
        drawCircle(color = color, radius = size.minDimension / 2.6f)
    }
}

/** A readable categorical palette that works in light and dark. */
@Composable
private fun graphPalette(): List<Color> = listOf(
    Color(0xFF2E9E4B),
    Color(0xFF3B82C4),
    Color(0xFFE0A000),
    Color(0xFFD4722B),
    Color(0xFF8E5BC9),
    Color(0xFF17A2A2),
    Color(0xFFC0497A),
    Color(0xFF6B8E23)
)
