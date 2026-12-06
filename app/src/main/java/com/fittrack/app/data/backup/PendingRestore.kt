package com.fittrack.app.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.fittrack.app.data.db.DatabaseBackup
import com.fittrack.app.data.db.dao.ProgressPhotoDao
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File

/** What the last restore did, shown once on the first screen after the restart. */
sealed class RestoreOutcome {
    data class Restored(val workouts: Int) : RestoreOutcome()
    object Failed : RestoreOutcome()
}

/**
 * The second half of a restore. `BackupManager.stage` leaves a checked
 * database and its settings in `files/restore/`; [applyIfStaged] swaps them
 * in at the next process start, before Room opens the database.
 *
 * The current database is copied to `databases/backups/` first, and put
 * back if the staged one cannot be applied or will not open.
 */
object PendingRestore {
    private const val DIR = "restore"
    private const val STAGED_DB = "pending.db"
    /** Written last by `stage`; its presence is what arms the restore. */
    private const val STAGED_META = "pending.json"

    private const val PREFS = "fittrack_restore"
    private const val KEY_OUTCOME = "outcome"
    private const val KEY_WORKOUTS = "workouts"
    private const val KEY_CLEAN_PHOTOS = "clean_photos"
    private const val OUTCOME_OK = "ok"
    private const val OUTCOME_FAILED = "failed"

    private const val DRAFT_PREFS = "fittrack_workout_draft"

    /** Preferences a backup carries, as "<prefs file>/<key>". Nothing else is read or written. */
    val SETTINGS_WHITELIST: List<String> = listOf(
        "fittrack_profile/name",
        "fittrack_profile/birthDate",
        "fittrack_profile/age",
        "fittrack_profile/weightKg",
        "fittrack_profile/heightCm",
        "fittrack_profile/gender",
        "fittrack_profile/fitnessGoal",
        "fittrack_profile/experienceLevel",
        "fittrack_profile/weightUnit",
        "fittrack_profile/homeEquipment",
        "fittrack_profile/rest_default_seconds",
        "fittrack_profile/rest_alerts_enabled",
        "fittrack_profile/progression_targets_enabled",
        "fittrack_profile/keep_screen_awake",
        "fittrack_theme/mode",
    )

    /** One-time data-migration stamps that must travel with the database they describe. */
    val DATA_FLAGS: List<String> = listOf(
        "fittrack_catalog/imported_version",
        "fittrack_catalog/tracking_retag_v1",
    )

    /** The database copy most recently set aside by [applyIfStaged], for a rollback. */
    @Volatile
    private var lastSnapshot: File? = null

    /**
     * The settings and data flags as they were just before [applyIfStaged]
     * overwrote them, so a rollback leaves them as they were too.
     */
    @Volatile
    private var previousValues: Map<String, Any>? = null

    /** True when [applyIfStaged] swapped a database in during this process start. */
    @Volatile
    var appliedThisStart: Boolean = false
        private set

    private fun dir(context: Context) = File(context.filesDir, DIR)
    fun stagedDatabase(context: Context) = File(dir(context), STAGED_DB)
    private fun stagedMeta(context: Context) = File(dir(context), STAGED_META)

