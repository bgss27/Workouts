package com.fittrack.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fittrack.app.billing.ProManager
import com.fittrack.app.data.AppRefresh
import com.fittrack.app.data.WorkoutDraftStore
import com.fittrack.app.data.backup.BackupException
import com.fittrack.app.data.backup.BackupManager
import com.fittrack.app.data.backup.RestorePreview
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.fittrack.app.data.ThemePrefs
import com.fittrack.app.data.importer.CsvImportException
import com.fittrack.app.data.importer.ImportPlan
import com.fittrack.app.data.importer.ImportWeightUnit
import com.fittrack.app.data.WorkoutPrefs
import com.fittrack.app.notifications.RestTimerNotifier
import com.fittrack.app.data.health.HealthConnectAvailability
import com.fittrack.app.di.AppModule
import com.fittrack.app.ui.components.ListRow
import com.fittrack.app.ui.components.Overline
import com.fittrack.app.ui.guide.FeatureCatalog
import com.fittrack.app.ui.guide.WhatsNewSheet
import com.fittrack.app.ui.components.PillChip
import com.fittrack.app.ui.components.SmallTonalButton
import com.fittrack.app.ui.components.RowDivider
import com.fittrack.app.ui.components.ScreenGutter
import com.fittrack.app.ui.components.ScreenHeader
import com.fittrack.app.ui.components.Tile
import com.fittrack.app.ui.components.fitTextFieldColors
import com.fittrack.app.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import com.fittrack.app.ui.theme.FitTrackTheme

