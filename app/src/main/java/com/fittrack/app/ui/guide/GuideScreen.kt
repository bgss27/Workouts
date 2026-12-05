package com.fittrack.app.ui.guide

import com.fittrack.app.ui.components.FitRadius
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fittrack.app.ui.components.DetailHeader
import com.fittrack.app.ui.components.IconBadge
import com.fittrack.app.ui.components.Overline
import com.fittrack.app.ui.components.PrimaryButton
import com.fittrack.app.ui.components.RowDivider
import com.fittrack.app.ui.components.ScreenGutter
import com.fittrack.app.ui.components.Tile
import com.fittrack.app.ui.components.TonalButton

/**
 * Settings → Help → Feature guide. Everything the app can do, grouped by
 * what the user is trying to get done, with an "Open" button wherever a
 * feature has a screen of its own. Content comes from [FeatureCatalog].
 */
@Composable
fun GuideScreen(
    isPro: Boolean,
    onOpen: (GuideDestination) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DetailHeader(title = "Feature guide", onBack = onBack) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = ScreenGutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FeatureCatalog.sections.forEach { section ->
                item(key = section.title) {
                    Column {
                        Overline(text = section.title)
                        Tile(contentPadding = PaddingValues(0.dp)) {
                            section.entries.forEachIndexed { index, entry ->
                                GuideRow(entry = entry, isPro = isPro, onOpen = onOpen)
                                if (index < section.entries.lastIndex) RowDivider()
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun GuideRow(
    entry: GuideEntry,
    isPro: Boolean,
    onOpen: (GuideDestination) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconBadge(icon = entry.icon, size = 36.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall)
            if (entry.isNew || entry.pro) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (entry.isNew) {
                        GuideBadge(
                            text = "NEW",
                            container = MaterialTheme.colorScheme.primary,
                            content = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    if (entry.pro) {
                        GuideBadge(
                            text = "PRO",
                            container = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f),
                            content = MaterialTheme.colorScheme.tertiary,
                            locked = !isPro,
                        )
                    }
                }
            }
            Text(
                entry.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        entry.destination?.let { destination ->
            TextButton(
                onClick = { onOpen(destination) },
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics { contentDescription = "Open ${entry.title}" },
            ) {
                Text("Open", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun GuideBadge(
    text: String,
    container: Color,
    content: Color,
    locked: Boolean = false,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(FitRadius.Badge))
            .background(container)
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = when {
                    text == "PRO" && locked -> "Pro feature, locked"
                    text == "PRO" -> "Pro feature"
                    else -> "New"
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (locked) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = content, modifier = Modifier.size(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = content)
    }
}

/**
 * The "What's new" card: the current release's highlights from
 * [WhatsNew.highlights]. Shown once from Home after an update and on demand
 * from Settings. Every way of closing it goes through [onDismiss].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewSheet(
    onSeeAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenGutter)
                .navigationBarsPadding(),
        ) {
            Text("What's new", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "The latest additions to FitTrack",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                WhatsNew.highlights.forEach { entry ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        IconBadge(icon = entry.icon, size = 36.dp)
                        Column {
                            Text(entry.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                entry.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            PrimaryButton(text = "See all features", onClick = onSeeAll)
            Spacer(modifier = Modifier.height(8.dp))
            TonalButton(text = "Got it", onClick = onDismiss)
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
