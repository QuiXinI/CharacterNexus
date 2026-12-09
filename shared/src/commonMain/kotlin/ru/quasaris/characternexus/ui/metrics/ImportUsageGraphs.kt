package ru.quasaris.characternexus.ui.metrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.quasaris.characternexus.monitor.IoSample
import ru.quasaris.characternexus.monitor.SystemMetricsState

private const val HISTORY_SLOTS_COMPACT = 30
private const val WARN_RAMP_START = 0.7f
private const val MINIMUM_BAR_FRACTION = 0.04f
private const val COLOR_AVERAGE_SAMPLES = 3

private val BarCornerRadius = 2.dp
private const val MAX_SLOT_TO_BAR_RATIO = 2f
private const val HISTORY_TRACK_ALPHA = 0.12f
private const val CORE_TRACK_ALPHA = 0.3f

@Composable
fun ImportUsageGraphs(
    metricsState: SystemMetricsState,
    modifier: Modifier = Modifier
) {
    val heapSamples = metricsState.heapSamples
    val coreLoads = metricsState.cpuCoreLoads
    val ioSamples = metricsState.ioSamples
    val limitMb = metricsState.heapLimitMb.takeIf { it > 0 } ?: 512
    val ramTotalMb = metricsState.ramTotalMb

    AnimatedVisibility(
        visible = heapSamples.isNotEmpty() || coreLoads.isNotEmpty(),
        modifier = modifier
    ) {
        val spacing = 8.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing)
        ) {
            HeapUsagePanel(heapSamples, limitMb, ramTotalMb, Modifier.weight(1f))
            if (ioSamples.isNotEmpty()) {
                IoUsagePanel(ioSamples, Modifier.weight(1f))
            }
            if (coreLoads.isNotEmpty()) {
                CpuUsagePanel(coreLoads, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeapUsagePanel(
    samples: List<Int>,
    limitMb: Int,
    ramTotalMb: Int,
    modifier: Modifier = Modifier
) {
    val accentColor = MaterialTheme.colorScheme.primary
    val warnColor = MaterialTheme.colorScheme.error

    val fractions = samples.map {
        if (limitMb > 0) (it / limitMb.toFloat()).coerceIn(0f, 1f) else 0f
    }
    val current = fractions.lastOrNull() ?: 0f

    var rollingAverage = 0f
    val colorFractions = fractions.map { fraction ->
        rollingAverage = (rollingAverage * COLOR_AVERAGE_SAMPLES + fraction) / (COLOR_AVERAGE_SAMPLES + 1)
        rollingAverage
    }

    val currentMb = samples.lastOrNull() ?: 0
    val headlineText = "$currentMb MB"
    val suffixText = if (ramTotalMb > 0) "/ $limitMb MB ($ramTotalMb MB)" else "/ $limitMb MB"

    UsagePanel(
        label = "Использование памяти",
        headline = headlineText,
        detail = "$currentMb / $limitMb / $ramTotalMb MB",
        accentColor = lerp(accentColor, warnColor, warnRamp(colorFractions.lastOrNull() ?: 0f)),
        modifier = modifier,
        headlineSuffix = suffixText
    ) {
        UsageHistoryBars(
            fractions = fractions,
            color = accentColor,
            warnColor = warnColor,
            height = 32.dp,
            warnFractions = colorFractions
        )
    }
}

@Composable
private fun CpuUsagePanel(
    coreLoads: List<Int>,
    modifier: Modifier = Modifier
) {
    val accentColor = MaterialTheme.colorScheme.tertiary
    val warnColor = MaterialTheme.colorScheme.error
    val average = remember(coreLoads) { if (coreLoads.isNotEmpty()) coreLoads.average().toInt() else 0 }

    UsagePanel(
        label = "Использование CPU",
        headline = "$average%",
        detail = "${coreLoads.size} cores",
        accentColor = lerp(accentColor, warnColor, warnRamp(average / 100f)),
        modifier = modifier
    ) {
        CoreLoadBars(coreLoads, accentColor, warnColor, 32.dp)
    }
}

@Composable
private fun IoUsagePanel(
    samples: List<IoSample>,
    modifier: Modifier = Modifier
) {
    val peak = (samples.maxOfOrNull { it.totalKbPerSec } ?: 1L).toFloat()
    val fractions = samples.map {
        if (peak > 0f) (it.totalKbPerSec / peak).coerceIn(0f, 1f) else 0f
    }
    val current = samples.lastOrNull() ?: IoSample()
    val accentColor = MaterialTheme.colorScheme.secondary

    val mbSec = current.totalKbPerSec / 1024.0
    val currentMbSec = "${(mbSec * 10).toInt() / 10.0} MB/s"

    UsagePanel(
        label = "I/O Хранилища",
        headline = currentMbSec,
        detail = "↓ ${current.readKbPerSec} KB/s",
        accentColor = accentColor,
        modifier = modifier
    ) {
        UsageHistoryBars(fractions, accentColor, warnColor = null, 32.dp)
    }
}

@Composable
private fun UsagePanel(
    label: String,
    headline: String,
    detail: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    headlineSuffix: String? = null,
    graph: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )

                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 12.sp,
                    maxLines = 1
                )

                if (headlineSuffix != null) {
                    Text(
                        text = headlineSuffix,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        fontSize = 9.sp,
                        maxLines = 1
                    )
                }
            }

            graph()
        }
    }
}

