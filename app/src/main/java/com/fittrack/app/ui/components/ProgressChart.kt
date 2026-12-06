package com.fittrack.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.fittrack.app.domain.model.ProgressDataPoint
import com.fittrack.app.ui.theme.FitMotion
import com.fittrack.app.ui.theme.FitTrackTheme
import com.fittrack.app.ui.theme.Numeric
import com.fittrack.app.ui.theme.rememberFitHaptics
import com.fittrack.app.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/** How a [LineTrendChart] words the change chip beside its headline number. */
enum class TrendStats {
    /** Signed change since the first point ("+29.5 kg"): for lifts, where up is good (green). */
    PROGRESS,
    /** Size of the change since the first point, neutral: for body metrics, where "better" depends on the goal. */
    CHANGE,
}

/**
 * Exercise-progress chart. Thin wrapper over [LineTrendChart] for
 * [ProgressDataPoint] series: it supplies the dates for the x axis.
 */
@Composable
fun ProgressChart(
    dataPoints: List<ProgressDataPoint>,
    label: String,
    valueSelector: (ProgressDataPoint) -> Double,
    modifier: Modifier = Modifier,
    lineColor: Color = MaterialTheme.colorScheme.primary,
    /** Weight unit of the values ("kg"), written after the change in the chip. */
    unit: String? = null,
    /** Mark the best value with a dashed "PR" rule (strength series). */
    showRecord: Boolean = false,
    /** Draw bars from zero instead of a line (volume). */
    bars: Boolean = false,
) {
    if (dataPoints.isEmpty()) return
    LineTrendChart(
        values = dataPoints.map { valueSelector(it) },
        label = label,
        modifier = modifier,
        lineColor = lineColor,
        stats = TrendStats.PROGRESS,
        changeUnit = unit,
        dates = dataPoints.map { it.date },
        showRecord = showRecord,
        bars = bars,
    )
}

