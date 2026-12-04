#!/usr/bin/env node
/**
 * Which sections of docs/DEVICE-CHECKLIST.md a pull request needs run on a real phone.
 *
 * CI proves what a JVM, an emulator and the Firebase emulators can prove. The checklist holds
 * the rest — an upgrade over data an older build wrote, a hardware Keystore, two phones in two
 * time zones — and it is 600 lines long, so nobody runs all of it for every pull request. This
 * maps the paths a pull request changes to the checklist sections those paths can break, and
 * prints a markdown checklist that the CI `report` job puts in the sticky PR comment under
 * "Manual checks this PR needs".
 *
 * The mapping is deliberately small and path-based. It errs towards listing a section: a check
 * run needlessly costs a few minutes on a phone, a check skipped is how "written but never run
 * on a device" happens. Changed app sources that no rule claims are listed separately rather
 * than silently dropped, so a gap in the table is visible in every comment it affects.
 *
 * Section titles are read from the checklist itself, by number, so renaming a heading needs no
 * edit here — but renumbering one does, and `tools/test/manual-test-plan.test.js` fails when a
 * rule names a section the checklist no longer has.
 *
 * Usage:
 *   node tools/manual-test-plan.js --base <sha> [--head HEAD] [--out plan.md]
 *   git diff --name-only main... | node tools/manual-test-plan.js --stdin
 *
 * No dependencies, like tools/check-invariants.js.
 */
'use strict';

const fs = require('fs');
const path = require('path');
const {execFileSync} = require('child_process');

const ROOT = path.resolve(__dirname, '..');
const CHECKLIST = 'docs/DEVICE-CHECKLIST.md';

/** Kotlin source root of the app, abbreviated `K/` in the patterns below. */
const K = 'app/src/main/java/com/coparently/app/';

/**
 * Where the strings live since MON-24 phase 2 (Task 9), abbreviated `S/` in the patterns below:
 * `:shared-ui`'s Compose Multiplatform resources, the files that were the app's `res/values…`
 * directories (all five), with the same names. The app's Android copy is generated from them.
 */
const S = 'shared-ui/src/commonMain/composeResources/';

/**
 * The shared Kotlin Multiplatform modules' production source roots (MON-24): `commonMain`,
 * `androidMain`, `iosMain` and the like, never a `…Test` set, in `shared/` (the domain) and
 * `shared-data/` (the data layer, from phase 2: the school import's Bakaláři client and Google
 * Calendar's `events.list` first, with the HTTP plumbing under `data/http/`) and `shared-ui/` (the
 * screens, from phase 2's Task 9; its strings are `S/`, below). Code moves there from
 * `K/` with its package unchanged, so a file under one of them is planned as the `K/` file it was —
 * the rules below keep naming the app's paths, and a move changes no check a phone needs.
 */
const SHARED_MAIN = /^shared(-data|-ui)?\/src\/(?![A-Za-z]*Test\/)[A-Za-z]+\/kotlin\/com\/coparently\/app\//;

/**
 * @param {string} file a changed path
 * @return {string} the path the rules are matched against: a shared production source as the
 *   app source it stands for, anything else unchanged
 */
function asAppSource(file) {
  return SHARED_MAIN.test(file) ? file.replace(SHARED_MAIN, K) : file;
}

/**
 * The mapping. `sections` are checklist section numbers ("2.1", or "7" for a top-level
 * section); `paths` are globs (`**` any depth, `*` within one segment), where a leading `K/`
 * stands for the app's Kotlin source root and a leading `S/` for the strings' directory. Order is the order the checklist runs in.
 */
