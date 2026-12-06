package com.fittrack.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.fittrack.app.ui.theme.Numeric
import com.fittrack.app.ui.theme.rememberFitHaptics

// ---------------------------------------------------------------------------
// FitTrack design system
//
// Every screen is built from these pieces so the app reads as one product:
//   ScreenHeader / DetailHeader  — large titles, no app-bar chrome
//   Tile                         — the card: container-low fill + hairline border
//   IconBadge                    — tinted rounded square behind an icon
//   StatTile / StatValue / StatRow — numerals-first stat blocks (Numeric styles)
//   PillChip / PillChipRow       — the one selectable chip, no outlines
//   TagChip                      — small static label (difficulty, counts)
//   PrimaryButton / TonalButton  — capsule CTAs, 56dp minimum
//   SmallTonalButton / SmallPrimaryButton — compact row actions
//   ListRow                      — icon badge + title/subtitle + trailing
//   fitTextFieldColors()         — filled, borderless inputs
//
// Button levels: Primary (accent fill, one per screen or sheet), Tonal
// (second action and repeated per-row actions), Text (stock TextButton, for
// tertiary and inline actions). Destructive actions are text or tonal in the
// error colour, never accent.
// ---------------------------------------------------------------------------

/** Standard horizontal gutter for screen content. */
val ScreenGutter = 20.dp

/** Vertical gap between cards in a list. */
val CardGap = 12.dp

/** Vertical gap between sections. */
val SectionGap = 24.dp

/**
 * The radii, shared with iOS: cards 20, controls (fields, thumbnails, inner
 * containers) 12, small badges 6. Buttons and chips are capsules.
 * `MaterialTheme.shapes.medium` is the card and `.small` the control.
 */
object FitRadius {
    val Card = 20.dp
    val Control = 12.dp
    val Badge = 6.dp
}

/**
 * Large-title header for tab screens. Replaces TopAppBar: no bar background,
 * title sits on the canvas. [eyebrow] is a small muted line above the title
 * (e.g. the date or a greeting); [actions] render on the trailing side.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = ScreenGutter, end = 8.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (eyebrow != null) {
                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // The title follows the text size setting until one of its words
            // no longer fits beside the actions; it never breaks mid-word.
            val titleStyle = MaterialTheme.typography.headlineLarge
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val fitted = rememberFittingDensity(
                    words = title.split(' '),
                    style = titleStyle,
                    maxWidthPx = constraints.maxWidth,
                )
                CompositionLocalProvider(LocalDensity provides fitted) {
                    Text(
                        text = title,
                        style = titleStyle,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/**
 * Compact header for pushed screens: back chevron, title, trailing actions.
 */
@Composable
fun DetailHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/**
 * The card. Flat container-low fill with a hairline border so tiles read on
 * both the near-black and the light canvas without elevation shadows.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tile(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** Non-null makes the tile one of a single-choice group for accessibility. */
    selected: Boolean? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    borderWidth: androidx.compose.ui.unit.Dp = 1.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    val click = when {
        onClick != null && onLongClick != null ->
            Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        onClick != null && selected != null ->
            Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
        onClick != null -> Modifier.clickable(onClick = onClick)
        else -> Modifier
    }
    // Like a Material card, a tinted tile carries its matching ink.
    val ink = MaterialTheme.colorScheme.contentColorFor(containerColor)
        .takeOrElse { LocalContentColor.current }
    CompositionLocalProvider(LocalContentColor provides ink) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(shape)
                .background(containerColor)
                .border(BorderStroke(borderWidth, borderColor), shape)
                .then(click)
                .padding(contentPadding),
            content = content,
        )
    }
}

/** Tinted rounded square behind an icon. [tint] defaults to primary. */
@Composable
fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    size: androidx.compose.ui.unit.Dp = 40.dp,
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size * 0.55f),
        )
    }
}

/**
 * Big numeral with a small caps label beneath. The numeral is [Numeric.stat]
 * unless [valueStyle] says otherwise ([Numeric.hero] for a screen's one key
 * number). For several stats side by side use [StatRow], which stacks them
 * when the text size setting makes them too wide.
 */
