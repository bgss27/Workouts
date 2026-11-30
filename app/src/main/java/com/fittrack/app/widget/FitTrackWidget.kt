package com.fittrack.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.fittrack.app.shortcuts.DeepLink
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Home-screen widget. Small (2×1): streak and this week's count. Medium
 * (4×2): the same plus the next planned workout and a Start / Resume button.
 * Reads the database directly each time it is updated; FitTrackApp asks for
 * an update whenever the plan or workout history changes.
 */
class FitTrackWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // A Glance session stays alive for a while and only recomposes on
        // update, so the content observes [latest] instead of capturing one
        // snapshot here.
        loadLatest(context)
        provideContent {
            val snapshot by latest.collectAsState()
            Content(context, snapshot)
        }
    }

    @Composable
    private fun Content(context: Context, s: WidgetSnapshot) {
        val wide = LocalSize.current.width >= MEDIUM.width
        val openApp = actionStartActivity(DeepLink.intent(context, DeepLink.Resume))
        Box(
            modifier = GlanceModifier.fillMaxSize()
                .background(Palette.surface)
                .cornerRadius(20.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .clickable(openApp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (wide) {
                Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    StreakBlock(s, GlanceModifier.defaultWeight())
                    Spacer(GlanceModifier.width(12.dp))
                    NextBlock(context, s, GlanceModifier.defaultWeight().fillMaxHeight())
                }
            } else {
                StreakBlock(s, GlanceModifier.fillMaxWidth())
            }
        }
    }

    @Composable
    private fun StreakBlock(s: WidgetSnapshot, modifier: GlanceModifier) {
        Column(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${s.streakWeeks}",
                    style = TextStyle(color = Palette.primary, fontSize = 30.sp, fontWeight = FontWeight.Bold),
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = "week streak",
                    style = TextStyle(color = Palette.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    modifier = GlanceModifier.padding(bottom = 5.dp),
                )
            }
            Text(
                text = "${s.workoutsThisWeek} this week",
                style = TextStyle(color = Palette.muted, fontSize = 12.sp),
            )
        }
    }

    @Composable
    private fun NextBlock(context: Context, s: WidgetSnapshot, modifier: GlanceModifier) {
        val link: DeepLink = when {
            s.workoutInProgress -> DeepLink.Resume
            s.nextRoutineId != null -> DeepLink.Start(routineId = s.nextRoutineId)
            else -> DeepLink.Start()
        }
        Column(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (s.workoutInProgress) "In progress" else "Next up",
                style = TextStyle(color = Palette.muted, fontSize = 11.sp, fontWeight = FontWeight.Medium),
            )
            Text(
                text = when {
                    s.workoutInProgress -> "Your workout"
                    else -> s.nextRoutineName ?: "Quick workout"
                },
                style = TextStyle(color = Palette.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                maxLines = 2,
            )
            Spacer(GlanceModifier.height(8.dp))
            Box(
                modifier = GlanceModifier
                    .background(Palette.primary)
                    .cornerRadius(16.dp)
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .clickable(actionStartActivity(DeepLink.intent(context, link))),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (s.workoutInProgress) "Resume" else "Start",
                    style = TextStyle(color = Palette.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                )
            }
        }
    }

    /** The app's own palette (dark-first), independent of the launcher theme. */
    private object Palette {
        val surface = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF15161C))
        val onSurface = ColorProvider(day = Color(0xFF15161C), night = Color(0xFFF2F3F7))
        val muted = ColorProvider(day = Color(0xFF5B5F6E), night = Color(0xFFA2A6B5))
        val primary = ColorProvider(day = Color(0xFF1F7A1F), night = Color(0xFFC6FF4A))
        val onPrimary = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF0B1A00))
    }

    companion object {
        private val SMALL = DpSize(110.dp, 48.dp)
        private val MEDIUM = DpSize(250.dp, 110.dp)

        private val latest = MutableStateFlow(WidgetSnapshot.EMPTY)

        private suspend fun loadLatest(context: Context) {
            runCatching { WidgetSnapshot.load(context) }.onSuccess { latest.value = it }
        }

        /** Reload the data and re-render every placed widget; safe to call when none is placed. */
        suspend fun refresh(context: Context) {
            loadLatest(context)
            runCatching { FitTrackWidget().updateAll(context) }
        }
    }
}

class FitTrackWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FitTrackWidget()
}