const RULES = [
  {
    sections: ['0'],
    why: 'server code or rules change: the owner-ops deploys come first',
    paths: ['functions/**', 'firestore.rules', 'storage.rules', 'firestore.indexes.json',
      'firebase.json'],
  },
  {
    sections: ['2.1'],
    why: 'database, encryption or schema',
    paths: ['K/data/local/**', 'K/data/security/**', 'K/di/DatabaseBuilder.kt', 'K/di/DatabaseName.kt',
      'K/di/koin/DatabaseModule.kt', 'app/schemas/**', 'app/src/androidTest/**/data/local/**'],
  },
  {
    sections: ['2.2'],
    why: 'first run: splash, sign-in, consent, onboarding, theme or manifest',
    paths: ['K/presentation/splash/**', 'K/presentation/auth/**', 'K/presentation/consent/**',
      'K/presentation/onboarding/**', 'K/domain/onboarding/**', 'K/presentation/MainActivity.kt',
      'K/presentation/CoPlanlyApp.kt', 'K/presentation/AppLaunch.kt',
      'K/presentation/common/PermissionRequesters.kt', 'K/presentation/common/AndroidPermissionChecks.kt',
      'K/presentation/platform/**',
      'K/data/telemetry/**', 'K/data/platform/AnalyticsEvents.kt',
      'app/src/main/AndroidManifest.xml', 'app/src/main/res/values/themes.xml',
      'app/src/main/res/values-night/**'],
  },
  {
    sections: ['2.3'],
    why: 'what signing in agrees to: the age line, the terms and the policy links (L-12)',
    paths: ['K/presentation/auth/AuthLegalNotice.kt', 'K/presentation/consent/TelemetryConsentScreen.kt',
      'K/presentation/settings/SettingsScreen.kt', 'S/values*/legal_strings.xml'],
  },
  {
    sections: ['3.1'],
    why: 'a date picker or the dates it saves',
    paths: ['**/*DatePicker*', 'K/presentation/common/*PickerDates.kt', 'K/presentation/components/*TimePicker.kt',
      'K/presentation/event/**', 'K/presentation/changerequests/**',
      'K/presentation/childinfo/**', 'K/presentation/pets/**', 'K/presentation/profile/**'],
  },
  {
    sections: ['3.2'],
    why: 'motion or navigation',
    paths: ['K/presentation/theme/Motion*.kt', 'K/presentation/navigation/**',
      'K/presentation/calendar/MonthView.kt', 'K/presentation/common/MonthPaging*.kt'],
  },
  {
    sections: ['3.2'],
    why: 'the splash, a form\'s transition or a looping decoration',
    paths: ['K/presentation/MainActivity.kt', 'K/presentation/common/animations/**',
      'K/presentation/components/SkeletonLoading.kt', 'K/presentation/common/DiscardGuard.kt',
      'K/presentation/common/FormDraft.kt', 'K/presentation/navigation/BottomNavDestination.kt'],
  },
  {
    sections: ['3.14'],
    why: 'the colour schemes or the contrast level',
    paths: ['K/presentation/theme/Theme*.kt', 'K/presentation/theme/Contrast*',
      'tools/generate-contrast-schemes.py'],
  },
  {
    sections: ['3.17'],
    why: 'the tabs\' wide layouts or the QR scanner',
    // `TwoPane*`: its window width is an `expect` since MON-24 (`TwoPane.android.kt`, `.ios.kt`).
    paths: ['K/presentation/common/TwoPane*', 'K/presentation/home/HomeScreen.kt',
      'K/presentation/chat/ConversationsScreen.kt', 'K/presentation/pairing/**'],
  },
  {
    sections: ['3.18'],
    why: 'the Bakaláři school import',
    // `K/data/http/**`: the Ktor client both imports call out through (MON-24, `shared-data/`).
    paths: ['K/data/school/**', 'K/domain/school/**', 'K/presentation/school/**', 'K/data/http/**'],
  },
  {
    sections: ['3.36'],
    why: 'the EduPage school import',
    paths: ['K/data/school/**', 'K/domain/school/**', 'K/presentation/school/**', 'K/data/http/**'],
  },
  {
    sections: ['3.16'],
    why: 'the Add button, "Later", the default currency or the reader\'s clock',
    paths: ['K/presentation/common/FabScrollVisibility.kt', 'K/presentation/expenses/ExpenseScreen.kt',
      'K/presentation/home/AwaitingDialogs.kt', 'K/presentation/home/PutOffAsksViewModel.kt',
      'K/data/money/**', 'K/data/repository/PreferencesRepositoryImpl.kt', 'K/utils/LocalizedDates.kt',
      // The common half of the reader's clock since MON-24 (`ClockFormat.is24Hour`, the date seam).
      'K/utils/ClockFormat.kt', 'K/utils/ReaderDateText*'],
  },
  {
    sections: ['3.15'],
    why: 'the Today widget, or the functions it computes the day with',
    paths: ['K/presentation/widget/**', 'app/src/main/res/xml/today_widget_info.xml',
      'S/values*/widget_strings.xml',
      'app/src/main/res/drawable/widget_today_preview.xml', 'K/domain/home/HomeWeek.kt',
      'K/domain/custody/HandoverCalculator.kt'],
  },
  {
    sections: ['3.3'],
    why: 'parent colours, a colour of one\'s own, and the co-parent\'s colour arriving live',
    paths: ['K/presentation/theme/ParentColors.kt', 'K/presentation/theme/ParentPalette.kt',
      'K/presentation/theme/ParentToneMath.kt', 'K/presentation/theme/ParentColorCode.kt',
      'K/presentation/theme/Color.kt', 'K/presentation/common/ParentsSource.kt',
      'K/presentation/common/ParentPalette*', 'K/presentation/calendar/**',
      'K/presentation/settings/ParentColorDialog.kt', 'K/data/repository/PartnerProfileFlow.kt'],
  },
  {
    sections: ['3.4'],
    why: 'holidays',
    paths: ['K/domain/holidays/**'],
  },
  {
    sections: ['3.5'],
    why: 'custody schedule or contact windows',
    paths: ['K/domain/custody/**', 'K/presentation/custody/**', 'K/data/repository/Custody*'],
  },
  {
    sections: ['3.11'],
    why: 'seasonal custody layers or holiday fairness',
    paths: ['K/domain/custody/SeasonalLayer.kt', 'K/domain/custody/HolidayFairness.kt',
      'K/domain/holidays/SchoolVacationSuggestions.kt', 'K/presentation/custody/Seasonal*',
      'K/presentation/custody/HolidayFairness*', 'K/data/repository/SeasonalLayerJson.kt'],
  },
  {
    sections: ['3.12'],
    why: 'the parenting plan proposing a schedule, or a proposal\'s plan citation',
    paths: ['K/domain/parentingplan/PlanScheduleLink.kt', 'K/domain/parentingplan/PlanCitation.kt',
      'K/presentation/parentingplan/**', 'K/domain/custody/CustodyProposal*'],
  },
  {
    sections: ['3.13'],
    why: 'a child\'s own custody schedule',
    paths: ['K/domain/custody/ChildScheduleOverride.kt', 'K/domain/custody/ChildCustody.kt',
      'K/presentation/custody/Child*', 'K/presentation/calendar/ChildCustodyBand.kt',
      'K/presentation/home/ChildrenToday*', 'K/data/repository/ChildOverrideJson.kt'],
  },
  {
    sections: ['3.19'],
    why: 'the child-health consent or what withdrawing it clears (L-2)',
    paths: ['K/domain/consent/HealthConsent*', 'K/data/consent/**', 'K/presentation/consent/HealthConsent*',
      'K/presentation/childinfo/AddEditChildInfoScreen.kt',
      'S/values*/health_consent_strings.xml'],
  },
  {
    sections: ['3.20'],
    why: 'the calendar feed as an iPhone subscribes to it (MON-17)',
    paths: ['K/presentation/settings/CalendarFeed*', 'K/data/repository/CalendarFeedRepositoryImpl.kt',
      'K/domain/feed/**', 'K/domain/repository/CalendarFeedRepository.kt',
      'S/values*/calendar_feed_strings.xml'],
  },
  {
    sections: ['3.21'],
    why: 'voice dictation in the chat composer (on-device only)',
    paths: ['K/presentation/chat/ChatDictation.kt', 'K/presentation/chat/DictationViewModel.kt',
      'K/presentation/chat/MessageInput.kt', 'K/domain/dictation/**', 'K/data/dictation/**',
      'K/presentation/common/PermissionRequesters.kt', 'K/presentation/common/AndroidPermissionChecks.kt',
      // The language's Android half since MON-24 (`Dictation.rememberLanguageTag`).
      'K/presentation/chat/DictationLanguage.kt', 'K/presentation/platform/Dictation.kt',
      'S/values*/voice_strings.xml'],
  },
  {
    sections: ['3.22'],
    why: 'the AI assist (reply suggestions, month summary, its consent) or the month in review',
    paths: ['K/domain/ai/**', 'K/data/ai/**', 'K/presentation/ai/**', 'K/di/koin/AiModule.kt',
      'K/presentation/chat/ReplySuggestion*', 'K/presentation/chat/MessageTemplatesBottomSheet.kt',
      'K/domain/review/**', 'K/presentation/review/**',
      'S/values*/ai_strings.xml', 'S/values*/month_review_strings.xml'],
  },
  {
    sections: ['3.23'],
    why: 'event reminders: on the minute, which occurrence, synced events, after a reboot, cleared at sign-out',
    paths: ['K/data/notification/EventReminderScheduler.kt', 'K/data/notification/ReminderWorker.kt',
      'K/data/notification/ReminderEvents.kt', 'K/domain/notification/Reminder*',
      'K/data/notification/ReminderAlarms.kt', 'K/data/notification/ReminderReceivers.kt',
      'K/data/notification/ReminderRearm.kt', 'K/data/notification/DueReminders.kt',
      'K/data/notification/ArmedReminders.kt',
      'K/data/session/AccountSwitchGuard.kt', 'K/data/session/AccountDeletionService.kt'],
  },
  {
    sections: ['3.24'],
    why: 'the hour gutter\'s clock, holiday names, an event\'s colour on Home, or a chip\'s member initial',
    paths: ['K/utils/LocalizedDates.kt', 'K/utils/ClockFormat.kt', 'K/utils/ReaderDateText*',
      'K/presentation/theme/WindowSize.kt',
      'K/presentation/common/HolidayNames.kt', 'K/domain/holidays/CzechSchoolBreak.kt',
      'K/presentation/calendar/EventMemberMark.kt', 'K/presentation/calendar/DayWeekView.kt',
      'K/presentation/home/HomeScreen.kt'],
  },
  {
    sections: ['3.25'],
    why: 'settle up: the card, the IBAN, the Money card\'s and Expenses\' settle-up panel, or the payment QR code a bank reads',
    paths: ['K/domain/payment/**', 'K/data/payment/**', 'K/presentation/payments/SettleUp*',
      'K/presentation/home/MoneyCard.kt', 'S/values*/payment_strings.xml',
      'K/presentation/expenses/SettleUpDialog.kt', 'K/presentation/expenses/SettleUpViewModel.kt',
      'K/presentation/expenses/ExpenseSummaryHeader.kt',
      // Since MON-24: the code's matrix and shared PNG (`QrCodes`, ZXing in `AndroidQrCodes`), and
      // the amounts in the reader's conventions.
      'K/presentation/platform/*QrCodes.kt', 'K/utils/ReaderMoneyText*',
      'K/presentation/expenses/CurrencyFormat.kt'],
  },
  {
    sections: ['3.26'],
    why: 'an event over several days or all day: the form\'s end date and switch, and how they are drawn',
    paths: ['K/presentation/event/AddEditEventScreen.kt', 'K/presentation/event/EventViewModel.kt',
      'K/domain/events/AllDayEvent.kt', 'K/presentation/calendar/EventsByDay.kt'],
  },
  {
    sections: ['3.27'],
    why: 'Zuzana\'s 21 October changes: onboarding notifications, the Calendar tab, the expense and important-event pushes, the event owner, day swaps',
    paths: ['K/presentation/onboarding/OnboardingScreen.kt', 'K/presentation/navigation/CalendarTabTaps.kt',
      'K/presentation/event/EventOwnerViewModel.kt', 'K/presentation/event/EventPreviewSheet.kt',
      'K/presentation/calendar/SwapSelection.kt', 'K/presentation/calendar/components/DaySwapStrip.kt',
      'K/presentation/calendar/components/DaySwapSheet.kt', 'K/presentation/changerequests/SwapDayAnswers.kt',
      'K/presentation/home/AwaitingDialogs.kt'],
  },
  {
    sections: ['3.28'],
    why: 'stickers between the parents: the role question, the Family tab card, sending, no app stickers',
    paths: ['K/domain/stickers/**', 'K/data/stickers/**', 'K/presentation/stickers/**'],
  },
  {
    sections: ['3.29'],
    why: 'a new user\'s first week: the Family tab, Home leading with today, Expenses as a detail screen, the requests pop-up, the legend',
    paths: ['K/presentation/family/**', 'K/presentation/home/HomeScreen.kt', 'K/presentation/home/HomeAskQueue.kt',
      'K/presentation/home/MonthMoney.kt', 'K/presentation/home/MonthSpend.kt', 'K/presentation/navigation/NavGraph.kt',
      'K/presentation/navigation/AppDestination.kt', 'K/presentation/navigation/BottomNavDestination.kt', 'K/presentation/calendar/components/CustodyLegend.kt',
      'K/presentation/chat/MessagesList.kt', 'K/presentation/settings/SettingsScreen.kt',
      'K/presentation/expenses/ExpenseScreen.kt'],
  },
  {
    sections: ['3.30'],
    why: 'the second audit: one Home ask per visit, the dated schedule caption, the opening hour, who paid, questioning an expense, the friend push',
    paths: ['K/presentation/home/AwaitingDialogs.kt', 'K/presentation/home/HomeAskQueue.kt',
      'K/presentation/custody/CustodySetupScreen.kt', 'K/presentation/custody/CustodySetupViewModel.kt',
      'K/presentation/calendar/OpeningHour.kt', 'K/presentation/calendar/DayWeekView.kt',
      'K/presentation/expenses/AddExpenseScreen.kt', 'K/presentation/expenses/ExpenseScreen.kt',
      'K/presentation/changerequests/FoldedMonth.kt', 'K/data/remote/firebase/PushRouting.kt',
      'K/data/remote/firebase/PushDestination.kt'],
  },
  {
    sections: ['3.31'],
    why: 'the tester round of 25 October: earlier families, the vault after an unpair, stickers in the chat, payments, child support, per-family slots',
    paths: ['K/data/family/**', 'K/presentation/family/EarlierFamilies*.kt', 'K/data/payment/**',
      'K/domain/payments/**', 'K/presentation/payments/**', 'K/data/support/**', 'K/domain/support/**',
      'K/presentation/support/**', 'K/presentation/expenses/ExpenseSummaryHeader.kt',
      'K/presentation/chat/SettleUpPayment.kt', 'K/presentation/common/ParentsSource.kt'],
  },
  {
    sections: ['3.32'],
    why: 'day swaps: the ⇄ button, choosing across months, the marks, the sheet, the push wording, answering by day, Home\'s "you"',
    paths: ['K/presentation/calendar/SwapTap.kt', 'K/presentation/calendar/SwapMark*.kt',
      'K/presentation/calendar/SwapSelectionChrome.kt', 'K/presentation/calendar/components/DaySwap*.kt',
      'K/presentation/calendar/components/SwapDayChips.kt', 'K/presentation/changerequests/DaySwapCard.kt',
      'K/presentation/changerequests/SwapOfferContent.kt', 'K/presentation/changerequests/SwapDayAnswers.kt',
      'K/data/repository/SwapPush.kt', 'K/data/remote/firebase/SwapPushWording.kt',
      'K/domain/custody/SwapSides.kt', 'K/presentation/home/ChildrenTodayLines.kt'],
  },
  {
    sections: ['3.33'],
    why: 'child support, professional access and the parenting plan in Requests, and the switcher\'s dot for them',
    paths: ['K/domain/changerequests/FamilyAgreements.kt', 'K/data/requests/FamilyAgreementsSource.kt',
      'K/data/requests/AgreementWithdrawals.kt', 'K/presentation/changerequests/AgreementRows.kt',
      'K/data/family/AgreementSignalSources.kt', 'K/data/family/OtherFamiliesSignals.kt'],
  },
  {
    sections: ['3.42'],
    why: 'accounts: Sign in with Apple, the sign-in methods, the new-account question, Apple\'s token or Google Calendar on an iPhone',
    paths: ['K/presentation/auth/**', 'K/presentation/settings/SignInMethods*.kt',
      'K/presentation/onboarding/NewAccount*.kt', 'K/presentation/platform/CredentialSignIn.kt',
      'K/presentation/platform/*GoogleCalendarSignIn.kt', 'K/data/remote/firebase/AccountLinking.kt',
      'K/data/remote/firebase/*AccountLinking.kt', 'K/data/remote/firebase/SignInMethods.kt',
      'K/data/remote/firebase/AppleTokens.kt', 'K/data/remote/google/IosGoogleCalendarAccount.kt',
      'K/data/remote/google/GoogleGrantRevocation.kt', 'K/ios/Apple*.kt', 'K/ios/IosCredentialSignIn.kt',
      'K/ios/controls/AppleIdButton.kt', 'iosApp/CoPlanly/AppleSignInBridge.swift',
      'iosApp/CoPlanly/GoogleSignInBridge.swift', 'iosApp/CoPlanly/CoPlanly.entitlements',
      'functions/apple-auth.js'],
  },
  {
    sections: ['3.43'],
    why: 'pushes and reminders on an iPhone: registration, the notification extension, the App Group, a tapped push, local event and child support reminders',
    paths: ['K/data/remote/firebase/IosPush*.kt', 'K/data/remote/firebase/NotificationPermission.kt',
      'K/data/notification/Ios*.kt', 'K/data/notification/LocalNotificationCenter.kt',
      'K/data/notification/AppReminderWording.kt', 'K/ios/AppGroupShare.kt', 'K/ios/IosApp.kt',
      'push-wording/src/iosMain/**', 'push-wording/push-keys.txt', 'tools/ios/generate-push-strings.js',
      'iosApp/CoPlanlyNotifications/**', 'iosApp/CoPlanly/PushTokenBridge.swift',
      'iosApp/CoPlanly/AppDelegate.swift', 'iosApp/CoPlanly/CoPlanly.entitlements'],
  },
  {
    sections: ['3.44'],
    why: 'the Today widget and background refresh on an iPhone: the snapshot, the widget extension, the refresh task and the daily school import',
    paths: ['K/presentation/widget/**', 'K/ios/Widget*.kt', 'K/ios/IosWidget*.kt', 'K/ios/BackgroundRefresh.kt',
      'K/ios/IosLifecycle.kt', 'K/data/school/DailySchoolImport.kt', 'K/data/school/IosSchoolImportJob.kt',
      'K/data/session/SessionEndingHook.kt', 'K/data/sync/ForegroundSyncRunner.kt',
      'iosApp/CoPlanlyWidget/**', 'iosApp/CoPlanly/BackgroundRefreshBridge.swift',
      'iosApp/CoPlanly/WidgetReloadBridge.swift'],
  },
  {
    sections: ['3.45'],
    why: 'the iPhone\'s platform halves: Quick Look, the dialler and mail drafts, the clipboard and paste control, the QR scanner, the invitation\'s QR, on-device dictation and PAY by square',
    paths: ['K/presentation/platform/Ios*.kt', 'K/presentation/platform/PlatformUris.kt',
      'K/ios/controls/QrScannerController.kt', 'K/ios/controls/PasteButton.kt',
      'K/presentation/pairing/IosInviteQrCodes.kt', 'K/presentation/chat/IosSpeechDictation.kt',
      'K/presentation/chat/AppleSpeechRecognizerSource.kt', 'shared/**/Lzma1Encoder*', '**/lzma/**',
      'iosApp/CoPlanly/*.lproj/InfoPlist.strings'],
  },
  {
    sections: ['3.46'],
    why: 'Home\'s order and Requests heading, the calendar\'s K1 header, bar and pills, or what the chat thread draws, counts and where a card\'s push opens',
    paths: ['K/presentation/home/HomeSection.kt', 'K/presentation/home/HomeScreen.kt',
      'K/presentation/home/RequestsBlock.kt', 'K/presentation/home/MoneyCard.kt',
      'K/presentation/common/HeadingLines.kt', 'K/presentation/calendar/components/CalendarHeader.kt',
      'K/presentation/calendar/components/CalendarMonthBar.kt',
      'K/presentation/calendar/components/CalendarLegendSheet.kt',
      'K/presentation/calendar/components/CalendarTopBar.kt', 'K/presentation/calendar/MonthCellPills.kt',
      'K/presentation/calendar/CellPills.kt', 'K/domain/chat/ThreadMessages.kt',
      'K/domain/chat/ChatReadState.kt', 'K/presentation/chat/MessagesList.kt',
      'K/data/local/dao/MessageDao.kt', 'K/data/remote/firebase/PushDestination.kt',
      'K/data/remote/firebase/PushNotifier.kt', 'K/presentation/LaunchLinks.kt',
      'S/values*/calendar_strings.xml', 'S/values*/home_requests_strings.xml'],
  },
  {
    sections: ['3.51'],
    why: 'sharing a co-parent\'s calendar: asking and answering, the published busy time, the busy column, month mark and freshness line, the co-parent\'s avatar in the headers or the important-event warning',
    paths: ['K/presentation/availability/**', 'K/data/availability/**', 'K/domain/availability/**',
      'K/presentation/common/CoParentCalendar.kt', 'K/presentation/common/CoParentHeaderViewModel.kt',
      'K/presentation/common/FamilyAvatars.kt', 'K/presentation/calendar/CoParentBusy*.kt',
      'K/presentation/calendar/components/CalendarMonthBar.kt', 'K/presentation/event/CoParentConflict.kt',
      'K/ios/CalendarSharingFlags.kt', 'S/values*/calendar_sharing_strings.xml'],
  },
  {
    sections: ['3.50'],
    why: 'the family subscription: the trial, the paywall, buying and restoring in Google Play, the comp list or what stays free',
    paths: ['K/presentation/billing/**', 'K/data/billing/**', 'K/domain/billing/**',
      'app/src/main/java/com/coparently/app/presentation/platform/AndroidStoreBilling.kt',
      'functions/billing.js', 'functions/play-api.js', 'S/values*/billing_strings.xml'],
  },
  {
    sections: ['3.49'],
    why: 'the December 2026 security hardening: the activities\' task affinity, the iPhone\'s emulator fallback, widget redaction and app-switcher cover, or the pairing screen without e-mailed invitations',
    paths: ['app/src/main/AndroidManifest.xml', 'iosApp/CoPlanly/SceneDelegate.swift',
      'iosApp/CoPlanly/AppDelegate.swift', 'iosApp/CoPlanlyWidget/**', 'iosApp/project.yml',
      'K/presentation/pairing/PairingScreen.kt', 'K/data/repository/PairingRepositoryImpl.kt'],
  },
  {
    sections: ['3.48'],
    why: 'the month grid\'s bars across days, an event type\'s icon, a waiting event\'s hatch, an important event landing on edit, or Android\'s floating "+"',
    paths: ['K/presentation/calendar/PillSegment.kt', 'K/presentation/calendar/MonthCellPills.kt',
      'K/presentation/calendar/WaitingHatch.kt', 'K/presentation/calendar/DayWeekView.kt',
      'K/presentation/calendar/CalendarScreen.kt', 'K/presentation/common/EventTypeIcons.kt',
      'K/presentation/common/NewEventTypeDialog.kt', 'K/presentation/event/AddEditEventScreen.kt',
      'K/domain/events/CalendarVisibility.kt', 'K/domain/events/EventAcceptanceTransition.kt',
      'S/values*/event_strings.xml'],
  },
  {
    sections: ['3.47'],
    why: 'the chat thread\'s newest-first list, its replies (swipe, long-press menu, quote, reply bar, the draft kept beside the text) or the export line that names what a reply answers',
    paths: ['K/presentation/chat/MessagesList.kt', 'K/presentation/chat/BubbleActions.kt',
      'K/presentation/chat/ReplyViews.kt', 'K/presentation/chat/ChatScreen.kt',
      'K/presentation/chat/ChatViewModel.kt', 'K/presentation/chat/ChatSearchViewModel.kt',
      'K/presentation/chat/SendHold.kt', 'K/presentation/chat/ChatReport.kt',
      'K/domain/chat/ReplyQuote.kt', 'K/domain/chat/NewestButton.kt',
      'K/domain/export/RecordReplyText.kt', 'K/domain/export/CommunicationRecord*.kt',
      'K/domain/export/RecordLayout.kt', 'K/data/export/CommunicationRecordSource.kt',
      'S/values*/chat_strings.xml', 'S/values*/export_strings.xml'],
  },
  {
    sections: ['3.6', '4.2'],
    why: 'strings, locales, the language picker or the rule that picks the app\'s language',
    paths: ['S/values*/**', 'app/src/main/res/xml/locales_config.xml',
      'K/presentation/settings/AppLanguage.kt', 'K/presentation/settings/SystemDefaultRelaunch.kt',
      'K/utils/AppLocale.kt', 'K/domain/language/**'],
  },
  {
    sections: ['3.7'],
    why: 'push notifications',
    paths: ['K/data/remote/firebase/FcmService.kt', 'K/data/remote/firebase/PushRegistration.kt',
      'K/data/remote/firebase/PushPayload.kt',
      'K/data/remote/firebase/PushNotifier.kt', 'K/data/notification/**', 'K/domain/notification/**', '**/*MessagingService*',
      'push-wording/**', 'K/utils/AndroidReaderClock.kt',
      'S/values*/push_strings.xml'],
  },
  {
    sections: ['3.8'],
    why: 'receipt OCR',
    paths: ['K/data/mlkit/**', 'K/domain/receipts/**'],
  },
  {
    sections: ['3.9'],
    why: 'a screen whose insets, keyboard or accessibility only a phone shows',
    paths: ['K/presentation/home/**', 'K/domain/home/**', 'K/presentation/common/**',
      'K/presentation/components/**', 'K/presentation/expenses/**', 'K/presentation/settings/**', 'K/presentation/sync/**'],
  },
  {
    sections: ['3.9'],
    why: 'the Google Calendar connection, its consent and its import',
    paths: ['K/data/remote/google/**', 'K/data/sync/CalendarSyncRepository.kt', 'K/data/http/**'],
  },
  {
    sections: ['3.10'],
    why: 'record photos (L-4), photo upload or Storage rules',
    paths: ['storage.rules', 'K/presentation/pets/**', 'K/presentation/childinfo/**',
      '**/*Upload*', 'K/**/*Photo*', 'K/domain/files/**', 'K/data/files/**',
      // The image seam since MON-24: every record photo is drawn through `AppImage`, whose Android
      // half (`CoilImages`) is the one Coil call that fetches it, and the viewer and avatar above it.
      'K/presentation/platform/PlatformImages.kt', 'K/presentation/platform/AndroidPlatform.kt',
      'K/presentation/common/AccountAvatar.kt', 'K/presentation/common/ZoomableImage.kt',
      'functions/record-photos.js'],
  },
  {
    sections: ['4.1'],
    why: 'R8, stored JSON models or the build itself',
    paths: ['app/proguard-rules.pro', 'app/build.gradle.kts', 'build.gradle.kts',
      'gradle.properties', 'gradle/**', 'settings.gradle.kts', 'K/data/sync/**',
      'tools/check-r8-mapping.js', 'app/proguard-r8test.pro', 'app/src/r8Test/**', 'tools/check-r8-probe.js',
      'tools/run-r8-probe.sh'],
  },
  {
    sections: ['5.1'],
    why: 'chat',
    paths: ['K/presentation/chat/**', 'K/domain/chat/**', 'K/data/chat/**', 'K/**/*Message*',
      'K/**/*Chat*', 'K/**/Conversation*'],
  },
  {
    sections: ['5.2'],
    why: 'families, the family switcher, or inviting a second co-parent',
    paths: ['K/presentation/common/FamilySwitcher*', 'K/domain/family/**', 'K/data/family/**',
      'K/presentation/common/ParentsSource.kt', 'K/presentation/pairing/**',
      'K/data/repository/PairingRepositoryImpl.kt'],
  },
  {
    sections: ['5.3'],
    why: 'a wire-format fixture changed: this build writes a shape the previous build has not read on a phone',
    paths: ['app/src/test/resources/wire/current/**'],
  },
  {
    sections: ['5.3'],
    why: 'pairing or anything the co-parent\'s phone reads',
    paths: ['K/domain/pairing/**', 'K/presentation/pairing/**', 'K/data/sync/**',
      'K/data/repository/**', 'K/data/remote/**', 'firestore.rules', 'functions/**'],
  },
  {
    sections: ['5.7'],
    why: 'the pairing link, its web page, or the name a code shows before linking',
    paths: ['K/domain/pairing/**', 'K/presentation/pairing/**', 'K/presentation/MainActivity.kt',
      'K/presentation/AppLaunch.kt',
      'K/data/remote/firebase/PairingFunctions.kt', 'web/pair/**',
      'S/values*/pairing_strings.xml'],
  },
  {
    sections: ['5.8'],
    why: 'requests: Home\'s Requests block, its action cards and Details, the Proposed | Now preview, "N new", or the inbox and its history',
    paths: ['K/presentation/changerequests/**', 'K/domain/changerequests/**',
      'K/presentation/home/Request*', 'K/presentation/home/HomeFeed*',
      'S/values*/change_requests_strings.xml'],
  },
  {
    sections: ['5.9'],
    why: 'request deadlines: the clock, reminders, the last chance and "No answer"',
    paths: ['K/data/requests/**',
      'K/domain/changerequests/RequestClock*', 'K/domain/changerequests/RequestDeadline*',
      'K/domain/changerequests/AnswerBy*', 'K/domain/changerequests/ReminderPlan*',
      'K/domain/changerequests/RequestCap*',
      'K/presentation/common/AnswerByField*',
      'K/presentation/changerequests/CardClock*',
      'S/values*/request_deadline_strings.xml'],
  },
  {
    sections: ['5.9', '5.10'],
    why: 'the server\'s request clock steps (MON-25): a request\'s end, the proposer\'s two pushes, and the answering parent\'s reminders',
    paths: ['functions/request-clock*.js', 'functions/reminder-plan.js'],
  },
  {
    sections: ['5.6'],
    why: 'a calendar friend, whose grants are one per family',
    paths: ['K/presentation/friends/**', 'K/domain/friends/**', 'K/data/repository/Friend*',
      'S/values*/friend_strings.xml'],
  },
  {
    sections: ['5.5'],
    why: 'the document vault or chat attachments',
    paths: ['K/presentation/documents/**', 'K/domain/documents/**', 'K/data/documents/**',
      'K/domain/files/**', 'K/data/files/**', 'K/**/*Attachment*', 'storage.rules',
      // A picked file's name and size since MON-24 (the chat's confirmation and chip).
      'K/presentation/platform/FileDetails.kt',
      'S/values*/shared_files_strings.xml'],
  },
  {
    sections: ['6'],
    why: 'export, the private journal it can carry, or the page that verifies it',
    paths: ['K/presentation/export/**', 'K/domain/export/**', 'K/data/export/**',
      'K/data/versions/**', 'app/src/main/res/xml/file_paths.xml',
      'K/presentation/journal/**', 'K/domain/journal/**',
      'S/values*/journal_strings.xml', 'web/verify/**'],
  },
  {
    sections: ['7'],
    why: 'account deletion',
    paths: ['**/*AccountDeletion*', 'functions/index.js', 'K/data/session/**'],
  },
  {
    sections: ['7.1'],
    why: 'the thread kept after a co-parent deleted their account (L-5)',
    paths: ['**/*AccountDeletion*', 'K/data/chat/DepartedThreadSource.kt', 'K/domain/chat/DepartedThread.kt',
      'K/presentation/chat/DepartedThread*'],
  },
];

