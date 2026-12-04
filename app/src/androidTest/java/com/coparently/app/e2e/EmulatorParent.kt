package com.coparently.app.e2e

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.room.Room
import com.coparently.app.BuildConfig
import com.coparently.app.data.availability.AvailabilityFlags
import com.coparently.app.data.availability.AvailabilityPublisher
import com.coparently.app.data.availability.AvailabilitySource
import com.coparently.app.data.availability.CalendarShareStore
import com.coparently.app.data.chat.ChatAttachmentOutbox
import com.coparently.app.data.crashlytics.CrashlyticsManager
import com.coparently.app.data.documents.FamilyDocumentIndex
import com.coparently.app.data.documents.FamilyDocumentIndexCache
import com.coparently.app.data.documents.FamilyDocumentRepositoryImpl
import com.coparently.app.data.export.ExportReceipts
import com.coparently.app.data.family.KnownFamilies
import com.coparently.app.data.family.SelectedFamilySource
import com.coparently.app.data.files.AndroidPickedFiles
import com.coparently.app.data.files.FirebaseStorageBucket
import com.coparently.app.data.files.SharedFileCache
import com.coparently.app.data.files.SharedFileStager
import com.coparently.app.data.files.SharedFileStorage
import com.coparently.app.data.files.StoredRecordFamilies
import com.coparently.app.data.local.CoPlanlyDatabase
import com.coparently.app.data.local.preferences.EncryptedPreferences
import com.coparently.app.data.payment.PaymentStore
import com.coparently.app.data.platform.AndroidAppDirectories
import com.coparently.app.data.platform.AppDirectories
import com.coparently.app.data.remote.firebase.AndroidCallableFunctions
import com.coparently.app.data.remote.firebase.CallableFunctions
import com.coparently.app.data.remote.firebase.FcmService
import com.coparently.app.data.remote.firebase.FirebaseAuthService
import com.coparently.app.data.remote.firebase.FirebaseImageStorage
import com.coparently.app.data.remote.firebase.FirestoreChangeRequestDataSource
import com.coparently.app.data.remote.firebase.FirestoreChildInfoDataSource
import com.coparently.app.data.remote.firebase.FirestoreClient
import com.coparently.app.data.remote.firebase.FirestoreCustodyDataSource
import com.coparently.app.data.remote.firebase.FirestoreEventDataSource
import com.coparently.app.data.remote.firebase.FirestoreEventVersionDataSource
import com.coparently.app.data.remote.firebase.FirestoreExpenseDataSource
import com.coparently.app.data.remote.firebase.FirestoreFamilyDataSource
import com.coparently.app.data.remote.firebase.FirestoreFamilySettingsDataSource
import com.coparently.app.data.remote.firebase.FirestoreMessageDataSource
import com.coparently.app.data.remote.firebase.FirestoreParentingPlanDataSource
import com.coparently.app.data.remote.firebase.FirestorePetDataSource
import com.coparently.app.data.remote.firebase.FirestoreRequestDeadlineDataSource
import com.coparently.app.data.remote.firebase.FirestoreUserDataSource
import com.coparently.app.data.remote.firebase.PairingFunctions
import com.coparently.app.data.remote.firebase.firestoreClientOf
import com.coparently.app.data.repository.AndroidPairingWording
import com.coparently.app.data.repository.CalendarFeedRepositoryImpl
import com.coparently.app.data.repository.ChangeRequestRepositoryImpl
import com.coparently.app.data.repository.ChildInfoRepositoryImpl
import com.coparently.app.data.repository.ConversationMigrator
import com.coparently.app.data.repository.CustodyModelRepository
import com.coparently.app.data.repository.EventRepositoryImpl
import com.coparently.app.data.repository.ExpenseRepositoryImpl
import com.coparently.app.data.repository.FamilySettingsRepository
import com.coparently.app.data.repository.FriendRepositoryImpl
import com.coparently.app.data.repository.GuestRepositoryImpl
import com.coparently.app.data.repository.MessageRepositoryImpl
import com.coparently.app.data.repository.PairingRepositoryImpl
import com.coparently.app.data.repository.ParentSlotMigrator
import com.coparently.app.data.repository.ParentingPlanRepository
import com.coparently.app.data.repository.PetRepositoryImpl
import com.coparently.app.data.repository.PostPairingConversationSetup
import com.coparently.app.data.repository.ProfessionalRepositoryImpl
import com.coparently.app.data.repository.RequestDeadlineRepositoryImpl
import com.coparently.app.data.repository.UserRepositoryImpl
import com.coparently.app.data.requests.RequestClockActions
import com.coparently.app.data.requests.RequestClockKeeper
import com.coparently.app.data.requests.RequestRecords
import com.coparently.app.data.requests.RequestTelling
import com.coparently.app.data.requests.RequestTime
import com.coparently.app.data.security.EncryptionManager
import com.coparently.app.data.session.AccountSwitchGuard
import com.coparently.app.data.session.DeviceTraces
import com.coparently.app.data.stickers.ParentRoles
import com.coparently.app.data.stickers.StickerStore
import com.coparently.app.data.support.SupportAgreementStore
import com.coparently.app.data.sync.ConflictResolver
import com.coparently.app.data.sync.FamilyIdBackfill
import com.coparently.app.data.sync.SyncRequester
import com.coparently.app.data.sync.SyncService
import com.coparently.app.data.versions.EventVersionRecorder
import com.coparently.app.di.koin.FUNCTIONS_REGION
import com.coparently.app.domain.activity.ActivityAnnouncer
import com.coparently.app.domain.chat.AttachmentUploadGate
import com.coparently.app.domain.family.FamilyKey
import com.coparently.app.domain.model.Message
import com.coparently.app.domain.model.PairingState
import com.coparently.app.domain.repository.RequestDeadlineRepository
import com.coparently.app.presentation.common.ParentsSource
import com.coparently.app.testing.NoFcm
import com.coparently.app.testing.NoReminders
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.storage.FirebaseStorage
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * One parent's phone, in one process: a Firebase app of its own, a Room database of its own, and
 * the production data layer wired over both.
 *
 * **Why not the Koin graph.** A process has one global Koin graph, and the scenario needs two of
 * everything — two signed-in accounts, two Firestore clients with separate caches, two Room
 * files. So each parent is a *named* [FirebaseApp] (`FirebaseApp.initializeApp(context, options,
 * name)`), and the repositories are built by hand from the same constructors the graph calls. That
 * leaves the ordinary instrumented job exactly as it was: nothing here is a Koin module, so
 * `fakeFirebaseModule` still overrides `firebaseModule` for every test `KoinTestRule` starts, and
 * no `google-services.json` is involved on either side.
 *
 * **What is real and what is not.** Every class that reads or writes Firestore, Auth, Functions or
 * Room is the production class: the data sources, `EventRepositoryImpl`, `ExpenseRepositoryImpl`,
 * `MessageRepositoryImpl`, `PairingRepositoryImpl` (which drives the real `acceptPairingInvitation`
 * callable), `UserRepositoryImpl`, `SelectedFamilySource`, `ParentsSource` and `ActivityAnnouncer`.
 * `SharedFileStorage`, `ChatAttachmentOutbox`, `SharedFileCache` and `FamilyDocumentRepositoryImpl`
 * are production too, over the Storage emulator, each phone with its own `files` and `cache`, and
 * so are the repositories for children, pets, change requests, the custody schedule, the
 * expense split, the parenting plan, calendar friends, professionals, guests, calendar feeds and
 * export receipts — every feature two phones share has its production writer here, so a
 * two-parent test of it exercises what ships (`tools/e2e/coverage.json` says which test
 * does).
 * [FcmService] is the real one too, over an SDK with no FCM ([NoFcm]): the `notification_queue`
 * document a push leaves behind is the production write and [queuedFor] reads it back; only the
 * delivery is missing, because FCM has no emulator. Two collaborators are stand-ins:
 * `CrashlyticsManager` (a relaxed mock — telemetry has no place in a test) and [SyncRequester]
 * (a no-op — it enqueues WorkManager, whose `SyncService` would need the whole graph). The Room
 * database is in memory and unencrypted, which is the one
 * thing the `instrumented` job's SQLCipher coverage already owns.
 *
 * @property name The display name this parent signs up with, which becomes their profile name.
 */
