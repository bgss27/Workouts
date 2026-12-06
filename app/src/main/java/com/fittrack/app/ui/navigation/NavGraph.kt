package com.fittrack.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry
import com.fittrack.app.ui.theme.FitMotion
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.fittrack.app.billing.ProManager
import com.fittrack.app.di.AppModule
import com.fittrack.app.ui.bodymetrics.BodyMetricsScreen
import com.fittrack.app.ui.calendar.CalendarScreen
import com.fittrack.app.ui.workout.LogPastWorkoutScreen
import com.fittrack.app.ui.home.HomeScreen
import com.fittrack.app.ui.exercises.ExercisesScreen
import com.fittrack.app.ui.guide.GuideDestination
import com.fittrack.app.ui.guide.GuideScreen
import com.fittrack.app.shortcuts.DeepLink
import com.fittrack.app.shortcuts.DeepLinks
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.fittrack.app.ui.insights.MuscleInsightScreen
import com.fittrack.app.ui.insights.VolumeGuidanceScreen
import com.fittrack.app.ui.myplan.MyPlanScreen
import com.fittrack.app.ui.paywall.UpgradeScreen
import com.fittrack.app.ui.settings.SettingsScreen
import com.fittrack.app.ui.progress.ProgressScreen
import com.fittrack.app.ui.routines.RoutineDetailScreen
import com.fittrack.app.ui.routines.RoutineEditorScreen
import com.fittrack.app.ui.routines.RoutineNotice
import com.fittrack.app.ui.routines.RoutineListScreen
import com.fittrack.app.ui.suggestions.SuggestionsScreen
import com.fittrack.app.ui.workout.ActiveWorkoutScreen
import com.fittrack.app.ui.workout.WorkoutDetailScreen
import com.fittrack.app.ui.workout.WorkoutHistoryScreen

