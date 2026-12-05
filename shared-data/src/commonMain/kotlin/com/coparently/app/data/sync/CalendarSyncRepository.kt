@file:OptIn(ExperimentalUuidApi::class)

package com.coparently.app.data.sync

import com.coparently.app.data.availability.AvailabilityRefresh
import com.coparently.app.data.local.dao.EventDao
import com.coparently.app.data.local.entity.EventEntity
import com.coparently.app.data.platform.CrashReporter
import com.coparently.app.data.platform.logger
import com.coparently.app.data.remote.google.CredentialProvider
import com.coparently.app.data.remote.google.GoogleAccessException
import com.coparently.app.data.remote.google.GoogleAccessFailure
import com.coparently.app.data.remote.google.GoogleCalendarApi
import com.coparently.app.data.remote.google.GoogleCalendarEvent
import com.coparently.app.data.remote.google.GoogleCalendarHttpException
import com.coparently.app.domain.events.EventTimestamp
import com.coparently.app.domain.family.FamilyAudience
import com.coparently.app.domain.family.FamilyKey
import com.coparently.app.domain.repository.UserRepository
import com.coparently.app.domain.time.minus
import com.coparently.app.domain.time.wallClockNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toLocalDateTime
import kotlinx.io.IOException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Repository for synchronizing events between local database and Google Calendar.
 *
 * In `:shared-data` since MON-24 phase 2 (Task 8g), on kotlinx-datetime: the same wall clocks in
 * this device's zone, the same stored rows. A main-thread network call, which only Android can
 * report, is told apart through [isNetworkOnMainThread].
 *
 * The rows are written to Room directly, past `EventRepositoryImpl`, so a finished import asks for
 * the owner's calendar share to be published again itself ([availabilityRefresh], design
 * 2026-12-04: "after a Google Calendar import"), whether Settings' "Import now" or the automatic
 * import ran it. The default does nothing, for a test that builds this by hand.
 */