@Composable
fun StatValue(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    align: Alignment.Horizontal = Alignment.Start,
    valueStyle: TextStyle = Numeric.stat,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    /** Digits roll when the value changes. Off for a value that is itself being counted up. */
    rolling: Boolean = true,
) {
    Column(modifier = modifier, horizontalAlignment = align) {
        if (rolling) {
            RollingDigits(text = value, style = valueStyle, color = valueColor)
        } else {
            Text(
                text = value,
                style = valueStyle,
                color = valueColor,
                maxLines = 1,
                softWrap = false,
            )
        }
        // The small caps label stops growing at 1.5x so it never outgrows
        // the numeral above it.
        CompositionLocalProvider(LocalDensity provides statLabelDensity()) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
                textAlign = if (align == Alignment.CenterHorizontally) TextAlign.Center else TextAlign.Start,
            )
        }
    }
}

/** Density for a stat's small caps label: the text size setting capped at 1.5x. */
@Composable
private fun statLabelDensity(): Density {
    val current = LocalDensity.current
    return remember(current) {
        if (current.fontScale <= 1.5f) current else Density(current.density, 1.5f)
    }
}

/** One entry of a [StatRow]: the numeral and its small caps label. */
data class Stat(val value: String, val label: String)

/**
 * Stats side by side in [columns] equal columns. When the text size setting
 * makes a numeral (or the longest word of a label) wider than its column, each
 * stat takes its own width and the row wraps onto the next line, instead of
 * shrinking, clipping or colliding.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatRow(
    stats: List<Stat>,
    modifier: Modifier = Modifier,
    columns: Int = stats.size,
    valueStyle: TextStyle = Numeric.stat,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    align: Alignment.Horizontal = Alignment.CenterHorizontally,
    rolling: Boolean = true,
    /**
     * The values to size the row for, when [stats] are still counting up to
     * them: the row then never changes layout part-way through the count.
     */
    measureAs: List<Stat> = stats,
) {
    if (stats.isEmpty()) return
    val gap = 12.dp
    val labelStyle = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelDensity = statLabelDensity()
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columnWidth = (constraints.maxWidth - with(density) { gap.roundToPx() } * (columns - 1)) / columns
        // Widest thing that must stay on one line: a numeral, or one word of a label.
        val widest = remember(measureAs, valueStyle, labelStyle, density) {
            measureAs.maxOf { stat ->
                val value = measurer.measure(stat.value, valueStyle, maxLines = 1, softWrap = false, density = density).size.width
                val word = stat.label.uppercase().split(' ').maxOf {
                    measurer.measure(it, labelStyle, maxLines = 1, softWrap = false, density = labelDensity).size.width
                }
                maxOf(value, word)
            }
        }
        if (widest <= columnWidth) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                stats.forEach { stat ->
                    StatValue(
                        value = stat.value,
                        label = stat.label,
                        modifier = Modifier.weight(1f),
                        valueColor = valueColor,
                        align = align,
                        valueStyle = valueStyle,
                        labelColor = labelColor,
                        rolling = rolling,
                    )
                }
                // Pad a short row so its stats keep the grid's columns.
                repeat(columns - stats.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp, align),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                stats.forEach { stat ->
                    StatValue(
                        value = stat.value,
                        label = stat.label,
                        valueColor = valueColor,
                        align = align,
                        valueStyle = valueStyle,
                        labelColor = labelColor,
                        rolling = rolling,
                    )
                }
            }
        }
    }
}

/** A [Tile] holding a single [StatValue], for 2- or 3-up grids. */
@Composable
fun StatTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    Tile(modifier = modifier, contentPadding = PaddingValues(14.dp)) {
        if (icon != null) {
            IconBadge(icon = icon, tint = tint, size = 32.dp)
            Spacer(modifier = Modifier.height(10.dp))
        }
        StatValue(value = value, label = label)
    }
}

/**
 * The one selectable chip. Selected = primary fill with on-primary ink;
 * unselected = container-high fill with primary text, no outline.
 *
 * Reports its state to accessibility: a radio button by default (one of a
 * row), or a checkbox when [multiSelect] is set (any number of a group).
 */
@Composable
fun PillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    multiSelect: Boolean = false,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val haptics = rememberFitHaptics()
    val select = { haptics.selection(); onClick() }
    val selection = if (multiSelect) {
        Modifier.toggleable(value = selected, role = Role.Checkbox, onValueChange = { select() })
    } else {
        Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = select)
    }
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .then(selection)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
        )
    }
}

/**
 * Small static label ("Intermediate", "3x/week"). Not interactive: use
 * [PillChip] for selections and a button for actions.
 */
