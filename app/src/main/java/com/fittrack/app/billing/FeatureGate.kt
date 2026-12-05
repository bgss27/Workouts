package com.fittrack.app.billing

/**
 * Capabilities that may be gated behind the Pro tier.
 *
 * Source of truth for what Pro unlocks. Add a new entry here, then check it
 * with [ProManager.isUnlocked] at the call site. The display strings are the
 * Upgrade screen's "What's included in Pro" rows (ordered in
 * `ui/guide/FeatureCatalog.proFeatures`) and are shared word for word with iOS.
 */
enum class FeatureGate(val displayName: String, val description: String) {
    /** Surface ML/insights cards beyond the first preview. */
    INSIGHTS(
        "Insights for every muscle group",
        "Scores, plateau detection and recommendations. The free plan shows one muscle group."
    ),

    /** Create more than the free tier of user-defined exercises. */
    CUSTOM_EXERCISES(
        "Unlimited custom exercises",
        "The free plan includes ${FreeLimits.CUSTOM_EXERCISES}."
    ),

    /** Workout history and progress charts beyond the rolling 30-day window. */
    FULL_HISTORY(
        "Full history",
        "Workouts and progress charts beyond the last 30 days."
    ),

    /** Track body weight, body fat, and tape measurements over time. */
    BODY_METRICS(
        "Body metrics and progress photos",
        "Weight, body fat, measurements and photos over time."
    ),

    /** CSV / data portability. */
    EXPORT(
        "Data export",
        "Export your workout history to CSV."
    ),

    /** Apple Health / Health Connect sync. Currently write-only. */
    INTEGRATIONS(
        "Health sync",
        "Write finished workouts to Health Connect."
    )
}

/**
 * Free-tier caps. Every number here must be enforced somewhere in the UI and
 * mirrored in the Upgrade screen copy; a gate that isn't enforced is a
 * promise the paywall can't keep.
 */
object FreeLimits {
    const val CUSTOM_EXERCISES = 7
}
