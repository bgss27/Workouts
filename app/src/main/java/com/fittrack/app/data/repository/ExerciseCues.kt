package com.fittrack.app.data.repository

import android.content.Context
import org.json.JSONObject

/**
 * Short, glanceable how-to points for an exercise ("Bar on upper back, feet
 * shoulder-width"), read mid-set instead of the long instruction paragraphs.
 *
 * Source: the bundled `exercise_cues.json` asset, one object mapping a key to
 * 2–5 points. Keys are free-exercise-db dataset ids, dataset names, and app
 * names for the hand-written exercises. Loaded lazily, once. When the asset
 * is missing or has nothing for an exercise, the old long text is split into
 * sentences and the first few are used instead.
 */
object ExerciseCues {
    private const val ASSET = "exercise_cues.json"
    private const val MAX_FALLBACK_POINTS = 5

    @Volatile
    private var cache: Map<String, List<String>>? = null

    /** Cue points for [exerciseName]; empty when nothing is known about it. */
    fun points(context: Context, exerciseName: String): List<String> {
        val map = ensureLoaded(context)
        // 1. Curated app-name → dataset-id mapping.
        OpenExerciseDb.datasetIdFor(exerciseName)?.let { id -> map[id]?.let { return it } }
        // 2. Exact key (dataset name or hand-written app name).
        map[exerciseName]?.let { return it }
        // 3. Dataset id convention: spaces → underscores.
        map[exerciseName.replace(" ", "_")]?.let { return it }
        // 4. No cues: fall back to the first sentences of the long text.
        val longText = OpenExerciseDb.getInstructions(context, exerciseName)
            ?: ExerciseInstructions.get(exerciseName)
            ?: return emptyList()
        return splitSentences(longText).take(MAX_FALLBACK_POINTS)
    }

    /** "A. B! C" → ["A", "B", "C"], trailing periods dropped. */
    internal fun splitSentences(text: String): List<String> =
        text.replace("\n", " ")
            .split(Regex("(?<=[.!?])\\s+"))
            .map { it.trim().trimEnd('.') }
            .filter { it.isNotEmpty() }

    @Synchronized
    private fun ensureLoaded(context: Context): Map<String, List<String>> {
        cache?.let { return it }
        val result = runCatching {
            val raw = context.applicationContext.assets.open(ASSET).bufferedReader().use { it.readText() }
            val obj = JSONObject(raw)
            val out = HashMap<String, List<String>>(obj.length())
            for (key in obj.keys()) {
                val arr = obj.optJSONArray(key) ?: continue
                val pts = (0 until arr.length()).map { arr.optString(it).trim() }.filter { it.isNotEmpty() }
                if (pts.isNotEmpty()) out[key] = pts
            }
            out as Map<String, List<String>>
        }.getOrElse { emptyMap() } // asset absent or malformed: sentence fallback
        cache = result
        return result
    }
}
