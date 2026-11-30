package com.fittrack.app.shortcuts

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.fittrack.app.R
import com.fittrack.app.di.AppModule
import kotlinx.coroutines.flow.first

/**
 * Dynamic launcher shortcuts for the user's plan: long-press the app icon and
 * "Start Day 1: Chest" is right there. The two static shortcuts ("Start
 * workout", "Log past workout") live in res/xml/shortcuts.xml.
 */
object AppShortcuts {
    private const val MAX_PLAN_SHORTCUTS = 2

    suspend fun refresh(context: Context, appModule: AppModule) {
        val plans = appModule.userPlanRepository.getAllPlans().first().sortedBy { it.dayOrder }
        val shortcuts = plans.take(MAX_PLAN_SHORTCUTS).mapIndexedNotNull { index, plan ->
            val routine = appModule.routineRepository.getRoutineById(plan.routineId).first()?.routine
                ?: return@mapIndexedNotNull null
            ShortcutInfoCompat.Builder(context, "plan_routine_${routine.id}")
                .setShortLabel(routine.name.take(25))
                .setLongLabel("Start ${routine.name}".take(40))
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_start))
                .setIntent(DeepLink.intent(context, DeepLink.Start(routineId = routine.id)))
                .setRank(index)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }
}
