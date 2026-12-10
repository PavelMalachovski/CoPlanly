package com.coparently.app.pushwording.golden

import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import com.coparently.app.R
import com.coparently.app.data.money.MinorUnits
import com.coparently.app.data.remote.firebase.PushPayload
import com.coparently.app.domain.activity.ActivityEntityType
import com.coparently.app.domain.activity.ActivityKind
import com.coparently.app.domain.stickers.StickerKind
import com.coparently.app.pushwording.PushText
import com.coparently.app.pushwording.PushWording
import com.coparently.app.testing.RobolectricTestApplication
import com.coparently.app.utils.AndroidReaderClock
import com.coparently.app.utils.pushWording
import com.coparently.app.utils.reminderWording
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toKotlinLocalDate
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Every notification's text from `:push-wording` is, byte for byte, what the code it moved out of
 * wrote ([LegacyPushText], a copy of that code kept as the oracle): every push type, every swap
 * wording, a deadline, an expense with and without a share, every chat card kind, a blank actor, an
 * unknown type, and the three reminders — in the five languages, on a 24-hour and a 12-hour clock
 * (iPhone phase 4 part C, Task 2; design §11 call 2: Android's text does not change).
 *
 * Robolectric for the app's resources, through the same calls production makes
 * (`Context.pushWording()`, `Context.reminderWording()`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = RobolectricTestApplication::class)
class PushWordingGoldenTest {

    private val app: Context get() = RuntimeEnvironment.getApplication()

    private var zoneBefore: java.util.TimeZone? = null

    @Before
    fun pinZone() {
        zoneBefore = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Prague"))
    }

    @After
    fun restoreZone() {
        zoneBefore?.let(java.util.TimeZone::setDefault)
    }

    @Test
    fun everyPushIsWordedAsBefore() {
        forEveryReader { context, label ->
            val now = context.pushWording()
            val before = LegacyPushText.PushNotifier(context)
            for ((name, data) in pushCorpus()) {
                val type = data[PushPayload.TYPE]
                assertEquals(before.compose(type, data), now.compose(type, data), "$label: $name")
            }
        }
    }

    @Test
    fun everyChatCardIsWordedAsBefore() {
        forEveryReader { context, label ->
            val now = context.pushWording()
            val before = LegacyPushText.PushNotifier(context)
            for ((name, data) in cardCorpus()) {
                assertEquals(
                    before.compose(PushPayload.CHAT_MESSAGE, data),
                    now.compose(PushPayload.CHAT_MESSAGE, data),
                    "$label: $name"
                )
            }
        }
    }

    @Test
    fun theThreeRemindersAreWordedAsBefore() {
        forEveryReader { context, label ->
            val now = context.reminderWording()
            for (title in listOf("Dentist", "Zubař „Emma“", "")) {
                for (startTime in listOf("09:30", "3:30 PM", "")) {
                    assertEquals(
                        LegacyPushText.eventReminder(context, title, startTime),
                        now.eventAt(title, startTime),
                        "$label: event $title at $startTime"
                    )
                }
            }
            for ((due, currency, minor) in SUPPORT_CASES) {
                for (payee in NAMES) {
                    val dueMillis = due.toKotlinLocalDate().atStartOfDayIn(TimeZone.currentSystemDefault())
                        .toEpochMilliseconds()
                    assertEquals(
                        LegacyPushText.supportReminder(context, due, currency, minor, payee),
                        now.support(dueMillis, MinorUnits.toDecimal(minor).toPlainString(), currency, payee),
                        "$label: support $due $currency $minor to $payee"
                    )
                }
            }
            for (proposer in NAMES) {
                for (millis in DEADLINES) {
                    assertEquals(
                        LegacyPushText.requestReminder(context, proposer, millis),
                        now.request(proposer, millis),
                        "$label: request from $proposer until $millis"
                    )
                }
            }
        }
    }

    @Test
    fun theServersRequestReminderIsWordedAsThePhonesOwn() {
        // `request_reminder` came after the move (phase 4 part C, Task 3), so the legacy copy has
        // no wording for it: its oracle is the phone's own reminder, whose sentence it repeats.
        forEveryReader { context, label ->
            val push = context.pushWording()
            val local = context.reminderWording()
            for (proposer in NAMES) {
                for (millis in DEADLINES) {
                    val data = buildMap {
                        put(PushPayload.TYPE, PushPayload.REQUEST_REMINDER)
                        proposer?.let { put(PushPayload.ACTOR, it) }
                        put(PushPayload.REQUEST_KIND, "swap")
                        put(PushPayload.ANSWER_BY, "$millis")
                        put(PushPayload.FAMILY_ID, "a__b")
                    }
                    assertEquals(
                        local.request(proposer, millis),
                        push.compose(PushPayload.REQUEST_REMINDER, data),
                        "$label: request reminder from $proposer until $millis"
                    )
                }
            }
            val unreadable = mapOf(PushPayload.ACTOR to "Lana", PushPayload.ANSWER_BY to "soon")
            assertEquals(null, push.compose(PushPayload.REQUEST_REMINDER, unreadable), "$label: unreadable deadline")
        }
    }

    @Test
    fun theTrialNoticesAreTheirOwnStringsInEveryLanguage() {
        // The trial notices (MON-11, design 2026-12-04) came after the move: their oracle is their
        // own two strings, read by this phone in its language, with the end said as a request's
        // deadline is (the same instant, the same clock).
        forEveryReader { context, label ->
            val push = context.pushWording()
            for (millis in DEADLINES) {
                val data = mapOf(PushPayload.FAMILY_ID to "a__b", PushPayload.ENDS_AT to "$millis")
                val ends = AndroidReaderClock(context).answerBy(millis)
                assertEquals(
                    PushText(
                        context.getString(R.string.push_trial_ending_soon_title),
                        context.getString(R.string.push_trial_ending_soon_body, ends)
                    ),
                    push.compose(PushPayload.TRIAL_ENDING_SOON, data),
                    "$label: in a few days, ending $millis"
                )
                assertEquals(
                    PushText(
                        context.getString(R.string.push_trial_ends_today_title),
                        context.getString(R.string.push_trial_ends_today_body, ends)
                    ),
                    push.compose(PushPayload.TRIAL_ENDS_TODAY, data),
                    "$label: within a day, ending $millis"
                )
                assertEquals(
                    PushText(
                        context.getString(R.string.push_account_inactive_warning_title),
                        context.getString(R.string.push_account_inactive_warning_body, ends)
                    ),
                    push.compose(
                        PushPayload.ACCOUNT_INACTIVE_WARNING,
                        mapOf(PushPayload.ENDS_AT to "$millis")
                    ),
                    "$label: an unused account, deleted $millis"
                )
            }
        }
    }

    @Test
    fun theCalendarSharePushesAreTheirOwnStringsInEveryLanguage() {
        // A calendar share's ask and answer (design 2026-12-04) came after the move: their oracle is
        // their own strings, read by this phone in its language, the asker or answerer by name (or
        // the co-parent fallback), the answer's sentence chosen by its mode.
        forEveryReader { context, label ->
            val push = context.pushWording()
            for (name in listOf("Pavel", "Jiří")) {
                val asked = mapOf(PushPayload.ACTOR to name, PushPayload.FAMILY_ID to "a__b")
                assertEquals(
                    PushText(
                        context.getString(R.string.push_calendar_share_requested_title),
                        context.getString(R.string.push_calendar_share_requested_body, name)
                    ),
                    push.compose(PushPayload.CALENDAR_SHARE_REQUESTED, asked),
                    "$label: $name asks"
                )
                val answers = listOf(
                    "busy" to R.string.push_calendar_share_answered_busy_body,
                    "titles" to R.string.push_calendar_share_answered_titles_body,
                    "declined" to R.string.push_calendar_share_answered_declined_body
                )
                for ((mode, body) in answers) {
                    assertEquals(
                        PushText(
                            context.getString(R.string.push_calendar_share_answered_title),
                            context.getString(body, name)
                        ),
                        push.compose(PushPayload.CALENDAR_SHARE_ANSWERED, asked + (PushPayload.SHARE_MODE to mode)),
                        "$label: $name answers $mode"
                    )
                }
            }
            val fallback = context.getString(R.string.push_actor_fallback)
            assertEquals(
                context.getString(R.string.push_calendar_share_requested_body, fallback),
                push.compose(PushPayload.CALENDAR_SHARE_REQUESTED, emptyMap())?.body,
                "$label: nobody named"
            )
            assertEquals(
                null,
                push.compose(
                    PushPayload.CALENDAR_SHARE_ANSWERED,
                    mapOf(PushPayload.ACTOR to "Pavel", PushPayload.SHARE_MODE to "everything")
                ),
                "$label: a mode this build does not know"
            )
        }
    }

    @Test
    fun aSwapOfferWithoutChildNamesIsWordedAsBefore() {
        // `childNames` came after the move (meeting of 25 November 2026, item 3): an offer without
        // the field — an older sender's, or one whose field holds no name — keeps the legacy text.
        forEveryReader { context, label ->
            val now = context.pushWording()
            val before = LegacyPushText.PushNotifier(context)
            for ((name, data) in pushCorpus().filter { it.second[PushPayload.TYPE] in OFFER_TYPES }) {
                for (blank in listOf("", " ", "\n \n")) {
                    val type = data[PushPayload.TYPE]
                    assertEquals(
                        before.compose(type, data),
                        now.compose(type, data + (PushPayload.CHILD_NAMES to blank)),
                        "$label: $name, childNames \"$blank\""
                    )
                }
            }
        }
    }

    @Test
    fun aSwapOfferWithChildNamesSaysWhoHasThemOnWhichDays() {
        val offer = mapOf(
            PushPayload.TYPE to PushPayload.DAY_SWAP_GROUP_OFFERED,
            PushPayload.ACTOR to "Pavel",
            PushPayload.DATE to "2026-11-13",
            PushPayload.DAY_COUNT to "3",
            PushPayload.DATES_TO_YOU to "2026-11-13,2026-11-14",
            PushPayload.DATES_TO_SENDER to "2026-11-20",
            PushPayload.CHILD_NAMES to "Lenička\nSašík"
        )
        val expected = mapOf(
            "en" to PushText(
                "Pavel proposes a day swap",
                "Lenička and Sašík with you on Fri,\u00A0Nov\u00A013, Sat,\u00A0Nov\u00A014, " +
                    "with Pavel on Fri,\u00A0Nov\u00A020."
            ),
            "cs" to PushText(
                "Pavel navrhuje výměnu dnů",
                "Lenička a Sašík u vás: pá\u00A013.\u00A011., so\u00A014.\u00A011.; Pavel má pá\u00A020.\u00A011."
            ),
            "de" to PushText(
                "Pavel schlägt einen Tagetausch vor",
                "Lenička und Sašík am Fr.,\u00A013.\u00A0Nov., Sa.,\u00A014.\u00A0Nov. bei dir, " +
                    "am Fr.,\u00A020.\u00A0Nov. bei Pavel"
            ),
            "ru" to PushText(
                "Pavel предлагает обмен днями",
                "Lenička и Sašík у вас: пт,\u00A013\u00A0нояб., сб,\u00A014\u00A0нояб.; Pavel — пт,\u00A020\u00A0нояб."
            ),
            "uk" to PushText(
                "Pavel пропонує обмін днями",
                "Lenička і Sašík у вас: пт,\u00A013\u00A0лист., сб,\u00A014\u00A0лист.; Pavel — пт,\u00A020\u00A0лист."
            )
        )
        // The days are the reader's own list, each held together by no-break spaces as on screen.
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "24")
        for ((tag, text) in expected) {
            assertEquals(text, inLanguage(tag).pushWording().compose(offer[PushPayload.TYPE], offer), tag)
        }
        val gives = offer - PushPayload.DATES_TO_SENDER + (PushPayload.CHILD_NAMES to "Lenička")
        assertEquals(
            PushText("Pavel proposes a day swap", "Lenička with you on Fri,\u00A0Nov\u00A013, Sat,\u00A0Nov\u00A014."),
            inLanguage("en").pushWording().compose(PushPayload.DAY_SWAP_GROUP_OFFERED, gives)
        )
        val asks = offer - PushPayload.DATES_TO_YOU + (PushPayload.ANSWER_BY to DEADLINES.first().toString())
        assertEquals(
            PushText(
                "Pavel proposes a day swap",
                "Lenička and Sašík with Pavel on Fri,\u00A0Nov\u00A020. Answer by Tue,\u00A0Oct\u00A013,\u00A010:00."
            ),
            inLanguage("en").pushWording().compose(PushPayload.DAY_SWAP_GROUP_OFFERED, asks)
        )
    }

    @Test
    fun theCorpusReachesEveryWordedTypeAndEveryCardKind() {
        val types = pushCorpus().mapNotNull { it.second[PushPayload.TYPE] }.toSet()
        val legacyTypes = PushWording.PUSH_TEXT.keys - NEWER_THAN_THE_MOVE
        assertTrue(types.containsAll(legacyTypes), "missing ${legacyTypes - types}")
        val kinds = cardCorpus().mapNotNull { it.second[PushPayload.ACTIVITY_KIND] }.toSet()
        assertTrue(kinds.containsAll(ActivityKind.entries.map { it.name }))
        assertEquals(LegacyPushText.PushNotifier.PUSH_TEXT.keys, legacyTypes)
        assertEquals(LegacyPushText.PushNotifier.ANSWER_BY_TYPES, PushWording.ANSWER_BY_TYPES)
    }

    @Test
    fun everyKeyTheWordingNamesIsOneOfTheAppsResources() {
        // The module reads the app's resources by name (`AndroidWordingStrings`), so a key the app
        // does not hold would fail only on a phone. `push-keys.txt` is the module's list
        // (`tools/test/push-keys.test.js` holds it to the code), and the release build keeps it
        // (`card_push_keep.xml`).
        val file = listOf(File("../push-wording/push-keys.txt"), File("push-wording/push-keys.txt"))
            .first { it.exists() }
        val keys = file.readLines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
        assertTrue(keys.size > PushWording.PUSH_TEXT.size, "push-keys.txt lists ${keys.size} keys")
        for (key in keys) {
            assertTrue(idOf(key, "string") != 0 || idOf(key, "plurals") != 0, "no R.string or R.plurals $key")
        }
    }

    // A key Compose Multiplatform names is the app's resource name (`stringsToAndroidRes`).
    @Suppress("DiscouragedApi")
    private fun idOf(key: String, type: String): Int = app.resources.getIdentifier(key, type, app.packageName)

    // ---- the readers -------------------------------------------------------------------------

    /** Runs [check] in each shipped language, on a 24-hour and a 12-hour device setting. */
    private fun forEveryReader(check: (Context, String) -> Unit) {
        for (hours in listOf("24", "12")) {
            Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, hours)
            for (tag in LANGUAGES) check(inLanguage(tag), "$tag/$hours")
        }
    }

    private fun inLanguage(tag: String): Context {
        val configuration = Configuration(app.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return app.createConfigurationContext(configuration)
    }

    // ---- the corpus --------------------------------------------------------------------------

    /** A full payload for [type]: every name a type may need. */
    private fun full(type: String?): Map<String, String> = buildMap {
        type?.let { put(PushPayload.TYPE, it) }
        put(PushPayload.ACTOR, "Lana")
        put(PushPayload.SUBJECT, "Dentist „Emma“")
        put(PushPayload.DATE, "2026-10-03")
        put(PushPayload.DAY_COUNT, "3")
        put(PushPayload.ANSWER_BY, DEADLINES.first().toString())
        put(PushPayload.AMOUNT, "1234.5")
        put(PushPayload.SHARE, "617.25")
        put(PushPayload.CURRENCY, "CZK")
        put(PushPayload.TARGET_USER_ID, "me")
        put(PushPayload.FAMILY_ID, "a__b")
    }

    @Suppress("LongMethod")
    private fun pushCorpus(): List<Pair<String, Map<String, String>>> = buildList {
        for (type in PushWording.PUSH_TEXT.keys - NEWER_THAN_THE_MOVE) {
            add("$type full" to full(type))
            add("$type no actor" to full(type) - PushPayload.ACTOR)
            add("$type blank actor" to full(type) + (PushPayload.ACTOR to "  "))
            add("$type no answer-by" to full(type) - PushPayload.ANSWER_BY)
            add("$type unreadable answer-by" to full(type) + (PushPayload.ANSWER_BY to "soon"))
            add("$type bare" to mapOf(PushPayload.TYPE to type))
        }
        for (count in listOf("1", "2", "4", "5", "11", "21", "22", "25", "0", "many")) {
            for (type in GROUP_TYPES) {
                add("$type count $count" to full(type) + (PushPayload.DAY_COUNT to count))
            }
        }
        for (date in listOf("2026-02-28", "2028-02-29", "2026-02-30", "not a date", "")) {
            add("swap date $date" to full(PushPayload.DAY_SWAP_ACCEPTED) + (PushPayload.DATE to date))
        }
        add("swap no date" to full(PushPayload.DAY_SWAP_DECLINED) - PushPayload.DATE)
        // Deleted account: the kept-until day from the instant, else the ISO day.
        val deleted = full(PushPayload.COPARENT_ACCOUNT_DELETED)
        add("deleted with instant" to deleted + (PushPayload.RETAINED_UNTIL to "1793570400000"))
        add("deleted near midnight" to deleted + (PushPayload.RETAINED_UNTIL to "1793487600000"))
        add("deleted unreadable instant" to deleted + (PushPayload.RETAINED_UNTIL to "x"))
        add("deleted no date" to deleted - PushPayload.DATE)
        // A new expense.
        val expense = full(PushPayload.EXPENSE_ADDED)
        add("expense no share" to expense - PushPayload.SHARE)
        add("expense unreadable share" to expense + (PushPayload.SHARE to "half"))
        add("expense euros" to expense + (PushPayload.CURRENCY to "EUR"))
        add("expense hryvnias" to expense + (PushPayload.CURRENCY to "UAH") + (PushPayload.AMOUNT to "1000000"))
        add("expense unknown currency" to expense + (PushPayload.CURRENCY to "XXZ"))
        add("expense lower-case currency" to expense + (PushPayload.CURRENCY to "czk"))
        add("expense no currency" to expense - PushPayload.CURRENCY)
        add("expense unreadable amount" to expense + (PushPayload.AMOUNT to "lots"))
        add("expense no amount" to expense - PushPayload.AMOUNT)
        add("expense exponent" to expense + (PushPayload.AMOUNT to "1.5E3"))
        // Every swap offer's wording, with and without its deadline.
        for (type in listOf(PushPayload.DAY_SWAP_OFFERED, PushPayload.DAY_SWAP_GROUP_OFFERED)) {
            val offer = full(type)
            add("$type gives one" to offer + (PushPayload.DATES_TO_YOU to "2026-11-06"))
            add("$type gives two unsorted" to offer + (PushPayload.DATES_TO_YOU to "2026-11-07, 2026-11-06"))
            add("$type gives five" to offer + (PushPayload.DATES_TO_YOU to FIVE_DAYS))
            add("$type asks one" to offer + (PushPayload.DATES_TO_SENDER to "2026-11-14"))
            add("$type asks two" to offer + (PushPayload.DATES_TO_SENDER to "2026-11-14,2026-11-15"))
            add("$type asks five" to offer + (PushPayload.DATES_TO_SENDER to FIVE_DAYS))
            add(
                "$type both" to offer + (PushPayload.DATES_TO_YOU to "2026-11-06") +
                    (PushPayload.DATES_TO_SENDER to "2026-11-14,2026-12-31")
            )
            add(
                "$type both no deadline" to offer - PushPayload.ANSWER_BY + (PushPayload.DATES_TO_YOU to "2026-11-06") +
                    (PushPayload.DATES_TO_SENDER to "2026-11-14")
            )
            add("$type some unreadable" to offer + (PushPayload.DATES_TO_YOU to "2026-11-06,soon,2026-02-30"))
            add("$type all unreadable" to offer + (PushPayload.DATES_TO_YOU to "soon, later"))
            add("$type leap day" to offer + (PushPayload.DATES_TO_SENDER to "2028-02-29"))
            add("$type empty fields" to offer + (PushPayload.DATES_TO_YOU to "") + (PushPayload.DATES_TO_SENDER to ","))
            add(
                "$type gives blank actor" to offer + (PushPayload.ACTOR to "") +
                    (PushPayload.DATES_TO_YOU to "2026-11-06")
            )
        }
        // The deadline sentence after bodies that do and do not end a sentence, at several moments.
        for (millis in DEADLINES) {
            val answerBy = PushPayload.ANSWER_BY to "$millis"
            add("change request at $millis" to full(PushPayload.CHANGE_REQUEST_CREATED) + answerBy)
            add("last chance at $millis" to full(PushPayload.REQUEST_LAST_CHANCE) + answerBy)
        }
        // What is dropped, and the chat message itself.
        add("unknown type" to full("a_type_from_a_newer_build"))
        add("no type" to full(null))
        add("chat message" to chat())
        add("chat message no actor" to chat() - PushPayload.ACTOR)
        add("chat message blank actor" to chat() + (PushPayload.ACTOR to " "))
        add("chat message no preview" to chat() - PushPayload.PREVIEW)
    }

    private fun chat(vararg fields: Pair<String, String>): Map<String, String> = mapOf(
        PushPayload.TYPE to PushPayload.CHAT_MESSAGE,
        PushPayload.ACTOR to "Lana",
        PushPayload.PREVIEW to "New event: Zahnarzt",
        PushPayload.CONVERSATION_ID to "a__b"
    ) + fields

    /** A settle-up card of [kind] for October 2026, its money and moment in [facts]. */
    private fun settleUp(kind: String, facts: Facts): Map<String, String> = card(kind, "EXPENSE", "2026-10", facts)

    /** A card's money and moment: its `whenIso`, `amount` and `currency`, each optional. */
    private data class Facts(val whenIso: String? = null, val amount: String? = null, val currency: String? = null)

    private fun card(
        kind: String,
        entityType: String,
        title: String?,
        facts: Facts = Facts()
    ): Map<String, String> = chat(
        PushPayload.ACTIVITY_KIND to kind,
        PushPayload.ACTIVITY_ENTITY_TYPE to entityType,
        PushPayload.ACTIVITY_ENTITY_ID to "id1"
    ) + listOfNotNull(
        title?.let { PushPayload.ACTIVITY_TITLE to it },
        facts.whenIso?.let { PushPayload.ACTIVITY_WHEN_ISO to it },
        facts.amount?.let { PushPayload.ACTIVITY_AMOUNT to it },
        facts.currency?.let { PushPayload.ACTIVITY_CURRENCY to it }
    )

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private fun cardCorpus(): List<Pair<String, Map<String, String>>> = buildList {
        for (kind in ActivityKind.entries) {
            val name = kind.name
            when {
                kind == ActivityKind.SETTLE_UP_OWED || kind == ActivityKind.SETTLE_UP_OWING -> {
                    add(name to settleUp(name, Facts("2026-10-01", "450.00", "CZK")))
                    add("$name euros" to settleUp(name, Facts("2026-10-01", "450.00", "EUR")))
                    add("$name no when" to settleUp(name, Facts(null, "450.00", "CZK")))
                    add("$name unreadable when" to settleUp(name, Facts("October", "450.00", "CZK")))
                    add("$name no currency" to settleUp(name, Facts("2026-10-01", "450.00")))
                    add("$name unreadable amount" to settleUp(name, Facts("2026-10-01", "lots", "CZK")))
                    add("$name no amount" to settleUp(name, Facts("2026-10-01", null, "CZK")))
                    add("$name unknown currency" to settleUp(name, Facts("2026-10-01", "450.00", "XXZ")))
                }
                kind == ActivityKind.SUPPORT_PROPOSED || kind == ActivityKind.SUPPORT_ACCEPTED -> {
                    add(name to card(name, "SUPPORT_AGREEMENT", "5", Facts(null, "3500.00", "CZK")))
                    add("$name no currency" to card(name, "SUPPORT_AGREEMENT", "5", Facts(null, "3500.00")))
                }
                kind.isPayment -> {
                    add(name to card(name, "PAYMENT", "2026-10", Facts(null, "450.00", "CZK")))
                    add("$name unreadable month" to card(name, "PAYMENT", "October", Facts(null, "450.00", "EUR")))
                    add("$name no amount" to card(name, "PAYMENT", "2026-10"))
                }
                else -> for (type in ActivityEntityType.entries) {
                    add("$name about ${type.name}" to card(name, type.name, "Swimming"))
                    add("$name about ${type.name} no title" to card(name, type.name, null))
                }
            }
        }
        for (date in listOf("2026-10-16", "2026-02-30", "16 October", "")) {
            add("day swap card $date" to card("DAY_SWAP_OFFERED", "DAY_SWAP", date))
        }
        for (wire in StickerKind.entries.map { it.wire } + listOf("a_kind_from_a_newer_build", "")) {
            add("sticker $wire" to card("STICKER_SENT", "STICKER", wire))
        }
        add("custody proposal with family id" to card("CUSTODY_PROPOSED", "CUSTODY_PROPOSAL", "uidA__uidB"))
        add("split proposal" to card("SPLIT_PROPOSED", "SPLIT_PROPOSAL", "", Facts(amount = "3500")))
        add("unknown kind" to card("A_KIND_FROM_A_NEWER_BUILD", "EVENT", "Swimming"))
        add("unknown entity" to card("EVENT_CREATED", "A_THING", "Swimming"))
        val blankId = chat(
            PushPayload.ACTIVITY_KIND to "EVENT_CREATED",
            PushPayload.ACTIVITY_ENTITY_TYPE to "EVENT",
            PushPayload.ACTIVITY_ENTITY_ID to " "
        )
        add("blank entity id" to blankId)
        add("card with blank actor" to card("EVENT_CREATED", "EVENT", "Zahnarzt") + (PushPayload.ACTOR to ""))
    }

    private companion object {
        val LANGUAGES = listOf("en", "cs", "de", "ru", "uk")

        /** The two pushes that open a day swap, which may name the children (`childNames`). */
        val OFFER_TYPES = setOf(PushPayload.DAY_SWAP_OFFERED, PushPayload.DAY_SWAP_GROUP_OFFERED)

        /** The three pushes that count a run of swapped days. */
        val GROUP_TYPES = listOf(
            PushPayload.DAY_SWAP_GROUP_OFFERED,
            PushPayload.DAY_SWAP_GROUP_ACCEPTED,
            PushPayload.DAY_SWAP_GROUP_DECLINED
        )

        /**
         * Types worded after the move, which the legacy copy never knew: each has an oracle of its
         * own ([theServersRequestReminderIsWordedAsThePhonesOwn]).
         */
        val NEWER_THAN_THE_MOVE = setOf(
            PushPayload.REQUEST_REMINDER,
            PushPayload.TRIAL_ENDING_SOON,
            PushPayload.TRIAL_ENDS_TODAY,
            PushPayload.ACCOUNT_INACTIVE_WARNING,
            PushPayload.CALENDAR_SHARE_REQUESTED,
            PushPayload.CALENDAR_SHARE_ANSWERED
        )

        /**
         * In Prague: 13 October 2026 at 10:00 and at 19:00 (a 12-hour clock's PM), and midnight
         * starting 1 January 2027 (the year changes in the reader's zone, not in UTC).
         */
        val DEADLINES = listOf(1_791_878_400_000L, 1_791_910_800_000L, 1_798_758_000_000L)

        val NAMES = listOf("Lana", null, "", "  ", "Jiří")

        const val FIVE_DAYS = "2026-11-06,2026-11-07,2026-11-08,2026-11-09,2026-11-10"

        val SUPPORT_CASES = listOf(
            Triple(LocalDate.of(2026, 11, 5), "CZK", 350_000L),
            Triple(LocalDate.of(2026, 12, 28), "EUR", 12_345L),
            Triple(LocalDate.of(2027, 3, 29), "UAH", 100_000_000L),
            Triple(LocalDate.of(2026, 10, 25), "RUB", 99L),
            Triple(LocalDate.of(2026, 1, 1), "XXZ", 100L)
        )
    }
}
