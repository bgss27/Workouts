package com.fittrack.app.ui.progress

import com.fittrack.app.ui.components.ScreenGutter
import com.fittrack.app.ui.components.Tile
import com.fittrack.app.ui.components.SmallPrimaryButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fittrack.app.billing.ProManager
import com.fittrack.app.ui.components.DetailHeader
import com.fittrack.app.data.WeightUnits
import com.fittrack.app.di.AppModule
import com.fittrack.app.ui.components.EmptyState
import com.fittrack.app.ui.components.MuscleGroupChipRow
import com.fittrack.app.ui.components.ProgressChart
import com.fittrack.app.ui.components.Sparkline

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgressScreen(
    appModule: AppModule,
    isPro: Boolean,
    onUpgrade: () -> Unit,
    onBack: () -> Unit
) {
    val viewModel: ProgressViewModel = viewModel(
        factory = ProgressViewModel.Factory(
            appModule.exerciseRepository,
            appModule.progressAnalyzer
        )
    )

    val selectedMuscleGroup by viewModel.selectedMuscleGroup.collectAsState()
    val exercises by viewModel.exercises.collectAsState()
    val selectedExercise by viewModel.selectedExercise.collectAsState()
    val progressData by viewModel.progressData.collectAsState()
    val sparklineData by viewModel.sparklineData.collectAsState()

    val context = LocalContext.current
    val unit = remember { WeightUnits.preferred(context) }

    val historyCutoff = remember {
        System.currentTimeMillis() - ProManager.FREE_HISTORY_DAYS * 24L * 60 * 60 * 1000
    }
    val displayedData = if (isPro) progressData else progressData.filter { it.date >= historyCutoff }
    val isClamped = !isPro && progressData.size > displayedData.size

    Scaffold(
        topBar = {
            DetailHeader(title = "Progress", onBack = onBack)
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            item {
                MuscleGroupChipRow(
                    selectedGroup = selectedMuscleGroup,
                    onGroupSelected = { viewModel.selectMuscleGroup(it) }
                )
            }

            // Chart area
            if (selectedExercise != null && displayedData.isNotEmpty()) {
                item {
                    Tile(modifier = Modifier.padding(horizontal = ScreenGutter), contentPadding = PaddingValues(0.dp)) {
                        Column {
                            ProgressChart(
                                dataPoints = displayedData,
                                label = "Estimated 1RM ($unit) - ${selectedExercise!!.name}",
                                valueSelector = { WeightUnits.fromKg(it.estimated1RM, unit) },
                                unit = unit,
                                showRecord = true,
                            )
                            HorizontalDivider()
                            ProgressChart(
                                dataPoints = displayedData,
                                label = "Total Volume ($unit)",
                                valueSelector = { WeightUnits.fromKg(it.totalVolume, unit) },
                                unit = unit,
                                bars = true,
                            )
                        }
                    }
                }
                if (isClamped) {
                    item {
                        FullHistoryUpgradeCta(
                            hiddenCount = progressData.size - displayedData.size,
                            unit = "data points",
                            onUpgrade = onUpgrade
                        )
                    }
                }
            } else if (selectedExercise != null) {
                item {
                    EmptyState(
                        icon = Icons.Default.ShowChart,
                        title = "No data yet",
                        subtitle = "Complete some workouts with ${selectedExercise!!.name} to see your progress",
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            // Exercise list — only exercises with logged sets appear.
            if (exercises.isEmpty() && selectedExercise == null) {
                item {
                    EmptyState(
                        icon = Icons.Default.ShowChart,
                        title = "No progress yet",
                        subtitle = if (selectedMuscleGroup == null)
                            "Finish a workout and the exercises you logged will show up here with their trend."
                        else
                            "No logged ${selectedMuscleGroup!!.displayName.lowercase()} exercises yet.",
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                item {
                    Text(
                        text = "Exercises you've logged",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = ScreenGutter, vertical = 8.dp)
                    )
                }
            }

            items(exercises) { exercise ->
                val spark = sparklineData[exercise.id]
                val isSelected = selectedExercise?.id == exercise.id
                Tile(
                    modifier = Modifier.padding(horizontal = ScreenGutter, vertical = 4.dp),
                    onClick = { viewModel.selectExercise(exercise) },
                    selected = isSelected,
                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(exercise.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                buildString {
                                    append(exercise.muscleGroup.displayName)
                                    exercise.secondaryMuscleGroup?.let { append(" / ${it.displayName}") }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalContentColor.current.copy(alpha = 0.7f),
                            )
                        }
                        if (spark != null) {
                            Sparkline(
                                values = spark.map { WeightUnits.fromKg(it, unit) },
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullHistoryUpgradeCta(
    hiddenCount: Int,
    unit: String,
    onUpgrade: () -> Unit,
) {
    Tile(
        modifier = Modifier.padding(horizontal = ScreenGutter, vertical = 8.dp),
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
    ) {
        Column {
            Text(
                text = "Showing the last ${ProManager.FREE_HISTORY_DAYS} days",
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$hiddenCount older $unit are hidden. Unlock full history with Pro.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            SmallPrimaryButton(text = "Unlock with Pro", icon = Icons.Default.Star, onClick = onUpgrade)
        }
    }
}