class CalendarSyncRepository(
    private val eventDao: EventDao,
    private val googleCalendarApi: GoogleCalendarApi,
    private val credentialProvider: CredentialProvider,
    private val userRepository: UserRepository,
    private val crashReporter: CrashReporter,
    private val availabilityRefresh: AvailabilityRefresh = AvailabilityRefresh { }
) {
    /**
     * Syncs events from Google Calendar to local database (pull).
     */
    suspend fun syncFromGoogle(
        startDate: LocalDateTime? = null,
        endDate: LocalDateTime? = null
    ): Flow<SyncResult> = flow {
        try {
            emit(SyncResult.Progress(SyncStage.STARTING))

            // A Google Calendar import is created by whoever pulled it in - the same "yours by
            // default" rule AddEditEventScreen applies. UserRepository is the domain interface
            // for exactly this lookup (no pairing subscription, just this device's own Room
            // row); the equivalent UI-layer helper is `ParentsSource.signedInSlot()`, which this
            // class used to reach for instead, across a layer boundary it had no business
            // crossing. Resolved once per sync, not once per event.
            val ownerUid = userRepository.getCurrentUserId()
                ?: throw SyncFailureException(SyncFailure.NOT_SIGNED_IN_APP)
            val owner = userRepository.getUserById(ownerUid)
                ?: throw SyncFailureException(SyncFailure.NOT_SIGNED_IN_APP)
            val ownerSlot = owner.role
            // The family a new import belongs to — still stamped, though nothing shares it: the
            // parent's only family while they have exactly one co-parent, and none with two or
            // more. A personal calendar's event names no family, and stamping the one on screen
            // filed it under whichever family the parent happened to be looking at (isolation
            // audit, October 2026); with two, the parent assigns it ("records without a family").
            // See `toEventEntity` for why an import is private.
            val ownerFamilyId = FamilyAudience.coParents(ownerUid, owner.partnerIds, owner.partnerId)
                .singleOrNull()?.let { FamilyKey.orNull(ownerUid, it) }

            emit(SyncResult.Progress(SyncStage.FETCHING))

            // The credential comes with the call: `withCredential` renews an expired token first,
            // renews a refused one once, and ends a connection Google refuses for good - each
            // failure arriving as a `GoogleAccessException` below. The call runs on the IO
            // dispatcher: the request suspends on Ktor's engine, but reading up to 2,000 events out
            // of the pages' JSON is work the main thread should not do.
            val imported = credentialProvider.withCredential { credential ->
                withContext(Dispatchers.IO) {
                    googleCalendarApi.listEvents(
                        credential = credential,
                        timeMin = startDate,
                        timeMax = endDate
                    )
                }
            }

            emit(SyncResult.Progress(SyncStage.FOUND, found = imported.events.size))

            val eventsToInsert = imported.events.map { it.toEventEntity(ownerSlot, ownerUid, ownerFamilyId) }
            storeImport(eventsToInsert)

            // Says which window was read and whether anything was left behind. "Synced N events"
            // on its own is what a truncated import used to say too, which is how a half-finished
            // import passed for a complete one. The facts, not a sentence: the ViewModel words
            // them in the reader's language (CQ-14).
            emit(
                SyncResult.Success(
                    synced = eventsToInsert.size,
                    from = imported.from.date,
                    until = imported.until.date,
                    truncated = imported.truncated
                )
            )
        } catch (e: SyncFailureException) {
            logger.e("CalendarSync", "Sync refused: ${e.failure}", e)
            emit(SyncResult.Error(e.failure))
        } catch (e: GoogleAccessException) {
            // No usable connection: never made, ended by Google, or out of reach this time.
            logger.w("CalendarSync", "No Google access: ${e.failure}", e)
            emit(SyncResult.Error(SyncFailure.forAccess(e.failure)))
        } catch (e: IllegalStateException) {
            logger.e("CalendarSync", "Authentication error: ${e.message}", e)
            emit(SyncResult.Error(SyncFailure.AUTHENTICATION))
        } catch (e: GoogleCalendarHttpException) {
            // Google refused the call. Kept before the IOException branch below: the exception
            // google-api-client threw before MON-24 extended IOException, and the reverse order
            // (which shipped once) made every 401/403/404/500 read as a generic "Network error".
            // Kotlin does not flag an unreachable catch the way Java does.
            logger.e("CalendarSync", "Google API error: ${e.statusCode}", e)
            emit(SyncResult.Error(SyncFailure.forStatus(e.statusCode)))
        } catch (e: IOException) {
            logger.e("CalendarSync", "Network error: ${e.message}", e)
            emit(SyncResult.Error(SyncFailure.NETWORK))
        } catch (e: Exception) {
            if (e.isNetworkOnMainThread()) {
                // Android's NetworkOnMainThreadException, which no branch above catches: its own
                // `catch` branch until the move to common code (MON-24 phase 2, Task 8g), where
                // only the Android actual can name the type.
                logger.e("CalendarSync", "NetworkOnMainThreadException: API call must be on background thread", e)
            } else {
                // Log full error for debugging
                logger.e("CalendarSync", "Unexpected error: ${e::class.simpleName.orEmpty()} - ${e.message}", e)
                // The exception's class and message go to the log above and to Crashlytics; they
                // used to be printed on the Settings screen too, in English, as the whole message.
                crashReporter.record(e)
            }
            emit(SyncResult.Error(SyncFailure.UNKNOWN))
        }
    }

    /**
     * Writes what [imported] changes ([rowsToWrite]) to Room, then asks for the owner's calendar
     * share to be published again: only once the rows are written, and only for an import that got
     * this far, so never for a failed one.
     */
    private suspend fun storeImport(imported: List<EventEntity>) {
        val rows = rowsToWrite(imported)
        if (rows.isNotEmpty()) {
            eventDao.insertEvents(rows)
        }
        requestAvailabilityRefresh()
    }

    /** Asks for the calendar share's publish; a refresh never fails the import. */
    private fun requestAvailabilityRefresh() {
        runCatching { availabilityRefresh.requestRefresh() }
            .onFailure { logger.w("CalendarSync", "The calendar share's refresh could not be asked for", it) }
    }

    /**
     * What an import writes: a new event as imported, and an event this phone already holds with
     * only what Google owns brought up to date — or nothing, when Google changed none of it.
     *
     * A re-import used to replace the whole row: it re-stamped the family with the one on screen,
     * made an event the parent had shared private again (whose next edit then removed it from the
     * co-parent's calendar), cleared its synced flag, and brought back an event deleted while its
     * deletion waited to be sent (isolation audit, October 2026). The row's family, privacy,
     * audience, synced flag, tombstone and everything the parent set in the app are kept.
     */
    private suspend fun rowsToWrite(imported: List<EventEntity>): List<EventEntity> =
        imported.mapNotNull { row ->
            val existing = eventDao.getEventById(row.id) ?: return@mapNotNull row
            existing.withGoogleFieldsOf(row).takeIf { it != existing }
        }

    /** This row with [imported]'s Google-owned fields, or itself when they are what it holds. */
    private fun EventEntity.withGoogleFieldsOf(imported: EventEntity): EventEntity {
        if (GoogleFields.of(this) == GoogleFields.of(imported)) return this
        return copy(
            title = imported.title,
            description = imported.description,
            startDateTime = imported.startDateTime,
            endDateTime = imported.endDateTime,
            isRecurring = imported.isRecurring,
            recurrencePattern = imported.recurrencePattern,
            updatedAt = imported.updatedAt,
            updatedAtMillis = imported.updatedAtMillis,
            availability = imported.availability
        )
    }

    /** What an import takes from Google; everything else on a row is the app's. */
    private data class GoogleFields(
        val title: String,
        val description: String?,
        val start: kotlinx.datetime.LocalDateTime,
        val end: kotlinx.datetime.LocalDateTime?,
        val isRecurring: Boolean,
        val recurrencePattern: String?,
        val availability: String?
    ) {
        companion object {
            fun of(row: EventEntity) = GoogleFields(
                row.title,
                row.description,
                row.startDateTime,
                row.endDateTime,
                row.isRecurring,
                row.recurrencePattern,
                row.availability
            )
        }
    }

    /**
     * Converts Google Calendar Event to EventEntity.
     *
     * @param ownerSlot This device's own slot, attributed to the import - see the call site in
     *   [syncFromGoogle] for why it isn't looked up per event.
     * @param ownerUid This device's Firebase UID, stamped as `createdByFirebaseUid` so the
     *   imported row can actually be uploaded: the Firestore create rule requires
     *   `createdByFirebaseUid == auth.uid`, and a null here made every import a doomed write
     *   that `getUnsyncedEvents()` retried on every sync forever.
     * @param ownerFamilyId The importing parent's family, or null while they are unpaired -
     *   resolved once per sync at the call site for the same reason [ownerSlot] is. Stamped
     *   even though a private event never syncs, for the reason `EventRepositoryImpl` stamps
     *   `createdByFirebaseUid` on one: a field written only on the sync path stays null forever
     *   on exactly the rows that never take it.
     */
    private fun GoogleCalendarEvent.toEventEntity(
        ownerSlot: String,
        ownerUid: String,
        ownerFamilyId: String?
    ): EventEntity {
        // An all-day event carries its date in `date`, not `dateTime`. Reading only `dateTime`
        // and falling back to now() stamped a birthday, a school holiday or an all-day custody
        // note onto today's cell and lost its real date. `date` is a calendar date, read as it is
        // written (google-api-client gave it as UTC midnight, read back in UTC: the same day).
        val startDateTime = start?.dateTime?.let { epochMillisToLocal(it.toEpochMilliseconds()) }
            ?: start?.date?.atTime(0, 0)
            ?: wallClockNow()

        // A date-only end is *exclusive* in Google's model: a one-day event on the 14th ends on
        // the 15th. Stored as the 15th at 00:00 it overlapped the 15th in every day query and was
        // drawn a day too long. It is stored as the last minute of the day before instead, which
        // is how `AllDayEvent` reads a day's close (and how the school import writes one).
        val endDateTime = end?.dateTime?.let { epochMillisToLocal(it.toEpochMilliseconds()) }
            ?: end?.date?.let { lastMinuteBefore(it.atTime(0, 0), startDateTime) }

        val importedAtMillis = Clock.System.now().toEpochMilliseconds()
        return EventEntity(
            id = id ?: Uuid.random().toString(),
            title = summary ?: "Untitled Event",
            description = description,
            // The row's columns are `kotlinx.datetime` since the entities moved to common code
            // (MON-24 phase 2); the same value, and the same stored text (`Converters`).
            startDateTime = startDateTime,
            endDateTime = endDateTime,
            eventType = "google",
            parentOwner = ownerSlot,
            isRecurring = recurrence != null,
            recurrencePattern = recurrence?.firstOrNull(),
            createdAt = wallClockNow(),
            updatedAt = EventTimestamp.toWallClock(importedAtMillis),
            updatedAtMillis = importedAtMillis,
            createdByFirebaseUid = ownerUid,
            familyId = ownerFamilyId,
            // An import is **private**: it stays on the device that pulled it and never
            // reaches a co-parent (owner decision, Aug 2026).
            //
            // A Google Calendar is a personal calendar. Publishing everything on it to the
            // person you separated from is not what "sync my calendar" asks for, and the
            // events it carries — a work meeting, a doctor, a date — are exactly the ones a
            // co-parenting app has no business forwarding. What a parent wants shared, they
            // create in the app.
            //
            // It also dissolves a question rather than answering it: with several families,
            // "which one does an imported event belong to" has no answer a Google Calendar
            // could give. A private event belongs to nobody but its creator, so there is
            // nothing to get wrong.
            //
            // This is a behaviour change — imports used to sync — and `EventRepositoryImpl`
            // already removes a remote copy when an event turns private, so an event imported
            // by an older build leaves Firestore the first time it is edited here.
            isPrivate = true,
            // Every import is marked: the mark, never the event type the parent may edit, is how
            // the calendar share tells a Google import (CLAUDE.md item 53). Null is "not an import".
            availability = if (free) GOOGLE_FREE else GOOGLE_BUSY
        )
    }

    /** A timed event's epoch millis as a local date-time in this device's zone. */
    private fun epochMillisToLocal(millis: Long): LocalDateTime =
        Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault())

    /**
     * The last minute before an exclusive all-day end ([exclusiveEnd], a midnight), never before
     * [start]'s own day closes — a malformed end at or before the start still covers that day.
     */
    private fun lastMinuteBefore(exclusiveEnd: LocalDateTime, start: LocalDateTime): LocalDateTime {
        val last = exclusiveEnd.minus(1, DateTimeUnit.MINUTE)
        val startDayClose = start.date.atTime(LAST_MINUTE_OF_DAY)
        return if (last < startDayClose) startDayClose else last
    }

    companion object {
        /**
         * `EventEntity.availability` of a Google event marked free or declined. With [GOOGLE_BUSY]
         * it marks every import; only an import writes the column, so null means "not from Google".
         */
        const val GOOGLE_FREE = "free"

        /** `EventEntity.availability` of an ordinary (opaque, not declined) Google event. */
        const val GOOGLE_BUSY = "busy"

        /** Where an imported all-day event's last day closes; `AllDayEvent` reads it as such. */
        private val LAST_MINUTE_OF_DAY: LocalTime = LocalTime(23, 59)
    }
}

