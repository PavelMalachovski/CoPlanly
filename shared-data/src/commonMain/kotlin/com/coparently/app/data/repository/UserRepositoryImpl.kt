@file:OptIn(ExperimentalUuidApi::class)

package com.coparently.app.data.repository

import com.coparently.app.data.availability.CalendarTitlesConsentField
import com.coparently.app.data.local.dao.UserDao
import com.coparently.app.data.local.entity.UserEntity
import com.coparently.app.data.platform.logger
import com.coparently.app.data.remote.firebase.FirestoreFamilyDataSource
import com.coparently.app.data.remote.firebase.FirestoreTimestamp
import com.coparently.app.data.remote.firebase.FirestoreUserDataSource
import com.coparently.app.data.remote.firebase.PushQueue
import com.coparently.app.data.remote.firebase.ServerValue
import com.coparently.app.data.remote.firebase.SignedInAccount
import com.coparently.app.data.remote.firebase.SignedInUser
import com.coparently.app.data.session.ProfileIdentity
import com.coparently.app.domain.ai.AiConsent
import com.coparently.app.domain.consent.HealthConsent
import com.coparently.app.domain.family.FamilyKey
import com.coparently.app.domain.holidays.HolidayCountry
import com.coparently.app.domain.model.FamilyKind
import com.coparently.app.domain.model.User
import com.coparently.app.domain.repository.UserRepository
import com.coparently.app.domain.serialization.StoredJson
import com.coparently.app.domain.time.IsoText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Implementation of UserRepository.
 * Maps between domain models (User) and data layer entities (UserEntity).
 * Integrates Firebase Authentication and Firestore for multi-user support.
 *
 * At detekt's `TooManyFunctions` threshold: it must implement every [UserRepository] member —
 * itself over that same threshold, deliberately, per its own class doc — plus the private
 * mapping helpers ([toDomain], [toEntity], [toUser]) that keep Room, Firestore and the domain
 * model in sync. Splitting those helpers out would not reduce the real complexity, only hide it
 * behind another file.
 */