class EmulatorParent private constructor(
    val name: String,
    private val context: Context,
    val app: FirebaseApp
) : Closeable {

    val auth: FirebaseAuth = FirebaseAuth.getInstance(app)
    val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(app)
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance(app, FUNCTIONS_REGION)
    val storage: FirebaseStorage = FirebaseStorage.getInstance(app)

    /**
     * [firestore] as `shared-data`'s data sources call it: GitLive's Firestore over this phone's own
     * named instance, exactly as the app's `platformDataModule` wraps its default one.
     */
    val documents: FirestoreClient = firestoreClientOf(firestore)

    /** [functions] as the callables' wrappers call it, on the Android SDK as in the app. */
    private val callables: CallableFunctions = AndroidCallableFunctions(functions)

    /**
     * This phone's own `files` and `cache` directories. Both parents run in one app process, and
     * the chat outbox and the verified-download cache live under those two directories: shared,
     * Bob would "open" Alice's attachment from the copy her upload left behind and never download
     * it. Everything that touches files is given this context; nothing else needs it.
     */
    private val fileContext: Context = PhoneDirectories(context, name)

    /** [fileContext]'s directories, as `shared-data`'s classes ask for them. */
    private val directories: AppDirectories = AndroidAppDirectories(fileContext)

    /** This phone's Room database. In memory: each test starts from an empty install. */
    val database: CoPlanlyDatabase =
        Room.inMemoryDatabaseBuilder(context, CoPlanlyDatabase::class.java).build()

    val authService = FirebaseAuthService(auth)
    val eventDataSource = FirestoreEventDataSource(documents)
    private val userDataSource = FirestoreUserDataSource(documents)
    private val messageDataSource = FirestoreMessageDataSource(documents)

    val sharedFileStorage = SharedFileStorage(FirebaseStorageBucket(storage))
    val sharedFileCache = SharedFileCache(directories, sharedFileStorage)
    private val stager = SharedFileStager(AndroidPickedFiles(fileContext))

    /** The production record-photo storage (L-4): medical, pet, receipt and event photos. */
    val photoStorage = FirebaseImageStorage(
        fileContext,
        authService,
        database.userDao(),
        sharedFileStorage,
        sharedFileCache,
        StoredRecordFamilies(database.expenseDao(), database.childInfoDao(), database.petDao(), database.eventDao())
    )

    /** The production chat outbox: stages a file, uploads it, then lets the message be written. */
    val attachmentOutbox = ChatAttachmentOutbox(directories, stager, sharedFileStorage, sharedFileCache, authService)

    /** This phone's plaintext files and notifications, as account deletion clears them. */
    val deviceTraces = DeviceTraces(fileContext)

    /** Sits in front of [attachmentOutbox] so a test can make this phone's uploads fail. */
    val uploads = SwitchableUploads(attachmentOutbox)

    val messageRepository = MessageRepositoryImpl(database.messageDao(), authService, messageDataSource, uploads)

    /** The production vault: Firestore index, Storage bytes, Room cache of the index. */
    val documentRepository = FamilyDocumentRepositoryImpl(
        directories = directories,
        index = FamilyDocumentIndex(documents, FamilyDocumentIndexCache(database.familyDocumentCacheDao())),
        authService = authService,
        stager = stager,
        storage = sharedFileStorage,
        cache = sharedFileCache
    )

    /**
     * A store of this phone's own: two instances over one file would each keep their own map and
     * overwrite each other's writes (SEC-5's store is a sealed snapshot, not a shared file).
     */
    val encryptedPreferences = EncryptedPreferences(
        context = fileContext,
        encryptionManager = EncryptionManager(context)
    )

    /**
     * The production push writer over an SDK with no FCM ([NoFcm]): what a repository queues in
     * `notification_queue` is the real document the rules check; only its delivery, which has no
     * emulator, is missing. Read back with [queuedFor].
     */
    val fcmService = FcmService(NoFcm.messaging(), firestore, authService, encryptedPreferences)

    val userRepository = UserRepositoryImpl(
        userDao = database.userDao(),
        firebaseAuthService = authService,
        firestoreUserDataSource = userDataSource,
        firestoreFamilyDataSource = FirestoreFamilyDataSource(documents),
        fcmService = fcmService
    )

    private val announcer = ActivityAnnouncer(messageRepository, userRepository)

    val eventVersionRecorder = EventVersionRecorder(
        outboxDao = database.eventVersionOutboxDao(),
        userDao = database.userDao(),
        remote = FirestoreEventVersionDataSource(documents)
    )

    val eventRepository = EventRepositoryImpl(
        eventDao = database.eventDao(),
        userDao = database.userDao(),
        firebaseAuthService = authService,
        firestoreEventDataSource = eventDataSource,
        activityAnnouncer = announcer,
        eventVersionRecorder = eventVersionRecorder,
        fcmService = fcmService
    )

    val expenseRepository = ExpenseRepositoryImpl(
        expenseDao = database.expenseDao(),
        userDao = database.userDao(),
        firebaseAuthService = authService,
        firestoreExpenseDataSource = FirestoreExpenseDataSource(documents),
        activityAnnouncer = announcer,
        fcmService = fcmService
    )

    val selectedFamilySource = SelectedFamilySource(
        userDao = database.userDao(),
        firebaseAuthService = authService,
        firestoreUserDataSource = userDataSource,
        encryptedPreferences = encryptedPreferences
    )

    val pairingRepository = PairingRepositoryImpl(
        firestoreClient = documents,
        authService = authService,
        pairingFunctions = PairingFunctions(callables),
        postPairingConversationSetup = PostPairingConversationSetup(
            messageRepository,
            ConversationMigrator(database.messageDao(), messageDataSource)
        ),
        userDao = database.userDao(),
        selectedFamilySource = selectedFamilySource,
        syncRequester = NoSyncRequester,
        wording = AndroidPairingWording(context)
    )

    val parentsSource = ParentsSource(userRepository, pairingRepository)

    private val custodyDataSource = FirestoreCustodyDataSource(documents)
    private val planDataSource = FirestoreParentingPlanDataSource(documents)
    private val pairingFunctions = PairingFunctions(callables)

    /** Where a repository's background work runs; cancelled in [close]. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val childInfoRepository = ChildInfoRepositoryImpl(
        childInfoDao = database.childInfoDao(),
        userDao = database.userDao(),
        firebaseAuthService = authService,
        firestoreChildInfoDataSource = FirestoreChildInfoDataSource(documents)
    )

    val petRepository = PetRepositoryImpl(
        petDao = database.petDao(),
        userDao = database.userDao(),
        firebaseAuthService = authService,
        firestorePetDataSource = FirestorePetDataSource(documents)
    )

    /**
     * Every step a request clock asks this phone to schedule (phase 3a), recorded instead of handed
     * to WorkManager: a test runs a step when it wants one rather than waiting for its time.
     */
    val requestScheduler = RecordingClockScheduler()

    /** The production request clocks (phase 3a), over this phone's Firestore. */
    val requestDeadlineRepository: RequestDeadlineRepository = RequestDeadlineRepositoryImpl(
        dataSource = FirestoreRequestDeadlineDataSource(documents),
        authService = authService
    )

    val changeRequestRepository = ChangeRequestRepositoryImpl(
        changeRequestDao = database.changeRequestDao(),
        firestoreDataSource = FirestoreChangeRequestDataSource(documents),
        firebaseAuthService = authService,
        fcmService = fcmService,
        requestDeadlines = requestDeadlineRepository
    )

    val custodyRepository = CustodyModelRepository(
        custodyModelDao = database.custodyModelDao(),
        userRepository = userRepository,
        firestoreCustodyDataSource = custodyDataSource,
        activityAnnouncer = announcer,
        fcmService = fcmService,
        requestDeadlines = requestDeadlineRepository,
        scope = scope
    )

    private val familySettingsDataSource = FirestoreFamilySettingsDataSource(documents)

    /** The money agreement; it starts a proposal's clock through [requestDeadlineRepository]. */
    val familySettingsRepository = FamilySettingsRepository(
        dataSource = familySettingsDataSource,
        userRepository = userRepository,
        preferences = encryptedPreferences,
        fcmService = fcmService,
        activityAnnouncer = announcer,
        requestDeadlines = requestDeadlineRepository
    )

    /**
     * The request clocks' records (phase 3a), over this phone's repositories, which a card's actions
     * read. No step runs on a phone: the reminders, the deadline notice and the end are the server's
     * (MON-25; iPhone phase 4 part C).
     */
    private val requestRecords = RequestRecords(
        changeRequestRepository = changeRequestRepository,
        eventRepository = eventRepository,
        eventDataSource = eventDataSource,
        custodyDataSource = custodyDataSource,
        userRepository = userRepository,
        familySettingsDataSource = familySettingsDataSource
    )

    private val requestTelling = RequestTelling(announcer, fcmService, authService)

    /**
     * What a parent does to a clock from a request's card (phase 3a): the answering parent opening
     * it, and the proposer giving the one last chance — over this phone's repositories.
     */
    val requestClockActions = RequestClockActions(
        repository = requestDeadlineRepository,
        records = requestRecords,
        telling = requestTelling,
        time = RequestTime()
    )

    /** Stickers between the parents (October 2026), over this phone's Firestore and push writer. */
    val stickerStore = StickerStore(documents, authService, userRepository, fcmService, announcer)

    /** How this parent's stickers address them: `users/{uid}.parentRole`. */
    val parentRoles = ParentRoles(documents, authService)

    /** Payments between the parents: "I paid" and "Money arrived" (25 October 2026). */
    val paymentStore = PaymentStore(documents, authService, userRepository, announcer)

    /** The family's child support agreement (25 October 2026). */
    val supportStore = SupportAgreementStore(documents, authService, userRepository, announcer)

    /** What this phone remembers of each family: the co-parent's name and the slots (schema 46). */
    val knownFamilies = KnownFamilies(database.knownFamilyDao(), userDataSource, FirestoreFamilyDataSource(documents))

    /** What each full sync does with this phone's open clocks (phase 3a). */
    val requestClockKeeper = RequestClockKeeper(
        repository = requestDeadlineRepository,
        time = RequestTime()
    )

    val parentingPlanRepository = ParentingPlanRepository(
        dao = database.parentingPlanDao(),
        remote = planDataSource,
        crashReporter = mockk<CrashlyticsManager>(relaxed = true)
    )

    val friendRepository = FriendRepositoryImpl(
        firestore = documents,
        authService = authService,
        pairingFunctions = pairingFunctions,
        selectedFamilySource = selectedFamilySource
    )

    val professionalRepository = ProfessionalRepositoryImpl(
        firestore = documents,
        authService = authService,
        pairingFunctions = pairingFunctions,
        selectedFamilySource = selectedFamilySource,
        custodyDataSource = custodyDataSource,
        planDataSource = planDataSource
    )

    val guestRepository = GuestRepositoryImpl(documents, authService, pairingFunctions)

    /** A co-parent's calendar share (December 2026): asked for, answered, narrowed and closed. */
    val calendarShareStore = CalendarShareStore(documents, authService, fcmService)

    /**
     * The owner's side of a calendar share: her busy time, read from this phone's Room through
     * [eventRepository], published for each share she granted. Both release flags on, as in a
     * debug build, but for Google imports, which no emulator run writes.
     */
    val availabilityPublisher = AvailabilityPublisher(
        events = eventRepository,
        store = calendarShareStore,
        firestore = documents,
        users = userRepository,
        prefs = encryptedPreferences,
        flags = AvailabilityFlags(sharing = true, google = false)
    )

    /** The viewer's side: the share and the owner's layer, live, as the calendar reads them. */
    val availabilitySource = AvailabilitySource(documents, calendarShareStore)

    /**
     * The sync `SyncWorker` runs, over this phone's repositories — `performFullSync()` is the one
     * call a test makes where the app would wait for the fifteen-minute tick or a push. It is
     * also the client half of several pushes (`event_updated`, `event_deleted`,
     * `child_info_updated`, `records_shared`), so a test of those runs it rather than faking them.
     */
    val syncService = SyncService(
        eventDao = database.eventDao(),
        childInfoDao = database.childInfoDao(),
        userDao = database.userDao(),
        firestoreEventDataSource = eventDataSource,
        firestoreChildInfoDataSource = FirestoreChildInfoDataSource(documents),
        firestoreUserDataSource = userDataSource,
        firebaseAuthService = authService,
        fcmService = fcmService,
        conflictResolver = ConflictResolver(),
        parentSlotMigrator = ParentSlotMigrator(
            eventDao = database.eventDao(),
            custodyModelRepository = custodyRepository,
            encryptedPreferences = encryptedPreferences
        ),
        encryptedPreferences = encryptedPreferences,
        petRepository = petRepository,
        messageRepository = messageRepository,
        changeRequestRepository = changeRequestRepository,
        parentingPlanRepository = parentingPlanRepository,
        familySettingsRepository = familySettingsRepository,
        familyIdBackfill = FamilyIdBackfill(
            eventDao = database.eventDao(),
            expenseDao = database.expenseDao(),
            budgetDao = database.budgetDao(),
            childInfoDao = database.childInfoDao(),
            petDao = database.petDao(),
            changeRequestDao = database.changeRequestDao(),
            encryptedPreferences = encryptedPreferences
        ),
        selectedFamilySource = selectedFamilySource,
        accountSwitchGuard = AccountSwitchGuard(
            fileContext,
            database,
            authService,
            encryptedPreferences,
            NoReminders,
            requestScheduler
        ),
        custodyModelRepository = custodyRepository,
        eventVersionRecorder = eventVersionRecorder,
        reminderScheduler = NoReminders,
        requestClockKeeper = requestClockKeeper,
        knownFamilies = knownFamilies
    )

    val calendarFeedRepository = CalendarFeedRepositoryImpl(callables)

    val exportReceipts = ExportReceipts(callables) { BuildConfig.EXPORT_VERIFY_URL }

    /**
     * The pushes queued for [targetUid] from this phone, as their payload maps — read as the
     * server would see them, around the rules, because `notification_queue` is not readable by
     * the addressee's client either: only Cloud Functions read it to send.
     */
    fun queuedFor(targetUid: String): List<Map<String, Any?>> =
        EmulatorEnvironment.queryAsAdmin("notification_queue", "targetUserId", targetUid)

    /** This parent's Firebase uid. Valid once [create] has returned. */
    val uid: String
        get() = checkNotNull(auth.currentUser) { "$name is not signed in" }.uid

    /**
     * Waits until this phone observes itself paired with [partnerUid], exactly as the app does.
     *
     * Collecting `observePairingState` is not a shortcut around the app: its `onEach` is where the
     * pairing is mirrored into Room, the family projection is applied and the conversation is
     * created. By the time a `Paired` value reaches this collector, that work has finished — the
     * same state the app is in once the pairing screen shows the co-parent.
     */
    suspend fun awaitPairedWith(partnerUid: String): PairingState.Paired = withTimeout(WAIT_MS) {
        pairingRepository.observePairingState()
            .filterIsInstance<PairingState.Paired>()
            .first { it.partner.id == partnerUid }
    }

    /**
     * Waits until this phone lists a family with [partnerUid], learnt the way an open app learns
     * it: from its own pairing listener, collected meanwhile as the app's screens collect it.
     *
     * [awaitPairedWith] cannot wait for a second co-parent. The server keeps `partnerId` on the
     * first one, so this phone's pairing state goes on naming them; what the second pairing
     * changes is the set (`partnerIds`), which the listener mirrors into Room for the switcher
     * (tester report #4). The family list is what this waits on, not any state the listener
     * emits.
     */
    suspend fun awaitFamilyWith(partnerUid: String) {
        val familyId = FamilyKey.of(uid, partnerUid)
        coroutineScope {
            val listening = launch { pairingRepository.observePairingState().collect {} }
            try {
                withTimeout(WAIT_MS) {
                    selectedFamilySource.observeFamilies(uid).first { families ->
                        families.any { it.familyId == familyId }
                    }
                }
            } finally {
                listening.cancel()
            }
        }
    }

    /**
     * Signs out, closes Room, ends this phone's Firestore and deletes its directories.
     *
     * The named Firebase app is **not** deleted. Firebase Auth 24.2 (BoM 34.18) keeps the first
     * app that called `useEmulator` in a static cache and checks it on every later call, so once
     * the first test deleted its apps, every test after it failed in
     * [EmulatorEnvironment.startFirebaseApp] with "FirebaseApp was deleted" — the e2e job lost 72
     * of 73 tests that way. Terminating Firestore releases what the app held that matters (its
     * listeners, threads and memory cache); the rest is a few objects per phone for the life of
     * the test process.
     */
    override fun close() {
        scope.cancel()
        runCatching { auth.signOut() }
        runCatching { database.close() }
        runCatching { Tasks.await(firestore.terminate(), TERMINATE_SECONDS, TimeUnit.SECONDS) }
        runCatching { fileContext.filesDir.parentFile?.deleteRecursively() }
    }

    /**
     * The chat outbox as this phone's `MessageRepositoryImpl` sees it, with a switch that makes
     * every upload fail the way one does with no network — an `IOException` from the gate, before
     * anything is written. What a test proves with it is the ordering the gate exists for: the
     * message stays off the server while its file is not there, and goes once it is.
     */
    class SwitchableUploads(private val delegate: AttachmentUploadGate) : AttachmentUploadGate {

        /** While true, every upload fails and no message with a file can be written. */
        @Volatile
        var failing: Boolean = false

        override suspend fun ensureUploaded(message: Message) {
            if (failing) throw IOException("Uploads are switched off for this phone")
            delegate.ensureUploaded(message)
        }
    }

    /**
     * [base] with `files`, `cache` and `no_backup` directories, and preference names, of this
     * phone's own — so neither phone reads, writes or deletes the app's real stores.
     */
    private class PhoneDirectories(base: Context, phone: String) : ContextWrapper(base) {
        private val id = "$phone-${UUID.randomUUID()}"
        private val root = File(base.cacheDir, "e2e-phones/$id")
        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
        override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }
        override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
            super.getSharedPreferences("e2e-$id-$name", mode)
        override fun deleteSharedPreferences(name: String?): Boolean =
            super.deleteSharedPreferences("e2e-$id-$name")
        override fun getApplicationContext(): Context = this
    }

    private object NoSyncRequester : SyncRequester {
        override fun requestSyncNow() = Unit
    }

    companion object {

        /** How long any single cross-device wait may take before the test fails. */
        const val WAIT_MS = 30_000L

        /** How long [close] waits for this phone's Firestore to shut down. */
        private const val TERMINATE_SECONDS = 10L

        private const val PASSWORD = "e2e-password-1"

        /**
         * Starts a phone for a brand-new account named [name] and signs it up.
         *
         * Emulator redirection happens before the first call on each SDK, which is the only time
         * it is allowed. The profile is then written by `UserRepositoryImpl.ensureProfile` — the
         * same call the app makes after sign-in — so the `users/{uid}` document the pairing
         * callable requires is the one production writes, not a fixture.
         */
        suspend fun create(context: Context, name: String): EmulatorParent {
            val app = EmulatorEnvironment.startFirebaseApp(context, "e2e-$name-${UUID.randomUUID()}")
            val parent = EmulatorParent(name, context, app)
            val email = "${name.lowercase()}-${UUID.randomUUID()}@e2e.coplanly.test"
            val user = checkNotNull(
                parent.auth.createUserWithEmailAndPassword(email, PASSWORD).await().user
            )
            user.updateProfile(
                UserProfileChangeRequest.Builder().setDisplayName(name).build()
            ).await()
            parent.userRepository.ensureProfile()
            return parent
        }
    }
}
