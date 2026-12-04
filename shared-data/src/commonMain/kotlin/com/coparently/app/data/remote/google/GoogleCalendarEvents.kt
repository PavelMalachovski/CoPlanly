package com.coparently.app.data.remote.google

import com.coparently.app.domain.serialization.StoredJson
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

/**
 * One event of a Google calendar, as much of Calendar API v3's `Event` as the import reads.
 *
 * @property id Google's id for the event (for an instance of a recurring event, the instance's).
 * @property summary Its title, or null.
 * @property description Its notes, or null.
 * @property start When it starts.
 * @property end When it ends; for an all-day event Google's date is the day **after** the last.
 * @property recurrence The `RRULE`/`EXDATE` lines of a recurring event, or null when the key is
 *   absent — which, with `singleEvents=true`, is every instance.
 * @property free The parent marked it "free" (`transparency` is `transparent`) or declined it (the
 *   attendee with `self` true answered `declined`). Read leniently: a field of another shape
 *   counts as busy and never fails the import.
 */
data class GoogleCalendarEvent(
    val id: String?,
    val summary: String?,
    val description: String?,
    val start: GoogleEventTime?,
    val end: GoogleEventTime?,
    val recurrence: List<String>?,
    val free: Boolean = false
)

/**
 * Calendar API v3's `EventDateTime`: an instant for a timed event, a date for an all-day one.
 *
 * @property dateTime The instant, from RFC 3339 text with its offset (`GoogleDateTime`); null for
 *   an all-day event.
 * @property date The calendar date of an all-day event, as google-api-client gave it: the UTC date
 *   of what the text names. Null for a timed one.
 */
data class GoogleEventTime(
    val dateTime: Instant?,
    val date: LocalDate?
)

/**
 * Google refused a Calendar call: the status and what Google said about it, which decides whether
 * the connection is renewed, ended or left alone (`CredentialProviderImpl`).
 *
 * It replaced google-api-client's `GoogleJsonResponseException`. It is not an `IOException`,
 * so a caller that also catches network failures cannot catch a refusal as one.
 *
 * @property statusCode The HTTP status.
 * @property reasons The `error.errors[].reason` values of Google's error body (such as
 *   `insufficientPermissions` or `rateLimitExceeded`), in order; empty when it had none.
 * @property authenticate The `WWW-Authenticate` header (RFC 6750 §3.1), or null.
 */
class GoogleCalendarHttpException(
    val statusCode: Int,
    val reasons: List<String>,
    val authenticate: String?
) : Exception("Google Calendar answered HTTP $statusCode") {

    internal companion object {
        /** The refusal Google's [body] describes, read leniently: no reasons when it is not its JSON. */
        fun of(statusCode: Int, body: String, authenticate: String?): GoogleCalendarHttpException {
            val root = try {
                StoredJson.parse(body) as? JsonObject
            } catch (e: SerializationException) {
                null
            }
            val errors = (root?.get("error") as? JsonObject)?.get("errors")
            val reasons = (errors as? JsonArray ?: emptyList()).mapNotNull { (it as? JsonObject)?.text("reason") }
            return GoogleCalendarHttpException(statusCode, reasons, authenticate)
        }
    }
}

private fun JsonObject.text(name: String): String? =
    (get(name) as? JsonPrimitive)?.takeIf { it !== JsonNull }?.content
