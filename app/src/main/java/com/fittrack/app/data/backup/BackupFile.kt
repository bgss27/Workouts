package com.fittrack.app.data.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.Base64

/** Why a picked file cannot be restored. [message] is shown to the user as is. */
sealed class BackupException(message: String) : Exception(message)

class NotABackupException : BackupException("This is not a FitTrack backup file.")

class OtherPlatformException(val platform: String) : BackupException(
    "This backup was made on ${if (platform == "ios") "an iPhone" else "another kind of phone"} and can only be " +
        "restored there. To move workouts between phones, use CSV export and import."
)

class NewerBackupException : BackupException(
    "This backup was made by a newer version of FitTrack. Update the app, then restore it."
)

class TooOldBackupException : BackupException(
    "This backup is from a version of FitTrack that is too old to restore."
)

class DamagedBackupException : BackupException("This backup file is damaged and cannot be restored.")

class UnreadableFileException : BackupException("The file could not be read.")

data class BackupCounts(
    /** Completed workouts only. */
    val workouts: Int = 0,
    val routines: Int = 0,
    val customExercises: Int = 0,
    val bodyMetrics: Int = 0,
)

/**
 * A backup file, decoded. [settings] and [dataFlags] hold String, Boolean,
 * Long or Double values.
 */
class BackupEnvelope(
    val platform: String,
    val appVersion: String,
    val schemaVersion: Int,
    /** ISO-8601 UTC, e.g. "2026-12-06T15:04:05Z". */
    val createdAt: String,
    val counts: BackupCounts,
    /** Whitelisted user preferences, keyed "<prefs file>/<key>". */
    val settings: Map<String, Any>,
    /**
     * One-time data-migration stamps that describe the database in this file
     * (not user settings), so the app neither skips nor repeats them after a
     * restore. Keyed like [settings].
     */
    val dataFlags: Map<String, Any>,
    /** One self-contained SQLite file (no -wal / -shm). */
    val database: ByteArray,
)

/**
 * The `.fittrackbackup` file: UTF-8 JSON with the database as base64. This
 * object is pure (no Android) so the format and every refusal can be unit
 * tested.
 */
object BackupFile {
    const val FORMAT = "fittrack-backup"
    const val FORMAT_VERSION = 1
    const val PLATFORM = "android"
    const val EXTENSION = "fittrackbackup"

    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    /** "FitTrack-backup-2026-12-06.fittrackbackup" */
    fun fileName(isoDate: String): String = "FitTrack-backup-$isoDate.$EXTENSION"

    fun encode(envelope: BackupEnvelope): String = buildJsonObject {
        put("format", FORMAT)
        put("formatVersion", FORMAT_VERSION)
        put("platform", envelope.platform)
        put("appVersion", envelope.appVersion)
        put("schemaVersion", envelope.schemaVersion)
        put("createdAt", envelope.createdAt)
        put("counts", buildJsonObject {
            put("workouts", envelope.counts.workouts)
            put("routines", envelope.counts.routines)
            put("customExercises", envelope.counts.customExercises)
            put("bodyMetrics", envelope.counts.bodyMetrics)
        })
        put("settings", envelope.settings.toJson())
        put("dataFlags", envelope.dataFlags.toJson())
        put("database", Base64.getEncoder().encodeToString(envelope.database))
    }.toString()

    /**
     * Parse and check a picked file. Nothing on the device is touched.
     *
     * @param appSchemaVersion the database version this build writes
     * @param minSchemaVersion the oldest version this build can migrate from
     * @throws BackupException with the reason, worded for the user
     */
    fun decode(text: String, appSchemaVersion: Int, minSchemaVersion: Int): BackupEnvelope {
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject
            // A backup of ours that was cut short (a failed copy or download)
            // no longer parses, but still starts like one.
            ?: throw if (text.take(200).contains("\"$FORMAT\"")) DamagedBackupException() else NotABackupException()
        if (root.string("format") != FORMAT) throw NotABackupException()

        val formatVersion = root.int("formatVersion") ?: throw DamagedBackupException()
        if (formatVersion > FORMAT_VERSION) throw NewerBackupException()
        if (formatVersion < 1) throw DamagedBackupException()

        val platform = root.string("platform") ?: throw DamagedBackupException()
        if (platform != PLATFORM) throw OtherPlatformException(platform)

        val schemaVersion = root.int("schemaVersion") ?: throw DamagedBackupException()
        if (schemaVersion > appSchemaVersion) throw NewerBackupException()
        if (schemaVersion < minSchemaVersion) throw TooOldBackupException()

        val encoded = root.string("database") ?: throw DamagedBackupException()
        val database = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()
            ?: throw DamagedBackupException()
        if (!isSqlite(database)) throw DamagedBackupException()
        // The header must agree with what the envelope claims.
        if (sqliteUserVersion(database) != schemaVersion) throw DamagedBackupException()

        val counts = root["counts"] as? JsonObject
        return BackupEnvelope(
            platform = platform,
            appVersion = root.string("appVersion").orEmpty(),
            schemaVersion = schemaVersion,
            createdAt = root.string("createdAt").orEmpty(),
            counts = BackupCounts(
                workouts = counts?.int("workouts") ?: 0,
                routines = counts?.int("routines") ?: 0,
                customExercises = counts?.int("customExercises") ?: 0,
                bodyMetrics = counts?.int("bodyMetrics") ?: 0,
            ),
            settings = (root["settings"] as? JsonObject).toValueMap(),
            dataFlags = (root["dataFlags"] as? JsonObject).toValueMap(),
            database = database,
        )
    }

    /** True when [bytes] start with the SQLite file header. */
    fun isSqlite(bytes: ByteArray): Boolean =
        bytes.size >= 100 && SQLITE_MAGIC.indices.all { bytes[it] == SQLITE_MAGIC[it] }

    /** `PRAGMA user_version`: a big-endian int at header offset 60. */
    fun sqliteUserVersion(bytes: ByteArray): Int? {
        if (!isSqlite(bytes)) return null
        return ((bytes[60].toInt() and 0xFF) shl 24) or ((bytes[61].toInt() and 0xFF) shl 16) or
            ((bytes[62].toInt() and 0xFF) shl 8) or (bytes[63].toInt() and 0xFF)
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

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
            element.toValue()?.let { out[key] = it }
        }
        return out
    }

    private fun JsonElement.toValue(): Any? {
        if (this is JsonNull || this !is JsonPrimitive) return null
        if (isString) return content
        return booleanOrNull ?: longOrNull ?: doubleOrNull
    }
}
