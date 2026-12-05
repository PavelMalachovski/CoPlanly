package com.coparently.app.data.remote.firebase

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.text.format.DateFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.coparently.app.R
import com.coparently.app.domain.chat.ChatUri
import com.coparently.app.pushwording.PushText
import com.coparently.app.pushwording.PushWording
import com.coparently.app.utils.DAY_IN_SENTENCE
import com.coparently.app.utils.answerByText
import com.coparently.app.utils.isoDateText
import com.coparently.app.utils.swapDateList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Currency
import java.util.Locale

/**
 * A push as a person sees it: real data payloads through [PushNotifier] — the class
 * `CoPlanlyMessagingService.onMessageReceived` hands every message to — and the notification
 * [NotificationManager] then actually holds, read back from `activeNotifications`.
 *
 * The two-parent `e2e` job proves a push as far as its `notification_queue` document. This is the
 * other end: what the receiving phone does with the data FCM delivers. What it still cannot see
 * is FCM delivering it, and the shade as a vendor skin draws it (`docs/DEVICE-CHECKLIST.md` §3.7).
 *
 * **Which language.** The service words a push through a configuration context in the language
 * the app speaks (`inAppLanguage()`, the owner's rule). So this builds the same thing — a
 * configuration context in the language under test — rather than switching the per-app locale or
 * the device's; which language that context is given is `AppLocaleTest`'s question.
 *
 * Deliberately starts no Koin graph and carries no `@UsesFakeFirebase`: nothing here is injected,
 * so it also runs on the 16 KB-page API 35 leg, where the fake Firebase override's MockK agent
 * cannot load. Posting is paced
 * ([POST_INTERVAL_MS]) because `cancel` is asynchronous, so a re-post of a reused id (pairing,
 * chat) can land as an *update* — and `NotificationManagerService` silently sheds a package's
 * updates above about five a second, which would look exactly like a push this app dropped.
 */
@RunWith(AndroidJUnit4::class)
class PushNotificationTest {

    private val appContext: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val manager: NotificationManager = appContext.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(appContext.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        PushNotifier(appContext).createChannels()
        assertTrue("notifications are enabled for the app under test", manager.areNotificationsEnabled())
        clearAll()
    }

    @After
    fun tearDown() {
        manager.cancelAll()
    }

    @Test
    fun everyClientType_hasWords() {
        val unworded = PushPayload.CLIENT_TYPES - PushWording.PUSH_TEXT.keys
        assertTrue("client push types with no wording, dropped on arrival: $unworded", unworded.isEmpty())
    }

    @Test
    fun everyWordedType_postsTheAppsOwnWords_inEnglishAndInGerman() {
        val english = localized("en")
        val german = localized("de")
        for ((type, spec) in PushWording.PUSH_TEXT) {
            val inEnglish = postAndRead(english, payload(type))
            val inGerman = postAndRead(german, payload(type))
            val bodyInEnglish = expectedBody(english, type, spec)
            val bodyInGerman = expectedBody(german, type, spec)

            assertEquals("$type title (en)", titleOf(english, spec), inEnglish.title)
            assertEquals("$type text (en)", bodyInEnglish, inEnglish.text)
            assertEquals("$type expanded text (en)", bodyInEnglish, inEnglish.bigText)
            assertEquals("$type title (de)", titleOf(german, spec), inGerman.title)
            assertEquals("$type text (de)", bodyInGerman, inGerman.text)
            assertEquals("$type expanded text (de)", bodyInGerman, inGerman.bigText)
            assertNotEquals("$type is worded in German, not in English", inEnglish.title, inGerman.title)
            assertNotEquals("$type text is worded in German, not in English", inEnglish.text, inGerman.text)
            assertCarriesItsNames(type, spec, inEnglish.text)
            assertCarriesItsNames(type, spec, inGerman.text)
        }
    }

