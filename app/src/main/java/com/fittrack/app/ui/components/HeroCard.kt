package com.fittrack.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.fittrack.app.ui.theme.HeroGradientEnd
import com.fittrack.app.ui.theme.HeroGradientStart
import com.fittrack.app.ui.theme.Numeric
import com.fittrack.app.ui.theme.VoltInk
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider

/**
 * A gradient "hero" surface for headline stats. Two soft translucent circles
 * sit behind the content for a bit of depth without competing with text.
 * Content is drawn in ink; use [HeroStatRow] for the number/label pairs.
 */
@Composable
fun HeroCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(
                Brush.linearGradient(
                    colors = listOf(HeroGradientStart, HeroGradientEnd),
                )
            )
            // Soft translucent circles painted behind the content. Drawn, not
            // laid out, so they never affect the card's height.
            .drawBehind {
                drawCircle(
                    color = Color.White.copy(alpha = 0.22f),
                    radius = size.height * 0.9f,
                    center = Offset(size.width * 0.92f, -size.height * 0.1f),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.16f),
                    radius = size.height * 0.6f,
                    center = Offset(size.width * 0.05f, size.height * 1.05f),
                )
            }
            .padding(20.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides VoltInk) {
            content()
        }
    }
}

/**
 * Number + small caps label pairs in ink on the lime gradient, for use inside
 * [HeroCard]. Side by side in [columns] equal columns; stacked when the text
 * size setting makes a numeral too wide for its column (see [StatRow]).
 */
@Composable
fun HeroStatRow(
    stats: List<Stat>,
    modifier: Modifier = Modifier,
    columns: Int = stats.size,
    valueStyle: TextStyle = Numeric.stat,
    align: Alignment.Horizontal = Alignment.CenterHorizontally,
) {
    StatRow(
        stats = stats,
        modifier = modifier,
        columns = columns,
        valueStyle = valueStyle,
        valueColor = VoltInk,
        labelColor = HeroInkMuted,
        align = align,
    )
}

/**
 * Secondary ink on the lime hero. The theme's onSurfaceVariant is tuned for
 * the dark and light canvases and does not read on lime, so the hero keeps a
 * softened ink of its own.
 */
val HeroInkMuted: Color = VoltInk.copy(alpha = 0.75f)