    /** Read the whitelisted values currently on the device. */
    fun readValues(context: Context, keys: List<String>): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        for (entry in keys) {
            val (file, key) = entry.split('/', limit = 2)
            when (val value = context.getSharedPreferences(file, Context.MODE_PRIVATE).all[key]) {
                is String, is Boolean, is Int, is Long, is Float -> out[entry] = value
                else -> Unit
            }
        }
        return out
    }

    /**
     * Arm a restore: write the settings next to an already-written
     * [stagedDatabase]. Called by `BackupManager.stage` only.
     */
    fun arm(context: Context, envelope: BackupEnvelope, workouts: Int) {
        val meta = buildJsonObject {
            put("workouts", workouts)
            put("settings", envelope.settings.toJson())
            put("dataFlags", envelope.dataFlags.toJson())
        }
        val tmp = File(dir(context), "$STAGED_META.tmp")
        tmp.writeText(meta.toString())
        if (!tmp.renameTo(stagedMeta(context))) {
            tmp.copyTo(stagedMeta(context), overwrite = true)
            tmp.delete()
        }
    }

    /** Drop a half-staged restore (the user cancelled, or staging failed). */
    fun discardStaged(context: Context) {
        stagedMeta(context).delete()
        stagedDatabase(context).delete()
    }

    /**
     * Apply a staged restore, if there is one. Must run before Room opens
     * [dbName]. Never throws: on any failure the previous database is put
     * back and the outcome is recorded as failed.
     */
    fun applyIfStaged(context: Context, dbName: String) {
        val app = context.applicationContext
        val meta = stagedMeta(app)
        val staged = stagedDatabase(app)
        if (!meta.exists()) {
            staged.delete()
            return
        }
        val main = app.getDatabasePath(dbName)
        var snapshot: File? = null
        val applied = runCatching {
            val info = Json.parseToJsonElement(meta.readText()) as JsonObject
            check(staged.exists() && staged.length() >= 100) { "staged database missing" }

            snapshot = DatabaseBackup.snapshot(app, dbName)
            check(!main.exists() || snapshot != null) { "could not set the current database aside" }

            removeDatabaseFiles(main)
            main.parentFile?.mkdirs()
            staged.copyTo(main, overwrite = true)
            check(main.length() == staged.length()) { "short copy" }
            // A last look before anything else depends on it.
            SQLiteDatabase.openDatabase(main.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT COUNT(*) FROM workouts", null).use { it.moveToFirst() }
            }
            // openDatabase may leave journal files next to a read-only open.
            File(main.path + "-wal").delete()
            File(main.path + "-shm").delete()

            previousValues = readValues(app, SETTINGS_WHITELIST + DATA_FLAGS)
            applyValues(app, SETTINGS_WHITELIST, (info["settings"] as? JsonObject).toValueMap())
            applyValues(app, DATA_FLAGS, (info["dataFlags"] as? JsonObject).toValueMap())
            // The open workout the draft pointed at is not in the restored data.
            app.getSharedPreferences(DRAFT_PREFS, Context.MODE_PRIVATE).edit().clear().commit()

            (info["workouts"] as? JsonPrimitive)?.intOrNull ?: 0
        }
        applied.onSuccess { workouts ->
            lastSnapshot = snapshot
            appliedThisStart = true
            prefs(app).edit()
                .putString(KEY_OUTCOME, OUTCOME_OK)
                .putInt(KEY_WORKOUTS, workouts)
                .putBoolean(KEY_CLEAN_PHOTOS, true)
                .commit()
        }.onFailure {
            snapshot?.let { putBack(app, dbName, it) }
            restorePreviousValues(app)
            prefs(app).edit().putString(KEY_OUTCOME, OUTCOME_FAILED).commit()
        }
        meta.delete()
        staged.delete()
    }

    /**
     * The restored database would not open (Room threw). Put the previous
     * one back; the caller then builds Room again. Returns false when there
     * is nothing to go back to.
     */
    fun rollBack(context: Context, dbName: String): Boolean {
        val app = context.applicationContext
        val snapshot = lastSnapshot
        if (snapshot != null) {
            putBack(app, dbName, snapshot)
        } else {
            // There was no database before the restore: start clean.
            removeDatabaseFiles(app.getDatabasePath(dbName))
        }
        restorePreviousValues(app)
        lastSnapshot = null
        appliedThisStart = false
        prefs(app).edit()
            .putString(KEY_OUTCOME, OUTCOME_FAILED)
            .remove(KEY_CLEAN_PHOTOS)
            .commit()
        return snapshot != null
    }

    /** The outcome of the last restore, once. Null when there is nothing to report. */
    fun consumeOutcome(context: Context): RestoreOutcome? {
        val p = prefs(context)
        val outcome = when (p.getString(KEY_OUTCOME, null)) {
            OUTCOME_OK -> RestoreOutcome.Restored(p.getInt(KEY_WORKOUTS, 0))
            OUTCOME_FAILED -> RestoreOutcome.Failed
            else -> return null
        }
        p.edit().remove(KEY_OUTCOME).remove(KEY_WORKOUTS).apply()
        return outcome
    }

    /**
     * Photos are not part of a backup. After a restore, drop the photo rows
     * whose image file is not on this device so the photos screen has no
     * broken tiles. Runs once per restore.
     */
    suspend fun removePhotoRowsWithoutFiles(context: Context, dao: ProgressPhotoDao, photosDir: File) {
        val p = prefs(context)
        if (!p.getBoolean(KEY_CLEAN_PHOTOS, false)) return
        for (photo in dao.getAllOnce()) {
            if (!File(photosDir, photo.fileName).exists()) dao.delete(photo)
        }
        p.edit().remove(KEY_CLEAN_PHOTOS).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun removeDatabaseFiles(main: File) {
        for (suffix in listOf("", "-wal", "-shm", "-journal")) File(main.path + suffix).delete()
    }

    private fun putBack(context: Context, dbName: String, snapshot: File) {
        val main = context.getDatabasePath(dbName)
        runCatching {
            removeDatabaseFiles(main)
            snapshot.copyTo(main, overwrite = true)
            for (suffix in listOf("-wal", "-shm")) {
                val side = File(snapshot.path + suffix)
                if (side.exists()) side.copyTo(File(main.path + suffix), overwrite = true)
            }
        }
    }

    /** Put the settings and data flags back to what they were before a failed restore. */
    private fun restorePreviousValues(context: Context) {
        val before = previousValues ?: return
        runCatching {
            applyValues(context, SETTINGS_WHITELIST, before)
            applyValues(context, DATA_FLAGS, before)
        }
        previousValues = null
    }

    /** Set every key in [keys] to the backup's value, or clear it when the backup has none. */
    private fun applyValues(context: Context, keys: List<String>, values: Map<String, Any>) {
        for ((file, entries) in keys.groupBy { it.substringBefore('/') }) {
            val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
            val current = prefs.all
            val editor = prefs.edit()
            for (entry in entries) {
                val key = entry.substringAfter('/')
                when (val value = values[entry]) {
                    null -> editor.remove(key)
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    // JSON has one number type; keep the type the app already
                    // uses for this key (ints everywhere today).
                    is Long -> when (current[key]) {
                        is Long -> editor.putLong(key, value)
                        is Float -> editor.putFloat(key, value.toFloat())
                        else -> editor.putInt(key, value.toInt())
                    }
                    is Double -> editor.putFloat(key, value.toFloat())
                    // Values read back from the preferences themselves (rollback).
                    is Int -> editor.putInt(key, value)
                    is Float -> editor.putFloat(key, value)
                    else -> Unit
                }
            }
            editor.commit()
        }
    }

    private fun Map<String, Any>.toJson(): JsonObject = buildJsonObject {
        for ((key, value) in this@toJson) {
            when (value) {
                is String -> put(key, value)
                is Boolean -> put(key, value)
                is Number -> put(key, value)
            }
        }
    }

    private fun JsonObject?.toValueMap(): Map<String, Any> {
        if (this == null) return emptyMap()
        val out = LinkedHashMap<String, Any>()
        for ((key, element) in this) {
            val primitive = element as? JsonPrimitive ?: continue
            val value: Any? = if (primitive.isString) primitive.content
            else primitive.booleanOrNull ?: primitive.longOrNull ?: primitive.doubleOrNull
            if (value != null) out[key] = value
        }
        return out
    }
}