@Suppress("TooManyFunctions")
class UserRepositoryImpl(
    private val userDao: UserDao,
    private val firebaseAuthService: SignedInUser,
    private val firestoreUserDataSource: FirestoreUserDataSource,
    private val firestoreFamilyDataSource: FirestoreFamilyDataSource,
    private val fcmService: PushQueue
) : UserRepository {

    override fun getAllUsers(): Flow<List<User>> {
        return userDao.getAllUsers().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override suspend fun getUserById(id: String): User? {
        return userDao.getUserById(id)?.toDomain()
    }

    override fun observeUserById(id: String): Flow<User?> =
        userDao.observeUserById(id).map { it?.toDomain() }

    override suspend fun getUserByEmail(email: String): User? {
        return userDao.getUserByEmail(email)?.toDomain()
    }

    override suspend fun getCurrentUser(): User? {
        val uid = firebaseAuthService.getCurrentUid() ?: return null

        return try {
            getUserById(uid)
        } catch (e: Exception) {
            logger.e("UserRepository", "Failed to get current user data", e)
            null
        }
    }

    override suspend fun getCurrentUserId(): String? = firebaseAuthService.getCurrentUid()

    override fun observeCurrentUserId(): Flow<String?> = firebaseAuthService.observeCurrentUid()
        // Firebase re-emits the same user on every token refresh; only a real session
        // change is interesting to a subscriber.
        .distinctUntilChanged()

    /**
     * Fills in the signed-in user's identity (`name`, `email`) in `users/{uid}` and in the
     * local Room row, without disturbing anything else either side already holds.
     *
     * Three properties this has to get right:
     *
     * 1. **Merge, never overwrite.** The remote write goes through
     *    [FirestoreUserDataSource.updateUser], which is `set(..., SetOptions.merge())`, and
     *    carries only the keys that actually need to change. `partnerId`, `pairedAt`,
     *    `fcmToken` and `pendingRevocationOf` are therefore untouched. This replaces the
     *    dormant `upsertUser`, a full `.set()` that would have deleted every key it did not
     *    list — including `pendingRevocationOf`, the marker `unpairCoParent` leaves behind
     *    to remember whose shared access a partial revocation sweep still has to reach.
     * 2. **No downgrade.** Name, email and photo are resolved by [ProfileIdentity] in a
     *    strict preference order, so a session where Firebase Auth's top-level fields have
     *    no `displayName`, `email` or `photoUrl` (every email/password account, and a Google
     *    account whose record predates linking the provider — see
     *    [ProfileIdentity.ProviderIdentity]) keeps whatever real identity is already stored
     *    or, failing that, falls back to `providerData` before ever resorting to the email
     *    local part. A null photo is never written: "this session does not know one" must
     *    not be mistaken for "the user removed theirs".
     * 3. **Idempotent.** Nothing is written when the stored picture already matches, so the
     *    per-session and per-sync calls cost one cached document read.
     *
     * Best-effort by design: this runs in the background off the auth-state boundary, no
     * user action is waiting on it, and the next session (or the next `SyncWorker` pass)
     * retries. Failures are logged and swallowed.
     */
    override suspend fun ensureProfile() {
        try {
            // Inside the try, as the `FirebaseUser` reads it replaced were: a platform whose
            // account read can fail must not take the session synchronizer down.
            val account = firebaseAuthService.getCurrentAccount() ?: return
            val uid = account.uid

            // Null here means "no document" — or, when [remoteRead] says so, that the document
            // could not be read even after the retries in [readRemoteProfile]. The two are not
            // alike: an unread document may well hold a name and an onboarding marker, so
            // nothing is merged into it on a guess (below), and a local row seeded without it is
            // completed by the next read that succeeds ([writeLocalProfile], `SyncService`).
            //
            // `providers` covers the gap the other two can't: a real, non-anonymous session
            // (Google, in practice) whose account record predates linking the provider
            // reports nothing at the top level but carries the name/email/photo here. See
            // ProfileIdentity's class doc for why this is a fallback and not a competing
            // source.
            val remoteRead = readRemoteProfile(uid)
            val snapshot = ProfileSnapshot(
                remote = remoteRead.data,
                local = userDao.getUserById(uid),
                providers = account.providers
            )
            val (remote, local, providers) = snapshot

            val email = ProfileIdentity.resolveEmail(
                topLevelEmail = account.email,
                storedRemoteEmail = remote?.string("email"),
                storedLocalEmail = local?.email,
                providers = providers
            )
            val name = ProfileIdentity.resolveName(
                displayName = account.displayName,
                storedRemoteName = remote?.string("name"),
                storedLocalName = local?.name,
                email = email,
                providers = providers
            )
            if (name == null) {
                writeIdentityWithoutName(uid, account, snapshot, email)
                return
            }
            val identity = ResolvedIdentity(
                name = name,
                email = email.orEmpty(),
                photoUrl = ProfileIdentity.resolvePhotoUrl(
                    authPhotoUrl = account.photoUrl,
                    storedRemoteUrl = remote?.string("profilePhotoUrl"),
                    storedLocalUrl = local?.profilePhotoUrl,
                    providers = providers
                )
            )

            // Never a merge into a document this session could not read: the name above is then
            // at best the local row's and at worst the e-mail address's local part, and merging
            // it would overwrite the name the document holds (the iPhone's shell walk once
            // renamed its seeded parent this way). The next session writes what is missing.
            if (remoteRead.succeeded) {
                writeRemoteProfile(uid, remote, identity)
            } else {
                logger.w(TAG, "The profile document could not be read; nothing merged into it")
            }
            writeLocalProfile(uid, remote, local, identity)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.e(TAG, "Failed to ensure the user profile", e)
        }
    }

    /**
     * What one [ensureProfile] read of `users/{uid}` found: the document's fields ([data], null
     * when there is no such document or it could not be read) and whether the read [succeeded].
     */
    private class RemoteProfileRead(val data: Map<String, Any?>?, val succeeded: Boolean)

    /**
     * Reads `users/{uid}` for [ensureProfile], trying again a few times when the read itself fails.
     *
     * The read runs the moment a session starts, and right after a sign-in it can fail on a client
     * that has not finished connecting: on the iPhone's shell walk it failed for a whole first
     * session, and a failed read used to count as an empty document — the local row was seeded
     * without the onboarding marker, so the next sign-in walked a parent who had finished
     * onboarding through it again. A missing document is an answer and is not retried: a new
     * account's profile must not wait on it.
     */
    private suspend fun readRemoteProfile(uid: String): RemoteProfileRead {
        for (attempt in 1..PROFILE_READ_ATTEMPTS) {
            try {
                return RemoteProfileRead(firestoreUserDataSource.readUserOrThrow(uid), succeeded = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception
            ) {
                logger.w(TAG, "Profile read $attempt of $PROFILE_READ_ATTEMPTS failed: ${e.message}")
                if (attempt < PROFILE_READ_ATTEMPTS) delay(PROFILE_READ_RETRY_MILLIS * attempt)
            }
        }
        return RemoteProfileRead(data = null, succeeded = false)
    }

    /**
     * Salvages whatever identity *is* known when no display name could be derived.
     *
     * A blank name genuinely cannot be written: the `users` **create** rule requires
     * `name` to be 1..100 characters, so a merge onto a document that does not exist yet
     * is rejected outright. The **update** rule says nothing about `name` at all, so a
     * document that already exists — the `fcmToken`-only one the FCM registration leaves
     * behind is the common case — can be merged into without one. Both halves of that are
     * pinned in `firestore-tests/rules/users-profile.test.js`.
     *
     * So the skip is narrowed from "write nothing" to "write everything except the name":
     * the email address and the avatar are real data the co-parent's pairing card renders,
     * and `id`/`firebaseUid` are what keep a read of the document (`toUser`) from
     * minting a random local id later. Discarding them because one *other* field is unknown helped nobody.
     *
     * A null [remote] is deliberately treated as "do not write remotely". It means either
     * "no document" — where the create rule would reject this patch — or "the read failed",
     * where nothing is known about what is already stored. Neither is worth a denied write;
     * the next session retries.
     *
     * The log line is the point of the rest of this: it reports which inputs were absent
     * and what kind of session this is, so a device that keeps landing here can be
     * diagnosed instead of guessed at. See [ProfileIdentity.describeNameSources] for why
     * it carries presence flags and provider ids and no personal data — and, now that
     * [ProfileIdentity.resolveName] itself checks `providerData`, for why reaching this
     * method at all means that check already came back empty too.
     *
     * @param snapshot The same remote/local/provider data [ensureProfile] already read and
     *   built for [ProfileIdentity.resolveName]/[ProfileIdentity.resolveEmail] — passed in
     *   rather than re-read or rebuilt, so the log's `hasProviderName` reflects exactly what
     *   resolution just tried, and grouped into one parameter to stay under detekt's
     *   parameter-count limit (the same reason [ResolvedIdentity] exists).
     * @param email The output of [ProfileIdentity.resolveEmail], already provider-aware, so
     *   this method does not re-derive it with a narrower rule than the caller used.
     */
    private suspend fun writeIdentityWithoutName(
        uid: String,
        account: SignedInAccount,
        snapshot: ProfileSnapshot,
        email: String?
    ) {
        val (remote, local, providers) = snapshot
        val photoUrl = ProfileIdentity.resolvePhotoUrl(
            authPhotoUrl = account.photoUrl,
            storedRemoteUrl = remote?.string("profilePhotoUrl"),
            storedLocalUrl = local?.profilePhotoUrl,
            providers = providers
        )
        val sources = ProfileIdentity.describeNameSources(
            hasDisplayName = account.displayName?.nonBlank() != null,
            hasRemoteName = remote?.string("name") != null,
            hasLocalName = local?.name?.nonBlank() != null,
            hasProviderName = ProfileIdentity.bestProvider(providers)?.displayName?.nonBlank() != null,
            hasEmail = email != null,
            hasRemoteProfile = remote != null,
            isAnonymous = account.isAnonymous,
            providerIds = providers.map { it.providerId }
        )
        val outcome = if (remote == null) {
            "No readable profile document, so a name-less merge would hit the create rule; " +
                "nothing written remotely."
        } else {
            "Merging the fields that are known into the existing document."
        }
        logger.w(TAG, "No name could be derived; $sources. $outcome")

        if (remote != null) {
            val patch = buildMap<String, Any> {
                email?.takeIf { it != remote.string("email") }?.let { put("email", it) }
                if (remote.string("id") == null) put("id", uid)
                if (remote.string("firebaseUid") == null) put("firebaseUid", uid)
                photoUrl?.takeIf { it != remote.string("profilePhotoUrl") }
                    ?.let { put("profilePhotoUrl", it) }
            }
            if (patch.isNotEmpty()) {
                firestoreUserDataSource.updateUser(uid, patch).onFailure {
                    logger.e(TAG, "Failed to merge the name-less profile into Firestore", it)
                }
            }
        }

        // Only an existing local row is touched. Creating one whose `name` is blank would
        // put a nameless user into every list that reads Room, which is worse than the gap.
        if (local != null) {
            val updated = local.copy(
                email = email ?: local.email,
                profilePhotoUrl = photoUrl ?: local.profilePhotoUrl
            )
            if (updated != local) userDao.insertUser(updated)
        }
    }

    /**
     * The identity [ensureProfile] resolved, on its way to both stores.
     *
     * Grouped rather than passed as three loose parameters so the two writers below stay
     * under detekt's parameter-count limit, and so a fourth identity field can be added
     * later without touching their signatures.
     */
    private data class ResolvedIdentity(
        val name: String,
        val email: String,
        val photoUrl: String?
    )

    /**
     * The remote document, local row and linked-provider data [ensureProfile] reads once and
     * hands to [writeIdentityWithoutName], for the same reason [ResolvedIdentity] exists:
     * one parameter instead of three keeps that function under detekt's parameter-count
     * limit.
     */
    private data class ProfileSnapshot(
        val remote: Map<String, Any?>?,
        val local: UserEntity?,
        val providers: List<ProfileIdentity.ProviderIdentity>
    )

    /**
     * Merges the identity keys that are missing or stale into `users/{uid}`.
     *
     * `id` and `firebaseUid` are only added when the document does not carry them:
     * `toUser` reads `id` back and would otherwise mint a random UUID for the
     * local row, and the `users` rules require `firebaseUid`, when present, to equal the
     * caller's UID.
     *
     * `profilePhotoUrl` is only added when this session actually resolved one, so an
     * email/password sign-in — where Firebase Auth reports no photo at all — cannot blank
     * out an avatar a Google session stored earlier.
     */
    private suspend fun writeRemoteProfile(
        uid: String,
        remote: Map<String, Any?>?,
        identity: ResolvedIdentity
    ) {
        val patch = buildMap<String, Any> {
            if (remote?.string("name") != identity.name) put("name", identity.name)
            if (remote?.string("email") != identity.email.nonBlank()) put("email", identity.email)
            if (remote?.string("id") == null) put("id", uid)
            if (remote?.string("firebaseUid") == null) put("firebaseUid", uid)
            identity.photoUrl
                ?.takeIf { it != remote?.string("profilePhotoUrl") }
                ?.let { put("profilePhotoUrl", it) }
        }
        if (patch.isEmpty()) return

        firestoreUserDataSource.updateUser(uid, patch)
            .onFailure { logger.e(TAG, "Failed to merge the profile into Firestore", it) }
    }

    /**
     * Mirrors the same identity into Room, so the local picture agrees with the remote one.
     *
     * An existing row is `copy()`-ed rather than rebuilt, so role, colour, calendar
     * settings, `partnerId`, the FCM token, the health consent, and this same fresh-row branch's
     * own `dateOfBirth`/`phone` survive the REPLACE insert.
     * The photo is only overwritten when one was resolved, for the same no-downgrade reason
     * as the remote patch.
     *
     * The fresh-row branch seeds `dateOfBirth`, `phone` and the health consent from [remote] for
     * the same reason it already seeds `partnerId`: a reinstall calls this before
     * anything else has a chance to populate Room, and [toUser] — the mapper that *does* read
     * these fields — is only ever used for [getRemoteUserProfile]'s read-only co-parent view,
     * never to persist. Leaving them at the entity defaults here meant a reinstalled device
     * created an empty local row, and the next unrelated field edit pushed that emptiness back
     * over the real values in Firestore via `updateUser`'s `set(merge)` — permanent data loss
     * for a field nothing else ever writes on its own.
     */
    private suspend fun writeLocalProfile(
        uid: String,
        remote: Map<String, Any?>?,
        local: UserEntity?,
        identity: ResolvedIdentity
    ) {
        val updated = local?.copy(
            name = identity.name,
            email = identity.email,
            profilePhotoUrl = identity.photoUrl ?: local.profilePhotoUrl,
            // The onboarding marker only ever moves from blank to set, and the server holds it: a
            // row seeded while the document could not be read lacks it, and keeping that blank
            // would walk a parent who has finished onboarding through it again at the next start.
            onboardingCompletedAt = local.onboardingCompletedAt?.nonBlank()
                ?: remote?.string("onboardingCompletedAt")
        ) ?: UserEntity(
            id = uid,
            email = identity.email,
            name = identity.name,
            role = remote?.string("role") ?: DEFAULT_ROLE,
            colorCode = remote?.string("colorCode") ?: DEFAULT_COLOR_CODE,
            profilePhotoUrl = identity.photoUrl,
            googleCalendarSyncEnabled = remote?.get("googleCalendarSyncEnabled") as? Boolean ?: false,
            googleCalendarId = remote?.string("googleCalendarId"),
            partnerId = remote?.string("partnerId"),
            partnerIdsJson = StoredJson.encode(StoredJson.strings, remote?.partnerUids().orEmpty()),
            fcmToken = remote?.string("fcmToken"),
            dateOfBirth = remote?.string("dateOfBirth"),
            phone = remote?.string("phone"),
            onboardingCompletedAt = remote?.string("onboardingCompletedAt"),
            // No `?: local?.caresForKinds`: this whole constructor is the right-hand side of
            // `local?.copy(…) ?:`, so it runs only when `local` is null and the fallback could
            // never fire. The protection it was reaching for is already there — the `copy`
            // branch does not touch `caresForKinds` at all, so a co-parent's build that never
            // writes the field cannot clear the answer this device holds.
            caresForKinds = remote?.string("caresFor"),
            // Same reasoning as `caresForKinds` above, plus one of its own: the fallback is the
            // *column* default rather than a literal, so "what an account with no answer gets"
            // is stated in exactly one place — the v32→v33 migration.
            countryCode = remote?.string("countryCode")?.takeIf { it.isNotBlank() }
                ?: HolidayCountry.Default.code,
            // Restored for the reason the country is: a reinstall must not quietly drop the
            // Land's holidays. Blank is "none", which is also what an older build's document
            // (no such key) reads as.
            regionCode = remote?.string("regionCode")?.takeIf { it.isNotBlank() },
            // Restored so a reinstalled phone does not ask a parent who already agreed again.
            healthConsentVersion = remote?.healthConsent()?.version,
            healthConsentAtMillis = remote?.healthConsent()?.atMillis
        )
        if (updated != local) userDao.insertUser(updated)
    }

    override suspend fun updateUser(user: User) {
        try {
            userDao.updateUser(user.toEntity())
        } catch (e: Exception) {
            logger.e("UserRepository", "Failed to update user in local database", e)
            throw e
        }

        // Also sync to Firestore
        val signedInUid = firebaseAuthService.getCurrentUid()
        if (signedInUid != null) {
            try {
                // `role` is deliberately absent, and this is load-bearing rather than tidy.
                //
                // The parent slot is assigned by the server — `assignSlots` in
                // `functions/index.js`, inside the `acceptPairingInvitation` transaction — and
                // no client ever chooses one. Room's copy is a *mirror* that the accept path
                // does not write (see `ParentSlotMigrator.reslotIfSlotChanged`, which documents
                // why `User.role` cannot be trusted as a change detector), so it stays at the
                // pre-pairing value until a sync happens to refresh it.
                //
                // Sending it back was therefore an overwrite of the server's answer with a
                // stale guess. `updateFcmToken` below reads Room, copies one field and calls
                // this method, so an ordinary token refresh shortly after pairing pushed the
                // accepter's *old* slot over the `dad` the transaction had just written. The
                // next sync read that value back, Room agreed with it, and the pair was left
                // with both parents in slot 1 — permanently, self-consistently, and silently.
                // `momDayIndices` means "the days slot 1 has custody", so a pair in that state
                // has a custody pattern that distinguishes nobody.
                //
                // **`partnerId` is absent for the same reason, and it became load-bearing the
                // day a person could have two co-parents.** The field is server-managed —
                // `acceptPairingInvitation` and `unpairCoParent` own it, alongside
                // `partnerIds` — and locally it no longer even means the same thing: Room's
                // copy is *which family this device is showing* (`SelectedFamilySource`).
                // Sending that back would publish a per-device UI choice into a document the
                // co-parent reads, and would overwrite the server's answer with it.
                //
                // This is a `set(..., merge)` (see `FirestoreUserDataSource.updateUser`), so
                // omitting the key leaves the stored slot untouched rather than clearing it.
                val userData = mapOf(
                    "id" to user.id,
                    "firebaseUid" to signedInUid, // Required by Firestore security rules
                    "email" to user.email,
                    "name" to user.name,
                    "colorCode" to user.colorCode,
                    "profilePhotoUrl" to (user.profilePhotoUrl ?: ""),
                    "googleCalendarSyncEnabled" to user.googleCalendarSyncEnabled,
                    "googleCalendarId" to (user.googleCalendarId ?: ""),
                    "fcmToken" to (user.fcmToken ?: ""),
                    "dateOfBirth" to (user.dateOfBirth?.let(IsoText::date) ?: ""),
                    "phone" to (user.phone ?: ""),
                    // The parent's own health data was removed (GDPR data minimisation): the
                    // co-parent can read this document. Every save erases what an older build
                    // left behind, and `firestore.rules` refuses a write that adds either key.
                    // `healthDataConsent` is deliberately absent: only `setHealthConsent` writes
                    // it, so an ordinary save from a row that has not caught up with another
                    // device cannot withdraw or grant it.
                    "allergies" to ServerValue.Delete,
                    "medicalProfile" to ServerValue.Delete,
                    "onboardingCompletedAt" to (user.onboardingCompletedAt ?: ""),
                    // A string of constant names, not a list: the co-parent reads it to decide
                    // whether to show child records, and the two halves must agree on one shape.
                    "caresFor" to (FamilyKind.toStored(user.caresFor) ?: ""),
                    // Written so a reinstall or a second device restores the country rather than
                    // silently reverting to Czechia. Nothing else reads it: which holidays a
                    // parent sees is their own business, not their co-parent's.
                    "countryCode" to user.countryCode,
                    // Beside the country and for the same reason. `""` rather than a missing key
                    // for "nationwide": this is a merge, so an omitted key would leave a region
                    // the parent has since cleared in place for the next reinstall to restore.
                    "regionCode" to (user.regionCode ?: "")
                )
                firestoreUserDataSource.updateUser(signedInUid, userData).getOrThrow()
                mirrorCaresForToFamily(signedInUid, user)
            } catch (e: Exception) {
                logger.e("UserRepository", "Failed to sync user update to Firestore", e)
                // Don't throw here - local update succeeded, Firestore sync failed
            }
        }
    }

    /**
     * Copies this parent's `caresFor` answer onto their family, alongside their profile.
     *
     * "Children, pets, or both" stopped being a fact about a person the moment somebody can
     * co-parent with two others: a man with children by one woman and a dog with another would
     * otherwise get child sections in the pet family, because the app shows the *union* of the
     * pair's two answers (docs/DESIGN-multi-family.md, M-3). The family's copy is the one that
     * will be read; the profile's stays written until M-5 so a co-parent on an older build,
     * which knows nothing about `families`, still sees the answer change.
     *
     * Here rather than in the two screens that collect the answer — Settings and the onboarding
     * wizard — because this is the single choke point through which a parent's answer changes,
     * and two call sites is two places that must both remember. The same reasoning
     * `ParentsSource` exists for.
     *
     * A failure is logged and swallowed, matching the profile write above: the local row is
     * already correct, and the ordinary failure here is not a defect but a pair whose
     * `families/{id}` does not exist yet — everyone who paired before it was introduced, until
     * the `backfillFamilyDocuments` pass runs. Nothing reads the family's copy yet, so a miss
     * costs nothing today; what it must not do is fail the profile write that already landed.
     */
    private suspend fun mirrorCaresForToFamily(uid: String, user: User) {
        val familyId = FamilyKey.orNull(uid, user.partnerId) ?: return
        runCatching {
            firestoreFamilyDataSource
                .setCaresFor(familyId, uid, FamilyKind.toStored(user.caresFor) ?: "")
        }.onFailure { e ->
            logger.w(
                "UserRepository",
                "caresFor not mirrored to the family document; the profile copy stands",
                e
            )
        }
    }

    /**
     * Records or clears this parent's child-health consent, in Room and then in Firestore.
     *
     * Room first, through a targeted update, so the medical sections lock or unlock at once.
     * Firestore second, as a merge of the one key — a map when given, `ServerValue.Delete` when
     * withdrawn. The remote write is what makes the consent demonstrable and what a second device
     * reads back; offline, Firestore queues it and every later read on this device already sees
     * it, so a read of the document in between cannot restore a withdrawn consent. A failure is logged, not
     * thrown: the local answer stands and the next call retries.
     */
    override suspend fun setHealthConsent(consent: HealthConsent?) {
        val uid = firebaseAuthService.getCurrentUid() ?: return
        val changed = userDao.setHealthConsent(uid, consent?.version, consent?.atMillis)
        if (changed == 0) logger.w(TAG, "No local profile row to record the health consent on")
        val value: Any = consent?.let {
            mapOf(HEALTH_CONSENT_VERSION_KEY to it.version, HEALTH_CONSENT_AT_KEY to it.atMillis)
        } ?: ServerValue.Delete
        firestoreUserDataSource.updateUser(uid, mapOf(HEALTH_CONSENT_KEY to value))
            .onFailure { logger.e(TAG, "Failed to write the health consent to Firestore", it) }
    }

    override suspend fun getAiConsent(): AiConsent? {
        val uid = firebaseAuthService.getCurrentUid() ?: return null
        return firestoreUserDataSource.getUserById(uid)?.aiConsent()
    }

    /**
     * No Room write: nothing on the device decides from a stored copy whether a request is allowed —
     * the server does, from the document — so the one remote key is the whole record. A merge of
     * that key alone, like [setHealthConsent]'s, so no profile field moves with it.
     */
    override suspend fun setAiConsent(version: Int?): Boolean {
        val uid = firebaseAuthService.getCurrentUid() ?: return false
        val value: Any = version?.let {
            mapOf(AI_CONSENT_VERSION_KEY to it, AI_CONSENT_AT_KEY to ServerValue.ServerTimestamp)
        } ?: ServerValue.Delete
        return firestoreUserDataSource.updateUser(uid, mapOf(AI_CONSENT_KEY to value))
            .onFailure { logger.e(TAG, "Failed to write the AI consent to Firestore", it) }
            .isSuccess
    }

    /**
     * No Room write, as [setAiConsent]: the titles consent is read from the profile by the phone
     * that grants a share in titles mode (`CalendarShareStore`), inside the transaction that grants
     * it. A merge of the one key, so no profile field moves with it.
     */
    override suspend fun setCalendarTitlesConsent(version: Int?): Boolean {
        val uid = firebaseAuthService.getCurrentUid() ?: return false
        val value: Any = version?.let {
            mapOf(
                CalendarTitlesConsentField.VERSION to it,
                CalendarTitlesConsentField.GRANTED_AT to ServerValue.ServerTimestamp
            )
        } ?: ServerValue.Delete
        return firestoreUserDataSource.updateUser(uid, mapOf(CalendarTitlesConsentField.KEY to value))
            .onFailure { logger.e(TAG, "Failed to write the calendar titles consent to Firestore", it) }
            .isSuccess
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeCalendarTitlesConsent(): Flow<Int?> = observeCurrentUserId()
        .flatMapLatest { uid ->
            if (uid == null) {
                flowOf(null)
            } else {
                firestoreUserDataSource.observeUser(uid)
                    .map { CalendarTitlesConsentField.versionIn(it) }
                    .catch { failure ->
                        logger.w(TAG, "The calendar titles consent could not be read", failure)
                        emit(null)
                    }
            }
        }
        .distinctUntilChanged()

    override suspend fun deleteUser(id: String) {
        userDao.deleteUserById(id)
    }

    override suspend fun updateFcmToken(token: String) {
        val uid = firebaseAuthService.getCurrentUid() ?: return
        val currentUser = getUserById(uid) ?: return

        val updatedUser = currentUser.copy(fcmToken = token)
        updateUser(updatedUser)
    }

    /**
     * One read of the profile and, when its `timeZone` is not [zone], a merge of that key alone.
     * Never into a document that is missing (the create rule asks for a name, which this does
     * not write) or that could not be read: [ensureProfile] runs first and makes it, and the next
     * start retries. `firestore.rules` bounds the value to a non-empty text of 64 characters at
     * most, so a longer one is not sent.
     */
    override suspend fun recordTimeZone(zone: String) {
        if (zone.isBlank() || zone.length > TIME_ZONE_MAX_LENGTH) return
        try {
            val uid = firebaseAuthService.getCurrentUid()
            // Read only for a signed-in account; a missing or unreadable profile is null.
            val stored = uid?.let { firestoreUserDataSource.readUserOrThrow(it) }
            if (uid != null && stored != null && stored[TIME_ZONE_KEY] != zone) {
                firestoreUserDataSource.updateUser(uid, mapOf(TIME_ZONE_KEY to zone))
                    .onFailure { logger.e(TAG, "Failed to write the time zone to Firestore", it) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.e(TAG, "Failed to record the time zone", e)
        }
    }

    override suspend fun getRemoteUserProfile(uid: String): User? {
        return try {
            firestoreUserDataSource.getUserById(uid)?.toUser()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception
        ) {
            logger.e(TAG, "Failed to read the remote profile", e)
            null
        }
    }

    /** This string unless it is blank, in which case null. */
    private fun String.nonBlank(): String? = takeIf { it.isNotBlank() }

    /** The value at [key] as a non-blank string, or null. */
    private fun Map<String, Any?>.string(key: String): String? = (this[key] as? String)?.nonBlank()

    /**
     * Maps UserEntity to User domain model.
     */
    private fun UserEntity.toDomain(): User {
        return User(
            id = id,
            email = email,
            name = name,
            role = role,
            colorCode = colorCode,
            profilePhotoUrl = profilePhotoUrl,
            googleCalendarSyncEnabled = googleCalendarSyncEnabled,
            googleCalendarId = googleCalendarId,
            partnerId = partnerId,
            partnerIds = StoredJson.decodeOrNull(StoredJson.strings, partnerIdsJson).orEmpty(),
            fcmToken = fcmToken,
            dateOfBirth = parseProfileDate(dateOfBirth),
            phone = phone,
            onboardingCompletedAt = onboardingCompletedAt,
            caresFor = FamilyKind.fromStored(caresForKinds),
            countryCode = countryCode,
            regionCode = regionCode,
            healthConsent = healthConsentVersion?.let { version ->
                healthConsentAtMillis?.let { atMillis -> HealthConsent(version, atMillis) }
            }
        )
    }

    /**
     * Maps User domain model to UserEntity.
     */
    private fun User.toEntity(): UserEntity {
        return UserEntity(
            id = id,
            email = email,
            name = name,
            role = role,
            colorCode = colorCode,
            profilePhotoUrl = profilePhotoUrl,
            googleCalendarSyncEnabled = googleCalendarSyncEnabled,
            googleCalendarId = googleCalendarId,
            partnerId = partnerId,
            partnerIdsJson = StoredJson.encode(StoredJson.strings, partnerIds),
            fcmToken = fcmToken,
            dateOfBirth = dateOfBirth?.let(IsoText::date),
            phone = phone,
            onboardingCompletedAt = onboardingCompletedAt,
            caresForKinds = FamilyKind.toStored(caresFor),
            countryCode = countryCode,
            regionCode = regionCode,
            healthConsentVersion = healthConsent?.version,
            healthConsentAtMillis = healthConsent?.atMillis
        )
    }

    /**
     * The co-parents a `users/{uid}` document names, in either shape it may carry.
     *
     * `partnerIds` is the answer; the singular `partnerId` is a fallback for a document written
     * before the array existed, and the two are **unioned** rather than one winning, so a
     * document caught mid-migration names both. The same rule `functions/index.js` follows in
     * `partnersOf`, and it has to be the same rule: the client and the callables must not
     * disagree about who somebody co-parents with.
     */
    private fun Map<String, Any?>.partnerUids(): List<String> {
        val many = (this["partnerIds"] as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        val one = listOfNotNull(this["partnerId"] as? String)
        return (many + one).filter { it.isNotBlank() }.distinct()
    }

    /**
     * Maps Firestore user data to User domain model.
     */
    private fun Map<String, Any?>.toUser(): User {
        return User(
            id = this["id"] as? String ?: Uuid.random().toString(),
            email = this["email"] as? String ?: "",
            name = this["name"] as? String ?: "",
            role = this["role"] as? String ?: "mom",
            colorCode = this["colorCode"] as? String ?: "#FF4081",
            countryCode = (this["countryCode"] as? String)?.takeIf { it.isNotBlank() }
                ?: HolidayCountry.Default.code,
            regionCode = (this["regionCode"] as? String)?.takeIf { it.isNotBlank() },
            profilePhotoUrl = this["profilePhotoUrl"] as? String,
            googleCalendarSyncEnabled = this["googleCalendarSyncEnabled"] as? Boolean ?: false,
            googleCalendarId = this["googleCalendarId"] as? String,
            partnerId = this["partnerId"] as? String,
            partnerIds = partnerUids(),
            fcmToken = this["fcmToken"] as? String,
            dateOfBirth = parseProfileDate(this["dateOfBirth"] as? String),
            phone = (this["phone"] as? String)?.takeIf { it.isNotBlank() },
            onboardingCompletedAt = (this["onboardingCompletedAt"] as? String)?.takeIf { it.isNotBlank() },
            caresFor = FamilyKind.fromStored(this["caresFor"] as? String),
            healthConsent = healthConsent()
        )
    }

    /**
     * The `healthDataConsent` map this document carries, or null when it carries none or one of
     * the wrong shape. Firestore hands integers back as `Long`, hence the `Number` casts.
     */
    private fun Map<String, Any?>.healthConsent(): HealthConsent? {
        val stored = this[HEALTH_CONSENT_KEY] as? Map<*, *>
        val version = (stored?.get(HEALTH_CONSENT_VERSION_KEY) as? Number)?.toInt()
        val atMillis = (stored?.get(HEALTH_CONSENT_AT_KEY) as? Number)?.toLong()
        return if (version != null && atMillis != null) HealthConsent(version, atMillis) else null
    }

    /**
     * The `aiConsent` map this document carries, or null when it carries none or one without a
     * version. `grantedAt` is a server `Timestamp` as this build writes it, or epoch millis as the
     * callable also accepts; one still pending on this device reads as null.
     */
    private fun Map<String, Any?>.aiConsent(): AiConsent? {
        val stored = this[AI_CONSENT_KEY] as? Map<*, *> ?: return null
        val version = (stored[AI_CONSENT_VERSION_KEY] as? Number)?.toInt() ?: return null
        val grantedAt = when (val at = stored[AI_CONSENT_AT_KEY]) {
            is FirestoreTimestamp -> at.toEpochMillis()
            is Number -> at.toLong()
            else -> null
        }
        return AiConsent(version, grantedAt)
    }

    private companion object {
        const val TAG = "UserRepository"

        /** `users/{uid}.aiConsent` and its two keys: the contract the `aiAssist` callable reads. */
        const val AI_CONSENT_KEY = "aiConsent"
        const val AI_CONSENT_VERSION_KEY = "version"
        const val AI_CONSENT_AT_KEY = "grantedAt"

        /** Same defaults [toUser] applies to a Firestore document that omits them. */
        const val DEFAULT_ROLE = "mom"
        const val DEFAULT_COLOR_CODE = "#FF4081"

        /** How many times [ensureProfile] reads `users/{uid}` before writing without it. */
        const val PROFILE_READ_ATTEMPTS = 5

        /** The pause after the first failed read; each later one waits that much longer. */
        const val PROFILE_READ_RETRY_MILLIS = 1_000L

        /** `users/{uid}.timeZone`: an IANA zone name, at most this long (`firestore.rules`). */
        const val TIME_ZONE_KEY = "timeZone"
        const val TIME_ZONE_MAX_LENGTH = 64

        /** `users/{uid}.healthDataConsent` and its two keys; `firestore.rules` bounds the shape. */
        const val HEALTH_CONSENT_KEY = "healthDataConsent"
        const val HEALTH_CONSENT_VERSION_KEY = "version"
        const val HEALTH_CONSENT_AT_KEY = "atMillis"
    }
}
