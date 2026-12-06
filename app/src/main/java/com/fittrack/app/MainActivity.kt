package com.fittrack.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.fittrack.app.ui.components.rememberFittingDensity
import com.fittrack.app.ui.navigation.NavGraph
import com.fittrack.app.ui.navigation.Screen
import com.fittrack.app.ui.theme.FitTrackTheme
import com.fittrack.app.data.AppRefresh
import com.fittrack.app.data.ThemePrefs
import com.fittrack.app.data.WorkoutDraftStore
import com.fittrack.app.data.backup.PendingRestore
import com.fittrack.app.data.backup.RestoreOutcome
import com.fittrack.app.ui.settings.MessageDialog
import com.fittrack.app.shortcuts.DeepLink
import com.fittrack.app.shortcuts.DeepLinks
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as FitTrackApp
        val appModule = app.appModule
        val proManager = app.proManager

        ThemePrefs.load(this)
        // A shortcut / widget / fittrack:// launch. Not replayed when the
        // activity is merely recreated (rotation, process restore).
        if (savedInstanceState == null) DeepLinks.post(DeepLink.from(intent))
        setContent {
            val themeMode by ThemePrefs.mode.collectAsState()
            FitTrackTheme(mode = themeMode) {
                val navController = rememberNavController()
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route

                // Show bottom nav only on main screens
                val showBottomBar = currentRoute in Screen.bottomNavItems.map { it.route }

                // Route shortcut / widget / link launches once the nav graph is up.
                val pendingLink by DeepLinks.pending.collectAsState()
                LaunchedEffect(pendingLink) {
                    val link = pendingLink ?: return@LaunchedEffect
                    DeepLinks.consume()
                    val onWorkout = navController.currentDestination?.route == Screen.ActiveWorkout.route
                    when (link) {
                        is DeepLink.Start -> {
                            val routineId = link.routineId ?: link.routineName?.let { name ->
                                appModule.routineRepository.getAllRoutines().first()
                                    .firstOrNull { it.routine.name.equals(name, ignoreCase = true) }?.routine?.id
                            }
                            // Never stack a second workout on top of the open one.
                            if (!onWorkout) navController.navigate(Screen.ActiveWorkout.createRoute(routineId))
                        }
                        DeepLink.Resume -> {
                            if (!onWorkout && WorkoutDraftStore(applicationContext).hasDraft()) {
                                navController.navigate(Screen.ActiveWorkout.createRoute())
                            }
                        }
                        DeepLink.Log -> {
                            if (navController.currentDestination?.route != Screen.LogPastWorkout.route) {
                                navController.navigate(Screen.LogPastWorkout.createRoute())
                            }
                        }
                    }
                }

                // Result of a restore that was applied at this start, shown once.
                var restoreOutcome by remember {
                    mutableStateOf(PendingRestore.consumeOutcome(applicationContext))
                }
                when (val outcome = restoreOutcome) {
                    is RestoreOutcome.Restored -> MessageDialog(
                        title = "Backup restored",
                        message = when (outcome.workouts) {
                            0 -> "Everything in the backup is back in the app."
                            1 -> "1 workout is back in the app."
                            else -> "${outcome.workouts} workouts are back in the app."
                        },
                        onDismiss = { restoreOutcome = null },
                    )
                    RestoreOutcome.Failed -> MessageDialog(
                        title = "Restore failed",
                        message = "Your data was left as it was.",
                        onDismiss = { restoreOutcome = null },
                    )
                    null -> Unit
                }

                Scaffold(
                    // Every destination has its own Scaffold that applies the
                    // status/navigation bar insets, so the outer one must not
                    // add them again or screens get a double top gap.
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        if (showBottomBar) {
                            // Tab labels stay on one line: they follow the text
                            // size setting only as far as the widest label fits
                            // its tab, and all five share that size.
                            val tabLabelDensity = rememberFittingDensity(
                                words = Screen.bottomNavItems.map { it.title },
                                style = MaterialTheme.typography.labelMedium,
                                maxWidthPx = with(LocalDensity.current) {
                                    (LocalConfiguration.current.screenWidthDp.dp / Screen.bottomNavItems.size - 12.dp).roundToPx()
                                },
                                maxScale = 1.3f,
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                tonalElevation = 0.dp,
                            ) {
                                Screen.bottomNavItems.forEach { screen ->
                                    NavigationBarItem(
                                        icon = {
                                            screen.icon?.let { Icon(it, contentDescription = screen.title) }
                                        },
                                        label = {
                                            CompositionLocalProvider(LocalDensity provides tabLabelDensity) {
                                                Text(screen.title, maxLines = 1, softWrap = false)
                                            }
                                        },
                                        selected = currentRoute == screen.route,
                                        colors = NavigationBarItemDefaults.colors(
                                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                        onClick = {
                                            // Always issue navigate(). launchSingleTop + restoreState
                                            // make tapping the already-selected tab a cheap no-op,
                                            // and dropping the route-equality guard avoids issues
                                            // when currentRoute lags a frame behind a recent push.
                                            navController.navigate(screen.route) {
                                                // popUpTo the graph's actual start destination ID
                                                // rather than a hardcoded route string — survives
                                                // start-destination changes and is the pattern Google
                                                // recommends for bottom-nav setups.
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    // Apply the Scaffold's content padding so screens don't render
                    // underneath the bottom nav bar.
                    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        NavGraph(
                            navController = navController,
                            appModule = appModule,
                            proManager = proManager
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // The widget is only seen once the app is left, so this is the moment
        // to bring it up to date (e.g. "Resume" while a workout is open).
        val app = application as FitTrackApp
        app.appScope.launch { AppRefresh.afterDataChange(app) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DeepLinks.post(DeepLink.from(intent))
    }
}
