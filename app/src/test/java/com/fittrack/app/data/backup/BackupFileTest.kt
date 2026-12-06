package com.fittrack.app.data.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64

class BackupFileTest {

    private val appVersion = 12
    private val minVersion = 3

    /** A stand-in database: the SQLite header with [userVersion] at offset 60. */
    private fun sqliteBytes(userVersion: Int = appVersion, size: Int = 4096): ByteArray {
        val bytes = ByteArray(size)
        "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII).copyInto(bytes)
        bytes[60] = (userVersion ushr 24).toByte()
        bytes[61] = (userVersion ushr 16).toByte()
        bytes[62] = (userVersion ushr 8).toByte()
        bytes[63] = userVersion.toByte()
        return bytes
    }

    private fun envelope(
        platform: String = BackupFile.PLATFORM,
        schemaVersion: Int = appVersion,
        database: ByteArray = sqliteBytes(schemaVersion),
    ) = BackupEnvelope(
        platform = platform,
        appVersion = "1.0 (1)",
        schemaVersion = schemaVersion,
        createdAt = "2026-12-06T15:04:05Z",
        counts = BackupCounts(workouts = 42, routines = 24, customExercises = 3, bodyMetrics = 10),
        settings = mapOf(
            "fittrack_profile/weightUnit" to "lbs",
            "fittrack_profile/rest_default_seconds" to 90L,
            "fittrack_profile/keep_screen_awake" to true,
            "fittrack_profile/weightKg" to 81.5,
        ),
        dataFlags = mapOf("fittrack_catalog/imported_version" to 4L),
        database = database,
    )

    private fun decode(text: String) = BackupFile.decode(text, appVersion, minVersion)

    private inline fun <reified T : BackupException> refused(text: String): T {
        try {
            decode(text)
        } catch (e: BackupException) {
            assertTrue("expected ${T::class.simpleName}, got ${e::class.simpleName}", e is T)
            return e as T
        }
        fail("expected ${T::class.simpleName}, but the file was accepted")
        throw AssertionError()
    }

    /** The encoded file with one top-level field replaced by raw JSON. */
    private fun withField(name: String, rawJson: String): String {
        val text = BackupFile.encode(envelope())
        val pattern = Regex("\"$name\":(\"[^\"]*\"|[0-9]+)")
        assertTrue("field $name not found", pattern.containsMatchIn(text))
        return pattern.replaceFirst(text, Regex.escapeReplacement("\"$name\":$rawJson"))
    }

    @Test
    fun roundTripKeepsEverything() {
        val original = envelope()
        val decoded = decode(BackupFile.encode(original))

        assertEquals("android", decoded.platform)
        assertEquals("1.0 (1)", decoded.appVersion)
        assertEquals(12, decoded.schemaVersion)
        assertEquals("2026-12-06T15:04:05Z", decoded.createdAt)
        assertEquals(original.counts, decoded.counts)
        assertEquals("lbs", decoded.settings["fittrack_profile/weightUnit"])
        assertEquals(90L, decoded.settings["fittrack_profile/rest_default_seconds"])
        assertEquals(true, decoded.settings["fittrack_profile/keep_screen_awake"])
        assertEquals(81.5, decoded.settings["fittrack_profile/weightKg"])
        assertEquals(4L, decoded.dataFlags["fittrack_catalog/imported_version"])
        assertArrayEquals(original.database, decoded.database)
    }

    @Test
    fun fileNameCarriesDateAndExtension() {
        assertEquals("FitTrack-backup-2026-12-06.fittrackbackup", BackupFile.fileName("2026-12-06"))
    }

    @Test
    fun anOlderSchemaThatCanStillMigrateIsAccepted() {
        val decoded = decode(BackupFile.encode(envelope(schemaVersion = 9)))
        assertEquals(9, decoded.schemaVersion)
    }

