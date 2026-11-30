package com.fittrack.app

import android.app.Application
import com.fittrack.app.billing.ProManager
import com.fittrack.app.data.AppRefresh
import com.fittrack.app.di.AppModule
import com.fittrack.app.shortcuts.AppShortcuts
import com.fittrack.app.widget.FitTrackWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class FitTrackApp : Application() {
    lateinit var appModule: AppModule
        private set
    lateinit var proManager: ProManager
        private set

    /** Outlives every screen; for work tied to the process (widget and shortcut refreshes). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        appModule = AppModule(this)
        proManager = ProManager(this)
        proManager.initialize()

        // Things that mirror app data outside the app: launcher shortcuts
        // for plan days (and the home-screen widget, registered below).
        AppRefresh.register { context -> AppShortcuts.refresh(context, appModule) }
        AppRefresh.register { context -> FitTrackWidget.refresh(context) }
        // Refresh on start and whenever the plan or the workout history
        // changes, wherever in the app that happened.
        appScope.launch {
            combine(
                appModule.userPlanRepository.getAllPlans(),
                appModule.workoutRepository.getCompletedWorkoutCount(),
            ) { plans, completed -> plans to completed }
                .collectLatest { AppRefresh.afterDataChange(this@FitTrackApp) }
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        proManager.destroy()
    }
}