/**
 * Trend chart over an ordered list of values (oldest first), used for lift
 * progress, session volume and body-metric trends.
 *
 * Above the plot: the latest value as the headline, with a chip for the change
 * since the first point. The plot has horizontal grid lines with value labels
 * (padded to the data for a line, from zero for bars), date ticks when [dates]
 * are given, a gradient under the line and an emphasised last point. Tap or
 * drag across it to read any point: a rule and a callout follow the finger
 * with a light tick per point.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LineTrendChart(
    values: List<Double>,
    label: String,
    modifier: Modifier = Modifier,
    lineColor: Color = MaterialTheme.colorScheme.primary,
    stats: TrendStats = TrendStats.PROGRESS,
    formatValue: (Double) -> String = ::chartNumber,
    /** Unit written after the change in a [TrendStats.PROGRESS] chip. */
    changeUnit: String? = null,
    /** Epoch millis for each value, for the date ticks and the callout. */
    dates: List<Long>? = null,
    showRecord: Boolean = false,
    bars: Boolean = false,
    /** Shown in place of the plot when there is only one point. */
    singlePointHint: String = "Log one more session to see a trend",
) {
    if (values.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberFitHaptics()
    val pointDates = dates?.takeIf { it.size == values.size }
    val latest = values.last()
    val first = values.first()

    Column(modifier = modifier.padding(16.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
        )

        // Headline: the latest value, and how it has moved since the first point.
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RollingDigits(
                text = formatValue(latest),
                style = Numeric.hero,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            if (values.size >= 2) {
                val delta = latest - first
                val amount = formatValue(kotlin.math.abs(delta))
                // A lift that moved by less than the display rounds to is "No change".
                val flat = stats == TrendStats.PROGRESS && kotlin.math.abs(delta) < 0.05
                val direction = if (flat || delta == 0.0) 0 else if (delta > 0) 1 else -1
                val chipText = when {
                    flat -> "No change"
                    stats == TrendStats.PROGRESS ->
                        (if (delta > 0) "+" else "\u2212") + amount + (changeUnit?.let { " $it" } ?: "")
                    else -> amount
                }
                ChangeChip(
                    text = chipText,
                    spokenAmount = amount + (changeUnit?.let { " $it" } ?: ""),
                    direction = direction,
                    positive = stats == TrendStats.PROGRESS && direction > 0,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
                if (pointDates != null) {
                    Text(
                        text = "since ${formatDay(pointDates.first())}",
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
            }
        }

        if (values.size < 2) {
            Text(
                text = singlePointHint,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            return@Column
        }

        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val axisStyle = MaterialTheme.typography.labelSmall.tabular().copy(color = scheme.onSurfaceVariant)
        val calloutValueStyle = MaterialTheme.typography.labelLarge.tabular()
            .copy(color = scheme.onSurface, fontWeight = FontWeight.Bold)
        val axis = remember(values, bars) { niceAxis(values.min(), values.max(), fromZero = bars) }
        val yLabels = remember(axis, axisStyle, density) {
            axis.ticks.map { measurer.measure(axisLabel(it, axis.step, axis.max), axisStyle, density = density) }
        }
        val gutterPx = (yLabels.maxOfOrNull { it.size.width } ?: 0) + with(density) { 8.dp.toPx() }
        val recordIndex = remember(values) { values.indices.maxByOrNull { values[it] } ?: 0 }

        // The series draws itself in whenever it changes.
        val progress = remember(values) { Animatable(0f) }
        LaunchedEffect(values) {
            progress.snapTo(0f)
            progress.animateTo(1f, FitMotion.draw())
        }

        // Point under the finger, while scrubbing or after a tap.
        var selected by remember(values) { mutableStateOf<Int?>(null) }
        fun select(index: Int?) {
            if (index != selected) {
                selected = index
                if (index != null) haptics.scrubTick()
            }
        }

        val gridColor = scheme.outlineVariant
        val ruleColor = scheme.onSurfaceVariant
        val recordColor = scheme.tertiary
        val calloutColor = scheme.surfaceContainerHighest
        val summary = "$label. Latest ${formatValue(latest)}, ${values.size} points."

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .height(if (pointDates != null) 208.dp else 188.dp)
                .semantics { contentDescription = summary }
                .pointerInput(values, bars, gutterPx) {
                    val geometry = PlotGeometry(size.width.toFloat(), gutterPx, 6.dp.toPx(), 12.dp.toPx(), values.size, bars)
                    detectTapGestures { position ->
                        val index = geometry.indexAt(position.x)
                        select(if (selected == index) null else index)
                    }
                }
                .pointerInput(values, bars, gutterPx) {
                    val geometry = PlotGeometry(size.width.toFloat(), gutterPx, 6.dp.toPx(), 12.dp.toPx(), values.size, bars)
                    detectHorizontalDragGestures(
                        onDragStart = { position -> select(geometry.indexAt(position.x)) },
                        onDragEnd = { select(null) },
                        onDragCancel = { select(null) },
                    ) { change, _ ->
                        change.consume()
                        select(geometry.indexAt(change.position.x))
                    }
                }
        ) {
            val geometry = PlotGeometry(size.width, gutterPx, 6.dp.toPx(), 12.dp.toPx(), values.size, bars)
            val dateLabelHeight = if (pointDates != null) 20.dp.toPx() else 0f
            val plotTop = 14.dp.toPx()
            val plotBottom = size.height - dateLabelHeight - 4.dp.toPx()
            val span = (axis.max - axis.min).takeIf { it > 0.0 } ?: 1.0
            fun yOf(value: Double): Float =
                plotBottom - ((value - axis.min) / span * (plotBottom - plotTop)).toFloat()
            val shown = progress.value

            // Horizontal grid lines with their values in the left gutter.
            axis.ticks.forEachIndexed { i, tick ->
                val y = yOf(tick)
                drawLine(gridColor, Offset(gutterPx, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                val layout = yLabels[i]
                drawText(
                    layout,
                    topLeft = Offset(gutterPx - 8.dp.toPx() - layout.size.width, y - layout.size.height / 2f),
                )
            }

            // Date ticks: first, middle and last point.
            if (pointDates != null) {
                val last = values.lastIndex
                listOf(0, last / 2, last).distinct().forEach { i ->
                    val layout = measurer.measure(formatDay(pointDates[i]), axisStyle)
                    val x = (geometry.xOf(i) - layout.size.width / 2f)
                        .coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
                    drawText(layout, topLeft = Offset(x, plotBottom + 6.dp.toPx()))
                }
            }

            val highlighted = selected ?: values.lastIndex

            if (bars) {
                val barWidth = (geometry.slot * 0.62f).coerceAtMost(28.dp.toPx())
                val radius = CornerRadius((barWidth / 2f).coerceAtMost(5.dp.toPx()))
                values.forEachIndexed { i, value ->
                    val top = plotBottom - (plotBottom - yOf(value)) * shown
                    if (plotBottom - top < 0.5f) return@forEachIndexed
                    val x = geometry.xOf(i) - barWidth / 2f
                    val bar = Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = Rect(x, top, x + barWidth, plotBottom),
                                topLeft = radius,
                                topRight = radius,
                            )
                        )
                    }
                    drawPath(bar, color = if (i == highlighted) lineColor else lineColor.copy(alpha = 0.35f))
                }
            } else {
                val points = values.mapIndexed { i, value -> Offset(geometry.xOf(i), yOf(value)) }

                // Dashed rule at the best value.
                if (showRecord) {
                    val y = points[recordIndex].y
                    drawLine(
                        color = recordColor.copy(alpha = 0.8f * shown),
                        start = Offset(gutterPx, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
                    )
                    val layout = measurer.measure("PR", axisStyle.copy(color = recordColor, fontWeight = FontWeight.Bold))
                    // Keep the label clear of the record point itself.
                    val labelX = if (recordIndex > values.lastIndex / 2) gutterPx + 4.dp.toPx()
                    else size.width - layout.size.width - 2.dp.toPx()
                    drawText(layout, topLeft = Offset(labelX, y - layout.size.height - 1.dp.toPx()), alpha = shown)
                }

                val line = Path().apply {
                    points.forEachIndexed { i, pt -> if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y) }
                }
                // Soft fill under the line: accent at the top, clear at the axis.
                val area = Path().apply {
                    addPath(line)
                    lineTo(points.last().x, plotBottom)
                    lineTo(points.first().x, plotBottom)
                    close()
                }
                drawPath(
                    path = area,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = 0.30f), Color.Transparent),
                        startY = points.minOf { it.y },
                        endY = plotBottom,
                    ),
                    alpha = shown,
                )

                // The line itself, drawn as far as the animation has reached.
                val measure = PathMeasure().apply { setPath(line, false) }
                val trimmed = Path()
                measure.getSegment(0f, measure.length * shown, trimmed, true)
                drawPath(
                    path = trimmed,
                    color = lineColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )

                // Small dots while they stay legible; the last point is the hero.
                if (points.size <= 24) {
                    val reached = (points.size * shown).toInt().coerceAtLeast(1)
                    points.take(reached).forEach { pt -> drawCircle(lineColor, radius = 2.5.dp.toPx(), center = pt) }
                }
                if (shown > 0.98f || selected != null) {
                    val pt = points[highlighted]
                    drawCircle(lineColor.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = pt)
                    drawCircle(lineColor, radius = 5.dp.toPx(), center = pt)
                }
            }

            // Scrub: a vertical rule and a callout with the value and date.
            selected?.let { i ->
                val x = geometry.xOf(i)
                drawLine(ruleColor, Offset(x, plotTop), Offset(x, plotBottom), strokeWidth = 1.dp.toPx())
                val valueLayout = measurer.measure(formatValue(values[i]), calloutValueStyle)
                val dateLayout = pointDates?.let { measurer.measure(formatDayYear(it[i]), axisStyle) }
                val padH = 10.dp.toPx()
                val padV = 6.dp.toPx()
                val boxWidth = maxOf(valueLayout.size.width, dateLayout?.size?.width ?: 0) + padH * 2
                val boxHeight = valueLayout.size.height + (dateLayout?.size?.height ?: 0) + padV * 2
                val boxLeft = (x - boxWidth / 2f).coerceIn(0f, (size.width - boxWidth).coerceAtLeast(0f))
                drawRoundRect(
                    color = calloutColor,
                    topLeft = Offset(boxLeft, 0f),
                    size = Size(boxWidth, boxHeight),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
                drawText(valueLayout, topLeft = Offset(boxLeft + padH, padV))
                if (dateLayout != null) {
                    drawText(dateLayout, topLeft = Offset(boxLeft + padH, padV + valueLayout.size.height))
                }
            }
        }
    }
}

/** Change since the first point: an arrow and the amount, green only when [positive]. */
@Composable
private fun ChangeChip(
    text: String,
    /** The amount without its sign, for the screen reader. */
    spokenAmount: String,
    /** 1 up, -1 down, 0 flat. */
    direction: Int,
    positive: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val ink = if (positive) FitTrackTheme.colors.success else scheme.onSurfaceVariant
    val fill = if (positive) FitTrackTheme.colors.success.copy(alpha = 0.16f) else scheme.surfaceContainerHigh
    val spoken = when {
        direction > 0 -> "Up $spokenAmount"
        direction < 0 -> "Down $spokenAmount"
        else -> "No change"
    }
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(fill)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (direction != 0) {
            Icon(
                imageVector = if (direction > 0) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.tabular(),
            fontWeight = FontWeight.Bold,
            color = ink,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Where each point sits across the plot, and which point an x position is nearest. */
private class PlotGeometry(
    width: Float,
    gutter: Float,
    insetStart: Float,
    insetEnd: Float,
    private val count: Int,
    private val bars: Boolean,
) {
    private val left = gutter + if (bars) 0f else insetStart
    private val right = width - if (bars) 0f else insetEnd
    /** Width of one bar's slot, or the gap between two line points. */
    val slot: Float = if (bars) (right - left) / count else (right - left) / (count - 1).coerceAtLeast(1)

    fun xOf(index: Int): Float = if (bars) left + (index + 0.5f) * slot else left + index * slot

    fun indexAt(x: Float): Int {
        val raw = if (bars) floor((x - left) / slot).toInt() else ((x - left) / slot).roundToInt()
        return raw.coerceIn(0, count - 1)
    }
}

/** A y axis of three or four round values that covers the data. */
internal class ChartAxis(val min: Double, val max: Double, val step: Double) {
    val ticks: List<Double> = buildList {
        var value = min
        while (value <= max + step * 1e-6) {
            add(value)
            value += step
        }
    }
}

/**
 * Round axis for values between [low] and [high]. A line is padded to its
 * data so small changes stay visible; bars ([fromZero]) start at zero.
 */
internal fun niceAxis(low: Double, high: Double, fromZero: Boolean): ChartAxis {
    var lo = if (fromZero) minOf(0.0, low) else low
    var hi = high
    if (hi - lo <= 0.0) {
        // A flat series: open a little room either side of it.
        val pad = if (hi == 0.0) 1.0 else kotlin.math.abs(hi) * 0.05
        if (!fromZero) lo -= pad
        hi += pad
    }
    val rough = (hi - lo) / 3.0
    val magnitude = 10.0.pow(floor(log10(rough)))
    val normalized = rough / magnitude
    var step = when {
        normalized <= 1.0 -> 1.0
        normalized <= 2.0 -> 2.0
        normalized <= 2.5 -> 2.5
        normalized <= 5.0 -> 5.0
        else -> 10.0
    } * magnitude
    while (true) {
        val min = floor(lo / step + 1e-9) * step
        val max = ceil(hi / step - 1e-9) * step
        val axis = ChartAxis(min, max, step)
        if (axis.ticks.size <= 4) return axis
        step *= 2
    }
}

/** Short axis label: no more decimals than the step needs, thousands as "k". */
internal fun axisLabel(value: Double, step: Double, axisMax: Double): String = when {
    axisMax >= 10_000 -> (if (step >= 1_000) "%.0fk" else "%.1fk").format(value / 1_000)
    step >= 1 -> "%.0f".format(value)
    step >= 0.1 -> "%.1f".format(value)
    else -> "%.2f".format(value)
}

/** "102.5", "100", "4,250": at most one decimal, and none from 1,000 up. */
internal fun chartNumber(value: Double): String =
    if (kotlin.math.abs(value) >= 1000) {
        "%,.0f".format(value)
    } else {
        "%.1f".format(value).removeSuffix(".0").removeSuffix(",0")
    }

private fun formatDay(millis: Long): String =
    SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(millis))

private fun formatDayYear(millis: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(millis))

/**
 * Tiny inline trend chart for use in exercise list rows. No labels, no
 * animation, no axis — just a single stroked path so the user can pick the
 * "one that's improving" at a glance. Renders nothing when [values] is
 * empty or has only one point.
 */
@Composable
fun Sparkline(
    values: List<Double>,
    modifier: Modifier = Modifier,
    lineColor: Color = MaterialTheme.colorScheme.primary,
) {
    if (values.size < 2) return
    val minValue = values.min()
    val maxValue = values.max()
    val range = if (maxValue - minValue == 0.0) 1.0 else maxValue - minValue

    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height
        val stepX = width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = index * stepX
            val y = height - ((value - minValue) / range * height).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.5f, cap = StrokeCap.Round)
        )
    }
}
