package com.fittrack.app.data.backup

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.fittrack.app.data.db.FitTrackDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A picked backup that passed every check, ready for the user to confirm. */
class RestorePreview internal constructor(
    internal val envelope: BackupEnvelope,
    /** Epoch millis the backup was made; null when the file does not say. */
    val createdAtMillis: Long?,
    /** Counted from the database inside the file, not taken on trust from the envelope. */
    val counts: BackupCounts,
    /** Completed workouts in the app right now, which the restore replaces. */
    val currentWorkouts: Int,
)

/**
 * "Back up to a file" and "Restore from a file" (Settings, Data). Everything
 * stays on the device: the file goes wherever the user saves it through the
 * system file picker.
 */
class BackupManager(context: Context, private val database: FitTrackDatabase) {
    private val app = context.applicationContext

    /** The backup file's text for the data as it is now. */
    suspend fun createBackup(): String = withContext(Dispatchers.IO) {
        val copy = snapshotDatabase()
        try {
            val counts = readCounts(copy)
            BackupFile.encode(
                BackupEnvelope(
                    platform = BackupFile.PLATFORM,
                    appVersion = appVersion(),
                    schemaVersion = FitTrackDatabase.DB_VERSION,
                    createdAt = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(),
                    counts = counts,
                    settings = PendingRestore.readValues(app, PendingRestore.SETTINGS_WHITELIST),
                    dataFlags = PendingRestore.readValues(app, PendingRestore.DATA_FLAGS),
                    database = copy.readBytes(),
                )
            )
        } finally {
            deleteWithSidecars(copy)
        }
    }

    /** Write a new backup to [uri] (from the system "save as" picker). */
    suspend fun writeBackup(uri: Uri) = withContext(Dispatchers.IO) {
        val text = createBackup()
        val stream = app.contentResolver.openOutputStream(uri, "wt") ?: throw UnreadableFileException()
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    /**
     * Read and check the file at [uri]. Nothing in the app changes.
     * @throws BackupException with the reason, worded for the user
     */
    suspend fun inspect(uri: Uri): RestorePreview = withContext(Dispatchers.IO) {
        val text = runCatching {
            app.contentResolver.openInputStream(uri)?.use { stream ->
                // A backup is a few MB; refuse to pull something huge into memory.
                val bytes = stream.readNBytesCompat(MAX_FILE_BYTES + 1)
                if (bytes.size > MAX_FILE_BYTES) throw NotABackupException()
                bytes.toString(Charsets.UTF_8)
            }
        }.getOrElse { if (it is BackupException) throw it else null } ?: throw UnreadableFileException()
        inspect(text)
    }

    /** As [inspect], for text already read. */
    suspend fun inspect(text: String): RestorePreview = withContext(Dispatchers.IO) {
        val envelope = BackupFile.decode(
            text,
            appSchemaVersion = FitTrackDatabase.DB_VERSION,
            minSchemaVersion = FitTrackDatabase.MIN_RESTORABLE_VERSION,
        )
        // Open the database itself: the tables must be there and intact.
        val probe = File(app.cacheDir, "restore-probe.db")
        deleteWithSidecars(probe)
        val counts = try {
            probe.writeBytes(envelope.database)
            checkDatabase(probe)
            readCounts(probe)
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw DamagedBackupException()
        } finally {
            deleteWithSidecars(probe)
        }
        val current = runCatching {
            database.query("SELECT COUNT(*) FROM workouts WHERE endTime IS NOT NULL", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }.getOrDefault(0)
        RestorePreview(
            envelope = envelope,
            createdAtMillis = runCatching { Instant.parse(envelope.createdAt).toEpochMilli() }.getOrNull(),
            counts = counts,
            currentWorkouts = current,
        )
    }

    /**
     * Put the checked backup where the next process start will pick it up.
     * The app's data is not touched until then; call [restart] next.
     */
    suspend fun stage(preview: RestorePreview) = withContext(Dispatchers.IO) {
        PendingRestore.discardStaged(app)
        try {
            val staged = PendingRestore.stagedDatabase(app)
            staged.parentFile?.mkdirs()
            staged.writeBytes(preview.envelope.database)
            check(staged.length() == preview.envelope.database.size.toLong())
            PendingRestore.arm(app, preview.envelope, preview.counts.workouts)
        } catch (e: Exception) {
            PendingRestore.discardStaged(app)
            throw e
        }
    }

    /** Relaunch the app in a fresh process so the staged restore is applied. */
    fun restart(activity: Activity) {
        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
        val intent = Intent.makeRestartActivityTask(launch?.component ?: activity.componentName)
        activity.startActivity(intent)
        activity.finishAffinity()
        Runtime.getRuntime().exit(0)
    }

    /**
     * One consistent, self-contained copy of the live database. The WAL is
     * folded in on the live file first, then again on the copy, so the result
     * is a single file whatever was in flight.
     */
    private fun snapshotDatabase(): File {
        val live = app.getDatabasePath(FitTrackDatabase.DB_NAME)
        val copy = File(app.cacheDir, "backup-snapshot.db")
        var lastError: Exception? = null
        repeat(3) {
            deleteWithSidecars(copy)
            try {
                database.query("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
                live.copyTo(copy, overwrite = true)
                val wal = File(live.path + "-wal")
                if (wal.exists() && wal.length() > 0) wal.copyTo(File(copy.path + "-wal"), overwrite = true)
                // Opening read-write replays any copied WAL; DELETE mode then
                // removes it, leaving one plain file.
                SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                    db.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
                }
                File(copy.path + "-wal").delete()
                File(copy.path + "-shm").delete()
                checkDatabase(copy)
                return copy
            } catch (e: Exception) {
                lastError = e
            }
        }
        deleteWithSidecars(copy)
        throw lastError ?: IllegalStateException("could not copy the database")
    }

    /** The core tables exist, the version is one this build handles, and SQLite finds no damage. */
    private fun checkDatabase(file: File) {
        try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                if (db.version > FitTrackDatabase.DB_VERSION) throw NewerBackupException()
                if (db.version < FitTrackDatabase.MIN_RESTORABLE_VERSION) throw TooOldBackupException()
                val tables = HashSet<String>()
                db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                    while (c.moveToNext()) tables += c.getString(0)
                }
                if (!tables.containsAll(CORE_TABLES)) throw DamagedBackupException()
                // Same version as this build: it must be the very same schema,
                // or Room would refuse to open it after the swap.
                if (db.version == FitTrackDatabase.DB_VERSION) {
                    val live = liveSchema()
                    if (live != null) {
                        val hash = runCatching {
                            db.rawQuery("SELECT identity_hash FROM room_master_table LIMIT 1", null)
                                .use { c -> if (c.moveToFirst()) c.getString(0) else null }
                        }.getOrNull()
                        if (!tables.containsAll(live.first) || hash != live.second) throw DamagedBackupException()
                    }
                }
                db.rawQuery("PRAGMA quick_check", null).use { c ->
                    if (!c.moveToFirst() || c.getString(0) != "ok") throw DamagedBackupException()
                }
            }
        } finally {
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    /** Table names and Room identity hash of the open database; null if they cannot be read. */
    private fun liveSchema(): Pair<Set<String>, String>? = runCatching {
        val tables = HashSet<String>()
        database.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                "AND name != 'android_metadata'",
            null,
        ).use { c -> while (c.moveToNext()) tables += c.getString(0) }
        val hash = database.query("SELECT identity_hash FROM room_master_table LIMIT 1", null)
            .use { c -> if (c.moveToFirst()) c.getString(0) else null }
        if (hash == null) null else Pair<Set<String>, String>(tables, hash)
    }.getOrNull()

