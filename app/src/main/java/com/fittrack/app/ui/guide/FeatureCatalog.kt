package com.fittrack.app.ui.guide

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.ui.graphics.vector.ImageVector
import com.fittrack.app.billing.FeatureGate

/** Where a Guide entry's "Open" button goes. Mapped to routes in the nav graph. */
enum class GuideDestination {
    START_WORKOUT, ROUTINES, HOME, EXERCISES, CALENDAR, LOG_PAST,
    PROGRESS, INSIGHTS, WEEKLY_VOLUME, BODY_METRICS, HISTORY,
}

/** One feature the app wants people to know about. */
data class GuideEntry(
    val id: String,
    val title: String,
    val summary: String,
    val icon: ImageVector,
    /** Part of the Pro plan. */
    val pro: Boolean = false,
    /** Added in the current [WhatsNew.RELEASE]. */
    val isNew: Boolean = false,
    val destination: GuideDestination? = null,
)

data class GuideSection(val title: String, val entries: List<GuideEntry>)

/** One row of "What's included in Pro" on the Upgrade screen. */
data class ProFeature(val gate: FeatureGate, val icon: ImageVector) {
    val title: String get() = gate.displayName
    val description: String get() = gate.description
}

/**
 * The single list of features behind three surfaces: the Feature guide, the
 * "What's new" card and the Pro list on the Upgrade screen. Titles and
 * summaries are shared word for word with iOS; change them in both places.
 */
object FeatureCatalog {

    val sections: List<GuideSection> = listOf(
        GuideSection(
            "During a workout",
            listOf(
                GuideEntry(
                    "log_sets", "Tick sets as you go",
                    "Enter the weight and reps, then tap the check on the right. Only ticked sets are saved.",
                    Icons.Default.CheckCircle, isNew = true, destination = GuideDestination.START_WORKOUT,
                ),
                GuideEntry(
                    "rest_bar", "Rest timer in thumb reach",
                    "After each set a rest bar appears with −15, +15 and Skip. It alerts you even when the phone is locked.",
                    Icons.Default.Timer, isNew = true, destination = GuideDestination.START_WORKOUT,
                ),
                GuideEntry(
                    "prev_target", "Last time and next target",
                    "\"Prev\" shows last session's set; tap it to fill the row. \"Target\" suggests the next weight and reps, and Apply fills the sets.",
                    Icons.Default.TrendingUp, isNew = true, destination = GuideDestination.START_WORKOUT,
                ),
                GuideEntry(
                    "how_to", "How-to in a few points",
                    "Tap \"How to\" on an exercise for short form cues and pictures.",
                    Icons.AutoMirrored.Filled.ListAlt, isNew = true, destination = GuideDestination.START_WORKOUT,
                ),
                GuideEntry(
                    "set_types", "Warm-up, drop and failure sets",
                    "Tap the set number to change the set type or delete the set.",
                    Icons.Default.Bolt, destination = GuideDestination.START_WORKOUT,
                ),
                GuideEntry(
                    "exercise_menu", "Swap, superset, remove",
                    "The ⋯ menu on an exercise swaps it, links it as a superset or removes it. Removals can be undone.",
                    Icons.Default.MoreHoriz, isNew = true,
                ),
                GuideEntry(
                    "notes_rest", "Notes and rest per exercise",
                    "Add a setup note that comes back every session, and choose a rest length for each exercise.",
                    Icons.AutoMirrored.Filled.Notes,
                ),
                GuideEntry(
                    "plate_calc", "Plate calculator",
                    "The calculator button at the top of a workout works out the plates per side.",
                    Icons.Default.Calculate,
                ),
                GuideEntry(
                    "timed", "Timed and distance exercises",
                    "Planks, carries and cardio log time or distance instead of reps. Change how any exercise is tracked from the Exercises tab.",
                    Icons.AutoMirrored.Filled.DirectionsRun, isNew = true, destination = GuideDestination.EXERCISES,
                ),
                GuideEntry(
                    "keep_awake", "Screen stays on",
                    "The screen stays awake during a workout. You can turn this off in Settings under Workout.",
                    Icons.Default.LightMode, isNew = true,
                ),
            ),
        ),
        GuideSection(
            "Planning",
            listOf(
                GuideEntry(
                    "programs", "Programs and My Plan",
                    "Pick a 3-day or 5-day program, or add single routines to your plan.",
                    Icons.Default.EventNote, destination = GuideDestination.ROUTINES,
                ),
                GuideEntry(
                    "own_routines", "Your own routines",
                    "Build a routine from scratch, or save a finished workout as one. Open Routines and tap New routine.",
                    Icons.Default.PlaylistAdd, isNew = true, destination = GuideDestination.ROUTINES,
                ),
                GuideEntry(
                    "folders", "Routine folders",
                    "Long-press a routine to move it into a folder.",
                    Icons.Default.Folder, destination = GuideDestination.ROUTINES,
                ),
                GuideEntry(
                    "home_workout", "Home workout",
                    "Build a quick session from the equipment you have, from the Home tab.",
                    Icons.Default.Home, destination = GuideDestination.HOME,
                ),
                GuideEntry(
                    "custom_ex", "Your own exercises",
                    "Add exercises the library doesn't have. The free plan includes 7.",
                    Icons.Default.AddCircle, destination = GuideDestination.EXERCISES,
                ),
                GuideEntry(
                    "log_past", "Log a past workout",
                    "Record a session you did without the app.",
                    Icons.Default.EditCalendar, destination = GuideDestination.LOG_PAST,
                ),
            ),
        ),
        GuideSection(
            "Tracking progress",
            listOf(
                GuideEntry(
                    "progress", "Progress charts",
                    "Estimated one-rep max and volume over time for every exercise you've logged.",
                    Icons.AutoMirrored.Filled.ShowChart, destination = GuideDestination.PROGRESS,
                ),
                GuideEntry(
                    "insights", "Insights",
                    "Scores, plateau detection and recommendations for each muscle group.",
                    Icons.Default.Psychology, pro = true, destination = GuideDestination.INSIGHTS,
                ),
                GuideEntry(
                    "volume", "Weekly volume and deloads",
                    "Hard sets per muscle against a target range, and a prompt when a lighter week is due.",
                    Icons.Default.BarChart, isNew = true, destination = GuideDestination.WEEKLY_VOLUME,
                ),
                GuideEntry(
                    "calendar", "Calendar and streak",
                    "See which days you trained and keep a weekly streak going.",
                    Icons.Default.CalendarMonth, destination = GuideDestination.CALENDAR,
                ),
                GuideEntry(
                    "body", "Body metrics and photos",
                    "Track weight, measurements and progress photos. Photos never leave your phone.",
                    Icons.Default.MonitorWeight, pro = true, isNew = true, destination = GuideDestination.BODY_METRICS,
                ),
                GuideEntry(
                    "history", "Workout history",
                    "Every finished workout. The free plan shows the last 30 days.",
                    Icons.Default.History, destination = GuideDestination.HISTORY,
                ),
            ),
        ),
        GuideSection(
            "Your data and devices",
            listOf(
                GuideEntry(
                    "backup", "Back up and restore",
                    "Save everything to one file you keep, and bring it back after a new phone or a reinstall: Settings, Data.",
                    Icons.Default.Save, isNew = true,
                ),
                GuideEntry(
                    "import", "Import from Strong or Hevy",
                    "Bring your history in from a CSV export: Settings, Data, Import workouts.",
                    Icons.Default.FileUpload, isNew = true,
                ),
                GuideEntry(
                    "export", "Export to CSV",
                    "Save your whole history as a spreadsheet file.",
                    Icons.Default.FileDownload, pro = true,
                ),
                GuideEntry(
                    "health", "Health sync",
                    "Write finished workouts to Health Connect.",
                    Icons.Default.Sync, pro = true,
                ),
                GuideEntry(
                    "widget", "Home-screen widget",
                    "Your streak, this week's count and a Start button. Long-press the home screen, open Widgets, and find FitTrack.",
                    Icons.Default.Widgets, isNew = true,
                ),
                GuideEntry(
                    "shortcuts", "Shortcuts",
                    "Long-press the FitTrack icon for Start workout and Log past workout.",
                    Icons.Default.Bolt, isNew = true,
                ),
                GuideEntry(
                    "watch", "Watch companion",
                    "Tick sets and see the rest countdown on your Wear OS watch.",
                    Icons.Default.Watch, isNew = true,
                ),
                GuideEntry(
                    "privacy", "Private by design",
                    "Everything stays on this device. No account, no cloud.",
                    Icons.Default.Lock,
                ),
            ),
        ),
    )