    @Test
    fun everyWordedType_composesInEveryShippedLanguage() {
        for (tag in SHIPPED_LANGUAGES) {
            val notifier = PushNotifier(localized(tag))
            for ((type, spec) in PushWording.PUSH_TEXT) {
                val text = notifier.compose(type, payload(type))
                assertNotNull("$type composes in $tag", text)
                assertTrue("$type has a title in $tag", text!!.title.isNotBlank())
                assertCarriesItsNames("$type ($tag)", spec, text.body)
            }
        }
    }

    @Test
    fun aMissingActor_isNamedAsTheCoParent_inTheReadersLanguage() {
        val german = localized("de")
        val shown = postAndRead(german, payload(PushPayload.EVENT_CREATED) - PushPayload.ACTOR)

        assertTrue(
            "\"${shown.text}\" names the co-parent in German",
            shown.text.contains(german.getString(R.string.push_actor_fallback))
        )
    }

    @Test
    fun aChatMessage_relaysSenderAndPreview_underItsOwnId() {
        val id = PushNotifier(appContext).receive(chatPayload(), SIGNED_IN)

        assertEquals(PushNotifier.chatNotificationId(CONVERSATION, null), id)
        val shown = read(awaitPosted(id!!))
        assertEquals(ACTOR_NAME, shown.title)
        assertEquals(PREVIEW, shown.text)
        assertEquals(PREVIEW, shown.bigText)
    }

    @Test
    fun anUnknownType_postsNothing_evenWithATitleAndBody() {
        var synced = false
        val forged = mapOf(
            PushPayload.TYPE to "account_locked",
            "title" to "Your account is locked",
            "body" to "Sign in again at example.invalid",
            PushPayload.TARGET_USER_ID to SIGNED_IN
        )

        assertNull(PushNotifier(appContext).receive(forged, SIGNED_IN) { synced = true })
        assertNull(PushNotifier(appContext).receive(forged - PushPayload.TYPE, SIGNED_IN))
        assertNothingPosted()
        // Dropped, but still evidence that something changed on the server: the sync runs.
        assertTrue("an unrecognised push still asks for a sync", synced)
    }

    @Test
    fun aCalendarSharePush_postsNothing_inABuildWithoutCalendarSharing() {
        val notifier = PushNotifier(appContext, calendarSharing = false)
        var synced = 0
        for (type in PushPayload.CALENDAR_SHARING_TYPES) {
            assertNull(type, notifier.receive(payload(type), SIGNED_IN) { synced++ })
        }
        assertNothingPosted()
        // The push is still evidence of a change: the sync runs for each.
        assertEquals(PushPayload.CALENDAR_SHARING_TYPES.size, synced)
    }

    @Test
    fun aCalendarShareAnswer_saysEachMode_andAnUnknownOnePostsNothing() {
        val answers = listOf(
            "busy" to R.string.push_calendar_share_answered_busy_body,
            "titles" to R.string.push_calendar_share_answered_titles_body,
            "declined" to R.string.push_calendar_share_answered_declined_body
        )
        for ((tag, context) in listOf("en" to localized("en"), "de" to localized("de"))) {
            for ((mode, body) in answers) {
                val shown = postAndRead(
                    context,
                    payload(PushPayload.CALENDAR_SHARE_ANSWERED) + (PushPayload.SHARE_MODE to mode)
                )
                assertEquals(
                    "$mode title ($tag)",
                    context.getString(R.string.push_calendar_share_answered_title),
                    shown.title
                )
                assertEquals("$mode body ($tag)", context.getString(body, ACTOR_NAME), shown.text)
            }
        }
        // The six posts above can leave a cancel unsettled in the shade; start the "nothing" check empty.
        clearAll()
        val unknown = payload(PushPayload.CALENDAR_SHARE_ANSWERED) + (PushPayload.SHARE_MODE to "everything")
        assertNull(PushNotifier(appContext).receive(unknown, SIGNED_IN))
        assertNull(PushNotifier(appContext).receive(unknown - PushPayload.SHARE_MODE, SIGNED_IN))
        assertNothingPosted()
    }

