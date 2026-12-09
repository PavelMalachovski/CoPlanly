package com.coparently.app.wire

import com.coparently.app.data.availability.AvailabilityDocument
import com.coparently.app.data.availability.AvailabilityLayer
import com.coparently.app.data.availability.AvailabilitySource
import com.coparently.app.data.availability.CalendarShareStore
import com.coparently.app.data.remote.firebase.DocumentPath
import com.coparently.app.data.remote.firebase.PushQueue
import com.coparently.app.data.remote.firebase.RecordingFirestoreClient
import com.coparently.app.data.remote.firebase.SignedInAccount
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.domain.availability.AvailabilityCodec
import com.coparently.app.domain.availability.BusyInterval
import com.coparently.app.domain.availability.CalendarShare
import com.coparently.app.domain.availability.CalendarShareId
import com.coparently.app.domain.availability.ShareMode
import com.coparently.app.domain.availability.ShareStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/**
 * `availability`: read by the viewer's `AvailabilitySource.observeLayer`, written by the owner's
 * `AvailabilityPublisher` through `AvailabilityDocument.write` over `AvailabilityCodec.encode`
 * (design `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`, § Data).
 *
 * **There is no round trip.** The owner may not read her own layer (`firestore.rules`), and every
 * write is the whole layer built afresh from her Room; the viewer only reads. So no build writes
 * back a layer it read, and a key a newer build adds cannot be lost by an older one.
 *
 * What [read] states is what the viewer draws: the layer read under a share in the document's own
 * mode (the rules require the two to match on every write). [invariants] holds the other half of
 * anti-goal 1 — read under a share that says busy times, no layer yields a title, whatever it
 * holds.
 *
 * **A current write leaves out the server's `updatedAt`**, as [CalendarShareWireContract]'s do.
 */
internal object AvailabilityWireContract : WireContract {

    override val collection = AvailabilityDocument.COLLECTION

    override val alwaysWrites = setOf(
        AvailabilityDocument.FAMILY_ID,
        AvailabilityDocument.OWNER_UID,
        AvailabilityDocument.VIEWER_UID,
        AvailabilityDocument.FAMILY_PARENTS,
        AvailabilityDocument.MODE,
        AvailabilityDocument.BUSY,
        AvailabilityDocument.WINDOW_FROM,
        AvailabilityDocument.WINDOW_TO,
        AvailabilityDocument.UPDATED_AT
    )

    override fun read(document: Map<String, Any?>): Map<String, Any?>? {
        val mode = ShareMode.of(document[AvailabilityDocument.MODE] as? String)
        val layer = layerOf(document, mode) as? AvailabilityLayer.Read ?: return null
        return mapOf(
            "intervals" to layer.intervals.map {
                mapOf("startMillis" to it.startMillis, "endMillis" to it.endMillis, "title" to it.title)
            },
            "updatedAtMillis" to layer.updatedAtMillis,
            "windowToMillis" to layer.windowToMillis
        )
    }

    override fun roundTrip(document: Map<String, Any?>): Map<String, Any?>? = null

    override fun invariants(document: Map<String, Any?>): List<String> {
        val underBusy = layerOf(document, ShareMode.BUSY) as? AvailabilityLayer.Read ?: return emptyList()
        val titled = underBusy.intervals.filter { it.title != null }
        return if (titled.isEmpty()) emptyList() else listOf("read under a busy-times share, it yields titles: $titled")
    }

    override fun currentWrites(): List<CurrentWrite> = listOf(
        CurrentWrite(
            case = "busy",
            about = "AvailabilityPublisher's layer for a busy-times share: overlapping intervals merged, no " +
                "titles key, without the server's updatedAt.",
            document = write(ShareMode.BUSY)
        ),
        CurrentWrite(
            case = "titles",
            about = "AvailabilityPublisher's layer for a share with titles: one title per interval, \"\" for " +
                "another family's event, without the server's updatedAt.",
            document = write(ShareMode.TITLES)
        )
    )

    /** The layer the publisher writes in [mode] for the fixed intervals below. */
    private fun write(mode: ShareMode): Map<String, Any?> = AvailabilityDocument.write(
        share = share(mode),
        mode = mode,
        encoded = AvailabilityCodec.encode(mode, INTERVALS, WINDOW_TO),
        windowFrom = WINDOW_FROM,
        windowTo = WINDOW_TO
    ).withoutServerValues()

    /** `AvailabilitySource.observeLayer` over [document], for a granted share in [mode]. */
    private fun layerOf(document: Map<String, Any?>, mode: ShareMode?): AvailabilityLayer {
        val client = RecordingFirestoreClient()
        client.put(
            DocumentPath(AvailabilityDocument.COLLECTION, CalendarShareId.of(FAMILY, OWNER)),
            withServerTimes(document)
        )
        val source = AvailabilitySource(client, CalendarShareStore(client, NobodySignedIn, NoPushes))
        return completedNow { source.observeLayer(share(mode)).first() }
    }

    private fun share(mode: ShareMode?) = CalendarShare(
        familyId = FAMILY,
        ownerUid = OWNER,
        viewerUid = VIEWER,
        status = ShareStatus.GRANTED,
        mode = mode,
        titlesConsentVersion = null,
        requestedAtMillis = null,
        decidedAtMillis = null
    )

    private const val FAMILY = "uidA__uidB"
    private const val OWNER = "uidA"
    private const val VIEWER = "uidB"

    /** 2026-05-12T00:00:00Z, and sixty days on. */
    private const val WINDOW_FROM = 1_778_544_000_000L
    private const val WINDOW_TO = 1_783_728_000_000L

    /**
     * A private event 10:00–11:00Z on 12 May, another family's event overlapping it until 12:00Z
     * (untitled, as the publisher's rule leaves it), and a second private event on 13 May.
     */
    private val INTERVALS = listOf(
        BusyInterval(1_778_580_000_000L, 1_778_583_600_000L, "Physio"),
        BusyInterval(1_778_582_700_000L, 1_778_587_200_000L, null),
        BusyInterval(1_778_670_000_000L, 1_778_673_600_000L, "Dentist")
    )

    /** The store the source is built with is never asked for the signed-in parent here. */
    private object NobodySignedIn : SignedInUser {
        override fun getCurrentUid(): String? = null
        override fun getCurrentDisplayName(): String? = null
        override fun getCurrentEmail(): String? = null
        override fun getCurrentPhotoUrl(): String? = null
        override fun observeCurrentUid(): Flow<String?> = flowOf(null)
        override fun getCurrentAccount(): SignedInAccount? = null
    }

    /** Nor does it push anything. */
    private object NoPushes : PushQueue {
        override suspend fun queueNotificationForUser(
            targetUserId: String,
            notificationData: Map<String, String>
        ): Result<Unit> = Result.success(Unit)
    }
}