    private fun readCounts(file: File): BackupCounts =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            fun count(sql: String): Int = runCatching {
                db.rawQuery(sql, null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
            }.getOrDefault(0)
            BackupCounts(
                workouts = count("SELECT COUNT(*) FROM workouts WHERE endTime IS NOT NULL"),
                routines = count("SELECT COUNT(*) FROM routines"),
                customExercises = count("SELECT COUNT(*) FROM exercises WHERE isCustom = 1"),
                bodyMetrics = count("SELECT COUNT(*) FROM body_metrics"),
            )
        }.also {
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }

    private fun appVersion(): String = runCatching {
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        @Suppress("DEPRECATION")
        "${info.versionName} (${info.versionCode})"
    }.getOrDefault("")

    private fun deleteWithSidecars(file: File) {
        for (suffix in listOf("", "-wal", "-shm", "-journal")) File(file.path + suffix).delete()
    }

    companion object {
        private const val MAX_FILE_BYTES = 256 * 1024 * 1024
        private val CORE_TABLES = setOf(
            "exercises", "workouts", "workout_exercises", "workout_sets", "routines", "routine_exercises",
        )

        /** "FitTrack-backup-2026-12-06.fittrackbackup" for today. */
        fun suggestedFileName(): String = BackupFile.fileName(LocalDate.now().toString())
    }
}

/** `InputStream.readNBytes` needs API 33; this reads at most [limit] bytes on any version. */
private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    var total = 0
    while (total < limit) {
        val read = read(buffer, 0, minOf(buffer.size, limit - total))
        if (read < 0) break
        out.write(buffer, 0, read)
        total += read
    }
    return out.toByteArray()
}