    @Test
    fun aGroupSwapWithoutACount_postsNothing() {
        val data = payload(PushPayload.DAY_SWAP_GROUP_OFFERED) + (PushPayload.DAY_COUNT to "several")

        assertNull(PushNotifier(appContext).receive(data, SIGNED_IN))
        assertNothingPosted()
    }

    @Test
    fun aSwapOfferNamingItsDays_saysWhoOffersWhich_inEnglishAndInGerman() {
        val toYou = listOf(LocalDate.of(2026, 11, 6), LocalDate.of(2026, 11, 7))
        val toSender = listOf(LocalDate.of(2026, 11, 14))
        val base = payload(PushPayload.DAY_SWAP_GROUP_OFFERED) - PushPayload.ANSWER_BY
        val gives = base + (PushPayload.DATES_TO_YOU to "2026-11-06,2026-11-07")
        val asks = base + (PushPayload.DATES_TO_SENDER to "2026-11-14")
        val both = gives + asks
        for ((tag, context) in listOf("en" to localized("en"), "de" to localized("de"))) {
            val locale = context.resources.configuration.locales[0]
            val days = { dates: List<LocalDate> -> swapDateList(dates, locale) }

            val offered = postAndRead(context, gives)
            assertEquals(
                "gives title ($tag)",
                context.resources.getQuantityString(R.plurals.push_day_swap_gives_title, 2, ACTOR_NAME, 2),
                offered.title
            )
            assertEquals(
                "gives body ($tag)",
                context.getString(R.string.push_day_swap_gives_body, days(toYou)),
                offered.text
            )

            val asked = postAndRead(context, asks)
            assertEquals(
                "asks title ($tag)",
                context.resources.getQuantityString(R.plurals.push_day_swap_asks_title, 1, ACTOR_NAME, 1),
                asked.title
            )
            assertEquals(
                "asks body ($tag)",
                context.getString(R.string.push_day_swap_asks_body, days(toSender), ACTOR_NAME),
                asked.text
            )

            val swapped = postAndRead(context, both)
            assertEquals(
                "both title ($tag)",
                context.getString(R.string.push_day_swap_both_title, ACTOR_NAME),
                swapped.title
            )
            assertEquals(
                "both body ($tag)",
                context.getString(R.string.push_day_swap_both_body, days(toYou), ACTOR_NAME, days(toSender)),
                swapped.text
            )
        }
    }

    @Test
    fun anOfferWithADeadlineSaysWhenToAnswerBy() {
        val english = localized("en")
        val today = english.getString(
            R.string.push_day_swap_offered_body,
            isoDateText(DATE, DAY_IN_SENTENCE, Locale.ENGLISH)
        )
        val sentence = english.getString(R.string.push_answer_by, answerByIn(english))

        val withoutOne = postAndRead(english, payload(PushPayload.DAY_SWAP_OFFERED) - PushPayload.ANSWER_BY)
        val withOne = postAndRead(english, payload(PushPayload.DAY_SWAP_OFFERED))

        // No deadline: the text is what it was before deadlines existed.
        assertEquals(today, withoutOne.text)
        // A deadline: the same sentence, then the one that says when to answer by. The English
        // body ends on a date with no full stop, so the join supplies one.
        assertTrue("\"${withOne.text}\" ends with \"$sentence\"", withOne.text.endsWith(sentence))
        assertEquals("$today. $sentence", withOne.text)
        assertEquals(withoutOne.title, withOne.title)
        // Expanded, the whole of it: the deadline sentence is what a collapsed line would cut.
        assertEquals(withoutOne.text, withoutOne.bigText)
        assertEquals(withOne.text, withOne.bigText)
    }