    private val byId: Map<String, GuideEntry> = sections.flatMap { it.entries }.associateBy { it.id }

    fun entry(id: String): GuideEntry? = byId[id]

    /**
     * "What's included in Pro", in display order. Every row is a real gate:
     * the wording lives on [FeatureGate], which the lock screens also use.
     */
    val proFeatures: List<ProFeature> = listOf(
        ProFeature(FeatureGate.INSIGHTS, Icons.Default.Psychology),
        ProFeature(FeatureGate.FULL_HISTORY, Icons.AutoMirrored.Filled.ShowChart),
        ProFeature(FeatureGate.BODY_METRICS, Icons.Default.MonitorWeight),
        ProFeature(FeatureGate.CUSTOM_EXERCISES, Icons.Default.AddCircle),
        ProFeature(FeatureGate.EXPORT, Icons.Default.FileDownload),
        ProFeature(FeatureGate.INTEGRATIONS, Icons.Default.Sync),
    )

    /** Subtitle under "Unlock FitTrack Pro" on the Upgrade screen. */
    const val UPGRADE_HEADLINE = "Insights for every muscle group, full history, body tracking and more"

    /** Subtitle of the Home upgrade banner and the Settings subscription row. */
    const val UPGRADE_TEASER = "Insights, full history, body tracking and more"
}

/** The "What's new" card: which catalog entries to highlight for which release. */
object WhatsNew {
    /** Bump when [highlightIds] changes; the card then shows once more. */
    const val RELEASE = 2

    private val highlightIds = listOf(
        "own_routines", "backup",
        "log_sets", "rest_bar", "how_to", "prev_target", "timed", "volume", "import", "widget",
    )

    val highlights: List<GuideEntry> get() = highlightIds.mapNotNull { FeatureCatalog.entry(it) }

    /** Home has already decided, this launch, whether to show the card. */
    @Volatile
    var checkedThisLaunch = false
}