/**
 * Result of synchronization operation.
 *
 * Facts, not sentences (CQ-14): the data layer has no `Context` to localise with, so
 * `SyncViewModel` words each of these in the reader's language. Every variant used to carry an
 * English string, and some of them the raw exception text.
 */
sealed class SyncResult {
    /** The import is under way; [found] is the number of events read, for [SyncStage.FOUND]. */
    data class Progress(val stage: SyncStage, val found: Int = 0) : SyncResult()

    /**
     * The import finished: [synced] events over the window [from]..[until]. [truncated] means
     * the window held more than one import can take — it must never read like a complete one.
     */
    data class Success(
        val synced: Int,
        val from: LocalDate,
        val until: LocalDate,
        val truncated: Boolean
    ) : SyncResult()

    /** The import failed, and why. */
    data class Error(val reason: SyncFailure) : SyncResult()
}

/** Where a running Google Calendar import has got to. */
enum class SyncStage {
    STARTING,
    FETCHING,
    FOUND
}

/** Why a Google Calendar import failed, as far as the user can act on it. */
enum class SyncFailure {
    /** No Google credential: the user has to connect Google Calendar again. */
    NOT_SIGNED_IN_GOOGLE,

    /**
     * Google refused the connection for good — access revoked or expired, or the Calendar
     * permission missing. Its tokens are gone; the user reconnects.
     */
    RECONNECT,