@Composable
fun TagChip(
    text: String,
    modifier: Modifier = Modifier,
    // A wash of the surrounding ink, so it reads on plain and tinted tiles.
    containerColor: Color = LocalContentColor.current.copy(alpha = 0.10f),
    contentColor: Color = LocalContentColor.current.copy(alpha = 0.80f),
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = contentColor,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/**
 * Small badge for a status word ("PRO", "NEW"): badge radius, bold caps
 * label, optional leading icon. Not interactive.
 */
@Composable
fun LabelBadge(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
    contentColor: Color = MaterialTheme.colorScheme.primary,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(FitRadius.Badge))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = contentColor)
    }
}

/** Horizontally scrolling row of [PillChip]s with the screen gutter. */
@Composable
fun PillChipRow(
    modifier: Modifier = Modifier,
    horizontalPadding: androidx.compose.ui.unit.Dp = ScreenGutter,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/**
 * Primary call to action: accent fill, capsule, full width, at least 56dp
 * tall and taller when the text needs it. One per screen or sheet.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/**
 * Secondary action on a container-high fill; same shape and size as
 * [PrimaryButton]. Pass [contentColor] = error for a destructive action.
 */
@Composable
fun TonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = contentColor,
        ),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/**
 * Compact tonal button that hugs its label. For repeated per-row actions
 * ("Add to Plan", "Start" on each plan day) and small secondary actions.
 * [containerColor] defaults one step above a [Tile] so it reads on a card.
 */
@Composable
fun SmallTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 40.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/**
 * Compact accent button that hugs its label, for the single primary action
 * of a card or banner where a full-width [PrimaryButton] would be too heavy.
 */
@Composable
fun SmallPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    SmallTonalButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        icon = icon,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
    )
}

/**
 * Settings-style row: icon badge, title, optional subtitle, trailing slot
 * (defaults to a chevron when [onClick] is set). Stack several inside a
 * [Tile] with [RowDivider] between them.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) IconBadge(icon = icon, tint = iconTint, size = 36.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Hairline divider for rows inside a [Tile]. */
@Composable
fun RowDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

/**
 * Filled, borderless text field colors. Use with `TextField` (not Outlined)
 * and `shape = MaterialTheme.shapes.small`.
 */
@Composable
fun fitTextFieldColors(): TextFieldColors = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    errorContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    cursorColor = MaterialTheme.colorScheme.primary,
)

/** Small uppercase overline for grouping rows ("PROFILE", "PREFERENCES"). */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        // Meant to sit inside an already gutter-padded list; only a small inset.
        modifier = modifier.padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

/**
 * The current density, with the text size setting stepped down only as far as
 * needed for every one of [words] to fit on one line of [maxWidthPx] in
 * [style] (and never above [maxScale]). For text with a hard width budget and
 * nowhere to wrap: tab labels, a one-word screen title beside its actions.
 * Never goes below the default size (scale 1.0).
 */
@Composable
fun rememberFittingDensity(
    words: List<String>,
    style: TextStyle,
    maxWidthPx: Int,
    maxScale: Float = Float.MAX_VALUE,
): Density {
    val current = LocalDensity.current
    val measurer = rememberTextMeasurer()
    return remember(words, style, maxWidthPx, maxScale, current) {
        var scale = minOf(current.fontScale, maxScale)
        var candidate = Density(current.density, scale)
        fun fits(d: Density) = words.all {
            measurer.measure(it, style, maxLines = 1, softWrap = false, density = d).size.width <= maxWidthPx
        }
        while (scale > 1f && !fits(candidate)) {
            scale = (scale - 0.05f).coerceAtLeast(1f)
            candidate = Density(current.density, scale)
        }
        if (scale == current.fontScale) current else candidate
    }
}

/**
 * Whether every one of [words] fits on one line of [maxWidthPx] in [style] at
 * the current text size setting. Lets a row of buttons stack instead of
 * breaking a label mid-word.
 */
@Composable
fun rememberWordsFit(words: List<String>, style: TextStyle, maxWidthPx: Int): Boolean {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    return remember(words, style, maxWidthPx, density) {
        words.all {
            measurer.measure(it, style, maxLines = 1, softWrap = false, density = density).size.width <= maxWidthPx
        }
    }
}

/** Provides [color] as the default content color for [content]. */
@Composable
fun WithContentColor(color: Color, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides color, content = content)
}
