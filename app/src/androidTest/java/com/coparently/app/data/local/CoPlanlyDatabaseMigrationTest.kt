package com.coparently.app.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneOffset
import java.util.TimeZone

/**
 * Runs the table-rebuilding migrations against a real SQLite database and validates the result
 * against the exported schema, using [MigrationTestHelper].
 *
 * [DatabaseMigrations.MIGRATION_11_12] and [DatabaseMigrations.MIGRATION_12_13] are the only
 * migrations in this project that rebuild a table (drop + recreate) rather than
 * `ALTER TABLE ... ADD COLUMN` — a table rebuild can lose or misalign rows in a way an additive
 * migration cannot, and 12-to-13 additionally *rewrites* every message's send time. Before this
 * test, `MIGRATION_11_12`'s only validation was a single cold launch on the project owner's
 * phone over his real messages: a check that, had it failed, would have failed on his data.
 * `runMigrationsAndValidate`'s `validateDroppedTables` flag validates the rebuilt table against
 * the exported schema byte-for-byte — the same column-name/affinity/notNull/primary-key
 * comparison Room itself runs at app startup — so a mismatch is caught here, on a throwaway
 * test database, instead of there.
 */
@RunWith(AndroidJUnit4::class)
class CoPlanlyDatabaseMigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        CoPlanlyDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    private lateinit var originalZone: TimeZone

    /**
     * `MIGRATION_12_13` reads stored wall clocks in the device's own zone, so the expected
     * instants below are only literals if the zone is one. A fixed offset, not a named zone, so
     * no DST transition can blur what a given wall clock means — and a half-hour one no device
     * or emulator running this suite is plausibly set to, so a test that passes here cannot be
     * passing merely because the forced zone happened to match the machine's own.
     */
    @Before
    fun fixDefaultZone() {
        originalZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.ofHoursMinutes(5, 30)))
    }

    @After
    fun restoreDefaultZone() {
        TimeZone.setDefault(originalZone)
    }

    /**
     * A conversation row written against the v11 schema — including a non-default
     * `unreadCount`, so the migration dropping that column is unambiguous rather than
     * accidentally passing because the value already happened to be zero — must survive the
     * 11-to-12 migration with every carried-over column intact, `unreadCount` gone, and the
     * four new columns at their documented defaults.
     */
    @Test
    fun migrate11To12_preservesConversationRowAndDropsUnreadCount() {
        helper.createDatabase(TEST_DB, VERSION_11).apply {
            execSQL(
                """
                INSERT INTO conversations
                    (id, participantsJson, title, lastMessageId, unreadCount, createdAt, syncedToFirestore)
                VALUES
                    ('conv-1', '["uidA","uidB"]', 'Co-parent', 'msg-1', 7, '2026-08-01T10:00:00', 1)
                """.trimIndent()
            )
            // MigrationTestHelper re-opens the file by name for the next version; the
            // connection used to seed it must be closed first.
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_12,
            true,
            DatabaseMigrations.MIGRATION_11_12
        )

        val cursor = migrated.query("SELECT * FROM conversations")
        assertEquals("exactly one conversation row must survive the rebuild", 1, cursor.count)
        assertTrue(cursor.moveToFirst())

        // Carried-over columns, unchanged.
        assertEquals("conv-1", cursor.getString(cursor.getColumnIndexOrThrow("id")))
        assertEquals(
            "[\"uidA\",\"uidB\"]",
            cursor.getString(cursor.getColumnIndexOrThrow("participantsJson"))
        )
        assertEquals("Co-parent", cursor.getString(cursor.getColumnIndexOrThrow("title")))
        assertEquals("msg-1", cursor.getString(cursor.getColumnIndexOrThrow("lastMessageId")))
        assertEquals(
            "2026-08-01T10:00:00",
            cursor.getString(cursor.getColumnIndexOrThrow("createdAt"))
        )
        assertEquals(1, cursor.getInt(cursor.getColumnIndexOrThrow("syncedToFirestore")))

        // New columns, at their documented post-migration values for a pre-existing row.
        assertEquals("{}", cursor.getString(cursor.getColumnIndexOrThrow("lastReadAtJson")))
        assertEquals("{}", cursor.getString(cursor.getColumnIndexOrThrow("lastDeliveredAtJson")))
        val lastMessageAtMillisIndex = cursor.getColumnIndexOrThrow("lastMessageAtMillis")
        assertTrue(cursor.isNull(lastMessageAtMillisIndex))
        assertEquals(0, cursor.getInt(cursor.getColumnIndexOrThrow("archived")))

        // The dropped column must be gone, not merely nulled out.
        assertEquals(-1, cursor.getColumnIndex("unreadCount"))

        cursor.close()
        migrated.close()
    }

    /**
     * A second, unrelated conversation must not be affected by — or merged with — the first;
     * the rebuild is a straight per-row carry, not something that could conflate rows.
     */
    @Test
    fun migrate11To12_preservesMultipleRowsIndependently() {
        helper.createDatabase(TEST_DB, VERSION_11).apply {
            execSQL(
                """
                INSERT INTO conversations
                    (id, participantsJson, title, lastMessageId, unreadCount, createdAt, syncedToFirestore)
                VALUES
                    ('conv-1', '["uidA","uidB"]', 'Co-parent', 'msg-1', 7, '2026-08-01T10:00:00', 1),
                    ('conv-2', '["uidA","uidC"]', 'Other thread', NULL, 0, '2026-07-15T09:30:00', 0)
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_12,
            true,
            DatabaseMigrations.MIGRATION_11_12
        )

        val cursor = migrated.query("SELECT * FROM conversations ORDER BY id ASC")
        assertEquals(2, cursor.count)

        assertTrue(cursor.moveToFirst())
        assertEquals("conv-1", cursor.getString(cursor.getColumnIndexOrThrow("id")))

        assertTrue(cursor.moveToNext())
        assertEquals("conv-2", cursor.getString(cursor.getColumnIndexOrThrow("id")))
        assertNull(cursor.getString(cursor.getColumnIndexOrThrow("lastMessageId")))
        assertEquals(0, cursor.getInt(cursor.getColumnIndexOrThrow("syncedToFirestore")))
        assertFalse(cursor.isNull(cursor.getColumnIndexOrThrow("lastReadAtJson")))

        cursor.close()
        migrated.close()
    }

    /**
     * Every message must survive 12-to-13 with its send time converted — not defaulted, not
     * dropped — from the wall clock it was stored as to the instant that wall clock named on
     * this device.
     *
     * The three rows cover what `DateTimeFormatter.ISO_LOCAL_DATE_TIME` actually writes: no
     * fraction at whole seconds, and up to nine digits otherwise. A row per format matters
     * because a conversion that only understands one of them would fail on the others.
     */
    @Test
    fun migrate12To13_convertsEveryStoredWallClockToItsInstant() {
        helper.createDatabase(TEST_DB, VERSION_12).apply {
            execSQL(
                """
                INSERT INTO messages
                    (id, conversationId, senderId, senderName, content, timestamp, messageType,
                     attachmentsJson, isRead, replyToMessageId, syncedToFirestore, status)
                VALUES
                    ('msg-1', 'uidA__uidB', 'uidA', 'Anna', 'See you at 5',
                     '2026-08-01T12:00:00', 'TEXT', '[]', 0, NULL, 1, 'SENT'),
                    ('msg-2', 'uidA__uidB', 'uidB', 'Bob', 'On my way',
                     '2026-08-01T12:00:00.123', 'TEXT', '["photo"]', 1, 'msg-1', 0, NULL),
                    ('msg-3', 'uidA__uidB', 'uidA', 'Anna', 'Thanks',
                     '2026-08-01T12:00:00.123456789', 'TEXT', '[]', 0, NULL, 1, 'SENDING')
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_13,
            true,
            DatabaseMigrations.MIGRATION_12_13
        )

        val cursor = migrated.query("SELECT * FROM messages ORDER BY id ASC")
        assertEquals("no message may be lost by the rebuild", 3, cursor.count)

        // 12:00 at UTC+05:30 is 06:30 UTC.
        assertTrue(cursor.moveToFirst())
        assertEquals("msg-1", cursor.getString(cursor.getColumnIndexOrThrow("id")))
        assertEquals(
            NOON_AT_PLUS_FIVE_THIRTY_MILLIS,
            cursor.getLong(cursor.getColumnIndexOrThrow("sentAtMillis"))
        )
        // Every other column carries over untouched.
        assertEquals("uidA__uidB", cursor.getString(cursor.getColumnIndexOrThrow("conversationId")))
        assertEquals("uidA", cursor.getString(cursor.getColumnIndexOrThrow("senderId")))
        assertEquals("Anna", cursor.getString(cursor.getColumnIndexOrThrow("senderName")))
        assertEquals("See you at 5", cursor.getString(cursor.getColumnIndexOrThrow("content")))
        assertEquals("TEXT", cursor.getString(cursor.getColumnIndexOrThrow("messageType")))
        assertEquals("[]", cursor.getString(cursor.getColumnIndexOrThrow("attachmentsJson")))
        assertEquals(0, cursor.getInt(cursor.getColumnIndexOrThrow("isRead")))
        assertNull(cursor.getString(cursor.getColumnIndexOrThrow("replyToMessageId")))
        assertEquals(1, cursor.getInt(cursor.getColumnIndexOrThrow("syncedToFirestore")))
        assertEquals("SENT", cursor.getString(cursor.getColumnIndexOrThrow("status")))

        // Sub-second precision is kept to the millisecond and truncated below it.
        assertTrue(cursor.moveToNext())
        assertEquals("msg-2", cursor.getString(cursor.getColumnIndexOrThrow("id")))
        assertEquals(
            NOON_AT_PLUS_FIVE_THIRTY_MILLIS + 123,
            cursor.getLong(cursor.getColumnIndexOrThrow("sentAtMillis"))
        )
        assertEquals("""["photo"]""", cursor.getString(cursor.getColumnIndexOrThrow("attachmentsJson")))
        assertEquals(1, cursor.getInt(cursor.getColumnIndexOrThrow("isRead")))
        assertEquals("msg-1", cursor.getString(cursor.getColumnIndexOrThrow("replyToMessageId")))
        assertNull("a null status must stay null", cursor.getString(cursor.getColumnIndexOrThrow("status")))

        assertTrue(cursor.moveToNext())
        assertEquals("msg-3", cursor.getString(cursor.getColumnIndexOrThrow("id")))
        assertEquals(
            NOON_AT_PLUS_FIVE_THIRTY_MILLIS + 123,
            cursor.getLong(cursor.getColumnIndexOrThrow("sentAtMillis"))
        )
        assertEquals("SENDING", cursor.getString(cursor.getColumnIndexOrThrow("status")))

        // The naive column is gone, not merely ignored.
        assertEquals(-1, cursor.getColumnIndex("timestamp"))

        cursor.close()
        migrated.close()
    }

    /**
     * An empty `messages` table is the common case for a fresh install that has never chatted,
     * and a rebuild driven by a per-row loop is exactly the shape that can trip over one.
     */
    @Test
    fun migrate12To13_handlesAnEmptyMessagesTable() {
        helper.createDatabase(TEST_DB, VERSION_12).close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_13,
            true,
            DatabaseMigrations.MIGRATION_12_13
        )

        val cursor = migrated.query("SELECT * FROM messages")
        assertEquals(0, cursor.count)

        cursor.close()
        migrated.close()
    }

    /**
     * A pre-existing `child_info` row must survive 13-to-14 with `allergiesJson` untouched — the
     * migration is purely additive and never reads or rewrites that column — and the new
     * `medicalProfileJson` column defaulted to `{}`.
     */
    @Test
    fun migration13To14_keepsChildInfoAndDefaultsTheNewColumns() {
        val db = helper.createDatabase(TEST_DB, 13)
        db.execSQL(
            """
            INSERT INTO child_info
                (id, childName, dateOfBirth, medicationsJson, activitiesJson, allergiesJson,
                 medicalNotes, emergencyContactsJson, schoolInfoJson, createdAt, updatedAt,
                 createdByFirebaseUid, lastModifiedBy, syncedToFirestore)
            VALUES ('c1', 'Anya', NULL, '[]', '[]', '["peanuts"]', NULL, '[]', NULL,
                    '2026-08-01T09:00:00', '2026-08-01T09:00:00', 'uid-1', 'uid-1', 1)
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, 14, true, DatabaseMigrations.MIGRATION_13_14
        )

        migrated.query("SELECT childName, allergiesJson, medicalProfileJson FROM child_info").use {
            assertTrue(it.moveToFirst())
            assertEquals("Anya", it.getString(0))
            // The pre-existing allergy survives: MedicalProfile deliberately does not absorb it,
            // so this column is never read or rewritten by the migration.
            assertEquals("[\"peanuts\"]", it.getString(1))
            assertEquals("{}", it.getString(2))
        }
    }

    /**
     * `medical_records`, `allergies`, `grades` and `school_events` were never reachable — no
     * repository binding ever wrote to them — and 13-to-14 drops all four outright.
     */
    @Test
    fun migration13To14_dropsTheSubsystemThatNeverRan() {
        val db = helper.createDatabase(TEST_DB, 13)
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, 14, true, DatabaseMigrations.MIGRATION_13_14
        )

        for (table in listOf("medical_records", "allergies", "grades", "school_events")) {
            migrated.query(
                "SELECT name FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table)
            ).use {
                assertFalse("$table survived the migration", it.moveToFirst())
            }
        }
    }

    /**
     * 14-to-15 adds the first-run marker, and adds nothing else.
     *
     * Null on every existing row is the correct starting state rather than an oversight:
     * `OnboardingState` treats an account that already carries a name and a child as complete
     * by evidence, so a long-standing installation upgrading with a null marker is never handed
     * a questionnaire about data it already holds. An empty string would be a different value
     * with the same intent, which is why this asserts null specifically.
     */
    @Test
    @Ignore("CQ-1: needs app/schemas/15 .json, which do not exist and cannot be regenerated. Never passed anywhere — written against schemas that were already gone.")
    fun migration14To15_addsTheOnboardingMarkerAsNull() {
        val db = helper.createDatabase(TEST_DB, VERSION_14)
        db.execSQL(
            """
            INSERT INTO users (id, email, name, role, colorCode, googleCalendarSyncEnabled,
                               allergiesJson, medicalProfileJson)
            VALUES ('u1', 'a@example.com', 'Olya', 'mom', '#FF4081', 0, '[]', '{}')
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, VERSION_15, true, DatabaseMigrations.MIGRATION_14_15
        )

        migrated.query("SELECT name, onboardingCompletedAt FROM users").use {
            assertTrue(it.moveToFirst())
            assertEquals("Olya", it.getString(0))
            assertTrue("the marker must start null, not empty", it.isNull(1))
        }
    }

    /**
     * 15-to-16 mirrors the pair's one-off day swaps, and touches nothing else.
     *
     * The stored pattern is asserted alongside the new column because this table is the one a
     * separated parent's whole calendar is drawn from: a migration that quietly altered
     * `momDaysPattern` or `startDate` would hand the child to the wrong parent on every screen,
     * with nothing failing anywhere.
     */
    @Test
    @Ignore("CQ-1: needs app/schemas/15 and 16 .json, which do not exist and cannot be regenerated. Never passed anywhere — written against schemas that were already gone.")
    fun migration15To16_addsTheSwapMirrorAsNull() {
        val db = helper.createDatabase(TEST_DB, VERSION_15)
        db.execSQL(
            """
            INSERT INTO custody_models (id, modelType, patternDays, momDaysPattern, startDate,
                                        isActive, repeatYearly, createdAt, lastModifiedAt)
            VALUES ('pair-1', 'week_on_week_off', 14, '[0,1,2,3,4,5,6]', '2026-08-31',
                    1, 1, '2026-08-01T09:00:00', '2026-08-20T18:30:00')
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, VERSION_16, true, DatabaseMigrations.MIGRATION_15_16
        )

        migrated.query(
            "SELECT momDaysPattern, startDate, lastModifiedAt, dayOverridesJson FROM custody_models"
        ).use {
            assertTrue(it.moveToFirst())
            assertEquals("[0,1,2,3,4,5,6]", it.getString(0))
            assertEquals("2026-08-31", it.getString(1))
            assertEquals("2026-08-20T18:30:00", it.getString(2))
            assertTrue("the swap mirror must start null, not empty", it.isNull(3))
        }
    }

    /**
     * 16-to-17 records whether an event is waiting on the other parent, and rewrites nothing.
     *
     * The default is asserted rather than the column's mere existence. `NOT_REQUIRED` on every
     * existing row is the whole backward story: every event written before this column was
     * created without an acceptance step, and anything marked pending is removed from every
     * calendar view with nobody able to give it back — a migration that defaulted the other way
     * would empty a long-standing user's calendar in one launch.
     */
    @Test
    @Ignore("CQ-1: needs app/schemas/16 and 17 .json, which do not exist and cannot be regenerated. Never passed anywhere — written against schemas that were already gone.")
    fun migration16To17_leavesEveryExistingEventNotRequiringAcceptance() {
        val db = helper.createDatabase(TEST_DB, VERSION_16)
        db.execSQL(
            """
            INSERT INTO events (id, title, startDateTime, eventType, parentOwner, isRecurring,
                                createdAt, updatedAt, syncedToFirestore, sharedWithJson,
                                permissions, isPrivate)
            VALUES ('e1', 'Football', '2026-09-01T16:00:00', 'training', 'dad', 0,
                    '2026-08-01T09:00:00', '2026-08-01T09:00:00', 1, '["uid-dad"]',
                    'read_write', 0)
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, VERSION_17, true, DatabaseMigrations.MIGRATION_16_17
        )

        migrated.query(
            "SELECT title, sharedWithJson, acceptance, acceptedBy, acceptedAt FROM events"
        ).use {
            assertTrue(it.moveToFirst())
            assertEquals("Football", it.getString(0))
            assertEquals("[\"uid-dad\"]", it.getString(1))
            assertEquals("NOT_REQUIRED", it.getString(2))
            assertTrue("nobody has answered an event nobody was asked about", it.isNull(3))
            assertTrue(it.isNull(4))
        }
    }

    /**
     * 17-to-18 carries the payload behind an announced change, and touches no existing message.
     *
     * Null on every existing row is right: they are all ordinary messages, and `ChatMappers`
     * renders a null payload as the message's own text.
     */
    @Test
    @Ignore("CQ-1: needs app/schemas/17 and 18 .json, which do not exist and cannot be regenerated. Never passed anywhere — written against schemas that were already gone.")
    fun migration17To18_addsTheActivityPayloadAsNull() {
        val db = helper.createDatabase(TEST_DB, VERSION_17)
        db.execSQL(
            """
            INSERT INTO messages (id, conversationId, senderId, senderName, content,
                                  sentAtMillis, messageType, attachmentsJson, isRead,
                                  syncedToFirestore, status)
            VALUES ('m1', 'c1', 'uid-mom', 'Olya', 'hello', 1785565800000, 'TEXT', '[]', 0, 1,
                    'SENT')
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, VERSION_18, true, DatabaseMigrations.MIGRATION_17_18
        )

        migrated.query("SELECT content, sentAtMillis, activityJson FROM messages").use {
            assertTrue(it.moveToFirst())
            assertEquals("hello", it.getString(0))
            assertEquals(1_785_565_800_000L, it.getLong(1))
            assertTrue("an ordinary message carries no payload", it.isNull(2))
        }
    }

    /**
     * 18-to-19 marks an event as one the co-parent is expected at, and marks nothing existing.
     *
     * False on every existing row is not merely the safe default but the true one: the flag is
     * set when an event is created, and none of these were. The opposite default would put an
     * exclamation mark on every event the app has ever stored.
     */
    @Test
    @Ignore("CQ-1: needs app/schemas/18 and 19 .json, which do not exist and cannot be regenerated. Never passed anywhere — written against schemas that were already gone.")
    fun migration18To19_leavesEveryExistingEventUnmarked() {
        val db = helper.createDatabase(TEST_DB, VERSION_18)
        db.execSQL(
            """
            INSERT INTO events (id, title, startDateTime, eventType, parentOwner, isRecurring,
                                createdAt, updatedAt, syncedToFirestore, sharedWithJson,
                                permissions, isPrivate, acceptance)
            VALUES ('e1', 'Football', '2026-09-01T16:00:00', 'training', 'dad', 0,
                    '2026-08-01T09:00:00', '2026-08-01T09:00:00', 1, '["uid-dad"]',
                    'read_write', 0, 'NOT_REQUIRED')
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, VERSION_19, true, DatabaseMigrations.MIGRATION_18_19
        )

        migrated.query("SELECT title, acceptance, isImportant FROM events").use {
            assertTrue(it.moveToFirst())
            assertEquals("Football", it.getString(0))
            assertEquals("NOT_REQUIRED", it.getString(1))
            assertEquals("an event created before the flag existed was never marked", 0, it.getInt(2))
        }
    }

    /**
     * 19-to-20 gives a child record somewhere to keep photographs, and touches nothing existing.
     *
     * `[]` on every existing row is the true answer, not merely the safe one: there was nowhere
     * to put a photograph until now. The column is `NOT NULL`, so a row that came through with a
     * literal null would fail the insert rather than reach a screen — which is why the default
     * is asserted rather than assumed.
     */
    @Test
    @Ignore("CQ-1: needs app/schemas/19 and 20 .json, which do not exist and cannot be regenerated. Never passed anywhere — written against schemas that were already gone.")
    fun migration19To20_givesEveryExistingChildAnEmptyPhotoList() {
        val db = helper.createDatabase(TEST_DB, VERSION_19)
        db.execSQL(
            """
            INSERT INTO child_info (id, childName, medicationsJson, activitiesJson, allergiesJson,
                                    emergencyContactsJson, medicalProfileJson, createdAt,
                                    updatedAt, syncedToFirestore)
            VALUES ('c1', 'Ema', '[]', '[]', '["pollen"]', '[]', '{}',
                    '2026-08-01T09:00:00', '2026-08-01T09:00:00', 1)
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, VERSION_20, true, DatabaseMigrations.MIGRATION_19_20
        )

        migrated.query("SELECT childName, allergiesJson, medicalPhotosJson FROM child_info").use {
            assertTrue(it.moveToFirst())
            assertEquals("Ema", it.getString(0))
            assertEquals("[\"pollen\"]", it.getString(1))
            assertEquals("a child on record before this column had no photographs", "[]", it.getString(2))
        }
    }

    /**
     * 20-to-21 gives a child record somewhere to keep guest grants, and lets nobody in.
     *
     * `{}` on every existing row is the true answer: there was no way to grant access until now.
     * The column is `NOT NULL`, so this asserts the default rather than assuming it — a row that
     * arrived with a literal null would fail an insert rather than reach a screen, but a wrong
     * default here would be a record the rules read as having a guest.
     */
    @Test
    @Ignore("CQ-1: needs app/schemas/20 and 21 .json, which do not exist and cannot be regenerated. Never passed anywhere — written against schemas that were already gone.")
    fun migration20To21_letsNobodyIntoAnExistingChildRecord() {
        val db = helper.createDatabase(TEST_DB, VERSION_20)
        db.execSQL(
            """
            INSERT INTO child_info (id, childName, medicationsJson, activitiesJson, allergiesJson,
                                    emergencyContactsJson, medicalProfileJson, medicalPhotosJson,
                                    createdAt, updatedAt, syncedToFirestore)
            VALUES ('c1', 'Ema', '[]', '[]', '["pollen"]', '[]', '{}', '[]',
                    '2026-08-01T09:00:00', '2026-08-01T09:00:00', 1)
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, VERSION_21, true, DatabaseMigrations.MIGRATION_20_21
        )

        migrated.query("SELECT childName, medicalPhotosJson, guestsJson FROM child_info").use {
            assertTrue(it.moveToFirst())
            assertEquals("Ema", it.getString(0))
            assertEquals("[]", it.getString(1))
            assertEquals("a record from before guests existed has let nobody in", "{}", it.getString(2))
        }
    }

    /**
     * 24-to-25 gives events and expenses somewhere to record a deletion, and declares every
     * existing row alive.
     *
     * Null on every migrated row is the true answer, not merely a convenient default: a row that
     * is in the table is a row nobody deleted. It is asserted rather than assumed because the
     * column is read by every query in both DAOs — a row that came out of this migration with a
     * non-null `deletedAtMillis` would not throw, it would simply stop appearing on the
     * calendar, which is the failure mode hardest to notice and hardest to attribute.
     */
    @Test
    @Ignore("CQ-1: needs app/schemas/24 and 25 .json, which do not exist and cannot be regenerated. Never passed anywhere — written against schemas that were already gone.")
    fun migration24To25_leavesEveryExistingRowAlive() {
        val db = helper.createDatabase(TEST_DB, VERSION_24)
        db.execSQL(
            """
            INSERT INTO events (id, title, startDateTime, eventType, parentOwner, isRecurring,
                                createdAt, updatedAt, syncedToFirestore, sharedWithJson,
                                permissions, isPrivate, acceptance, isImportant)
            VALUES ('e1', 'Handover', '2026-08-01T17:00:00', 'custody', 'mom', 0,
                    '2026-07-01T09:00:00', '2026-07-01T09:00:00', 1, '[]',
                    'read_write', 0, 'NOT_REQUIRED', 0)
            """.trimIndent()
        )
        db.execSQL(
            """
            INSERT INTO expenses (id, title, amount, currency, category, paidBy,
                                  splitBetweenJson, date, createdAt, syncedToFirestore)
            VALUES ('x1', 'Shoes', 1200.0, 'CZK', 'CLOTHING', 'mom',
                    '[]', '2026-08-01', '2026-08-01T09:00:00', 1)
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, VERSION_25, true, DatabaseMigrations.MIGRATION_24_25
        )

        migrated.query("SELECT title, deletedAtMillis FROM events").use {
            assertTrue(it.moveToFirst())
            assertEquals("Handover", it.getString(0))
            assertTrue("an event that exists is an event nobody deleted", it.isNull(1))
        }
        migrated.query("SELECT title, deletedAtMillis FROM expenses").use {
            assertTrue(it.moveToFirst())
            assertEquals("Shoes", it.getString(0))
            assertTrue("an expense that exists is an expense nobody deleted", it.isNull(1))
        }
    }

    /**
     * 33-to-34 adds `parenting_plan_entries` (MON-5) and touches nothing that already exists.
     *
     * The migration only creates a table, so the row worth carrying across is one it must *not*
     * disturb: the parent's own `users` row, country included. Past that, three things are
     * asserted rather than assumed. The new table starts empty — a pair with no plan has no row,
     * and a seeded one would read as an answer nobody gave. It takes both halves of one family,
     * one per author. And the composite key `(familyId, authorUid)` really is the key: a second
     * row for the same author in the same family is refused, which is what keeps the signed-in
     * parent's half from ever being confused with the co-parent's mirrored one.
     * `runMigrationsAndValidate` checks the table's shape against `34.json` on top of this.
     */
    @Test
    fun migration33To34_addsAnEmptyPlanTableAndKeepsTheParent() {
        val db = helper.createDatabase(TEST_DB, VERSION_33)
        db.execSQL(
            """
            INSERT INTO users (id, email, name, role, colorCode, googleCalendarSyncEnabled,
                               partnerIdsJson, allergiesJson, medicalProfileJson, countryCode)
            VALUES ('u1', 'a@example.com', 'Anna', 'mom', '#FF4081', 0, '["u2"]', '[]', '{}', 'SK')
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB, VERSION_34, true, DatabaseMigrations.MIGRATION_33_34
        )

        migrated.query("SELECT name, partnerIdsJson, countryCode FROM users").use {
            assertTrue(it.moveToFirst())
            assertEquals("Anna", it.getString(0))
            assertEquals("[\"u2\"]", it.getString(1))
            assertEquals("SK", it.getString(2))
        }
        migrated.query("SELECT COUNT(*) FROM parenting_plan_entries").use {
            assertTrue(it.moveToFirst())
            assertEquals("a pair with no plan has no row", 0, it.getInt(0))
        }

        migrated.execSQL(
            """
            INSERT INTO parenting_plan_entries (familyId, authorUid, catalogueVersion, answersJson,
                                                agreedToJson, updatedAtMillis, syncedToFirestore)
            VALUES ('u1_u2', 'u1', 1, '{"q1":"Alternate weeks"}', '{}', 1785578400000, 0),
                   ('u1_u2', 'u2', 1, '{"q1":"Alternate weeks"}', '{"q1":"Alternate weeks"}',
                    1785578400000, 1)
            """.trimIndent()
        )
        migrated.execSQL(
            """
            INSERT OR IGNORE INTO parenting_plan_entries (familyId, authorUid, catalogueVersion,
                                                          answersJson, agreedToJson,
                                                          updatedAtMillis, syncedToFirestore)
            VALUES ('u1_u2', 'u1', 1, '{"q1":"Every weekend"}', '{}', 1785578500000, 0)
            """.trimIndent()
        )
        migrated.query(
            "SELECT authorUid, answersJson FROM parenting_plan_entries ORDER BY authorUid"
        ).use {
            assertEquals("one row per parent per family", 2, it.count)
            assertTrue(it.moveToFirst())
            assertEquals("u1", it.getString(0))
            assertEquals(
                "a second row for the same author is refused by the composite key",
                "{\"q1\":\"Alternate weeks\"}",
                it.getString(1)
            )
        }
    }

    /**
     * 34-to-35 adds a parent's holiday region (MON-13, regional half) and gives every existing
     * row none.
     *
     * Null is the whole point: it is "nationwide", which is what every account was drawing
     * before the column existed, so a German parent's calendar is unchanged until they name a
     * Land. The country beside it must survive untouched.
     *
     * Both this test and the next start from 34 and validate at 36: the build exports only the
     * current version's schema, and 35 was never current on a commit the Regenerate workflow ran
     * on, so there is no `35.json` to validate against or create from. Chaining through 35 still
     * runs both migrations; what it cannot do is check 35's shape on its own.
     */
    @Test
    fun migration34To35_givesEveryExistingParentNoRegion() {
        val db = helper.createDatabase(TEST_DB, VERSION_34)
        db.execSQL(
            """
            INSERT INTO users (id, email, name, role, colorCode, googleCalendarSyncEnabled,
                               partnerIdsJson, allergiesJson, medicalProfileJson, countryCode)
            VALUES ('u1', 'a@example.com', 'Anna', 'mom', '#FF4081', 0, '[]', '[]', '{}', 'DE')
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_36,
            true,
            DatabaseMigrations.MIGRATION_34_35,
            DatabaseMigrations.MIGRATION_35_36
        )

        migrated.query("SELECT countryCode, regionCode FROM users").use {
            assertTrue(it.moveToFirst())
            assertEquals("DE", it.getString(0))
            assertTrue("an existing parent draws the nationwide calendar", it.isNull(1))
        }
    }

    /**
     * 35-to-36 adds contact windows to the custody pattern (MON-6b) and gives every existing
     * pattern none.
     *
     * The pattern itself must come through untouched — a window sits on top of the whole days
     * and never replaces them — and the new column must be null rather than `[]`, which is what
     * keeps a row with no windows byte-identical to the mirror's own output.
     */
    @Test
    fun migration35To36_keepsThePatternAndAddsNoWindows() {
        val db = helper.createDatabase(TEST_DB, VERSION_34)
        db.execSQL(
            """
            INSERT INTO custody_models (id, modelType, patternDays, momDaysPattern, startDate,
                                        isActive, repeatYearly, createdAt, lastModifiedAt,
                                        lastModifiedAtMillis, dayOverridesJson)
            VALUES ('m1', 'every_other_weekend', 14, '[0,1,2,3,4,7,8,9,10,11,12,13]',
                    '2026-08-03', 1, 1, '2026-08-01T09:00:00', '', 1785578400000, NULL)
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_36,
            true,
            DatabaseMigrations.MIGRATION_34_35,
            DatabaseMigrations.MIGRATION_35_36
        )

        migrated.query("SELECT momDaysPattern, contactWindowsJson FROM custody_models").use {
            assertTrue(it.moveToFirst())
            assertEquals("[0,1,2,3,4,7,8,9,10,11,12,13]", it.getString(0))
            assertTrue("an existing pattern has no contact windows", it.isNull(1))
        }
    }

    /**
     * 36-to-37 adds the outbox for event revisions (MON-4) and leaves every event alone.
     *
     * The history starts on the day this ships: nothing is backfilled, because a "created"
     * revision minted from today's state would be a record of the upgrade dated as the parent's.
     * So an existing event must come through untouched and the new table must be empty — and
     * usable, which is what the insert at the end proves.
     */
    @Test
    fun migration36To37_addsAnEmptyRevisionOutbox() {
        val db = helper.createDatabase(TEST_DB, VERSION_36)
        db.execSQL(
            """
            INSERT INTO custody_models (id, modelType, patternDays, momDaysPattern, startDate,
                                        isActive, repeatYearly, createdAt, lastModifiedAt,
                                        lastModifiedAtMillis, dayOverridesJson, contactWindowsJson)
            VALUES ('m1', 'week_on_week_off', 14, '[0,1,2,3,4,5,6]',
                    '2026-08-03', 1, 1, '2026-08-01T09:00:00', '', 1785578400000, NULL, NULL)
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_37,
            true,
            DatabaseMigrations.MIGRATION_36_37
        )

        migrated.query("SELECT momDaysPattern FROM custody_models").use {
            assertTrue(it.moveToFirst())
            assertEquals("[0,1,2,3,4,5,6]", it.getString(0))
        }
        migrated.query("SELECT COUNT(*) FROM event_version_outbox").use {
            assertTrue(it.moveToFirst())
            assertEquals("nothing is backfilled", 0, it.getInt(0))
        }
        migrated.execSQL(
            """
            INSERT INTO event_version_outbox (id, eventId, kind, editorUid, deviceTimeMillis,
                                              snapshotJson, audienceJson, familyId, attempts)
            VALUES ('v1', 'e1', 'created', 'alice', 1787000000000, '{}', '[]', NULL, 0)
            """.trimIndent()
        )
        migrated.query("SELECT kind, familyId FROM event_version_outbox").use {
            assertTrue(it.moveToFirst())
            assertEquals("created", it.getString(0))
            assertTrue("an unshared event's revision has no family", it.isNull(1))
        }
    }

    /**
     * 37-to-38 adds seasonal layers to the custody pattern (MON-14) and gives every existing
     * pattern none.
     *
     * The pattern and its contact windows must come through untouched, and the new column must be
     * null rather than `[]`, which keeps a row with no layers byte-identical to the mirror's own
     * output. Needs `38.json`, which the Regenerate workflow exports (`.github/regenerate-request`).
     */
    @Test
    fun migration37To38_keepsThePatternAndAddsNoLayers() {
        val db = helper.createDatabase(TEST_DB, VERSION_37)
        db.execSQL(
            """
            INSERT INTO custody_models (id, modelType, patternDays, momDaysPattern, startDate,
                                        isActive, repeatYearly, createdAt, lastModifiedAt,
                                        lastModifiedAtMillis, dayOverridesJson, contactWindowsJson)
            VALUES ('m1', 'week_on_week_off', 14, '[0,1,2,3,4,5,6]',
                    '2026-08-03', 1, 1, '2026-08-01T09:00:00', '', 1785578400000, NULL,
                    '["2|15:00|19:00|dad"]')
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_38,
            true,
            DatabaseMigrations.MIGRATION_37_38
        )

        migrated.query("SELECT momDaysPattern, contactWindowsJson, seasonalLayersJson FROM custody_models").use {
            assertTrue(it.moveToFirst())
            assertEquals("[0,1,2,3,4,5,6]", it.getString(0))
            assertEquals("[\"2|15:00|19:00|dad\"]", it.getString(1))
            assertTrue("an existing pattern has no seasonal layers", it.isNull(2))
        }
    }

    /**
     * 38-to-39 dates every event by an instant (MON-4): `updatedAtMillis` is backfilled from the
     * stored `updatedAt` wall clock, read in this device's zone — the forced UTC+05:30 above —
     * because every row `ConflictResolver` will ever compare was written on this device.
     *
     * The wall clock itself must survive untouched (the app still displays it), and a value that
     * cannot be read must land on the epoch, where it loses every comparison, rather than fail the
     * upgrade. Needs `39.json`, which the Regenerate workflow exports (`.github/regenerate-request`).
     */
    @Test
    fun migration38To39_datesEveryEventByItsInstant() {
        val db = helper.createDatabase(TEST_DB, VERSION_38)
        listOf("e1" to "2026-08-01T12:00:00", "e2" to "not a date").forEach { (id, updatedAt) ->
            db.execSQL(
                """
                INSERT INTO events (id, title, startDateTime, eventType, parentOwner, isRecurring,
                                    createdAt, updatedAt, syncedToFirestore, sharedWithJson,
                                    permissions, isPrivate, acceptance, isImportant, forMembersJson)
                VALUES (?, 'Pickup', '2026-08-02T15:00:00', 'pickup', 'mom', 0,
                        '2026-08-01T09:00:00', ?, 0, '[]', 'read_write', 0, 'NOT_REQUIRED', 0, '[]')
                """.trimIndent(),
                arrayOf<Any>(id, updatedAt)
            )
        }
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_39,
            true,
            DatabaseMigrations.MIGRATION_38_39
        )

        migrated.query("SELECT id, updatedAt, updatedAtMillis FROM events ORDER BY id").use {
            assertTrue(it.moveToFirst())
            assertEquals("e1", it.getString(0))
            assertEquals("the displayed wall clock is kept", "2026-08-01T12:00:00", it.getString(1))
            assertEquals(NOON_AT_PLUS_FIVE_THIRTY_MILLIS, it.getLong(2))
            assertTrue(it.moveToNext())
            assertEquals("e2", it.getString(0))
            assertEquals("an unreadable value lands on the epoch", 0L, it.getLong(2))
        }
    }

    /**
     * 39-to-40 dates every child and pet record by an instant (the MON-4 finding), exactly as
     * 38-to-39 dated events: `updatedAtMillis` is the stored wall clock read in this device's
     * zone — the forced UTC+05:30 above — the wall clock itself is kept for display, and an
     * unreadable value lands on the epoch. Needs `40.json`, which the Regenerate workflow exports.
     */
    @Test
    fun migration39To40_datesEveryChildAndPetByItsInstant() {
        val db = helper.createDatabase(TEST_DB, VERSION_39)
        listOf("c1" to "2026-08-01T12:00:00", "c2" to "not a date").forEach { (id, updatedAt) ->
            db.execSQL(
                """
                INSERT INTO child_info (id, childName, medicationsJson, activitiesJson, allergiesJson,
                                        emergencyContactsJson, medicalProfileJson, medicalPhotosJson,
                                        guestsJson, createdAt, updatedAt, syncedToFirestore)
                VALUES (?, 'Ema', '[]', '[]', '[]', '[]', '{}', '[]', '{}',
                        '2026-08-01T09:00:00', ?, 0)
                """.trimIndent(),
                arrayOf<Any>(id, updatedAt)
            )
        }
        db.execSQL(
            """
            INSERT INTO pets (id, name, species, medicationsJson, vaccinationsJson, photosJson,
                              createdAt, updatedAt, syncedToFirestore)
            VALUES ('p1', 'Rex', 'DOG', '[]', '[]', '[]', '2026-08-01T09:00:00',
                    '2026-08-01T12:00:00', 0)
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_40,
            true,
            DatabaseMigrations.MIGRATION_39_40
        )

        migrated.query("SELECT id, updatedAt, updatedAtMillis FROM child_info ORDER BY id").use {
            assertTrue(it.moveToFirst())
            assertEquals("c1", it.getString(0))
            assertEquals("the displayed wall clock is kept", "2026-08-01T12:00:00", it.getString(1))
            assertEquals(NOON_AT_PLUS_FIVE_THIRTY_MILLIS, it.getLong(2))
            assertTrue(it.moveToNext())
            assertEquals("c2", it.getString(0))
            assertEquals("an unreadable value lands on the epoch", 0L, it.getLong(2))
        }
        migrated.query("SELECT updatedAt, updatedAtMillis FROM pets").use {
            assertTrue(it.moveToFirst())
            assertEquals("2026-08-01T12:00:00", it.getString(0))
            assertEquals(NOON_AT_PLUS_FIVE_THIRTY_MILLIS, it.getLong(1))
        }
    }

    /**
     * 40-to-41 adds the private journal (MON-22): a new, empty table, and nothing else moves. The
     * insert at the end proves the table Room validated is the one the app writes — an author, an
     * optional family, the day it is about as ISO text, the text and two epoch-millis times — with
     * no outbox column, because nothing in it is ever uploaded. Needs `41.json`, which the
     * Regenerate workflow exports.
     */
    @Test
    fun migration40To41_addsAnEmptyJournal() {
        val db = helper.createDatabase(TEST_DB, VERSION_40)
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_41,
            true,
            DatabaseMigrations.MIGRATION_40_41
        )

        migrated.query("SELECT COUNT(*) FROM journal_entries").use {
            assertTrue(it.moveToFirst())
            assertEquals("nothing is backfilled", 0, it.getInt(0))
        }
        migrated.execSQL(
            """
            INSERT INTO journal_entries (id, createdByFirebaseUid, familyId, entryDate, text,
                                         createdAtMillis, updatedAtMillis)
            VALUES ('j1', 'alice', NULL, '2026-09-01', 'Late pickup', 1787000000000, 1787000000000)
            """.trimIndent()
        )
        migrated.query("SELECT entryDate, familyId FROM journal_entries").use {
            assertTrue(it.moveToFirst())
            assertEquals("2026-09-01", it.getString(0))
            assertTrue("an entry written while unpaired has no family", it.isNull(1))
        }
    }

    /**
     * 41-to-42 adds each child's own custody schedule (FAM-4) and gives every existing pattern
     * none: the pattern, its windows and its layers come through untouched, and the new column is
     * null rather than `[]`, which keeps a row with no overrides byte-identical to the mirror's own
     * output. Needs `42.json`, which the Regenerate workflow exports (`.github/regenerate-request`).
     */
    @Test
    fun migration41To42_keepsThePatternAndAddsNoChildSchedules() {
        val db = helper.createDatabase(TEST_DB, VERSION_41)
        db.execSQL(
            """
            INSERT INTO custody_models (id, modelType, patternDays, momDaysPattern, startDate,
                                        isActive, repeatYearly, createdAt, lastModifiedAt,
                                        lastModifiedAtMillis, dayOverridesJson, contactWindowsJson,
                                        seasonalLayersJson)
            VALUES ('m1', 'week_on_week_off', 14, '[0,1,2,3,4,5,6]',
                    '2026-08-03', 1, 1, '2026-08-01T09:00:00', '', 1785578400000, NULL,
                    '["2|15:00|19:00|dad"]', NULL)
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_42,
            true,
            DatabaseMigrations.MIGRATION_41_42
        )

        migrated.query("SELECT momDaysPattern, contactWindowsJson, childOverridesJson FROM custody_models").use {
            assertTrue(it.moveToFirst())
            assertEquals("[0,1,2,3,4,5,6]", it.getString(0))
            assertEquals("[\"2|15:00|19:00|dad\"]", it.getString(1))
            assertTrue("every child keeps following the family schedule", it.isNull(2))
        }
    }

    /**
     * 42-to-43 adds the vault index cache (MON-23): a new, empty table, and nothing else moves. It
     * is filled from the next server answer, so nothing is backfilled. The inserts at the end prove
     * the table Room validated is the one the cache writes — the index fields, a family to scope
     * every read, and a nullable tombstone time — with no outbox column, because nothing in it is
     * ever uploaded. Needs `43.json`, which the Regenerate workflow exports
     * (`.github/regenerate-request`).
     */
    @Test
    fun migration42To43_addsAnEmptyVaultCache() {
        val db = helper.createDatabase(TEST_DB, VERSION_42)
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_43,
            true,
            DatabaseMigrations.MIGRATION_42_43
        )

        migrated.query("SELECT COUNT(*) FROM family_documents_cache").use {
            assertTrue(it.moveToFirst())
            assertEquals("nothing is backfilled", 0, it.getInt(0))
        }
        migrated.execSQL(
            """
            INSERT INTO family_documents_cache (id, familyId, createdByFirebaseUid, title, category,
                                                fileName, storagePath, contentType, sizeBytes, sha256,
                                                createdAtMillis, deletedAtMillis)
            VALUES ('d1', 'alice__bob', 'alice', 'Custody order', 'court_order', 'order.pdf',
                    'family_documents/alice__bob/d1/order.pdf', 'application/pdf', 12345,
                    'aaaa', 1787000000000, NULL),
                   ('d2', 'alice__bob', 'bob', 'Old letter', 'school', 'letter.pdf',
                    'family_documents/alice__bob/d2/letter.pdf', 'application/pdf', 10,
                    'bbbb', 1787000000000, 1788000000000)
            """.trimIndent()
        )
        migrated.query(
            "SELECT id FROM family_documents_cache WHERE familyId = 'alice__bob' AND deletedAtMillis IS NULL"
        ).use {
            assertTrue(it.moveToFirst())
            assertEquals("a tombstoned row is kept but not live", "d1", it.getString(0))
            assertEquals(1, it.count)
        }
    }

    /**
     * 43-to-44 erases the parent's own health data and adds the child-health consent (GDPR). A
     * profile holding allergies and a medical profile comes out with both at their empty values,
     * every other column intact, and the two consent columns null — "never asked", so the medical
     * sections lock until the parent agrees. The update at the end proves the consent columns are
     * the ones the app writes. Needs `44.json`, which the Regenerate workflow exports
     * (`.github/regenerate-request`).
     */
    @Test
    fun migration43To44_erasesTheParentsHealthDataAndAddsNoConsent() {
        val db = helper.createDatabase(TEST_DB, VERSION_43)
        db.execSQL(
            """
            INSERT INTO users (id, email, name, role, colorCode, profilePhotoUrl,
                               googleCalendarSyncEnabled, googleCalendarId, partnerId,
                               partnerIdsJson, fcmToken, dateOfBirth, phone, allergiesJson,
                               medicalProfileJson, onboardingCompletedAt, caresForKinds,
                               countryCode, regionCode)
            VALUES ('alice', 'alice@example.com', 'Alice', 'mom', '#FF4081', NULL, 0, NULL, 'bob',
                    '["bob"]', 'token-1', '1988-04-17', '+420123456789', '["peanuts"]',
                    '{"bloodType":"AB_POSITIVE","hereditaryConditions":["asthma"]}',
                    '2026-08-01T09:00:00', 'CHILDREN', 'DE', 'BY')
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_44,
            true,
            DatabaseMigrations.MIGRATION_43_44
        )

        migrated.query(
            "SELECT allergiesJson, medicalProfileJson, name, phone, partnerIdsJson, countryCode, " +
                "regionCode, healthConsentVersion, healthConsentAtMillis FROM users WHERE id = 'alice'"
        ).use {
            assertTrue(it.moveToFirst())
            assertEquals("no copy of the allergies survives", "[]", it.getString(0))
            assertEquals("no copy of the medical profile survives", "{}", it.getString(1))
            assertEquals("Alice", it.getString(2))
            assertEquals("+420123456789", it.getString(3))
            assertEquals("[\"bob\"]", it.getString(4))
            assertEquals("DE", it.getString(5))
            assertEquals("BY", it.getString(6))
            assertTrue("nobody has consented yet", it.isNull(7))
            assertTrue(it.isNull(8))
        }
        migrated.execSQL(
            "UPDATE users SET healthConsentVersion = 1, healthConsentAtMillis = 1787000000000 " +
                "WHERE id = 'alice'"
        )
        migrated.query("SELECT healthConsentVersion, healthConsentAtMillis FROM users").use {
            assertTrue(it.moveToFirst())
            assertEquals(1, it.getInt(0))
            assertEquals(1_787_000_000_000L, it.getLong(1))
        }
    }

    /**
     * 44-to-45 lets a custody row name its family (schema 45): the pattern and everything on it
     * come through untouched, and the new column is null — every existing row honestly predates
     * it, and the migration cannot tell which family a row was. What the column then decides is
     * `CustodyModelDaoTest`'s. Needs `45.json`, which the Regenerate workflow exports
     * (`.github/regenerate-request`).
     */
    @Test
    fun migration44To45_keepsThePatternAndNamesNoFamily() {
        val db = helper.createDatabase(TEST_DB, VERSION_44)
        db.execSQL(
            """
            INSERT INTO custody_models (id, modelType, patternDays, momDaysPattern, startDate,
                                        isActive, repeatYearly, createdAt, lastModifiedAt,
                                        lastModifiedAtMillis, dayOverridesJson, contactWindowsJson,
                                        seasonalLayersJson, childOverridesJson)
            VALUES ('m1', 'week_on_week_off', 14, '[0,1,2,3,4,5,6]',
                    '2026-08-03', 1, 1, '2026-08-01T09:00:00', '', 1785578400000, NULL,
                    '["2|15:00|19:00|dad"]', NULL, '["C1;child:baby-1;2026-09-07;1;0;"]')
            """.trimIndent()
        )
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_45,
            true,
            DatabaseMigrations.MIGRATION_44_45
        )

        migrated.query(
            "SELECT momDaysPattern, contactWindowsJson, childOverridesJson, familyId FROM custody_models"
        ).use {
            assertTrue(it.moveToFirst())
            assertEquals("[0,1,2,3,4,5,6]", it.getString(0))
            assertEquals("[\"2|15:00|19:00|dad\"]", it.getString(1))
            assertEquals("[\"C1;child:baby-1;2026-09-07;1;0;\"]", it.getString(2))
            assertTrue("no family is guessed for a row from before the column", it.isNull(3))
        }
    }

    /**
     * 45-to-46 adds the remembered families (schema 46): an empty `known_families` table, keyed on
     * the family, whose name and slots are nullable because a sync may know one before the other.
     * Nothing is backfilled — the next sync fills it from the server. Needs `46.json`, which the
     * Regenerate workflow exports (`.github/regenerate-request`).
     */
    @Test
    fun migration45To46_addsAnEmptyKnownFamiliesTable() {
        val db = helper.createDatabase(TEST_DB, VERSION_45)
        db.close()

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            VERSION_46,
            true,
            DatabaseMigrations.MIGRATION_45_46
        )

        migrated.query("SELECT COUNT(*) FROM known_families").use {
            assertTrue(it.moveToFirst())
            assertEquals("nothing is backfilled", 0, it.getInt(0))
        }
        migrated.execSQL(
            """
            INSERT INTO known_families (familyId, coParentUid, coParentName, mySlot, coParentSlot,
                                        updatedAtMillis)
            VALUES ('alice__bob', 'bob', 'Bob', 'mom', 'dad', 1787000000000),
                   ('alice__carol', 'carol', NULL, NULL, NULL, 1787000000000)
            """.trimIndent()
        )
        migrated.query("SELECT coParentName FROM known_families WHERE familyId = 'alice__carol'").use {
            assertTrue(it.moveToFirst())
            assertTrue("a family whose name is not known yet is still remembered", it.isNull(0))
        }
    }

    /**
     * 46-to-47 gives a child a portrait (schema 47): every stored child comes through untouched,
     * medical photos included, and has no portrait.
     *
     * **The first migration written in common code** (`CommonMigrations.kt`, against
     * `SQLiteConnection`), so it is run the way the app runs it rather than through
     * `runMigrationsAndValidate`, whose support-SQLite path calls `migrate(SupportSQLiteDatabase)`,
     * which a common migration cannot override: the file is written at 46 from `46.json`, then
     * opened by Room itself with the production chain, which hands the migration a connection over
     * the open helper (as on SQLCipher, `ConnectionMigrationOnSqlCipherTest`) and validates the
     * migrated table against the compiled schema before the first query returns. So it does not
     * wait for `47.json`; the Regenerate workflow exports that for the schema check.
     */
    @Test
    fun migration46To47_givesEveryChildAnEmptyPortrait() {
        val db = helper.createDatabase(TEST_DB, VERSION_46)
        db.execSQL(
            """
            INSERT INTO child_info (id, childName, dateOfBirth, medicationsJson, activitiesJson,
                                    allergiesJson, medicalNotes, emergencyContactsJson,
                                    schoolInfoJson, medicalProfileJson, medicalPhotosJson,
                                    guestsJson, createdAt, updatedAt, updatedAtMillis,
                                    createdByFirebaseUid, lastModifiedBy, syncedToFirestore,
                                    deletedAtMillis, familyId)
            VALUES ('c1', 'Emma', '2019-03-02T00:00:00', '[]', '[]', '["peanuts"]', NULL, '[]',
                    NULL, '{}', '["ph1|medical_photos/alice__bob/c1/m.jpg|image/jpeg|10|abc"]',
                    '{}', '2026-08-01T09:00:00', '2026-08-01T09:00:00', 1785574800000, 'alice',
                    'alice', 1, NULL, 'alice__bob')
            """.trimIndent()
        )
        db.close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val migrated = Room.databaseBuilder(context, CoPlanlyDatabase::class.java, TEST_DB)
            .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
            .addMigrations(*COMMON_MIGRATIONS)
            .build()
        try {
            val writable = migrated.openHelper.writableDatabase
            assertEquals(VERSION_47, writable.version)
            writable.query("SELECT childName, allergiesJson, medicalPhotosJson, familyId, photo FROM child_info")
                .use {
                    assertTrue(it.moveToFirst())
                    assertEquals("Emma", it.getString(0))
                    assertEquals("[\"peanuts\"]", it.getString(1))
                    assertTrue(it.getString(2).contains("medical_photos/alice__bob/c1/m.jpg"))
                    assertEquals("alice__bob", it.getString(3))
                    assertTrue("no child had a portrait before the column", it.isNull(4))
                }
            writable.execSQL(
                "UPDATE child_info SET photo = 'ph1|child_photos/alice__bob/c1/p.jpg|image/jpeg|10|abc' " +
                    "WHERE id = 'c1'"
            )
            writable.query("SELECT photo FROM child_info WHERE id = 'c1'").use {
                assertTrue(it.moveToFirst())
                assertEquals("ph1|child_photos/alice__bob/c1/p.jpg|image/jpeg|10|abc", it.getString(0))
            }
        } finally {
            migrated.close()
        }
    }

    /**
     * 47-to-48 adds `events.availability` (schema 48): every stored event comes through untouched
     * and counts as busy (null). A common migration, so opened through Room as 46-to-47 is.
     */
    @Test
    fun migration47To48_addsAnEmptyAvailability() {
        val db = helper.createDatabase(TEST_DB, VERSION_47)
        db.execSQL(
            """
            INSERT INTO events (id, title, startDateTime, eventType, parentOwner, isRecurring,
                                createdAt, updatedAt, updatedAtMillis, syncedToFirestore,
                                sharedWithJson, permissions, isPrivate, acceptance, isImportant,
                                forMembersJson)
            VALUES ('g1', 'Dentist', '2026-08-02T15:00:00', 'google', 'mom', 0,
                    '2026-08-01T09:00:00', '2026-08-01T09:00:00', 1785574800000, 0, '[]',
                    'read_write', 1,
                    'NOT_REQUIRED', 0, '[]')
            """.trimIndent()
        )
        db.close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val migrated = Room.databaseBuilder(context, CoPlanlyDatabase::class.java, TEST_DB)
            .addMigrations(*DatabaseMigrations.ALL_MIGRATIONS)
            .addMigrations(*COMMON_MIGRATIONS)
            .build()
        try {
            val writable = migrated.openHelper.writableDatabase
            assertEquals(VERSION_48, writable.version)
            writable.query("SELECT title, availability FROM events WHERE id = 'g1'").use {
                assertTrue(it.moveToFirst())
                assertEquals("Dentist", it.getString(0))
                assertTrue("no event was free before the column", it.isNull(1))
            }
            writable.execSQL("UPDATE events SET availability = 'free' WHERE id = 'g1'")
            writable.query("SELECT availability FROM events WHERE id = 'g1'").use {
                assertTrue(it.moveToFirst())
                assertEquals("free", it.getString(0))
            }
        } finally {
            migrated.close()
        }
    }

    private companion object {
        const val TEST_DB = "coplanly-migration-test.db"
        const val VERSION_11 = 11
        const val VERSION_12 = 12
        const val VERSION_13 = 13
        const val VERSION_14 = 14
        const val VERSION_15 = 15
        const val VERSION_16 = 16
        const val VERSION_17 = 17
        const val VERSION_18 = 18
        const val VERSION_19 = 19
        const val VERSION_20 = 20
        const val VERSION_21 = 21
        const val VERSION_24 = 24
        const val VERSION_25 = 25
        const val VERSION_33 = 33
        const val VERSION_34 = 34
        const val VERSION_36 = 36
        const val VERSION_37 = 37
        const val VERSION_38 = 38
        const val VERSION_39 = 39
        const val VERSION_40 = 40
        const val VERSION_41 = 41
        const val VERSION_42 = 42
        const val VERSION_43 = 43
        const val VERSION_44 = 44
        const val VERSION_45 = 45
        const val VERSION_46 = 46
        const val VERSION_47 = 47
        const val VERSION_48 = 48

        /** 2026-08-01T12:00:00 at UTC+05:30, i.e. 06:30:00Z. */
        const val NOON_AT_PLUS_FIVE_THIRTY_MILLIS = 1_785_565_800_000L
    }
}