@Composable
private fun UsageHistoryBars(
    fractions: List<Float>,
    color: Color,
    warnColor: Color?,
    height: Dp,
    warnFractions: List<Float> = fractions
) {
    val slotCount = HISTORY_SLOTS_COMPACT
    UsageBars(
        fractions = fractions.takeLast(slotCount),
        slotCount = slotCount,
        spacing = 1.dp,
        color = color,
        warnColor = warnColor,
        height = height,
        trackAlpha = HISTORY_TRACK_ALPHA,
        isCpuCoreBar = false,
        warnFractions = warnFractions.takeLast(slotCount)
    )
}

@Composable
private fun CoreLoadBars(
    loads: List<Int>,
    color: Color,
    warnColor: Color,
    height: Dp
) {
    val fractions = loads.map { (it / 100f).coerceIn(0f, 1f) }
    UsageBars(
        fractions = fractions,
        slotCount = fractions.size,
        spacing = 2.dp,
        color = color,
        warnColor = warnColor,
        height = height,
        trackAlpha = CORE_TRACK_ALPHA,
        maxBarWidth = null,
        isCpuCoreBar = true
    )
}

@Composable
private fun UsageBars(
    fractions: List<Float>,
    slotCount: Int,
    spacing: Dp,
    color: Color,
    warnColor: Color?,
    height: Dp,
    trackAlpha: Float,
    maxBarWidth: Dp? = null,
    isCpuCoreBar: Boolean = false,
    warnFractions: List<Float> = fractions
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = trackAlpha)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
    ) {
        if (fractions.isEmpty() || slotCount <= 0) return@Canvas

        val gap = spacing.toPx()
        val evenSlot = size.width / slotCount
        val evenWidth = (evenSlot - gap).coerceAtLeast(1f)
        val barWidth = maxBarWidth?.toPx()?.let(evenWidth::coerceAtMost) ?: evenWidth

        val slotWidth = if (barWidth < evenWidth) {
            evenSlot.coerceAtMost(barWidth * MAX_SLOT_TO_BAR_RATIO)
        } else {
            evenSlot
        }
        val leadingOffset = (size.width - slotWidth * slotCount) / 2f
        val barInset = (slotWidth - barWidth) / 2f

        val corner = CornerRadius(BarCornerRadius.toPx().coerceAtMost(barWidth / 2f))
        val minimumHeight = size.height * MINIMUM_BAR_FRACTION
        val firstSlot = slotCount - fractions.size

        fractions.forEachIndexed { index, fraction ->
            val left = leadingOffset + (firstSlot + index) * slotWidth + barInset

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(left, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = corner
            )

            val barHeight = (size.height * fraction.coerceIn(0f, 1f)).coerceAtLeast(minimumHeight)

            val barColor = if (isCpuCoreBar && warnColor != null) {
                lerp(color, warnColor, fraction.coerceIn(0f, 1f))
            } else if (warnColor != null) {
                lerp(color, warnColor, warnRamp(warnFractions.getOrElse(index) { fraction }))
            } else {
                color
            }

            drawRoundRect(
                color = barColor,
                topLeft = Offset(left, size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = corner
            )
        }
    }
}

private fun warnRamp(fraction: Float) =
    ((fraction - WARN_RAMP_START) / (1f - WARN_RAMP_START)).coerceIn(0f, 1f)

private fun Float.asPercent() = "${(this * 100).toInt()}%"