/**
 * Paths whose change needs no phone at all. They are neither mapped nor reported as unmapped.
 */
const NO_DEVICE = ['docs/**', '**/*.md', '.github/**', 'tools/**', 'firestore-tests/**', 'web-tests/**',
  'app/src/test/**', 'shared/src/*Test/**', 'shared-data/src/*Test/**', 'app/config/detekt/**', '.cursor/**', '.gitignore', 'LICENSE'];

/**
 * @param {string} glob a pattern from RULES or NO_DEVICE
 * @return {RegExp} the anchored regular expression it stands for
 */
function globToRegExp(glob) {
  const expanded = glob.startsWith('K/') ? K + glob.slice(2) : glob.startsWith('S/') ? S + glob.slice(2) : glob;
  let re = '';
  for (let i = 0; i < expanded.length; i++) {
    const c = expanded[i];
    if (c === '*' && expanded[i + 1] === '*') {
      // `**/` matches zero or more whole segments; a trailing `**` matches anything.
      if (expanded[i + 2] === '/') {
        re += '(?:.*/)?';
        i += 2;
      } else {
        re += '.*';
        i += 1;
      }
    } else if (c === '*') {
      re += '[^/]*';
    } else {
      re += c.replace(/[.+?^${}()|[\]\\]/g, '\\$&');
    }
  }
  return new RegExp('^' + re + '$');
}