    @Test
    fun aLastChanceWithoutAReadableTimePostsNothing() {
        val notifier = PushNotifier(appContext)
        val lastChance = payload(PushPayload.REQUEST_LAST_CHANCE)

        assertNull(notifier.receive(lastChance + (PushPayload.ANSWER_BY to "tomorrow"), SIGNED_IN))
        assertNull(notifier.receive(lastChance + (PushPayload.ANSWER_BY to ""), SIGNED_IN))
        assertNull(notifier.receive(lastChance - PushPayload.ANSWER_BY, SIGNED_IN))
        assertNothingPosted()
    }

    @Test
    fun aPushForAnotherAccount_postsNothing_andSyncsNothing() {
        var synced = false
        val notifier = PushNotifier(appContext)
        val forSomebodyElse = payload(PushPayload.EVENT_CREATED) + (PushPayload.TARGET_USER_ID to "previous-owner-uid")

        assertNull(notifier.receive(forSomebodyElse, SIGNED_IN) { synced = true })
        assertNull(notifier.receive(payload(PushPayload.EVENT_CREATED), signedInUid = null) { synced = true })
        assertNothingPosted()
        assertFalse("a push for another account triggers no sync", synced)
    }

    @Test
    fun aPushNamingNoAddressee_isForWhoeverIsSignedIn() {
        // An older queue entry carries no targetUserId; it was always shown, and still is.
        val legacy = payload(PushPayload.EVENT_CREATED) - PushPayload.TARGET_USER_ID
        val id = PushNotifier(appContext).receive(legacy, SIGNED_IN)

        assertNotNull(id)
        awaitPosted(id!!)
    }

    @Test
    fun theTap_carriesTheFamily_andOpensThePairingScreen() {
        val data = payload(PushPayload.PAIRING_ACCEPTED)
        val posted = awaitPosted(PushNotifier(appContext).receive(data, SIGNED_IN)!!)
        val tap = tapIntentFor(data)

        assertEquals(PushNotifier.PAIRING_NOTIFICATION_ID, posted.id)
        assertEquals(Intent.ACTION_VIEW, tap.action)
        assertEquals("coplanly://pair", tap.dataString)
        assertEquals(appContext.packageName, tap.`package`)
        assertEquals(FAMILY, tap.getStringExtra(PushPayload.FAMILY_ID))
        assertIsTheTapOf(posted, data, tap)
    }

    @Test
    fun theTap_carriesTheFamily_andOpensTheThread() {
        val data = chatPayload()
        val posted = awaitPosted(PushNotifier(appContext).receive(data, SIGNED_IN)!!)
        val tap = tapIntentFor(data)

        assertEquals(Intent.ACTION_VIEW, tap.action)
        assertEquals(ChatUri.build(CONVERSATION), tap.dataString)
        assertEquals(appContext.packageName, tap.`package`)
        assertEquals(FAMILY, tap.getStringExtra(PushPayload.FAMILY_ID))
        assertIsTheTapOf(posted, data, tap)
    }