    /** Nobody is signed in to the app, so there is no one to attribute the import to. */
    NOT_SIGNED_IN_APP,

    /** Google refused the credential (401). */
    AUTHENTICATION,

    /** The account has not granted Calendar access (403). */
    ACCESS_DENIED,

    /** The calendar does not exist (404). */
    CALENDAR_NOT_FOUND,

    /** Too many requests (429). */
    RATE_LIMITED,

    /** Google's side failed (5xx). */
    SERVICE_UNAVAILABLE,

    /**
     * The access token could not be renewed this time: Google, or the function that renews it,
     * was out of reach. The connection is kept, and the next try may well work.
     */
    GOOGLE_UNREACHABLE,

    /** The device could not reach Google. */
    NETWORK,

    /** Anything else; the detail is in the log and in Crashlytics. */
    UNKNOWN;

    companion object {
        /** Maps why there was no Google access to what the user is told. */
        fun forAccess(failure: GoogleAccessFailure): SyncFailure = when (failure) {
            GoogleAccessFailure.NOT_CONNECTED -> NOT_SIGNED_IN_GOOGLE
            GoogleAccessFailure.NEEDS_RECONNECT -> RECONNECT
            GoogleAccessFailure.UNAVAILABLE -> GOOGLE_UNREACHABLE
        }

        /** Maps an HTTP status from the Calendar API to a failure. */
        fun forStatus(statusCode: Int): SyncFailure = when (statusCode) {
            HTTP_UNAUTHORIZED -> AUTHENTICATION
            HTTP_FORBIDDEN -> ACCESS_DENIED
            HTTP_NOT_FOUND -> CALENDAR_NOT_FOUND
            HTTP_TOO_MANY_REQUESTS -> RATE_LIMITED
            in HTTP_SERVER_ERRORS -> SERVICE_UNAVAILABLE
            else -> UNKNOWN
        }

        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private val HTTP_SERVER_ERRORS = 500..599
    }
}

/** Ends an import early with a [SyncFailure] the user is shown. */
internal class SyncFailureException(val failure: SyncFailure) : Exception(failure.name)