@Composable
fun NavGraph(
    navController: NavHostController,
    appModule: AppModule,
    proManager: ProManager
) {
    // Between two tabs: a quick fade-through. Everything else is a push or a
    // pop: the new screen slides in from the trailing edge over the old one,
    // which eases back a little and fades; back reverses it. System back,
    // including the predictive back gesture, drives the pop pair.
    val tabRoutes = remember { Screen.bottomNavItems.map { it.route }.toSet() }
    fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs(): Boolean =
        initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes
    val slide = FitMotion.snappy(IntOffset.VisibilityThreshold)
    NavHost(
        navController = navController,
        startDestination = Screen.Home.route,
        enterTransition = {
            if (betweenTabs()) fadeIn(FitMotion.fadeThroughIn())
            else slideInHorizontally(slide) { it } + fadeIn(FitMotion.fade())
        },
        exitTransition = {
            if (betweenTabs()) fadeOut(FitMotion.fadeThroughOut())
            else slideOutHorizontally(slide) { -it / 4 } + fadeOut(FitMotion.fade())
        },
        popEnterTransition = {
            if (betweenTabs()) fadeIn(FitMotion.fadeThroughIn())
            else slideInHorizontally(slide) { -it / 4 } + fadeIn(FitMotion.fade())
        },
        popExitTransition = {
            if (betweenTabs()) fadeOut(FitMotion.fadeThroughOut())
            else slideOutHorizontally(slide) { it } + fadeOut(FitMotion.fade())
        },
    ) {
        composable(Screen.Home.route) {
            HomeScreen(
                appModule = appModule,
                proManager = proManager,
                onStartWorkout = { navController.navigate(Screen.ActiveWorkout.createRoute()) },
                onViewHistory = { navController.navigate(Screen.WorkoutHistory.route) },
                onViewProgress = { navController.navigate(Screen.Progress.route) },
                onViewSuggestions = { navController.navigate(Screen.Suggestions.route) },
                onViewWorkoutDetail = { navController.navigate(Screen.WorkoutDetail.createRoute(it)) },
                onViewMyPlan = { navController.navigate(Screen.MyPlan.route) },
                onStartRoutine = { routineId ->
                    navController.navigate(Screen.ActiveWorkout.createRoute(routineId))
                },
                onViewMlInsights = { navController.navigate(Screen.MlInsights.route) },
                onViewBodyMetrics = { navController.navigate(Screen.BodyMetrics.route) },
                onUpgrade = { navController.navigate(Screen.Upgrade.route) },
                onStartHomeWorkout = { ids ->
                    navController.navigate(Screen.ActiveWorkout.createRouteWithExercises(ids))
                },
                onViewGuide = { navController.navigate(Screen.Guide.route) },
            )
        }

        composable(Screen.Exercises.route) {
            ExercisesScreen(
                appModule = appModule,
                proManager = proManager,
                onUpgrade = { navController.navigate(Screen.Upgrade.route) },
            )
        }

        composable(Screen.Calendar.route) {
            CalendarScreen(
                appModule = appModule,
                onViewWorkoutDetail = { navController.navigate(Screen.WorkoutDetail.createRoute(it)) },
                onStartWorkout = { navController.navigate(Screen.ActiveWorkout.createRoute()) },
                onLogPastWorkout = { dateMillis ->
                    navController.navigate(Screen.LogPastWorkout.createRoute(dateMillis))
                },
            )
        }
        composable(
            route = Screen.LogPastWorkout.route,
            arguments = listOf(navArgument("dateMillis") {
                type = NavType.LongType
                defaultValue = -1L
            }),
        ) { backStackEntry ->
            val raw = backStackEntry.arguments?.getLong("dateMillis") ?: -1L
            LogPastWorkoutScreen(
                appModule = appModule,
                initialDateMillis = if (raw == -1L) null else raw,
                onBack = { navController.popBackStack() },
                onSaved = { navController.popBackStack() },
            )
        }

        composable(Screen.MyPlan.route) {
            MyPlanScreen(
                appModule = appModule,
                onStartRoutine = { routineId ->
                    navController.navigate(Screen.ActiveWorkout.createRoute(routineId))
                },
                onBrowseRoutines = { navController.navigate(Screen.Routines.route) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.ActiveWorkout.route,
            arguments = listOf(
                navArgument("routineId") {
                    type = NavType.LongType
                    defaultValue = -1L
                },
                navArgument("exerciseIds") {
                    type = NavType.StringType
                    defaultValue = ""
                    nullable = true
                },
            )
        ) { backStackEntry ->
            val routineId = backStackEntry.arguments?.getLong("routineId") ?: -1L
            val rawIds = backStackEntry.arguments?.getString("exerciseIds").orEmpty()
            val initialExerciseIds = rawIds
                .split(',')
                .mapNotNull { it.trim().toLongOrNull() }
            ActiveWorkoutScreen(
                appModule = appModule,
                proManager = proManager,
                onUpgrade = { navController.navigate(Screen.Upgrade.route) },
                routineId = if (routineId == -1L) null else routineId,
                initialExerciseIds = initialExerciseIds,
                onWorkoutComplete = { navController.popBackStack() },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.WorkoutHistory.route) {
            val isPro by proManager.isPro.collectAsState()
            WorkoutHistoryScreen(
                appModule = appModule,
                isPro = isPro,
                onUpgrade = { navController.navigate(Screen.Upgrade.route) },
                onWorkoutClick = { navController.navigate(Screen.WorkoutDetail.createRoute(it)) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.WorkoutDetail.route,
            arguments = listOf(navArgument("workoutId") { type = NavType.LongType })
        ) { backStackEntry ->
            val workoutId = backStackEntry.arguments?.getLong("workoutId") ?: return@composable
            WorkoutDetailScreen(
                appModule = appModule,
                workoutId = workoutId,
                onRepeat = { exerciseIds ->
                    navController.navigate(Screen.ActiveWorkout.createRouteWithExercises(exerciseIds))
                },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Progress.route) {
            val isPro by proManager.isPro.collectAsState()
            ProgressScreen(
                appModule = appModule,
                isPro = isPro,
                onUpgrade = { navController.navigate(Screen.Upgrade.route) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Routines.route) {
            RoutineListScreen(
                appModule = appModule,
                onRoutineClick = { navController.navigate(Screen.RoutineDetail.createRoute(it)) },
                onNewRoutine = { navController.navigate(Screen.RoutineEditor.createRoute()) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.RoutineEditor.route,
            arguments = listOf(navArgument("routineId") { type = NavType.LongType; defaultValue = -1L })
        ) { backStackEntry ->
            val routineId = backStackEntry.arguments?.getLong("routineId") ?: -1L
            val isNew = routineId == -1L
            RoutineEditorScreen(
                appModule = appModule,
                routineId = if (isNew) null else routineId,
                onSaved = {
                    // A new routine lands back on the list, which confirms it.
                    if (isNew) RoutineNotice.post(RoutineNotice.SAVED)
                    navController.popBackStack()
                },
                onClose = { navController.popBackStack() },
            )
        }

        composable(
            route = Screen.RoutineDetail.route,
            arguments = listOf(navArgument("routineId") { type = NavType.LongType })
        ) { backStackEntry ->
            val routineId = backStackEntry.arguments?.getLong("routineId") ?: return@composable
            RoutineDetailScreen(
                appModule = appModule,
                routineId = routineId,
                onStartRoutine = {
                    navController.navigate(Screen.ActiveWorkout.createRoute(routineId))
                },
                onEdit = { navController.navigate(Screen.RoutineEditor.createRoute(routineId)) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Suggestions.route) {
            SuggestionsScreen(
                appModule = appModule,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.MlInsights.route) {
            val isPro by proManager.isPro.collectAsState()
            MuscleInsightScreen(
                appModule = appModule,
                isPro = isPro,
                onUpgrade = { navController.navigate(Screen.Upgrade.route) },
                onViewVolume = { navController.navigate(Screen.VolumeGuidance.route) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.VolumeGuidance.route) {
            VolumeGuidanceScreen(
                appModule = appModule,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                appModule = appModule,
                proManager = proManager,
                onNavigateToUpgrade = { navController.navigate(Screen.Upgrade.route) },
                onNavigateToBodyMetrics = { navController.navigate(Screen.BodyMetrics.route) },
                onNavigateToGuide = { navController.navigate(Screen.Guide.route) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Guide.route) {
            val isPro by proManager.isPro.collectAsState()
            GuideScreen(
                isPro = isPro,
                onOpen = { destination -> navController.openGuideDestination(destination) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(Screen.BodyMetrics.route) {
            val isPro by proManager.isPro.collectAsState()
            BodyMetricsScreen(
                appModule = appModule,
                isPro = isPro,
                onUpgrade = { navController.navigate(Screen.Upgrade.route) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Screen.Upgrade.route) {
            UpgradeScreen(
                proManager = proManager,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

/** "Open" from the Feature guide. */
private fun NavHostController.openGuideDestination(destination: GuideDestination) {
    // Tabs behave exactly like tapping the bottom bar.
    fun tab(screen: Screen) = navigate(screen.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    when (destination) {
        // Same path as the launcher shortcut and widget: opens the workout in
        // progress if there is one, and never stacks a second workout screen.
        GuideDestination.START_WORKOUT -> DeepLinks.post(DeepLink.Start())
        GuideDestination.HOME -> tab(Screen.Home)
        GuideDestination.EXERCISES -> tab(Screen.Exercises)
        GuideDestination.CALENDAR -> tab(Screen.Calendar)
        GuideDestination.ROUTINES -> navigate(Screen.Routines.route)
        GuideDestination.LOG_PAST -> navigate(Screen.LogPastWorkout.createRoute())
        GuideDestination.PROGRESS -> navigate(Screen.Progress.route)
        GuideDestination.INSIGHTS -> navigate(Screen.MlInsights.route)
        GuideDestination.WEEKLY_VOLUME -> navigate(Screen.VolumeGuidance.route)
        GuideDestination.BODY_METRICS -> navigate(Screen.BodyMetrics.route)
        GuideDestination.HISTORY -> navigate(Screen.WorkoutHistory.route)
    }
}