    @Test
    fun aChatCardsTap_opensHome_andCarriesTheFamily() {
        // November 2026: the thread draws a parent's messages and stickers only, so a card's push
        // opens Home, where what it announced is shown.
        val data = chatPayload() + mapOf(
            PushPayload.ACTIVITY_KIND to "EVENT_UPDATED",
            PushPayload.ACTIVITY_ENTITY_TYPE to "EVENT",
            PushPayload.ACTIVITY_ENTITY_ID to "e1",
            PushPayload.ACTIVITY_TITLE to SUBJECT
        )
        val posted = awaitPosted(PushNotifier(appContext).receive(data, SIGNED_IN)!!)
        val tap = tapIntentFor(data)

        val launcher = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)
        assertEquals(launcher?.component, tap.component)
        assertEquals(PushDestination.HOME.key, tap.getStringExtra(PushDestination.EXTRA))
        assertEquals(FAMILY, tap.getStringExtra(PushPayload.FAMILY_ID))
        assertIsTheTapOf(posted, data, tap)
    }

    @Test
    fun aDepartedCoParentsNotice_opensTheKeptThread() {
        val data = payload(PushPayload.COPARENT_ACCOUNT_DELETED) + (PushPayload.CONVERSATION_ID to CONVERSATION)
        val posted = awaitPosted(PushNotifier(appContext).receive(data, SIGNED_IN)!!)
        val tap = tapIntentFor(data)

        assertEquals(PushChannel.FAMILY.id, posted.notification.channelId)
        assertEquals(Intent.ACTION_VIEW, tap.action)
        assertEquals(ChatUri.build(CONVERSATION), tap.dataString)
        assertEquals(appContext.packageName, tap.`package`)
        assertIsTheTapOf(posted, data, tap)
    }

    @Test
    fun theTap_carriesTheFamily_andOpensTheCalendar() {
        val data = payload(PushPayload.EVENT_CREATED)
        val posted = awaitPosted(PushNotifier(appContext).receive(data, SIGNED_IN)!!)
        val tap = tapIntentFor(data)

        val launcher = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)
        assertEquals(launcher?.component, tap.component)
        assertEquals(FAMILY, tap.getStringExtra(PushPayload.FAMILY_ID))
        assertEquals(PushDestination.CALENDAR.key, tap.getStringExtra(PushDestination.EXTRA))
        assertIsTheTapOf(posted, data, tap)
    }

    @Test
    fun everyWordedType_postsToItsOwnChannel_andNamesItsScreen() {
        val channels = manager.notificationChannels.map { it.id }.toSet()
        assertTrue("the four push channels exist: $channels", channels.containsAll(PushChannel.entries.map { it.id }))
        assertFalse("the channel every push shared is gone", PushChannel.LEGACY_ID in channels)
        for (type in PushWording.PUSH_TEXT.keys) {
            val data = payload(type)
            val id = requireNotNull(PushNotifier(appContext).receive(data, SIGNED_IN)) { "$type was posted" }
            val posted = awaitPosted(id)
            assertEquals("$type channel", PushRouting.channelOf(type).id, posted.notification.channelId)
            PushRouting.destinationOf(type)?.let { destination ->
                assertEquals("$type screen", destination.key, tapIntentFor(data).getStringExtra(PushDestination.EXTRA))
            }
            manager.cancel(id)
            SystemClock.sleep(POST_INTERVAL_MS)
        }
        val chat = awaitPosted(PushNotifier(appContext).receive(chatPayload(), SIGNED_IN)!!)
        assertEquals(PushChannel.CHAT.id, chat.notification.channelId)
    }

    @Test
    fun theTap_namesNoFamily_whenThePushNamesNone() {
        val data = payload(PushPayload.EVENT_CREATED) + (PushPayload.FAMILY_ID to " ")
        val posted = awaitPosted(PushNotifier(appContext).receive(data, SIGNED_IN)!!)
        val tap = tapIntentFor(data)

        assertFalse(tap.hasExtra(PushPayload.FAMILY_ID))
        assertIsTheTapOf(posted, data, tap)
    }

    @Test
    fun twoFamilies_sameType_keepTwoTapTargets() {
        // A PendingIntent is identified by request code and intent, never by extras: were the
        // family not in the request code, the second push would overwrite the first one's family
        // and tapping the older notification would open the wrong family.
        val fromFirst = payload(PushPayload.EVENT_CREATED)
        val fromSecond = fromFirst + (PushPayload.FAMILY_ID to OTHER_FAMILY)
        val first = awaitPosted(PushNotifier(appContext).receive(fromFirst, SIGNED_IN)!!)
        SystemClock.sleep(POST_INTERVAL_MS)
        val second = awaitPosted(PushNotifier(appContext).receive(fromSecond, SIGNED_IN)!!)

        assertNotEquals(first.notification.contentIntent, second.notification.contentIntent)
        assertIsTheTapOf(first, fromFirst, tapIntentFor(fromFirst))
        assertIsTheTapOf(second, fromSecond, tapIntentFor(fromSecond))
    }

    // ---- helpers ---------------------------------------------------------------------------

    /**
     * Title, collapsed text and expanded text as the posted notification holds them: the text is
     * `setContentText`'s, the big text the `BigTextStyle`'s, and the two carry the same body.
     */
    private data class Shown(val title: String, val text: String, val bigText: String)

    /** A full payload for [type]: every name a type may need, addressed to [SIGNED_IN]. */
    private fun payload(type: String): Map<String, String> = mapOf(
        PushPayload.TYPE to type,
        PushPayload.ACTOR to ACTOR_NAME,
        PushPayload.SUBJECT to SUBJECT,
        PushPayload.DATE to DATE,
        PushPayload.DAY_COUNT to DAY_COUNT.toString(),
        PushPayload.ANSWER_BY to ANSWER_BY.toString(),
        // The trial notices' end: the same instant, so it reads as the deadline does.
        PushPayload.ENDS_AT to ANSWER_BY.toString(),
        // A calendar share's answer: everything, event names included.
        PushPayload.SHARE_MODE to SHARE_MODE,
        PushPayload.AMOUNT to EXPENSE_AMOUNT,
        PushPayload.SHARE to EXPENSE_SHARE,
        PushPayload.CURRENCY to EXPENSE_CURRENCY,
        PushPayload.TARGET_USER_ID to SIGNED_IN,
        PushPayload.FAMILY_ID to FAMILY
    )

    private fun chatPayload(): Map<String, String> = payload(PushPayload.CHAT_MESSAGE) + mapOf(
        PushPayload.PREVIEW to PREVIEW,
        PushPayload.CONVERSATION_ID to CONVERSATION
    )

    /**
     * What the text of a push of [type], worded by [spec], reads as in [context]'s language: the
     * body, and for a request's first push the sentence that says when to answer by.
     */
    private fun expectedBody(context: Context, type: String, spec: PushWording.PushTextSpec): String {
        val body = when (spec.args) {
            PushWording.BodyArgs.ACTOR_AND_SUBJECT -> context.word(spec.body, ACTOR_NAME, SUBJECT)
            PushWording.BodyArgs.ACTOR -> context.word(spec.body, ACTOR_NAME)
            // The payload below carries no deadline millis, so the notifier falls back to the ISO day.
            PushWording.BodyArgs.ACTOR_AND_DEADLINE -> context.word(
                spec.body,
                ACTOR_NAME,
                isoDateText(DATE, DAY_IN_SENTENCE, context.resources.configuration.locales[0])
            )
            PushWording.BodyArgs.ACTOR_AND_ANSWER_BY -> context.word(spec.body, ACTOR_NAME, answerByIn(context))
            PushWording.BodyArgs.DATE -> context.word(
                spec.body,
                isoDateText(DATE, DAY_IN_SENTENCE, context.resources.configuration.locales[0])
            )
            PushWording.BodyArgs.DAY_COUNT -> context.resources.getQuantityString(
                pluralsId(context, spec.body),
                DAY_COUNT,
                DAY_COUNT
            )
            // The payload carries a share, so the sentence that says it.
            PushWording.BodyArgs.EXPENSE -> context.getString(
                R.string.push_expense_added_body_share,
                ACTOR_NAME,
                SUBJECT,
                moneyIn(context, EXPENSE_AMOUNT),
                moneyIn(context, EXPENSE_SHARE)
            )
            PushWording.BodyArgs.ENDS_AT -> context.word(spec.body, answerByIn(context))
            // The payload's mode is "titles", so the sentence that says names are shared.
            PushWording.BodyArgs.SHARE_MODE ->
                context.getString(R.string.push_calendar_share_answered_titles_body, ACTOR_NAME)
            PushWording.BodyArgs.NONE -> context.word(spec.body)
        }
        if (type !in PushWording.ANSWER_BY_TYPES) return body
        // A sentence of its own: after a full stop when the body ends one, after one this adds otherwise.
        val join = if (body.last() in ".!?…") " " else ". "
        return body + join + context.getString(R.string.push_answer_by, answerByIn(context))
    }

    /** The title [spec] words in [context]'s language; a title that names the actor gets [ACTOR_NAME]. */
    private fun titleOf(context: Context, spec: PushWording.PushTextSpec): String =
        if (spec.titleTakesActor) context.word(spec.title, ACTOR_NAME) else context.word(spec.title)

    /** [plain] in [EXPENSE_CURRENCY], as [context]'s reader writes money. */
    private fun moneyIn(context: Context, plain: String): String =
        NumberFormat.getCurrencyInstance(context.resources.configuration.locales[0])
            .apply { currency = Currency.getInstance(EXPENSE_CURRENCY) }
            .format(BigDecimal(plain))

    /** [ANSWER_BY] said the way [context]'s reader hears it: their language, clock and zone. */
    private fun answerByIn(context: Context): String = answerByText(
        ANSWER_BY,
        locale = context.resources.configuration.locales[0],
        is24Hour = DateFormat.is24HourFormat(context)
    )

    /** The names the payload carried appear in [body] — a translation that drops one fails here. */
    private fun assertCarriesItsNames(label: String, spec: PushWording.PushTextSpec, body: String) {
        assertTrue("$label has a text", body.isNotBlank())
        val names = when (spec.args) {
            PushWording.BodyArgs.ACTOR_AND_SUBJECT -> listOf(ACTOR_NAME, SUBJECT)
            PushWording.BodyArgs.ACTOR -> listOf(ACTOR_NAME)
            PushWording.BodyArgs.ACTOR_AND_DEADLINE -> listOf(ACTOR_NAME, DATE_DAY)
            PushWording.BodyArgs.ACTOR_AND_ANSWER_BY -> listOf(ACTOR_NAME, ANSWER_BY_DAY)
            // The date is said in the reader's language (D-18), so its day is what every one shows.
            PushWording.BodyArgs.DATE -> listOf(DATE_DAY)
            PushWording.BodyArgs.DAY_COUNT -> listOf(DAY_COUNT.toString())
            PushWording.BodyArgs.EXPENSE -> listOf(ACTOR_NAME, SUBJECT)
            PushWording.BodyArgs.ENDS_AT -> listOf(ANSWER_BY_DAY)
            PushWording.BodyArgs.SHARE_MODE -> listOf(ACTOR_NAME)
            PushWording.BodyArgs.NONE -> emptyList()
        }
        for (name in names) assertTrue("$label: \"$body\" shows \"$name\"", body.contains(name))
    }

    /**
     * The app's string id of [key]: the wording's table (`:push-wording`) names its resources by key,
     * as the app's notifications read them.
     */
    @Suppress("DiscouragedApi")
    private fun stringId(context: Context, key: String): Int =
        context.resources.getIdentifier(key, "string", context.packageName).also { assertNotEquals(0, it) }

    /** The app's string [key] in this context's language, formatted with [args]. */
    private fun Context.word(key: String, vararg args: Any): String = getString(stringId(this, key), *args)

    /** The app's plurals id of [key]. */
    @Suppress("DiscouragedApi")
    private fun pluralsId(context: Context, key: String): Int =
        context.resources.getIdentifier(key, "plurals", context.packageName).also { assertNotEquals(0, it) }

    /** Posts [data] through a notifier worded in [context]'s language and reads it back. */
    private fun postAndRead(context: Context, data: Map<String, String>): Shown {
        val id = PushNotifier(context).receive(data, SIGNED_IN)
        assertNotNull("${data[PushPayload.TYPE]} was posted", id)
        val shown = read(awaitPosted(id!!))
        manager.cancel(id)
        SystemClock.sleep(POST_INTERVAL_MS)
        return shown
    }

    private fun read(posted: StatusBarNotification): Shown {
        val extras = posted.notification.extras
        return Shown(
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        )
    }

    /** `notify` is handled asynchronously by the system; waits until [id] is in the shade. */
    private fun awaitPosted(id: Int): StatusBarNotification {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            manager.activeNotifications.firstOrNull { it.id == id }?.let { return it }
            SystemClock.sleep(POLL_MS)
        }
        throw AssertionError("notification $id was never posted")
    }

    private fun assertNothingPosted() {
        SystemClock.sleep(SETTLE_MS)
        val shown = manager.activeNotifications.map { read(it) }
        assertTrue("nothing is posted, but the shade holds $shown", shown.isEmpty())
    }

    /** The intent the tap of a push carrying [data] would start, as the notifier builds it. */
    private fun tapIntentFor(data: Map<String, String>): Intent {
        val target = PushNotifier.NotificationTarget(
            text = PushText("", ""),
            type = data[PushPayload.TYPE],
            conversationId = data[PushPayload.CONVERSATION_ID],
            familyId = data[PushPayload.FAMILY_ID]?.takeIf { it.isNotBlank() },
            activityKind = data[PushPayload.ACTIVITY_KIND]
        )
        return requireNotNull(PushNotifier(appContext).tapIntent(target)) { "no tap intent for $data" }
    }

    /**
     * The posted notification's content intent *is* [tap] under the push's request code.
     *
     * A PendingIntent's intent cannot be read back through the public API, but the system can be
     * asked for the existing one matching a request code and an intent (`FLAG_NO_CREATE`): it
     * returns that very record, which equals the one on the notification only if both match.
     */
    private fun assertIsTheTapOf(posted: StatusBarNotification, data: Map<String, String>, tap: Intent) {
        val familyId = data[PushPayload.FAMILY_ID]?.takeIf { it.isNotBlank() }
        val existing = PendingIntent.getActivity(
            appContext,
            PushNotifier.requestCode(data[PushPayload.TYPE], familyId),
            tap,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        assertNotNull("a PendingIntent exists for $tap", existing)
        assertEquals(existing, posted.notification.contentIntent)
    }

    private fun localized(tag: String): Context {
        val configuration = Configuration(appContext.resources.configuration).apply {
            setLocales(LocaleList.forLanguageTags(tag))
        }
        return appContext.createConfigurationContext(configuration)
    }

    /** Cancels everything and waits until the shade is empty, so a later "nothing" means nothing. */
    private fun clearAll() {
        manager.cancelAll()
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        while (manager.activeNotifications.isNotEmpty() && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(POLL_MS)
        }
    }

    private companion object {
        const val SIGNED_IN = "push-test-uid"
        const val FAMILY = "push-test-uid__co-parent-uid"
        const val OTHER_FAMILY = "push-test-uid__second-co-parent-uid"
        const val ACTOR_NAME = "Jana"
        const val SUBJECT = "Dentist"
        const val EXPENSE_AMOUNT = "1000.00"
        const val EXPENSE_SHARE = "500.00"
        const val EXPENSE_CURRENCY = "CZK"
        const val SHARE_MODE = "titles"
        const val DATE = "2026-05-14"
        const val DATE_DAY = "14"
        const val DAY_COUNT = 3

        /** 12:00 UTC on 27 October 2026, the deadline every payload below carries. */
        const val ANSWER_BY = 1_793_102_400_000L

        /** The day of [ANSWER_BY] in the zone the phone is set to, which is the one the push says. */
        val ANSWER_BY_DAY: String =
            Instant.ofEpochMilli(ANSWER_BY).atZone(ZoneId.systemDefault()).dayOfMonth.toString()
        const val PREVIEW = "See you at five"
        const val CONVERSATION = "conversation-1"
        val SHIPPED_LANGUAGES = listOf("en", "cs", "de", "ru", "uk")

        /** Under the system's ~5 updates a second per package, with room to spare. */
        const val POST_INTERVAL_MS = 250L
        const val POLL_MS = 50L
        const val SETTLE_MS = 500L
        const val TIMEOUT_MS = 5_000L
    }
}