@Composable
fun SettingsScreen(
    appModule: AppModule,
    proManager: ProManager,
    onNavigateToUpgrade: () -> Unit,
    onNavigateToBodyMetrics: () -> Unit,
    onNavigateToGuide: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var showWhatsNew by remember { mutableStateOf(false) }
    val viewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(context, proManager)
    )

    val profile by viewModel.profile.collectAsState()
    val isPro by proManager.isPro.collectAsState()
    val themeMode by ThemePrefs.mode.collectAsState()
    LaunchedEffect(Unit) { WorkoutPrefs.load(context) }
    val defaultRest by WorkoutPrefs.defaultRestSeconds.collectAsState()
    val restAlerts by WorkoutPrefs.restAlertsEnabled.collectAsState()
    val progressionTargets by WorkoutPrefs.progressionTargets.collectAsState()
    val keepScreenAwake by WorkoutPrefs.keepScreenAwake.collectAsState()

    val healthConnect = appModule.healthConnectService
    val hcEnabled by healthConnect.enabled.collectAsState()
    val hcGranted by healthConnect.permissionsGranted.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { healthConnect.refreshPermissions() }

    val healthConnectLauncher = rememberLauncherForActivityResult(
        contract = healthConnect.permissionRequestContract()
    ) { granted ->
        scope.launch {
            healthConnect.refreshPermissions()
            if (granted.containsAll(healthConnect.permissions)) {
                healthConnect.setEnabled(true)
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }

    val csvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val csv = appModule.csvExporter.export()
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(csv.toByteArray(Charsets.UTF_8))
                }
            }.isSuccess
            snackbarHostState.showSnackbar(
                if (ok) "Workouts exported." else "Export failed.",
                duration = SnackbarDuration.Short,
            )
        }
    }

    // CSV import: pick a file, parse it off the main thread, preview, then commit.
    var importPlan by remember { mutableStateOf<ImportPlan?>(null) }
    var importBusy by remember { mutableStateOf(false) }
    val csvImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    } ?: throw CsvImportException("Couldn't read that file")
                    appModule.csvImporter.plan(appModule.csvImporter.parse(text))
                }
            }
            result.onSuccess { importPlan = it }.onFailure { error ->
                snackbarHostState.showSnackbar(
                    (error as? CsvImportException)?.message ?: "Couldn't read that file as a workout export.",
                    duration = SnackbarDuration.Long,
                )
            }
        }
    }
    // Backup and restore to a file. Both wait while a workout is open: its
    // unsaved sets live outside the database.
    var workoutInProgress by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        workoutInProgress = withContext(Dispatchers.IO) {
            val draft = WorkoutDraftStore(context).load()
            val active = appModule.workoutRepository.getActiveWorkout()
            draft != null && active != null && active.id == draft.workoutId
        }
    }
    var backupBusy by remember { mutableStateOf(false) }
    val backupSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            backupBusy = true
            val ok = runCatching { appModule.backupManager.writeBackup(uri) }.isSuccess
            backupBusy = false
            snackbarHostState.showSnackbar(
                if (ok) "Backup saved" else "Backup failed. Nothing was saved.",
                duration = SnackbarDuration.Short,
            )
        }
    }
    var restorePreview by remember { mutableStateOf<RestorePreview?>(null) }
    var restoreBusy by remember { mutableStateOf(false) }
    var restoreRefusal by remember { mutableStateOf<String?>(null) }
    val restorePickLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { appModule.backupManager.inspect(uri) }
                .onSuccess { restorePreview = it }
                .onFailure { restoreRefusal = (it as? BackupException)?.message ?: "The file could not be read." }
        }
    }
    restorePreview?.let { preview ->
        RestoreConfirmDialog(
            preview = preview,
            busy = restoreBusy,
            onDismiss = { if (!restoreBusy) restorePreview = null },
            onRestore = {
                restoreBusy = true
                scope.launch {
                    val staged = runCatching { appModule.backupManager.stage(preview) }.isSuccess
                    val activity = context.findActivity()
                    if (staged && activity != null) {
                        // The swap happens at the next start, before the database opens.
                        appModule.backupManager.restart(activity)
                    } else {
                        restoreBusy = false
                        restorePreview = null
                        restoreRefusal = "Your data was left as it was."
                    }
                }
            },
        )
    }
    restoreRefusal?.let { message ->
        MessageDialog(
            title = if (message == "Your data was left as it was.") "Restore failed" else "Can't restore this file",
            message = message,
            onDismiss = { restoreRefusal = null },
        )
    }

    importPlan?.let { plan ->
        ImportPreviewDialog(
            plan = plan,
            defaultUnit = if (profile.weightUnit == "lbs") ImportWeightUnit.LBS else ImportWeightUnit.KG,
            busy = importBusy,
            onDismiss = { if (!importBusy) importPlan = null },
            onImport = { unit ->
                importBusy = true
                scope.launch {
                    val written = withContext(Dispatchers.IO) {
                        runCatching { appModule.csvImporter.commit(plan, unit) }
                    }
                    importBusy = false
                    importPlan = null
                    written.onSuccess { AppRefresh.afterDataChange(context) }
                    snackbarHostState.showSnackbar(
                        written.fold(
                            onSuccess = { "Imported $it ${if (it == 1) "workout" else "workouts"}." },
                            onFailure = { "Import failed. Nothing was changed." },
                        ),
                        duration = SnackbarDuration.Long,
                    )
                }
            },
        )
    }

    if (showWhatsNew) {
        WhatsNewSheet(
            onSeeAll = {
                showWhatsNew = false
                onNavigateToGuide()
            },
            onDismiss = { showWhatsNew = false },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ScreenHeader(title = "Settings") },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = ScreenGutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Profile hero
            item {
                ProfileHero(
                    name = profile.name,
                    age = profile.age,
                    isPro = isPro,
                    onUpgrade = onNavigateToUpgrade,
                )
            }

            // Help: what the app can do, and what changed lately.
            item {
                SettingsGroup(label = "Help") {
                    ListRow(
                        title = "Feature guide",
                        subtitle = "Everything FitTrack can do, and where to find it",
                        icon = Icons.Default.MenuBook,
                        onClick = onNavigateToGuide,
                    )
                    RowDivider()
                    ListRow(
                        title = "What's new",
                        subtitle = "The latest additions",
                        icon = Icons.Default.NewReleases,
                        onClick = { showWhatsNew = true },
                    )
                }
            }

            // Profile
            item {
                SettingsGroup(label = "Profile") {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextField(
                            value = profile.name,
                            onValueChange = { viewModel.updateProfile(profile.copy(name = it)) },
                            placeholder = { Text("Name") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            colors = fitTextFieldColors(),
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextField(
                                value = profile.weightKg,
                                onValueChange = { viewModel.updateProfile(profile.copy(weightKg = it.filter { c -> c.isDigit() || c == '.' })) },
                                placeholder = { Text("Weight (${profile.weightUnit})", maxLines = 1) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                colors = fitTextFieldColors(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                            )
                            TextField(
                                value = profile.heightCm,
                                onValueChange = { viewModel.updateProfile(profile.copy(heightCm = it.filter { c -> c.isDigit() })) },
                                placeholder = { Text("Height (cm)", maxLines = 1) },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                colors = fitTextFieldColors(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                            )
                        }
                    }
                    RowDivider()
                    BirthDateRow(
                        birthDate = profile.birthDate,
                        age = profile.age,
                        onSelect = { viewModel.updateProfile(profile.copy(birthDate = it)) },
                    )
                    RowDivider()
                    DropdownRow(
                        title = "Gender",
                        value = profile.gender,
                        icon = Icons.Default.Wc,
                        options = listOf("Male", "Female", "Not specified"),
                        onSelect = { viewModel.updateProfile(profile.copy(gender = it)) },
                    )
                    RowDivider()
                    // Body metrics (Pro) — the weight field above is a one-off
                    // profile value; this is the dated history with trends.
                    ListRow(
                        title = "Body Metrics",
                        subtitle = "Weight, body fat, and measurements over time",
                        icon = Icons.Default.MonitorWeight,
                        onClick = onNavigateToBodyMetrics,
                        trailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (!isPro) {
                                    Icon(
                                        Icons.Default.Lock,
                                        contentDescription = "Pro feature",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                                SmallChevron()
                            }
                        },
                    )
                }
            }

            // Fitness preferences
            item {
                SettingsGroup(label = "Fitness preferences") {
                    DropdownRow(
                        title = "Fitness goal",
                        value = profile.fitnessGoal,
                        icon = Icons.Default.FitnessCenter,
                        options = listOf("Build Muscle", "Lose Weight", "Gain Strength", "Improve Endurance", "General Fitness"),
                        onSelect = { viewModel.updateProfile(profile.copy(fitnessGoal = it)) },
                    )
                    RowDivider()
                    DropdownRow(
                        title = "Experience level",
                        value = profile.experienceLevel,
                        icon = Icons.Default.TrendingUp,
                        options = listOf("Beginner", "Intermediate", "Advanced"),
                        onSelect = { viewModel.updateProfile(profile.copy(experienceLevel = it)) },
                    )
                }
            }

            // Units
            item {
                SettingsGroup(label = "Units") {
                    ListRow(
                        title = "Weight unit",
                        subtitle = "Used for logging sets",
                        icon = Icons.Default.Scale,
                        trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("kg", "lbs").forEach { u ->
                                    PillChip(
                                        label = u,
                                        selected = profile.weightUnit == u,
                                        onClick = { viewModel.updateProfile(profile.copy(weightUnit = u)) },
                                    )
                                }
                            }
                        },
                    )
                }
            }

            // Workout
            item {
                SettingsGroup(label = "Workout") {
                    DropdownRow(
                        title = "Default rest",
                        value = WorkoutPrefs.formatRest(defaultRest) + " between sets",
                        icon = Icons.Default.Timer,
                        options = WorkoutPrefs.REST_CHOICES.map { WorkoutPrefs.formatRest(it) },
                        onSelect = { label ->
                            WorkoutPrefs.REST_CHOICES.firstOrNull { WorkoutPrefs.formatRest(it) == label }
                                ?.let { WorkoutPrefs.setDefaultRest(context, it) }
                        },
                    )
                    RowDivider()
                    ListRow(
                        title = "Rest timer alerts",
                        subtitle = "Notify when rest ends, even if the screen is locked",
                        icon = Icons.Default.NotificationsActive,
                        iconTint = FitTrackTheme.colors.info,
                        trailing = {
                            Switch(
                                checked = restAlerts,
                                onCheckedChange = { WorkoutPrefs.setRestAlerts(context, it) },
                            )
                        },
                    )
                    RowDivider()
                    ListRow(
                        title = "Progression targets",
                        subtitle = "Suggest today's weight and reps from your last sessions",
                        icon = Icons.Default.Flag,
                        iconTint = MaterialTheme.colorScheme.tertiary,
                        trailing = {
                            Switch(
                                checked = progressionTargets,
                                onCheckedChange = { WorkoutPrefs.setProgressionTargets(context, it) },
                            )
                        },
                    )
                    RowDivider()
                    ListRow(
                        title = "Keep screen awake during workouts",
                        subtitle = "No unlocking between sets",
                        icon = Icons.Default.LightMode,
                        iconTint = MaterialTheme.colorScheme.primary,
                        trailing = {
                            Switch(
                                checked = keepScreenAwake,
                                onCheckedChange = { WorkoutPrefs.setKeepScreenAwake(context, it) },
                            )
                        },
                    )
                    // Android 12+ gates exact alarms behind a system toggle.
                    // Without it the alert can arrive late if the app is
                    // killed mid-rest; offer the system screen here.
                    val exactIntent = remember { RestTimerNotifier.exactAlarmSettingsIntent(context) }
                    if (restAlerts && exactIntent != null && !RestTimerNotifier.canScheduleExact(context)) {
                        RowDivider()
                        ListRow(
                            title = "Allow precise alerts",
                            subtitle = "Lets Android deliver the alert on the second if FitTrack is closed",
                            icon = Icons.Default.Alarm,
                            iconTint = MaterialTheme.colorScheme.tertiary,
                            onClick = { runCatching { context.startActivity(exactIntent) } },
                        )
                    }
                }
            }

            // Appearance
            item {
                SettingsGroup(label = "Appearance") {
                    ListRow(
                        title = "Theme",
                        subtitle = when (themeMode) {
                            ThemeMode.SYSTEM -> "Follows your device setting"
                            ThemeMode.DARK -> "Always dark"
                            ThemeMode.LIGHT -> "Always light"
                        },
                        icon = Icons.Default.Palette,
                        iconTint = FitTrackTheme.colors.info,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            ThemeMode.SYSTEM to "System",
                            ThemeMode.DARK to "Dark",
                            ThemeMode.LIGHT to "Light",
                        ).forEach { (mode, label) ->
                            PillChip(
                                label = label,
                                selected = themeMode == mode,
                                onClick = { ThemePrefs.set(context, mode) },
                            )
                        }
                    }
                }
            }

            // Subscription
            item {
                SettingsGroup(label = "Subscription") {
                    ListRow(
                        title = if (isPro) "Pro Member" else "Upgrade to Pro",
                        subtitle = if (isPro) "All features unlocked"
                        else FeatureCatalog.UPGRADE_TEASER,
                        icon = Icons.Default.Star,
                        iconTint = if (isPro) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.tertiary,
                        onClick = onNavigateToUpgrade,
                        trailing = { SmallChevron() },
                    )
                }
            }

            // Integrations
            if (healthConnect.availability != HealthConnectAvailability.UNSUPPORTED) {
                item {
                    SettingsGroup(label = "Integrations") {
                        HealthConnectRow(
                            isPro = isPro,
                            availability = healthConnect.availability,
                            granted = hcGranted,
                            enabled = hcEnabled,
                            onUpgrade = onNavigateToUpgrade,
                            onConnect = { healthConnectLauncher.launch(healthConnect.permissions) },
                            onToggle = { healthConnect.setEnabled(it) },
                            onInstall = {
                                val uri = Uri.parse("market://details?id=com.google.android.apps.healthdata")
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                            },
                        )
                    }
                }
            }

            // Data
            item {
                SettingsGroup(label = "Data") {
                    ListRow(
                        title = "Back up to a file",
                        subtitle = if (workoutInProgress) "Finish or discard your workout first"
                        else "Everything in the app, saved as one file you keep. Progress photos are not included.",
                        icon = Icons.Default.Save,
                        trailing = {
                            SmallTonalButton(
                                text = "Back up",
                                enabled = !workoutInProgress && !backupBusy,
                                onClick = { backupSaveLauncher.launch(BackupManager.suggestedFileName()) },
                            )
                        },
                    )
                    RowDivider()
                    ListRow(
                        title = "Restore from a file",
                        subtitle = if (workoutInProgress) "Finish or discard your workout first"
                        else "Replaces what is in the app with a backup.",
                        icon = Icons.Default.Restore,
                        trailing = {
                            SmallTonalButton(
                                text = "Restore",
                                enabled = !workoutInProgress && !backupBusy,
                                // Any type: a saved backup may come back as a generic file.
                                onClick = { restorePickLauncher.launch(arrayOf("*/*")) },
                            )
                        },
                    )
                    RowDivider()
                    CsvExportRow(
                        isPro = isPro,
                        onUpgrade = onNavigateToUpgrade,
                        onExport = {
                            val name = "fittrack-workouts-${System.currentTimeMillis()}.csv"
                            csvExportLauncher.launch(name)
                        },
                    )
                    RowDivider()
                    ListRow(
                        title = "Import workouts from CSV",
                        subtitle = "Bring your history from Strong, Hevy or a FitTrack export",
                        icon = Icons.Default.Upload,
                        trailing = {
                            PillChip(
                                label = "Import",
                                selected = true,
                                onClick = {
                                    // Exports arrive as text/csv, text/plain or a generic binary type.
                                    csvImportLauncher.launch(
                                        arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")
                                    )
                                },
                            )
                        },
                    )
                }
            }

            // About
            item {
                SettingsGroup(label = "About") {
                    ListRow(
                        title = "Version",
                        icon = Icons.Default.Info,
                        iconTint = FitTrackTheme.colors.info,
                        trailing = { TrailingValue("1.0") },
                    )
                    RowDivider()
                    ListRow(
                        title = "Data storage",
                        icon = Icons.Default.Storage,
                        iconTint = FitTrackTheme.colors.info,
                        trailing = { TrailingValue("On-device only") },
                    )
                    RowDivider()
                    Text(
                        text = "Exercise images from free-exercise-db (github.com/yuhonas/free-exercise-db). Open source.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
    }
}

/** Overline label above a zero-padding [Tile] that stacks [ListRow]s. */
@Composable
private fun SettingsGroup(
    label: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Overline(text = label)
        Tile(contentPadding = PaddingValues(0.dp), content = content)
    }
}

@Composable
private fun ProfileHero(
    name: String,
    age: Int?,
    isPro: Boolean,
    onUpgrade: () -> Unit,
) {
    Tile {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                val initial = name.trim().firstOrNull()?.uppercaseChar()
                if (initial != null) {
                    Text(
                        text = initial.toString(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = name.ifEmpty { "Set up your profile" },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (age != null) {
                    Text(
                        text = "$age years old",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isPro) {
                    Text(
                        text = "Pro Member",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Free plan",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SmallTonalButton(text = "Upgrade", onClick = onUpgrade)
                    }
                }
            }
        }
    }
}

/**
 * A [ListRow] showing the current [value] as its subtitle; tapping opens a
 * [DropdownMenu] of [options].
 */
@Composable
private fun DropdownRow(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    options: List<String>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxWidth()) {
        ListRow(
            title = title,
            subtitle = value,
            icon = icon,
            onClick = { expanded = true },
            trailing = { SmallChevron() },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

/**
 * Birthdate row: shows the date and the age derived from it; tapping opens a
 * date picker capped at today. Before a birthdate is set it shows any age the
 * user typed into the old free-text field, marked as such.
 */
@Composable
private fun BirthDateRow(
    birthDate: LocalDate?,
    age: Int?,
    onSelect: (LocalDate) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    val subtitle = when {
        birthDate != null -> birthDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        age != null -> "Age $age entered manually · tap to set your birthdate"
        else -> "Set it to see your age"
    }
    ListRow(
        title = "Birthdate",
        subtitle = subtitle,
        icon = Icons.Default.Cake,
        onClick = { showPicker = true },
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (birthDate != null && age != null) TrailingValue("$age yrs")
                SmallChevron()
            }
        },
    )
    if (showPicker) {
        BirthDatePicker(
            initial = birthDate ?: LocalDate.now().minusYears(30),
            onDismiss = { showPicker = false },
            onConfirm = {
                onSelect(it)
                showPicker = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BirthDatePicker(
    initial: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
) {
    // Material's DatePicker works in UTC-midnight millis; convert via UTC on
    // both ends so negative-offset zones don't land a day early.
    val today = LocalDate.now()
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        yearRange = (today.year - 120)..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                utcTimeMillis <= today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let { ms ->
                    onConfirm(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate())
                } ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state = pickerState, title = { Text("Birthdate", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) })
    }
}

@Composable
private fun SmallChevron() {
    Icon(
        Icons.Default.ChevronRight,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun TrailingValue(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun CsvExportRow(
    isPro: Boolean,
    onUpgrade: () -> Unit,
    onExport: () -> Unit,
) {
    ListRow(
        title = "Export workouts as CSV",
        subtitle = if (isPro) "Open in Sheets, Excel, or any spreadsheet app"
        else "Pro · Open in Sheets, Excel, or any spreadsheet app",
        icon = Icons.Default.Download,
        trailing = {
            if (isPro) {
                SmallTonalButton(text = "Export", onClick = onExport)
            } else {
                SmallTonalButton(text = "Upgrade", onClick = onUpgrade)
            }
        },
    )
}

@Composable
private fun HealthConnectRow(
    isPro: Boolean,
    availability: HealthConnectAvailability,
    granted: Boolean,
    enabled: Boolean,
    onUpgrade: () -> Unit,
    onConnect: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onInstall: () -> Unit,
) {
    val subtitle = when {
        !isPro -> "Pro · Sync workouts to the system Health store"
        availability == HealthConnectAvailability.NOT_INSTALLED ->
            "Install Health Connect to enable sync"
        !granted -> "Grant access to write workouts"
        enabled -> "Connected — finished workouts will sync"
        else -> "Connected — sync is paused"
    }
    ListRow(
        title = "Health Connect",
        subtitle = subtitle,
        icon = Icons.Default.Sync,
        iconTint = FitTrackTheme.colors.info,
        trailing = {
            when {
                !isPro -> SmallTonalButton(text = "Upgrade", onClick = onUpgrade)
                availability == HealthConnectAvailability.NOT_INSTALLED ->
                    SmallTonalButton(text = "Install", onClick = onInstall)
                !granted -> SmallTonalButton(text = "Connect", onClick = onConnect)
                else -> Switch(checked = enabled, onCheckedChange = onToggle)
            }
        },
    )
}

/** The activity hosting this composition, for actions that need one (restart after a restore). */
private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