/**
 * Reads the numbered sections of the checklist: "## 7. Last: …" is section "7",
 * "### 2.1 SEC-2 …" is "2.1".
 * @param {string} markdown the checklist
 * @return {Map<string, string>} section number → heading text, markdown emphasis removed
 */
function parseSections(markdown) {
  const sections = new Map();
  for (const line of markdown.split(/\r?\n/)) {
    const m = /^#{2,3}\s+(\d+(?:\.\d+)?)\.?\s+(.*)$/.exec(line);
    if (m) sections.set(m[1], m[2].replace(/\*\*|`/g, '').trim());
  }
  return sections;
}

/**
 * GitHub's heading anchor: lower case, punctuation other than `-` and `_` removed, each space a
 * hyphen (so "a · b" becomes "a--b").
 * @param {string} heading the full heading text after the hashes
 * @return {string} the anchor, without `#`
 */
function anchorFor(heading) {
  return heading.replace(/\*\*|`/g, '').trim().toLowerCase()
      .replace(/[^\p{L}\p{N}\s_-]/gu, '').replace(/ /g, '-');
}

/**
 * The heart of it, pure so it can be tested.
 * @param {string[]} files changed paths, repository-relative
 * @param {string} checklist the checklist's markdown
 * @param {Map<string, string[]>} [e2eBySection] checklist section → the two-parent e2e tests that
 *   already run its mechanism (from `tools/e2e/coverage.json`, see {@link e2eBySection})
 * @return {{items: {section: string, title: string, why: string[], files: string[], e2e: string[]}[],
 *   unmapped: string[], missing: string[]}} the plan
 */
function planFor(files, checklist, e2eBySection = new Map()) {
  const sections = parseSections(checklist);
  const compiled = RULES.map((r) => ({...r, res: r.paths.map(globToRegExp)}));
  const noDevice = NO_DEVICE.map(globToRegExp);
  const bySection = new Map();
  const unmapped = [];
  const missing = new Set();

  for (const file of files) {
    // Documentation needs no phone, wherever it lives (functions/README.md is not server code).
    if (/\.md$/.test(file)) continue;
    const subject = asAppSource(file);
    let claimed = false;
    for (const rule of compiled) {
      if (!rule.res.some((re) => re.test(subject))) continue;
      claimed = true;
      for (const s of rule.sections) {
        if (!sections.has(s)) {
          missing.add(s);
          continue;
        }
        const item = bySection.get(s) ||
          {section: s, title: sections.get(s), why: [], files: [], e2e: e2eBySection.get(s) || []};
        if (!item.why.includes(rule.why)) item.why.push(rule.why);
        if (!item.files.includes(file)) item.files.push(file);
        bySection.set(s, item);
      }
    }
    if (!claimed && !noDevice.some((re) => re.test(file)) && subject.startsWith('app/src/main/')) {
      unmapped.push(file);
    }
  }

  const order = [...sections.keys()];
  const items = [...bySection.values()].sort((a, b) => order.indexOf(a.section) - order.indexOf(b.section));
  return {items, unmapped, missing: [...missing]};
}

/**
 * @param {ReturnType<typeof planFor>} plan the plan
 * @param {{link?: string}} [opts] link: URL of the checklist at the pull request's head
 * @return {string} markdown for the PR comment
 */
function toMarkdown(plan, opts = {}) {
  const lines = ['### Manual checks this PR needs', ''];
  if (plan.items.length === 0) {
    lines.push('None: nothing this PR changes maps to a section of `' + CHECKLIST + '`.');
  } else {
    lines.push(`From \`${CHECKLIST}\`, chosen by the paths this PR changes ` +
        '(`tools/manual-test-plan.js`). Run them on a phone before merging, or say why not.', '');
    for (const item of plan.items) {
      const label = `§${item.section} ${item.title}`;
      const heading = opts.link ?
        `[${label}](${opts.link}#${anchorFor(`${item.section}${item.section.includes('.') ? '' : '.'} ${item.title}`)})` :
        label;
      const shown = item.files.slice(0, 3).map((f) => '`' + f.replace(K, '…/') + '`').join(', ');
      const more = item.files.length > 3 ? ` and ${item.files.length - 3} more` : '';
      lines.push(`- [ ] ${heading}  `, `  ${item.why.join('; ')}: ${shown}${more}`);
      if (item.e2e && item.e2e.length) {
        lines.push(`  CI already runs the mechanism between two parents (${item.e2e.map((t) => '`' + t + '`').join(', ')}): ` +
            'on the phone, check only what is drawn, the pushes and the real network.');
      }
    }
  }
  if (plan.unmapped.length) {
    lines.push('', `<details><summary>${plan.unmapped.length} changed app file(s) no rule maps ` +
        'to a device check</summary>', '');
    for (const f of plan.unmapped.slice(0, 30)) lines.push('- `' + f.replace(K, '…/') + '`');
    if (plan.unmapped.length > 30) lines.push(`- … and ${plan.unmapped.length - 30} more`);
    lines.push('', 'Decide whether one applies, and extend `RULES` in ' +
        '`tools/manual-test-plan.js` if it does.', '</details>');
  }
  if (plan.missing.length) {
    lines.push('', `**Mapping out of date:** \`tools/manual-test-plan.js\` names section(s) ` +
        `${plan.missing.join(', ')}, which \`${CHECKLIST}\` no longer has.`);
  }
  return lines.join('\n') + '\n';
}

/**
 * Which checklist sections the two-parent e2e job already exercises, from the optional
 * `checklist` list on each entry of `tools/e2e/coverage.json` — so the plan can tell a tester
 * which half of a section is left for the phone instead of sending them through all of it.
 * @param {object} coverage the parsed coverage map
 * @return {Map<string, string[]>} section → test class names, sorted and de-duplicated
 */
function e2eBySection(coverage) {
  const out = new Map();
  for (const [kind, entries] of Object.entries(coverage || {})) {
    if (kind.startsWith('_')) continue;
    for (const entry of Object.values(entries || {})) {
      for (const section of entry.checklist || []) {
        const tests = out.get(section) || new Set();
        for (const ref of entry.e2e || []) tests.add(ref.split('#')[0]);
        out.set(section, tests);
      }
    }
  }
  return new Map([...out].map(([s, t]) => [s, [...t].sort()]));
}

/**
 * @param {string[]} argv command-line arguments
 * @return {Record<string, string|boolean>} parsed `--key value` / `--flag` pairs
 */
function parseArgs(argv) {
  const out = {};
  for (let i = 0; i < argv.length; i++) {
    const key = argv[i].replace(/^--/, '');
    if (argv[i + 1] !== undefined && !argv[i + 1].startsWith('--')) out[key] = argv[++i];
    else out[key] = true;
  }
  return out;
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  let files;
  if (args.stdin) {
    files = fs.readFileSync(0, 'utf8').split(/\r?\n/).filter(Boolean);
  } else if (args.base) {
    const range = `${args.base}...${args.head || 'HEAD'}`;
    files = execFileSync('git', ['diff', '--name-only', range], {cwd: ROOT, encoding: 'utf8'})
        .split(/\r?\n/).filter(Boolean);
  } else {
    console.error('usage: manual-test-plan.js --base <sha> [--head <ref>] [--out file] | --stdin');
    process.exit(2);
  }
  const checklist = fs.readFileSync(path.join(ROOT, CHECKLIST), 'utf8');
  const repo = process.env.GITHUB_REPOSITORY;
  const sha = args.ref || process.env.GITHUB_SHA;
  const link = repo && sha ? `https://github.com/${repo}/blob/${sha}/${CHECKLIST}` : undefined;
  const coveragePath = path.join(ROOT, 'tools/e2e/coverage.json');
  const e2e = fs.existsSync(coveragePath) ? e2eBySection(JSON.parse(fs.readFileSync(coveragePath, 'utf8'))) : new Map();
  const markdown = toMarkdown(planFor(files, checklist, e2e), {link});
  if (args.out) fs.writeFileSync(args.out, markdown);
  else process.stdout.write(markdown);
}

if (require.main === module) main();

module.exports = {RULES, NO_DEVICE, K, S, asAppSource, globToRegExp, parseSections, anchorFor, planFor, toMarkdown, e2eBySection};