    @Test
    fun textThatIsNotJsonIsNotABackup() {
        val e = refused<NotABackupException>("Date,Workout Name,Exercise\n2026-12-01,Push,Bench")
        assertEquals("This is not a FitTrack backup file.", e.message)
        refused<NotABackupException>("")
        refused<NotABackupException>("[1,2,3]")
    }

    @Test
    fun jsonFromSomethingElseIsNotABackup() {
        refused<NotABackupException>("""{"hello":"world"}""")
        refused<NotABackupException>(withField("format", "\"other-app-backup\""))
    }

    @Test
    fun aNewerFileFormatAsksForAnUpdate() {
        val e = refused<NewerBackupException>(withField("formatVersion", "2"))
        assertEquals(
            "This backup was made by a newer version of FitTrack. Update the app, then restore it.",
            e.message,
        )
    }

    @Test
    fun anIphoneBackupIsRefusedWithTheCsvHint() {
        val e = refused<OtherPlatformException>(BackupFile.encode(envelope(platform = "ios")))
        assertEquals("ios", e.platform)
        assertEquals(
            "This backup was made on an iPhone and can only be restored there. " +
                "To move workouts between phones, use CSV export and import.",
            e.message,
        )
    }

    @Test
    fun thePlatformIsCheckedBeforeTheSchemaVersion() {
        // An iPhone backup carries its own small schema number (3) and a
        // database this app cannot read; it must be named as an iPhone
        // backup, not as too old or damaged.
        val ios = envelope(platform = "ios", schemaVersion = 2, database = ByteArray(10))
        refused<OtherPlatformException>(BackupFile.encode(ios))
    }

    @Test
    fun aNewerDatabaseAsksForAnUpdate() {
        refused<NewerBackupException>(BackupFile.encode(envelope(schemaVersion = 13)))
    }

    @Test
    fun aDatabaseTooOldToMigrateIsRefused() {
        refused<TooOldBackupException>(BackupFile.encode(envelope(schemaVersion = 2)))
    }

    @Test
    fun brokenBase64IsDamaged() {
        val e = refused<DamagedBackupException>(withField("database", "\"not base64 !!\""))
        assertEquals("This backup file is damaged and cannot be restored.", e.message)
    }

    @Test
    fun aBackupCutShortIsDamagedNotUnknown() {
        val text = BackupFile.encode(envelope())
        // Cut in the middle of the base64 payload: no longer valid JSON.
        refused<DamagedBackupException>(text.take(text.length / 2))
    }

    @Test
    fun bytesThatAreNotSqliteAreDamaged() {
        val junk = Base64.getEncoder().encodeToString(ByteArray(4096) { 7 })
        refused<DamagedBackupException>(withField("database", "\"$junk\""))
        refused<DamagedBackupException>(withField("database", "\"\""))
    }

    @Test
    fun aMissingFieldIsDamaged() {
        val text = BackupFile.encode(envelope())
        refused<DamagedBackupException>(text.replace("\"platform\":\"android\",", ""))
        refused<DamagedBackupException>(text.replace("\"schemaVersion\":12,", ""))
        refused<DamagedBackupException>(text.replace("\"formatVersion\":1,", ""))
    }

    @Test
    fun aDatabaseWhoseVersionDisagreesWithTheEnvelopeIsDamaged() {
        refused<DamagedBackupException>(
            BackupFile.encode(envelope(schemaVersion = 12, database = sqliteBytes(userVersion = 11)))
        )
    }

    @Test
    fun readsTheSqliteHeader() {
        assertTrue(BackupFile.isSqlite(sqliteBytes()))
        assertFalse(BackupFile.isSqlite(ByteArray(4096)))
        assertFalse(BackupFile.isSqlite("SQLite format 3\u0000".toByteArray()))
        assertEquals(12, BackupFile.sqliteUserVersion(sqliteBytes(12)))
        assertEquals(70000, BackupFile.sqliteUserVersion(sqliteBytes(70000)))
        assertEquals(null, BackupFile.sqliteUserVersion(ByteArray(4096)))
    }
}
