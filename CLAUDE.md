# CLAUDE.md

Guidance for Claude Code (and other AI assistants) working in this repository.

## What this project is

CoPlanly — an Android shared-calendar app for separated parents. Kotlin + Jetpack Compose
(Material 3), Clean Architecture with Koin (Hilt until MON-24 phase 2, November 2026), Room as the
offline-first source of truth,
Firebase (Auth/Firestore/FCM) for sync between the two parents, Google Calendar integration.
**No AI in the client:** the Gemini subsystem was deleted in August 2026 (MON-7) — ~3,200 lines
reachable from no navigation graph, with the API key shipping in every APK. AI came back **only**
behind the Cloud Function proxy (SEC-1), never with a key in the client: the `aiAssist` callable
(MON-12, September 2026; "Things that are easy to get wrong" item 36), off until the owner
configures it. See `docs/AUDIT-2026-08.md` §6.

**The plan of record is `docs/ROADMAP.md`** — one document, merged on 2026-08-25 from
`docs/BACKLOG.md` and `docs/CoPlanly/MVP_phases.md`, both now deleted (`.cursor/roadmap.md` is the
historical original plan). MVP 1 **and** MVP 2 are complete: §2 re-baselines all three phases
against the code rather than against memory, which is what this line failed to do for months while
it said "MVP 2 is next". Two things to read before planning anything: **§1**, which says for every
open item whether a cloud session, a CI job, or a machine with an Android SDK and a phone can do
it, and **§10**, the dependency order.

**The latest full audit lives in `docs/AUDIT-2026-08.md`** (`AUDIT-2026-07.md` is the previous
one; `AUDIT-2026-09.md` adds Play closed-test readiness, motion and UI/UX on top of it; `AUDIT-2026-10-design.md` is the design-system audit and its six weeks of fixes, and `AUDIT-2026-10-release.md` re-grades it after them and lists what a Google Play release still needs); `docs/ROADMAP.md` §3 is the live version of its §5. The app still cannot be published: no
hosted privacy policy, no signing config, no Play listing. Two claims that paragraph used to make
are **no longer true** and were corrected here rather than left to mislead — in-app account
deletion ships (server-side teardown plus a local wipe, PR #68), and the `applicationId` is now
`app.coplanly`, decided while it still could be. What is still permanent at first upload is that
id, so REL-1's console half has to be finished before anything is uploaded.

## Design refresh (August 2026) — implemented, keep consistent

Second pass over the six main screens, from a Claude Design audit. It builds on (does not
replace) the July 2026 overhaul below — those invariants still hold except where noted here.

1. **Shared UI primitives** live in `presentation/common/DesignSystem.kt` (in `:shared-ui`'s
   `commonMain` since MON-24 phase 2, with the theme and most of this item's components: see
   "Where a `presentation/theme/…` … path lives"): `SectionGroup`
   (one tonal container per run of rows; call its scope's `Divider()` between rows — this line
   used to say they were inserted for you, and they are not), `SectionRow` (icon,
   title, status/value, **at most one** trailing control), `GroupLabel`, `PillChip`,
   `AnswerButtons` (design audit M1, item 22), `ExpandableDetails` (M10) and
   `EmptyState` (UX-9, September 2026: icon on a tonal disc, title, optional description, optional
   primary action; takes the caller's `modifier` so Scaffold padding applies, and scrolls when its
   height is bounded — every empty list renders through it, so don't add a bespoke column or a
   `Card { Text }` for one, and don't pass an action that does nothing). Home,
   Settings, Expenses and Chat all render through these — do not reintroduce
   `Card { ListItem { … } }` per row, which is what the audit called "double surfaces".
   **Since the November 2026 redesign (part 1) cards are `large` and white on a lavender ground**:
   `SectionGroup` and `InlineBanner` take `MaterialTheme.shapes.large`, a `SectionGroup` carries a
   1 dp `outlineVariant` border, `surfaceContainer` is white in the light theme, and the ground is
   `theme/AppGround.kt` — a vertical gradient from `background` to `LightGroundEnd` (dark partner
   `DarkGroundEnd`) drawn once by `NavGraph`'s root Scaffold. Every screen's Scaffold takes
   `containerColor = ScreenContainerColor` (transparent) so the ground shows through; a new
   screen does the same. The light custody wash is 0.14 (proposal 0.08) on that ground.
   **Five more sit beside them in `presentation/common/`** (October 2026 audit, D-15/D-16), each
   the one anatomy for something screens used to draw their own way:
   - `StickyActionBar` is a form's pinned primary action. It has a minimum height, not a fixed
     one, so its label grows at 200 % rather than clipping.
   - `InlineBanner` with `BannerTone` (INFO for a fact, ATTENTION for an ask) is what a screen
     tells or asks its reader. Its actions sit in a `FlowRow`.
   - `ErrorState` is the `EmptyState` anatomy with Retry. It is not red.
   - `InviteCodeText` is how every invitation code is drawn.
   - `ConnectivityBanner` is the offline line in the root Scaffold's top bar.
   - `AppSnackbarHost` is every Scaffold's `snackbarHost` (owner, 24 November 2026): a message in
     CoPlanly's colours (`primaryContainer`, its text in `onPrimaryContainer`, the action in
     `primary`, the `large` corner) that can be swiped away, with a "Dismiss" action for TalkBack.
     Don't put Material's bare `SnackbarHost` on a screen again. The day swap's "Sent" message is
     `SnackbarDuration.Short`.
   - `HeroIcon` (in `DesignSystem.kt`) is the icon a whole screen leads with, on its tonal disc:
     `EmptyState`, `ErrorState` and the telemetry question share it.
   - `DatePickerField` is how a form shows a date it opens a picker for (release audit R-7, week
     7): an outlined field with its label and the calendar glyph. A date of birth was an outlined
     button on four forms; don't bring the button back.
   - `ScrollAwareFab` with `rememberFabScrollVisibility` (`FabScrollVisibility.kt`) is a floating
     button over a list whose trailing column is money: it leaves while the list moves forward
     and returns on the way back and at the end (R-1). While it is shown, the screen pads its
     content by `clearance(...)`, a band the button floats in, so nothing is drawn under it even
     at rest (the UI tour found the first amount there before any scroll). Expenses uses it.
   - `MiniMonth` (`presentation/calendar/components/`, built by `presentation/calendar/
     MiniMonthModel`) is the one small calendar (October 2026, tester feedback phase 2): a month
     with the custody wash, event dots and a ringed day, on the card of an event that waits for an
     answer. Don't draw a second one; phase 3's day swaps reuse it, and so do Home's Details sheet
     and `SchedulePreviewWithChanges` (November 2026).
   - `AnswerByField` (`common/AnswerByField.kt`, with `rememberAnswerByOffer` and
     `AnswerByPickSaver`) is the "Answer by" block of every form that asks the co-parent something
     (phase 3a, item 42): the day swap sheet, the change request, the event form while the event
     would wait, and each custody proposal. Its chips are `FilterChip`s in a `FlowRow`, the offer
     comes from `AnswerBy.offer` and is recomputed each minute; don't give a form its own chips.
   - `LocalCardClock` (`changerequests/CardClock.kt`) hands each inbox card its request's clock —
     the deadline line, the proposer's status rows, "No answer", the last-chance banner and
     button. A CompositionLocal, not a parameter, for `LocalChatEventCard`'s reason: the detekt
     baseline keys entries on the cards' signatures.
   - `SettleUpPanel` (`presentation/payments/`, November 2026) is a month's settle-up, under its
     balance on Home's Money card and in the Expenses summary header, both read through
     `rememberSettleUpSource`: five states from the pure `settleUpPanelState` (ask to settle, pay,
     waiting for the co-parent, confirm, settled), a status chip, a sentence and at most this
     parent's one step. Don't draw the payment code or "I paid" anywhere else (item 45).
   - `RequestDetailsSheet` (`home/`, an `AdaptiveSheet`; its body `RequestDetailsBody`) is a request
     waiting on this parent drawn on a mini month of the reader's own calendar, with Decline and
     Accept again; `SchedulePreviewWithChanges` (`changerequests/`, its month from the pure
     `scheduleChangeMonth`) is how a custody proposal is drawn there and in Home's proposal pop-up: a
     Proposed | Now switch (`AdaptiveSegmented`) and each changed day ringed in the colour of whom it
     goes to. No count of days or nights per parent.
   - `HeadingLines` (`common/HeadingLines.kt`) is "Together, for" over the children's and then the
     pets' names (the avatars' list, `FamilyMember`; owner, 24 November 2026: the family's dog
     belongs there too) and a heart, both lines in one regular weight (`bodyLarge`, `onSurface`),
     nothing with neither.
     The two lines are cut from the one translated `calendar_together_for` at its placeholder
     (`togetherForLines`); "Your family calendar" left on 24 November 2026 (owner, on the phone).
     Home draws it under the wordmark; don't give a screen its own copy.
   - `AppHeaderRow` with `FamilyAvatarsAndGear` (`common/FamilyAvatars.kt`) is the first row of Home
     and of the Calendar: one height (`APP_HEADER_HEIGHT`, 56 dp) and one padding, then the
     children's and pets' avatars (36 dp in a 2 dp ring, which fills its 40 dp slot, the slots
     overlapping by 12 dp, at most three slots; a pet shows its first photo, `PetAvatar`) and the
     gear as a 40 dp disc in the icon button's touch target (`SettingsDisc`). The avatars were 30 dp
     until 24 November 2026 (owner: larger, as long as nothing moves): growing inside the slot is
     what keeps the row's width, so don't widen a slot to grow them further. **The avatars and the
     gear stand still between the two tabs** (owner, 24 November 2026): don't give either screen its
     own avatars, size, padding or gear. On the
     Calendar, from two members, each avatar toggles the member filter; otherwise they only show,
     with "+n" in the third slot. **While the co-parent shares their calendar with this parent, their
     avatar comes first** (`CoParentSlot` in `FamilyAvatars.kt`, fed by `CoParentHeaderViewModel`;
     item 53): it takes one of the three slots, wears a small clock badge so it is not read as a child,
     toggles the busy layer on the Calendar and is a picture on Home, and a long press (a TalkBack and
     VoiceOver action too) removes it from both headers after one confirmation; Settings brings it back.

   **Icon sizes come from `theme/IconSizes.kt`** (October 2026 audit, D-25): `Inline` 16 dp (a
   mark in a line of text), `Small` 18 (buttons, chips, banners, status lines — Material's own),
   `Standard` 24 (list rows, icon buttons, FABs), `Large` 32, `Hero` 36. A literal dp on an icon
   is the finding the audit counted seven sizes of; the dense calendar and chat marks (a cell's
   swap arrows, a block's lock, a bubble's ticks) keep named sizes of their own. Icons do not
   scale with the font; `Dimensions.hourGutterWidth`, which holds a number, does.

   **Corners, spacing, emphasis and buttons come from the theme too** (week 5, D-19/D-20):
   - A corner is `MaterialTheme.shapes` (8/12/16/24/32), `CoPlanlyCorners` (`Mark` 2, `Tag` 4,
     `Cell` 10 — a month tile, November 2026 — and `Pill`) or `chatBubbleShape`, all in `theme/Shape.kt`. detekt's `ForbiddenImport` refuses
     `RoundedCornerShape` outside `presentation/theme/` — pick a step, or add one there with its
     reason.
   - A padding, a `spacedBy` gap or a spacer on the 4 dp grid names a `theme/Spacing.kt` step
     (`XXS` 2 … `XXL` 32). An off-grid value (the calendar banners' 9 dp) is a literal with a
     reason, not a step.
   - Emphasis is a role, not a weight: `MaterialTheme.typography.titleMediumEmphasized` and its
     siblings in `theme/Type.kt`, one weight step up. Don't write `style = X, fontWeight = …`.
   - `AddItemButton` (filled tonal) is how a form adds a row to a list it holds. A dialog answers
     with text buttons, a destructive one in the error colour (`ConfirmationDialog`).

   `GroupLabel` and the screens' section headers carry `heading()` semantics for TalkBack. Don't
   draw a second anatomy for any of these. The calendar's compact banners over the grid
   (`CalendarBanners.kt`, one row of icon, text and action, which wraps rather than cuts; since
   calendar K1 only the custody-changed line is drawn there) are the deliberate exception.
   **On the iPhone the controls are the system's, and nothing else changes** (MON-24 phase 3, part
   C; owner rulings of 15 November 2026 and the eight control boards on the canvas). The iPhone
   keeps this refresh's look — the lavender ground, the white cards with their hairline, the indigo
   tint, the wordmark header on Home and, since calendar K1, the Calendar's header led by the month
   title (design item 5). `presentation/common/NativeControls.kt` declares
   one `@Composable` member per control and `LocalNativeControls` (null unless a shell provides one;
   only the iPhone's `ScreenController` does, with `IosNativeControls`). Every adaptive control asks
   `nativeControls()` and, on null, makes **exactly the Material call the site made before**, with
   the same parameters, modifiers, colours and semantics — that branch is Android, and the
   screenshot baselines hold it: `AdaptiveSwitch` (`UISwitch`, the system's green), `AdaptiveSegmented`
   (`UISegmentedControl`; a choice of more than five stays chips), the date and time pickers
   (`LocalDatePickerDialog`, `TimePickerDialog`, `DatePickerField` and the event form's rows: a sheet
   with the inline calendar, wheels, the compact pill), `AdaptiveOptionRow` and `MenuFieldRow` (a
   pop-up button with the system's chevron in the row's trailing slot, beside the Compose title),
   `ConfirmationDialog` and `DiscardGuard` (an alert, or an action sheet for a destructive action),
   `AdaptiveSheet` (a page sheet with the grabber at the medium and large heights) and
   `SectionGroup`/`SectionRow`/`GroupLabel` (inset-grouped: a small grey header, 50 dp rows, a
   hairline 16 dp in, the row's own chevron — so a site's chevron helper draws nothing there). A new
   control adds a member to the interface, its iPhone half in `IosNativeControls` and its recording
   in the tests' `RecordingNativeControls` (`NativeControlsTest`), which is how a Robolectric test
   reaches the iPhone branch. A dialog that carries content (the colour picker, the region, family
   kind and split dialogs, Settle up, a proposal) stays a Compose dialog. Two rules of Compose
   Multiplatform 1.9.3's interop, both learned the hard way. **Never lay a native view over Compose
   content**: a `UIKitView` is drawn *under* the Compose canvas, which clears its pixels in the
   view's bounds, so a transparent native overlay erases what it covers (the first option menus
   erased their rows). **Every in-place native control takes a `background`** (by default
   `surfaceContainer`; a caller on the ground, a sheet or a dialog passes its own), because around a
   control that is not opaque the window, not the card, shows through. A presented controller (an
   alert, a picker sheet, a page sheet) is its own window and needs neither; it is presented through
   `presentWhenSettled` (`ios/controls/PickerSheet.kt`), which waits out a transition and ends as a
   dismissal when UIKit drops it, so `onDismiss` is called once and a second open works.
   **On the iPhone the type, the icons and the theme are the system's too** (MON-24 phase 3, part
   D; owner rulings of 16 November 2026 and the canvas's fourth row). Still the redesign's look;
   Android draws what it drew, and the screenshot baselines hold it. Four things not to undo.
   **Text is SF Pro, the wordmark Onest**: `CoPlanlyTheme`'s scale takes `appFontFamily()` (Onest
   on Android, `FontFamily.Default` on the iPhone, which Compose Multiplatform draws in SF Pro), and
   `BrandHeader` sets its "CoPlanly" through `wordmarkStyle(…, onestFontFamily())`, so it stays
   Onest Bold on both. **Every icon is drawn through `AppIcon`** (`common/AppIcon.kt`, an `expect`
   with material3 `Icon`'s parameters; on Android exactly that `Icon` call): `AppIconGuardTest`
   refuses Material's `Icon` called or imported in `commonMain`. On the iPhone `AppIcon` looks the
   vector's `ImageVector.name` up in `SF_SYMBOLS` (`common/SfSymbolTable.kt`: 119 symbols, 123
   mapped rows of the 135 in the owner-approved
   `docs/superpowers/plans/2026-11-16-iphone-phase-3d-sf-symbols.json`, where `Default` and `Filled`
   share a key; 12 keep Material) and draws that SF Symbol rasterised inside Compose, in the call site's tint, size and semantics, never a
   native view; an icon with no row, or whose symbol the running iOS cannot load, draws its
   Material vector, never another symbol. **A new icon gets a row in the approved table and
   `SF_SYMBOLS`, or a keep-Material reason in the table's KDoc** (12 keep Material today: Gavel, Balance,
   DoneAll and the rest have no faithful symbol); `SfSymbolTableTest` fails on an icon in use with
   neither, and on a table that drifts from the JSON. **The window follows the app's theme choice**
   (`ios/shell/WindowAppearance.kt`): Settings' System, Dark or Light sets the window's
   `overrideUserInterfaceStyle` to unspecified, dark or light — unspecified for System, never the
   resolved style, which would feed the override back as "the system's" — so the bars, alerts,
   menus, pickers, sheets and the status bar match the Compose content, and its `tintColor` is a
   dynamic colour resolving to the active scheme's `primary` (`#4F46E5` light, `#C2C1FF` dark).
   **Increase Contrast is `ContrastLevel.MEDIUM`, never HIGH** (owner: Apple's one switch is milder
   than Material's high step; `ContrastLevel.ios.kt`, `iosContrastLevelChanges`), followed while the
   app runs, the tint included. Dynamic Type needs nothing of ours: Compose Multiplatform 1.9.3
   turns the content size category into `fontScale` itself (1.0 at Large, at most 1.8 at the
   largest accessibility size; kept on purpose, though the largest sizes read smaller than a
   native app's). Don't add a second mapping on top, which would scale the text twice.
2. **Parent colours go through `presentation/theme/ParentColors.kt`**: `fill()` for dots,
   bars and tints; `text()` for anything that is a foreground (it picks the theme-aware
   `*Light`/`*Dark` partner). The raw `MomPink`/`DadBlue` are fill-only — using them as text
   fails AA. The luminance test lives in `ParentColors`, not copy-pasted per screen.
3. **Colours come from `MaterialTheme.colorScheme`, not literal hex.** The prototype was
   authored in dark and its palette *is* `DarkColorScheme`, so every value has a role
   (`#1F1F25` = `surfaceContainer`, `#C2C1FF` = `primary`, …). Using roles is what keeps
   light theme working on the redesigned screens. Every screen's `TopAppBar` takes
   `screenTopAppBarColors()` (`theme/AppGround.kt`): transparent over the ground at rest,
   `surfaceContainer` once content scrolls under it — never an opaque `surface` band. **A scrolling
   column takes its Scaffold's padding before `verticalScroll`, never inside it** (owner's phone, 24
   November 2026): inside, the first rows scrolled up under the transparent bar's title on Settings
   and the Family tab, since the bar has no scroll behaviour to turn opaque.
4. **Settings is five labelled groups** — Sync, App, Chat, Privacy and data, Account, in that
   order (design audit, 27 October 2026, M6: App had grown to eleven rows; the pause before sending
   is Chat's, telemetry, health, AI and the data sources are Privacy and data's, and My details sits
   in Account, not on the Family tab). The Family group
   left for the Family tab (new-user review, October 2026; UX item 1): Settings is the app and the
   account, and the family is the product, so it has a tab. The parent's own colour, country and
   region sit in App, the family switcher's row in Sync. Google Calendar's actions expand from its
   row rather than stacking buttons in a card.
   **The Family tab** (`presentation/family/FamilyScreen.kt`, `FamilyViewModel`) is a hub of
   labelled groups — Money (this month's spend and balance, which opens Expenses), Agreements
   (custody and the parenting plan), Children and home, Records (the month review, the export and
   the journal; M5), People (the unassigned-records row first, and the co-parent's details named
   "What {name} has shared"), Only mine — with the stickers at the bottom. It reuses Settings' dialogs (`FamilyKindDialog`, `SplitRatioDialog`) rather than
   drawing its own, and its money figures come from `home/MonthMoney`, the one computation Home's
   Money card reads too.
5. **The Calendar's header is one row, and the month grid gets the screen** (calendar K1, November
   2026, owner review of the K1 board; `components/CalendarHeader.kt`). Left to right: the month on
   screen **always with its year** ("November 2026 ▾", the year lighter in `onSurfaceVariant`;
   `calendarMonthTitle`) where the wordmark used to be — a tap opens "Jump to date"; "?"
   (`LegendButton`), which opens "What the colours mean" (`CalendarLegendSheet`, the
   `CustodyLegend`; its Filters row and the dot it wore left for the grid card's bar on 3 December
   2026); the children's and pets'
   avatars as **the member filter** and the gear (`FamilyAvatarsAndGear`, item 1, the same as Home's:
   the filter state the strip over the grid drove, toggles from two members as the strip was, three
   in sight and the rest scrolling, a 40 dp target each, a chosen one ringed in `primary`). **This reverses "the month
   title omits the current year"** (D-3): the title is the screen's heading now, and an abbreviated
   "’26" would read as a day beside a grid that holds a 26 — never shorten it. The title steps its
   size down before it ellipsises; **the header is one row at every font scale** (owner, 24 November
   2026: from 1.3 the avatars and the gear used to take a line under the title, which read unevenly
   and moved them against Home's). The header is tight on purpose (tester feedback, 12 November 2026):
   every dp it gives up goes to the grid. **The grid card's bar** (`CalendarMonthBar` in
   `CalendarGridCard`) holds the view written out in full, "Month ▾", a button whose menu lists
   Month, Week and Day with the current one checked (owner, 24 November 2026; the "M | W | D" letters
   before it read as initials; `ViewModeControl`, named "View: Month" for TalkBack), **the
   filters' funnel beside it** (`FiltersButton`, tester notes, 3 December 2026: it was a row of the
   "?" sheet, where nobody looked; a dot while a filter narrows the calendar), Today as an
   outlined **text**
   button — never an icon, which testers did not understand — the swap button and, on the iPhone,
   the "+" for a new event. **There are no arrows**: months page by swipe, and so do weeks and days.
   The bar wraps rather than cuts at a large font, the actions going under the view button. **On
   Android the "+" is a floating button at the bottom right again** (tester notes and owner
   decision, 2 December 2026, reversing 12 November: "where 9 and 10 January are now"), over the
   last row's last cells, which the owner accepted; the iPhone keeps it in the bar
   (`barCarriesAdd`, `shellDrawsBars()`, never a platform check). The red delete button a long press
   or a drag brings up takes the floating slot while an event is held, and nothing floats while
   days are chosen for a swap. **What K1 took off the calendar stays
   off it**: the wordmark, the heading lines (Home's `HeadingLines` now),
   the member strip ("Show for"), the legend row, the Today card under the grid, and the request
   banners with the proposer's "waiting" line — what waits on this parent is Home's Requests block
   and the Home tab's badge (item 40 of "Things that are easy to get wrong"). The custody-changed
   banner, the swap selection bar and Day view's swap strip stay over the grid. **On the iPhone the
   same header leads the screen, with no system bar over it** (MON-24 phase 3, part C, reversing
   part B's month-titled bar; `components/CalendarTopBar.kt`): the Calendar and Home roots hand the
   shell a `ScreenBar(hidden = true)` (`StackHost.HIDDEN_BAR_ROUTES`), so the month header, the
   card's bar (the view button the system's pop-up button, `NativeControls.MenuButton`, its
   `UIMenu` the three views) and, while days are chosen, `SwapSelectionHeader` are all
   drawn in content, under the status bar; a screen pushed over them gets its system bar back.
   School vacation is neither a banner (it changed the grid's height between months) nor the old
   teal strip: since MON-13 it is a thin neutral line along each vacation day's bottom edge
   (`DayCellFill.schoolVacation`, theme `outline`, no height). Month cells are **rounded tiles**
   (`CoPlanlyCorners.Cell`, a 3 dp gap) that **carry event pills** (November 2026 redesign,
   `MonthCellPills.kt`, `CellPills.kt`): since K1 up to two (`MAX_CELL_PILLS`) — the `surface`, a
   3 dp mark in the event's colour, the title on up to two lines (`MAX_PILL_LINES`), broken at
   its spaces and **never inside a word** (owner rule; `Hyphens.None`, since hyphenation depends on
   the locale and the platform): a title with a word wider than the pill takes one line and an
   ellipsis (`pillTitleLines`, measured per word) — and "+n" for the rest at the end of the last pill's line, the cell's description still naming
   the events; they replaced the dots. **A pill is drawn only where its first line fits** under the
   22 dp day number (its own 13 sp line): `pillLines` shares the lines a cell has between at most two
   pills, so a short cell draws fewer, and the six rows split the card's height equally with no
   floor, so the last row is never cut short; a cell with room for none draws a 4 dp bar in the
   mark's colour instead — never a title cut in half, which is what the first UI tour of the
   redesign showed. A phone's cell is about 47 dp wide, so a long title still ends in an ellipsis.
   **An event of several days is one bar across the week row** (tester notes and owner decision, 2
   December 2026; `PillSegment.kt`, `BarSegment` in `MonthCellPills.kt`): a segment per cell on one
   line, square and reaching the tile's edge through the cell's padding where the event goes on
   (`segmentOn`), rounded at its own ends. **The title runs along the bar** (tester notes, 3 December
   2026: "let the name be written across the days"): it starts on the first day and again on each
   later Monday, and each segment draws its own slice of the one line (`barTitleSlice`, which
   knows every segment's width from its own cell's, since a week row's cells are equal), so it
   ends in "…" only where the bar's days in that row are too short for it; a later day's slice is
   hidden from TalkBack, the cell's description naming the event. Bars come first in a cell, by first day, so a bar keeps its place
   (`orderedForCell`). The tiles' 3 dp gap stays between segments; an event ending at midnight is
   not on that day (`lastDay`). **An event's title carries no icon** (owner, 9 December 2026, after the
   meeting with Zuzana: "remove the icons altogether"; the type's emoji in front of the title lived
   from 2 to 9 December): a pill, a bar and a block draw the title alone, and a type is a name. Don't
   bring an icon back, and don't read `CUSTOM_EVENT_TYPE_ICONS`, which older installs may still hold.
   A type of the parent's own is added and named in one dialog, `NewEventTypeDialog`
   (`CustomEventTypes`, this phone's preferences), from the event form's "New type" chip and the
   filter sheet alike — the filter sheet behind "?" was the only
   way in, and testers did not find it. **An event that waits for the co-parent's answer is drawn
   hatched on the parents' own grid** (tester notes and owner decision, 2 December 2026, reversing
   "absent from every calendar view"): diagonal stripes in its own colour (`drawWaitingHatch`) on its
   pill, bar or block, on both phones, "Waiting for an answer" in its description, "Waiting for you"
   or "Waiting for {name}" in its preview, and only the parent who asked can drag or resize it
   (`movableBy`, owner, 9 December 2026, once every shared event began to wait; neither could before). Only the grid
   reads it: `EventRepository.getCalendarEventsByDateRange` (`CalendarVisibility.drawnForParents`),
   which `EventViewModel`'s range query takes; Home, the widget, reminders, the month review and a
   friend's or a professional's calendar keep `getEventsByDateRange` (`CalendarVisibility.visible`),
   so a waiting event is nowhere else treated as agreed. A declined event stays off the grid.
   Tapping a day selects it **and opens Day view** (an owner decision from the Aug 2026 walkthrough
   — a select-only tap left no route to creating an event on a chosen day; an empty hour slot in
   Day view is that route), and the grid fills its screen. **Back from a Day view opened that way
   returns to Month** (D-11); a Day view chosen in the title's picker keeps the default Back. Day
   view's header carries **"Swap this day"** beside the date (D-10), the visible twin of the month
   cell's long-press. The member filter is **in sight over the grid on purpose, not in Filters**
   (owner rule); since K1 it is the header's avatars, and `FamilyMemberFilterStrip` is Expenses'
   alone. **Every tap on the Calendar tab (the start screen) opens Month on today**
   (`navigation/CalendarTabTaps`, tester feedback, October 2026), from another tab and from the tab
   itself; a restored Day view on another month read as a broken calendar. In Day and Week view
   **a drag deletes only when it ends over the red delete button** (its bounds, via a file-private
   local in `DayWeekView`), never over a screen region. **The Calendar has no today agenda since
   K1**: Home and the widget say what today holds (`HomeWeek.todayOf`), and `TodayCard`
   and `DayAgendaCard` survive only in the screenshot tests and previews. Month paging is snapped by
   `MonthView`'s own nestedScroll settle — one 500 ms tween, identical in both directions — with
   `calendarScrollPaged = false`; don't hand snapping back to the library, whose spring read
   differently per direction. **A Day view opened from Home's week tiles** (`CalendarDayRequests`)
   **returns to Month on Back** too, as from a month cell (D-11): the Calendar is the back stack's
   root, so the default Back would leave the app.
   **The co-parent's busy time** (item 53; `calendar/CoParentBusy.kt`, `CoParentBusyUi.kt`) is a
   narrow neutral column at each day's trailing edge in Day (40 dp, "Busy" or the title) and Week
   (12 dp) view — `surfaceContainerHighest` within a dashed `outline` edge, never a parent's hue, never
   dragged — and a short dashed `outline` mark along a month tile's **top** edge (the bottom is the
   school-vacation line); while it is drawn, one line under the grid card's bar says whose calendar it
   is and how long ago their phone wrote it (`CoParentCalendarLine` in `components/CalendarMonthBar.kt`).
   **The line says one sentence at a time** (`coParentLineSentence`, December 2026 hardening, M2/M3):
   while their layer cannot be read, "Lana's calendar can't be loaded right now" (the grid draws no
   busy time and reserves no column, the avatar stays); else, while the view shows days past the
   layer's `windowTo` (`lastDayShown`: the month grid's last cell, the week's Sunday, the day),
   "Lana's calendar is not shared after 3 Feb", the event form's own wording, with no busy time
   drawn past it; else the age. No fill or hatch marks the days past the window (design item 10).
   **Home is variant G1** (Home Requests, November 2026, board HomeG1; spec
   `docs/superpowers/specs/2026-11-22-home-requests-calendar-concepts-design.md`;
   `home/HomeSection.kt` decides the order): the brand row (`BrandHeader`: wordmark, the
   children's and pets' avatars and the gear, the Calendar header's twin, item 1), "Together, for"
   over the names (`HeadingLines`), with **no family switcher** (it is the Family tab's alone), the **Requests** block (`home/RequestsBlock.kt`, from
   `RequestsBlockState`), the **Money** card (`MoneyCard`), **This week** (`WeekTiles`: seven tiles
   from today in each day's custody wash, `HomeWeek.daysOf`, today ringed, a dot on a day with
   events; a tap opens Day view on it through `navigation/CalendarDayRequests`) and the **next
   handover** (`HandoverCard`). From two panes the first holds the heading and Requests, the second
   Money, the week and the handover. Seven things not to undo.
   - **The heading counts what waits on this parent and what is new.** "Requests" carries "N for
     you" in a filled `primary` chip — the Home tab's badge's count, `inbox.waitingOnMe.count` — and
     "See all" carries "N new" in `secondaryContainer`: the co-parent's updates (`HomeFeed`) newer
     than a **per-family** seen mark (`RequestsSeenViewModel`, `home_requests_seen_<familyId>` in
     `SecurePreferences`, `unseenCount`), set when See all is tapped. A mark per family, so one
     family's look never hides another's news. See all opens the inbox, on History while nothing
     waits.
   - **An action card per request waiting on this parent** (`RequestActionCard`), taken from the
     inbox's own flat list (`HomeRequestItems` over `InboxItems`) and its clocks, so Home and the
     inbox cannot disagree: `RequestStatusChip` "Waiting for you" with the deadline, an icon disc by
     kind, the inbox's words, the proposer's note as a quote, then Details beside Decline and Accept
     — the inbox's own answers (`InboxAnswers`, refused when the family on screen changed), under
     the clock's rules (`declineOnly`, `hidesAnswers`; item 42). Child support, a professional's
     access and the plan draw the inbox's compact rows, which open their own screens.
   - **"Waiting for {co-parent}" rows** (`WaitingForThemRow`, `waitingRowAction`): Withdraw on this
     parent's own request, Decline on the co-parent's custody or split proposal past its deadline,
     nothing otherwise. With nothing waiting on either parent the block is one quiet line.
   - **There is no "Recent" section and no Updates card**: informational updates (added, accepted,
     declined) live in the inbox, and "N new" keeps them from going unseen. `UpdatesCard`,
     `OpenRequestsCard`, `UpdateMark`, `StatTiles` and Home's event preview are gone.
   - **Status is a word, and its colour is a theme role**: waiting for you `primary` filled, waiting
     for the co-parent outlined, settled `tertiaryContainer` — never a parent's hue, which is a
     person. The type is told by its icon, never a colour per type.
   - **Details** (`RequestDetailsSheet`) shows the request on a mini month of the reader's own
     calendar — a swap's days in the colour of whom they go to, a custody proposal through
     `SchedulePreviewWithChanges`, a new time or a waiting event on the month of its day — and offers
     Decline and Accept again; an answer closes it.
   - **The pop-ups stay, one per visit** (`HomeAskQueue`, item 21), and the custody proposal's is
     graphical like the day swap's: `SchedulePreviewWithChanges`, the plan citation and the deadline.
     No count of days or nights per parent, here or in Details: no score between the parents.
   **The Money card** is "Spent in {month}" and the balance sentence, which open Expenses, and under
   them one `SettleUpPanel` per currency with something to settle (item 45). It replaced the stat
   tiles; the chat tile went with them, since the Chat tab has its own badge.
6. **There is no weekly-summary screen any more** (commit `340af30` removed the screen, its
   ViewModel, the route and the strings; this line used to say it had "exactly one entry point").
   Home's week tiles (`WeekTiles`) are the surviving surface — don't add a summary route back, and don't
   resurrect the unlabelled `view_list` action in the calendar header either.
7. **The Chat tab renders the thread in place** when there is exactly one conversation
   (`ConversationsScreen` composes `ChatScreen` with `onBack = null`). Do not "fix" this by
   navigating instead: that drops the tab route, hides the bottom bar, and makes Back bounce
   off a list that immediately forwards again.
8. **No affordance may promise a feature that doesn't exist.** The composer's `+` was
   captioned "attach" and opened message templates. Since the design audit of 27 October 2026 (M12)
   the `+` beside `MessageInput` is `ChatComposerMenu`, whose three entries are named: attach a file
   (MON-23, item 31: a real picker and a real upload), request a change and the templates. The
   thread's Settings left the composer for the top bar's overflow (`ChatOverflowMenu`). Same rule shaped the thread
   header (`ChatThreadHeader`): it shows the co-parent's initial, their name and whether
   **your own** messages left the device (derived from `Message.status`), not the mock's
   "Synced just now" — the app tracks no chat sync timestamp, so printing one would be the
   same defect. Destructive actions follow the sign-out anatomy: a red `SectionRow` that
   confirms, not a filled error button (Settings sign-out, Pairing unpair).
   **The thread draws the parents' own words, their files and stickers, and nothing else**
   (November 2026, owner decision; `domain/chat/ThreadMessages.kt`'s `isShownInThread`, which
   `buildThread` applies before grouping and day separators, so a day of cards alone gets no
   separator and a window of cards alone draws the empty state). Four things not to undo.
   - **Not drawn is not unwritten.** Every activity card is still posted to `messages`, for the
     communication record the export prints (a custody proposal's plan citation, item 32) and for
     older builds, which still draw them; what a card announces is on Home now. A card of a kind this
     build cannot read, or a message typed `ACTIVITY` with no payload, is a card too, and hidden.
   - **Counts follow what is drawn.** `ChatReadState.unreadCount` and
     `MessageDao.observeUnreadCount` (its SQL twin, reading `activityJson`'s stored kind, no schema
     change) count only shown messages; a hidden card does not bump the conversation's
     `lastMessageAt`, which the conversations list and another family's chat dot read; and the thread
     header's "not sent" reads drawn messages only. Change `isShownInThread` and the query together.
   - **A card's push opens Home** (`PushDestination.forChatCard`, through `PushNotifier` on
     Android and `LaunchLinks.forPush` on the iPhone), never a thread that no longer shows it; a
     plain message's push opens its thread as before (a sticker pushes as `sticker_received`, its
     card is silent).
   - **Settle up is not in the thread** (item 45): its cards are written for the record, and the
     payment code and the two buttons are Home's and Expenses' `SettleUpPanel`.

   **The thread is newest-first, and a message can be answered** (owner, 25 November 2026; spec
   `docs/superpowers/specs/2026-11-25-chat-newest-and-replies-design.md`). Seven things not to undo.
   - **The list is reversed** (`MessagesList`: `LazyColumn(reverseLayout = true)`, item 0 the newest,
     "Load earlier" the last item). Opening, a keyboard, a reply bar and a composer that grows all
     keep the newest above the composer with no scroll code; `ChatScrollPolicy` and
     `FollowNewestWhileKeyboardOpens` are gone, and a scroll fix put back beside the reversal fights
     it. A new one from the co-parent while
     the reader is up the list moves nothing: **`NewestButton`** ("↓", `domain/chat/NewestButton`)
     shows past `NEAR_NEWEST` items (a few messages) from the newest, with a badge counting the
     **co-parent's** messages since the reader left the bottom (their own, from another phone, never
     count). The reader's own new message brings the newest into view. A
     message revealed by a search or a quote tap lands clear of the button.
   - **A reply is `Message.replyToMessageId`, which was always in the model, Room and the document**
     (`ChatMappers`): no schema, wire or rule change, and an older build draws a reply as a plain
     message (device check §3.47). Only a text send carries one (a file or a sticker never does), and
     it may name only a message this thread drew; the reader's `quotes` come from `ReplyQuote`
     (`domain/chat/`), which answers **Unavailable** for an original in another conversation, an
     unknown id, a hidden card or an empty message, and shows the author as "You" for the reader's
     own (`Shown.authorId`). The excerpt is the first line, at most `ReplyExcerpt.EXCERPT_MAX` (80)
     characters; a file quotes its name, a sticker its phrase.
   - **The chosen reply is stored beside the draft** (`SecurePreferences.putChatReplyDraft`, key
     `chat_reply_draft_<conversationId>`), survives leaving the chat, is cleared by a text send or the
     reply bar's ✕, and returns with Undo of a held send (`SendHold`); `ChatViewModelReplyTest` holds
     each of those.
   - **Starting one**: swipe a bubble to the right (56 dp threshold, a light haptic there, 72 dp cap,
     horizontal only, never moving the list), or long press it. **The long press is the bubble's
     one menu** (`BubbleActions.kt`: Reply, Copy text for a text message through
     `SensitiveClipboard`, and Report message where `MessageReport.isReportable` and the build has a
     support address, F-10 — `ChatReport.kt` now holds only the report host and the thread's ⋮
     menu). Android draws Material's `DropdownMenu`, the iPhone the system's action sheet
     (`NativeControls.ActionSheet`); while it is open the pressed bubble is washed and the others
     dimmed. TalkBack and VoiceOver get the same entries as custom actions. Don't add a second
     long-press action elsewhere on a bubble: two menus is the bug this one replaced. The reply arrow
     is `AutoMirrored.Filled.Reply`, `arrowshape.turn.up.left` on the iPhone (design item 1).
   - **The quote in a bubble** ("You" or the author's name over the excerpt, a bar in the
     bubble's own tone) **jumps to the original on a tap** through `ChatSearchViewModel.jumpTo`, the
     one-step window sizing a search result uses, so an old original opens in one step, not by
     paging; an unavailable quote says "Message unavailable" and does nothing. The **reply bar**
     over the composer (`ReplyBar`: "Reply to {name}" or "Reply to your message", the excerpt, ✕) is
     the composer's, drawn above the keyboard.
   - **The export names what a reply answers** (item 26), the thread and the record reading the same
     `ReplyExcerpt`.
   - **On the iPhone, a rightward swipe on a bubble must not also be the system's back swipe**
     (a thread pushed over the conversation list): device check §3.47 is where that is judged.
9. **New user-facing strings go into all five locales** (`values`, `values-cs`, `values-de`,
   `values-ru`, `values-uk`) in the same commit — see "Localization" below.
10. **The weekend is a base layer, never a competing fill.** `presentation/calendar/DayCellFills.kt`
    decides a cell's `base` (neutral grey on Saturday/Sunday, in every grid row *including* the
    days borrowed from the neighbouring months) and its `overlay` (custody, public holiday,
    today) separately; `MonthView` and `DayWeekView` draw both as two chained
    `Modifier.background` calls. A single `when` picking one background is what made the weekend
    unreachable: `CustodyModel.getCustodyFor` never returns null, so on any account with an
    active custody model every in-month cell matched a custody branch and only the neighbouring
    months' days kept a tint. `WeekendBackgroundLight`/`Dark` are neutral greys applied at full
    strength — the old per-call-site 0.3/0.5 alphas are gone, so month and week read as one
    system. Don't "fix" a weekend that looks too subtle by putting it back ahead of custody:
    weekends are the days a separated parent checks first.
    **A handover day is one colour, like every other day** (owner decision, 24 November 2026): the
    parent the child is with that day, as `getCustodyFor` answers. The cell used to be split on a
    diagonal with yesterday's parent in the top-left (and the legend had an entry for it); the
    parents know their handovers, the schema holds no hour for one, and Home's handover card still
    names the next. Don't bring the diagonal back.
    **The custody band runs to the edge of the grid, borrowed days included** (Aug 2026, second
    pass). Those cells used to take the base and no overlay at all, so a band stopped mid-row and
    the reader had no rule to infer the rest of the pattern from — the same complaint the weekend
    fix answered, one layer up. They carry the band now, at
    `ADJACENT_MONTH_TINT_SCALE` of the custody alpha, because the grid must still say which month
    it is showing. What a borrowed cell still refuses is everything you would *act on*: the
    holiday tint, the proposal preview, the swap arrows, the long press. That is the line — a
    pattern crosses the month boundary, a thing you would answer does not. The school-vacation
    line (MON-13) is a pattern too and crosses into borrowed days at the same scale; it is a line,
    never a fill or a hue. **Since the November 2026 redesign a cell is a tile** with a 3 dp gap;
    the band still runs edge to edge as a row of tiles. An event pill on a borrowed day is dimmed like the dot it replaced.

11. **Motion has one vocabulary** (September 2026 audit, `docs/AUDIT-2026-09.md` §4).
    `presentation/theme/Motion.kt` holds the only durations — `SHORT_MS` 150 (fades, crossfades),
    `MEDIUM_MS` 300 (navigation, forms), `LONG_MS` 500 (a month changing) — and
    `MONTH_PAGING_MS` is an alias of `LONG_MS`. Detail screens push (`slideInFromRight` …, also
    the `NavHost` default so a route that names nothing does not get Navigation's own 700 ms
    fade) — **forms included**: seven form routes zoomed in from 0.8 until the October 2026 audit
    (D-25), and now name no transition at all. **The tabs fade-through between each other**
    (`tabEnter`/`tabExit` in `NavGraph.kt`), because peers have no direction. Nothing springs
    (the one bouncy spring went in D-25), and decoration that loops — the sign-in logo's pulse,
    the skeleton shimmer — stands still under `rememberReducedMotion()`. **There is one splash,
    the system's** (`installSplashScreen` in `MainActivity`), held by `setKeepOnScreenCondition`
    until `startDestinationFor` no longer answers Loading, for at most `SPLASH_HOLD_MAX_MS`; the
    branded Compose splash that followed it is gone, so don't add a second one. **The splash, the
    app icon and the sign-in logo are one mark on both platforms** (owner decision, 23 November
    2026; `docs/superpowers/specs/2026-11-23-family-brand-mark-design.md`): a calendar whose grid of
    days is two adults holding a child by the hands, on the brand colour, with "CoPlanly" (Onest Bold,
    white; "coplanly." with a lavender full stop until 24 November 2026) at the bottom of both splash
    screens (Android's branding image, `values-v31/themes.xml`; the iPhone's
    `LaunchScreen.storyboard`). Every copy is written by `tools/brand/generate-brand-assets.py`
    from one drawing; change it there and rerun, never edit a generated file. The sign-in logo is
    `Res.drawable.brand_mark` through `Image`, never an icon `AppIcon` may swap for an SF Symbol,
    which is how the iPhone once showed a different logo there. `MotionScheme`
    is not set because material3 1.4 does not make it public — it is alpha with the rest of M3
    Expressive. Don't add a literal duration — pick a token, or add one here with its reason.
12. **The chosen parent colour reaches every screen through one CompositionLocal** (UX-15,
    September 2026). `MainActivity` provides `LocalParentPalette` (`theme/ParentColors.kt`) from
    `ParentPaletteViewModel`, which maps `ParentsSource`'s `Parents.palette`; `ParentColors.fill`,
    `text`, `container` and `chipFill` are `@Composable` and read it as their default argument.
    So a render site needs no plumbing, and **a raw `CoPlanlyColors.MomPink`/`DadBlue` in a
    screen is a bug** — it draws pink for a parent who chose purple. Resolve the colour in
    composable scope before a draw lambda if you need it there. A label *on* a solid parent
    colour uses `chipFill` (the deep tone) with `ParentColors.onFill(...)` for the text, never
    white on the full hue (4.35:1 on pink). The picker (Settings → App, onboarding profile
    step) was hidden behind `PARENT_COLOUR_PICKER_ENABLED` until this landed; the flag is gone.
    `ParentColors.fill` is theme-aware: in the dark theme it draws the colour's `darkFill`, a
    brighter partner of the light-theme hue. `ParentColors.choiceFill` is the same for a picker's
    swatch. **Bright, and any colour at all, since October 2026** (owner decision: "the colours
    look dull; make them bright, and let me pick my own"). A colour is a `ParentColor` — one of
    eighteen presets (`ParentColorChoice`: the four originals, Material accents — Pink 500/A200,
    Blue A400/A200, Purple A700/A200, Deep Orange 700/A200 — and, since 24 October 2026, fourteen
    named grid colours, owner decision "more ready colours, as a grid like Google Calendar's") or a
    hue picked on the wheel (`ParentColor.custom`). **A grid colour is stored as `sw1|<name>`**
    (`ParentColorCode.SWATCH_PREFIX`), for the reason a custom one is not a hex; its tones keep the
    reference colour's hue and saturation and are placed by the same luminance targets, so a pastel
    draws darker in the light theme. **The originals are declared first, and the grid's order is
    `ParentColorChoice.GRID`, not the enum's**: the collision fallback walks `entries`, and a family
    where both chose pink must keep seeing blue for the second parent. No grey, white or black: grey
    is the weekend, white vanishes in the light theme and black in the dark.
    Four things not to undo. **A custom colour is stored as `hue1|<degrees>`** in the same
    `users/{uid}.colorCode` (`ParentColorCode`), never as a bare hex: every profile an older build
    saved holds `#FF4081` for "not chosen", and a hex reader would turn those parents pink. An older
    build reads `hue1|…` as "not chosen" and draws its slot default — honest for a colour it cannot
    draw. The presets' stored codes are identifiers and kept their old hex when the tones
    brightened. **A custom colour's tones are placed by WCAG luminance** (`ParentToneMath`), so
    `ParentColorsTest` holds all 360 hues to what the presets clear — 3:1 fills, AA text, AA chips,
    and AA on the custody wash for the day number, a holiday's red number, an event block's title
    and the colour's own text. Change a target there, not a test. Not held yet: a pending
    proposal's preview over the wash, where a holiday's red number can fall to about 3.9:1 and, in
    the dark theme, an event block's title to about 4.3:1. **The calendar friend's teal
    is out of reach**: `CustomHueRange.RESERVED` (158°–188°) is not on the picker's strip, and a
    stored hue inside it is drawn at the band's edge. **Two colours under 30° apart are one
    colour** (`ParentColor.closeTo`), **and a pick beats a default**: a parent who never chose is
    drawn in the first preset clear of one who did, and when both chose, slot 2 yields to slot 1,
    as for two identical presets — two codes in, so both phones draw the same. The picker is
    `presentation/settings/ParentColorDialog.kt` (the grid, five to a row, then "Custom"); onboarding
    keeps the four originals (`ParentColorChoice.ORIGINAL`).
    **The co-parent's colour arrives live.** `PairingRepositoryImpl.observePairingState` listens to
    the co-parent's own `users/{uid}` (`data/repository/PartnerProfileFlow.kt`) for as long as the
    link names them; it used to read it once, so their rename or new colour waited for the app to
    be reopened. A failed listener keeps the profile already read and reports the bare partner only
    when nothing was read. The document is the co-parent's to write and the rules type only its
    name, so every field is read as `get(...) as? String`, never `getString`, which throws inside
    the listener on a number and took the other phone down on every launch.
    **Names and colours follow the family on screen** (October 2026, tester report #11).
    `presentation/common/CoParentOnScreen.kt` resolves the co-parent by
    `ChatPartnerSource.resolve`'s rule — the server says *whether* there is one, the switcher's
    projection *which* — and keeps their profile live: from the pairing state while that family is
    the one the server's link names, through `PairingRepository.observeCoParentProfile` otherwise,
    keyed on the uid, and with no profile for a moment after a switch rather than the previous
    family's. `ParentsSource`, `FamilyKindSource` and Home read it, the export through
    `ParentsSource`, and the parenting plan's family applies the same rule with the file's helpers
    (`observeSignedInUser`, `projectedCoParentUid`). **Never take a screen's co-parent from
    `PairingState.Paired.partner`**: that is the server's `partnerId`, which
    `acceptPairingInvitation` keeps on the *first* co-parent, and it is how the new-event form in a
    parent's second family named the first family's co-parent, in their colour.
13. **The family switcher is one state and one dialog, and it appears at two** (M-8, September
    2026). `presentation/common/FamilySwitcher.kt` holds `FamilySwitcherChip` (the Family tab's top
    bar alone since 24 November 2026, owner decision: it left Home and Expenses, which opens from
    that tab on the family it shows; a `Groups` icon) and `FamilySwitcherDialog`, which the
    Settings row opens too; both
    read `FamilySwitcherViewModel`, observed off the signed-in Room row. Don't give Settings its
    own copy of the family list again — two sources for "which family is on screen" is how they
    come to disagree. With one co-parent the chip renders nothing. It is deliberately not on the
    Calendar header (item 5). It is not on Chat either — the original reason (chat
    followed the first co-parent, whatever the switcher said) is fixed, and what remains is a
    layout call: the tab renders the thread in place (item 7) and its header already names the
    co-parent. **The chip and each dialog row carry a dot — never a count — when a family *not* on
    screen has something waiting**: chat newer than my read mark (the conversation *document*),
    a pending change request from that co-parent (a query keyed on `requestedTo`, the
    field the rule reads), a schedule proposal or day swap awaiting me (`custody_models/{id}`
    by **id** — `allow get` only, never a query), or a proposed expense split awaiting me
    (`family_settings/{id}`, by id too; `FamilySignal.SPLIT`, October 2026), and since board SW-7
    a child support proposal (`support_agreements/{id}`, by id), a professional's access awaiting
    my consent (`professional_grants`, one query keyed by that family: `familyParents
    array-contains` me and `familyId ==`, with its composite index) or plan answers awaiting me
    (`parenting_plans/{id}`, by id) — `SUPPORT`, `PROFESSIONAL`, `PLAN`, through
    `AgreementSignalSources`, and since December 2026 a request to see my calendar
    (`calendar_shares/{id}`, by id; `CALENDAR_SHARE`, item 53). Since phase 3a it also
    reads each other family's
    request clocks (item 42), so a request past its deadline — no answer, or waiting on the
    proposer's last chance — lights nothing; until they answer, or when they cannot be read, the
    dot is what it was before clocks. Only the selected family is mirrored, so no
    figure for another family could be backed. `data/family/OtherFamiliesSignals` holds those
    listeners per other family and reports which `FamilySignal` kinds are waiting; the chip's
    content description and the dialog row's line name them. Shared process-wide (`shareIn`,
    `WhileSubscribed`), **none at one family**, re-derived and cancelled on a switch, pairing
    change or sign-out, and bounded like `reconnecting()` per listener. Don't turn the dot into a
    number, don't attach a listener per composable, and don't let it create anything — it only
    reads (ROADMAP M-8).

14. **Insets are applied once, at the NavHost** (October 2026 audit, `docs/AUDIT-2026-10-design.md`
    D-2 and D-9). The outer `Scaffold` in `NavGraph` owns the system bars and the keyboard: the
    `NavHost` takes `padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()`, and
    `MainActivity` is `adjustResize`. Every screen's own `Scaffold` and `TopAppBar` then see those
    insets as already consumed. Two things not to undo. **Don't add `statusBarsPadding()`,
    `systemBarsPadding()` or a second `imePadding()` inside a screen**: while the `NavHost` passed
    its padding on without consuming it, every screen started 24 dp too low (a 64 dp top bar took
    88 dp) and each tab's FAB sat a navigation bar too high, and a second keyboard inset leaves a
    keyboard-high gap above the keys. And **don't go back to panning**: without `adjustResize` the
    window slid up under the keyboard, taking a chat thread's header off the screen and leaving a
    form's sticky Save behind the keys. The chat thread keeps its newest message in view while the
    keyboard opens because its list is reversed (design item 8: item 0, the newest, sits against the
    composer, so the keyboard and the reply bar move it with no code of the thread's own), and a
    parent reading older messages is not scrolled away from them; don't give the thread a scroll
    effect for the keyboard, nor a second `imePadding()` for it.
15. **Money is never cut off** (October 2026 audit, D-1). No `maxLines`, ellipsis or
    `softWrap = false` on an amount, a total or the sentence saying who owes whom; a figure that
    does not fit wraps. Pairs that sit side by side at the default size stack **from font scale
    1.3**: the month's label and its total on Home's Money card, the Expenses total and its label, the paid-by amounts under the
    split bar, the balance sentence and Settle up, and the event preview's Delete and Edit. Each
    reads `LocalDensity.current.fontScale` against a `STACK_*_FONT_SCALE` beside it. Text with a
    chip beside it follows the same scale through `common/LargeFontLayout.kt` (`stacksAtLargeFont`;
    a `SectionRow` opts in with `stackTrailingAtLargeFont`): the chip goes under the text rather than
    squeezing it into a column a word wide — the Requests History row broke "Betreuungsplan" inside
    the word at 150 % until it did, and `RequestHistoryGroupTest` measures both sizes. At 150 % the
    German label beside a total was squeezed to a word per line and the amount broke mid-number, at
    a size the screenshot matrix never rendered. That is why the matrix now renders the text-heavy
    components at 2.0× in German (see the `screenshots` job). Wrapping is not enough on its own: a
    currency formatter joins the amount to its code with a no-break space, so a figure wider than
    its column never breaks at the space but inside the code ("CZ|K") — give it the width instead. A
    title or a row's meta line may still end in an ellipsis; the amount beside it may not.
    A floating button counts too: on Expenses the "+" sat on the second row's amount before any
    scroll (release audit R-1), which is why it now hides while the list scrolls and keeps a clear
    band under itself while shown (item 1).

16. **A form keeps what was typed until the parent says otherwise** (October 2026 audit, D-11).
    `presentation/common/DiscardGuard.kt`'s `rememberDiscardGuard(dirty, onLeave)` asks "Discard
    changes?" on the system Back and on the up arrow (it returns the arrow's handler) while a form
    holds edits, and leaves at once when it does not. The event (when editing), expense, child, pet
    and journal forms use it. Three things not to undo. **Dirty means different from what the form
    was seeded with**, compared as a data class of the fields (`EventFields`, `ExpenseFields`,
    `ChildFields`, `PetFields`), never "has the user touched anything". **A form seeds once per
    record**: the event and expense forms keep their fields in `rememberSaveable` (the member chips
    through `FamilyMemberRefListSaver`) and load under a saveable `seeded`/`prefilled` flag, so a
    rotation keeps the edits instead of reloading the stored record over them; the child and pet
    forms keep theirs in their ViewModels (`common/FormDraft.kt`: `ChildInfoViewModel.childForm`,
    `PetsViewModel.petForm`), because their nested lists do not fit `rememberSaveable` — each field
    is still a local `var` in the screen, delegated to the draft — and `FormDraft.seed` takes a
    record once per id, because their observed record re-emits on every sync write and copying each
    emission overwrote what was being typed. **A new event asks nothing**: its draft is saved as the
    parent types and returns on the next "+". **The Back is predictive**: `rememberDiscardGuard`
    returns a `DiscardGuard`, still the `() -> Unit` the up arrow calls, whose `backPreview` a form
    wears on its Scaffold, so a back gesture over edits shrinks the form by up to a tenth before it
    asks (week 5); don't swap it back for a plain `BackHandler`.
17. **The theme follows the system's contrast setting** (October 2026 audit, D-25). On Android 14
    and later `CoPlanlyTheme` reads `UiModeManager`'s contrast and follows it while it changes
    (`theme/ContrastLevel.kt`), choosing the standard scheme or a medium or high one. Those two are
    **generated**: `tools/generate-contrast-schemes.py` reads the standard schemes out of
    `Theme.kt` and `Color.kt` and writes `theme/ContrastSchemes.kt` — don't edit that file by hand;
    change the standard scheme and regenerate. Three things not to undo. **Only foregrounds move**:
    text, icons, outlines and accents go to Material's targets for the level against every surface
    and container, and the backgrounds stay, because a re-toned container (Material's own way)
    would make worse the pairings this app draws that are not Material's. **Every role the standard
    scheme uses is set in it**: `tertiaryContainer` was left to Material's baseline pink, which
    tinted events that belong to neither parent in a parent's hue — a role left unset is a colour
    nobody chose. **`ContrastSchemesTest` holds the targets**, the untouched backgrounds and that
    nothing loses contrast; `ContrastScreenshots` renders three components at high contrast. The
    parent colours, the weekend grey and the holiday reds are the app's own tokens and do not
    change with the level; they are held to AA by `ParentColorsTest` in both themes.
18. **The "Today" widget says what the app says about today, never a second opinion** (October
    2026 audit, week 6; `presentation/widget/`). It was the Calendar's today card on the home
    screen; that card left the Calendar in calendar K1 (November 2026, design item 5), and the
    widget keeps its computation, `HomeWeek.todayOf`. A Glance 1.1.1 widget: whose day it is,
    the day's contact windows, the next handover and today's events. The compact layout counts the
    events (from font scale 1.3 it keeps three lines, `compactAtLargeText`, since a widget cannot
    measure its text); the tall one lists four, lets the handover and a title wrap to two lines,
    and says how many it left out. Five things not to undo. **One
    computation**: `TodayWidgetModel` calls `HomeWeek.todayOf`, `HandoverCalculator` and
    `CustodyResolver` over the same Room rows Home reads, so swaps, contact windows and private
    events follow Home's rules. Don't give the widget a rule of its own. **One wording**:
    `TodayWidgetText` uses the app's string for every line it shares with Home ("Today with
    Alex", the handover sentence, the card's contact window and empty day), names parents
    through `ParentNames` and colours them from the family's palette. `widget_strings.xml` holds
    only what the app never says. **One accepted divergence** (redesign, November 2026): Home's
    handover card reads "Handover in N days" over "date · Goes to …" (`HandoverCard`), while the
    widget keeps the former hero's one sentence ("Handover to you in 4 days",
    `home_handover_hero_*`), which a widget line has the room for and the card splits in two. **Room and nothing else**: the co-parent's name lives in
    Firestore alone, so the app remembers the parents for the widget while `MainActivity` is
    started (`TodayWidgetRefresher.followParents` → `TodayWidgetNames`, in `EncryptedPreferences`,
    cleared with them and refused for another uid). Never attach `ParentsSource` from a widget
    update, which would cost four Firestore listeners for a label. **Every redraw has a trigger**:
    a Room write to `events`, `custody_models` or `users` (the invalidation tracker, debounced; the
    signed-in parent's row says which family's schedule is drawn), a change of names, a change of
    the language the app speaks (`TodayWidgetRefresher.followLanguage`: each widget's state records
    the language `refreshAll` last asked its lines in, compared at every process start, every
    configuration change and every `MainActivity.onCreate` — a per-app choice below 13 reaches no
    other callback, and "System default" there restarts the process; the receiver also takes
    `LOCALE_CHANGED`, which starts a process when the phone's language changes), a unique
    periodic work a minute past midnight, and hourly `updatePeriodMillis` as the backstop. A table the widget starts to read joins `WATCHED_TABLES`. **Nothing the schema does
    not hold**: a handover is a day and a person, never an hour, as on Home. It is home-screen
    only. It adds no XML layout: `initialLayout` is Glance's own, and the picker preview is a
    vector drawable. Its text takes the former today card's type roles through `role()` (the role's size,
    and the nearest lighter of the three weights a widget's system font has), its corner is the
    launcher's own `system_app_widget_background_radius`, and its paddings are `Spacing` steps —
    no size of its own. It follows the system's dark theme, not the app's own theme setting (a
    Compose state of `MainActivity`'s, which no other context carries): its colours are day-and-night
    pairs, and the context Glance hands `provideGlance` — the app's own, in the app's process, not
    the launcher's — has the system's night mode. It speaks the app's language, as pushes do:
    `provideGlance` words its lines through `inAppLanguage()` (the owner's rule under
    "Localization"), a configuration context that changes only the locale, and draws with the
    context it was handed, unchanged. `TodayWidgetTextTest` holds the wording (Robolectric,
    English and Russian), and the UI tour draws the widget's own `RemoteViews` in every variant
    (`UiTourWidget`).
    **The iPhone's widget is the same card, drawn by WidgetKit** (iPhone phase 4 part D, November
    2026; spec `docs/superpowers/specs/2026-11-18-iphone-phase-4d-background-and-widget-design.md`),
    and keeps the same two rules. **One computation and one wording**: `TodayWidgetModel`,
    `TodayWidgetLines` and `TodayWidgetText` live in `:shared-ui`'s `commonMain`
    (`presentation/widget/`), where Android's Glance widget calls them too; the text reads its
    strings through `:push-wording`'s `WordingStrings` and its dates through `WidgetClock`
    (`IosWidgetClock`, Foundation), so the lines are worded in Kotlin on the iPhone as on Android, in
    the app's language, and `push-keys.txt` lists the widget's keys beside the notifications'. The
    widget extension (`iosApp/CoPlanlyWidget/`, SwiftUI and WidgetKit, small and medium on the home
    screen, medium in two columns) computes and words nothing: the app writes a **snapshot**, seven
    days of finished lines and colours (`WidgetSnapshot`, built by `WidgetSnapshotBuilder`, written by
    `WidgetSnapshotWriter`), and the extension draws it. Its rules are "Phase 4's part D" under the
    architecture map.
19. **Every screen that is not a tab is one readable column** (October 2026 audit, week 6). A
    destination is declared with `pane()` (`navigation/ReadablePane.kt`), which is `composable()`
    with the screen laid out at most 640 dp wide, centred, top bar included. Only the tabs
    and the loading screen use `composable()` directly; a new detail screen uses `pane()`. **Since
    MON-24 phase 3 a destination is data**: an `AppDestination` in `rememberAppDestinations`
    (`navigation/AppDestination.kt`), its kind in `AppDestinationCatalog` (`TAB_ROOT`, `PUSH`,
    `FULL_WIDTH_PUSH` for Expenses, `FORM`, `ROOT_FLOW`), and `addDestination` declares it on Android
    — `composable()` for the tabs, Expenses and the loading screen, `pane()` for the rest — so a new
    screen is one entry in each, never a `composable()` of its own. A tab switch inside a
    destination goes through `LocalTabSwitcher`. Don't cap inside a screen: every detail screen brings its own Scaffold, and the cap belongs to the
    one place that knows which destinations are tabs. On a phone it changes nothing.
    `ReadablePaneTest` measures both widths. The UI tour's `light-en-100-wide` variant (a
    1280 × 800 dp display) shows it next to the rail.
    **The tabs go to two panes from 840 dp** (release audit R-8, week 8; `common/TwoPane.kt`,
    `rememberTwoPane()` off the window width, as the rail is). Home puts its heading and the Requests block
    beside the Money card, this week's tiles and the handover (`homeSections`); Expenses puts the month's summary and
    where the money went beside its expenses, with no List/Analytics switch; Chat puts the list
    beside the open thread when there is more than one, and caps a single thread at 840 dp
    (`WideColumn`). The pair is at most 1200 dp, centred. Deliberately not
    `ListDetailPaneScaffold`: nothing navigates between the panes, so the adaptive library's pane
    state would be a dependency for nothing. The calendar keeps the whole width. Below 840 dp
    every tab is the phone's one column, unchanged. `TwoPaneTest` measures it.
20. **There is no handover Live Update, on purpose** (October 2026 audit, correction §1.6). Android
    16's Live Updates are for an activity the user started and watches until it ends, like a ride
    or a delivery. Google's guidelines name "upcoming calendar events" and activities "triggered
    by other parties" as not allowed. A promoted notification posted from the custody schedule is
    both, and the schema holds no handover hour or place for it to show. Don't add one. If the
    owner wants the feature, it is a parent-started "on my way to the handover" flow, and that is
    the owner's decision to make first.
21. **The second new-user audit (24 October 2026) fixed these; keep them** (each with its test):
    - **Home asks one thing per visit** (`HomeAskQueue.nextThisVisit`): what already waited beside
      the first ask waits for the next visit, in Home's Requests block; an ask that arrives during the
      visit is asked. Two dialogs in a row on opening the app read as pressure.
    - **A request is called "Requests" everywhere** — the inbox, Home's Requests block and Home's
      dialog — and what waits is counted as "for you" / "waiting for your answer", one count: the
      Home tab's badge and the block's "N for you" (the calendar's banner that also counted it left
      in calendar K1).
    - **A swap says whom the days go to** (`home_dialog_swap_goes_to_*`), and nothing about a
      schedule says "the child": a family with two read it as wrong.
    - **A schedule is described from its dated start, and the presets named by weekdays start on a
      Monday** (`anchorFor`); a new schedule starts on this week's Monday, never on today. Who
      starts first is a two-name choice. A paired family's save is labelled **Send for approval**.
    - **Day and Week view open at the day's first timed event** (`OpeningHour`), on today never later
      than an hour before now.
    - **A request card's month is folded** (`FoldedMonth`) on an event waiting for an answer; a
      swap's months stay open, because they show where each day goes.
    - **An expense can be the co-parent's** ("Who paid?") **and can be questioned** by the parent
      who did not record it: an `EXPENSE_QUESTIONED` card in the family's thread, never an edit.
    - **A family friend is announced to both parents** (`calendar_friend_accepted`, opening Family
      friends), and either parent ends the access there.
    - **No score between the parents**: no app stickers (item 47), "more time" rather than a
      "last chance" on screen (the code keeps the name), and no total of nights on the holiday card.
    - **RU/UK say "проживание"/"проживання", never "опека"/"опіка"** (legal guardianship).
22. **The design audit of 27 October 2026 fixed these; keep them** (H1–L8; the before/after boards
    live on the audit's Design canvas):
    - **A day swap's direction is decided from the reader's slot** (`DaySwapInbox.direction`, H1),
      never from the offerer's: Home's dialog and the inbox card read the one rule, and an unknown
      slot says "proposes swapping", never a direction it cannot know.
    - **The reader is "you"** (H4): `ParentNames.isReader`/`labelOrYou` word every line that would
      otherwise name the reader to themselves — Home's handover card, the widget (and the today card it shared), the
      calendar's swap strip, expenses' rows and shares.
    - **A parent answers through `AnswerButtons`** (`common/AnswerButtons.kt`, M1): outlined Decline,
      filled Accept, stacked from font scale 1.3, a text "Later" under them on a dialog. Home's three
      dialogs, every inbox card and the waiting event card use it.
    - **The event form fits one screen** (H5): one date-and-time group (All day, Starts, Ends), Repeat
      and Reminder as rows opening `EventOptionDialog`, the description behind "Add a description".
      A new event starts at the next full hour.
    - **The custody screen opens on an overview** (`CustodyOverview`, `CustodySection`, H3): one row
      per part — pattern, contact time, seasonal, children's — each saying what it holds, and a part
      opens in place with Back returning to the overview.
    - **Week view says whose day it is the way Day and Month do: by the custody wash** (owner
      decision, 28 October 2026, reversing H2's neutral hour grid). There is no named band over the
      week's columns any more: the legend above the grid names the colours, and a second strip of
      names repeated it. Event titles wrap to the lines their block has room for (`titleLinesFor`).
    - **Home offers Review only while a request waits** (M2; since November 2026 on the open
      requests card, which Home leaves out when nothing waits); the handover card carries no Review
      chip (M3).
    - **Expenses shows one currency's summary at a time** with chips (M7), a row says how it divides
      only when that differs from the agreement (`dividesAsAgreed`), and the analytics are bars in
      the primary colour, never a pie (M8).
    - **A screen's action comes before its explanation** (M10): `ExpandableDetails` folds what the
      calendar feed and the export used to open on.
    - **A family friend's calendar lists only days with events** (L2); children and pets carry no
      Sync button (L1); a professional's code field opens from a link (L3).
23. **A day swap says which way each day goes, everywhere** (owner decisions, 28 October 2026;
    `docs/superpowers/specs/2026-10-28-day-swap-ux-and-requests-design.md`, boards SW-1 to SW-7 on
    the audit's Design canvas). Six things not to undo.
    - **One split, `domain/custody/SwapSides`**: each day goes to whoever does not hold it
      (`receiverOf`), and the bar, the review sheet, the grid's marks, the push and the answer card
      all read it; a day nobody is recorded for is left out and counted, never guessed.
    - **The way in is visible**: an icon-only "⇄" (`SwapDaysButton`, "Swap days" for TalkBack and on
      a long press, owner decision) in the month bar, before the "+" (12 November 2026; it ended the
      legend's row before) opens selection mode empty; the long
      press stays. While choosing, the calendar header is `SwapSelectionHeader` (close, title, month
      arrows — the one place the calendar still has arrows since K1), **a tap only chooses** — a borrowed day pages to its month and is chosen there
      (`SwapTap`), never opens Day view — and the selection is `rememberSaveable` across paging and
      rotation.
    - **A chosen or waiting day is marked by whom it would go to** (`SwapMark`, `drawSwapMark`,
      `SwapMarkPill`): stripes in the receiver's wash over the holder's, an edge in their deep tone,
      dashed while waiting, and "→ L"/"→ you" in words (the co-parent's initial: a cell is too narrow
      for a name, and its description says it in full). They replaced the grey arrows; in-month
      cells only. `ParentColorsTest` holds the day number on the hatch to AA.
    - **The sheet shows both sides, compactly, and the result** (`DaySwapSheet` over
      `DaySwapSheetContent`, opening partly expanded so the grid stays in view): a title that counts
      the days, one row per way from `swapSheetRows` ("Fri 13, Sat 14 Nov → Lana", "→ you"; the given
      days first), an "Add a note" chip that opens its field in place, the deadline always shown
      ("Answer by Fri 28 Nov · up to 3 reminders" over "Lana is reminded automatically until they
      answer. Tap to change the date.", one button that opens `AnswerByField` under it; the count is
      `plannedReminderCount`, the number that field's own consequences line states; too soon for a
      deadline it is the plain sentence, no button), and a pinned "Send to Lana" — no mini months (the inbox card and Home's pop-up keep them); after sending, a snackbar says it
      went and offers Withdraw for exactly that group (`CalendarViewModel.swapSent`).
    - **The push names the sender and the dates**: `datesToYou`/`datesToSender` (ISO dates, from the
      addressee's side, bounded at 160 in `firestore.rules`) and `actorName` ride the existing swap
      types (`swapPush`, `SwapOfferer`); the receiving phone words "Lana offers you 2 days" through
      `swapPushWording`, and an older sender's push keeps its old sentence. **Since 25 November 2026
      an offer also carries `childNames`** (the children it moves by first name, one a line, ≤ 200
      characters cut on a name boundary, bounded in `firestore.rules`; a child with a schedule of
      their own is left out, item 33 of "Things that are easy to get wrong", and so is one placed
      "Only me", item 46: `SwapChildrenSource` keeps the children `FamilyView.counts`, on the sending
      and the reading phone alike): the receiving phone
      then words "Lenička with you on …, with Pavel on …" under "{name} proposes a day swap", and
      Home's pop-up and the inbox card lead with the same sentence (`domain/custody/SwapSentence`,
      `SwapOfferSentence`, `ChangeRequestViewModel.swapChildNames`). Names are never declined in
      cs, ru or uk; a blank or missing field words the push as before.
    - **An answer is one pair of buttons, or day by day on request**: the card and Home's dialog lead
      with the children's sentence when the children are known, else with the push's own heading
      (`swapOfferHeading`), draw the two sides and the note as a quote,
      "Accept swap"/"Accept", and "Answer day by day" (two waiting days or more) switches to
      `SwapDayAnswers` in their place. A part-answer leaves the rest waiting, and the card then shows
      and decides only those (`DaySwapGroup.waitingOn`).
    Home's handover card and its children's lines say "you" too (`HandoverCard`'s `handoverGoesTo`,
    `ChildrenTodayLines`).

## UX/UI overhaul (July 2026 design review) — implemented, keep consistent

Direction agreed after a live walkthrough and shipped on `feature/ux-overhaul`.
When touching the UI, keep these invariants:

1. **Bottom navigation bar** (Home / Calendar / Assistant / Chat / Family) is the top-level
   navigation — the Assistant tab only where the build offers AI (`BottomNavDestination.shown`,
   `AiAssistAvailability`; owner decision, December 2026; item 36), on both platforms — see `presentation/navigation/BottomNavDestination.kt`. **On a window 600 dp wide
   or more it is a rail instead** (`NavigationLayout`: a tablet, an unfolded foldable, a phone on
   its side; October 2026 audit, week 5), with the same destinations and badge. It shows only on
   those routes (`BottomNavDestination.topLevelRoutes`); detail screens hide it and keep
   an up-arrow. **The app opens on Calendar, and Calendar is the back stack's root** (redesign,
   part 2a, November 2026): `startDestinationFor` answers `Screen.Calendar.route`, `navigateToTab`
   and the post-onboarding and sign-out navigations pop to it, so Back from any tab lands on the
   Calendar and from the Calendar leaves the app. What Home used to put first — what waits for
   this parent — is **the Home tab's badge** (`RequestsBadgeViewModel`, `rememberHomeRequestsCount`
   beside the Chat badge in `NavGraph`, the `home_requests_badge` plural): exactly the count Home's
   Requests block shows as "N for you", `inbox.waitingOnMe.count`, and nothing while it
   is loading. Home stays a tab,
   declared as before. **Expenses is not a tab either since October 2026** (new-user review): it is a
   detail screen opened from the Family tab's money card and Home's Money card, with an up-arrow,
   and a money push opens Family and then Expenses so Back lands on the tab. **Settings is NOT a tab** — it opens from a gear action in each top-level
   screen's top bar and is a detail screen (`onNavigateUp = popBackStack`, bottom bar
   hidden). `QuickActionsBottomSheet` was dead code and is gone — genuinely so as of the
   August 2026 audit; the file had in fact survived this note by several months.
   *(Aug 2026: budgets no longer open from an unlabelled Expenses top-bar action — and since
   `85f1afb` they open from nowhere: the chip strip that replaced it was dropped with the
   Expenses scroll fix (owner decision). The budgets client — screen, ViewModel, route,
   repository, Firestore data source, strings, wire contract and e2e case — was then **deleted**
   (September 2026, audit L-4). What stays, on purpose: `BudgetEntity`, `BudgetDao` and the
   `budgets` table (dropping a table is a schema bump and a migration), `FamilyIdBackfill`'s stamp
   of that table, and the `budgets` block in `firestore.rules` with its `firestore-tests` and the
   server's sweeps and account deletion, because an older build may still write one. Don't bring
   a budget screen back without a product decision. Tab switches, including Home's deep
   links (the Money card's, the week tiles'), go through `NavHostController.navigateToTab` so they share one back-stack policy.)*
2. **Toolchain**: compileSdk 37 and targetSdk 36, **AGP 9.3.3** on **Gradle 9.5.1** (MON-24 phase 2,
   Task 13: AGP 9 compiles Kotlin itself, so the app applies no `org.jetbrains.kotlin.android`, and
   the three shared modules' Android target is AGP's `com.android.kotlin.multiplatform.library`,
   `kotlin { android { … } }`, one variant with no build types, whose JVM tests are the
   `androidHostTest` source set run by `testAndroidHostTest` and whose Room processor task is
   `kspAndroidMain`; `shared-ui` enables its Android resources so Compose Multiplatform's reach the
   APK; AGP 9.3 is the newest minor Kotlin 2.4.21 supports, and 9.3.2 fixed lint on JDK 17; AGP
   9's new defaults are taken, none opted out of in `gradle.properties` — R8 repackages classes
   into the default package and no longer keeps a kept class's constructor implicitly, which no
   keep rule here relied on, resource shrinking considers code, and unit tests exist for `debug`
   alone, the one CI runs),
   **Kotlin 2.4.21** (+ `kotlin.plugin.compose` at the same version; MON-24, November 2026),
   Compose BOM 2025.10 (Material 3 1.4 — whose public API has none of M3 Expressive:
   `ButtonGroup`, `LoadingIndicator`, `MotionScheme` and the rest are still alpha, in 1.5; this line
   used to say the BOM shipped them), **Compose Multiplatform 1.9.3** in `:shared-ui` (MON-24 phase
   2, Task 9: plugin `org.jetbrains.compose`, which supports AGP 9, the Compose compiler still
   `org.jetbrains.kotlin.plugin.compose` at the Kotlin version; its Android artifacts ask for
   androidx Compose runtime and foundation 1.9.4, so the app's Compose resolves one patch above the
   BOM's 1.9.3, while material3 stays 1.4.0, which CMP material3 1.9.0 asks for; not 1.10, which
   lifts Compose to 1.10 past the BOM, the reason Koin waits at 4.1.1 below; the theme and the
   common components there since slice 9b add CMP animation, foundation, ui and material3, CMP's
   `material3-window-size-class` 1.9.0 and `org.jetbrains.compose.material:material-icons-extended`
   1.7.3, the last CMP release of the extended icons — on Android each is the androidx artifact the
   BOM already names, material3 and window-size-class 1.4.0, icons 1.7.8; **kizitonwose's calendar
   is `com.kizitonwose.calendar:compose-multiplatform` 2.9.1** there since slice 11c, the month grid's
   `HorizontalCalendar` on kotlinx-datetime (it asks for CMP 1.9.0, kotlinx-datetime 0.7.1 and
   serialization 1.9.0, all below what the graph resolves; 2.10 asks for CMP 1.10, past the BOM), in
   place of the app's Android `compose:2.6.1`, whose packages it shares, so never both; no Coil 3
   yet — it arrives with the task that first needs it in common code), Room 2.7.2 (2.6.x breaks on
   Kotlin 2.x metadata), Room on **KSP2** (KSP `2.3.13`, built with Kotlin 2.4.0; kapt is gone) —
   **Room for Kotlin Multiplatform in `:shared-data` since MON-24 phase 2**, its processor run there
   for Android and both iPhone targets and the app running none, with androidx.sqlite 2.5.2's bundled driver
   (`sqlite-bundled`, released with Room 2.7.2) on iOS only; the schema goes to `app/schemas/`
   through the `room.schemaLocation` KSP argument, which the app already used, rather than the Room
   Gradle plugin, which was not tried in this task (Google's Maven repository, where the plugin is
   published, is unreachable from the cloud sessions this was built in) — **Navigation 2.9.7**
   (MON-24 phase 2, Task 12: the navigation graph is in `:shared-ui`'s `commonMain` on JetBrains'
   multiplatform `org.jetbrains.androidx.navigation:navigation-compose` 2.9.2, an `api` there, the
   release that pairs with Compose Multiplatform 1.9.3, lifecycle 2.9.6 and savedstate 1.3.6, which
   on Android is androidx's navigation-compose 2.9.7, a lift from the 2.9.3 the app declared; the
   app declares none of its own now),
   **lifecycle 2.9.4** (MON-24 phase 2, Task 10: `:shared-ui`'s ViewModels extend JetBrains'
   multiplatform `org.jetbrains.androidx.lifecycle:lifecycle-viewmodel` 2.9.6, the release Compose
   Multiplatform 1.9.3 pairs with, which on Android is androidx's 2.9.4, so the app's lifecycle
   artifacts — 2.8.7 declared, 2.9.3 through Koin — resolve to 2.9.4; not 2.10, which lifts Compose
   past the BOM, the reason Koin waits below; `viewModelOf` in common code is `koin-core-viewmodel`
   4.1.1; `SavedStateHandle` in common code, since slice 10c, JetBrains'
   `lifecycle-viewmodel-savedstate` 2.9.6, androidx's 2.9.4 on every target, with
   `org.jetbrains.androidx.savedstate` 1.3.6, which is androidx.savedstate 1.3.3; and, for the
   screens since Task 11, `koinViewModel()` in common code from `koin-compose-viewmodel` 4.1.1,
   `collectAsStateWithLifecycle` from JetBrains' `lifecycle-runtime-compose` 2.9.6, androidx's 2.9.4,
   and `BackHandler`/`PredictiveBackHandler` from Compose Multiplatform's `ui-backhandler` 1.9.3,
   which on Android calls androidx.activity's own — each already in the app's graph at that version),
   **Koin 4.1.1** (BOM; `koin-android`, `koin-androidx-compose`, `koin-androidx-workmanager`, and
   `koin-test` for the JVM tests — MON-24 phase 2 replaced Hilt 2.58 with it; 4.2.x is newer but its
   Compose artifacts pull Compose 1.10, activity 1.12 and lifecycle 2.10 past the BOM, so it waits
   for a Compose BOM that has them), kotlinx-coroutines 1.11.0, **kotlinx-serialization-json 1.12.0**
   with the `org.jetbrains.kotlin.plugin.serialization` plugin at the Kotlin version (MON-24, which
   replaced Gson; 1.12.0 is built with Kotlin 2.4.10 and came with Kotlin 2.4 in Task 13, where
   1.11.0 was built with 2.3.20, so it moves with Kotlin; applied
   in the app, `:shared`, `:shared-data` and, since Task 10's slice 10b and the event form's
   `EventDraft`, `:shared-ui`),
   predictive back on. **Kotlin, KSP
   and Roborazzi move together, and AGP holds them back**: KSP has been versioned apart from Kotlin
   since 2.3.0 and is KSP2 only; 2.3.12 and later need AGP 8.12. A Kotlin release supports AGP only
   up to a version (2.4.21: 8.5.2–9.3.1, and Gradle up to 9.7.0), so a newer AGP waits for the
   Kotlin that names it, and Kotlin waited for AGP 9 alone once Dagger left with Hilt (plan Task 13
   of the iPhone work's phase 2 took both). Roborazzi stays 1.76.0 (built with Kotlin 2.3, below the
   project's) and detekt 1.23.7: both run on AGP 9 and Gradle 9 (detekt's per-variant Android
   tasks, which look for AGP's old `BaseExtension`, are simply not created; CI runs the plain
   `detekt`), and detekt 2 is a baseline-format change. detekt 1.23's default configuration exempts
   tests by their source set names and knows `androidUnitTest`, not `androidHostTest`, so
   `app/config/detekt/detekt.yml` spells the list out with the new names on each rule it exempts.
   **Kotlin/Native pins Xcode too**: 2.4.21 supports Xcode up to 26.4 (2.3.21 supported 26.0;
   Xcode 27 needs Kotlin 2.5). In practice 2.3.21 built, linked and ran commonTest on the owner's
   Xcode 27.2 (November 2026; eight harmless linker warnings about its prebuilt caches), so the
   runner uses that, with an Xcode 26 beside it through the runner's `DEVELOPER_DIR` as the fallback
   (`docs/IOS-RUNNER.md`); a stable Kotlin 2.5 comes before the App Store (ROADMAP MON-24). The
   `upgrade` job runs this branch's test APK on the base build's stdlib, so androidTest must not carry a kotlin-reflect newer than main's
   Kotlin. Compiler options go through `kotlin { compilerOptions { … } }`;
   `kotlinOptions` is an error since Kotlin 2.2. **Firebase BoM 34.18.0 with no `-ktx`
   artifacts** (audit L-2): 34.0.0 removed them, and the Kotlin extensions (`Firebase`, `logEvent`,
   `storageMetadata`, …) are imported from the product's own package
   (`com.google.firebase.analytics.logEvent`, never `…analytics.ktx…`). `Task.await()` comes from the
   explicitly declared `kotlinx-coroutines-play-services`, not from Firebase's transitive graph.
   **GitLive's firebase-kotlin-sdk 2.7.0** (MON-24 phase 2, `shared-data/`; the spike chose it, ROADMAP
   MON-24 "Firebase on two platforms") is how the data layer reaches Firestore from common code, and
   Functions on the iPhone. It imports BoM 34.18.0, which is why the app's BoM is that one: Gradle
   resolves one BoM for the graph, and the app and `shared-data` name the same version so their
   artifacts are the ones that run. Move the two together, and only to a BoM a GitLive release
   names. It is built with Kotlin 2.2.21; 3.0's alphas are built with Kotlin 2.4, which the project
   now uses, and stay out while they are alphas. On the iPhone, `shared-data` links the **Firebase
   iOS pods 11.8.0** (the version GitLive's bindings were generated against) through the Kotlin CocoaPods plugin with `linkOnly = true`:
   GitLive publishes the bindings, and a second binding of the same headers would clash. A Linux
   host never runs CocoaPods: the plugin reports the host as unsupported, and the iOS klibs need no
   pods because GitLive's own klibs carry the bindings (the `shared` job's iOS compile holds that).
   **Ktor 3.6.1** (MON-24 phase 2, `shared-data/`) for the two HTTP clients, the school import's and
   Google Calendar's: built with Kotlin 2.3.21, on the OkHttp engine on Android
   (which brings **OkHttp 5.5.1**; the app declares no OkHttp of its own any more, and Coil 2.7 runs
   on that one) and Darwin on iOS, with kotlinx-io 0.9.1. google-api-client and
   google-api-services-calendar left the build with it. Like kotlinx-serialization, it moves with
   Kotlin: never take a Ktor built with a newer Kotlin than the project's. **And AGP held it back
   too**: OkHttp 5.5 and later (so Ktor 3.6 and later) need compileSdk 37, which AGP 8.10 could not
   compile against (`checkDebugAarMetadata` failed), so Ktor stayed at 3.5.1 until AGP 9.3 (Task
   13), which is why the app and the shared modules compile against 37. Don't force an older
   OkHttp under a newer Ktor: no test runs the real OkHttp engine, so a mismatch would show only on a
   phone.
3. **Calendar**: month view is a classic grid from the 1st with horizontal month paging
   (kizitonwose `HorizontalCalendar`); day/week use `HorizontalPager` with fling physics.
   Event chips are single-line (`softWrap = false` + ellipsis); a month cell's pills and its bars
   across days follow design refresh item 5. School vacation is a thin
   neutral line along the cell's bottom edge (theme `outline`, 2 dp, no height), never a
   full-cell fill (it used to drown custody colors) and never a hue (teal is the calendar friend).
4. **Custody coloring** must go through the unified lookup in `CalendarScreen`
   (`getCustody`): active `CustodyModel` first, legacy `CustodyScheduleEntity` as fallback.
   Don't read the legacy schedules directly in a view — model-based custody would vanish.
5. **Event tap opens a preview bottom sheet** (`EventPreviewSheet`, details + Edit/Delete);
   the editor is the second step. Home opened it too from September 2026 (`HomeViewModel.
   openPreview`) until its event rows left Home in the November 2026 Home Requests work, and a
   chat card about an event did from October 2026 (`ChatEventCardHost`, `onDelete = null`
   because the thread has no delete-with-undo). **Since November 2026 the thread draws no cards**
   (design item 8), so no card reaches the host or the rule below today; they stay with the thread's card
   code, which still draws a sticker. Where a chat card leads is `ChatCardTarget`'s decision, from the message alone: a card
   about an event opens its preview over the thread — or the **Requests** inbox while it still
   waits on this parent's answer (`AwaitingAnswers.eventAwaitsAnswerFrom`, the rule its *Waiting
   on you* section applies), or says
   "That event no longer exists." — looked up in Room and then on the server, because a card
   reaches the thread before its event reaches Room; a change-request card still opens the inbox
   highlighted, a day-swap card the inbox unhighlighted, and an "Event removed", expense or custody
   card nothing. `MessageItem` reads the opener from `LocalChatEventCard`, not a parameter,
   because the detekt baseline keys two entries on its signature. The event form has a sticky
   bottom Save button.
6. **Color semantics**: Mom-pink/Dad-blue are parent identity ONLY, applied via
   `ParentColors` (which resolves the family's chosen palette — design refresh item 12), never
   `CoPlanlyColors.MomPink/DadBlue` directly in a screen. The theme's `secondary` slot is a neutral
   indigo (`CoPlanlyColors.Neutral*`), so generic Material selected states (FilterChips)
   are neutral — never wire pink through `colorScheme.secondary`. **Saturation rule** (so
   the day-cell wash and the event chip read as one system, not two pinks): a custody
   *day background* is the parent hue at a low alpha, while a *chip / dot / marker* is the same
   hue at full strength. Same token, different alpha — intentional, keep it that way. **The
   alpha is per theme since October 2026** (owner decision, "the colours look dull"):
   `ParentColors.custodyTintAlpha`, 20 % light and 30 % dark (it was 14 % in both, which read as
   maroon and brown on the dark surface), with the proposal wash at three-fifths of it. The dark
   theme washes `ParentColor.darkWash`, the dark fill capped at luminance 0.30, so a yellow parent
   does not wash a day number out; a month cell's event pill is the opaque `surface`, so its
   title and its 3 dp mark are held against the surface (`ParentColorsTest`), and the mini month's
   event dot sits in a ring of the day's base so it keeps 3:1 on its own parent's wash. `ParentColorsTest` holds what sits on the wash to AA — don't
   raise an alpha without it.
   **Every event wears its author's colour, not that of whoever's day it falls on**
   (`calendar/EventColourSlot.kt`'s `eventColourSlot`: a private event since tester feedback of
   8 December 2026, every event since the owner's decision of 9 December 2026 after the meeting with
   Zuzana): the custody wash already says whose day it is. An author who is neither parent keeps the
   owner's slot; a private event with no author stamp is the reader's. The month pills (display
   copies, `inAuthorColour`), Day and Week blocks, the banner's mark, the preview, the Today widget
   and the calendar's parent filter read it; `parentOwner` itself is not changed, it stays the
   custody fact of whose day the event is. Its preview names no parent: the
   "Only me" mark says whose it is.
7. **Notification permission** is requested contextually via
   `rememberNotificationPermissionRequester()` (push toggle, reminder selection, and once in
   onboarding — the `Notifications` step right after the co-parent link, October 2026, because a
   parent who never met the push switch never got a push), never on cold start.
8. **Destructive list actions** use M3 `SwipeToDismissBox` with an Undo snackbar
   (see `ExpenseList`'s `SwipeToDeleteRow` and `ExpenseScreen`'s `deleteWithUndo`; the delete runs
   from `SwipeToDismissBox`'s `onDismiss`, material3 1.4, not the deprecated `confirmValueChange`,
   and the row carries the same delete as a custom accessibility action); Undo re-creates the
   captured record (id is preserved, `ExpenseViewModel.restoreExpense`). The unreachable
   `EventListScreen` this line used to cite was deleted in September 2026.
   Danger actions (e.g. "Sign out of app") live at the bottom of their screen, not
   mid-list.
9. **User-facing strings** live in tracked, feature-named `values/*_strings.xml`
   files under `shared-ui/src/commonMain/composeResources/` since MON-24 phase 2 (the app's
   `res/values/` copy is generated from them; see "Localization (i18n)") (`chat_strings.xml`, `expenses_strings.xml`, `settings_account_strings.xml`,
   `navigation.xml`, `event_preview.xml`, …). All `strings.xml` files are tracked too
   (secrets were moved to BuildConfig long ago); prefer the feature files for new keys.
   Never hardcode user-visible text in composables — see "Localization (i18n)" below.

DB note: installs older than the migration chain (schema < v5) are wiped via
`fallbackToDestructiveMigrationFrom(1,2,3,4)` in `buildCoPlanlyDatabase` (`di/DatabaseBuilder.kt`, in `shared-data`'s `androidMain` since MON-24 phase 2) — a v3 install used to
crash with "migration from 3 to 9 required but not found".

## Build & verify

```bash
./gradlew assembleDebug          # main build — run after every code change
./gradlew testDebugUnitTest      # JVM unit tests (MockK + coroutines-test + Turbine)
./gradlew lint detekt            # static analysis (detekt config in app/config/detekt)
```

```bash
./gradlew :shared:testAndroidHostTest              # the shared module's commonTest on the JVM
./gradlew :shared:compileKotlinIosSimulatorArm64   # its iOS klib; any host, no Mac (Kotlin 2.2.20+)
./gradlew :shared:iosSimulatorArm64Test            # commonTest on an iOS simulator: a Mac with Xcode
./gradlew :shared-ui:linkDebugFrameworkIosSimulatorArm64  # Shared.framework for the iPhone app: the Mac too
```

```bash
cd functions && npm test && npm run lint    # Cloud Functions (mocha + eslint)
cd firestore-tests && npm test              # firestore.rules + storage.rules on the emulators
cd web-tests && npm test                    # web/verify/ in Chromium + the calendar feed as RFC 5545,
                                            # on the emulators (npm ci in functions/ and firestore-tests/ first)
tools/e2e/run-two-parent-tests.sh           # two parents on Auth/Firestore/Functions emulators;
                                            # needs a running Android emulator (see the e2e job)
```

- **Never debug `firestore.rules` by deploying to production and watching a phone.** That
  is how a broken `expenses` delete rule shipped once already. `firestore-tests/` runs the
  rules offline against the Firestore emulator; add a case there first. See its README —
  it needs a JDK 21+ on `PATH`, not just in `JAVA_HOME`. It covers **`storage.rules` too**
  as of the September 2026 pass (`rules/storage-record-photos.test.js` and
  `rules/storage-shared-files.test.js`, Storage emulator on 9199), which
  had no coverage at all before — the directory name is older than its contents. Those tests
  prove the ruleset *in this repository*; only a deploy settles what the live bucket enforces,
  which is exactly the gap the `pet_photos` entry below describes.
- Windows dev machine; Gradle wrapper works from Git Bash and PowerShell.
- **What only a phone can prove** (SEC-2's conversion of real data, REL-7's stored JSON after R8, the
  dark cold start, cross-time-zone chat, …) is one ordered script: `docs/DEVICE-CHECKLIST.md`.
  Add a check there when you ship something CI cannot see.
- `google-services.json` is required for the Google Services plugin, but the build
  degrades gracefully if it is missing (see the conditional apply in `app/build.gradle.kts`).
  **Except a signed release**: a machine that can sign refuses `bundleRelease`/`assembleRelease`
  without it, because such a build installs and then dies at launch ("Default FirebaseApp is not
  initialized"). 1.6.1's first bundle (115) reached Play that way, built in a fresh `git worktree`,
  which never holds the gitignored file: copy it in before building a release there.
- **GitHub CI runs on every pull request, and on every push to `main`** — a push to a
  feature branch with no PR open is not built (`.github/workflows/ci.yml`, added
  August 2026 — this line used to say there was none). Twenty jobs that test (this line used to
  say seventeen, before `ios-app` became four jobs and its emulator tests joined `shared-ios`; sixteen, before `ios-app`; fourteen, before `shared` and `shared-ios`; thirteen, before `web`; eleven before `upgrade` and `r8-runtime`; ten before detekt left the lint job; eight before `screenshots`
  and `e2e`; seven before `instrumented`), plus `report`, which only reads them (below): `changes` (a cheap gate,
  below), four Android ones — `build-test` (`assembleDebug` + `testDebugUnitTest` in a
  single invocation), `static` (`lint`, which since the final review of phases 1–2 also analyses the three shared
  modules as the app's dependencies, `checkDependencies = true` in the app's `lint {}`: AGP 9's KMP
  library target has no lint task for its main source set, so `lint` alone analysed only their host
  tests and NewApi saw none of the code that moved there — the id is kept), `detekt` (its own job since
  September 2026: the two ran in sequence, lint 5:15 then detekt 0:52), `release` (`assembleRelease`, where
  R8 runs, and where `node tools/check-r8-mapping.js` then reads R8's own `mapping.txt` and
  fails if a field a keep rule names came out renamed — the Google Calendar models, which
  google-http-client filled by reflection, until MON-24 phase 2 removed that client; since then no
  rule names one, and the check says so and passes, holding the next reflective reader's rule; and
  where `node tools/check-koin-aliases.js` reads the same mapping and fails when a class of a Koin
  alias, `single<I> { get<Impl>() }`, has no entry of its own: were R8 to merge an interface into
  its one implementer, the alias would replace the definition it asks for and the minified app would
  overflow the stack at launch, and nothing else starts the graph in a minified build) —
  plus the shared modules' two, `shared` and `shared-ios` (below), the iPhone app's four (`ios-build`, `ios-shell`, `ios-tour`, `ios-tour-appearance`, below), Cloud Functions, `web` (below), the
  Firestore rules suite against the emulator, and `invariants` (`node tools/check-invariants.js`, no
  dependencies and no Android SDK: locale completeness, format-argument agreement across the
  five locales, the four-way push-type agreement item 15 states, that no production code imports
  Gson (check 4), and that every `@Serializable` model — a model whose JSON `StoredJson` writes —
  has a case in the R8 runtime probe (check 5), the disclosed Google scope (check 6), and that every
  string reads alike to aapt2 and to Compose Multiplatform (check 7, see "Localization")). Until
  MON-24 check 4 was "every type Gson reflects
  over is covered by a `-keepclassmembers ... { <fields>; }` rule", and it and the mapping check
  were one defect from two sides — the source said a rule existed, the mapping said it worked, and
  a typo in a package name passed the first and failed the second. `StoredJson`'s generated
  serializers carry their keys as literals, so the app's models need no such rule any more; the
  side that still matters, the minified app actually *running*, is `r8-runtime` (below). They run **in parallel**; the Android three were one sequential job until the August 2026 CI
  pass, which is why a run took 13:22 for about 7 minutes of critical path. Two caveats, both
  deliberate. **detekt gates again** as of CQ-12 — do not add `continue-on-error` back to turn a
  red build green; fix the finding, or regenerate the baseline through the Regenerate workflow so
  that accepting debt is a visible commit. The **`instrumented` job** closes **CQ-1** as far as it
  can be closed, and the shape of "as far as" matters. `reactivecircus/android-emulator-runner`
  with the KVM udev rule runs `connectedDebugAndroidTest` as a **matrix of up to three emulators**
  (all three on `main` and when a PR reaches what they test — see "only the jobs its diff can
  affect" below)
  (`fail-fast: false`, AVD cached per level): **API 26** (minSdk, 32-bit x86 — a newer-API call
  only throws on an old device, and it is a second ABI for SQLCipher's native library), **API 30**
  (where the job was first made green), and **API 35 on `google_apis_ps16k`** (16 KB memory pages,
  which Play requires; a misaligned `.so` fails `System.loadLibrary` there). **The 16 KB leg runs
  no test that loads the fake Firebase override** (`notAnnotation=com.coparently.app.testing.
  UsesFakeFirebase` in the matrix's `test-args`, set in `tools/ci-changes.js`): MockK's own
  inline-mocking agent, `libmockkjvmtiagent.so`, does not dlopen on 16 KB pages even at 1.14.0
  ("empty/missing DT_HASH/DT_GNU_HASH"), and every test that starts the Koin graph through
  `testing/KoinTestRule` mocks through it in `fakeFirebaseModule` — a test-tool failure that says
  nothing about the app. **Every test class that uses `KoinTestRule` carries `@UsesFakeFirebase`**
  (`testing/UsesFakeFirebase.kt`; the abstract bases too) — one without it fails that leg, which is
  how a missing one is found. What the leg exists to prove is `NativeLibrariesTest`'s job, which
  starts no graph and is mock-free: it loads SQLCipher and
  writes an encrypted database, and runs ML Kit OCR and barcode scanning on a blank image. Lift
  the filter only once a MockK release loads there. Every test check run sets `require_tests`, so
  a job that died before writing results cannot publish a green check. One caveat on 26:
  mockk mocks *final* classes only on API 28+, so if a Firebase type `fakeFirebaseModule` mocks is
  final, the UI tests that load it fail on that leg alone — replace that mock with an open fake, do not
  drop the leg The data layer's `FirestoreClient` is one since MON-24 phase 2: GitLive's wrapper over the
  relaxed `FirebaseFirestore` handed out real `DocumentReference`s with no key there, and the first
  listener threw; `fakeFirebaseModule` gives it `testing/SilentFirestore`, which never answers. When the job ran at API 30 alone, its first attempt failed for two unrelated reasons, both older than the job and neither previously observed.
  **(1) Firebase.** `AuthScreenTest` and `SettingsScreenTest` start the real `MainActivity`,
  whose Hilt graph (Koin's since MON-24 phase 2) reaches the `FirebaseMessaging` definition →
  `FirebaseMessaging.getInstance()`, and CI has no `google-services.json` (it is gitignored), so
  the process died with "Default FirebaseApp is not initialized" and took the run with it at 15
  of 34 tests. The runner substituting a test application (`KoinTestRunner` and
  `KoinTestApplication` now, `HiltTestRunner` and `HiltTestApplication` then) does not help: it
  stops `CoPlanlyApplication.onCreate` running, not the graph being resolved. Fixed by
  `androidTest`'s `fakeFirebaseModule` (`di/FakeFirebaseModule.kt`), an override of
  `firebaseModule` with relaxed mocks — except in a run that carries the emulator host (the `e2e` job, below), where it
  hands Auth, Firestore, Storage and Functions the real SDKs of `EmulatorEnvironment.appUnderTest`
  so the app's own screens talk to the emulators; Messaging, Analytics and Crashlytics stay mocks
  there too. **Do not "simplify" that by committing a fake `google-services.json`** — the
  Google Services and Crashlytics plugins apply only when that file is present, so adding one
  changes what every Android job builds in order to fix something that belongs to the tests.
  Room is deliberately left real, which is what makes this the first thing anywhere to execute
  the SEC-2 SQLCipher open path rather than merely compile it. **`EncryptedDatabaseTest`** goes
  further (September 2026): it builds every on-disk state `SqlCipherMigration` names — fresh
  install, plaintext upgrade with and without a stored passphrase, a stale export beside the
  original, an export whose rename never happened, a leftover beside an encrypted file, a lost
  passphrase — and opens each through `buildCoPlanlyDatabase`, the builder `databaseModule`
  itself calls, under a database name of its own. It snapshots and restores `DatabaseKey`'s
  preferences around each case, because that store has one fixed name the UI tests' real
  database also depends on; keep that if you add a case that forgets or mints a passphrase.
  **`ConnectionMigrationOnSqlCipherTest`** (MON-24 phase 2) does the same for the path every
  migration from 47 on takes: a `Migration` that overrides only `migrate(SQLiteConnection)`, run by
  Room over SQLCipher's open helper through `coPlanlyDatabaseBuilder`. Room takes the version from
  `@Database`, so it steps the encrypted file's `user_version` back one and lets that migration
  replace the last step, which is the code a `Migration(46, 47)` goes through.
  **(2) Missing schemas.** `CoPlanlyDatabaseMigrationTest` held 14 test methods when the job
  was added, and only the six covering 11→12, 12→13 and 13→14 could run. The other eight name
  14→15 through 24→25 and need `15.json`–`24.json`, which do not exist and cannot be
  regenerated — `app/schemas/` holds 2–14, then 33, 34 and 36–46. Those eight have **never passed anywhere**; they were written against
  schemas that were already gone. They carry `@Ignore` naming the versions they want, so the
  job is green on what can run and the intent survives for whoever restores a schema. Do not
  read that as ordinary quarantine: an `@Ignore` normally hides a defect, and this one records
  missing data that no fix to the code can supply. The migrations a test can prove are those
  six plus 33→34 (MON-5's parenting plan), 34→35 (MON-13's region), 35→36 (MON-6b's contact
  windows) and every step from 36→37 to 45→46, which `36.json`–`46.json` make possible — this line once credited a 33→34 test to MON-5 before one existed; it was written in
  September 2026 from `33.json` and `34.json`. The last two each run 34→36 through both
  migrations, because **`35.json` does not exist**: the build exports only the current version, and v35 and v36 landed on the
  same branch before the Regenerate workflow ran, so 35 was never current there. A schema
  version that is skipped this way is a new gap of the CQ-1 kind; run Regenerate after each
  version bump, not after a batch of them.
  **(3) Device checks** (September 2026) run in the same job: every date picker in two UTC+ and
  two UTC− zones (`PickerDatesTest`, `LocalDatePickerDialogTest` — which is why every `LocalDate`
  picker opens `presentation/common/PickerDates.kt`'s `LocalDatePickerDialog`; don't give a screen
  its own copy of the millis conversion again), the per-app locale switch, the export's files and
  share intent, and a signed-in walk of the main screens with a basic accessibility sweep;
  `docs/DEVICE-CHECKLIST.md` marks what they cover **[CI]**. Three things to know before adding one.
  **A test that needs the app's graph starts it with `testing/KoinTestRule`** as its outermost rule
  (`@get:Rule(order = 0)`, before the compose rule launches anything) and carries
  `@UsesFakeFirebase`: the rule starts Koin with `appModules` and then `instrumentedTestOverrides`
  (`androidTest/.../di/`: `fakeFirebaseModule`, `fakeInstallReferrerModule` and the test-only
  classes), whose definitions replace the app's of the same type, and stops it after the test — one
  graph per test, as Hilt built one component per test. The rule resolves what a field `@Inject`
  used to (`koinRule.get()`), and it stays on koin-android alone: koin-test carries kotlin-reflect,
  which the test APK must not (see the toolchain line). A test that launches `MainActivity` signs in
  through `androidTest`'s `testing/SignedInSession` —
  a stubbed `currentUser` on the mocked `FirebaseAuth`, a real Room row with onboarding done, the
  telemetry question answered "no", all undone in `@After` because the emulator's files outlive the
  test — and **pauses the Compose clock** (`testing/PausedClock.kt`): the splash and the list
  skeletons animate for as long as a screen waits on a Firestore that never answers, so with the
  clock running every `waitForIdle` times out. And the accessibility sweep is a semantics check
  (unnamed or sub-48 dp icon-only controls), not ATF: `enableAccessibilityChecks()` needs an
  artifact this build does not declare.
  What stops the gap growing is a **step in `ci.yml`**: `git status --porcelain -- app/schemas`
  after the build, failing when the build produced a schema nobody committed. It is deliberately
  *not* `DatabaseSchemaExportTest`, which this line used to credit and which cannot do it — KSP
  (Room) writes that directory during the build immediately before the test reads it, so the file it
  looks for has just been created whether or not it is in the repository.

  The **`e2e` job** ("Android — two parents on the Firebase emulators", September 2026) is the
  two-phone round a runner *can* do. `app/src/androidTest/java/com/coparently/app/e2e/` runs two
  parents in one process — each an `EmulatorParent`: a **named** `FirebaseApp` built from
  `FirebaseOptions` for the credential-free `demo-coplanly` project, its own in-memory Room, and
  the production data layer constructed by hand from the constructors the Koin graph calls (one
  process has one global Koin graph, and this needs two of everything). `tools/e2e/run-two-parent-tests.sh`
  wraps `firebase emulators:exec --only auth,firestore,functions,storage` around a Node smoke
  (`tools/e2e/pairing-smoke.js`, which pairs two accounts over REST in seconds and fails with a
  reason before an APK is installed) and `connectedDebugAndroidTest` filtered to that package with
  `-e coplanlyEmulatorHost 10.0.2.2`. What it proves, all against the real `firestore.rules` and
  the real `acceptPairingInvitation`: pairing on both phones (profiles, `families/{id}.slots`, the
  Room projection, one conversation); an event readable through the sync's own `array-contains`
  query, a private event absent from the server, a tombstone delivered as a tombstone; chat
  **across the date line** (UTC+14 and UTC−11) reaching unread, DELIVERED and READ on the right
  phones — **CQ-18's logic, closed as far as software can close it**; a shared expense that puts
  half the amount on the *other* parent's balance (the `splitBetween` class); and M-8's second
  family keeping its audience, `familyId` and announcement thread — the family reaching the
  inviter's phone through her own pairing listener since October 2026, where `MultiFamilyTest`
  used to copy the server's set into Room by hand (item 39) — and `MultiFamilyRecordsTest` pinning
  the cross-family leak of item 38: a child and a pet of the first family keep its audience, and
  are marked synced, after a switch to the second and a sync, and the second family's parent is
  refused both. Since September 2026 also
  **files** (`TwoParentAttachmentsTest`, Storage emulator and the real `storage.rules`): a chat
  attachment stays off the server while its upload fails and arrives after the outbox retry, the
  co-parent's download matches its bytes, a stranger's is refused, and a vault document opens for
  the co-parent, who cannot delete it, while the uploader's delete is a tombstone. And **record
  photos** (`TwoParentRecordPhotosTest`, L-4): all five kinds under the family's path, the
  co-parent's digest-checked download, a stranger refused, either parent deleting, no overwrite,
  and a photo taken before pairing moved into the family by the real `onFamilyCreated`. Each
  `EmulatorParent` has `files`, `cache`, `no_backup` and preference names of its own
  (`PhoneDirectories`) — shared, Bob would "open" Alice's file from her leftover copy, and two
  `EncryptedPreferences` over one file overwrite each other (SEC-5). **A phone's named `FirebaseApp` is never
  deleted** (`EmulatorParent.close` terminates its Firestore instead): Firebase Auth 24.2 keeps the
  first app that called `useEmulator` in a static cache, so a deleted one failed every later test
  with "FirebaseApp was deleted" (72 of 73 on the first run with BoM 34.18). And **one parent on screen**
  (`OneParentOnScreenTest`): `MainActivity` as Alice, signed up on the Auth emulator and paired
  with Bob through the callable — Bob's event is drawn on her Home after one
  `SyncService.performFullSync()` (the call `SyncWorker` makes), his message in her thread, and
  what she types into the real composer reaches his phone. It starts `ChatMirror` itself, because
  `KoinTestApplication` (`HiltTestApplication` before MON-24 phase 2) never runs
  `CoPlanlyApplication.onCreate`. Its setup is the abstract
  `AliceOnScreenTest`, which two more classes share: `OnScreenAgreementsTest` (Bob's change request
  reaching Home's requests pop-up and accepted from the inbox — the calendar drew a banner for it
  until calendar K1; his custody proposal, day swaps and a
  seasonal layer popping up on Home and answered there, the layer then naming him in today's
  month-cell description) and `OnScreenFamiliesTest` (a third parent's family reaching Alice's
  open phone with no sync run by hand and without taking over the screen, her message dotting the
  family switcher, the switch making the new-event form name her rather than Bob and bringing her
  thread onto the Chat tab). They find everything through the
  app's own string resources and content descriptions — no test tag was added for them — with
  the Compose clock paused and every wait bounded. Five things not to undo.
  **No `google-services.json`** here either, for the reason given above. **The tests skip
  themselves without the host argument**, so the `instrumented` job runs them as skipped and
  keeps `fakeFirebaseModule`'s mocks for everything else — and the `e2e` job fails on any skip, so the
  same switch cannot turn it green by running nothing. **Cleartext to `10.0.2.2` and `127.0.0.1`
  is allowed in `app/src/debug/res/xml/network_security_config.xml`, debug only**: Auth and
  Functions reach their emulators over plain HTTP through the platform stack, and an
  `androidTest` manifest cannot carry the exception because instrumentation runs under the
  *app's* policy. **Two JDKs**: the emulators take 21 through `FIREBASE_JAVA_HOME`, Gradle stays
  on 17 through `JAVA_HOME`. And the job is gated on its own `changes` output, `e2e`, which unlike
  `android` stays true for `functions/` and rules changes — it is the one job that runs the
  callable and the rules together. It found two defects on its first local run, both fixed in the
  same branch: `admin.firestore.FieldValue` is `undefined` under the Functions emulator's proxy
  (so `functions/index.js` now imports `FieldValue`/`Timestamp` from `firebase-admin/firestore`),
  and `EventDocument` threw on the `""` `toFirestoreMap()` writes for a missing end time, so the
  co-parent's sync skipped every event without one. **What it cannot do** stays on the device
  checklist: real FCM delivery (no emulator exists for it — the queue document is written, the
  push is not sent), two screens at once (Bob's side is the data layer), a file opened in a viewer
  app, and the push from another family switching families on tap (M-8).

  **A feature that works between two phones ships with its two-parent test** (September 2026).
  `tools/check-e2e-coverage.js` (run in `invariants`) discovers every shared surface from the
  sources that define it — each top-level `match` in `firestore.rules`, each prefix in
  `storage.rules`, each push type in `PushPayload.kt`, each callable and HTTPS function exported
  from `functions/index.js` — and fails unless `tools/e2e/coverage.json` names, for each one, a
  test in `app/src/androidTest/.../e2e/` (`"Class"` or `"Class#method"`, checked to exist) or an
  `exempt` reason. So a new collection, bucket path, push type or callable turns CI red until a
  test covers it; an entry naming a test that was renamed away turns it red too. Three things not
  to do. **Don't exempt what a test could run** — an exemption is for what no two-phone run can
  reach (Google OAuth, a type nothing produces any more), and its reason is read in review. **Don't
  cover a push by asserting a count alone**: read it back from `notification_queue` addressed to
  the right parent (`EmulatorEnvironment.awaitQueuedPush`, `EmulatorParent.queuedFor`), because
  the queue is exactly what the rules and the four-way agreement of item 15 decide. And **name the
  `checklist` sections** a test's mechanism covers (`"checklist": ["5.5"]`): the PR comment's
  manual plan then tells the tester the mechanism already ran and only what is drawn, the push
  and the real network are left — which is the point of the whole map.

  The **`upgrade` job** ("Android — upgrade over main", September 2026) is `docs/DEVICE-CHECKLIST.md`
  §2.1's install-over, for one release step, on the API 30 AVD. It builds the **base build** —
  the PR's base commit, or on `main` the commit before the push (`github.event.before`) — in a
  second checkout (`upgrade-base/`) and this branch's app and test APKs in the same job, so both
  are signed by the one `~/.android/debug.keystore` (`tools/upgrade/run-upgrade-test.sh` compares
  the three certificates with `apksigner` before installing anything). Then: install the base
  app and the test APK fresh; `am instrument` `upgrade/UpgradeSeedTest`, which runs **in the base
  build's process** and writes the real `coparently_database` through `buildCoPlanlyDatabase`
  (rows in eight tables, by SQL) and the real sealed preference store (a refresh token, settings,
  the telemetry answer), and leaves a marker; `adb install -r` this branch's app, keeping the
  data; `am instrument` `upgrade/UpgradeVerifyTest`, which opens the database through this build
  and asserts the passphrase was **recovered, not re-minted** (the wrapped value unchanged), the
  schema is the newest exported one with Room's identity hash, every row reads back (by SQL and
  through the DAOs), the file is still ciphertext, `lastUpdateTime` moved while
  `firstInstallTime` did not, and the preferences and consent answer survived. Four things not to
  undo. **The seed runs against the base build's classes**, so it calls only the signatures
  `UpgradeFixture`'s KDoc lists and writes rows by SQL adapted to `PRAGMA table_info`, never
  through a DAO: an entity's constructor changes with every added column, which is exactly the
  pull request this job is for. A PR that changes a listed signature fails the seed with
  `NoSuchMethodError` — adapt the fixture (reflection, or SQL) until the change is on the base.
  `buildCoPlanlyDatabase` is one of them, which is why `di/DatabaseBuilder.kt` keeps the JVM class
  name it had as `DatabaseModule.kt` (`@file:JvmName("DatabaseModuleKt")`) — in `shared-data`'s
  `androidMain` since MON-24 phase 2, with the same package and signature, and with
  `coPlanlyDatabaseBuilder` beside it for a test that adds to the production path — and why the test
  application (`KoinTestApplication`) must not touch Koin: the seed runs it in a base build that may
  have none.
  **Both classes skip themselves without `-e coplanlyUpgradePhase seed|verify`**, which is what
  keeps them — they write the real database and preference store — out of the `instrumented`
  job; the seed also refuses to run over an existing database. **A skip is a failure here**:
  `am instrument` prints "OK (1 test)" for one, so `tools/upgrade/instrument-results.js` (tested
  in `invariants`) judges each phase from the raw per-test status codes and writes the JUnit XML
  the check run and the PR comment read, with a skip as a failure. And **the status file decides
  the job**, as in the other emulator jobs. **What it cannot prove**: an upgrade from a build older
  than the base (a longer migration chain — `CoPlanlyDatabaseMigrationTest`'s job, as far as
  schemas exist), SEC-2's plaintext → encrypted conversion of an install older than SQLCipher (the
  base already encrypts, so this is encrypted → encrypted), a reboot, and a real phone's
  hardware-backed Keystore — those stay on the device checklist. **The job also runs the base
  build's `WireContractTest` over this branch's `wire/current/`** (item 5 of "Things that are easy
  to get wrong"), after the base's APK and before the emulator: skipped with a notice while the base
  predates that class or when the fixtures are unchanged, `continue-on-error` so the install-over
  still runs, and failed at the end by its own step. It costs the base's unit-test compile, and only
  on a wire-format change — `app/src/test/resources/wire/current/` is one of the job's inputs.

  **A second workflow file exists and is not part of CI**: `.github/workflows/regenerate.yml` runs
  `detektBaseline` and exports the Room schema (`:shared-data:kspAndroidMain --rerun`, where
  Room's processor runs since MON-24 phase 2), then commits both back to the branch it ran on
  (rebasing onto the branch head first, so a push made while it ran does not lose its work; the
  bot's commit starts no CI run, so the next human push is what verifies it).
  It exists because those are the two artefacts only a machine with an Android SDK can produce,
  and it is **manual on purpose** — regenerating a baseline accepts every violation that exists
  at that moment. Trigger it with `workflow_dispatch` from `main`, or, on a branch that has not
  merged, by touching `.github/regenerate-request`.

  **A third, also not CI: the UI tour** (`.github/workflows/ui-tour.yml`, September 2026) — full
  device screenshots of every main screen of the real app, for a design review by someone without
  a phone. `e2e/UiTourTest` and `UiTourOnboardingTest` are `AliceOnScreenTest`s that assert
  nothing: `UiTourSeed` fills both phones with a realistic family through the production
  repositories (custody with contact windows and a seasonal layer, Emma, Leo and Max, events,
  expenses in two currencies, plan, chat, a vault document, Bob's pending swap and
  request) — what the family *wrote* in the variant's language (`UiTourContent`, one table per
  app language, English for any other; the names Alice, Bob, Emma, Leo and Max never change,
  because the screenshots double as store images), `UiTourDriver` walks the app's own navigation by string resource, and `UiTourCamera`
  saves `UiAutomation.takeScreenshot()` PNGs plus a `manifest.json` in which a screen it could not
  reach is **skipped with its reason, never a failure**. `tools/ui-tour/run-ui-tour.sh` runs them
  with `am instrument` (not Gradle, which uninstalls the app and its files) once per variant on an API
  30 Pixel 6 emulator (a `variants:` line in `.github/ui-tour-request` replaces the default four,
  e.g. every language for a translation review) — `light-en-100`, `dark-en-100`, `light-ru-130`, the device's font scale set
  between runs, and `light-en-100-wide` on a 1280 × 800 dp display (`wm size`/`wm density`, a
  tablet held sideways: the rail and the detail screens' width cap) — and `tools/ui-tour/gallery.js`
  writes the side-by-side `index.html`. The workflow
  force-pushes one fresh commit to `ui-tour/<branch, "/" → "-">` (and uploads the `ui-tour`
  artifact); it never writes to the branch it ran for. Trigger it with `workflow_dispatch`, or by
  touching `.github/ui-tour-request` on any branch — a change to that file, the workflow or
  `tools/ui-tour/` alone runs no CI job (`tools/ci-changes.js`). Two things to keep: the tour
  needs `-e coplanlyUiTour true` on top of the emulator host (`EmulatorEnvironment.assumeUiTour`),
  and `tools/e2e/run-two-parent-tests.sh` excludes its classes by name — skipped, they would fail
  the `e2e` job's no-skip check. A new screen gets a `camera.shot` in the tour. It never fails on a
  screen: a step that throws inside a shot skips that shot, and one that throws *between* shots
  skips the rest of its section as `section_<name>`, with the reason, and the tour goes on. The
  script hides system error dialogs and stops the launcher before each variant, because a launcher
  that stopped answering while the emulator booted once held the window focus for a whole run, and
  every Back the tour pressed waited on it (week 5's tour stopped at its third screen).

  Still run the build locally before pushing — CI is a backstop, not a substitute.
  After switching branches, prefer `clean` — stale KSP generated sources from another branch cause
  errors (with Hilt, before MON-24 phase 2, "Could not find class file for '…Application'").
- **The `r8-runtime` job runs the minified app** ("Android — minified build at runtime (R8)",
  REL-7, September 2026). `release` and the mapping check prove R8 ran and kept the field names a
  rule names; neither sees R8 full mode's runtime failures — a generated serializer or a generic
  signature stripped (under Gson, a `TypeToken` whose signature was stripped made Gson throw), a
  constructor or member removed, a class merged — nor that the JSON the app writes reads back. The `r8Test` build type (`app/build.gradle.kts`) is `initWith(release)`: the same
  proguard files plus `app/proguard-r8test.pro`, which keeps **only** the probe's entry point;
  non-debuggable (AGP runs R8 in a weaker debug mode for a debuggable build), signed with the debug
  key, telemetry flags off, no `applicationIdSuffix` (so a local `google-services.json` still
  matches). Its own source set, `app/src/r8Test/`, adds `R8ProbeInstrumentation`, a
  **self-targeting `<instrumentation>`**: `am instrument` starts it inside the minified process, it
  skips `Application.onCreate` (whose Koin graph needs a default FirebaseApp, which CI has no
  `google-services.json` for — and must not get one), and `R8JsonProbe` (`R8GsonProbe` until
  MON-24, with the same cases) builds the production
  classes by hand the way the e2e parents do: a child and a pet through `ChildInfoRepositoryImpl`/
  `PetRepositoryImpl` into an in-memory Room, signed out on a named `demo-coplanly` FirebaseApp, then
  the stored JSON columns and the repositories' own read-back; `DayOverrideJson`; the event draft
  through `StoredJson` as `EventViewModel` saves it; the chat and revision mappers; `Converters`.
  The calendar's `@Key` models had a case while google-http-client parsed them with its own Gson;
  it left in MON-24 phase 2, and the import now reads Google's JSON by hand on Ktor; `HttpImportProbe`
  runs both imports' clients and parsers (a recorded `events.list` page, a Bakaláři sign-in and
  events) through the whole minified Ktor pipeline on an in-memory engine. `FirestoreWriteProbe`
  (MON-24 phase 2, Task 8a) encodes a Firestore write through `GitLiveFirestoreClient` and GitLive's
  own encoder, whose serializer lookup for its `FieldValue` and `Timestamp` is reflection R8 could
  cut, and checks the map the SDK would receive, value by value ("Firestore write values through
  GitLiveFirestoreClient and the GitLive encoder"); the `r8Test` build type alone puts GitLive's
  `firebase-common-internal` on its compile path for it. `tools/check-r8-probe.js` requires those
  three cases (the two imports' and the Firestore write's) as it requires every stored model.
  `tools/run-r8-probe.sh` installs and runs it on API 30; `tools/check-r8-probe.js`
  fails, one `::error::` each, on a key that is not the source field name (`bloodType`, never `a`),
  a value that does not read back equal, a probe that did not finish, and a stored model
  `check-invariants.js` discovers with no case — and `invariants` already refuses that last one
  (check 5), so **a new `@Serializable` model arrives with a probe case**: name its fully-qualified
  type as a string literal in `R8JsonProbe` (a literal, because R8 renames the classes the report
  is about).
  Four things to know. **Never add an app keep rule to `proguard-r8test.pro`** — the probe would
  pass on a class the shipped build still breaks. **It is not byte-identical to `release`**: the
  probe adds callers, so R8 may inline differently; what it decides by rule (names, signatures) is
  the same, and that is what is checked. **It never reaches Firestore** — the documents' keys and a
  second phone reading them stay `docs/DEVICE-CHECKLIST.md` §4.1, argued for by the probe only as
  far as `toFirestoreMap()`'s medical profile is the same `StoredJson` text as the Room column it
  checks.
  And it is gated on `changes`' `r8runtime` (Android changes outside screens, resources and tests,
  plus the build, rules, workflow and the probe); `main` always runs it.
- **The shared modules have two jobs of their own** (MON-24, November 2026), both gated on
  `changes`' `shared` output: `shared/**`, `shared-data/**` and `shared-ui/**`, the root and module
  build files and the workflow — and a path in `shared/` or `shared-data/` is also an Android path
  for every other output, treated as the build is (every Android job, every emulator leg), because
  the app compiles both. A `shared-ui/` string (`composeResources/`), screen (`presentation/`) or
  test is decided as the app path it stands for (`res/`, `presentation/`, the unit tests:
  `asAppPath` in `tools/ci-changes.js`), so a string-only change still skips e2e, the upgrade job
  and the R8 probe; the rest of `shared-ui/` is the build.
  **`shared`** (Linux) runs, for `:shared` and `:shared-data` (phase 2's data layer) alike,
  `testAndroidHostTest` (check run "Shared tests (JVM)"; the Android KMP library target's JVM
  tests since AGP 9, MON-24 phase 2, Task 13: the `androidHostTest` source set with commonTest,
  which were `androidUnitTest` and `testDebugUnitTest` under `com.android.library`),
  `compileKotlinIosSimulatorArm64`,
  the iOS klib, which Kotlin cross-compiles on Linux without a flag since 2.2.20 — so commonMain
  that does not compile for iOS fails on every pull request, Mac or no Mac — and
  `compileTestKotlinIosSimulatorArm64`, the same for commonTest; before them it deletes the
  current version's schema, reruns Room's iOS processor alone
  (`:shared-data:kspKotlinIosSimulatorArm64 --rerun`) and fails, as `build-test` now does for
  Android (`:shared-data:kspAndroidMain --rerun`, after the same deletion), when the file
  was not written again or differs from the committed one — a clean `git status` alone cannot tell
  "identical" from "never written". **A backticked test name
  in commonTest may not contain a comma or parentheses**: the JVM accepts them and Kotlin/Native
  refuses them (`Name contains illegal characters`), so write "a - b", not "a, b". `build-test` runs the
  same tests once more (`testAndroidHostTest` beside `testDebugUnitTest`, which now names the app's
  alone), because Kover is meant to merge `:shared`, `:shared-data` and `:shared-ui` into the
  app's coverage report (the `unit` variant; since AGP 9 it counts the app alone, below). `shared` also runs `:shared-ui:testAndroidHostTest` — the theme's JVM tests,
  which moved with it to `shared-ui/src/androidHostTest/` (slice 9b), and the moved ViewModels' and
  shared state's (Task 10, commonTest and `androidHostTest`) — and compiles
  `:shared-ui:compileKotlinIosSimulatorArm64`, its iOS klib with `Res`, the theme, the common
  components and the ViewModels, and `compileTestKotlinIosSimulatorArm64`, its commonTest (run on
  the simulator since MON-24 phase 3, Task 5, by the `shared-ios` job, whose test executable links the
  Firebase frameworks `shared-data`'s pods build, `gatherFirebaseFrameworksForTests` in
  `shared-ui/build.gradle.kts`); the strings' parity tests run in the app, in `build-test`. **`shared-ios`** ("Shared and iPhone tests on the simulator (macOS)") runs `:shared:iosSimulatorArm64Test`,
  `:push-wording:iosSimulatorArm64Test` and `:shared-ui:linkDebugFrameworkIosSimulatorArm64` (the
  iPhone app's one framework, `Shared`, static, exporting `:shared` and `:shared-data`, which make
  none of their own since Task 9)
  (check run "Shared tests (iOS simulator)", `require_tests`), and **since 23 November 2026 the
  iPhone tests on the emulators** that were the `ios-app` job's: `:shared-data:iosSimulatorArm64Test`
  and `:shared-ui:iosSimulatorArm64Test` on a simulator it boots (`COPLANLY_SIMULATOR_UDID`, so
  the Keychain tests run; check run "iPhone tests on the emulators", `require_tests`), on Firebase
  emulators, with the write gate: `IosWriteGateTest` writes every kind of shared record through
  the iPhone data layer and `tools/ios/check-ios-writes.js` reads each back from the Firestore
  emulator and compares its keys and types with what Android writes; a step fails the job if any
  emulator test skipped itself or the write gate did not report that it ran. One job rather than
  two, because each built the pods and ran `:shared-data`'s tests, and because the free plan runs
  five macOS jobs at once and a job waiting for a runner spends its own time limit (an iPhone tour
  was cancelled that way before its first step). It runs on a **GitHub-hosted** `macos-latest`
  runner, gated on the iPhone jobs' `ios` (which includes `shared`) and, on a draft, on the
  `full-ci` label (owner decisions, 1 and 23 November 2026). The repository is
  public, so macOS runners are free, and a fork's code runs on GitHub's machine, never on anybody's
  own. It replaced a self-hosted job on the owner's Mac before that job ever ran; don't bring a
  self-hosted runner back for this without reading `docs/IOS-RUNNER.md`, which keeps the setup and
  its security boundary as the fallback (a fork's pull request runs its own copy of `ci.yml`, so
  only the repository's "Require approval for all external contributors" setting protects a
  self-hosted machine). **It builds the Firebase iOS pods** (MON-24 phase 2, Task 8a):
  `:shared-data` links Firebase iOS 11.8.0 through the Kotlin CocoaPods plugin with `linkOnly`
  (GitLive's klibs carry the bindings), so the job installs CocoaPods when the image has none, and
  its own step, "Build the Firebase pods and link the iOS test executable", is where `pod install`
  and `xcodebuild` build them — about 20 minutes cold. Their cache (CocoaPods' caches, the plugin's
  synthetic project under `shared-data/build/cocoapods` and Xcode's derived data) is keyed on the
  Xcode version and on the three lines of `shared-data/build.gradle.kts` that decide the pods
  (`firebaseIosVersion`, `ios.deploymentTarget`, the pod list), with prefix `restore-keys`, and is
  saved only when that step succeeded, so a run that stopped before the pods never saves a cache
  without them. **On the exact key the pods are linked as the cache holds them**
  (`-Pcoplanly.prebuiltPods=true`, which disables the plugin's `podGen`, `podInstall`,
  `podSetupBuild`, `podBuild` and `podImport` tasks; `shared-ios` passes it only when
  `cache-hit` is true): the plugin ran `pod install` again first, which rewrote the Pods project, and
  `xcodebuild` compiled FirebaseFirestoreInternal from source on every run, 22 minutes here and 33
  in the iPhone job, although the cache held it. Never pass it on a near miss: the pods restored by
  a prefix may be another spec's. `:shared:detekt`, `:shared-data:detekt` and `:shared-ui:detekt` run in the `detekt`
  job against the app's config and the app's baseline file — one baseline for every module, which
  `:app:detektBaseline` writes because it also reads `shared/src`, `shared-data/src` and
  `shared-ui/src` (the other
  modules' `detektBaseline` is disabled: detekt's baseline task replaces the file's findings with
  its own run's, so a second writer would erase the first's).
- **Four jobs build and run the iPhone app** (MON-24 phase 3, November 2026; split out of one
  `ios-app` job on 23 November 2026, its emulator tests joining `shared-ios`, which ran them one after another for about 2 h 20 min). All
  are gated on `changes`' `ios` output: whatever runs `shared`, any path under `iosApp/`, the write
  gate's inputs (`tools/ios/`, `wire/current/`, `firestore.rules`, `functions/`,
  `tools/e2e/pairing-smoke.js`), and any path `NON_IOS` does not name, as an unfamiliar path runs
  every job (part B, Task 12); and **on a draft only with the `full-ci` label** (`emulators`, as the
  Android emulator jobs and `shared-ios`). Each uses a GitHub-hosted `macos-latest` runner, the
  image's Xcode (26.6 in November 2026, above the 26.4 Kotlin 2.4.21 names; Kotlin warns and it
  works) and a simulator `iosApp/scripts/simulator.sh pick` chooses at run time (an "iPhone 16" if
  the image has one, else the first iPhone on the newest iOS: an iPhone 17 Pro on iOS 26.5 so far).
  None gets a secret, and CI never has a `GoogleService-Info.plist`, so none offers Google or
  reaches the real project.
  - **`ios-build`** ("iPhone app — build and launch (macOS)") generates the project with XcodeGen,
    builds the app and its UI tests (`build-for-testing`) and hands the build products to the jobs
    after it as one tarred artifact, `ios-products` (`upload-artifact` keeps no executable bit). Its
    Swift package cache is restored and saved apart, so a red run still keeps what it resolved. It
    launches nothing since 24 November 2026: the launch check is `ios-shell`'s first step.
  - **Every UI test job starts its simulator booting right after the checkout** ("Start booting a
    simulator": `simulator.sh pick`, then `simctl boot`, which only starts it), so the 4 to 5
    minutes a cold boot takes on a hosted runner pass while the job sets up, and then **runs the
    app once before its tests** (`simulator.sh launch`): on a cold simulator XCUITest took 82 s to
    set up and the walk's first tap on a field took no focus. `ShellUITests.type` also taps a
    field again until it holds the focus. `shared-ios` starts its simulator the same way.
  - The iPhone tests on the emulators and the write gate run in **`shared-ios`** (above), which
    needs no app build and starts at once.
  - **`ios-shell`**, after `ios-build`: first the launch check `ios-build` ran until 24 November
    2026 (`simulator.sh launch` installs the app, launches it and fails unless it still runs 20
    seconds later; artifact `ios-launch`), then, on fresh emulators, seeds a paired family
    (`tools/ios/seed-shell-family.js`) and runs the XCUITest walk of the native shell
    (`iosApp/CoPlanlyUITests/`: the tabs, Family → Expenses → the Add expense sheet, a back swipe
    completed and one let go of, a tab tap popping two screens, a dirty sheet swiped down asking
    "Discard changes?", sign-out to fresh tabs; artifact `ios-shell`) and, on a family seeded for
    it and **a fresh install of the app** (`simulator.sh push-test` reinstalls it first, so a walk
    that stopped before its sign-out cannot leave its account signed in under the push test), the
    push test (`PushUITests`, phase 4 part C: `simctl push` with the server's neutral alert, the
    banners read back, one for another uid never worded, a chat push tapped into its thread; **the
    simulator does not run the Notification Service Extension for a `simctl push`**, so the banners
    read the server's alert and the extension's wording is held by `:push-wording`'s simulator tests
    and device check §3.43, and its logged memory, `COPLANLY_NSE_MEMORY`, would fail the step above
    20 MB but is never logged there).
  - **`ios-tour`** and **`ios-tour-appearance`**, after `ios-build`, **only when `changes`'
    `ios_tour` is true**: on `main` and a manual run, and on a pull request whose diff reaches what
    they draw — `:shared-ui`'s `composeResources/`, its `presentation/` and `ios/` Kotlin in a main
    source set, `iosApp/` but the push test, the tour's seed and crash filter, or the build
    (`IOS_TOUR_INPUTS` in `tools/ci-changes.js`). **This reverses "on every run"** (owner decision,
    23 November 2026): a data, domain, wording, server, Android or test change skips them, and the
    owner check reads the tours of a branch that changes the screens, and those of `main`. Each is
    on a family of its own: `ShellUITests.testTour` (a screenshot per destination it reaches and a
    reason for each it skips, with the `tour-crashed` marker), **in two halves on two runners**
    since 24 November 2026 (`ios-tour`'s matrix `part: [1, 2]`, artifacts `ios-tour-1-of-2` and
    `ios-tour-2-of-2`; `COPLANLY_TOUR_SHARD` deals the visits out in turn and each half signs in
    itself, a visit of the other half being an "in another part of the tour" line), and
    `testTourAppearance` (part D, artifact `ios-tour-appearance`, a folder per variant). Each step
    is `continue-on-error` with its own limit, and only a crash or a failed launch fails the job,
    at its end, through the `tour-crashed` marker `simulator.sh` writes for testTour's own two
    failure texts; a timeout or a failed seed is a notice.
- **The `web` job tests what a court and an iPhone see** ("Web — verification page and calendar
  feed", September 2026; check run "Web — verify page and ICS", artefact `junit-web`). `web-tests/`
  is its own small package (Playwright and Mozilla's `ical.js`), deliberately **not** under `web/`,
  which `firebase.json` hosts whole, and not in `functions/`, whose dependencies ship.
  `web-tests/run-with-emulators.sh` starts Auth, Firestore and Functions with `firebase
  emulators:exec` from `firestore-tests/`' pinned CLI (JDK 21 through `FIREBASE_JAVA_HOME`, as the
  `e2e` job does, but no Android emulator) and runs one Playwright suite with a JUnit reporter.
  `verify-page.spec.js` serves `web/` from loopback and drives `web/verify/` in Chromium: receipts
  reserved and registered through the real callables in the order `ExportViewModel` uses, then the
  exported file (match, with time, period, format, size), a one-byte-tampered copy (no match), the
  file against another record ID, the ID as people retype it, an unknown ID and a bare reservation
  (not found), Czech and English, 375 px with no sideways scroll, and — on every answer — no uid,
  `familyId`, e-mail or name on the page or in the response, and nothing but the fingerprint in the
  request. `pair-page.spec.js` drives `web/pair/` (item 37) through `firebase.json`'s own rewrite
  and headers, which `support/static-server.js` reads: the code from the address, the Android
  `intent:` link, the iPhone and computer notes, a bad link, five languages, no request leaving the
  page and no name on it. `home-page.spec.js` drives the site's home page (Legal item 10): no
  request, indexable, the Calendar section and Google's Limited Use wording, every link resolving,
  the same English with and without JavaScript, five complete languages. `calendar-feed.spec.js` validates `.ics` as a client would, not as `calendar-feed.js`
  intends: `buildFeed` in all five languages and the real `calendarFeed` endpoint behind a link
  `createCalendarFeed` minted, through `ical.js` plus our own octet-level RFC 5545 check (CRLF,
  75-octet folds never inside a UTF-8 character, TEXT escaping, required properties, DTEND after
  DTSTART, UNTIL floating like its DTSTART, UIDs unique and stable, titles round-tripping), and a
  test that breaks each rule once so a pass means something. Four things not to undo. **The page
  reaches the emulator only through `?functions=`, which it honours only when it is itself served
  from a loopback address and the value names one too** — a hosted copy ignores it (a test serves
  the file under an https origin to prove it), so no link can redirect a verifier's fingerprint;
  don't widen it to "any origin" or read it from anywhere else. **Every test blocks
  `*.cloudfunctions.net` at the browser**, so nothing reaches production.
  **`COPLANLY_REQUIRE_EMULATORS=1`** (CI) fails an emulator test that would otherwise skip — the job
  cannot pass by running only the stubbed half. And **one worker, no retries**: `verifyExport`
  allows 30 lookups per address per ten minutes per instance, and the suite makes about ten. Gated
  on `changes`' `web` (everything but docs and the Android app and its build). Behind a proxy that
  ignores `NO_PROXY` for loopback the Functions emulator cannot register its Firestore triggers
  ("Unable to parse JSON") — unset the proxy variables for the run; nothing in it needs the network.
- **The `screenshots` job is how UI is reviewed without a phone** (September 2026). Roborazzi on
  Robolectric's native graphics renders the tests in `app/src/test/java/com/coparently/app/
  screenshots/` — Home's cards (the Requests block with its action cards, the Details sheet, the Money card in
  each settle-up state), the month grid with every `DayCellFills` layer, the calendar header, its
  legend sheet and banners, the day-swap bar and review sheet, a Settings group, `EmptyState`, `ErrorState`, `InlineBanner`, `StickyActionBar`, the
  offline banner, the Expenses summary header and its collapsed line, a chat thread, the event
  preview body, the consent screen, the family switcher chip, the "My colour" picker, the requests
  inbox's cards, mini month and history, and the family-friend comparison, invite sheet, agenda day
  and event details — over a variant matrix of theme,
  the five languages, 1.0×/1.5×/2.0× font scale (2.0× in German only, added after the October 2026
  audit found money cut off at sizes the matrix never rendered) and the default vs a purple/orange
  parent palette (`ScreenshotVariants`: ten variants for text-heavy components, four for the rest,
  and high contrast in both themes for the month grid, a Settings group and a banner
  (`ContrastScreenshots`, design item 17)). The count is whatever the committed baselines hold: it was
  470 before the November 2026 Home Requests, Money and calendar K1 work, whose re-recorded
  baselines change it, so read it off `app/src/test/screenshots/` rather than this line.
  The window is a phone's, 393 × 851 dp, so a component taller than that at 2.0× is cut at the
  window's bottom edge (a Settings group in German, the friend comparison); the screen itself scrolls.
  **To view:** open the run's `screenshots` artefact, unzip, open `index.html`
  (`tools/screenshot-gallery.js`, no dependencies, filters by component/language/theme/scale/
  palette/contrast). Locally: `./gradlew recordRoborazziDebug` writes into `app/src/test/screenshots/` — don't commit what a laptop records (below).
  Five things to know. **It verifies against committed baselines** in `app/src/test/screenshots/`
  (`roborazzi { outputDir }`, the one directory record writes and verify reads), and **only the
  Regenerate workflow records them** — on the same runner image and JDK, because Robolectric's
  native renderer is pixel-stable per platform and font set, not across them. The job runs
  `verifyRoborazziDebug` whenever that directory holds an image (falling back to record, with a
  notice, while it holds none) and fails when a screenshot differs from its baseline or has none.
  **Changing the UI on purpose — or adding a screenshot test — means running Regenerate on the
  branch** (touch `.github/regenerate-request`); the new baselines arrive as a bot commit whose PNG
  diff is the visible acceptance, which is why it stays manual like the detekt baseline. On a
  mismatch the `screenshot-diffs` artefact holds Roborazzi's `<variant>_compare.png` and
  `_actual.png` per component, the gallery marks those cards "changed", and the PR comment lists
  them (`screenshot-summary` → `tools/ci-report.js`). `ScreenshotMatrix.optionsFor` puts the compare
  output in a folder per component because Roborazzi writes the diff under the bare file name, and
  every component shares variant names — keep it. **A
  Roborazzi task runs only the screenshot package and `testDebugUnitTest` excludes it**
  (`roborazziRequested` in `app/build.gradle.kts`), so `build-test` stays fast and a rendering
  failure cannot redden it. **Robolectric runs SDK 34, not 36** (`SCREENSHOT_SDK`): 4.16.1
  supports 36 but only on JDK 21, and every job builds on 17. **Roborazzi is at 1.76.0**, built
  with Kotlin 2.3 (metadata 2.3.0) like every release since 1.61.0, so it needs this project's
  Kotlin 2.3 or later. Never take a Roborazzi built with a newer Kotlin than the project's, because
  the compiler reads metadata at most one minor version ahead. Upgrade the two together. And **a private composable a test needs becomes
  `internal`**, never public, while it is in the app (`HandoverHero`, `StatTiles` and `TimelineRow` were,
  until slice 11g),
  and a sheet's body is split out of the sheet (`EventPreviewContent`), because a
  `ModalBottomSheet` opens its own window that a node capture does not see. **Once it moves to
  `:shared-ui` (Task 11), what the app calls across the module boundary becomes public** — its
  tests and its own code alike — because `internal` stops at the module (slice 11a: `TwoPane`'s
  `TWO_PANE_MAX_WIDTH`, `WIDE_COLUMN_MAX_WIDTH` and `WideColumn`; slice 11b: `ChatThreadHeader` and
  `EventPreviewContent`, which the screenshots render, and `eventTimeLine`, which the app's main
  code calls from `FriendEventDetails`; slice 11c: `SwapDaysButton`, `DaySwapSelectionBar`,
  `DaySwapSheetContent` and its `SwapSheetOffer`/`SwapSheetActions`, `CustodyLegend`, which the
  screenshots render, and `DaySwapSheet`, `SwapSideGroup`, `isConsecutive` and `SwapMonths`, which
  the requests' screens call; slice 11d: `SchedulePreviewMonth`, which the screenshots render, and
  `CustodyPatternForm`, `CustodyPatternActions`, `createTempModel` and `custodyPreviewText`, which
  onboarding calls, then the inbox's `AwaitingEventCard`, `SupportRequestRow`,
  `ProfessionalRequestRow`, `PlanRequestRow`, `RequestHistoryGroup`, `CardClockBanner`, `CardClockChip`
  and `CardClockDetails`, which the screenshots and `RequestHistoryGroupTest` render, and
  `SwapDayAnswers`, `SwapOfferSides`, `SwapNoteQuote`, `sidesAsked`, `swapOfferHeading`,
  `swapAcceptLabel` and `swapDatesText`, which Home calls; slice 11e: `FamilyMoneyCard`, which the
  screenshots render, `splitSharesText`, `formatMoney` and `balanceCaption`, which Home calls, and
  the stickers' `roleOrNull` and `senderLine`, which `MyStickersScreen` calls, then the expenses'
  `CollapsedMonthSummary`, which the screenshots render, and `ReceiptScanEffect` with its
  `ReceiptScanFormState` and `ReceiptScanCallbacks`, which an androidTest drives; slice 11f:
`ParentColorPicker` and `CUSTOM_COLOUR`, which the screenshots and `ParentColorPickerTest` render
(`GridSwatch` is `internal` again, onboarding being in the module too), then `InvitationView`, which `InvitationViewTest` and the
screenshots render; slice 11g: Home's `HandoverHero`, `StatTiles` and `TimelineRow`, then
`FriendAgendaDay`, `FriendComparisonTable`, `FriendEventDetails` and `FriendInviteContent`, which the
screenshots render). Those made public for an app caller ("which Home calls", "which onboarding
calls", "which the requests' screens call", "which `MyStickersScreen` calls", `eventTimeLine` for
`FriendEventDetails`) have had no app caller since their callers moved to `:shared-ui` too, by the
end of Task 11; returning them to `internal` is carried to phase 3 (ROADMAP MON-24). A test that moves with its code to `:shared-ui` keeps `internal`
  reachable, as the calendar's ten pure tests do. The screenshot frame
  provides the platform capabilities as the app does (`ProvideAndroidPlatform`), so a moved screen
  that reads one renders as it does on a phone. Every fixture date is pinned (May 2026,
  `ScreenshotFixtures`) so an image does not change with the calendar — keep it that way, or the
  suite can never move to verify.
- **A pull request runs only the jobs its diff can affect** (September 2026). The `changes` job
  pipes `git diff --name-only` into `tools/ci-changes.js`, which decides ten outputs (the ninth, `ios`, gates the iPhone jobs, and the tenth, `ios_tour`, their two tours) and is tested
  by `tools/test/ci-changes.test.js` in `invariants`: docs/functions/rules only → no Android job;
  a screen-only change (`presentation/` outside `common/`, `res/`, `app/src/test/`) → no e2e
  (`common/` stays in because the e2e parents construct `ParentsSource`); nothing the screenshots
  render → no screenshots; and the **emulator matrix is API 30 alone** unless the diff reaches
  what API 26 and 16 KB exist for — `data/local/` (SQLCipher, Room; in the app or in any
  `shared-data` source set, `DATABASE_SOURCES`), the manifest, `androidTest/`,
  `src/debug/`, the emulator script — or the build; and the `upgrade` job runs when the diff reaches
  what stored data depends on (`data/local/`, `data/security/`, `di/DatabaseBuilder.kt` and
  `di/koin/DatabaseModule.kt`, the
  telemetry answer's form, `app/schemas/`, the manifest, its own tests and scripts, the
  `wire/current/` fixtures), the build, or
  any path the script does not know; and the `web` job runs on anything but docs and the Android
  app and its build — `web/`, `web-tests/`, `functions/`, `firebase.json`, `firestore-tests/`' lock
  file, the workflow, or an unfamiliar path; and the `shared` and `shared-ios` jobs run on
  `shared/**`, `shared-data/**`, the build files and the workflow, where a path in either module
  also counts as the build for every Android output (the app compiles both). A push to `main` always runs everything, which
  is the backstop for the legs a PR skipped; lint's NewApi check is the per-PR guard for a
  newer-API call. Three things not to get wrong. Every skip list is deliberately narrow — a path
  wrongly *on* one silently stops testing real changes, which is far worse than a path wrongly off
  it costing a few free runner minutes — so an unfamiliar path runs everything. The build files and
  `.github/workflows/**` run everything, because editing the workflow is exactly when you want the
  build it describes to run. And a gated-out job reports as *skipped*, which branch protection
  counts as passing; nothing is a required check today, so this is safe, but marking one required
  later means a PR merges on a skip rather than a build.
- **A draft pull request runs the emulator jobs only with the `full-ci` label** (1 November 2026,
  owner decision; the macOS jobs, `shared-ios` and the four iPhone jobs, joined them on 23 November
  2026). `instrumented`, `e2e`, `upgrade` and `r8-runtime` are the expensive jobs, so on
  a draft they are skipped on every push unless the pull request carries the label `full-ci`. They
  run as before once the pull request is ready for review, on a push to `main` and on a manual run.
  The `changes` job decides it from the event (`node tools/ci-changes.js --event`, tested in
  `tools/test/ci-changes.test.js`) and publishes it as its `emulators` output, which each of the four
  jobs ANDs with its own path gate; every other job is gated as before. Four things to know.
  **Labelling starts a run**: the `pull_request` trigger lists `opened`, `synchronize`, `reopened`,
  `labeled` and `ready_for_review`, so adding `full-ci`, or marking a draft ready, runs the jobs the
  last push skipped. **A label other than `full-ci` starts a run that does no work**: the run starts and
  publishes its job entries, but every one is skipped except `changes`, which takes a few seconds. `changes` prints every output false (`--none`),
  `invariants`, `functions` and `rules` (which do not depend on `changes`) carry `if: github.event.action
  != 'labeled' || github.event.label.name == 'full-ci'`, and `report` does not post, so an empty summary
  does not replace the real one. Those skipped entries can appear beside the real results in the
  checks list. Such a run has a concurrency group of its own (by run id), because in the
  pull request's group it would cancel the real run in progress; a `full-ci` or `ready_for_review`
  run shares the pull request's group and supersedes the run before it, and a later push supersedes
  it. Adding `full-ci` to a pull request that is already ready for review re-runs everything, which
  is harmless. **A skipped job reads as skipped** in the summary, and the summary adds "Emulator jobs skipped
  on a draft: add the `full-ci` label to run them" (`tools/ci-report.js`, fed by `changes`'
  `emulators_skipped_on_draft`). And **a skip is not a pass for the draft's merge**: nothing is a
  required check, but a pull request must not leave draft with the emulator legs never having run
  once; marking it ready is what runs them.
- **An emulator leg is decided by the tests' exit status, not by the emulator step** (September
  2026). The emulator repeatedly never exited after the action's `adb emu kill` with every test
  passed — on API 26 first, and on PR #102 on API 30 too, 9–11 minutes a leg, which made the legs
  the whole run's critical path. `tools/with-screen-recording.sh` writes the tests' status to
  `$STATUS_FILE`, then (with `STOP_EMULATOR=true`) stops the emulator itself through
  `tools/stop-emulator.sh` — synchronously: `adb emu kill`, wait, SIGKILL the qemu process, wait —
  where the earlier attempt was a *detached* `pkill` nothing waited for — and then SIGKILLs the
  emulator's `crashpad_handler`, which outlives it and holds the output pipe the action reads (on
  PR #103 the e2e job's emulator stopped at 09:27 and the action waited on that handler until the
  job's 50-minute limit). The `e2e` job has the same status file and backstop since. The step keeps
  `continue-on-error` and a 15-minute limit as the backstop (20 in `e2e`, whose APK build and 73 tests reached 15 on a slow runner in November 2026), and "The instrumented tests finished
  and passed" fails the job unless the status file exists and says 0. When the suite outgrows the
  limit that step says "did not finish" — raise the limit. **The APKs compile while the emulator
  boots** (`tools/ci-background-build.sh start` before the AVD restores, `wait` as the script's
  first line; a compile error still fails the leg through `$STATUS_FILE`), in `instrumented` and
  in `e2e`, which also restores the API 30 AVD snapshot (restore-only, so the two jobs never race
  to save it) and, like `rules`, caches the Firebase emulator jars.
  **A boot that dies before the script starts is booted again, once, cold** (October 2026). The
  cached API 30 snapshot sometimes comes up without its input service: `sys.boot_completed` reads 1
  at once, the action's own unlock (`adb shell input keyevent 82`) fails with "No service published
  for: input", and nothing runs — PR #130 lost the instrumented, e2e, R8 and upgrade jobs to it, the
  upgrade job twice in a row. Every emulator script now touches `$STARTED_FILE` first; when the step
  failed and that file is missing, a "Did … start?" step stops what is left of the emulator and the
  same step runs again with `-no-snapshot`, where boot completes only once every service is up. **And
  every emulator script first waits for the services it installs through**
  (`tools/wait-for-device-services.sh`: `package`, `activity`, `window`, `input` published and
  `pm path android` answering, up to 180 s) **before** it touches `$STARTED_FILE`: on 24 November
  2026 an API 35 leg read `boot_completed` without its package service, the APK install failed
  ("Can't find service: package") and no test ran, so an emulator whose services never answer now
  counts as one that never started and is booted again, cold. The
  check step reads whichever attempt ran last and leaves a notice when it was the second. Two things
  not to undo: **a test that started and then failed or hung is never retried** — that is a result,
  and "flake" is not a root cause — and the retry is a **cold** boot, because a second snapshot boot
  can die the same way. A cold boot can also leave a system dialog holding the window focus, and an
  Espresso Back then waits ten seconds for a focus that never returns (PR #138 lost two on-screen
  tests to it, and an API 35 instrumented leg lost `LocalDatePickerDialogTest` on 2 November 2026),
  so `tools/clear-system-dialogs.sh` hides error dialogs and stops the launcher before the tests —
  in the e2e script and in every `instrumented` leg — as the UI tour's script does.
  **Each emulator job frees disk space first** (`tools/ci-free-disk.sh`, the "Free disk space"
  step before the background build and "Enable KVM", November 2026): two jobs died with "No space left on device" while the
  SDK manager unpacked the emulator or a system image, before any test ran. It removes toolchains
  no job uses (.NET, Haskell, Swift, Boost, PowerShell, CodeQL and a few hosted runtimes) and
  never the Android SDK, a JDK, Node or the Gradle home.
- **The app ships a hand-written baseline profile** (`app/src/main/baseline-prof.txt`, week 8):
  package wildcards over the start path, installed by `profileinstaller` on a sideloaded or
  closed-test install. Recording one needs a Macrobenchmark module and a device per release, which
  these sessions do not have; when one is recorded it replaces this file. The `release` job runs
  `tools/check-baseline-profile.sh`, which fails when the app's rules stop reaching the merged
  profile or the APK stops carrying `assets/dexopt/baseline.prof` — libraries bring profiles of
  their own, so the file's presence alone would prove nothing.
- **Gradle's configuration cache is on** (`gradle.properties`). CI keeps it between runs only when
  the `GRADLE_ENCRYPTION_KEY` repository secret is set (`setup-gradle`'s `cache-encryption-key`);
  without it the cache still helps within a job. An incompatible plugin or script fails the build
  with a report — fix it rather than turning the cache off.
- **No Gradle invocation in CI passes `--no-daemon`** — `gradle/actions/setup-gradle` manages
  the daemon itself and asks you not to, and without one every invocation re-pays JVM and
  Kotlin-compiler startup. `org.gradle.caching=true` and a 4 GB heap live in
  `gradle.properties` and apply locally too; the build cache is local-only (there is no
  remote cache), so in CI it pays off on a re-run of the same branch, where `setup-gradle`'s
  per-job cache of `~/.gradle/caches` carries the previous run's task outputs forward.
- **A CI result is meant to be read without opening a log** (September 2026). Three layers:
  - **Check runs.** Each test job publishes its JUnit XML through
    `mikepenz/action-junit-report@v6` as its own check run — "Unit tests (JVM)", "Instrumented
    tests (API n)", "Cloud Functions tests", "Firestore and Storage rules tests", "Web — verify
    page and ICS" (Playwright's own JUnit reporter) — with failures
    as annotations. Mocha writes JUnit through `tools/mocha-ci-reporter.js` (spec output *and*
    xunit, no dependency), enabled only in CI: `functions` passes `--reporter`, `firestore-tests`
    has a `test:ci` script. Plain `npm test` is unchanged. Those jobs carry
    `permissions: {contents: read, checks: write}`; naming one permission drops the rest to none,
    which is why `contents: read` is restated.
  - **The sticky PR comment.** The `report` job (`needs:` every other job, `if: always()`) runs
    `tools/ci-report.js`, which reads the `junit-*` and `coverage-report` artifacts and the run's
    jobs and artifacts through the API, and posts **one comment per PR, headed "CI summary",
    edited on every run** (`marocchino/sticky-pull-request-comment@v2`, header `ci-summary`):
    job → result, test counts per suite, failed tests with the first line of their message,
    Kover line coverage, artifact links, and the manual plan below. The same facts sit in an
    HTML comment as JSON (`<!-- ci-report-json … -->`) for an assistant reading the PR through
    the API. On a push to `main` it goes to the run's job summary only. It lists jobs from the
    API, so a new job appears without editing it — but **add a new job to `report`'s `needs`**,
    or its row can read "in progress". It needs `actions: read` and `pull-requests: write`, and
    never fails the run over the report.
  - **Manual checks this PR needs.** `tools/manual-test-plan.js` maps the PR's changed paths to
    sections of `docs/DEVICE-CHECKLIST.md` (the `RULES` table; unmapped app sources are listed,
    not dropped) and the comment includes it. `node --test tools/test/*.test.js` runs in
    `invariants` and fails when a rule names a section the checklist no longer has — renumbering
    the checklist means updating `RULES` in the same commit.

  **What testers download** (each linked from the comment, 14-day retention, GitHub login
  needed): `coplanly-debug-apk` from `build-test` — **a UI-only build**: CI has no
  `google-services.json` (and must not get one, see above), so sign-in and sync do not work in
  it; for full testing build locally with the file. `emulator-video-api<n>-<target>` from the
  `instrumented` legs that record — `tools/with-screen-recording.sh` records in 170 s segments around
  `connectedDebugAndroidTest`, keeps the tests' exit status, and cannot fail the job. **Only API 26
  records** (`record` in `tools/ci-changes.js`): on the API 30 image screenrecord's software
  encoder aborted `media.codec` and surfaceflinger followed, which Gradle reports as "System has
  crashed" mid-suite — the recorder had become the failure it was meant to explain.
  `coverage-report` — Kover (`org.jetbrains.kotlinx.kover` 0.9.9, `app/build.gradle.kts`, Room- and
  Compose-generated classes filtered out), written by `:app:koverXmlReportUnit`, a custom variant
  that joins the app's `debug` unit tests with each shared module's `jvm` one. **Since AGP 9 (MON-24
  phase 2, Task 13) the figure counts the app alone**: Kover 0.9.9 and 0.9.11 recognise AGP's
  Android KMP library by class names (`KotlinMultiplatformAndroidLibraryTargetImpl`, an
  `AndroidUnitTest` task) that AGP 9.3's target no longer matches, so the shared modules' `jvm`
  variants are empty (added with `optional = true`, so configuration never fails on it); before
  Task 13 the app's `debug` report merged all four. The wiring stays for a Kover that knows the
  target (ROADMAP MON-24's CI hygiene). Coverage is **visibility, not a gate**: there is no
  verification rule, and its step is the one place in `ci.yml` where `continue-on-error` is
  right, because failing to *report* a number must not turn a green build red. `screenshots` (the gallery:
  unzip, open `index.html`) and, on a failed verify, `screenshot-diffs`; the comment also carries a
  Screenshots section saying whether the run verified or only recorded, and which images no longer
  match.

## Hard project rules

- **Jetpack Compose only** — never add XML layouts.
- **The Android app is a thin shell** (MON-24 phase 2, Task 12): a screen, a composable component
  or a ViewModel goes in `:shared-ui`, never in `app/src/main/java/`, which keeps `MainActivity`
  calling `CoPlanlyApp`, the platform's Android halves, the widget and the previews.
  `ShellBoundaryTest` fails on anything else; its allow-list is short and says why for each file.
- **Stateless composables** — state lives in ViewModels (`StateFlow`), UI receives values
  and callbacks. Follow the existing `UiState` sealed-class pattern.
- **Koin** for all DI (Hilt until MON-24 phase 2). Modules live in
  `app/src/main/java/com/coparently/app/di/koin/` and are listed in `appModules` (`AppModules.kt`),
  which also includes `:shared-data`'s `dataModules` and `platformDataModule` and `:shared-ui`'s
  `uiModules` and `platformUiModule` (`shared-ui/.../di/koin/UiModules.kt`, MON-24 phase 2, Task 10:
  the shared state and every ViewModel — the last two, whose sign-ins run on an Android activity,
  since Task 11's slice 11f, behind the shell's `GoogleCalendarSignIn` and `CredentialSignIn` — one
  module per feature; a new ViewModel goes there);
  a class the graph builds is a `singleOf`/`factoryOf`/`viewModelOf`/`workerOf` there (a `single`
  for what is one per process, as a Hilt `@Singleton` was), an interface is bound with
  `single<I> { get<Impl>() }` in the module named after its feature, and a qualifier is
  `named("…")`. **Koin checks nothing at compile time**: `KoinGraphTest` runs `verify()` over every
  module, so a constructor parameter no definition provides fails the unit tests rather than a
  screen. A composable takes its ViewModel with `koinViewModel()` (`org.koin.compose.viewmodel`),
  keeping the caller's `ViewModelStoreOwner` (`ViewModelScopeTest`); `MainActivity` with
  `by viewModel()`, which resolves the same instance for the same owner.
- **minSdk = 26** — beware of newer `java.time` additions
  (e.g. `LocalDate.ofInstant` is API 34+; use `Instant.atZone(...).toLocalDate()`).
- **KDoc** on public classes/functions; code and comments in **English**.
- Material 3 components; theme tokens from `presentation/theme/`
  (`CoPlanlyColors`, `Typography`, `CoPlanlyShapes`, `CoPlanlyCorners`, `Spacing`, `IconSizes`,
  `dimensions()`).
- **The typeface is Onest** (`theme/Type.kt`, four static weights cut from the variable font; SIL
  OFL 1.1 in `third_party/fonts/onest/` and Settings → Data sources and licences). It replaced
  Poppins, which has no Cyrillic, so Russian and Ukrainian fell back to Roboto mid-line. Any
  replacement must cover Czech and German Latin, Russian and Ukrainian Cyrillic (і ї є ґ ʼ), ₴
  and №. Check that with fontTools against the file, not against a specimen page. The files are
  Compose Multiplatform resources in `shared-ui/src/commonMain/composeResources/font/` since MON-24
  phase 2 (they were `app/src/main/res/font/`), read with `Font(Res.font.…)`, so both apps draw
  the same ones; see "Where a `presentation/theme/…` … path lives". **On the iPhone only the
  wordmark is Onest** (MON-24 phase 3, part D): the text is SF Pro through `appFontFamily()`, and
  SF Pro covers the same five languages, ₴ and № (device check §3.41 asks for them on a phone).
- **Parent colours identify a person, not a role.** The app never shows the words "Mom" or
  "Dad": every parent label goes through `presentation/common/ParentLabels.kt` and renders
  that person's name. **One exception, by owner decision (October 2026): a sticker's own
  sentence** ("You are a great dad"), worded from the receiver's own answer,
  `users/{uid}.parentRole` (dad, mom or a neutral parent) — never from the slot, the name or the
  colour (item 47). Nothing else may read that field. `"mom"`/`"dad"` survive as the two *slot identifiers* in Room, in the
  Firestore document schema and in `firestore.rules`, and are never renamed — `Event.parentOwner`
  is part of the schema `EventRepositoryImpl.toFirestoreMap()` defines, and a co-parent on an
  older build must keep reading it. Pairing assigns the slots (`functions/index.js`,
  `assignSlots`), nobody chooses one; the *colour* is each person's own choice
  (`theme/ParentPalette.kt` — a preset or any hue on the wheel), defaulting to pink for slot 1
  and blue for slot 2.
- **A calendar friend sits beside the two slots and never occupies one** (item 16, Aug 2026).
  A guardian/friend/grandparent with their own account reads the family's calendar through a
  **central** grant, `calendar_friends/{familyId}__{friendUid}` — never by being fanned out into
  every event's `sharedWith`, so admitting or revoking one is a single write and no event document
  is rewritten. The `events` read rule consults it in a **last** disjunct (a parent's own read
  short-circuits before the `get()`), with expiry compared against `request.time`.
  **One grant per family** (L-5, September 2026), keyed like a professional grant: the rule builds
  the path from the event's own `familyId` and the reader, and the stored `familyId` and
  `friendUid` must repeat it. A grandmother admitted by two families holds two grants, reads both
  calendars and loses only the one that is revoked or lapses; the per-person id it replaced let
  the second family's invitation overwrite the first. The friend lists their own grants with
  `whereEqualTo("friendUid", uid)`, a parent with `whereArrayContains("familyParents", uid)`
  kept to the family on screen, and `revokeFriend` deletes the on-screen family's grant only.
  `friend_profiles/{uid}.familyParents` (the profile's read gate) holds every admitting family's
  parents: the friend writes the union on create (`CalendarFriendPolicy.profileGate`), and the
  callable adds a later family's two. **No rule fallback to the old `calendar_friends/{friendUid}`**
  — `backfillRecordFamilyIds` re-keys those, and the callable re-keys the redeemer's own; run the
  backfill right after the rules deploy.
  **The grant names one family, not one person** (M-6, Aug 2026): it carries the `familyId` it
  was issued for, and `isCalendarFriendOf` requires the event's own `familyId` to match *and* its
  creator to be one of that family's two parents. Keying on the creator alone is what leaked —
  a grandmother admitted by Alice-and-Bob matched every event **Alice** created, including the
  ones in Alice's family with Carol. Two consequences for anything built on top: a friend's list
  query must filter `whereEqualTo("familyId", …)` — the old
  `whereIn("createdByFirebaseUid", [a, b])` shape is now rejected outright, pinned by a test that
  says so — and a grant or an event with no `familyId` admits nothing until
  `backfillRecordFamilyIds` has run. Do **not** soften that with a fallback to `familyParents`
  alone: it restores exactly the check M-6 removed, which is how the same leak survived once
  already in `expenses`. **A grant ends with its family** (September 2026): `unpairCoParent`
  deletes every `calendar_friends` grant naming the ended `familyId`, as it does professional
  grants, and `acceptCalendarFriendInvitation` **refuses** an invitation whose `familyId` names a
  relationship the inviter is no longer in (`inviter-not-paired`) instead of re-pointing it at the
  family the inviter happens to be showing; only an invitation naming no family at all (an older
  build's) falls back to `partnerId`.
  `acceptCalendarFriendInvitation` is a **third** callable beside pairing and guest and
  `acceptPairingInvitation` refuses its `kind` outright — redeeming a friend code there would
  run `assignSlots` and hand a friend a permanent parent slot. `Event.friendParticipates`
  records who takes part and is **not** an owner: `parentOwner` stays a slot, because whose day
  an event falls on is a fact about custody. The friend's colour is `CoPlanlyColors.FriendTeal`
  — never a parent hue, and never the theme's neutral `secondary`, which is for controls.
  **Faces come from the Google account, never from an upload.** A friend's `photoUrl` is seeded
  from Firebase Auth at their first profile save and copied into each of their grants by the
  callable, so the parents' list names *and* pictures them without a second read of a document
  that is not theirs; the parents' own faces come from `users/{uid}.profilePhotoUrl` through
  `NamedParent.photoUrl` and `ParentNames.photoForUid(uid)` — keyed on the uid, because a pair
  still sharing one slot would otherwise return the same face twice. `AccountAvatar`'s
  initial-letter fallback is load-bearing, not decorative: an email/password account has no
  picture. Nothing here is ever overwritten by a later re-derivation — a friend who set their own
  picture keeps it. Not built: a photo **upload** (the field and rules admit one; the Storage
  wiring does not exist, and a button that did nothing is the promise item 8 above forbids).
  **Lapsed grants are swept** (September 2026): `sweepLapsedCalendarFriends` deletes a grant daily
  at 05:00 UTC once `expiresAtMillis` has passed — cleanup, not enforcement, since the rule already
  refuses an expired read at `request.time`. It is a range query, so a grant with no positive
  numeric expiry is never deleted; the callable never writes one and the rule admits nothing
  through it, so do not "fix" the sweep into treating a missing expiry as expired or as permanent.
  **A friend may be invited for as long as the parents are linked** (October 2026, owner decision
  after testers asked). `FriendAccessDuration.WHILE_LINKED` stores an end in the year 9999
  (`WHILE_LINKED_EXPIRY_MILLIS`), so the callable, the rules and the sweep keep reading a number;
  the grant still ends with its family (unpair deletes it) or a revoke, and the screens say "while
  linked" for anything past 2100 (`isWhileLinked`). A child's guest keeps a real end.
  **The friend reads the calendar in the app since October 2026** (tester feedback phase 2; the
  UI calls the role a **family friend**, Family tab → *Family friends*). `FriendCalendarScreen`
  (`presentation/friends/`, route `friend_calendar/{familyId}`) is the professional's list agenda
  (`ProfessionalAgenda`, `WindowPager`) over `FriendRepository.observeFamilyEvents`: a live
  listener on the family-scoped query above, **no Room copy** (as for a professional, item 29),
  decoded by `ProfessionalEvents.from`, which drops an event waiting for an answer or declined
  (`CalendarVisibility`, before expansion) as well as private and deleted ones — for the
  professional too. A refused read is `FriendCalendarRead.AccessEnded`, and the grant leaving the
  friend's own list ends the screen too, because Firestore does not promise to end a live listener
  when another document revokes it; a grant that has not arrived yet is not an ended one. No
  custody and no member chips: a friend reads neither `custody_models` nor `child_info`. Her side
  of the Friends screen lists her families, her profile **and the row for another family's code**
  (`FriendRedeemRow`, the one a parent's side shows before any grant): a friend of one family may be
  sent a second's (L-5), and the invitation's message sends her there. `FriendsScreenTest` holds it.
  **The parents' first names ride on the grant**, `calendar_friends/{id}.parentNames`
  (`{uid: firstName}`), written by `acceptCalendarFriendInvitation` through `previewFirstName`
  (never an address; a parent with no name is left out, and with neither the key is not
  written); `FriendMappers.grantFrom` keeps only the family's two uids. They are the names at
  redemption — the friend cannot read `users/{uid}`, so a later rename reaches her on the next
  invitation. And the Friends screen's comparison table (`FriendComparisonTable`) states these
  rules cell by cell: change a cell when a rule changes, and its "how long" comes from the invite
  chips' own list.
- **Only the signed-in user has a Room `users` row.** Nothing writes one for the co-parent, so
  `userRepository.getAllUsers()` can never answer "who is the other parent" — it returns one
  row, and on a device where two accounts have signed in over time it returns rows for accounts
  that are not paired with anyone. The co-parent's name *and slot* come from their own
  `users/{uid}` document via `PartnerSummary`, and `presentation/common/ParentsSource.kt` is the
  single place that joins the two halves. A ViewModel that needs the two parents exposes
  `parents: StateFlow<Parents>` from there; a composable resolves the fallback strings with
  `rememberParentNames` and passes one `ParentNames` down its tree.
- **How many children or pets a family has is derived, never stored** (FAM-1, Aug 2026). Nothing
  asks "one child or several", and no flag records the answer: the onboarding wizard's child and
  pet steps are repeatable lists that collect *names*, and everything downstream reads
  `children.size`. A stored count is a fact that goes stale the day a second child arrives or a
  pet dies, and would then need a settings toggle to correct; a derived one cannot disagree with
  the records. It is the same reasoning `FamilyKind` documents for reading an unanswered account
  as "show everything". The visible consequence, and the rule for every screen that grows a
  per-child affordance: **it appears at two, not at one.** A family with one child must see the
  screen they saw before — a picker for a set of one is design item 8 in miniature. The wizard
  was the last place in the app insisting on exactly one of anything (`ChildInfoScreen`,
  `PetsScreen` and `ContactDirectory` were already plural). The calendar caught up in FAM-3:
  `Event.forMembers` names the children and pets an event is about, and the grid has a filter
  strip that appears at two. **FAM-5** (September 2026, owner decision) marks an *individual
  chip* in Day and Week view: `EventMemberMark` puts the first named member's initial ("E", or
  "E+" for several) on a neutral `surfaceVariant` disc at the chip's start, at two members and
  never at one, and the chip's description names every member. It is a letter because both
  obvious channels were spoken for — a prefix costs title, and every colour is taken — so don't
  turn it into a hue, and don't add a second mark beside it. Month chips carry none.
- **Who a record is about goes through `domain/family/FamilyMemberRef`** (FAM-2, Aug 2026) — one
  file defining the stored vocabulary, like `Tombstone.kt` and `PushPayload.kt`. Children *and*
  pets, because a vet's bill is an expense and the `Expense.childId` it replaced had nowhere to
  put it. `Expense.forMembers` is a list of it (and `BudgetEntity.forMembersJson` still stores
  one for the budgets older builds wrote; the client that read it is gone); the wire form is a JSON
  array of the prefixed strings (`"child:abc"`, `"pet:xyz"`), never a Gson serialisation of the
  type — R8 rewrote a Gson model's field names once already and it shipped. Three things not to
  invert. **Naming nobody is not naming everybody:** an untagged record shows in the unfiltered
  list and under no chip, or every chip shows the same untagged pile and the filter says nothing.
  **An unrecognised reference
  survives a round trip** as `FamilyMemberRef.Unknown`, so an older build cannot erase a tag a
  newer one wrote — dropping it on read is data loss, not a missing feature. And **a member is a
  name, never a colour**: pink and blue are the parent slots, teal is a calendar friend, neutral
  grey is the weekend, and a fifth colour channel breaks what `DayCellFills.kt` protects. The
  `childId` columns survive on `ExpenseEntity`/`BudgetEntity`, dead and documented: dropping a
  SQLite column needs a table rebuild, and while `MIGRATION_12_13` is one — proved row by row by
  `CoPlanlyDatabaseMigrationTest`, *because* `app/schemas/12.json` exists for
  `MigrationTestHelper` to build from — `app/schemas/` stops at v14 (**CQ-1**), so no such test
  can be written for a v26 database.
  `Event.forMembers` joined them in FAM-3 (schema 28) and adds one rule of its own: **it is not
  `parentOwner`.** That stays a custody slot — whose *day* an event falls on does not change
  because it is one child's dentist appointment and not the other's — and the two must never be
  collapsed. On the wire, `data/sync/EventDocument.kt` is the one place the events format is
  defined in both directions, so `SyncService`'s two event maps convert through it rather than
  repeating the conversion (item 5 above).
- **Telemetry has exactly one switch, and a provider may only ever close it** (REL-5, Aug 2026).
  `data/telemetry/TelemetryConsentApplier` is the sole caller of `setAnalyticsCollectionEnabled`
  and `setCrashlyticsCollectionEnabled`; `firebaseModule`'s definitions pass `false` and nothing
  else touches either. That is not tidiness — before it, Hilt's `FirebaseModule` applied
  `BuildConfig.ENABLE_CRASHLYTICS` and `CoPlanlyApplication.onCreate` then called
  `setCrashlyticsCollectionEnabled(true)` unconditionally a moment later, so the debug flag was
  overruled on every launch and nothing failed. **A gate any other line may overrule is not a
  gate.** Three more things not to undo. Collection needs the build flag **and**
  `TelemetryConsent.GRANTED` — `telemetryCollectionEnabled` ANDs them, and neither may stand in
  for the other; a granted consent must not switch a debug build back into the production
  project. The manifest's `firebase_analytics_collection_enabled=false` and
  `firebase_crashlytics_collection_enabled=false` are what stop collection *before* any app code
  runs, and deleting either reopens that window silently — while
  `firebase_analytics_collection_deactivated` is a **different** knob that must stay `false`,
  because `true` disables Analytics permanently and no runtime call can undo it. And
  `UNANSWERED` is a third state on purpose: "said no" and "was never asked" collect the same
  nothing, but only one of them still owes the user a question. **The data layer reports through
  `shared-data`'s `CrashReporter` and `Analytics`** (MON-24 phase 2, Task 6), which on Android are
  `CrashlyticsManager` and `AnalyticsManager` themselves (`platformModule`) and on the iPhone no-ops
  that collect nothing; neither interface has, or may grow, a way to turn collection on.
- Conventional Commits (`feat:`, `fix:`, `docs:`, `refactor:`, `test:`, `chore:`).

## Architecture map

```
shared/    — Kotlin Multiplatform module (MON-24 phase 1): the domain both apps run, moved out of
             app/ with its packages unchanged (models, repository interfaces, holidays, the
             export's record, the school import's plan, StoredJson, the time and text helpers);
             commonMain/commonTest, Android and iOS targets. Depends on nothing of ours
shared-data/ — Kotlin Multiplatform module (MON-24 phase 2, Tasks 5–8, done; Task 10 added the two
             consent managers and RecordFileWriter): the data layer both apps run, packages
             unchanged. commonMain holds the Room database on Room KMP
             (data/local/: entities, DAOs, Converters, CoPlanlyDatabase), the Firestore data
             sources and callables on GitLive's firebase-kotlin-sdk (data/remote/, behind
             FirestoreClient and CallableFunctions), the HTTP clients on Ktor (data/http/, the
             Bakaláři client, Google Calendar's events.list), every repository but the AI
             assist's, the sync, the request clocks, the families, the chat mirror, the files and
             the outbox, the school import, the export's sources and receipts, the session's
             profile synchronizer, the event use cases with EventValidator and ErrorHandler
             (domain/usecase/, domain/error/), ActivityAnnouncer (domain/activity/) and the
             platform seams (data/platform/ and the narrow seams beside the classes that take
             them: SignedInUser, PushQueue, StorageBucket, …). androidMain holds what only
             Android has and the data layer itself needs: the 41 legacy migrations, SQLCipher,
             EncryptionManager, CrashlyticsManager, the database builder (di/DatabaseBuilder.kt)
             and the Android halves of a few seams. iosMain holds the iPhone's halves and, in
             platformDataModule, a binding for every seam (stand-ins in di/koin/NoRequestClockJobs.kt,
             the one left, where the iPhone has nothing yet). Its Koin modules are dataModules and
             platformDataModule, which appModules includes. Depends on shared/; no iOS framework
             of its own
shared-ui/ — Kotlin Multiplatform module on Compose Multiplatform (MON-24 phase 2, Tasks 9–12,
             done): the UI both apps run, packages unchanged. Every string, plural and string
             array (composeResources/values*/, five locales; Res is generated from them, and the
             app generates its R.string copy from the same files), the Onest fonts, the theme
             (presentation/theme/), the design system and the rest of presentation/common/, every
             ViewModel and every screen (presentation/<feature>/), the platform interfaces a
             screen asks of the phone (presentation/platform/), the date and money seams
             (utils/ReaderDateText, utils/ReaderMoneyText), the navigation graph
             (presentation/navigation/) and the app's root, CoPlanlyApp with AppLaunch
             (presentation/), the one composable a shell sets as its content. androidMain holds
             the Android halves of its expects (the system bars, contrast, motion, the window,
             LocalizedDates' java.time code, currencyFormat); iosMain the iPhone's, with
             ProvideIosShell and the stand-ins, and, since MON-24 phase 3, the iPhone app's
             Kotlin side (ios/: IosApp, the start and the sign-in's halves; ios/shell/: the
             native shell). Its Koin modules are uiModules and
             platformUiModule, which appModules includes. It makes the iPhone's one framework,
             Shared (static, exporting shared/ and shared-data/)
push-wording/ — Kotlin Multiplatform module (iPhone phase 4 part C, November 2026): every
             notification's wording, packages com.coparently.app.pushwording (and
             domain/activity/ActivityAnnouncement, moved from shared/): PushWording (each push
             type's title and body, PUSH_TEXT), CardWording (a chat card's push text),
             ReminderWording (the event, child support and request reminders), over two seams,
             WordingStrings and ReaderClock. Its Android halves read the app's own resources
             (AndroidWordingStrings; AndroidReaderClock stays in app/utils/), its iPhone halves
             the PushStrings .strings/.stringsdict that tools/ios/generate-push-strings.js
             writes from shared-ui's XML for the keys push-keys.txt lists, the Today widget's among them (BundleWordingStrings,
             FoundationReaderClock, ExtensionEntry's wordPush). Depends on nothing of ours and on
             no library; shared/ exposes it (api). On the iPhone it is a framework of its own,
             PushWording (static), which the notification extension links
iosApp/    — the iPhone app (MON-24 phase 3, part A, November 2026): an Xcode project generated by
             XcodeGen from project.yml (the .xcodeproj is not committed), a thin Swift shell
             (AppDelegate and SceneDelegate, which start IosApp and show its root view controller,
             and GoogleSignInBridge, Google's sheet behind a Kotlin interface), the Info.plist,
             the icon, the XCUITest walk (CoPlanlyUITests/) and CI's simulator script
             (scripts/simulator.sh). Links Shared and the Firebase iOS SDK 11.8.0 and Google
             Sign-In 9.2.0 through Swift Package Manager. No GoogleService-Info.plist is
             committed: without one a Debug build runs against the Firebase emulators, and a
             Release build is refused at build time and never falls back to them (security
             audit, December 2026; AppDelegate.emulatorHost). Since phase 4 part C
             it also holds the Notification Service Extension (CoPlanlyNotifications/: one Swift
             file that words each push through PushWording, embedded in the app) and
             PushTokenBridge (Firebase Messaging's token behind a Kotlin interface). Since part D
             it holds the Today widget (CoPlanlyWidget/: SwiftUI and WidgetKit, which draws the
             App Group's snapshot and links no Kotlin framework), and two more Swift bridges,
             BackgroundRefreshBridge (BGTaskScheduler behind BackgroundScheduling) and
             WidgetReloadBridge (WidgetCenter behind WidgetReload).
             iosApp/README.md says how to run it
domain/    — models, repository interfaces, use cases, holidays, ReminderScheduler, the export's
             record and the school import's plan — in shared/, but for the event use cases with
             EventValidator, ErrorHandler, ActivityAnnouncer and FamilyDocumentRepository
             (shared-data/) and MessageTemplate (shared-ui/); none left in app/
data/      — Room (v48 + migrations), Firestore/Google/HTTP clients, repository impls, sync — in
             shared-data/ (above). In app/ only what stays on purpose, each for its reason: every
             Worker and WorkManager scheduler (WorkManager); the notifications and the reminder
             alarms (data/notification/, PushNotifier: the notification manager, AlarmManager,
             string resources; their text is push-wording's); the messaging service and the classes that answer
             the seams with an Android SDK (FcmService, FirebaseAuthService, the Credential
             Manager classes, FirebaseStorageBucket, AndroidPickedFiles, AccountSwitchGuard,
             AccountDeletionService, DeviceTraces); the string-resource wordings; Coil
             (RecordPhotoFetcher), a Bitmap's re-encoding (FirebaseImageStorage), PdfDocument
             (ExportFileWriter), ML Kit (data/mlkit/), dictation (data/dictation/);
             TelemetryConsentApplier, AnalyticsManager, the theme preference, the install referrer,
             MinorUnits and the AI assist's repository; and EncryptedPreferences, because the
             upgrade seed builds it with the base build's constructors
presentation/ — in shared-ui/ (above). The app is a thin shell since Task 12 (ShellBoundaryTest):
             MainActivity (the splash, the launch intent, the two activity-bound sign-ins, then
             CoPlanlyApp), QRScannerActivity, the Glance widget (widget/), the previews, and the
             Android halves of the platform interfaces (platform/AndroidPlatform.kt and
             AndroidQrCodes, the language picker's AndroidAppLanguages with
             SystemDefaultRelaunch, Google's sign-in's AndroidGoogleCalendarSignIn, the credential
             sheets' AndroidCredentialSignIn with AndroidAuthErrors, the QR scanner's screen, the
             invitation QR's AndroidInviteQrCodes with BuildPairingLink, the export's
             RecordShareIntent, the dictation language, the file viewer, clipboard and
             permission checks)
di/        — Koin modules: dataModules and platformDataModule in shared-data/'s di/koin/, uiModules
             and platformUiModule in shared-ui/'s, and the app's own in app/'s di/koin/ (database,
             Firebase, Google, notifications, workers, …), all listed in appModules
             (AppModules.kt); the database builder (DatabaseBuilder.kt) and the file name
             (DatabaseName.kt) are in shared-data/
utils/     — in shared-ui/ (the date and money seams, SwapDays, MonthTitle, …), but for AppLocale
             (the owner's language rule on Android), NetworkMonitor, SwapDateList (the push's
             locale overloads), AndroidReaderClock (push-wording's ReaderClock on Android),
             Extensions and PreviewHelpers, which stay in app/
```

**Where an iPhone path lives** (MON-24 phase 3, November 2026). The iPhone app's Swift and project
files are under `iosApp/` (above); its Kotlin side is `:shared-ui`'s
`shared-ui/src/iosMain/kotlin/com/coparently/app/ios/` (`IosApp`, the start, the Google sheet's
`IosCredentialSignIn`, the wordings), `…/ios/shell/` (the native shell: the tab bar, a
navigation controller per tab mirroring the shared back stack, native bars, form sheets) and
`…/ios/controls/` (the system's controls, part C), with the
iPhone halves of the seams in each module's `iosMain` (`shared-data/src/iosMain/`,
`shared-ui/src/iosMain/`) and their tests in `iosTest`. A new iPhone screen is a shared screen; the
shell only hosts it. Since phase 4 part C a second Swift target sits beside the app:
`iosApp/CoPlanlyNotifications/` (the Notification Service Extension, `app.coplanly.notifications`,
linking only the `PushWording` framework `:push-wording` builds), whose Kotlin side is
`push-wording/src/iosMain/` (`ExtensionEntry.kt`'s `wordPush`); the app's notification halves are in
`shared-data/src/iosMain/…/data/notification/` (local reminders) and
`…/data/remote/firebase/IosPushRegistration.kt`, and `AppGroupShare` in `shared-ui`'s `…/ios/`.
`iosApp/README.md` says how to run it, and the owner's check of part A is
`docs/superpowers/plans/2026-11-10-iphone-phase-3a-owner-check.md`.
**Part B's shapes** (November 2026; owner's check
`docs/superpowers/plans/2026-11-13-iphone-phase-3b-owner-check.md`), each provided by the iPhone's
shell alone, so Android reads a null and behaves as before:
- **`shellDrawsBars()`** (`common/ScreenBar.kt`, `LocalBarHost.current != null`) is how a shared
  screen asks "does a shell draw my bars?". It is every iPhone-only branch, never a platform check,
  so a Robolectric test takes either branch by providing a host.
- **`BackSteps`** (`common/BackSteps.kt`, `LocalBackSteps`, `ScreenBackStep`) are a screen's inner
  steps (an open section, a search, a wizard's step, a selection). The bar's back button runs the
  newest enabled one first, and the edge swipe is refused while one is enabled.
- **`LocalScreenVisible`** (`common/ScreenVisibility.kt`) is true only while the screen's tab is
  selected, it is on top of its stack and the app is in the foreground. The chat thread marks
  messages read only while it is visible, because a hidden tab's screens stay composed, and
  everything else the other parent is told this parent has seen goes through `WhenScreenVisible`
  (`LaunchedEffect(key)` without a host): stickers' "seen" and a request clock's first opening on
  the inbox's cards and Home's three pop-ups. A new such mark uses it too.
- **A sheet or dialog opened from a screen with native bars takes the host away**
  (`CompositionLocalProvider(LocalBarHost provides null)`, as `InvitationDialog` and
  `DaySwapSheetContent` do) when it draws a `StickyActionBar` or another bar-suppressed component:
  its content inherits the screen's locals, and under a host that bar draws nothing.
- **`LaunchLinks`** (`presentation/LaunchLinks.kt`) reads a `coplanly://` link (`pair`, `guest`,
  `chat`) the way Android's `MainActivity` does. `IosApp.openUrl` arms it, and the shell switches
  the family before it opens a chat link (item 15).
- **`IosAccountDeletion`** (`shared-data`'s `iosMain`, `data/session/`) calls the `deleteAccount`
  callable, then runs Android's local wipe (ending Google Sign-In's session too,
  `IosAccountTraces.clearAfterDeletion`), then ends the session — in a `finally` once the server
  has succeeded, so a wipe that throws never leaves the phone signed in as a deleted user. Settings' `onAccountDeleted` is
  wired on the iPhone to the shell's `refreshAuthState`, which shows the sign-in screen.
- **`SignInProviderSession`** ends Google Sign-In's own session on sign-out, on account deletion and
  on the first launch after an install.
- **`StartOnce`** refuses a second `IosApp.start`.
- **`StackHost`** ends a disposed stack's back-stack entries one second after their screens
  (`ENTRIES_END_AFTER_MS`), so a sign-out does not end an entry UIKit is still drawing.
- **The iPhone tour** is `ShellUITests.testTour`, the `ios-tour` job (its own runner since 23
  November 2026, and only when `ios_tour` says so), on a
  family seeded with `tools/ios/seed-shell-family.js --tour`, in two halves on two runners since 24
  November 2026 (`COPLANLY_TOUR_SHARD`, "1/2" and "2/2"). It saves a screenshot per route it
  reaches (artifacts `ios-tour-1-of-2` and `ios-tour-2-of-2`) and records each route it cannot reach in `tour.txt` with the
  reason, as the Android UI tour does. Only a crash or a failed launch fails the job (the
  `tour-crashed` marker); its step's other failures, a timeout or the seed, are a notice, and the
  tour stops visiting after 35 minutes so it always writes its summary. A new
  destination is added to its `tourRoutes`, which mirrors `AppDestinationCatalog.all`. Since part C
  it also shows the system's controls in use (`tourControls`: a switch, a segment, the date sheet,
  an option menu, an action sheet, the event preview sheet and, since phase 4 part E1, the code
  field's paste button, shot as `tour-control-…`), counted apart from
  the routes and skipped with a reason like them.

**Part C's shapes** (November 2026; owner's check
`docs/superpowers/plans/2026-11-15-iphone-phase-3c-owner-check.md`):
- **The system's controls** behind `LocalNativeControls` (design refresh item 1, which states the
  null-branch rule and the two interop rules). The iPhone halves are in `…/ios/controls/`:
  `IosNativeControls`, `MenuButton.kt` (a `UIButton` that draws itself and shows its `UIMenu` as
  its primary action, always an accessibility element named "row, value"), `PickerSheet.kt`
  (`presentWhenSettled`, `topViewController`), `DateBridge.kt`, `Alerts.kt`, `ComposeSheet.kt` and
  `NativeBackground.kt`.
- **A date crosses to UIKit through the Gregorian calendar in the phone's zone** (`DateBridge.kt`),
  never UTC millis and never `NSCalendar.current`, whose Buddhist or Japanese year would shift a
  `LocalDate`; `PickerDatesIosTest` holds the day at UTC+14 and UTC−11, as `PickerDates` does on
  Android.
- **An in-screen sheet closes when its screen is covered or its tab left** (`onDismiss` once), and
  dims the screen under it unless it asks: only the calendar's event preview and the day swap
  sheet are `undimmed`, so the grid above them stays in reach. Content inside composes under the
  caller's locals with no bar host.
- **Calendar and Home show no system bar** (`ScreenBar.hidden`, `StackHost.HIDDEN_BAR_ROUTES`):
  the redesign's header leads them in content (design item 5); a screen pushed over them gets its
  bar back, and its back button reads "Calendar" or "Home".
- **Files the phone makes live under `AppDirectories.cache`**, which sign-out, an account switch
  and deletion wipe: picked copies in `picked/` (`IosPickedFiles`, the iPhone's "content URI" an
  absolute path, a sanitised name with the original beside it), camera photos in `receipts/` and
  `shared_files/capture/`, the payment code's PNG in `payment_codes/`, the export in `exports/`.
  Never `Caches/` directly.
- **A record photo is re-encoded by Android's rule** (`RecordPhotoEncoding.sampleSize`, Android's
  power-of-two subsampling over 1600 px, line for line), JPEG at 0.85, orientation applied, so the
  same photo is stored at the same size from either phone. Through `IosRecordPhotoStorage` and
  `IosStorageBucket` (the pod's `FIRStorageReference`, never a download URL).
- **A receipt is read by Apple's Vision on the phone** (`VisionReceiptText`; item 10), the lines top
  to bottom with one printed row joined left to right, and nothing sent anywhere. **The export** is
  `IosRecordFileWriter`: the common CSV byte for byte, and a PDF of the same layout drawn with
  `UIGraphicsPDFRenderer` in the system font; its verification address is
  `InfoPlistExportVerifyAddress` (blank, as Android's, until the page is hosted).
- **What the iPhone does not draw yet**: a Google account's picture (a web address `IosImages`
  never fetches; the initial is drawn), and everything ROADMAP MON-24 lists as a stand-in. PAY by
  square and the invitation's QR draw since phase 4's part E1 (below).

**Part D's shapes** (November 2026, the theme; owner's check
`docs/superpowers/plans/2026-11-16-iphone-phase-3d-owner-check.md`; design refresh item 1 states
the rules):
- **`WindowAppearance`** (`…/ios/shell/WindowAppearance.kt`) styles the shell's own window, which
  `WindowReportingController`, the root container, reports when it appears. `NativeShell` collects
  `PreferencesRepository.getDarkThemeFlow()` into `themeChoice` (every `ScreenController` hands it
  to `AppProviders(darkTheme = …)`, as `MainActivity` does) and `iosContrastLevelChanges`, and
  applies both again on every change; presented controllers inherit the window's style.
- **`AppIcon.ios.kt`** (`presentation/common/`) draws a symbol through `SfSymbolPainter` in
  `SfSymbolBitmaps.kt`: `UIImage.systemImageNamed` at the box's size, always in the regular weight
  (`AppIcon` passes `FontWeight.Normal`; ruling of 16 November 2026), rendered to a PNG and decoded by Skia, kept in an 8 MB LRU, tinted by
  Material's colour-filter rule; with no bitmap at draw time it draws the Material vector.
  `AutoMirrored` icons are not mirrored right to left (no such language ships).
- **`testTourAppearance`** (`ShellUITests`, run by `simulator.sh tour-appearance`, the
  `ios-tour-appearance` job, beside the tour) shoots the seven board screens (Home, Calendar, Chat, New event,
  Family, Expenses, Settings) once in dark, once with Increase Contrast and once at the
  accessibility-extra-large text size, as `tour-<variant>-<route>` in the `ios-tour-appearance` artifact, then puts the simulator back to light, contrast off and Large. Only a crash fails it.
- **Three Kotlin/Native lessons from its compiles.** A UIKit `NS_ENUM` is a Kotlin enum or a set of
  top-level constants depending on how the klib maps it: `UIUserInterfaceStyle`'s are entries,
  imported as `platform.UIKit.UIUserInterfaceStyle.UIUserInterfaceStyleDark`, while
  `UIAlertActionStyleCancel` is a constant — look before guessing. **A method declared in an
  Objective-C category is an extension function and needs its own import**:
  `UIColor.colorWithDynamicProvider` (the `DynamicColors` category) needs
  `import platform.UIKit.colorWithDynamicProvider`, and `resolvedColorWithTraitCollection` likewise.
  And Compose's `SemanticsConfiguration.getOrNull` is an extension too
  (`import androidx.compose.ui.semantics.getOrNull`). Gradle cannot resolve Google's Maven in some
  cloud sessions, so a first iOS compile in CI is where these surface.

**Phase 4's part A** (November 2026, accounts; item 51 states the rules):
- **Google Calendar on the iPhone** is `IosGoogleCalendarAccount` (`shared-data` `iosMain`) and
  `IosGoogleCalendarSignIn` (`shared-ui` `iosMain`): Google's sheet asks for the read-only scope
  with the web client as `GIDServerClientID` (Info.plist, from `COPLANLY_GOOGLE_WEB_CLIENT_ID`;
  blank draws no Google Calendar row), and the server code goes through `exchangeGoogleAuthCode` as
  on Android, into the same `SecurePreferences` keys. Disconnect and sign-out read the token, clear
  the store, then revoke at Google's revoke endpoint (`GoogleGrantRevocation`) and call
  `GIDSignIn.disconnect`, best effort (item 23's order) — the disconnect only when a Calendar token
  or address was held before the clear, so a sign-out never revokes the grant of the app's own
  Google sign-in (`signOutWithoutCalendarLeavesGoogleSessionGranted`). GoogleSignIn-iOS cannot force a refresh
  token, so after a revoke that failed (offline) a reconnect may get none and the connection falls
  to "reconnect" after about an hour (device check §3.42). The import runs on the button and on
  the foreground; the background one is part D's.
- **Apple's entitlement** (`com.apple.developer.applesignin`) is in `CoPlanly.entitlements`, so a
  device or Release build signs only once the App ID has the capability (console step 1,
  `iosApp/README.md`).

**Phase 4's part B** (November 2026, MON-25; item 42 states the rules): a request's deadline
notice and its "No answer" end run in the scheduled `sweepRequestClocks` for both platforms, so the
iPhone needs no job at a set time for them. Since part C the answering parent's reminders are the
server's too (`request_reminder`), so a phone keeps no job for a request at all.

**Phase 4's part C** (November 2026, pushes and local notifications; items 9, 15 and 42 state the
rules; spec `docs/superpowers/specs/2026-11-17-iphone-phase-4c-pushes-design.md`):
- **Every notification's text is `:push-wording`'s** (architecture map), on both platforms; the
  iPhone's strings are generated from the same XML at build time
  (`tools/ios/generate-push-strings.js`, into the extension's bundle *and* the app's, since the app
  words its local reminders itself).
- **Registration** is `IosPushRegistration` (`shared-data` `iosMain`), the iPhone's
  `PushRegistration` and `PushTokenKeeper`, over `PushTokenBridge.swift` (Firebase Messaging's
  token, with `FirebaseAppDelegateProxyEnabled` off and the APNs token handed over by
  `AppDelegate`). **One token per account** (owner decision): `users/{uid}.fcmToken` stays one value,
  and the phone that registered last gets the pushes. The switch defaults to on and reads on only
  while iOS has granted the permission; turning it off, sign-out and deletion delete the field, then
  the token, and a token refreshed meanwhile is never written to the departing uid
  (`detachedUid`, cleared by the next session). On the emulators the bridge never touches Messaging,
  so CI's switch reads off.
- **The App Group `group.app.coplanly` carries two keys and nothing else**: `coplanly.push.uid`
  (the signed-in uid) and `coplanly.push.language` (the app's resolved language, `AppLanguageRule`'s
  answer), written by `AppGroupShare` on every change of the signed-in uid and on every foreground,
  cleared at sign-out and deletion. Don't put a token, a name or a record there: the extension is a
  second process with its own bundle.
- **The extension** (`NotificationService.swift`) reads the two keys, calls `wordPush`, and replaces
  the alert's title and body when it words the push; otherwise, and when iOS's time runs out, it
  delivers the server's **neutral fallback** unchanged. Until Apple grants
  `com.apple.developer.usernotifications.filtering` (owner step, applied for), a push for another
  uid or of a type it cannot word shows that fallback, which names nothing (owner decision); once
  granted, it is suppressed, as Android drops it. Its memory is the physical footprint (and its
  peak), logged once per push as `COPLANLY_NSE_MEMORY`; the `ios-shell` job fails above 20 MB once a
  simulator runs the extension (none does for a `simctl push` today, so a phone measures it).
- **A tap** goes to `IosApp.openPush(data)` → `LaunchLinks.forPush`, which opens nothing for another
  uid, switches the family first and then arms the screen (`PushDestination.forType`, the one table
  Android's `PushRouting` delegates to); a local reminder names its screen as
  `coplanly.destination`.
- **The permission is asked in context** (UX item 7): `IosPermissions` in `IosPlatform.kt` asks
  `UNUserNotificationCenter` for alert, sound and badge where Android asks for `POST_NOTIFICATIONS`.
  A Debug-only hook (`COPLANLY_UITEST_ASK_NOTIFICATIONS`, `#if DEBUG` in `AppDelegate`) asks at
  launch for the XCUITest alone, because the simulator has no other way to grant it; a Release
  build never asks on cold start.
- **Local reminders** are item 9's last paragraph.

**Phase 4's part E1** (November 2026, the iPhone's platform halves; spec
`docs/superpowers/specs/2026-11-18-iphone-phase-4e1-platform-halves-design.md`; device check §3.45).
Six halves replace stand-ins, and Android's branch of each is untouched:
- **Quick Look** (`IosOpenUrl`: a file, the dialler through `telUri`, a mail draft through
  `mailtoUri`, both in `PlatformUris.kt`; `LSApplicationQueriesSchemes` lists `mailto` and `tel`),
  **the clipboard** (`IosClipboard`, `UIPasteboard`, local-only so a code copied here is not offered
  to a paired Mac), **the QR scanner** (`IosQrScanner` over `ios/controls/QrScannerController.kt`),
  **the invitation's QR** (`IosInviteQrCodes`, the matrix of `pairingLinkFor`), **dictation**
  (`IosSpeechDictation` over `AppleSpeechRecognizerSource`, a seam a test fakes) and **PAY by
  square** (`domain/platform/Lzma1Encoder.kt` and `domain/platform/lzma/*` in `:shared`, a port of
  xz-java 1.10).
- **The paste control is a `NativeControls` member**: `PasteButton`, whose iPhone half
  `SystemPasteButton` is a `UIPasteControl` (host painted `colorScheme.background`, item 1's
  background rule), drawn in `CodeEntryField` on the pairing form, "Add another co-parent" and the
  guest code. Android's branch draws nothing. The system control, not a read of the pasteboard,
  is what avoids the "pasted from" prompt.
- **The scanner reads one thing**: `ScannedCodeFilter` (`shared/…/domain/pairing/`) accepts only a
  pairing link or code, so a QR of anything else does nothing.
- **The LZMA1 port is held to xz-java on the JVM**: `Lzma1EncoderParityTest` compares it byte for
  byte with `org.tukaani:xz` over a corpus and random inputs, and Android keeps the library. Change
  the port and the test together, never the expected bytes alone.
- **Dictation is on-device only**: every request sets `requiresOnDeviceRecognition`, a language
  with no on-device model shows no microphone (device check §3.45 records which), a second start
  replaces the first, and going to the background aborts and hands over the heard words as final
  only when something was heard. `Info.plist` carries `NSMicrophoneUsageDescription` and
  `NSSpeechRecognitionUsageDescription` in five locales (`InfoPlist.strings`), and the camera's
  purpose string names scanning an invitation QR too.
- **`AppBuildValues` is built once**, by `IosApp.start`, and bound in `iosAppModule`, so Koin and the
  shell share one instance (the `platformUiModule` stand-in is gone).

**Phase 4's part D** (November 2026, background work and the Today widget; item 18 and item 35 state
the rules; spec `docs/superpowers/specs/2026-11-18-iphone-phase-4d-background-and-widget-design.md`):
- **The widget draws a snapshot, and the snapshot holds lines only.** `WidgetSnapshotWriter`
  (`shared-ui` `iosMain`, `ios/`) builds seven days of worded lines and colour hexes from the same
  Room rows Home reads (`IosWidgetSources`: today, the day's events, the stored custody, the
  remembered names), writes `<App Group container>/widget/today.json` through a `.part` file and a
  rename, and asks `WidgetReload` (`WidgetReloadBridge.swift`, `WidgetCenter.reloadAllTimelines()`)
  for a redraw only when the content changed. Never a record, a uid, a token or an address in it;
  a co-parent's private event never reaches it. It is read by the widget alone, and the file has the
  App Group's default protection, so a locked phone that was unlocked once still draws it. The App
  Group's keys stay `coplanly.push.uid` and `coplanly.push.language`, plus this file.
- **It is rewritten on every trigger the Android widget has**: after each sync run
  (`ForegroundSyncRunner.completedRuns`), a debounced write to `events`, `custody_models` or
  `users`, a change of the signed-in uid, the family on screen or the remembered names, every
  foreground and every unlock. No trigger follows the app's language as such: a language change
  (in-app or in iOS Settings) is written by the next foreground's rewrite, which words the lines in
  the language the app speaks then. A night passing needs no write, since the timeline carries one
  entry per day.
- **Sign-out writes the signed-out snapshot before the session ends.** `SessionEndingHook`
  (`shared-data` `iosMain`, run first by `IosAccountTraces` in `clearAfterSignOut` and
  `clearAccount`, which deletion and an account switch both reach) clears the remembered names and
  writes the signed-out snapshot while the uid is still known, and a uid turning null does it again.
  No snapshot of one account is ever drawn for another.
- **A snapshot is written only for an account whose check has run** (`checkedAccount`, the gate
  item 9 states for reminders): on a phone's first sign-in the widget shows the signed-out line
  until the first sync's account check, so the previous account's rows never reach a new account's
  widget.
- **The database stays `NSFileProtectionComplete`, so nothing reads it while the phone is locked**
  (owner decision, 18 November 2026). Three gates, each on `UIApplication.isProtectedDataAvailable`:
  - **A launch on a locked phone starts no session.** iOS may cold-launch the app for its
    background refresh while the phone is locked; `IosApp.start` then builds Firebase and the graph
    but defers `startSession` (the launch sync, the chat mirror, the profile, the widget's
    collectors, the push and reminder followers, the background request's sign-out cancel) until
    `UIApplicationProtectedDataDidBecomeAvailable`, observed once on the main queue
    (`whenProtectedDataAvailable`).
  - **The background chain ends at once, reporting success and touching nothing** while locked
    (`BackgroundRefresh`), so its completion is still called exactly once.
  - **Inside a running session** (the phone locked again later), the widget writes (the snapshot and
    the signed-out fallback from a trigger) are skipped and retried on the next unlock, and a uid
    read as null then is taken neither for a sign-out by the widget nor for one by the background
    request's cancel. Every widget collector that reads Room or the parents logs a failure
    (`.catch`) rather than taking the process down.
  A real sign-out on an unlocked phone still writes signed-out. Don't weaken the file's protection
  to make the chain run, and don't start a Room reader before `startSession`.
- **`BackgroundRefresh`** (`ios/BackgroundRefresh.kt`) is the chain a `BGAppRefreshTask` runs: signed
  out or locked, it ends with no call; otherwise it syncs (`ForegroundSyncRunner.syncAndAwait`, which
  joins a run in progress), words the widget and ends reporting success; a failed sync is logged
  and the widget is still written. It is scheduled as `app.coplanly.refresh`
  (`BackgroundRefreshBridge.swift`, `BGTaskSchedulerPermittedIdentifiers` and the `fetch`
  background mode in `Info.plist`), the next request `earliestBeginDate` 30 minutes ahead,
  submitted on entering the background and at the end of each run, cancelled at sign-out. The
  background notice is read in Kotlin (`IosLifecycle.observeBackground`), not in `AppDelegate`,
  because the app uses scenes and the delegate's method is not called. The system decides when it
  runs; Background App Refresh may be off.
- **The daily school import** (`DailySchoolImport`, `shared-data` `commonMain`, item 35) is the
  iPhone's `SchoolImportScheduler`, `IosSchoolImportJob`, which logs only: the import runs inside
  every sync's `afterSync` (launch, foreground and the background run), at most **once a day per
  account** (`school_import_daily_<uid>` in the sealed preferences, the day written only after a
  run). It is skipped while offline, as Android's job needs a connection, and the day is not used
  up when a connection failed (`SchoolSyncResult.Failed`); a connection waiting for its password
  or a family does not hold the day back. Its failure never fails the sync or the reminders'
  re-arm.
- **Where it lives**: the widget's Swift is `iosApp/CoPlanlyWidget/` (App Group only, bundle
  `app.coplanly.widget`, its own `Localizable.strings` in the five languages for the gallery's name
  and description and the signed-out line; the stale line is written by the app into the snapshot);
  the Kotlin side is `presentation/widget/` and `ios/`; `docs/DEVICE-CHECKLIST.md` §3.44 is what only
  a phone proves. A tap on the widget opens `coplanly://calendar` (`LaunchLink.Calendar`), the
  Calendar tab on today.

**Where a `domain/…` path in this file lives** (MON-24 phase 1, November 2026). The domain moved
to the shared module with every package unchanged, so a path this file writes as
`domain/<package>/<File>.kt` is `shared/src/commonMain/kotlin/com/coparently/app/domain/<package>/<File>.kt`,
and its test is under `shared/src/commonTest/` (or `shared/src/androidHostTest/` when it compares
with a JVM API or mocks; each shared module's JVM-only test source set is `androidHostTest`, which
was `androidUnitTest` until AGP 9's Android KMP library target, MON-24 phase 2, Task 13, and this
file says `androidHostTest` throughout). The rules and items that name those paths were not
reworded; only the root changed. `domain/activity/ActivityAnnouncer.kt` is the exception the other way: it is in
`shared-data/src/commonMain/`, not `shared/` (MON-24 phase 2, Task 8c), because it posts through the
data layer's `MessageRepository` and logger; and so, since Task 8f, are the event use cases and
`EventValidator` in `domain/usecase/` and `domain/error/ErrorHandler.kt`, which report and log
through the data layer's `Analytics`, `CrashReporter`, `logger` and `Connectivity` (their tests in
`shared-data/src/androidHostTest/`), and, since Task 8j, `domain/repository/FamilyDocumentRepository.kt`,
whose local copy is a kotlinx-io `Path` and which `shared/` (no kotlinx-io) cannot declare.
**The phase-1 stay list is empty** (each file's reason is in `docs/ROADMAP.md` MON-24):
- dependency injection, Android or the data layer — `model/MessageTemplate.kt` (`@StringRes`) left
  for `:shared-ui`'s `commonMain`, same package, in MON-24 phase 2's Task 11 (slice 11b), its
  resources Compose Multiplatform's `StringResource`s now (a `:shared-ui` type, which `shared/`
  cannot name); `repository/FamilyDocumentRepository.kt` left for `shared-data`'s `commonMain` in
  Task 8j (a local copy is a kotlinx-io `Path` there, where it was a `java.io.File`); `activity/ActivityAnnouncer.kt`
  left the list for `shared-data`'s `commonMain`, same package, in MON-24 phase 2's Task 8c, and the
  event use cases with `EventValidator` (`usecase/`, the new id from `kotlin.uuid.Uuid`) and
  `error/ErrorHandler.kt` (the connection through `Connectivity.isOnline`, which `NetworkMonitor`
  answers from the system as before; an I/O failure as `kotlinx.io.IOException`, which is
  `java.io.IOException` on Android; a permission failure through `isPermissionFailure`, an
  `expect`/`actual` that is `SecurityException` on Android) in Task 8f.

No domain file waits on `java.time` any more. Task 8e converted and moved to `shared/`, packages
unchanged: `payments/Payment.kt` and `support/` (`YearMonth` and `LocalDate` are kotlinx-datetime's,
the month's text `IsoText.yearMonth`, which is `java.time.YearMonth`'s byte for byte),
`changerequests/RequestInbox.kt` and `FamilyAgreements.kt`, which read them,
`guests/GuestGrantPolicy.kt` with `GuestAccessDuration.kt` and `friends/FriendAccessDuration.kt` (on
`kotlin.time`), and `repository/FriendRepository.kt` and `repository/ProfessionalRepository.kt`
(kotlinx-datetime's `LocalDate`). Task 8f moved `journal/JournalEntry.kt` with
`repository/JournalRepository.kt`, the entry's day a kotlinx-datetime `LocalDate` (the type its Room
row already held). Task 8i moved the communication record's model, builder, CSV and layouts in
`export/` (`LocalDate`, `LocalDateTime` and `TimeZone` are kotlinx-datetime's; the printed times were
`RecordTimeText` already, an event document's times are read by `IsoText.parseDateTime`/`parseDate`,
the message window is `RecordWindow`), the school import's `SchoolEvents`, `SchoolTimetable`,
`SchoolImportPlanner` and `SchoolImportItems` (the event ids hash `Utf8.encode` and a fingerprint's
times are `IsoText.dateTimeShortest`, the bytes they hashed before), `receipts/` (NFD through
`canonicalDecomposition`), `chat/MessageReport.kt`, `ai/AiAssist.kt` and `review/MonthStatsWire.kt`
(the month as `IsoText.yearMonth`).

**Where a `data/…` path in this file lives** (MON-24 phase 2, November 2026; done). **In
`shared-data/`, package unchanged**: a path this file writes as `data/<package>/<File>.kt` is
`shared-data/src/commonMain/kotlin/com/coparently/app/data/<package>/<File>.kt`, and its test is
under `shared-data/src/commonTest/` (or `shared-data/src/androidHostTest/` when it compares with a
JVM API or mocks). The rules and items that name those paths were not reworded; only the root
changed. Three exceptions, each by a file's reason:
- **`shared-data/src/androidMain/`**, same package: what only Android has and the data layer itself
  needs — `data/local/DatabaseMigrations.kt` (the 41 legacy migrations), `data/local/security/`
  (SQLCipher), `data/security/EncryptionManager.kt`, `data/crashlytics/CrashlyticsManager.kt`,
  `di/DatabaseBuilder.kt`, OkHttp's engine (`data/http/HttpClients.android.kt`), the Android halves
  of `data/platform/` that need only the SDK (the logger, the directories, `PhoneLocales` with
  `AndroidDeviceRegion`) and of GitLive (`AndroidCallableFunctions`, `FirestorePlatform.android.kt`).
- **`shared-data/src/iosMain/`**: the iPhone's halves of the same (`data/local/IosDatabase.kt`, the
  Keychain's `KeychainTextStore`, Darwin's engine, …) and `di/koin/PlatformDataModule.ios.kt` with
  the stand-in in `di/koin/NoRequestClockJobs.kt` (`IosUnavailable.kt` until phase 4 part D left it one).
- **`app/src/main/java/com/coparently/app/data/`**, on purpose: a `Worker` or WorkManager scheduler,
  a notification or an alarm (`data/notification/`, `PushNotifier`; their text is `:push-wording`'s
  since iPhone phase 4 part C), a string resource (`AndroidPairingWording`,
  `SchoolImportWordingSource`), a class that
  answers a seam with an Android SDK (`FcmService`, `FirebaseAuthService`, the Credential Manager
  classes, `FirebaseStorageBucket`, `AndroidPickedFiles`, `AccountSwitchGuard`,
  `AccountDeletionService`, `DeviceTraces`), Coil (`RecordPhotoFetcher`), a `Bitmap`
  (`FirebaseImageStorage`), `PdfDocument` (`ExportFileWriter`), ML Kit (`data/mlkit/`), dictation
  (`data/dictation/`), the telemetry switch and `AnalyticsManager` (`data/telemetry/`,
  `data/analytics/`), the theme preference, the install referrer (`data/pairing/`), `MinorUnits`,
  the AI assist's repository (`data/ai/FunctionsAiAssistRepository.kt`), and `EncryptedPreferences`
  with its `InMemorySharedPreferences` (the `upgrade` seed builds it with the base build's
  constructors). `docs/ROADMAP.md` MON-24 lists them with their reasons.

A new data-layer class goes in `shared-data/` and reaches the platform only through the seams the
last paragraph of this note lists. How it got there, task by task (the history; every rule in it
stands): **Task 8, the data layer, is complete with slice 8j**: what is still
under `app/src/main/java/com/coparently/app/data/` stays on purpose (a `Worker`, a notification, a
string resource, the Android SDK a seam's Android half calls, Coil, `PdfDocument`, ML Kit, dictation,
or the `upgrade` seed's constructors), and `docs/ROADMAP.md` MON-24 lists it. One more class
followed in Task 10a, with the chat ViewModels that read it: `data/ai/AiConsentManager`, bound in
`shared-data`'s `aiDataModule`; and one in slice 10f, with the consent's ViewModel:
`data/consent/HealthConsentManager` (with `HealthConsentWithdrawal`), bound in `consentDataModule`.
Moved (Task 5, the HTTP clients on Ktor): `data/http/` (new:
`httpClient(HttpTimeouts)`, OkHttp on Android and Darwin on iOS, and the address and form encodings,
the timeouts and the redirect rules (`FollowUps.kt`) the old clients had); in `data/school/bakalari/`, `BakalariClient`, `BakalariSchoolDirectory` (with
`BakalariUrls`), `BakalariException` and `BakalariJson` — the parsers, `BakalariAccount` and
`BakalariAuthorizer` followed in Task 8i; and in `data/remote/google/`, `GoogleCalendarApi`,
`CalendarPaging` and the new `GoogleCalendarEvents` — `GoogleCalendarAccess`, `CredentialProvider`
and the rest stay. Task 6, the platform services: `data/platform/` (new: `Logger` and the ambient
`logger`, `AppDirectories`, `SecurePreferences` with the iPhone's `SealedSecurePreferences` over a
Keychain item, `CrashReporter`, `Analytics`, `Connectivity`; the Android implementations are in
`shared-data/src/androidMain/` where they need only the Android SDK, and otherwise are the app's
own classes bound in `di/koin/PlatformModule.kt`), and from `data/local/preferences/`,
`PreferenceKeys` and `PreferenceBlobCodec` — `EncryptedPreferences`, the Android
`SecurePreferences`, and `InMemorySharedPreferences` stay. Task 7, the Room database on Room for
Kotlin Multiplatform: in `commonMain`, `data/local/CoPlanlyDatabase.kt` (with `@ConstructedBy` and
the `expect object CoPlanlyDatabaseConstructor` whose `actual` Room's processor writes per target),
`Converters.kt`, `dao/` and `entity/`, and `di/DatabaseName.kt` (`DATABASE_NAME`, same package as
before); in `androidMain`, `data/local/DatabaseMigrations.kt`, `data/local/security/`
(`EncryptedDatabase`, `DatabaseKey`, `SqlCipherMigration`), `data/security/EncryptionManager.kt`,
`data/crashlytics/CrashlyticsManager.kt` (the two `EncryptedDatabase` and `DatabaseKey` take, whose
constructors the `upgrade` seed calls) and `di/DatabaseBuilder.kt`; in `iosMain`,
`data/local/IosDatabase.kt`. **The entities' date columns are `kotlinx.datetime`** since then, and
`Converters` writes them through `IsoText`, the same text `java.time`'s ISO formatters wrote
(`ConvertersParityTest`, `shared-data/src/androidHostTest/`); a mapper converts nothing between an
entity and the domain (the journal's entry, the last to bridge `java.time` there, is kotlinx-datetime
since Task 8f). Task 8a, Firebase on GitLive: in `commonMain`, `data/remote/firebase/`'s
Firestore data sources (`Firestore*DataSource`), `PairingFunctions`, `GoogleOAuthFunctions` and
`PushPayload.kt`, with the seam they call — `FirestoreClient` (plain values: a `StoredDocument` with
its pending-writes flag, `ReadSource.SERVER`, `SetMerge`, `ServerValue.ServerTimestamp`/`Delete`,
`FirestoreTimestamp`, a transaction and an integer increment) answered by `GitLiveFirestoreClient`,
and `CallableFunctions`; `data/remote/google/`'s `CredentialProvider`, `GoogleAccess`,
`GoogleCalendarAccess` and `GoogleSignInFailure`; `data/sync/Tombstone.kt`,
`data/versions/EventVersionDocument.kt`, `data/requests/RequestDeadlineDocument.kt`, and
`di/koin/FunctionsRegion.kt` (`FUNCTIONS_REGION`, same package as before) beside `DataModules.kt`.
The platform halves are what GitLive's common API cannot say: reading a snapshot as the SDK's own
map with its metadata, an integer increment (GitLive's Android `increment(Int)` is the SDK's double
increment) and, on Android, callables through the SDK's region-bound `FirebaseFunctions`
(`AndroidCallableFunctions`); `firestoreClientOf` wraps the app's own `FirebaseFirestore`, so its
settings, an e2e parent's named app and a test's replacement still reach the data sources. No
Firestore or Functions type appears in a data source's signature: a caller passes `ReadSource`, not
`Source`, and `ServerValue`, not `FieldValue`. The rest of `data/remote/` — `FcmService`,
`FirebaseAuthService`, `FirebaseImageStorage`, the messaging service, `PushNotifier`, `PushRouting`,
`SwapPushWording`, `QRCodeService` and the Credential Manager classes — is still in the app. Task
8b, the repositories, the sync and the revisions, as far as each could go: in `commonMain`, from
`data/sync/`, `EventDocument`, `ConflictResolver`, `FamilyIdBackfill`, `ChildInfoAudience`,
`ChildInfoGuests`, `ChildInfoPhotos`, `PetAudience`, `EventSyncWindow`, `StampedFamily` and the
`SyncRequester` interface (its WorkManager implementation, `WorkManagerSyncRequester`, stays);
`data/versions/EventVersionRecorder.kt`, which tells a refusal from an outage by
`FirestoreEventVersionDataSource.errorCodeOf`; and from `data/repository/`, `MessageRepositoryImpl`,
`ChatMappers`, `ChatSearchRepositoryImpl`, `ConversationMigrator`, `PostPairingConversationSetup`,
`RequestDeadlineRepositoryImpl`, `ChangeRequestRepositoryImpl`, `ParentingPlanRepository`, the
custody document's Room codecs (`ChildOverrideJson`, `ContactWindowJson`, `DayOverrideJson`,
`SeasonalLayerJson`), `FriendMappers`, `ProfessionalMappers`, `ProfileDate.kt` and
`MedicalProfileSanitizer.kt`. They are bound in `shared-data`'s `syncDataModule`,
`versionsDataModule` and `repositoryDataModule`, interfaces included. Two narrow seams in
`data/remote/firebase/` carry what they asked of the app: **`SignedInUser`** (the signed-in uid and
display name; `FirebaseAuthService` implements it) and **`PushQueue`** (`queueNotificationForUser`;
`FcmService` implements it), each bound in the app's `dataModule`. A moved repository takes those,
never `FirebaseAuthService` or `FcmService`. `ChangeRequestRepositoryImpl` and
`RequestDeadlineRepositoryImpl` kept their parameter names (`firebaseAuthService`, `fcmService`,
`authService`), so the e2e parents' named arguments did not change; `MessageRepositoryImpl`'s became
`signedInUser`, and the e2e parent passes it by position. Task 8c, the families, the chat mirror
and the repositories they unblocked: in `commonMain`, `domain/activity/ActivityAnnouncer.kt`; from
`data/family/`, `FamilyView.kt` (with `inFamilyOnScreen` and `placementFamilyId`),
`FamilyViewSource`, `SelectedFamilySource` (with `FamilyOption`), `KnownFamilies` and
`KnownFamilySlots`, which ask `SignedInUser` for the uid; from `data/chat/`, `ChatMirror`,
`ChatPartnerSource` and `DepartedThreadSource`; from `data/requests/`, `RequestTelling` and
`RecordLook.kt` (`RecordStatus`, `CardSubject` and `RecordLook`, split out of `RequestRecords.kt`
unchanged); and from `data/repository/`, `CustodyModelRepository` with `ActiveCustodyRow`,
`CustodyRows`, `SignedInFamilies` and `SwapPush`, `FamilySettingsRepository`, `EventRepositoryImpl`
and `PetRepositoryImpl`. Their constructors kept their parameter names, so the e2e parents and the
R8 probe build them unchanged. They are bound in `shared-data`'s `repositoryDataModule`,
`familyDataModule` (which also binds `FamilySlotsSource`), `chatDataModule` and
`requestsDataModule`. Task 8d, the readers that called the Android SDK directly: in `commonMain`,
from `data/repository/`, `CalendarFeedRepositoryImpl` (on `CallableFunctions`; a refusal is a
`CallableException`, the limit still `CalendarFeedLimitException`), `GuestRepositoryImpl`,
`PartnerProfileFlow` (`FirestoreClient.partnerProfile`, which `PairingRepositoryImpl` calls) and `PetMappers.kt` (the pet
document's four mappers, lifted out of `PetRepositoryImpl`, so `PetWireContract` runs in
`shared-data` too); `data/stickers/` (`ParentRoles`, `StickerDocument`, `StickerStore`); and from
`data/documents/`, `FamilyDocumentIndex`, `FamilyDocumentIndexCache` and `FamilyDocumentMapper`. They
are bound in `repositoryDataModule`, `stickersDataModule` and `documentsDataModule`. The friend and
professional repositories went onto `FirestoreClient` and `SignedInUser` then, and moved in Task 8e
(below). `FamilyDocumentRepositoryImpl` stayed in the app (`java.io.File` and `data/files/`) until
Task 8j (below), and so
does `data/session/` but for `ProfileIdentity`, which moved in Task 8f (below), and the
profile's synchronizer and the signed-in account's source, which moved in Task 8j
(Auth's `FirebaseUser` and its state flow, a `Context`, the Functions SDK and `FcmService`'s token in
account deletion). The seams grew for them:
`SignedInUser` also answers the account's e-mail address and picture, `DocumentQuery.whereIn` is the
SDK's `whereIn`, `StoredDocument.string` throws as `getString` did, `FirestoreClient.newDocumentId` is
`collection.document().id`, and `FirestoreClient.observeWithMetadata` is a query listener with
`MetadataChanges.INCLUDE` whose snapshots carry their own `hasPendingWrites` and `isFromCache`. Task
8e, what the stay list's `java.time` held back, once `Payment`, `support/`, the guest and friend
access and the friend and professional interfaces were converted (see the stay list): in
`commonMain`, `data/payment/` (`PaymentDocument`, `PaymentStore`, `PaymentAccounts`,
`SettleUpMessages`) and, from `data/support/`, `SupportAgreementDocument`, `SupportAgreementStore`
(with `SupportRead`) and `SupportReminders`; from `data/requests/`, `FamilyAgreementsSource` and
`AgreementWithdrawals`; from `data/family/`, `AgreementSignalSources`; and from `data/repository/`,
`FriendRepositoryImpl`, `ProfessionalRepositoryImpl`, `ProfessionalEvents`, `ChildInfoRepositoryImpl`
and `ChildInfoMappers.kt` (the child record's four mappers, lifted out of the repository as the
pets' were). The stores run on `FirestoreClient` and `SignedInUser`, with the same queries, reads
and writes the Android SDK calls made; a timestamp is read as a `FirestoreTimestamp`, and an amount
through `DecimalText.parseHalfUp`, which reads it as the app's `MinorUnits.fromText` read it through
`BigDecimal` (`MinorUnits.fromText` now delegates to it). Their constructors kept their parameter
names, so the R8 probe builds them unchanged and the e2e parents changed only where a store now
takes a `FirestoreClient` (`PaymentStore`, `SupportAgreementStore`; `ChildInfoRepositoryImpl`'s
`firebaseAuthService` is a `SignedInUser` now). They are bound in `moneyDataModule`,
`repositoryDataModule`, `requestsDataModule` and `familyDataModule`. The `child_info` wire contract
stayed in `app/src/test/…/wire/` and the app's list alone until Task 8g: `SyncService`, then still
in the app, writes `child_info` too. The child support reminder's `SupportReminderWorker` and
`WorkManagerSupportReminderScheduler` stay in the app (WorkManager, the notification manager,
`currencyFormat`); the `SupportReminderScheduler` interface they answer moved to `data/support/` in
slice 10d, with the screen's ViewModel. The rest of `data/family/`,
`data/chat/` and `data/requests/` stayed in the app then: `OtherFamiliesSignals` (`java.time` and the
request clocks) and the request clocks' keeper, steps, records, `RequestClocks` and `RequestTime`
(the Android notification manager, WorkManager and a `java.time.ZoneId`) until Task 8h (below);
`UnassignedRecords` (records dated in `java.time` for its screen) until Task 8i, `ChatAttachmentOutbox`
(`java.io.File` and `data/files/`) until Task 8j, and the clocks' notices and worker still. `data/money/`'s `MinorUnits` stays too (`BigDecimal` for
the screens' `NumberFormat`; since slice 11e no screen calls it, and its one production caller is
`SupportReminderWorker`'s `toDecimal`). Task 8f, the last repositories that waited on `BigDecimal`, Auth's `FirebaseUser`,
the raw Firestore SDK or the stay list's `java.time`: in `commonMain`, from `data/repository/`,
`ExpenseRepositoryImpl` with `ExpenseMappers.kt` (the expense's four mappers, lifted out as the
pets' were, so `ExpenseWireContract` moved to `shared-data`'s `wire/` and its list), whose push
writes `amount` and `share` through `DecimalText.halfUp` (`BigDecimal.valueOf(x).setScale(2,
HALF_UP).toPlainString()`, held by `DecimalTextParityTest`) and whose chat card writes the amount
through `JvmDoubleText` (`Double.toString` itself on Android, so unchanged by construction; on the
iPhone the JVM's layout of Kotlin/Native's digits, JDK 19's, which for a few short values in
[0.001, 0.01) writes "0.002" where ART's older `FloatingDecimal` writes "0.0020", and no stored or
wire text depends on that); `UserRepositoryImpl`, with `data/session/ProfileIdentity.kt`, asking `SignedInUser`'s new
`observeCurrentUid` and `getCurrentAccount` (`SignedInAccount`: the uid, name, address, picture,
anonymity and linked providers `FirebaseUser` carried, read at one moment) for what it read of
`FirebaseUser`; `PairingRepositoryImpl` on `FirestoreClient` (the same documents, queries, listeners,
fields and fallbacks as the SDK calls, `StoredDocument.string` and a local `long` throwing as
`getString` and `getLong` did), with `PairingWording` for its thread title (the app's
`AndroidPairingWording`, the string resource) and `kotlin.concurrent.atomics` for its applied
marker; and `JournalRepositoryImpl`. Their constructors kept their parameter names but for the
pairing repository's, which no longer takes `firestore` or `context` but `wording`, so the e2e
parent changed there alone; the R8 probe builds none of them. They are bound in
`repositoryDataModule`, and the use cases and `ErrorHandler` in the new `useCaseDataModule`; the
app's `firebaseRepositoryModule`, `journalModule`, `useCaseModule` and `domainModule` went with
them. Task 8g, the sync and what it waited on: in `commonMain`, `data/sync/SyncService.kt` (with
`SyncStatus`, whose `Success` time is now kotlinx-datetime's `wallClockNow()`, what
`LocalDateTime.now()` read), whose constructor kept every parameter name (the e2e parents build it
unchanged) and asks the platform through four narrow seams: `SignedInUser` for the uid, the new
**`PushDevice`** (`data/remote/firebase/`: this device's push token, `getCurrentToken` and
`updateUserToken`, beside the `PushQueue` it extends; `FcmService` implements it), the new
**`AccountConsistency`** (`data/session/`: `ensureAccountConsistency`; `AccountSwitchGuard`
implements it) and the new **`RequestClockSweep`** (`data/requests/`: `sweep`; `RequestClockKeeper`
implements it). The event and child-info push payloads left `FcmService` for `RecordPushes`
(`data/remote/firebase/`), unchanged (the event's was deleted since, with the sync's per-upload
push: notification audit, 9 November 2026); `data/notification/ReminderEvents.kt` (`toReminderEvent`) moved
with the sync. `data/repository/ParentSlotMigrator.kt` runs its two re-stamps in
`EventDao.reslotOwnerAndPickup`, a Room `@Transaction` method like `KnownFamilyDao`'s, where it used
Android's `RoomDatabase.withTransaction`, so it no longer takes the database
(`EventDaoReslotTest`, androidTest, proves a refused second statement takes the first back with
it); the e2e parent changed there alone. `data/repository/PreferencesRepositoryImpl.kt` with
`data/money/CurrencyHints.kt` reads the device region through `DeviceRegion`
(`data/platform/DeviceRegion.kt`, a seam since slice 9d's I1 fix, where it was an internal
`expect`/`actual` over `Locale.getDefault().country`: on Android `AndroidDeviceRegion`, the region
of the phone's first language as `PhoneLocales` lists it — the list `AppLocale.deviceFirst` reads,
never the default locale, which the owner's rule makes `en-150` on an English fallback — and on the
iPhone `IosDeviceRegion`, the current `NSLocale`'s country code). The onboarding's guess at the
parent's country reads the same seam. `data/sync/CalendarSyncRepository.kt`
runs on kotlinx-datetime with the same wall clocks and rows (`SyncResult.Success`'s window is
kotlinx-datetime's `LocalDate`; `SyncViewModel` words it as before), and tells Android's
`NetworkOnMainThreadException` apart through an internal `expect`/`actual`
(`data/sync/NetworkOnMainThread.kt`); `data/sync/GoogleCalendarAutoImport.kt` reads the connection
through the new `GoogleCalendarConnectionSource` (`data/remote/google/`;
`CredentialManagerService` implements it). They are bound in `syncDataModule` (the sync and the
Google import) and `repositoryDataModule` (the migrator, the preferences and the hints), and the
app binds the four seams to its classes. Still in the app from `data/repository/` and `data/sync/`:
`AndroidPairingWording` (a string resource), `SyncWorker` and `WorkManagerSyncRequester`
(WorkManager). Task 8h, the request clocks (item 42) and what waited on them: in `commonMain`, from
`data/requests/`, `RequestTime` (its zone kotlinx-datetime's `TimeZone.currentSystemDefault()`,
which on Android is `ZoneId.systemDefault()` itself and is read on every call; `RequestClocksTest`
holds the zone to `ZoneId.systemDefault()` on every call, as the system zone changes, and a test in
another module builds a fixed clock through `RequestTime.of` — today `RequestsSourceTest`, in
`:shared-ui` since slice 10c — the primary constructor staying `internal` for `KoinGraphTest`),
`RequestClocks`, `RequestClockActions`, `RequestClockKeeper` (its in-flight set a compare-and-set
over an immutable set where it took a JVM lock; the sweep's bound, its `NonCancellable` tail and
everything else unchanged; the bound and the tail went with the end in MON-25), `RequestClockSteps` (deleted in iPhone phase 4 part C, when the reminders went to the server) and `RequestRecords`, and from `data/family/`,
`OtherFamiliesSignals` (its "today" and "now" from `kotlin.time`'s system clock in the system zone,
what `LocalDate.now()` and `System.currentTimeMillis()` read). The steps post through the new
**`RequestClockNotices`** (`data/requests/`: `remind`, `deadlinePassed` and `noAnswer`, the last two
gone since MON-25 put them on the server; the app's
`RequestNotices` implements it; `remind` answers whether it was shown since the notification audit
of 9 November 2026, and the iPhone's stand-in answers false, so a reminder is counted only when
shown) and keep their jobs through the domain's `RequestClockScheduler`, as
before (`RequestClockNotices`, its stand-in and `RequestNotices` were deleted in iPhone phase 4 part
C, with the phones' reminders; `RequestClockScheduler` keeps `cancelAll` alone). Every constructor kept its parameter names, so the e2e parents build them unchanged. They
are bound in `requestsDataModule` (with `RequestClockSweep`, which the app bound in Task 8g) and
`familyDataModule`, and the app bound `RequestClockNotices` until part C deleted it. Still in the
app from `data/requests/` and `data/notification/` then: `RequestNotices` (the notification manager,
the strings and the `BigTextStyle` of item 15; deleted in phase 4 part C), and still today
`RequestClockWorker`, `RequestClockWork` and
`WorkRequestClockScheduler` (WorkManager: the `KEEP` names and, until MON-25 left the phones only
reminders, `needsNetwork`; since part C the worker only lets an older build's queued job finish
without acting, and the scheduler only cancels them). Task 8i, the school import (item 35), the
export's sources (item 26) and the records of no family (item 46), once their domain had left the
stay list: in `commonMain`, from `data/school/`, `SchoolAccounts`,
`SchoolConnectionStore` (its `@Synchronized` methods under the data layer's reentrant `Monitor`,
`synchronized` on Android; the ledger's day `IsoText.date`/`parseDate`), `SchoolEventWriter` and
`SchoolImporter` (on `kotlin.time`'s `Clock` in the zone it was built in, what
`Clock.systemDefaultZone()` gave it; its tests build one through `SchoolImporter.on`), and from
`data/school/bakalari/`, the three parsers and `BakalariWallClock` (the school's wall clock through
`IsoText.parseOffsetWallClock` and `parseDateTime`, a lesson's time through the new `BakalariTime`,
`H:mm` then `ISO_LOCAL_TIME` as `java.time` read them; `BakalariTimeParityTest`), `BakalariAccount`,
`BakalariReads` and `BakalariAuthorizer` (`BakalariAuthorizer.on` for the tests); the connection id
is the domain's `SchoolConnectionId`, the same SHA-256 over the JVM's UTF-8 bytes. They take two
new seams in `data/school/`: **`SchoolImportWordings`** (the titles; the app's
`SchoolImportWordingSource` implements it from string resources) and **`SchoolImportScheduler`**
(moved out of the worker's file; `WorkManagerSchoolImportScheduler` implements it). From
`data/export/`, `CommunicationRecordSource`, `ParentingPlanRecordSource` and `OptionalRecordSections`;
from `data/family/`, `UnassignedRecords` (a record's day kotlinx-datetime's `LocalDate`, the screen
formatting it at its edge). They are bound in `schoolDataModule`, `exportDataModule` and
`familyDataModule`; the app binds `SchoolImportWordings`. Still in the app: `SchoolImportWorker`
and `WorkManagerSchoolImportScheduler` (WorkManager), `SchoolImportWordingSource`, the Bakaláři
client's Koin definitions (the app's named HTTP client), `ExportFileWriter` (`PdfDocument`) and,
until Task 8j, `ExportReceipts` (`FirebaseFunctions` and `BuildConfig`). Task 8j, the files the parents share
(MON-23, item 31 and Legal item 8): in `commonMain`, `data/files/`'s `SharedFileStorage`,
`SharedFileCache`, `SharedFileStager` (with `StagedFile` and the two exceptions) and
`StoredRecordFamilies`, on kotlinx-io paths under `AppDirectories` where they took `java.io.File`
(the internal `LocalFiles` answers as `File.delete`, `renameTo` and `mkdirs` did, and a file is
hashed a buffer at a time through the new `Sha256.digestOf`, `MessageDigest` on Android and
CommonCrypto's `CC_SHA256_Init`/`Update`/`Final` on the iPhone); `data/chat/ChatAttachmentOutbox`,
the gate before a message's Firestore write, and `data/documents/FamilyDocumentRepositoryImpl` with
`domain/repository/FamilyDocumentRepository` (a local copy is a `Path`; the screens that hand one
to Android open `File(path.toString())`), both asking `SignedInUser` for the uid. They take two new
seams in `data/files/`: **`StorageBucket`** (an object's custom metadata, a file or bytes put with
their metadata, a download into a file, a delete; nothing that answers a download URL), which the
app's `FirebaseStorageBucket` answers with the calls `SharedFileStorage` made, and
**`PickedFiles`** (a picked file's type, display name and bytes), which the app's
`AndroidPickedFiles` answers from the `ContentResolver`. What the rules require of a create (the
`uploader` and `sha256` metadata, in that order), the idempotence across a lost response, the
digest checked before the rename, the cap abandoned mid-copy and the outbox's order are decided in
`commonMain`. No constructor kept the SDK type it took: the e2e parent builds
`SharedFileStorage(FirebaseStorageBucket(storage))` and `SharedFileStager(AndroidPickedFiles(context))`;
the outbox's and the repository's parameter names did not change. They are bound in the new
`filesDataModule` (with `AttachmentUploadGate`) and `documentsDataModule` (with
`FamilyDocumentRepository`); the app binds the two seams, and its `sharedFilesModule` is gone. Still
in the app from `data/files/`: `RecordPhotoFetcher` (Coil) and the two seams' Android halves; and
`FirebaseImageStorage` (a `Bitmap`'s re-encoding). From `data/session/`, in `commonMain`,
`SessionProfileSynchronizer` (the uid from `SignedInUser.observeCurrentUid`, distinct as before, and
the wipe through `AccountConsistency`) and `SignedInAccountSource` (the account `getCurrentAccount`
reads when the profile row arrives, as reading the `FirebaseUser` the state reported did), bound in
the new `sessionDataModule`, their parameter names unchanged. Still in the app from `data/session/`:
`AccountSwitchGuard` (a plain `SharedPreferences` file and `DeviceTraces`), `AccountDeletionService`
(the Functions SDK, `FcmService.unregisterToken` and `DeviceTraces`) and `DeviceTraces` (a `Context`'s
directories and the notification manager). And `data/export/ExportReceipts` (MON-16, item 26), on
`CallableFunctions` where it called the Functions SDK, its period's dates kotlinx-datetime's written
by `IsoText.date` (what `LocalDate.toString()` wrote), and the verification page's address from the
new **`ExportVerifyAddress`** (`data/export/`, a `fun interface`; the app answers it with
`BuildConfig.EXPORT_VERIFY_URL`); every failure is still an answer, never an exception, and the six
receipt rules are unchanged. It is bound in `exportDataModule`; the e2e parent builds it on its
`AndroidCallableFunctions`. **On the iPhone, `platformDataModule` binds every seam `dataModules`
takes** (Task 8j; `di/koin/PlatformDataModule.ios.kt`): GitLive's default instances, the app's
directories, the database on the bundled driver and its fifteen DAOs, the Keychain's store, the
no-op telemetry, the network monitor and the two HTTP clients, and, for what the iPhone does not
have yet, the stand-ins in `di/koin/IosUnavailable.kt` (since phase 4 part D
`di/koin/NoRequestClockJobs.kt`, the one left). At Task 8j these were: nobody signed in, no
push, no Google Calendar, no Cloud Storage (every bucket call an `IOException`), nothing picked, no
background job or notice, no verification address, and no wording (a pairing's thread title and a
school import's titles are stored data a co-parent reads, so no English stand-in is written; asking
threw). A Koin `verify()` of `dataModules` with exactly those types resolves (run once on the JVM in
this task; the iPhone has no `koin-test`). Phase 3's app replaces each stand-in, and its part A
(November 2026) replaced these: the sign-in (`IosFirebaseAuth`, `IosAccountSwitch`,
`IosAccountTraces`, Task 5), the sync (`ForegroundSyncRunner` in place of `NoSyncRequests`), the
wordings (`IosPairingWording` and `IosSchoolImportWordings`, bound in `:shared-ui`'s
`platformUiModule`, in place of `NoWording`) and the push queue (`FirestorePushQueue`, the
`PushDevice` and `PushQueue` half of `NoPush`), all three in Task 6, and the credential sheet
(`IosCredentialSignIn` in place of `NoCredentialSignIn`, Task 9); part B replaced
`NoAccountDeletion` with `IosAccountDeletion` (the `deleteAccount` callable, then the wipe Android's
`AccountDeletionService` does, then the session's end; Task 11); part C replaced `NoStorageBucket`
with `IosStorageBucket` (the iOS SDK's Storage by path, Task 10), `NoPickedFiles` and
`NoRecordPhotoStorage` with `IosPickedFiles` and `IosRecordPhotoStorage` (Task 11), and
`NoReceiptText`, `NoRecordFiles` and `NoExportVerifyAddress` with `VisionReceiptText`,
`IosRecordFileWriter` and `InfoPlistExportVerifyAddress` (Task 12), and in `:shared-ui`'s
`IosPlatform.kt` `NoImages` and `NoQrCodes` with `IosImages` and `IosQrCodes` (Task 9) and
`NoShareSheet`, `NoFilePicker` and `NoCameraCapture` with `IosShareSheet`, `IosFilePicker` and
`IosCameraCapture` (Task 11). Phase 4's part A (accounts) replaced `NoGoogleCalendar` with
`IosGoogleCalendarAccount` (`data/remote/google/`, the same tokens, keys and server exchange as
Android's, the grant revoked through `GoogleGrantRevocation`) and, in `:shared-ui`,
`NoGoogleCalendarSignIn` with `IosGoogleCalendarSignIn` (Google's sheet asking for a server auth
code). Phase 4's part D replaced `NoSchoolImportJob` with `IosSchoolImportJob` (a logging seam: the import runs after every sync, once a day, `DailySchoolImport`). Phase 4's part C (pushes) replaced `NoEventReminders` and `NoSupportReminderJob` with
local notifications (`data/notification/` in `shared-data`'s `iosMain`: `IosEventReminders` and
`IosSupportReminders` over one book, `IosLocalReminders`, which plans both again on start, on every
change of the signed-in uid and after every sync, and keeps the nearest 60 pending, a child support
reminder first; `LocalNotificationCenter` is its narrow seam over `UNUserNotificationCenter`).
It also replaced `NoPush` with `IosPushRegistration` (`data/remote/firebase/`, the push switch and
the FCM token behind `PushTokenBridge.swift`, with `NotificationPermission`) and, in `:shared-ui`'s
`IosPlatform.kt`, `NoPermissions` with `IosPermissions` (the notification permission, and since part E1
the microphone and speech recognition for dictation; the camera is asked by `IosCameraCapture` and the
scanner themselves), and deleted `NoRequestClockNotices` with the phones'
request reminders, which the server sends now (item 42). Still stand-ins on the iPhone:
`NoRequestClockJobs` (`RequestClockScheduler` keeps only `cancelAll`, and the iPhone never queued
a clock's job), and in `:shared-ui` the platform interface's
`NoAppLanguages` (`IosPlatform.kt`); phase 4's part E1 replaced `NoSpeechDictation`,
`NoInviteQrCodes`, `NoQrScanner`, `NoDictation`, `NoOpenUrl` and `NoClipboard`.
ROADMAP MON-24 lists what still stands in. Every `data/…`
path this history does not name as moved is under `app/src/main/java/com/coparently/app/` (the
third exception at the top of this note).

**The data layer reaches the platform only through those interfaces**: a new data-layer class takes `SecurePreferences`, `AppDirectories`, `CrashReporter`,
`Analytics`, `DeviceRegion`, `SignedInUser`, `AuthSession`, `PushQueue`, `PushDevice`,
`PushRegistration`, `AccountConsistency`, `AccountDeletion`, `AccountTraces`,
`RequestClockScheduler`, `GoogleCalendarConnectionSource`, `GoogleCalendarAccount`, `StorageBucket`, `PickedFiles`,
`ExportVerifyAddress` or `RecordFileWriter` rather than `EncryptedPreferences`, a `Context`
directory, `CrashlyticsManager`, `AnalyticsManager`, `FirebaseAuthService`, `FcmService`,
`AccountSwitchGuard`, `AccountDeletionService`, `DeviceTraces`,
`WorkRequestClockScheduler`, `CredentialManagerService`, `FirebaseStorage`, a `ContentResolver`,
`ExportFileWriter` or `BuildConfig`, and logs with `logger.e/w/i/d(TAG, …)`, never
`android.util.Log`. A ViewModel in `:shared-ui` takes the same seams (`AuthSession`,
`PushRegistration`, `AccountDeletion` and `AccountTraces` came with slice 10e, `RecordFileWriter`
with slice 10f, `GoogleCalendarAccount` with slice 11f).

**Where a `presentation/…` or `utils/…` path in this file lives** (MON-24 phase 2, Tasks 9–12,
November 2026; done). **In `shared-ui/`, package unchanged**: a path this file writes as
`presentation/<package>/<File>.kt` — the theme, `common/`, every screen and ViewModel, the platform
interfaces (`platform/`), the navigation (`navigation/`) and `CoPlanlyApp.kt` — or as
`utils/<File>.kt` is `shared-ui/src/commonMain/kotlin/com/coparently/app/presentation/<package>/<File>.kt`
(or `…/app/utils/<File>.kt`). Its test is under `shared-ui/src/commonTest/` (on `kotlin.test`) or
`shared-ui/src/androidHostTest/` (MockK, a `java.time` oracle); the screenshots and the Robolectric
tests stay in `app/src/test/`. The rules and items that name those paths were not reworded; only the
root changed. Three exceptions:
- **`shared-ui/src/androidMain/`**, same package: the Android `actual`s — `theme/Theme.android.kt`,
  `ContrastLevel.android.kt`, `Motion.android.kt` and `AdaptiveDimensions.android.kt`,
  `common/HolidayNames.android.kt`, `ReaderDates.android.kt` and `TwoPane.android.kt`,
  `utils/LocalizedDates.kt` (the `java.time` date and time rules) with the Android halves of
  `utils/ReaderDateText.kt` and `utils/ReaderMoneyText.kt`, `expenses/CurrencyFormat.kt`, and
  `di/koin/PlatformUiModule.android.kt`.
- **`shared-ui/src/iosMain/`**: the iPhone's `actual`s, `platform/IosPlatform.kt`
  (`iosPlatformServices`, `ProvideIosShell` and their stand-ins).
- **`app/src/main/java/com/coparently/app/presentation/`**: what the thin shell keeps
  (`ShellBoundaryTest` refuses any other `@Composable` there, and any `ViewModel`) — `MainActivity.kt`, `widget/`, the previews (`*Previews.kt`),
  and the Android halves of the platform interfaces: `platform/AndroidPlatform.kt` and
  `AndroidQrCodes.kt`, `auth/AndroidCredentialSignIn.kt` and `AndroidAuthErrors.kt`,
  `sync/AndroidGoogleCalendarSignIn.kt`, `settings/AndroidAppLanguages.kt` and
  `SystemDefaultRelaunch.kt`, `pairing/QRScannerActivity.kt`, `QrScannerScreen.kt`,
  `AndroidInviteQrCodes.kt` and `BuildPairingLink.kt`, `export/RecordShareIntent.kt`,
  `chat/DictationLanguage.kt`, and `common/SharedFileViewer.kt`, `SensitiveClipboard.kt` and
  `AndroidPermissionChecks.kt`. Of `utils/`, the app keeps `AppLocale.kt`, `NetworkMonitor.kt`,
  `SwapDateList.kt`, `AndroidReaderClock.kt` (the notifications' dates and money, `:push-wording`'s
  `ReaderClock` on Android), `Extensions.kt` and `PreviewHelpers.kt`.

A new screen, component or ViewModel goes in `shared-ui/` (the hard rule "The Android app is a thin
shell"). How it got there, slice by slice (the history; every rule and every "don't undo" in it
stands): in Task 9's slice 9b the theme moved whole to
`shared-ui/src/commonMain/kotlin/com/coparently/app/presentation/theme/`, package unchanged, with
its tests in `shared-ui/src/androidHostTest/` (JVM, as they were). What only Android can answer is
an `expect` in the common file and the code it was in `androidMain`, beside an iPhone `actual` in
`iosMain`: the system bars (`Theme.android.kt`; nothing on the iPhone until its view controller,
phase 3), `rememberSystemContrastLevel` (`ContrastLevel.android.kt`; standard on the iPhone until
phase 3 decides what "Increase Contrast" means), `rememberReducedMotion` (`Motion.android.kt`; Reduce
Motion on the iPhone) and `adaptiveDimensions` (`AdaptiveDimensions.android.kt`; the window,
VoiceOver and the density's font scale on the iPhone, both through the common `adaptedDimensions`).
**The fonts are Compose Multiplatform resources**: the four Onest files are in
`shared-ui/src/commonMain/composeResources/font/` (no `res/font` any more) and `Type.kt` reads them
with `Font(Res.font.…)` in composition, which on Android opens the same file from the APK's assets
through the same `Font.Builder`. So `Typography` is the type scale **without a typeface** (the
widget reads its sizes and weights), and `CoPlanlyTheme` hands `MaterialTheme` that scale set in
Onest (`rememberAppTypography`); don't put a `fontFamily` back on the plain value, and don't read
`Typography` in composition instead of `MaterialTheme.typography`. `ParentColorChoice.label` is a
`StringResource`, read with Compose Multiplatform's `stringResource`; `LightColorScheme` and
`DarkColorScheme` are public for the widget. From `presentation/common/`, the design system's
primitives and the helpers they draw with moved the same way: `DesignSystem.kt` (its two previews
stay in the app, `DesignSystemPreviews.kt`), `AddItemButton`, `AnswerButtons`, `AppMessages`,
`BannerTone`, `ConfirmationDialog`, `ConnectivityBanner`, `DashedBorder`, `DatePickerField`,
`ErrorState`, `ExpandableDetails`, `FabScrollVisibility`, `InlineBanner`, `InviteCodeText`,
`LargeFontLayout`, `StickyActionBar` and `animations/`. Their own labels are `Res.string`, and
`GroupLabel` uppercases with Compose's `toUpperCase(Locale.current)`, which on Android is the
`Locale.getDefault()` it used. Slice 11a (Task 11) moved the rest that its seams allow, packages
unchanged: `AccountAvatar`, `PhotoStrip` (`PhotoStripStrings` holds `StringResource`s now),
`ZoomableImage`, `SignedInAsRow` and `childinfo/components/MedicalPhotoStrip` (the image seam);
`DiscardGuard` (Compose Multiplatform's `PredictiveBackHandler`, androidx.activity's on Android);
`FamilySwitcher` (`koinViewModel` from koin-compose-viewmodel); `TwoPane` (the window's width through
an `expect`, `screenWidthDp` on Android; `TWO_PANE_MAX_WIDTH`, `WIDE_COLUMN_MAX_WIDTH` and `WideColumn`
public for the app's `TwoPaneTest` and Chat); `ListSkeleton` with `components/SkeletonLoading`;
`RecordPlaceMark`; and the notification and microphone requesters (`PermissionRequesters.kt`, over
`PermissionRequester`; `hasNotificationPermission(context)` and `hasMicrophonePermission(context)`
stay in the app's `AndroidPermissionChecks.kt`). Still in the app, each for its reason:
~~`AuthViewModel` and `SyncViewModel`, whose sign-ins run on an Android activity~~ (both moved in
slice 11f, below); the Android halves of the platform interfaces (`SharedFileViewer`,
`SensitiveClipboard`, which `AndroidPlatform.kt` calls; `PrivacyPolicyLink` and `TermsOfServiceLink`
are gone since slice 11f, their screens reading `AppBuildValues` and `OpenUrl`); the `java.time` users whose signatures carry
`java.time` to their callers (~~`MonthPaging`'s direction and transition, Expenses'~~, moved with
Expenses in slice 11e onto kotlinx-datetime, and ~~`VaccinationListEditor`~~, moved with the child
records in slice 11g), each moving with its screens onto kotlinx-datetime and the date seam; the
`@StringRes` label helpers (~~`BloodTypeLabel`, `PetSpeciesLabel`~~, moved with the child and pet
records in slice 11g, and ~~`CountryPicker`~~, moved with Settings in slice 11f, onto
`StringResource`) and the component that reads them (~~`MedicalProfileEditor`~~, slice 11g), which
move with the screens that pass them ids. **Slice
11c moved the calendar's and the event form's helpers** onto kotlinx-datetime and `StringResource`,
packages unchanged: `Today` (`rememberToday()` and `LocalFixedToday` are kotlinx-datetime days; the
app's `JavaToday.kt` gave the screens that still held a `java.time.LocalDate` the same state
converted, until the calendar's move left it no caller), `PickerDates` (the UTC rule in kotlinx-datetime; the app's
`JavaPickerDates.kt`, a `java.time` overload of `LocalDatePickerDialog` and of
`PickerDates.toPickerMillis` and `fromPickerMillisJava`, served the screens that held a
`java.time.LocalDate` until slice 11g moved its last callers, and was deleted then; the two
androidTest classes convert their fixtures at the call), `components/TimePicker`
(`TimePickerDialog` on a kotlinx `LocalTime`, its dial's 12/24 hours `ClockFormat.is24Hour`, which
`MainActivity` follows from `DateFormat.is24HourFormat` of the activity; the app's `java.time`
overload went with its last caller, the change request form, in slice 11d, and the previews are the
app's `components/TimePickerPreviews.kt`), `AnswerByField` (its clock `kotlin.time`, its times
`ReaderDateText.answerBy`, its reminders line `pluralStringResource`), `HolidayNames` (the reader's
language through an `expect`, `Locale.getDefault().language` on Android; `CzechSchoolBreak.nameRes()`
a `StringResource`), `EventTypeLabel` (`eventTypeLabelRes` a `StringResource`), `FamilyMemberChips`
(the label a `StringResource`), and `MONTH_PAGING_MS` with `monthPagingTween` (`MonthPagingTween.kt`,
a file name of its own, because two modules' files of one name in one package make one JVM class).
`TodayTest` runs in `:shared-ui`'s `commonTest`. **Then the event form** (`event/AddEditEventScreen.kt`
and `EventFormRows.kt`), on kotlinx-datetime throughout: its saved fields hold kotlinx days and times
saved as their ISO text (`common/DateTimeSavers.kt`: `LocalDateSaver`, `NullableLocalDateSaver`,
`LocalTimeSaver`) — **never let `rememberSaveable` put a kotlinx-datetime value in the Bundle by Java
serialization**: that goes through the library's private `writeReplace`/`readObject` proxy
(`kotlinx.datetime.Ser`), which no R8 rule keeps, so a release build could fail to save or restore
the form, where `java.time`'s platform classes were never R8's to touch (11c round 1 review, I1) — its
lines and descriptions through `ReaderDateText`, a new event's id from `kotlin.uuid.Uuid`, its "now"
`wallClockNow()`, `plusHour()` the clock-face hour `plusHours(1)` was, the photo through
`FilePicker.rememberImagePicker` (its content URI kept as text, which Coil maps to the same `Uri`)
and left out where the platform can neither pick nor draw one, its log line through `logger`, and
the strings its lambdas used read in composition. `utils/ValidationUtils` moved with it, its one
caller, without its email and URL checks (Android's `Patterns`; nothing called them). `NavGraph`
parses the route's date with kotlinx-datetime. `EventFormEndTest` and `AddEditEventScreenTest` run
in `commonTest`. **Then the calendar's screens** (slice 11c's second round): all of
`presentation/calendar/` and `calendar/components/`, packages unchanged, on kotlinx-datetime throughout
(the grid's days, the month pager, the day and week pages, the event blocks' times through
`domain/time/WallClock.kt`'s wall-clock arithmetic, `durationUntil` for `Duration.between`), the
month grid on kizitonwose's multiplatform `HorizontalCalendar` 2.9.1 (`MonthView`'s own settle and
`calendarScrollPaged = false` unchanged, design item 5), every text through `ReaderDateText` (a
weekday's or a month's name, `getDisplayName(TextStyle…)` before, is the pattern letters "EEE",
"EEEEE" or "LLLL" over a date of that day or month, the same text provider), Week view's number
`DateRangeHelper.isoWeekNumber` (`WeekFields.ISO`'s, held day by day over seventy years by
`IsoWeekNumberTest`), Compose Multiplatform's `BackHandler`, the pull to refresh's sync through the
data layer's `SyncRequester` (`koinInject`, `SyncWorker.syncNow` on Android, nothing on the iPhone)
and the partial swap's snackbar through `rememberUiTextResolver`. What they read from other features
moved with them: `navigation/CalendarTabTaps` (pure, ahead of Task 12; the bar counts the taps, in `:shared-ui` since Task 12),
`changerequests/SwapMonths` (out of `SwapDayAnswers.kt`), `parentingplan/PlanStrings` (its wording a
`StringResource` now) and `PlanCitationText.kt` (`planCitationLine`, `planCitationShortLine`,
`coParentLabel`, out of the app's `PlanReferenceCard.kt`, which stays), `custody/CustodyModelTypeLabel`
(`labelRes()` a `StringResource`), and `utils/SwapDays.kt` (`SWAP_DAY_SKELETON` and the screens'
`swapDateList(dates)`; the app's `SwapDateList.kt` keeps the overloads that take a locale, for the
push). The app's callers of those read them with Compose Multiplatform's `stringResource`. The
previews are the app's `calendar/CalendarPreviews.kt`. The ten pure calendar tests run in
`:shared-ui`'s `commonTest`; `CalendarScreenshots`, `HomeScreenshots` and `RequestScreenshots`
convert their `java.time` fixtures at the call. Public for the app: `MonthView`, `SwapDaysButton`,
`DaySwapSelectionBar`, `DaySwapSheet`, `DaySwapSheetContent`, `SwapSheetOffer`, `SwapSheetActions`,
`SwapSideGroup`, `isConsecutive`, `CustodyLegend` and `SwapMonths` (the calendar's other helpers stay
`internal`, their tests in the same module). **Then custody's screens** (slice 11d): all of
`presentation/custody/` (the setup screen with its overview and its four parts, the pattern form,
the contact windows, the seasonal layers and their dialog, the children's schedules, the holiday
fairness card, the diff's wording and the preview month), `pairing/CustodyConflictScreen.kt` and
`parentingplan/PlanReferenceCard.kt`, which the custody editors quote, packages unchanged. A day's
name, `DayOfWeek.getDisplayName(TextStyle.SHORT, FULL or NARROW)` before, is `utils/WeekdayNames.kt`'s
`readerName("EEE", "EEEE" or "EEEEE")`, the pattern letters over a date of that day (the same text
provider; checked in nine locales); a date in a style is `readerMediumDate`, or the new
`readerShortDate` and `readerFullDate` beside it (`FormatStyle.SHORT` and `FULL` on Android); a time
`ReaderDateText.time`; the diff's day count Compose Multiplatform's `pluralStringResource`, where it
was `getQuantityString` on the Activity's resources; today `Clock.System.todayIn` in the system zone;
and Back Compose Multiplatform's `BackHandler`, opted in for the setup screen's file so the detekt
baseline's key on its annotations still matches. Public for onboarding and the screenshots:
`CustodyPatternForm`, `CustodyPatternActions`, `createTempModel`, `custodyPreviewText` and
`SchedulePreviewMonth`. **Then the requests' screens** (slice 11d): `presentation/changerequests/`'s
inbox (`ChangeRequestsScreen` with `InboxItems`, its one flat list), its cards (`DaySwapCard`,
`AwaitingEventCard`, the split card, `AgreementRows`, `RequestHistoryGroup`, `FoldedMonth`,
`ProposedSchedulePreview`, `SwapDayAnswers`, `SwapOfferContent`), the clocks' `CardClock` with
`LocalCardClock` and `RequestClockText` (its zone a kotlinx-datetime `TimeZone`), `RequestText`, and
`RequestChangeScreen`, whose saved proposal is a kotlinx-datetime date and times kept as ISO text
(`LocalDateSaver`, `LocalTimeSaver`, the new `NullableLocalTimeSaver`), where it held `java.time`.
Every deadline is `ReaderDateText.answerBy`, every date and time `ReaderDateText` or
`readerMediumDate`, the swap's day list `swapDateList(dates)` (the reader's locale, which the app's
rule keeps equal to the configuration's first). What the inbox reads from screens still in the app
moved beside it: `support/SupportText.kt` (`supportAmount`, through the money seam over
`DecimalText.plain`, and `supportMonth`, out of `SupportScreen.kt`) and
`professionals/ProfessionalRoleLabel.kt` (`ProfessionalRole.labelRes()` a `StringResource`, out of
`ProfessionalText.kt`; the Professionals screens read it with Compose Multiplatform's
`stringResource`). ~~`SplitShares.kt` stays in the app~~: it followed in slice 11e, once its
strings took the percent sign as an argument ("Localization"), and `ChangeRequestsScreen` lost the
`splitSharesText` parameter 11d gave it.
`CardClockTest` and `InboxItemsTest` run in `commonTest` (their names without commas),
`RequestClockTextTest` in `androidHostTest` (it compares with `answerByText`);
`RequestHistoryGroupTest` stays in the app (Robolectric). **Then the family's screens** (slice
11e): `presentation/family/`'s `FamilyScreen` (the tab's hub, design refresh item 4),
`EarlierFamiliesScreen`, `UnassignedRecordsScreen` and `UnassignedRecordsEntries` (the row and Home's
question), with what they read from screens still in the app: `changerequests/SplitShares.kt`
(`splitSharesText`, public, which the inbox, Expenses and Home's pop-up word a split with),
`stickers/StickerViews.kt` (`HomeStickers`, `StickersRow`, `ParentRolePrompt`, `ParentRoleDialog`,
`StickerBadge`, and `roleOrNull` and `senderLine`, public for `MyStickersScreen`), the new
`settings/FamilyDialogs.kt` (`caresForSummary`, `FamilyKindDialog` and `SplitRatioDialog`, out of
`SettingsScreen.kt`, which no longer called them; `internal`, the Family tab being their one caller), and Home's money text, `home/MoneyText.kt`
(`formatMoney` and `balanceCaption`, out of `HomeScreen.kt`, which calls them from the app) with
`home/SettleUpPosition.kt` (its test in `commonTest`). Every amount goes through the money seam's
new `ReaderMoneyText.amount(value: Double, currency)`, which on Android is
`currencyFormat(currency).format(value)`, the call each of them made, and every date through
`ReaderDateText.date`; the unassigned records' snackbar is a `UiText` resolved through
`rememberUiTextResolver()` where it read the Activity's `Context`; `@StringRes Int` labels are
`StringResource`s. `FamilyMoneyCard` is public for the screenshots. **Then the money's screens**
(slice 11e): every file of `presentation/expenses/` but the ViewModels Task 10 moved (`ExpenseScreen`
with `ExpenseList` and its `SwipeToDeleteRow`, `ExpenseSummaryHeader`, `ExpenseAnalytics`,
`AddExpenseScreen`, `SettleUpDialog`, `CurrencySelector`, `ExpenseCategoryLabel`, `CategoryPalette`,
`MonthSwipe`), with `common/MonthPaging.kt` (the month's direction and transition, on a kotlinx-datetime
`YearMonth`). Each `currencyFormat(currency)` the screens held is a `MoneyFormat(currency)` (new,
`internal`, `expenses/MoneyFormat.kt`: the money seam's `Double` and plain-text amounts, which on Android are
that `NumberFormat`), the analytics' shares `ReaderMoneyText.percent`, a payment's amount on the
header's strip plain decimal text (`PaymentStrip.amount`, `DecimalText.plain`, where it was a
`BigDecimal`), "I paid"'s minor units `DecimalText.parseHalfUp` of the double's text (what
`MinorUnits.fromDouble` read through `BigDecimal.valueOf`), each "LLLL yyyy" month title the new
`utils/MonthTitle.kt`'s `readerMonthTitle` (child support's `supportMonth` reads it too) or, in the
settle-up question, `ReaderDateText.pattern`. The expense form's date is a kotlinx-datetime day saved
as ISO text (`LocalDateSaver`), its receipt a content URI or reference saved as text where it was a
`Uri`, its photo the shell's `FilePicker` and `CameraCapture` (`CaptureTarget.RECEIPT`, the same
`cache/receipts/` file and permission flow the form had), its date picker the kotlinx
`LocalDatePickerDialog`, its scan's snackbars read in composition. **The receipt is offered only where
the picker and the image loader are** (`FilePicker.available` and `PlatformImages.available`), and a
photo is **scanned only where the phone reads text** (`ReceiptTextRecognizer.available`, new, true
by default; the iPhone's `NoReceiptText` said false until part C's `VisionReceiptText`, Apple's
Vision on the phone; `ExpenseViewModel.receiptScanAvailable`), the carried note's hiding. Public for the app's tests: `CollapsedMonthSummary` (the screenshots) and
`ReceiptScanEffect` with `ReceiptScanFormState` and `ReceiptScanCallbacks` (`ReceiptScanEffectTest`,
androidTest, its form's date a kotlinx-datetime day now). The header's previews are the app's
`expenses/ExpensePreviews.kt`. `BuildReceiptScanUpdateTest`, `CategoryPaletteTest`,
`ExpenseSummaryChoiceTest`, `MonthSwipeTest` and `MonthPagingTest` run in `commonTest` (kotlinx-datetime
fixtures, names without commas). **Then child support's screen** (slice 11e, `support/SupportScreen.kt`;
`presentation/payments/` has no screen of its own, its strip and cards being the Expenses header's and
chat's): its months through `Clock.System.todayIn`, a due day `ReaderDateText.pattern(…, "d MMMM")`,
the dialog's amount `DecimalText.plain` (what `MinorUnits.toDecimal(…).toPlainString()` wrote), and
**the payer's reminder offered only where this phone runs its job**
(`SupportReminderScheduler.available`, new, true by default; the iPhone's `NoSupportReminderJob` said
false until phase 4 part C's `IosSupportReminders`; `SupportViewModel.remindersAvailable`), the
carried note's hiding. **Then Settings' screens**
(slice 11f): `presentation/settings/`'s `SettingsScreen` (its five groups, design refresh item 4),
`ParentColorDialog` (the picker, `ParentColorPicker` and `CUSTOM_COLOUR` public for the screenshots and
`ParentColorPickerTest`; `GridSwatch`, which onboarding also draws, `internal`), `CalendarFeedScreen`, `DataSourcesScreen` (its
`DataSourcesTest` in `commonTest`, comparing the `StringResource`s' keys) and `RegionDialog`, with
`common/CountryPicker.kt` (its labels `StringResource`s) and `consent/`'s `HealthConsentUi.kt` and
`TelemetryConsentScreen.kt`, and **`SyncViewModel`** (`settingsUiModule`). The phone's half, each
from the shell: links through `OpenUrl` and `AppBuildValues` (the privacy policy, the terms, the data
sources, the version; a row drawn only while its address is set and the phone opens links), the
notification permission through `PermissionRequester`, the calendar link's share and copy through
`ShareSheet` and `SensitiveClipboard` (each offered only where available), its language the reader's
(`readerLanguage()`: on Android `Locale.getDefault()`'s language, which `AppLocale.follow` keeps on
the app's language; the configuration's first locale before 11f) and its days `readerMediumDate`, the
consent's day `ReaderDateText.date(…, "yMMMd")`, the last sync's time `ReaderDateText.time`, and the
language card through the new `AppLanguages` (above; the `AppLanguage` enum moved, its labels
`StringResource`s). **The push switch is offered only where the phone registers for pushes**
(`PushRegistration.available`, new, true by default; the iPhone's `NoPush` said false until phase 4
part C's `IosPushRegistration`; `SettingsViewModel.pushAvailable`), the carried note's hiding. **Google Calendar's sign-in is the
shell's**: `presentation/platform/GoogleCalendarSignIn` (`open()`: opened, unavailable or failed),
provided by `MainActivity` alone through `LocalGoogleCalendarSignIn` (it replaced
`LocalGoogleSignInCallback` and Settings' `onStartGoogleSignIn`), whose Android half,
`AndroidGoogleCalendarSignIn`, builds the sign-in client's intent and launches it through the
activity's result, as `SyncViewModel.createGoogleSignInIntent` and the screen did; the activity hands
the answer to `SyncViewModel.handleSignInResult` as a `GoogleSignInAnswer`
(`CredentialManagerService.signInAnswer(task)`), whose `complete()` is `handleSignInResult(task)`,
redeemed after the ViewModel says "processing", as before. The ViewModel reads the connection, the
token and the two sign-outs through the new `GoogleCalendarAccount` (`data/remote/google/`, in
`:shared-data`; `CredentialManagerService` answers it, so `signOut` keeps its order, the local store
cleared before the network revoke, item 23; the iPhone's `NoGoogleCalendar` connected nothing until
phase 4's part A replaced it with `IosGoogleCalendarAccount`), and the
store through `SecurePreferences`. Settings draws the Google Calendar row only where
`GoogleCalendarSignIn.available`; on the iPhone the shell provides `IosGoogleCalendarSignIn` since
phase 4's part A (an unavailable stand-in, `NoGoogleCalendarSignIn`, until then), through `ProvideIosShell` (`iosMain`, beside `iosPlatformServices`; the 11f
review's I1, since `LocalGoogleCalendarSignIn` throws outside a provider). `SyncViewModelTest` and `SyncStateTextTest`
stay in the app (the first runs over the device's real credential store), so `toSyncState` and
`toUiText` are public. `AppLanguage`'s Android half (`current`, `apply`) is the app's
`AndroidAppLanguages`; `SystemDefaultRelaunch` stays with it. **Then pairing's and onboarding's
screens** (slice 11f): `presentation/pairing/`'s `PairingScreen`, `InvitationView` (public for
`InvitationViewTest` and the screenshots), `PairingLink.kt` and `components/` (`InviteCodeCard`,
`PairedPartnerCard`, `CodeEntryField`; `IncomingInviteCard` was deleted in the December 2026
security audit, with the e-mailed invitations it listed), and `onboarding/OnboardingScreen.kt`.
`pairingLinkFor(code, web)` takes the build's choice as an argument now (the screen reads it from
`AppBuildValues.pairingWebLink`), and the app's `pairing/BuildPairingLink.kt` keeps the one-argument
`pairingLinkFor(code)` over `BuildConfig.PAIRING_WEB_LINK` for `AndroidInviteQrCodes` and the tests,
so the QR and the share text still carry one link (item 37); `PLAY_STORE_URL` and `playStoreUrlFor`
were made public for the friend and professional invitations, which moved to `:shared-ui` in slice
11g, and stay public for the app's `PairingLinkTest`. The invitation's share
sheet and copy go through `ShareSheet` and `SensitiveClipboard` (its text worded through
`rememberUiTextResolver` in a coroutine at the tap, where it read the Activity's `getString`), the
scan through `QrScanner` (`QRScannerActivity` on Android, unchanged), Back through Compose
Multiplatform's `BackHandler`, the paired-since day through `readerMediumDate`, the code's countdown
through `kotlin.time` (whole hours and minutes, as `TimeUnit` truncated them), and the onboarding's
notification question through `PermissionRequester`. **The carried notes**: where the phone draws no
QR (`InviteQrCodes.available`, new, true by default; the iPhone's `IosInviteQrCodes` since part E1, `NoInviteQrCodes` before it;
`PairingViewModel.qrAvailable`) the card draws no QR frame; where there is no share sheet, clipboard
or scanner (the iPhone has the share sheet since part C, and the clipboard and scanner since part E1) the card
offers no Share, no copy (the code stays, the line under
it says only how long it lasts) and the form no scan button; and the onboarding's notification step
offers its button only where the phone asks for the permission. `QRScannerActivity`,
`QrScannerScreen` and `AndroidInviteQrCodes` stay in the app. **Then the sign-in's and the profile's screens, with
`AuthViewModel`** (slice 11f): `presentation/auth/`'s `AuthScreen`, `AuthLegalNotice`, `AuthError` (the
type alone, with an empty companion), `AuthErrorText` (`messageRes()` a `StringResource`) and
`AuthViewModel` (`authUiModule`), and `profile/ProfileScreen.kt`. **The ordering rules are the
ViewModel's own, unchanged**: the save prompt before `onSuccess`, the `finally` that clears
`isLoading`, cancellations rethrown. What it asked of Android goes through three seams. The
credential sheets are the shell's **`CredentialSignIn`** (`presentation/platform/`: Google's id token,
a saved password as a `SavedCredential` whose `toString` hides it, the offer to save), which
`MainActivity` alone provides through `LocalCredentialSignIn` (`AndroidCredentialSignIn` over
`CredentialAuthenticator` on the activity, so the Activity stays on Android's side and the ViewModel
is handed this on each call where it was handed the Activity); the account's calls are the data
layer's new **`AccountSignIn`** (`data/remote/firebase/`, in `:shared-data`; `FirebaseAuthService`
answers it, its four methods `override`s returning `Result<FirebaseUser>` for `Result<Any>`; the
iPhone's `NoAccountSignIn` fails every call); and which `AuthError` an exception is goes through
**`AuthErrors`** (`presentation/auth/`, bound by the app to `AndroidAuthErrors`, whose mappings are the
companion's old ones as `AuthError.Companion` extensions, so `AuthErrorTest` reads them as before; the
iPhone's `NoAuthErrors` calls every failure `Unknown`) — a Koin seam rather than a member of
`CredentialSignIn`, because the password reset has no sheet to be handed. The events are
`data/platform/AnalyticsEvents.kt`'s new `logLogin` and `logSignUp` (Firebase's `login` and `sign_up`
with `method`, as `AnalyticsManager`'s functions of those names logged them; they left it), the reports
`CrashReporter.recordWithContext`. The screen offers Google only where `CredentialSignIn.available`
and a saved password only where `CredentialSignIn.offersSavedPasswords` (which is `available` unless a
platform says otherwise; on the iPhone, since MON-24 phase 3's Task 9, the shell's `ProvideIosShell`
provides `IosCredentialSignIn`: Google's sheet through the app's `GoogleSignInBridge.swift`,
available only with a bundled `GoogleService-Info.plist`, and never a saved-password button, which
iOS autofill replaces; the access token the iOS credential needs beside the ID token waits in
`shared-data`'s iOS `GoogleAccessTokens` for the matching ID token, used once; Google Sign-In's own
session ends with ours, on sign-out and on the first launch after an install,
`SignInProviderSession`, part B's Task 12); the legal notice draws the terms clause and the two
links only while their address is set and the phone opens links (`AppBuildValues`, `OpenUrl`), so the
app's `PrivacyPolicyLink` and `TermsOfServiceLink` are gone. The profile's dates are
`readerMediumDate` and its picker the kotlinx `LocalDatePickerDialog` with the child records' labels
(where it opened the child records' `java.time` `DatePickerDialog`). `AuthViewModelTest` and
`AuthErrorTest` stay in the app (MockK, androidx.credentials, Firebase): the first hands the ViewModel
`AndroidCredentialSignIn` over the mocked authenticator and `AndroidAuthErrors`, so every case still
drives the Android halves. The app's `viewModelModule` is gone with its last ViewModel.
**Then Home's screens, the month in review's and the stickers' shelf** (slice 11g):
`presentation/home/`'s `HomeScreen` (`HandoverHero`, `StatTiles` and `TimelineRow` public for the
screenshots), `AwaitingDialogs`, `ChildrenTodayLines` and `HomeAskQueue` (its test in `commonTest`,
two names without commas), `review/MonthReviewScreen.kt` and `stickers/MyStickersScreen.kt`, packages
unchanged. Their dates go through `ReaderDateText` (`date`, `month` and `dateWithTime`, what
`localizedDate` and `shortTime` wrote over the same days), the review's amounts through
`ReaderMoneyText.amount(value, currency)` (`currencyFormat(currency).format(value)` on Android), the
summary's language through Compose's `Locale.current.toLanguageTag()` (the configuration's first
locale before; the owner's rule makes them one), and the review's month title is capitalised with
`Char.uppercase()`, as the calendar header's is (the five languages' month names capitalise alike
with and without a locale). An activity's feed label is a `StringResource`. The previews are the
app's `home/HomePreviews.kt`.
**Then the family's records** (slice 11g): `presentation/childinfo/` (`ChildInfoScreen`,
`ChildDetailScreen`, `AddEditChildInfoScreen` and `components/`), `pets/` (`PetsScreen`,
`AddEditPetScreen`), `contacts/ContactsScreen.kt` and `guests/GuestAcceptScreen.kt`, with
`common/`'s `MedicalProfileEditor`, `VaccinationListEditor`, `BloodTypeLabel` and `PetSpeciesLabel`
(`labelRes()` a `StringResource`; `BloodTypeLabelTest` in `commonTest`). The child and pet forms'
`DatePickerDialog` (`childinfo/components/`) takes and gives a kotlinx-datetime `LocalDateTime`,
today in the system zone where none is set, so the forms no longer convert; its `androidTest`
(`LocalDatePickerDialogTest`) converts its `java.time` fixtures at the call, as `PickerDatesTest`
does. The photo pickers go through `FilePicker.rememberImagePicker` (the same `PickVisualMedia`,
images only), the strip's add button only where `FilePicker.available`; a new child's or pet's id is a
`Uuid`; the medium dates `readerMediumDate`, the form's date of birth `ReaderDateText.date(…,
"yMMMd")`, and a grant's end the new `readerLongDateAt(millis)` (`readerLongDate`, `FormatStyle.LONG`
on Android, of the instant's day in the system zone). The contacts dial through `OpenUrl.dial`
(`ACTION_DIAL`, as before, and the same snackbar when there is no dialler). A guest link is shared
through `ShareSheet` (its message worded through `rememberUiTextResolver` at the tap), and the guest
sheet offers no Share button where there is none (`GuestInviteSheet`'s `onShare` is null then); the
app's `guestShareIntent` is gone.
**Then the vault, the export and the journal** (slice 11g): `presentation/documents/`
(`FamilyDocumentsScreen`, `FamilyDocumentsContent`), `export/ExportScreen.kt` and `journal/`
(`JournalListScreen`, `JournalEditorScreen`). The vault's document picker and camera go through
`FilePicker.rememberDocumentPicker` (`SharedFilePolicy.CONTENT_TYPES`) and
`CameraCapture.rememberCapture(CaptureTarget.SHARED_FILE)` (the same `OpenDocument`, `TakePicture`
into `cache/shared_files/capture/` and CAMERA permission the screen built), each button drawn only
where its capability is available (the bar not at all when neither is), a missing camera app the
same "camera unavailable" message; a document opens through `OpenUrl.openFile`, its size through
`FileDetails.formatSize`, its day through `readerMediumDate`, and a category's label is a
`StringResource`. The export's range is kotlinx-datetime throughout (no conversion at the pickers),
and a finished file goes to `ShareSheet.shareFile`, whose Android half builds the intent the screen
built (`fileShareIntent` in `AndroidPlatform.kt`; the app keeps `recordShareIntent(file)` over it in
`presentation/export/RecordShareIntent.kt` for `ExportFileWriterTest`). **The export offers its
formats only where the phone draws and shares the file** (`RecordFileWriter.available`, new, true
by default; the iPhone's `NoRecordFiles` said false until part C's `IosRecordFileWriter`;
`ExportViewModel.exportAvailable`, and `ShareSheet.available`), the carried note's hiding. The contacts screen's call button and tappable
rows likewise appear only where `OpenUrl.available` (slice 11g review, I1). **Since 11e/11g a camera
button (the receipt's, the vault's) is drawn only where `CameraCapture.available`**, which on Android
asks whether the phone has a camera: every CI and UI-tour emulator boots with `-camera-back none`,
so the tour's images show neither, and `docs/DEVICE-CHECKLIST.md` §3.34 asks for them on a phone.
**Then the people outside the pair, and the plan** (slice 11g): `presentation/friends/` (the
Friends screen, a friend's card and profile, the friend's calendar, the comparison table, the event
details, the invite sheet and `GuestDurationText`, whose `GuestDurationTextTest` is in `commonTest`),
`professionals/` (the Professionals screen, their calendar and plan, the grant dialog, the invite
sheet and `ProfessionalText`) and `parentingplan/` (`ParentingPlanScreen`, `PlanQuestionSheet`).
`FriendAgendaDay`, `FriendComparisonTable`, `FriendEventDetails` and `FriendInviteContent` are public
for the screenshots; every label helper is a `StringResource`. An agenda day's date is
`readerFullDate`, an event's time `ReaderDateText.time`, an access end the new `readerMediumDateAt`
(`FormatStyle.MEDIUM` of the instant's day in the system zone, beside `readerLongDateAt` in
`utils/ReaderInstantDates.kt`, a file of its own: a top-level function in `ReaderDateText.kt` would
clash with the Android actuals' `ReaderDateTextKt` class), a grant's
"now" `Clock.System.now().toEpochMilliseconds()`. A friend's and a professional's code are shared
through `ShareSheet` (worded through `rememberUiTextResolver` at the tap), and neither sheet offers
Share where there is none (`FriendInviteContent`'s `onShare` is null then); `FriendsScreenTest`
(Robolectric, in the app) composes the screen with the sheet closed, so it reads no platform local.
**Then the school import** (slice 11g): `presentation/school/`'s `ConnectSchoolScreen` and
`SchoolImportScreen`. Back goes through Compose Multiplatform's `BackHandler` (opted in as the
onboarding's is), and the last import's time through `ReaderDateText.dateWithTime` of the instant in
the system zone. **Task 11 is done with it**: what is left under `app/.../presentation/` is
`MainActivity`, `widget/`, ~~`navigation/` (Task 12)~~ (moved, below), the previews and the Android
halves of the platform interfaces.
**Then the navigation, and the thin shell** (Task 12). `presentation/navigation/` moved whole to
`:shared-ui`'s `commonMain` (`NavGraph.kt`, `BottomNavDestination.kt` with `NavigationLayout` and
`navigateToTab`, `ReadablePane.kt`, and `Screen`, split out of `NavGraph.kt` into `Screen.kt`), packages
unchanged, on JetBrains' multiplatform navigation-compose 2.9.2 (the toolchain line). Design items 5,
11, 14 and 19 and the UX overhaul's item 1 are the same code, moved: the `NavHost`'s inset line, its
default push, the tabs' fade-through, `pane()`, the bar from 600 dp to the rail, `topLevelRoutes` and
`navigateToTab`'s back-stack policy. The tabs' labels are `Res.string` (`labelRes` a
`StringResource`; the androidTest walks read it as the app's `R.string` of the same key), the bar or
rail is decided from the common `windowWidthDp()`, and a route argument is read from the
multiplatform `SavedState` through `NavGraph.kt`'s `stringArgument`, `intArgument` and
`booleanArgument`, which answer what `Bundle` did. **An id or a text in a route is encoded by
`domain/text/UriComponent`** (`:shared`), which writes what `android.net.Uri.encode` writes, because
a route a pending deep link carries across a process death is written by one build and read by the
next: `UriComponentParityTest` (the app's Robolectric tests) holds it to `Uri.encode`.
`PushDestination` moved to `:shared-data`'s `data/remote/firebase/` (package unchanged), because the
graph opens it; `PushChannel` and `PushRouting` stay in the app. **The shell's one call is
`CoPlanlyApp(launch: AppLaunch, darkTheme: Boolean?)`** (`presentation/CoPlanlyApp.kt`): the theme,
the navigation controller, the app-wide locals (the palette, the family view, the app messages, the
photo viewer's uid from `SignedInUser`) and `NavGraph`. It is composed inside the shell's providers —
`ProvideAndroidPlatform` with `LocalCredentialSignIn` and `LocalGoogleCalendarSignIn` on Android,
`ProvideIosShell` on the iPhone — and the launch state (`AppLaunch`: the invite codes, the chat link
and the push's screen, no defaults) travels beside `PlatformServices`, not inside it, since the
screenshot frame and `QRScannerActivity` build the platform and launch nothing. `MainActivity`
keeps the AppCompat requirement, the splash (`startDestinationFor`, public for it), `readLaunchIntent`
— which still switches the family **before** it arms any link (item 15) — the Google sign-in
launcher and the credential sheets, and the theme preference it passes in. The ViewModels both read
(`SyncViewModel`, the splash's two) are one instance: `by viewModel()` and `koinViewModel()` resolve
the same key in the activity's store (`ViewModelScopeTest` holds it, both ways round, for the palette's
and the family view's; `SyncViewModel` resolves the same way, untested by name). **`ShellBoundaryTest`** (the app's unit
tests) fails when a file under `app/src/main/java/` declares a `@Composable` outside its short
allow-list (the platform's Android halves, the dictation language, the QR scanner's own screen, the
widget's Glance content and the previews, each with its reason) or a `ViewModel` subclass at all:
a screen or a ViewModel written in the app is one the iPhone will never have.
**A Robolectric test runs `RobolectricTestApplication`**
(`app/src/test/.../testing/`, `@Config(application = …)`): Robolectric installs no content
provider from the manifest, so it hands Compose Multiplatform's resource reader the context its
`AndroidContextProvider` hands it on a device; without it every `stringResource(Res.string.…)` a
test composes throws "Android context is not initialized".
**`UiText` followed in slice 9c** (`UiText.kt`, `ErrorText.kt` and `UiState.kt`, the last on
`kotlinx.io.IOException`, which is `java.io.IOException` on Android): its cases hold Compose
Multiplatform's `StringResource` and `PluralStringResource` (`UiText.Res(Res.string.x, args)`,
`UiText.Plural(Res.plurals.x, count, args)`), `Date` a kotlinx-datetime `LocalDate` and `Weekday`
its `DayOfWeek`, worded by `rememberReaderDates` (an `expect`: `java.time` in the configuration's
first locale on Android, as before; Foundation on the iPhone). `asString()` reads through Compose
Multiplatform, and a snackbar or a Toast resolves through `rememberUiTextResolver()` (see CQ-14 in
Known issues). Every ViewModel, state class and screen that builds a `UiText` names `Res`, with the
same keys and arguments; `sharedFileError` takes a `StringResource` fallback (in `:shared-ui`'s
`SharedFileErrors.kt` since Task 10).
`UiTextParityTest` (`app/src/test/.../resources/`) holds both resolutions to what Android's resources
made of the same samples, in the five languages.
**The shared state and the ViewModels follow in Task 10**, slice by slice (10a: the shared state,
`common/`'s ViewModels and chat; then calendar and event, custody and requests, family and expenses,
settings to sync, the rest), each moved with `git mv` to `shared-ui/src/commonMain/`, package
unchanged, so a screen still in the app imports nothing new. Its test moves with it: to
`shared-ui/src/commonTest/` (on `kotlin.test`) when it uses no JVM-only library, else to
`shared-ui/src/androidHostTest/` (MockK, a `java.time` fixture). Its `viewModelOf` leaves the app's
`viewModelModule` for `:shared-ui`'s `uiModules` (`di/koin/UiModules.kt`, one module per feature,
like `dataModules`), with `platformUiModule` beside it (an `expect`: nothing on Android, where the
app's modules bind what the ViewModels take from the platform; on the iPhone, stand-ins that answer
"not on this phone yet"). Slice 10a moved **the shared state** first, because nearly every ViewModel
reads it: `ParentsSource` (its one log line through the data layer's `logger`), `FamilyKindSource`,
`FamilyMembersSource`, `CoParentOnScreen`, `Loadable`, `FormDraft`, `NamedParent`, `ParentNames`
(`rememberParentNames` reads its three fallbacks through Compose Multiplatform's `stringResource`),
`ParentLabels` and `PhotoOwner` (with `LocalPhotoViewerUid`), whose three sources are `single`s in
`uiModules`' `commonUiModule` now. Then **`common/`'s ViewModels**, the four the whole tree shares
from the activity's level: `ConnectivityViewModel` (on the data layer's `Connectivity`, whose
`online` is `NetworkMonitor`'s `networkStatus` held as a state, in place of `NetworkMonitor`
itself), `FamilySwitcherViewModel`, `FamilyViewViewModel` and `ParentPaletteViewModel`, in
`commonUiModule` too. A moved test that builds a `ParentsSource` uses `androidHostTest`'s copy of
`testParentsSource`; the app keeps its own for the tests still there. Then **chat**: `ChatViewModel`
(its drafts in the data layer's `SecurePreferences`, its "now" from `wallClockNow()` and
`Clock.System`, a message's id from `kotlin.uuid.Uuid`), `SendHold`, `ChatAttachmentViewModel` (the
uid from `SignedInUser`, its thumbnails and `OpenedFile` a kotlinx-io `Path`, which `ChatAttachments`
and `FamilyDocumentsScreen` open as `File(path.toString())`), `ChatEventCardViewModel`,
`ChatSearchViewModel`, `DictationViewModel`, `ReplySuggestionViewModel` with `presentation/ai/`'s
`AiAssistSession`, and `SettleUpPaymentViewModel` (out of `SettleUpPayment.kt`, whose ZXing and share
code stays with the screen; since November 2026 in `presentation/payments/` and `paymentsUiModule`,
beside `SettleUpPanel`, and `SettleUpPayment.kt` is gone), in `chatUiModule`; `sharedFileError` left `SharedFileViewer.kt` for
`SharedFileErrors.kt`, and `data/ai/AiConsentManager` moved to `:shared-data` (`aiDataModule`).
The AI seams are common since December 2026: `aiDataModule` binds `CallableAiAssistRepository`
and `CallableAssistantRepository` over `CallableFunctions` on both platforms, and
`AiAssistAvailability` follows `BuildConfig.AI_ASSIST_ENABLED` on Android and the
`CoplanlyAiAssist` Info.plist key (`COPLANLY_AI_ASSIST`: YES in Debug, NO in Release) on the
iPhone (`NoAiAssist` is gone); dictation is `IosSpeechDictation` since phase 4's part E1. `coParentOnScreen`,
`observeSignedInUser` and `projectedCoParentUid` were public behind `@InternalSharedApi` while
ViewModels in the app called them, and are `internal` again since slice 10f moved the last
(`ParentingPlanViewModel`). Slice 10b moved **the calendar**: `CalendarViewModel` (its
filters and the dismissed custody change in `SecurePreferences`,
under the same keys; its displayed month, query anchor, selection and custody lookup kotlinx-datetime
`YearMonth`s and `LocalDate`s, today from `Clock.System.todayIn` in the system zone, a swap's group id
from `Uuid` and its time `IsoText.dateTimeShortest(wallClockNow())`, the text
`LocalDateTime.now().toString()` wrote) with the pure helpers it reads — `CalendarViewMode.kt`
(`CalendarViewMode`, `ParentFilter`), `CalendarSelection` and `CustodyHelper`, on kotlinx-datetime too
— in `calendarUiModule`. `CalendarScreen` converts at its edge: it reads the month and the selected
day through `collectAsJavaMonth`/`collectAsJavaDate` (a `derivedStateOf` over `collectAsState`, so a
click handler reads the value the ViewModel holds now, as the delegated `collectAsState` did), calls
back with `toKotlinYearMonth()`/`toKotlinLocalDate()`, and `MonthView` and `DayWeekView` hand
`CustodyHelper` their `java.time` day as `toKotlinLocalDate()` (`MiniMonth` did too, until 10c gave
it the model's kotlinx days). The grid's other helpers
(`queryRangeFor`, `DayCellFills`, `OpeningHour`, `SwapSelection`, …) stay with the screens, because
no ViewModel reads them (`MiniMonthModel` moved with the requests in 10c, because
`ChangeRequestViewModel` builds the inbox's mini months, and `eventsByDay` with it, because
`MiniMonthModel` reads it). `CalendarSelectionTest` runs in `commonTest`; the two
ViewModel tests (MockK) in `androidHostTest`, where they keep `java.time` as their oracle. Then **the
events**: `EventViewModel` (the new-event draft and the custom event types in `SecurePreferences`,
under the same keys; the draft written on `Dispatchers.IO`, the common `kotlinx.coroutines.IO`;
every date and time was kotlinx-datetime already) with `EventDraft`, `EventUiState` and
`EventOperation` in its file, and `EventOwnerViewModel` (`custodyParentOn` takes a kotlinx-datetime
day, which `AddEditEventScreen` converts with `toKotlinLocalDate()`), in `eventUiModule`. `EventDraft`
is a stored model, so `:shared-ui` applies the serialization plugin and `check-invariants.js`' checks
4 and 5 read `shared-ui/` too; the R8 probe names it as before. Its photo goes through the domain's
`RecordPhotoStorage`, which the iPhone's `platformDataModule` stands in for with
`NoRecordPhotoStorage` (a data seam, beside `NoStorageBucket`) (every upload and delete an `IOException`: nothing stored, nothing dropped),
until part C replaced the two with `IosRecordPhotoStorage` and `IosStorageBucket`.
`EventViewModelTest` keeps Gson as the oracle for a draft an older build wrote (Gson 2.11.0 in
`:shared-ui`'s `androidHostTest`), and `EventOwnerViewModelTest`'s check of the form's
`autoEventOwner` moved to the app's `AddEditEventScreenTest`, where that function is.
Slice 10c moved **custody**: `CustodySetupViewModel`, which onboarding's schedule step shares (a new
schedule's Monday from `Clock.System.todayIn` in the system zone, the first schedule's id from
`Uuid`, its log lines through `logger`), with the form helpers it reads — `ChildScheduleForm.kt`
(`toPatternModel` public, because `CustodySetupScreen`'s preview calls it; the rest `internal`),
`ChildScope` and `ContactWindowDraft`; `SeasonalScheduleViewModel` (today from `Clock.System.todayIn`,
a new layer's id from `Uuid`) with `SeasonalLayerDraft`; `CustodyConflictViewModel` from `pairing/`,
with `PendingCustodyConflict` and `CustodyConflictResolver`, which `PairingViewModel` still calls
from the app; and `parentingplan/PlanReferenceSource`, which both editors and the requests inbox
read. They are in `custodyUiModule`, the pending conflict and the plan's source `single`s as they were
in `presentationModule`. The two editors take the plan question they were opened with through
`SavedStateHandle`, so `:shared-ui` declares JetBrains' `lifecycle-viewmodel-savedstate` (`api`). Their
public API was kotlinx-datetime already, so no screen converts anything. `CandidateModelTest`,
`ChildScheduleFormTest`, `ContactWindowDraftTest` and `CustodyConflictResolverTest` run in
`commonTest` (seven names lost a comma for Kotlin/Native); the three ViewModel tests (MockK) in
`androidHostTest`, where `java.time` stays their oracle for today.
Then **the requests**: `ChangeRequestViewModel` (the inbox; a swap answer's and withdrawal's time
`IsoText.dateTimeShortest(wallClockNow())`, the text `LocalDateTime.now().toString()` wrote, a
re-offer's group id from `Uuid`, a proposal's diff anchored on `Clock.System.todayIn`, a
professional grant's status read at `Clock.System.now()`), `RequestChangeViewModel` (a request's id
from `Uuid`) and `RequestsSource` with `RequestsState` (today from `Clock.System.todayIn`, the
agreements placed at `Clock.System.now()`, both read per emission as before), in `requestsUiModule`,
`RequestsSource` a `factory` as it was in `presentationModule`. The inbox builds the mini months, so
`calendar/MiniMonthModel.kt` (`MiniMonthModel`, `MiniMonthDot`, `MiniMonthMark`, `MiniMonthGrid`,
`swapMiniMonths`) moved with it on kotlinx-datetime (`YearMonth`, `LocalDate`; `firstDay`/`lastDay`
for `atDay(1)`/`atEndOfMonth()`), and with it `calendar/EventsByDay.kt` (`eventsByDay`, public
because `CalendarScreen` builds the grid's index with it, and `eventsOn`), whose days are kotlinx's
too. The screens convert at their edge: `MiniMonth` draws the kotlinx grid (`date.day`,
`date.yearMonth`, `toJavaYearMonth()`/`toJavaLocalDate()` to format, today compared through
`toKotlinLocalDate()`), `ProposedSchedulePreview` and `SchedulePreviewMonth` hand it
`YearMonth.from(from).toKotlinYearMonth()` and the model's own kotlinx lookup, `CalendarScreen`'s
swap sheet keys its days by the kotlinx days `SwapSides` holds and looks custody up through
`toJavaLocalDate()`, and `CalendarScreen` re-keys `eventsByDay`'s index to `java.time` once per
event list, so `MonthView` and the agenda card read the map they did. The screenshot fixtures gained
`ScreenshotFixtures.custodyOn` (a kotlinx day). `MiniMonthModelTest` and `SwapMiniMonthsTest` run in
`commonTest` on kotlinx-datetime literals; `EventsByDayTest` and the four request tests (MockK) in
`androidHostTest`, converting at the edge where `java.time` stays their oracle.
Slice 10d moved **the family**: `FamilyViewModel` (the Family tab's hub), `EarlierFamiliesViewModel`
with the pure `EarlierFamilies.kt` (`EarlierFamily.lastDay` a kotlinx-datetime `LocalDate`, which
`EarlierFamiliesScreen` formats through `utils/LocalizedDates.kt`'s kotlinx `format` overload, unchanged)
and `UnassignedRecordsViewModel` (its log line through `logger`), with what the hub reads of Home:
`home/MonthMoney.kt`, and `CurrencyAmount`, `MonthSpend` and `MonthSpendDependencies`, split out of
`HomeViewModel.kt` into `home/MonthSpend.kt` (Home's ViewModel reads them from
there). They are in `familyUiModule`, `MonthSpendDependencies` a `factory` as it was in
`presentationModule`. `EarlierFamiliesTest` and `MonthMoneyTest` run in `commonTest` (kotlinx-datetime
literals; four names lost a comma), `FamilyViewModelTest` and `UnassignedRecordsViewModelTest` (MockK)
in `androidHostTest`, beside a copy of the app's `testFamilyViewSource`.
Then **expenses**: `ExpenseViewModel` (a new expense's id from `Uuid`, its log lines — the
`CoPlanlyUpload` and `CoPlanlyReceiptScan` tags included — through `logger`; `selectedMonth` and
`MonthOfExpenses.month` kotlinx-datetime `YearMonth`s, this month from `Clock.System.todayIn` in the
system zone, what `YearMonth.now()` read, and an expense's month `date.yearMonth`; every amount, share,
`splitBasisPoints` snapshot and `splitBetween` decided as before) and `SettleUpViewModel` with
`SettleUpAsk`, `PendingSettleUp` (its month a kotlinx `YearMonth` too) and `SettleUpSend`, split out of
`SettleUpDialog.kt`, whose dialog stays with the screens, in `expensesUiModule`; the member filter's
`toggling` left `FamilyMemberChips.kt` for `common/MemberToggling.kt`. The screens convert at their
edge: `ExpenseScreen` hands `monthPagingTransition` and its month label `toJavaYearMonth()`, and
the payments' calls and `PendingSettleUp` take the month as it is (they converted it with
`toKotlinYearMonth()` before); `SettleUpDialog` formats `pending.month.toJavaYearMonth()`. The
receipt's on-device text goes through the domain's `ReceiptTextRecognizer`, which the iPhone's
`platformDataModule` stood in for with `NoReceiptText` (every scan an `IOException`, so the form
showed its failed-scan message, "Couldn't read the receipt" (`ReceiptScanState.Failed`), and kept
the photo; nothing is sent anywhere, item 10) until part C's `VisionReceiptText`, Apple's Vision on
the phone. The four `ExpenseViewModel` tests (MockK) run in
`androidHostTest`, unchanged but for their location.
Then **payments and child support**: `PaymentsViewModel` and `SupportViewModel`, in `paymentsUiModule`
and `supportUiModule`, on `SignedInUser` for the uid where they took `FirebaseAuthService`
(`getCurrentUid()`, what `getCurrentUser()?.uid` read). The support screen's reminder job goes through
`data/support/SupportReminderScheduler`, which moved to `:shared-data` out of the app's
`SupportReminderWorker.kt` (the app's WorkManager scheduler answers it; the iPhone's
`platformDataModule` bound `NoSupportReminderJob`, which scheduled nothing, while the choice was kept in
the sealed store, until phase 4 part C's `IosSupportReminders`, local notifications, item 9). `SupportViewModel.parseAmount` reads a typed amount through
`DecimalText.parsePositiveAmount` (`domain/money/`, new), which answers what `toBigDecimalOrNull()`
with `signum() > 0 && scale() <= 2` and the app's `MinorUnits.fromDecimal` answered —
`DecimalTextParityTest` holds it to `BigDecimal` over a corpus and 10 000 random texts; the grammar
`DecimalText`'s readers share is the file-private `DecimalGrammar`, so the object stays within
detekt's function count. `SupportAmountTest` runs in `commonTest`.
Slice 10e moved **settings**: `SettingsViewModel` and `CalendarFeedViewModel`, in
`settingsUiModule`. Settings' push switch goes through `data/remote/firebase/PushRegistration` (new
in `:shared-data`: `isPushEnabled`, `setPushEnabled` and the sign-out's `unregisterToken`, which the
app's `FcmService` answers beside `PushDevice`), the account's erasure through
`data/session/AccountDeletion` (new, a `fun interface` the app's `AccountDeletionService` answers,
so the server-first, wipe-after order is the service's own, unchanged), and its two product events
through `Analytics`, as `data/platform/AnalyticsEvents.kt`'s `logNotificationsToggled` and
`logThemeChanged`, the event names and parameters `AnalyticsManager`'s functions of those names
wrote (they left it). The iPhone's `platformDataModule` bound `NoPush` (one object for `PushDevice`
and `PushRegistration`, as `FcmService` is on Android: the switch reads off, turning it on fails,
nothing to detach; since phase 3's Task 6 `PushDevice` is `FirestorePushQueue` and `NoPush` answers
`PushRegistration` alone, until phase 4 part C's `IosPushRegistration` registered a token) and `NoAccountDeletion` (it failed and
wiped nothing, until part B's `IosAccountDeletion`).
Both ViewModel tests (MockK) run in `androidHostTest`, the push mock now a `PushRegistration`. Then
**pairing and onboarding**: `PairingViewModel` (in `pairingUiModule`; its log lines through
`logger`, the accepted invitation's event through `Analytics` as `logInvitationAccepted`, which left
`AnalyticsManager` too) with `PairingErrorText.kt`, whose `pairingMessageRes` now answers a Compose
Multiplatform `StringResource`, so `PairingFormState`'s three messages are `StringResource`s and so
are the friend and professional ViewModels' `errorRes` and `FriendViewModel.saveError`, which read
it from the app (their screens read them through Compose Multiplatform's `stringResource`;
`PairingScreen`'s snackbar through `rememberUiTextResolver`). The invitation's QR code comes from
`presentation/pairing/InviteQrCodes` (new in `:shared-ui`, a `fun interface` taking the code and
answering a Compose `ImageBitmap`), which the app's `AndroidInviteQrCodes` answers with
`QRCodeService` over `pairingLinkFor` — the share sheet's link, with `BuildConfig.PAIRING_WEB_LINK`
staying in the app (item 37) — so `PairingFormState.qrBitmap` is an `ImageBitmap` and
`InviteCodeCard` draws it as it is; `AndroidInviteQrCodesTest` holds the link. `OnboardingViewModel`
(in `onboardingUiModule`) with `OnboardingStep`: its log lines through `logger`, and the finish mark
`IsoText.dateTimeShortest(wallClockNow())`, the text `LocalDateTime.now().toString()` wrote. On the
iPhone the invitation's QR is `IosInviteQrCodes` since phase 4's part E1 (`NoInviteQrCodes` drew none before). `OnboardingStepTest` runs in
`commonTest` (one name lost its commas); `PairingViewModelTest` and `OnboardingViewModelTest`
(MockK) in `androidHostTest`, the first verifying `InviteQrCodes.forInvite` and `Analytics.log`
where it verified `QRCodeService` and `AnalyticsManager`, and without its dead `ValidationUtils`
mock. Then **the session and the profile**: `AuthStateViewModel` (in `sessionUiModule`; the start
destination's one source and sign-out) on three seams — `data/remote/firebase/AuthSession` (new:
`awaitSignedInUid`, `waitForAuthReady()?.uid` with its five-second wait, and `signOutCompletely`;
the app's `FirebaseAuthService` answers it beside `SignedInUser`), `PushRegistration`'s
`unregisterToken` and `data/session/AccountTraces` (new, a `fun interface`, `clearAfterSignOut`; the
app's `DeviceTraces` answers it) — each one call of the sign-out, so its order (the token, the
school tokens, the event reminders, the request clocks' steps, the files, then the session's end) is
still the ViewModel's own, unchanged; and `ProfileViewModel` (in `profileUiModule`; its log line
through `logger`, a save's time `Clock.System.now().toEpochMilliseconds()`, what
`System.currentTimeMillis()` read). The iPhone's `platformDataModule` binds `NoAuthSession` (nobody
signed in; ending a session is nothing to do) and `NoAccountTraces` (nothing kept outside the
database yet). Both tests (MockK) run in `androidHostTest`, the session's mock answering a uid where
it answered a `FirebaseUser`. **Two of the slice's ViewModels stay in the app, on purpose**, until
Task 11 gives the screens their platform interfaces: `AuthViewModel` hands Credential Manager the
`Activity` that hosts its sheets on every sign-in call, and maps `androidx.credentials` and Firebase
Auth exception types into `AuthError`; `SyncViewModel` builds Google Sign-In's `Intent` and reads
its `Task<GoogleSignInAccount>` result, an activity-result flow, through `CredentialManagerService`.
Each moves once its sign-in is behind a platform interface the screen provides (plan, Task 11's
carried notes; both did in slice 11f: `SyncViewModel` behind `GoogleCalendarSignIn` and
`GoogleCalendarAccount`, `AuthViewModel` behind `CredentialSignIn`, `AccountSignIn` and
`AuthErrors`, below).
Slice 10f moves **the rest**. Its first group is **Home, the month in review, stickers and the
consents**. `HomeViewModel` (with `HomeIdentityDependencies`, a `factory`) and
`PutOffAsksViewModel` are in `homeUiModule`, with what Home's ViewModel reads and nothing Android
holds: `HomeFeed.kt`, `ChildrenToday.kt` and `RequestsRow.kt` (`RequestsRowText.parts` and
`relativeDay` take a kotlinx-datetime day, which `HomeScreen` converts from `rememberToday()` with
`toKotlinLocalDate()`; the days between are `daysUntil`, what `ChronoUnit.DAYS.between` counted).
Home's today is `Clock.System.todayIn` in the system zone and its now `wallClockNow()`, the week's
end `plus(HomeWeek.DAYS, DateTimeUnit.DAY)` (`domain/time/WallClock.kt`, java.time's `plusDays`);
its log line goes through `logger`, and "Later" is kept in `SecurePreferences` under the same key.
`HomeAskQueue`, `SettleUpPosition` and the composables stay with the screen (`SettleUpPosition` moved
in slice 11e). `MonthReviewViewModel`
(with `MonthReviewSources` and `MonthReviewAssist`, `factory`s) is in `reviewUiModule`;
`StickersViewModel` in `stickersUiModule`; `HealthConsentViewModel` (its log lines through
`logger`) and `TelemetryConsentViewModel` in `consentUiModule`; `AiConsentViewModel` in
`aiUiModule`. `data/consent/HealthConsentManager` moved to `:shared-data` with the consent's
ViewModel (`consentDataModule`; a consent's time `Clock.System.now().toEpochMilliseconds()`), its
test to `shared-data`'s `androidHostTest`. No new seam. `HomeFeedTest` and `ChildrenTodayTest` run
in `commonTest` (six names lost a comma); the ViewModels' tests and `RequestsRowTextTest` (its
`java.time` fixture converted at the call) in `androidHostTest`. The second group is **the family's
records**: `ChildInfoViewModel` (with `ChildFields`) in `childInfoUiModule`, `PetsViewModel` (with
`PetFields`) in `petsUiModule`, `ContactsViewModel`, `FamilyDocumentsViewModel` and the journal's two
ViewModels, each in its module. The child's and pet's ViewModels take `SignedInUser`, `Analytics`
and `CrashReporter` where they took `FirebaseAuthService`, `AnalyticsManager` and
`CrashlyticsManager` (parameter names kept): the six record events are
`data/platform/AnalyticsEvents.kt`'s `logChildInfoAdded` and its siblings, with the names
`AnalyticsManager`'s functions logged (they left it), and a failure with its identifiers goes through
`CrashReporter.recordWithContext` (new, by default `record`; `CrashlyticsManager` answers it with
`recordExceptionWithContext`, so the custom keys are set as before). `GuestInviteState.errorRes`
is a `StringResource` (`GuestInviteSheet` reads it through Compose Multiplatform's
`stringResource`), and `ChildFields`, `PetFields`, `childForm` and `petForm` were made public for
the editors then still in the app (they moved in slice 11g; narrowing these back is carried to
phase 3, ROADMAP MON-24). `FamilyDocumentsViewModel` asks `SignedInUser` for the uid. The
journal editor's day (`JournalEditorState.entryDate`, `seededDate`, `setDate`) is a kotlinx-datetime
`LocalDate`, which `JournalEditorScreen` converted for the date picker until it opened the kotlinx
`LocalDatePickerDialog` directly; a new entry's id is a `Uuid`
and its times `Clock.System`. The six tests (MockK) run in `androidHostTest`, the pet test verifying
`Analytics.log("pet_updated", …)` where it verified `logPetUpdated()`. The third group is **the
people outside the pair, and the plan**: `FriendViewModel` and `FriendCalendarViewModel`
(`friendsUiModule`), `GuestAcceptViewModel` (`guestsUiModule`), `ProfessionalsViewModel`,
`ProfessionalCalendarViewModel` and `ProfessionalPlanViewModel` (`professionalsUiModule`) with
`professionals/ProfessionalAgenda.kt`, and `ParentingPlanViewModel` (`parentingPlanUiModule`).
`ProfessionalDay.date`, the two calendars' window and `ProfessionalCalendarViewModel.start` are
kotlinx-datetime days (today `Clock.System.todayIn`, the window moved with `plus`/`minus` in
`DateTimeUnit.DAY`), which the two calendar screens convert to format (`toJavaLocalDate()`); a
grant's "now" is `Clock.System.now().toEpochMilliseconds()`. `GuestAcceptUiState.errorRes` and
`ProfessionalsViewModel.actionError` are `StringResource`s (`GuestAcceptScreen` reads the first
through Compose Multiplatform's `stringResource`, `ProfessionalsScreen`'s snackbar the second through
`rememberUiTextResolver`). `ParentingPlanViewModel` reports through `CrashReporter` (`record`) and
logs through `logger`. It was the last ViewModel in the app to call `coParentOnScreen`,
`observeSignedInUser` and `projectedCoParentUid`, so they are `internal` again and the seven files
in `:shared-ui` that opted in to `@InternalSharedApi` for them no longer do. The seven tests (MockK)
run in `androidHostTest`; the app's copies of `testFamilyViewSource` and `testFamilyMembersSource`
are gone with their last users (the app keeps `testParentsSource` for `FriendsScreenTest`). The
fourth group is **the export and the school import**: `ExportViewModel` (`exportUiModule`) and
`ConnectSchoolViewModel` with `SchoolImportViewModel` (`schoolUiModule`). The export's file is
rendered and saved through `data/export/RecordFileWriter` (new in `:shared-data`: `render` and
`save`, the split MON-16 needs), which the app's `ExportFileWriter` answers with `PdfDocument` and its
`FileProvider`, as before; `ExportedFile` moved with the interface and holds the `content://` URI as
text, which the share sheet and `ExportFileWriterTest` read back through the app's
`ExportedFile.contentUri` (`Uri.parse`, the same `Uri`). The export's range (`ExportUiState.from`,
`to`, `setFrom`, `setTo`) is kotlinx-datetime, which `ExportScreen` converted for its pickers until
slice 11g (no conversion since); the
zone `TimeZone.currentSystemDefault()`, today `Clock.System.todayIn`, the default start three months
back with `minus(3, DateTimeUnit.MONTH)` (java.time's `minusMonths`, the day clamped the same way).
`ConnectSchoolViewModel`'s town filter folds case with `lowercase()`, what `lowercase(Locale.ROOT)`
did. The iPhone's `platformDataModule` bound `NoRecordFiles` (it said `available` false, so the
screen offered no format since slice 11g, while the Family tab's, Earlier families' and the chat's
ways into the export were still drawn; part C's `IosRecordFileWriter`, a CSV and a PDF drawn with
`UIGraphicsPDFRenderer`, made both real) and the school directory over its own client, as it binds the
Bakaláři client. The three tests (MockK) run in `androidHostTest`. **Task 10 is done but for
`AuthViewModel` and `SyncViewModel`**, which stay in the app until Task 11 (above); the app's
`viewModelModule` holds those two alone (both moved in slice 11f, and `viewModelModule` with them).

**What a moved screen asks of the phone goes through `presentation/platform/`** (MON-24 phase 2,
Task 11, slice 11a). One interface per capability in `:shared-ui`'s `commonMain` — `ShareSheet`,
`FilePicker`, `CameraCapture`, `QrScanner`, `Dictation`, `PermissionRequester`, `OpenUrl` (links,
a shared file in a viewer, the dialler, a mail draft, the app's settings), `SensitiveClipboard`,
`AppBuildValues` (what screens read from `BuildConfig`), `FileDetails` (a picked file's name and
size, a size in the reader's words; slice 11b), `QrCodes` (a QR matrix from text, and the code
shared as a picture: ZXing and a PNG through the file provider on Android, the settle-up card's
payment code; slice 11b) and `AppLanguages` (the language picker's choice and its applying:
AppCompat's per-app locale on Android, `AndroidAppLanguages`, with `SystemDefaultRelaunch` below 13;
none on the iPhone, whose own Settings app sets it; slice 11f) — each with `available`, so a screen draws
no affordance the phone cannot keep (design item 8). They reach the screens through one
`staticCompositionLocalOf` each, provided together by `ProvidePlatform(PlatformServices(…))`, whose
constructor has no defaults, so a shell cannot leave one out. The app's `ProvideAndroidPlatform`
(`app/…/presentation/platform/AndroidPlatform.kt`) builds them from the Activity with the Android code
the screens called (`Intent.createChooser`, the activity-result contracts, `QRScannerActivity`,
`OnDeviceSpeechDictation`'s rule, `copySensitive`, `openSharedFile`, `BuildConfig`); `MainActivity`,
`QRScannerActivity` and the screenshot frame (`ScreenshotFrame`) wrap their content in it. The
iPhone's `iosPlatformServices(buildValues)` (`iosMain`) answers with the iPhone's own where it has
one (since part C the share sheet, the pickers, the camera, the images, the file details and the
payment codes) and with stand-ins that are not available until phase 4 for the rest, and its `ProvideIosShell(buildValues, credentialSignIn, googleCalendarSignIn, content)` provides those with
the two locals `MainActivity` provides on its own (`LocalCredentialSignIn`, `LocalGoogleCalendarSignIn`),
as the app's `IosCredentialSignIn` (Task 9 of phase 3) and `IosGoogleCalendarSignIn` (phase 4, part A): with `CoPlanlyApp` inside it (Task
12), the one call the phase-3 view controller makes. Three things not to undo. **A local read outside the provider throws** — no
"unavailable" default, which would hide a feature in production with no test noticing; a test that
composes a screen provides the platform as the app does. **`AndroidPlatformTest`** (the app's,
Robolectric) reads every local of `PlatformLocals.all` through `ProvideAndroidPlatform`, and
`PlatformServicesTest` (commonTest) holds `PlatformServices.providedValues()` to that list, so a new
capability goes in all three places. And **a capability's Android half is today's code**, moved, not
rewritten: a screen that moves to it keeps its behaviour, so check its old call against the
interface's Android half when it moves (the vault's camera button, which never asked whether the
phone has a camera, now has `CameraCapture.available` to ask).
**Every image a screen loads goes through `AppImage`** (`PlatformImages`, the image seam, slice 11a),
never Coil itself: on Android `CoilImages` in `AndroidPlatform.kt` is the Coil 2 call each screen made
(`AsyncImage`; `SubcomposeAsyncImage` when a placeholder is given, the account picture's initial;
`Size.ORIGINAL` with a crossfade for `fullResolution`, the zoomable viewer's), with the app's
`ImageLoaderFactory` and `RecordPhotoFetcher` unchanged; a placeholder and `fullResolution` may be
asked for together. Coil 3 is not part of MON-24 phase 2. `PlatformImages` says whether it is
`available`: a stand-in says no (the iPhone's did until part C's `IosImages`), so a screen whose
point is the image (the photo strips, an attachment's thumbnail) leaves it out, and an image drawn anyway keeps its place and draws its
placeholder. `PreviewWrapper` provides the platform too, so a moved screen's preview does not throw.
**Chat's screens followed in slice 11b**, each with `git mv` to `:shared-ui`'s `commonMain`, package
unchanged, so `NavGraph` calls `ConversationsScreen` and `ChatScreen` as before: every file of
`presentation/chat/` (the thread, the list, the bubbles and their hosts, the composer and its menu,
dictation's controls, the report and the overflow, search, the templates sheet, the reply row, the
settle-up block and the card texts), with what they draw from other features —
`event/EventPreviewSheet.kt` (a chat card opens the event's preview), `ai/AiConsentUi.kt`,
`stickers/StickerText.kt` (its resources `StringResource`s; the app's sticker screens read them
through Compose Multiplatform's `stringResource`) and `domain/model/MessageTemplate.kt`. What they
asked of Android goes through the platform: the attachment picker through `FilePicker` (its entry
left out where there is none), the picked file's name and the chip's size through `FileDetails`, a
file in a viewer and a report's mail draft through `OpenUrl` (the report offered only where
`OpenUrl.available`; the support address from `AppBuildValues`), the IBAN through
`SensitiveClipboard`, the payment code through `QrCodes`, dictation's language and availability
through `Dictation`, the app's settings through `OpenUrl.openAppSettings`; dates through
`ReaderDateText` and `readerMediumDate`, amounts through `ReaderMoneyText`, the thumbnail as its
kotlinx-io `Path` through `AppImage` (left out where `PlatformImages.available` says no); Back while
searching through Compose Multiplatform's `BackHandler`; the reply's language through Compose's
`Locale.current`, which `AppLocale.follow` makes the app's; a template's body read in composition
and a report's subject and body through `rememberUiTextResolver`. Still in the app: the previews
(`presentation/chat/ChatPreviews.kt`) and `rememberDictationLanguageTag`
(`presentation/chat/DictationLanguage.kt`, AppCompat's per-app choice and the phone's locales).

A new domain file goes to `shared/` unless it needs one of those, since the iPhone app can use
nothing that stays in `app/`. `internal` stops at the module, so a shared declaration that is public only for a caller
still in the app carries `@InternalSharedApi` (`domain/InternalSharedApi.kt`, an error-level
opt-in) until that caller moves; today none in `shared/` (`UnansweredRows` is `internal` again
since `RequestInbox` moved, Task 8e, and `ClocksAt.governing` lost its marker when
`OtherFamiliesSignals` moved to `shared-data`, Task 8h — public, since that is another module), and
in `shared-data/` `EventDocument`
(the events and revisions wire contracts, in `shared-data`'s `wire/` since Task 8j and so compiled
by the app's tests too, and `:shared-ui`'s `ChatEventCardViewModelTest`, since Task 10;
`StampedFamily` is `internal` again since `SyncService` moved, Task 8g), `toReminderEvent`
(`DueReminders` and `ReminderRearm`), `RequestTime.of` (its one caller `RequestsSourceTest`, in
`:shared-ui` since slice 10c; `minuteTicks` beside it is public without the marker, because its caller,
`AnswerByField`, is presentation code that stays in another module and so it never becomes
`internal` again, as `governing`), and
`ChatMappers`' entity and document mappers (the R8 probe and the messages wire contract; the mark
mappers are `internal` again since the other families' signals moved, Task 8h, and the export's
reader moved in Task 8i), `SchoolConnectionCodec` (the app's `GsonParityTest` and
`SchoolConnectionStoreTest`), `BakalariAuthorizer.on` and `SchoolImporter.on` (the school tests, in
the app, over the app's `EncryptedPreferences`),
the four pet mappers in `PetMappers.kt` (the pets wire contract, which sits in `wire/` and so is
compiled by the app's tests too), the four child mappers in `ChildInfoMappers.kt` (the `child_info`
wire contract, in `wire/` like the pets' since Task 8g, and `ChildInfoRepositoryImplTest`, in the
app), the four expense mappers in
`ExpenseMappers.kt` (the expenses wire contract, in `wire/` like the pets'),
`ChatMirror.mirror` (the on-screen
e2e tests, which start the mirror themselves), and the engine overload of `httpClient` and
`GitLiveFirestoreClient`'s `plainToGitLive` (the R8 probe); and none in `shared-ui/`
(`CoParentOnScreen.kt`'s `coParentOnScreen`, `UserRepository.observeSignedInUser` and
`User.projectedCoParentUid` carried the marker through Task 10 while ViewModels in the app called
them, and are `internal` again since slice 10f moved the last, `ParentingPlanViewModel`). This list
is the one place they are recorded; `InternalSharedApi`'s KDoc points here.

Data flow: UI → ViewModel → UseCase → Repository → Room (source of truth) → Firestore sync.

### Things that are easy to get wrong

1. **Room schema changes** require: entity change → version bump in `CoPlanlyDatabase` →
   a migration → the Regenerate workflow for the schema. Exported schemas live in `app/schemas/`,
   written there by Room's processor in `shared-data` (`room.schemaLocation`). **Where it all
   lives since MON-24 phase 2** (Room for Kotlin Multiplatform): the entities, DAOs, `Converters`
   and `CoPlanlyDatabase` in `shared-data/src/commonMain/`, the same on Android and the iPhone; the
   41 legacy migrations up to 46 in `DatabaseMigrations` in `shared-data/src/androidMain/`,
   unchanged and Android's alone (an iPhone database is always created at the current version, so
   it never runs them; `ALL_MIGRATIONS` registers them). **A migration from 47 on is written in
   `commonMain` against `SQLiteConnection`** (`connection.execSQL(…)`, never
   `SupportSQLiteDatabase`) and added by both platforms' builders: Android runs it through
   SQLCipher's open helper, in Room's compatibility mode, which `ConnectionMigrationOnSqlCipherTest`
   proves on the emulators. **47 is the first** (`MIGRATION_46_47`, a child's portrait,
   `child_info.photo`): `data/local/CommonMigrations.kt` holds it in `COMMON_MIGRATIONS`, which
   `coPlanlyDatabaseBuilder` adds after the legacy chain and `IosDatabase.kt` adds alone — a new one
   joins that array. `MigrationTestHelper.runMigrationsAndValidate`'s support-SQLite path calls
   `migrate(SupportSQLiteDatabase)`, which a common migration cannot override, so
   `CoPlanlyDatabaseMigrationTest` opens such a step through Room itself
   (`migration46To47_givesEveryChildAnEmptyPortrait`). A column's stored text is fixed: a date
   column goes through `Converters` (`IsoText`), never `kotlinx.datetime`'s own `toString()`.
2. **Event editing must preserve fields.** `AddEditEventScreen` keeps a snapshot of the
   loaded event and uses `copy()`. Never rebuild an `Event` from scratch on save —
   that wipes `sharedWith`/`permissions`/`createdByFirebaseUid` (this was a real bug).
   **The form edits a start date, an end date and an All day switch** (October 2026, owner
   request). The end date is kept as `endDaySpan`, the days after the start date, so a later start
   date carries the end along; a day before the start is refused by the form's check, never moved.
   **There is no owner choice on the form** (21 October 2026, tester feedback): a new event takes
   the parent the family's schedule gives its start date to, an accepted swap first, else the
   creator (`autoEventOwner`, `EventOwnerViewModel`); an edit keeps its owner. The two owner cards
   survive only as the escape for an account whose own slot never resolves
   (`showParentOwnerSelector`). **Every shared event a parent adds waits for the other parent's
   answer, on any day** (owner decision, 9 December 2026, after the meeting with Zuzana;
   `EventAcceptanceTransition.required`: paired and not private). It reverses two earlier rules:
   only an event on the co-parent's day used to wait, and an event marked **important** landed at
   once and pushed `event_important`. The important switch left the form; `Event.isImportant` is
   carried for older builds, which may still send it and its push, and nothing in this build writes
   or acts on it (`landedIfImportant` is gone). A quiet write (`announce = false`, the school import)
   never asks: the repository calls `required` only for an announced save. The co-parent is told by
   the event's chat card, whose push the server no longer mutes, since this build's events are never
   important (`announcedByItsOwnPush`).
   An all-day event is saved from the start date's midnight to the end date's 23:59
   (`formStartDateTime`, `formEndDateTime`, `AllDayEvent.LAST_MINUTE`): the shape the Google and
   school imports write and `AllDayEvent` reads. The schema has no all-day flag and needs none, so
   an older build reads such an event unchanged; don't add one. The new-event draft carries both
   (`EventDraft.endDaySpan`, `allDay`, read as 0 and false from an older draft).
3. **Private events (`isPrivate`)** must never be written to Firestore. Both
   `EventRepositoryImpl` and `SyncService` filter them — keep any new sync path consistent.
4. **Recurring events** are stored once and expanded to occurrences at query time via
   `RecurrenceExpander` (wired in `EventRepositoryImpl.getEventsByDateRange`).
   Occurrences share the master event id — don't use the id as a unique list key.
   **A custom recurrence is an RFC 5545 rule in the same field** (owner, 9 December 2026, after the
   meeting with Zuzana; `domain/usecase/RecurrenceRule.kt`, the form's "Custom…",
   `presentation/event/CustomRepeat.kt`): `RRULE:FREQ=…;INTERVAL=…;BYDAY=…;COUNT=…` in
   `recurrencePattern`, every N days, weeks or months, chosen weekdays, "the n-th (or last) weekday
   of the month", and an end after N times; the end date stays `recurrenceEndDate`, never `UNTIL`.
   Only that grammar parses, so a rule this build writes is one it expands and the calendar feed
   hands on unchanged (`customRrule` in `functions/calendar-feed.js`, which mirrors it: change
   both). The start always counts as the first occurrence, as RFC 5545 says. An older build reads
   the text as an unknown pattern: the first occurrence alone, no schema or wire change.
5. **The Firestore document schema for events** is defined in one place, `data/sync/EventDocument.kt`:
   `fromEvent` (what `EventRepositoryImpl.toFirestoreMap()` delegates to), `uploadDocument`
   (`SyncService`'s `set()` of a queued row — which dropped `reminderMinutes` until the wire contracts
   below caught it) and `toEntity`, the reader. `SyncService`'s conflict-branch `update()` map must stay
   in sync with them.
   **Every JSON text the app stores goes through `StoredJson`** (`domain/serialization/`, MON-24) —
   the Room columns that hold lists, maps and models, the event draft, the revision outbox, the
   school connection and the medical profile's map in `toFirestoreMap()`. It replaced Gson and
   writes **byte for byte** what Gson wrote on a phone (HTML escaping, nulls left out, defaults
   written, the JVM's `Double.toString` layout on every platform, and a class's keys **sorted by
   field name** — `GsonFieldOrder`: ART returns a class's fields in dex order, which is by name, so
   that is the order Gson wrote on every phone, while a JVM's declaration order never reached one),
   and reads what Gson read: unknown keys, a
   quoted number, and a field Gson left at the JVM's default — a missing or null required property
   reads as 0, false or an empty text, list or map instead of a null in a non-null type. Two
   things not to undo. **The text is not kotlinx's own**: `GsonShapedText` prints it, because rows
   already on phones are compared whole (`mirrorIntoRoom`) and read by older builds. **Gson stays
   the oracle in the tests**: `GsonDeviceParityTest` (androidTest, every emulator leg) compares each
   model with Gson 2.11 on ART itself; `GsonParityTest` (the app's and the shared module's JVM tests)
   compares every model, and every wire-fixture value that went through Gson, with Gson configured
   as each call site was, its class keys re-sorted by name (`ArtFieldOrder`, because HotSpot's
   order is not a phone's); and `StoredJsonVectorsTest` pins that output as literals so the iPhone's
   simulator is held to it too. A new stored model is `@Serializable`, gets a case in both and one
   in the R8 probe (`R8JsonProbe`), and its JSON never goes through anything but `StoredJson`.
   **A wire-format change arrives with its fixture diff** (September 2026) — how "a co-parent on the
   previous build" is checked without a second phone. `app/src/test/resources/wire/` is the contract
   between builds: `wire/<collection>/` holds documents *other* builds write, by hand — older shapes
   with keys missing, newer ones with unknown keys, `FamilyMemberRef`s and codec versions (`C2;…`,
   `L2;…`, `p2|…`) — and `wire/current/<collection>/` holds what *this* build writes, generated.
   `WireContractTest` (`shared-data/src/commonTest/kotlin/com/coparently/app/wire/` since MON-24
   phase 2, Task 8a, with the harness, on kotlinx-io; the fixtures stay where they were, and Gradle
   hands `shared-data`'s tests their absolute path in a generated `WireFixtureLocation`) runs every
   fixture through the
   production reader and writer of its collection (one `WireContract` each: `events`,
   `custody_models`, `messages`, `child_info`, `pets`, `expenses`, `event_versions`; `budgets` lost
   its contract with its client, September 2026) and
   checks that it reads what `reads` says (or is skipped, where `skipped` says why), and that a
   read-then-write loses exactly the paths `notPreserved` declares, each with its reason — so an
   unreadable codec entry, an unknown member or a proposal's citation that stops surviving turns it
   red, and so does a loss that was fixed but is still declared. `CurrentWireFixturesTest` fails when a
   writer's output no longer matches `wire/current/`: regenerate with
   `UPDATE_WIRE_FIXTURES=1 ./gradlew :app:testDebugUnitTest --tests '*CurrentWireFixturesTest*' --rerun`
   and review the diff like a screenshot baseline. **Two modules run the harness**: a contract moves
   to `shared-data`'s `wirecontracts/WireContracts` when its writer does (custody, request clocks,
   pets, expenses, children, events and revisions — `PetWireContract` joined in Task 8d, once the pet mappers
   became top-level functions, and makes its one wall clock from a UTC instant so it reads in any
   zone, `ExpenseWireContract` in Task 8f, the same way, reading no wall clock at all, and
   `ChildInfoWireContract` in Task 8g, once `SyncService`, the second writer of `child_info`, moved,
   with its wall clock made as the pets' is, and the events and revisions contracts in Task 8j, once
   they read through kotlinx-datetime and `StoredJson` rather than Gson and `java.time`, with their
   `updatedAt` wall clocks made as the pets' are; so every contract but the messages' runs in both;
   `MessageWireContract` moved beside the harness with its writer in Task 8b but is listed
   in the app's suite alone, because a legacy chat timestamp reads in the reader's zone and only the
   JVM suite sets that zone to UTC), and the app's unit tests compile the same harness files and run every contract through
   the app's own `WireContracts` — which is what the command above regenerates and what the
   `upgrade` job's `:app:testDebugUnitTest --tests '*WireContractTest*'` runs. Every contract stays in the
   app's list, moved writers included: that list is `complete = true` and is the one the `upgrade` job runs. **The other direction runs in the `upgrade` job**:
   it copies this branch's `wire/current/` into the base checkout and runs the *base's own*
   `WireContractTest` over it, so the previous build's code reads what this one writes and writes it
   back; a key an older build may lose that way must be declared in `CurrentWrite.olderBuildsMayDrop`.
   Three things to know. **A new top-level key is not safe from an older build**: these collections
   are rewritten with `set()`, so anything a newer build must not lose goes in a list older builds
   carry verbatim (items 24, 30, 33), not in a new key — the fixtures record what drops today (an
   unknown top-level key everywhere, an unknown `medicalProfile` field, a pet species read as
   `OTHER`, a swap in an unknown state), and a newer expense category makes the whole expense
   invisible to an older build. **A new synced collection or full-document writer gets a contract and
   fixtures** — `CurrentWireFixturesTest` also fails on a contract without hand-written fixtures. And
   **it is not the device check**: real sync timing, the older build's screens and the conflict rule
   stay in `docs/DEVICE-CHECKLIST.md` §3.5, §3.11 and §5.3.
6. **Calendar query ranges** come from `queryRangeFor()` in `CalendarScreen.kt` —
   extend that function instead of inlining new range math.
7. **View modes** are `MONTH, WEEK, DAY` (roadmap order). There is no 3-day view anymore.
8. **Holidays come from the parent's country** (MON-13). `domain/holidays/HolidayCountry` maps a
   stored `users.countryCode` (schema 33, `NOT NULL DEFAULT 'CZ'`, so every pre-existing account
   is Czechia) to a `HolidayProvider`; the calendar reads that, never a provider directly. Three
   rules. **A country with no table draws no holidays**, and the picker says what each country
   draws (`HolidayCountry.coverage` → `coverageNote()`), because drawing Czech holidays for a
   German family is the bug this replaced and drawing nothing — or less than the row implies —
   silently would be design item 8's forbidden affordance. Czechia, Slovakia, Germany (the nine
   nationwide days, plus the chosen Land's own — below), Austria and Russia (statutory art. 112
   days, no annual transfer decree) have tables; **Ukraine deliberately has none** — its holidays are not days off under martial
   law, and the row says so. **School vacations are sourced, never invented** (September 2026):
   Czechia's are computed (`CzechHolidays`); Slovakia's and Austria's *nationwide* periods, each
   **Slovak kraj's** spring week (`SlovakRegion.kt`) and each German **Land's** list are dated
   tables (`SchoolVacation.kt`, `SlovakHolidays.kt`, `GermanSchoolVacations.kt`) from
   the OpenHolidays dataset (`github.com/openpotato/openholidaysapi.data`, ODbL 1.0 — the official
   KMK/BMBWF/MŠVVaM sites and the APIs are blocked from cloud sessions, the GitHub data repo is
   not), read at a pinned commit by `tools/generate-school-vacation-fixture.py` and held period by
   period by `SchoolVacationReferenceTest`. From school year 2025/26 to whatever the dataset
   publishes — no extrapolation. What is set per region the app does not model stays out: Austrian
   semester and summer breaks (by Land; the dataset's later ones are all `Provisional`), and
   Germany without a Land and Slovakia without a kraj draw no regional breaks. Russia has none. Day view
   labels a school-vacation day and the month grid underlines it; the grid reads
   `HolidayProvider.schoolVacationDaysInRange`, not the `holidaysInRange` map, because that map
   names a public holiday first and would break the line over Christmas. The OpenHolidays data's
   ODbL 1.0 attribution lives in Settings → App → Data sources and licences
   (`DataSourcesScreen.kt`, held by `DataSourcesTest`); a new dataset gets a row there.
   The tables were written against the Python `holidays` library (September 2026, superseding the
   August decision to wait for verified data — this is that data) and are **pinned to it**:
   `HolidayReferenceTest` compares every date and name, 2020–2035, with a fixture generated by
   `tools/generate-holiday-fixture.py`. Change a table by regenerating the fixture, never by
   editing both sides to agree.
   **The country is a property of the person, not the family**: two separated parents can live in
   two countries. The cost is that the school-vacation strips follow the viewer too, which is
   recorded rather than hidden. And **`Holiday.nameLocal` carries `localLanguage`** — the UI shows
   the local name when the device language matches and English otherwise, which is what
   `MonthView` already did, hardcoded to `"cs"`. **Since L-8 (September 2026) there is one
   exception and one function**: a recurring Czech school break (`CzechSchoolBreak`, which the
   table builds its names from) is worded from `country_strings.xml` in the reader's language, and
   every screen names a holiday through `presentation/common/HolidayNames.kt`'s
   `holidayDisplayName` — don't re-inline the language comparison. `CzechHolidays` itself is unchanged: pure,
   computed, Easter via computus (now shared as `gregorianEasterSunday`), the nationwide MŠMT
   vacations, and the district-dependent spring break still intentionally excluded.
   **A region sits under the country, and only where it changes the grid** (schema 35,
   `users.regionCode`, nullable = nationwide). `HolidayProvider.regions`/`forRegion` and
   `HolidayLocation` carry it; the calendar reads `HolidayLocation.provider`, and
   `HolidayCountry.regionOrNull` drops a code that is not the country's, so a parent who moved
   from Germany to Austria never keeps drawing Bavaria. **A region code means nothing
   without its country** — `NI` is Lower Saxony and Nitra — so the UI names a region by
   `HolidayCountry.regionNameRes(code)`, never by code alone. Two countries have regions: a German
   **Land** adds both its public holidays and its school vacations; a Slovak **kraj**
   (`SlovakRegion`, the dataset's eight codes, named in Slovak and not translated) adds only its
   spring week (jarné prázdniny) — Slovak public holidays are national, which
   `HolidayReferenceTest` checks for every kraj, so Slovakia has no `--regions` fixture. The
   picker's label, summary and note are worded per country (`CountryPicker.kt`'s
   `RegionWording`), and the row appears for any country whose `regions` is non-empty. Austria's Länder add no *public* holiday in
   the reference data (the patron-saint days are bank holidays) and no *final* school dates past
   2025/26, so it gets no picker — a row that changed nothing is item 8 again. The picker's note
   reads `HolidayCountry.coverageIn(region)`, so "school vacations" appears for Germany only
   once a Land is chosen and Slovakia asks for a kraj to add its spring holidays. The German
   states are pinned by a second fixture (`--regions`, only what each state *adds*), the kraje by
   `SK-<kraj>` keys in the school-vacation fixture, and the
   library's `catholic` category and the Augsburg pseudo-state are excluded on purpose —
   `GermanState`'s KDoc says why. The Room schema JSON for v36 (which carries this column) is exported by the Regenerate
   workflow, not by hand.
9. **Reminders** are scheduled through the `ReminderScheduler` domain interface, hooked into the
   event use cases — schedule on create/update, cancel on delete — **and into the sync's event
   download** (`SyncService.rearmReminder`: the co-parent's events remind too, a downloaded
   tombstone cancels). A reminder is for **one occurrence**: `domain/notification/ReminderPlanner`
   picks the next one whose reminder time is still ahead through `RecurrenceExpander`, and
   `DueReminders` re-checks it against Room when due (`ReminderPlanner.isOccurrence`) and then arms
   the next, so a weekly event reminds every week. `cancelAll()` runs at sign-out, account switch
   and deletion, because the reminder reads the title from Room and Room survives sign-out; `null`
   `reminderMinutes` is "no reminder". **A new event opens with a 30-minute reminder** (owner
   decisions, 9 November 2026, and 24 November 2026 for half an hour rather than an hour;
   `DEFAULT_REMINDER_MINUTES` in `AddEditEventScreen`, in `:shared-ui`),
   which the parent can set to None; an edit keeps what the event holds, and imports set none.
   **A reminder is an alarm, on the minute** (owner decision, 9 November 2026: a 30-minute reminder
   arrived 25 minutes before the event). `EventReminderScheduler` arms one `AlarmManager` alarm per
   event through `data/notification/ReminderAlarms.kt` (`setExactAndAllowWhileIdle`, which fires in
   Doze); `ReminderAlarmReceiver` delivers it through `DueReminders`. Six things not to undo.
   - **Not WorkManager.** Its delay is a JobScheduler job, which Doze and app standby hold back
     for minutes; that was the late reminder. `ReminderWorker` survives only so an older build's
     queued work can still start; it steps aside for an armed alarm.
   - **Exact needs a permission, and not holding it is not an error.** `USE_EXACT_ALARM` on API 33+
     (Play allows it to a calendar that shows event notifications; it is declared in the Play
     Console), `SCHEDULE_EXACT_ALARM` on 31–32 (`maxSdkVersion="32"`), nothing below. Without it
     the alarm is armed inexact (`setAndAllowWhileIdle`), never dropped.
   - **The wall clock becomes an instant at arming, for the reminder's own date**
     (kotlinx-datetime's `toInstant(zone)`, which resolves the offset as `atZone` did), so a
     daylight-saving change between arming and firing does not move it; the old `Duration` between
     two wall clocks was an hour off across one. A clock or zone change re-arms.
   - **`ArmedReminders` remembers which events have an alarm.** Alarms do not survive a reboot and
     cannot be cancelled by tag, so `ReminderRearmReceiver` (boot, update, clock, zone, the exact
     permission granted) arms that list again through `ReminderRearm`, and `cancelAll` cancels and
     empties it — a signed-out account's reminders never return after a reboot. The first re-arm
     after the update moves an older build's queued work onto alarms, once.
   - **One alarm per event, told apart by the intent's data** (`coplanly-reminder:<id>`), never by
     a hashed request code, which collides.
   - **A receiver never throws for want of the app's graph** (`hasReminderGraph`). Installing the
     test APK delivers `MY_PACKAGE_REPLACED` into an instrumentation process whose test application
     starts no Koin graph (`KoinTestApplication`; `HiltTestApplication` had no component yet, which
     is how it was found); the exception out of `onReceive` crashed it and the 16 KB leg ran no test
     (`ReminderReceiversTest`). The two receivers are `KoinComponent`s, check
     `GlobalContext.getOrNull()` before anything else, and resolve `DueReminders` or
     `ReminderRearm` inside the async work, where a failure is logged.
   A reminder's tap opens the calendar on the event's own family. These classes are the app's
   (`data/notification/`, Koin's `notificationModule`), on kotlinx-datetime like the planner they
   call; the reminder and its channel are worded through `inAppLanguage()`, as before. The text
   itself is `:push-wording`'s `ReminderWording` since iPhone phase 4 part C, byte for byte what it
   was (`PushWordingGoldenTest`).
   **A reminder says what to bring when the event names it** (owner, 9 December 2026, after the
   meeting with Zuzana: "doctor — the insurance card; skates — the helmet"): `ReminderHints`
   (`:push-wording`) reads the event's type ("medical") and the stems of its title's words in the
   five languages, and `ReminderWording.eventAt(title, time, eventType)` puts the sentence
   (`reminder_hint_*`) under the time. A fixed table, recognised on the phone and sent nowhere; a
   title it does not know gets the plain reminder. Android's `DueReminders` and the iPhone's
   `IosEventReminders` both pass the type; the two-argument `eventAt` is unchanged for the golden test.
   **On the iPhone a reminder is a local notification** (phase 4 part C; `data/notification/` in
   `shared-data`'s `iosMain`). `IosEventReminders` (the `ReminderScheduler`) and
   `IosSupportReminders` (the `SupportReminderScheduler`, item 49) share one book,
   `IosLocalReminders`, over `LocalNotificationCenter` (`UNUserNotificationCenter`, a time-interval
   trigger from now to the instant, so a zone or daylight-saving change does not move it). A local
   notification runs no code when it fires, so what Android checks at fire time is decided when it
   is armed and undone by removing it. Five things not to undo.
   - **The book plans everything again and keeps only what it planned**: on start, on every change
     of the signed-in uid and after every sync (`ForegroundSyncRunner`), removing pending ids of its
     own (`event-<eventId>`, `support-<familyId>-<yyyy-MM>`) that it no longer plans, so an event
     deleted on the other phone stops reminding at the next sync. An event deleted there while this
     app is never opened can still remind once: recorded, not hidden (device check §3.43).
   - **At most 60 pending** (iOS allows 64; four stay free): the child support reminders first,
     then the nearest events. A recurring event's next occurrence is armed at the next re-arm.
   - **Nothing is planned for an account the account check has not run for**
     (`checkedAccount` against `LastSignedInUid`, which `IosAccountSwitch` writes only after wiping
     the previous account's rows), and `cancelAll` (sign-out, switch, deletion) removes every
     `event-` and `support-` id.
   - **The child support reminder is at 09:00 local** on its day (Android fires on the worker's
     first run after 08:00), the next 09:00 when that falls in the quiet hours, and dropped for the
     next month when moving it would leave its own month. **A month counts as reminded once its
     armed time passes**, even with notifications off (iOS gives no hook when one is shown; Android
     counts only one shown), and the record is written only after the notification was armed.
   - **Worded in the app process** in the app's language (`appReminderWording`, the rule
     `AppGroupShare` shares), so the `PushStrings` files go into the app's bundle too; a tap goes
     through `IosApp.openPush` to the calendar or Child support on the record's family.
10. **Receipt OCR is on-device only** (`ReceiptTextRecognizer`/ML Kit, parsed by
    `ReceiptParser`, wired up in `AddExpenseScreen`/`ExpenseViewModel.scanReceipt`) — no
    receipt text or photo may be sent to a model or any other remote service without an
    explicit product decision. The rule outlived the AI subsystem on purpose: on-device OCR is
    a privacy asset worth keeping, not an accident of what happened to be wired up.
11. **Pairing writes never touch the other parent's user document from the client.**
    Accepting an invitation and unpairing go through the `acceptPairingInvitation` /
    `unpairCoParent` callables (`functions/index.js`) — `firestore.rules` allows a user
    to write only their own `users/{uid}`, and the old client-side path is why the
    permissive `firestore.rules.simple` had to be deployed. The strict rules are live
    as of this change.
12. **A Firestore list query needs a `where` filter matching whatever field the security
    rule keys its `allow read` on.** Firestore validates a *query* by checking whether
    its structure guarantees every possible result satisfies the rule — it does not
    execute the rule per already-fetched document and drop the ones that fail. An
    unfiltered collection query is rejected outright (`PERMISSION_DENIED`) the moment the
    rule references a field the query doesn't constrain, even if, coincidentally, every
    document in the collection would have passed. This is why
    `FirestoreExpenseDataSource.getAllExpenses()` takes a `creatorUids` list and filters
    with `.whereIn("createdByFirebaseUid", creatorUids)` — mirroring
    `FirestoreEventDataSource.observeEventsSharedWith()` — instead of reading the whole
    `expenses` collection. Also keep the rule's field names in sync with what the writer
    actually sets: the expenses rule used to reference a `sharedWith` array that
    `ExpenseRepositoryImpl.addExpense()` never writes (the model shares expenses via the
    `partnerId` pairing relationship, not a per-document list), so the co-parent's own
    expenses were unreadable even by document id until the rule was changed to
    `isPartnerOf(resource.data.createdByFirebaseUid)`. A `whereIn`/`whereEqualTo` +
    `orderBy` combination on different fields also needs a composite index
    (`firestore.indexes.json`) — Firestore's error message links directly to the fix.
13. **The conversation id is derived, never generated.** `ConversationKey.of(uidA, uidB)`
    sorts the two UIDs and joins them, so both devices compute the same id without
    coordination and creating the conversation is idempotent. Randomly generated ids are
    what made the two phones settle on separate threads. **The `conversations` create rule binds
    it** (September 2026): the id must be `canonicalPairId` of the participants, which must be
    stored sorted — a thread under any other id was a look-alike one parent could talk into alone,
    or a squat on another pair's id. Read and delivery state live on
    the conversation as `{uid: epochMillis}` maps — one write per event — and the ticks and
    unread badge are derived from them by `ChatReadState`, never stored per message.
    Message times are stored the same way: `Message.sentAtMillis`, epoch millis (Room
    schema v13, since superseded — the database is at v48), not a naive `LocalDateTime`, so two
    parents in different time zones agree
    on what a mark means and on when a message was sent. The Firestore field keeps its name
    (`timestamp`) and the read path still accepts a legacy ISO string, so a co-parent on an
    older build stays readable. A new message must carry it as a number, at most five minutes
    ahead of the server's clock and thirty days behind it (`firestore.rules`, security audit,
    December 2026): a back-dated message would otherwise sort into the record before what it
    answers. A message id starting `srv_` is the server's alone, as in `notification_queue`. Deliberately *not* changed: `Event`, `Expense`, `Budget`
    and `ChildInfo` dates, where a naive local time is often the right model — whether a
    custody handover follows the child's zone or the viewer's is an unmade product
    decision, not an oversight. **`CustodyModelEntity.lastModifiedAtMillis` made the same move
    (SEC-4, schema 29)**, and for a sharper reason than chat's: it is not merely displayed, it
    decides which phone's schedule survives. Its wire form is the one to copy when the same
    question comes up again — see `domain/custody/CustodyTimestamp.kt`, which explains why the
    Firestore field kept both its name *and* its type and only changed the zone it expresses.
    **`EventEntity.updatedAtMillis` copied it (MON-4, schema 39)**: `ConflictResolver` compares the
    instant, `events.updatedAt` carries it as offset-free UTC text (`domain/events/EventTimestamp.kt`
    — no `Z`, because an older build's `ISO_LOCAL_DATE_TIME` parse would throw and skip the event),
    and `EventRepositoryImpl.toEntity` derives it from the `updatedAt` wall clock every save already
    stamps, so no save path can forget it. `Event.updatedAt` stays a `LocalDateTime` for display.
    **`ChildInfoEntity`/`PetEntity.updatedAtMillis` followed (schema 40)**: `resolveChildInfoConflict`
    compares the instant; `ChildInfoRepositoryImpl`, `PetRepositoryImpl` and `SyncService`'s two
    child maps write `updatedAt` through `EventTimestamp` as offset-free UTC text, and `toEntity`
    derives the instant from the wall clock each save stamps. Pets have no conflict comparison;
    their column keeps the two collections on one wire form.
14. **A delete is a tombstone, never a document removal** (CQ-3). `data/sync/Tombstone.kt` is
    the one definition: the client writes `deletedAtMillis` (epoch millis) and `deletedBy` onto
    the document with `update()` — never `set()`, which would replace the `createdByFirebaseUid`
    and `sharedWith` the read rules are keyed on and leave a tombstone the co-parent may not
    read. Room's `deletedAtMillis` on `events`/`expenses` (schema 25) is a **pending-tombstone
    outbox**: hidden from every read query, retried on each sync, and hard-deleted only once the
    remote write lands. Four things not to undo. **Do not reconcile by absence** — "delete what
    is not in the snapshot" takes the whole calendar the first time `sharedWith` narrows at
    unpair, a download window bounds the query (CQ-5), or a snapshot comes back partial.
    **Do not decide a deletion by timestamp**: `updatedAt` names an instant since MON-4, but an
    older build still writes its own wall clock there, so a tombstone beats a concurrent edit by
    rule, deliberately —
    an event that should not exist is visible and can be deleted again, an edit that loses is
    gone. **Do not filter tombstones out of `getUnsyncedEvents`/`getUnsyncedExpenses`**, which
    are the outbox. And **do not shorten the 90-day sweep** (`sweepDeletedDocuments`): it is
    the deadline for a co-parent's phone to come back and collect the deletion, and sweeping
    early reintroduces exactly the bug. `FirestoreEventDataSource.deleteEvent` still removes a
    document outright and has exactly one legitimate caller — an event turned private has to
    leave Firestore with no trace.
15. **A push carries a type, never a sentence** (SEC-3). `data/remote/firebase/PushPayload.kt`
    (in `shared-data`'s `commonMain` since MON-24 phase 2, Task 8a) is the vocabulary; `PushNotifier`, which `CoPlanlyMessagingService` hands every message to,
    writes the text from *its own* string resources — through `:push-wording`'s `PushWording.compose`
    since iPhone phase 4 part C, the one wording both platforms read — and **drops a type it has no wording for**. Never reintroduce a `title`/`body`
    fallback for an unrecognised type — that fallback is the forgery, not a nicety, and
    `firestore.rules` refuses both keys from a client precisely so nothing legitimate needs
    one. Two halves, and both are load-bearing: the rule's **allow-list** of client types keeps
    `pairing_accepted`, `pairing_removed`, `chat_message` and the request clock's
    `request_deadline_passed`, `request_no_answer` (MON-25) and `request_reminder` (iPhone phase 4
    part C) producible only by Cloud Functions
    (which write as admin and bypass rules), so a co-parent cannot announce a pairing that did
    not happen, or an end that did not come. Adding a type means four places agreeing — `PushPayload`, the rule's allow-list,
    `PushWording.PUSH_TEXT` (`:push-wording`, every notification's wording since iPhone phase 4
    part C), and the five `push_strings.xml` — and a type missing
    from any of them is a push that silently never appears. (`request_reminder` is the one type
    whose strings are not `push_` keys: it reuses the phone's former reminder,
    `request_notice_reminder_*` in the five `request_deadline_strings.xml`. Every key the module
    reads is listed in `push-wording/push-keys.txt`, which `tools/test/push-keys.test.js` holds to
    the code.) This is also why service-layer
    string extraction (**CQ-14**) was *not* a prerequisite: the string is read on the receiving
    device, which has a `Context` and all five translations.
    **A push also names its family** (`PushPayload.FAMILY_ID`, M-8) — a *field*, which every type
    may carry and an older build ignores, so the four-place rule does not apply to it.
    `FcmService.queueNotificationForUser` stamps it for every client push (a pair is a family, so
    it is derived there, never by each payload builder), the functions stamp `chat_message` and
    `pairing_accepted`, and `firestore.rules`' `isPushFamily` bounds it and requires the sender
    and the addressee both to be in it. The tap carries it as an intent extra **and** in the
    PendingIntent request code, and `MainActivity.readLaunchIntent` switches the family **before**
    arming any deep link — arming first would let `NavGraph` open the target on the wrong family.
    **What the phone then shows is tested** (`androidTest/.../PushNotificationTest`, every leg
    including 16 KB): every worded type posted and read back from `activeNotifications` in English
    and German, composed in all five, an unknown type and another account's push posting nothing,
    and each tap's PendingIntent matched to its deep link, family extra and request code. **A push
    opens the screen it is about and posts to its own channel** (D-13): `PushRouting` maps each
    type to a `PushDestination` (the launcher intent carries it as `PushDestination.EXTRA`, which
    `MainActivity` accepts only through `fromKey` — the activity is exported) and to one of four
    `PushChannel`s — chat, schedule, money, family — so money can be muted without muting a
    handover. A new type gets both, and `PushRoutingTest` fails until it does. It words
    through the configuration context the service hands it, `inAppLanguage()` (`utils/AppLocale.kt`,
    made afresh for each message), so a push speaks the language the app does — the owner's rule
    under "Localization": the per-app choice, on every API level, else the phone's first language
    when the app ships it, else English.
    **Two client types carry more than names** (21 October 2026): `expense_added` carries the
    expense's `amount`, `currency` and, when it is split with the reader, their `share` (plain
    two-decimal strings the rules bound, worded on the receiving phone), and `event_important` tells
    the co-parent their presence is required. Both are in the four places.
    **A push may also carry `answerBy`** (phase 3a, item 42) — a field like `familyId`, epoch
    millis as text on a request's first push, which `PushNotifier` turns into a closing "Answer by
    <time>." on the reader's clock. Every push is posted with a `BigTextStyle` beside its content
    text, and so is every event and child support reminder; don't drop it: a two-sentence body is
    cut on the collapsed line exactly where the deadline sits.
    **The notification audit of 9 November 2026 fixed four things; keep them.**
    - **A chat card is worded on the receiving phone.** `notifyOfChatMessage` sends the card's
      facts beside its preview (`activityKind`, `activityEntityType`, `activityEntityId`,
      `activityTitle`, `activityWhenIso`, `activityAmount`, `activityCurrency` — fields, not types)
      and `PushWording` words them through `CardWording.text` (`:push-wording`, iPhone phase 4 part
      C), the thread's sentence without Compose: `CardWording` holds the decisions (which key a
      kind takes, what it is about), and `ActivityCardText` in `:shared-ui` maps the same keys to
      Compose Multiplatform resources, so the thread and the push cannot part. On Android the keys
      are read by name as the app's `R.string`, so the push speaks the language of the context it is
      worded in; `res/raw/card_push_keep.xml` keeps every key in `push-wording/push-keys.txt` from
      the release build's resource shrinker (`tools/test/push-keys.test.js` holds the list to the
      code and the keep file to the list), and `PushWordingGoldenTest` holds the text, byte for
      byte, to the code it moved out of (`LegacyPushText`, kept in the app's tests as the oracle). The preview is the card's base-English
      fallback, which an older build shows; every reader used to get it.
      **A tap on a card's push opens Home** (November 2026, `PushDestination.forChatCard`, on both
      platforms), where what the card announces now lives: the thread no longer draws cards
      (design item 8), so opening it would show a thread without the news. A plain message's push
      still opens its thread.
    - **A card whose news has a push type of its own pushes nobody** (`SILENT_CARD_KINDS`: a
      change request, a day swap offered or answered, a custody proposal and its answer, a new
      expense, a split proposal and its answer; an important event's card through
      `announcedByItsOwnPush`). Each used to reach the reader twice. A withdrawal has no type and
      is still pushed as its card. A kind added there must have its own push on every path.
    - **Each chat push has its own tray id** (`PushNotifier.chatNotificationId`): one per
      conversation for messages, one per card. A single fixed id let a card replace a message and
      one family's thread replace the other's.
    - **The sync queues no push for an upload it carries up** (`SyncService.syncEvents`, in
      `shared-data` since MON-24 phase 2; `RecordPushes.event` went with it): the save's
      card announces the event. `event_created` is produced by nothing now.
    And on Android a child support reminder counts as given only when it was shown
    (`notificationsAllowed`: the permission, the app's notifications and the channel); a request
    reminder is the server's since iPhone phase 4 part C and counts when sent (item 42).
    **On the iPhone the same push arrives as an alert the phone rewrites** (iPhone phase 4 part C;
    the shapes under "Where an iPhone path lives"). Five things not to undo.
    - **Every message `buildFcmMessage` sends carries an `apns` block** (`functions/index.js`,
      `apnsAlertFor`): an alert with the server's fixed, English, neutral text — title `CoPlanly`,
      body `You have a new update in CoPlanly.`, never taken from the payload, so it is never a
      sentence a client wrote — `mutable-content: 1`, a `thread-id` (the conversation for a chat
      message, else the type) and an `apns-collapse-id` that plays the tray id's part (the
      conversation for a message, `card_<activityEntityId>` for a card, cut to 64 bytes; none for
      other types). The `data` and `android` blocks are byte for byte what they were, and Android
      ignores `apns` (`build-fcm-message.test.js`). A data-only push is not reliably delivered to an
      iPhone in the background, which is why the alert exists.
    - **The Notification Service Extension words it** (`iosApp/CoPlanlyNotifications/`), through
      `wordPush` in the `PushWording` framework: the same `PushWording` over `BundleWordingStrings`
      (the generated `PushStrings` files, with each language's own plural rules picked in Kotlin,
      `PluralQuantity`) and `FoundationReaderClock`, in the language the app shared through the App
      Group. The two platforms may differ only where their locale data differ; Android's text is the
      golden fixture.
    - **A push for another uid, or of a type it cannot word, is not worded**, and until Apple grants
      the notification filtering entitlement the neutral fallback is what appears, which names
      nobody (owner decision, 17 November 2026); never word it with whoever is signed in now
      (`aPushForAnotherUidIsNotWorded`, in `ExtensionEntryTest` and the XCUITest).
    - **No Swift copy of the wording and no server copy.** A new type is worded once, in
      `PushWording`, and reaches the iPhone with its keys in `push-keys.txt`.
    - **One token per account** (owner decision): the phone that registered last gets the pushes;
      `fcmToken` stays one value on the profile.
16. **`sharedWith` is computed at upload time and never recomputed for a row already marked
    synced.** An event created while the account was unpaired is uploaded with an audience of
    one uid, and nothing revisits it — so it stays unreadable by a co-parent who arrives later.
    Pairing repaired this only for the *accepter*, and only by accident: `EventDao.reslotOwner`
    clears `syncedToFirestore` as part of the slot re-stamp. The inviter keeps their slot
    (`PairingViewModel.withSlotReslot`), `ParentSlotMigrator.reslot` returns 0 on `from == to`,
    and their whole pre-pairing history — Google Calendar imports included — stayed private
    forever. `SyncService.backfillAudienceForPartner` (and its child-info twin) now re-queues this
    user's own non-private rows when the account **gains** a co-parent, from the sync path rather
    than from pairing, so it also repairs pairs that already exist without them unpairing. Three
    rules for anything similar, stated once in `SyncService.backfillForNewCoParents`. **The marker
    names the co-parent set**, sorted and comma-joined — never a boolean, which never re-arms on
    re-pairing, and never the family on screen, which is what it named until October 2026: every
    family switch then re-queued every own event and child and announced them again to the family
    being looked at, and each child went back up under that family's audience (item 38). A set of
    one is that uid alone, so a one-family install reads its old marker as done. **It re-queues
    only when somebody arrived**: a co-parent who left only drops out of the marker, so re-pairing
    with them re-arms it, and an unpaired account blanks it. `RECORDS_SHARED` goes only to the
    arrived co-parents a quiet re-upload now names. And **exclude private rows in the statement**,
    because a row with the flag cleared is a row queued for upload. Rows whose
    `createdByFirebaseUid` is null are deliberately not matched — nothing distinguishes this user's
    un-stamped event from anybody else's.
17. **A save path never reads a `WhileSubscribed` StateFlow's `.value`.** Every ViewModel shares
    `ParentsSource`/`FamilyKindSource` with `SharingStarted.WhileSubscribed`, so in a ViewModel
    instance no screen has collected — which is exactly what a **form-only route** is — `.value`
    is still the initial value and always will be. `ExpenseViewModel.sharedWith` read
    `parents.value` to decide who a shared expense divides between, and the Add Expense screen
    collects `agreedRatio` but not `parents`: every expense was written naming only the payer, so
    the payer's month looked right and the co-parent's showed nothing owed at all. The cheap
    facts have suspend accessors for this — `ParentsSource.signedInSlot()` and
    `ParentsSource.coParentUid()`, both one Room row — and a save path must use those. The
    stream is for what the screen *renders*. Same reason a Settings dialog seeds from
    `FamilyKindSource.observeMine()` and not `observe()`: the union of both parents' answers is
    what the app *shows*, while the dialog *writes* this parent's row alone, so seeding it with
    the union made every checkbox a lie. **Nor does a save path take `.first()` of a flow built over
    `observePairingState()`**: every collection of the pairing state starts at `Loading`, whatever
    the screen has already drawn, so the first value says "no family". `ParentingPlanViewModel.
    edit` took `scope.first()` and returned on the null, and every answer and agreement a parent
    saved was dropped without a word (October 2026) — the unit tests fed an already-paired state
    and never saw it. Wait for a non-null value under a timeout
    (`withTimeoutOrNull(SCOPE_WAIT_MS) { scope.filterNotNull().first() }`) and report the timeout
    rather than return quietly.
18. **`familyId` names a relationship; nothing reads it yet, and that is deliberate.** Every
    shared record — event, expense, budget, child, pet, change request — carries the
    `FamilyKey.of(myUid, partnerUid)` id of the co-parenting relationship it belongs to (Room
    schema 30). It is stamped **at create, never on the sync path**, for the reason
    `createdByFirebaseUid` is: a private event never syncs and an offline device leaves
    `syncedToFirestore` false indefinitely, so a field written only when a record uploads stays
    null on exactly the rows that most need it. It is **never re-derived** — a re-pairing must
    not move a child, an expense or a settled month into a different household — and **null is a
    value**, meaning "mine alone", which is what every record written before its owner paired
    honestly is. `FamilyIdBackfill` turns those nulls into a family once there is one to name,
    locally, on every pass, in two halves (isolation audit, October 2026). **A co-parent's rows**
    are stamped with the family with that author (`stampFamilyIdOfAuthor`), which is a fact, not a
    guess. **This parent's own rows** are stamped only while there is exactly one co-parent and no
    row names an earlier family. With two co-parents, or after a family ended, nothing on the phone
    says which family a null row is about, so it stamps nothing and the rows stay "mine alone" —
    until the parent assigns them (item 46). The server declines the same guess
    (`stampOwnBlankFamilyIds`, `ambiguous`). The backfill used to stamp the family on screen, and
    again after every switch, which carried an ended family's records into the next one. For the
    same reason a save leaves an existing unstamped child or pet unstamped
    while there are two co-parents (`familyToStamp` in their repositories); a record created now is
    stamped with the family on screen, because it is created in it. It deliberately does **not**
    clear `syncedToFirestore`, because re-queuing all six tables would put the co-parent's own
    downloaded rows into this device's outbox where the create rule rejects them forever.
    The field is not in `firestore.rules` and no query filters on it. That is the sequencing, not
    an omission: a read path keyed on `familyId` has to pin the field against a non-creator writer
    the way `sharedWith` is pinned, and pinning it while the two phones are still catching up
    denies the app's own writes — a device whose backfill has not run writes `familyId ?: ""` over
    a stamped document. See `docs/DESIGN-multi-family.md` M-2 for why the relaxed version of that
    pin is not a pin at all. The switch is M-4, where `familyId` **replaces** `sharedWith` rather
    than joining it, after a server-side pass has stamped the documents themselves. *(This
    paragraph predates M-4 and is kept for the order it argues. The rules read `familyId` now —
    `familyIsMineOrBlank`, `isLiveFamilyMember` for expenses and budgets, whose query filters on it,
    the vault, the friend and professional grants, and item 38's child and pet bound — so "nothing
    reads it yet" is history, not a description.)*
19. **The parent slot and `caresFor` belong to a relationship, not to a person** (M-3, Aug 2026).
    Both live on `families/{id}` as maps keyed by uid — `slots` written only by Cloud Functions,
    `caresFor` written by each parent for **their own key only**, which `firestore.rules` enforces
    with two nested `hasOnly` checks. The asymmetry is the point: a slot decides whose events are
    whose, so a parent who could set their own would take the co-parent's colour and re-point what
    `parentOwner` means across the calendar, while `caresFor` only decides which sections are
    drawn — exactly the authority a parent already had over their own profile. Both sides of the
    `caresFor` diff read through `.get('caresFor', {})`, because a family created before the field
    existed carries no such key and a missing key is an evaluation error, not null.
    As with item 18, **the client writes the new location and still reads the old one.**
    `UserRepositoryImpl.updateUser` mirrors `caresFor` onto the family from the one choke point a
    parent's answer changes through — do not add a second call site in Settings or the wizard —
    and `users/{uid}.caresFor` keeps being written until M-5 so a co-parent on an older build
    still sees the change. Nothing reads the family's copy yet: until the switcher exists a person
    has one family, so a family-scoped slot *is* the profile slot, and the read switch would buy
    no behaviour while adding a Firestore listener to `ParentsSource`/`FamilyKindSource` — shared
    flows this project has already had to optimise twice for that. `ParentSlotMigrator` cannot
    take its `familyId` scope yet either: a row whose backfill has not run carries null, so
    scoping the re-stamp on it would silently skip exactly the rows that need it.
    **So a slot is one per person in practice, and a second family must not move it** (October
    2026). `assignSlots` keeps the inviter's slot and gives the accepter the other, so an accepter
    who already co-parents could be moved in their first family too — both parents of it on one
    colour, every record re-stamped, the custody pattern inverted. `slotsForPairing` keeps such an
    accepter's slot instead and gives an inviter with **no** other family the opposite one (tester
    report, 23 October 2026: entering a new co-parent's code was refused with "link the other way
    round" while sharing one's own worked). The move is marked on the inviter's profile,
    `slotMovedAt` (server-only; the rules let its owner only delete it), and the inviter's phone,
    which called nothing, re-stamps on its next sync (`ParentSlotMigrator.adoptSlotMovedAtPairing`:
    from the opposite slot, never from a marker it may not have, once — the custody complement is
    not idempotent) and then removes the mark. **Since 25 October 2026 the slot belongs to the
    family** (owner decision; tester report: "we cannot add a family when we both already have one").
    Two parents who both co-parent elsewhere in the same slot are no longer refused: the new family
    takes the inviter's slot for the inviter and the other for the accepter in `families/{id}.slots`
    alone, neither profile's `role` moves (`slotsForPairing`'s `accepterProfileRole`), and the accept
    returns the family's slot as `familyRole`. The app reads a family's slots from `known_families`
    (`FamilySlotsSource`, filled by `KnownFamilies` on every sync), falling back to the profile's
    `role`: `ParentsSource` (both parents' slots and `signedInSlot()`), an event's acceptance, an
    expense's push and the school import. `slot-conflict` and `enter-their-code` are no longer sent;
    the client keeps their wording for an older server. **An older build** of either parent in such a
    family reads `role` and draws it with swapped slots — that family could not exist before, so no
    existing family changes; testers update both phones. A paired account's "Add
    another co-parent" (`anotherCoParentSection`) opens on sharing its own code and also offers the
    field for somebody else's code. Don't drop the accepter's protection before the clients read
    `families/{id}.slots` — the field is safe only because the server keeps it. `OnScreenFamiliesTest`
    takes the second family's code from that screen, and `MultiFamilyTest` enters a new co-parent's
    code from a paired account and checks the inviter's re-stamp.
20. **The database file is encrypted, and the passphrase is the one piece of state that must never
    be re-minted** (SEC-2, Aug 2026). Room opens through SQLCipher: `EncryptedDatabase` builds the
    open helper and converts an existing plaintext file on the way, `DatabaseKey` holds 256 random
    bits wrapped by `EncryptionManager` under a Keystore key, and `SqlCipherMigration` decides —
    from the files on disk, never from a flag — where a killed process left off. Four things not to
    undo. **The passphrase does not go in `EncryptedPreferences`**, whose recovery deletes an
    unreadable store and starts empty: correct for the OAuth token it was written for, and here it would
    hand out a different key on the next launch and leave the database unopenable. **It is written
    with `commit`, not `apply`** — it has to be on disk before anything is encrypted with it.
    **The plaintext file is deleted only after a verified encrypted copy exists beside it under a
    different name**, which is the whole safety argument; a failure that leaves it intact falls
    back to opening it unencrypted and retries next launch, because crashing makes the app unusable
    and wiping trades data the user has for a property they did not have a moment ago. And
    **field-level encryption is not the smaller version of this**: `child_info` syncs and the key is
    device-bound, so an encrypted field arrives at the co-parent's phone as ciphertext their
    Keystore cannot open — `SensitiveMedicalData` was deleted for saying otherwise. The SQLCipher
    calls **run in CI on emulators** (API 26, 30 and 35 with 16 KB pages): `EncryptedDatabaseTest`
    drives every state `SqlCipherMigration` names through the production builder, and the `upgrade`
    job opens a database the *previous build* wrote (encrypted → encrypted, one release step; see
    the CI section). What neither can prove is an upgrade from an older build, or under a phone's
    hardware-backed Keystore, so the first launch on a device holding real data is still an
    acceptance step (`docs/DEVICE-CHECKLIST.md` §2.1). **These files live in `shared-data`'s
    `androidMain` since MON-24 phase 2** (`data/local/security/`, `data/security/EncryptionManager.kt`,
    `data/crashlytics/CrashlyticsManager.kt`, `di/DatabaseBuilder.kt`), packages, names and
    constructors unchanged. **The iPhone has no SQLCipher** (owner decision, iPhone design §9.1):
    `IosDatabase.kt` opens the same database on Room's bundled driver in `no_backup/databases/`,
    the file and its `-wal` and `-shm` siblings under `NSFileProtectionComplete`, so iOS encrypts
    them while the phone is locked (`IosDatabaseTest`). Don't add a key the app holds there without
    an owner decision: a simulator test process has no Keychain.
    **The preference store follows the same idea since SEC-5** (September 2026):
    `EncryptedPreferences` is no longer `security-crypto`'s alpha `EncryptedSharedPreferences` but
    one file, `no_backup/secure_prefs.bin` — the whole map (`PreferenceBlobCodec`, never Gson)
    sealed with the same Keystore key through `EncryptionManager`, written to a `.part` file and
    renamed, held in memory by `InMemorySharedPreferences`, which persists every commit under its
    lock. The library is kept **read-only**, to copy the old store once on the first launch of
    that build; the old file is deleted only after the new one is written. Don't write through the
    library again, and don't make a second `EncryptedPreferences` over the same file — each keeps
    its own map and they overwrite each other (the e2e phones get their own directories for that
    reason). **It is the Android `SecurePreferences`** (MON-24 phase 2, Task 6), which the data
    layer depends on; it stays in the app with its package, name and constructors because the
    `upgrade` seed builds it. The iPhone's is one Keychain item (`SealedSecurePreferences` over
    `KeychainTextStore`, readable after first unlock, this device only), the same blob and the same
    rules but one: a Keychain item that could not be *read* (any status but "not found", such as
    the lock before the first unlock) is never deleted or written — the store runs in memory for
    that process — and only text that was read and cannot be decoded is replaced, as Android's
    unopenable file is. `SecurePreferencesContractTest` (and its Android copy, `EncryptedPreferencesContractTest`)
    hold the two to one contract — change a behaviour in both. On the iOS simulator the contract
    runs over an in-memory store everywhere (`SealedSecurePreferencesContractTest`), and over the
    real Keychain in `KeychainSecurePreferencesTest`, which is no longer `@Ignore`d (MON-24 phase 3,
    Task 5): the `shared-ios` job runs it on the simulator it booted (`COPLANLY_SIMULATOR_UDID`), from a
    test binary with simulated Keychain entitlements (`gradle/ios-test-entitlements.plist`).
    Elsewhere (`shared-ios`, a Mac without the variable) `shared-data/build.gradle.kts` leaves it
    out of the run, because a binary spawned `--standalone` has no Keychain (`errSecNotAvailable`)
    and a test that passed there would claim a Keychain nobody exercised.
21. **A parenting plan is two halves and a derived agreement, and neither half may write the
    other** (MON-5, Aug 2026, schema 34). `parenting_plans/{familyId}` holds `answers`,
    `agreedTo`, `catalogueVersions` and `updatedAt` as maps keyed by uid, and `firestore.rules`
    lets each parent's write touch **their own key only** — the same nested `hasOnly` shape M-3
    uses for `caresFor`, and here it is the feature rather than a safeguard: a parent who could
    edit the other's half could put words in their mouth in a document the two of them may hand
    to a court. Three things not to invert. **An agreement records the wording, not the
    question**: `ParentingPlanEntry.agreedTo` maps a question id to *the co-parent's answer text
    this parent ticked*, so an edit on either side makes the comparison stop matching and the
    agreement lapse on both phones at once — a boolean flag would need a cross-write to clear,
    which the rule refuses, and would go on claiming two people had settled text that no longer
    exists. **An answer under a retired question id is kept, not deleted**, and progress is
    counted over the catalogue rather than over the stored answers, so rewording the plan never
    destroys what a parent wrote. And **the wording is not the Ministry of Justice's form**:
    `ParentingPlanCatalogue` holds ids only, the five `parenting_plan_strings.xml` hold this
    project's own questions over the areas § 858 OZ names, and `parenting_plan_disclaimer` says
    so on screen. Replacing it with the official text is a data edit plus a [VERSION] bump;
    `PlanStringsTest` fails the build if the ids and the wording drift apart. Until that happens
    the disclaimer stays — see ROADMAP MON-5 for why the form could not be fetched.

22. **Onboarding links the co-parent first, and everything after that step is written to open on
    what the link brought back** (September 2026, owner decision). **The wizard is four steps
    since October 2026** (new-user review, owner decision): `OnboardingStep.steps` is `CoParent →
    Notifications → Profile → Custody` — the link, the notification question, a name, colour and
    country (the phone's region preselected when the account has not finished onboarding and has a
    holiday table), and the custody schedule picked in place with its `MiniMonth` preview
    (`CustodyPatternForm` and `SchedulePreviewMonth`, the custody screen's own form). Children,
    contacts, pets and the split left the wizard for the screens that already hold them. Two things
    not to undo. **Finishing never proposes**: the Custody step reads the pair's shared document
    first (`CustodySetupViewModel.checkOnboardingMode`); when one exists it shows that schedule to
    confirm, with "Propose a change" leading to the custody screen, and its Finish writes nothing;
    otherwise `CustodyModelRepository.activateFirstSchedule` saves only on a read that proved no
    document (`FirstSchedule`). **Only Profile is unskippable.** The wizard used to end with the
    invitation, which made the second parent retype everything the first one had entered. Four
    things hold it up, and each closes a defect that was found by trying the flow end to end:
    - **`SyncRequester` asks for a sync on the Paired transition** (`PairingRepositoryImpl.
      onPairingStateObserved`), on both phones — and, since October 2026, for every co-parent the
      account's set gains, a second family included (item 39). The mirror there says *that* the
      phone is paired; the sync is what widens the inviter's audiences and downloads them on the
      accepter's side. Before it both waited on the fifteen-minute tick. `SyncWorker.syncNow` also
      remembers a request that lands mid-run and appends one more run — `ExistingWorkPolicy.KEEP`
      used to drop it, and during pairing that was the normal case.
    - **Only records this account created are evidence that it has been through the wizard**
      (`OnboardingState.isOwnRecord`). A second parent's phone holds the first one's children
      within seconds of pairing, and a Google sign-in arrives with a name, so "named, and there
      is a child" was true of an account that had answered nothing.
    - **`CustodyModelRepository.publishLocalIfMissing` runs on every sync.** A schedule saved
      before pairing never left the phone: the save pushes only when paired, the mirror only over
      a document that exists, and the accepter reconciles only when the accepter has a pattern.
      It writes only on a read that *proved* the document absent — never on `Unavailable`.
    - **A backfill announces itself once.** The audience backfills' re-uploads are silent per
      record and `SyncService.announceSharedRecords` queues one `RECORDS_SHARED` push at the end
      of the pass; before that every re-uploaded event arrived on the co-parent's phone as
      "created", years-old ones included. The push is also the wake-up the other phone needs.
    **Records uploaded before pairing are re-stamped server-side** (September 2026). They upload
    with `familyId: ""` and the client never re-stamps the remote copy (`FamilyIdBackfill` is
    Room-only by design, item 18), so under the family-keyed rules the co-parent never saw them.
    `stampOwnBlankFamilyIds` (`functions/index.js`) is the remote half of `FamilyIdBackfill`, over
    all six collections, run by the `onFamilyCreated` trigger when a pair forms and by
    `backfillRecordFamilyIds` as the re-runnable backstop. Three things not to loosen. **It stamps
    only when the family is not a guess**: exactly one live co-parent who names the author back
    (`partnersOf`, never the singular `partnerId`, which since M-4 is just the family a phone is
    showing), and no trace of an earlier relationship — an unfinished `pendingRevocationOf`, an
    accepted co-parent invitation with somebody else, or one of the author's records naming
    another family or adult. Anything else is skipped with a reason and its blanks counted as
    `unresolved`; a stamp from an old household is exactly the move item 18 forbids. The phone
    holds the same line: `FamilyIdBackfill` stamps only while the account has exactly one
    co-parent, and nothing at all with two (item 18). **It writes only `familyId`, only where it
    is blank** — never a tombstone's deletion fields, never a record that already names a family.
    And **it is not a per-record write trigger**: that would
    bill every write, cannot help a record uploaded while unpaired, and races the budgets
    `familyId` pin. Still open, in `docs/ROADMAP.md`: the `ambiguous`/`priorRelationship` blanks,
    which only a person can assign.
23. **A per-document audience is bound to the writer, server-side** (September 2026 audit).
    `firestore.rules` `isMyAudience` requires every uid in `sharedWith` (guests excepted, on
    `child_info`) to be the caller or one of their live co-parents, and `familyIsMineOrBlank`
    requires a stamped `familyId` to name a family the caller is in — on `events`, `child_info`,
    `pets`, `expenses`, `budgets` and `change_requests`. Any signed-in account could otherwise
    write a document *into* somebody's calendar or ledger, have both phones' sync pull it in, and
    leave them unable to delete it. Three consequences for a writer: a **stale audience is
    refused on create** (the client's own intersecting `shareTargets` already produced the right
    one; the widen-only shape the unpair tests keep as a mirror is now refused by the rules too),
    a non-creator may add nothing but the guests it names, and the creator can never be written
    out of `sharedWith`. On an **update** the bound is on what the write *adds*
    (`onlyFamilyAdded`, `onlyFamilyOrGuestsAdded`), not on the whole list — deliberately: a uid
    already there came through `create`, the server or an older rule, and a parent editing the
    title of a record whose audience still names a swept ex-partner must not be locked out of
    their own record until some other write tidies the list. `myAudience()` reads the caller's
    profile and treats a missing one as a family of one rather than as an error, because an
    erroring rule denies and the first upload can race `ensureProfile`.
    **On `child_info` and `pets`, "the caller's family" is the record's own once it names one**
    (October 2026; item 38). "Any of the caller's co-parents" let a parent in two families write
    the second family's co-parent into the first family's children. So a write may add to
    `sharedWith` only one of the two parents the stamped `familyId` names — read from the id, as the
    vault does, no document read — or, on a child's record, a guest the same write names in
    `guests` (a pet has none, so a `guests` map on a stamped pet admits nobody). The check runs
    against the family named before **and** after the write, so re-stamping a record into the other
    family does not walk around it, and an id must name exactly two people
    (`onlyFamilyAddedToItsFamily`, `audienceWithinItsFamily` for a create's whole audience,
    `withinFamily`). Removals stay allowed, for the reason above; a record that names no family
    keeps the older bound alone. `firestore-tests/rules/child-pet-family-audience.test.js` pins both
    the leak's writes and the legitimate ones.
    `messages` create additionally requires the pairing behind the thread to be
    live, and `notifyOfChatMessage` re-checks it and takes the sender's name from their profile
    — an unpaired ex could otherwise keep posting under any name and have it pushed. Client
    writes to `users/{uid}` may no longer move `role`, `partnerId`, `partnerIds` or
    `pendingRevocationOf` (repeating the stored value is fine: `diff().affectedKeys()`), **may not
    create a profile carrying any of them** (an empty `partnerId`/`partnerIds`/`pendingRevocationOf`
    is allowed, `role` must be absent — `ensureProfile` and `updateUser` write neither), and **may
    not delete it at all** (`allow delete: if false`; account deletion runs as admin). The create
    pin and the delete are one fix: delete-then-re-create with `partnerIds: [victim]` made
    `myAudience()` name the victim, which is exactly what `isMyAudience` exists to refuse. A
    non-creator's event edit also keeps the stored `familyId` and `isPrivate`, except filling a
    blank family with the creator's and the caller's own (`partnerKeepsFamily`, what the
    co-parent's `FamilyIdBackfill` writes back), and a change request's status moves only as the
    app moves it: the addressee answers (`ACCEPTED`/`DECLINED`), the requester withdraws
    (`CANCELLED`). **`expenses` and `budgets` are readable by a co-parent only while the family is
    live** (`isLiveFamilyMember`: the id names them *and* `families/{id}` exists — unpair deletes
    it); the id alone kept an ex-partner reading the household's money for ever, because those two
    carry no audience for unpair to narrow. So a pair must have a `families/{id}` document:
    `backfillFamilyDocuments` has to have run before these rules are deployed. Three things not to undo on the client:
    `CoPlanlyMessagingService` drops a push whose `targetUserId` is not the signed-in uid, and
    `FcmService.unregisterToken` runs on sign-out and deletion — a token names a *device*, and a
    device that changed hands used to show the previous account's chat; `EncryptedDatabase.
    fallBackTo` **throws** when an encrypted file is on disk rather than handing it to the
    framework helper, whose `onCorruption` deletes a file it cannot parse; and
    `CredentialManagerService.signOut` clears the Google credential *before* the network revoke,
    because an offline sign-out used to leave the previous account's calendar token for the next
    one.

24. **A contact window sits on top of the whole-day pattern and never splits it** (MON-6b,
    September 2026, owner decision; schema 36). `domain/custody/ContactWindow.kt` is the one
    definition: `{cycle day, from, to, parent slot}`, repeating with the cycle like
    `momDayIndices`. **`getCustodyFor` stays whole-day** — do not teach it about windows: the
    grid's colour, the handover walk, swaps and every older build read it, and whose *day* it is
    does not move for an afternoon. `CustodyModel.contactWindowsOn(date)` is the separate question,
    and `CustodyResolver.contactWindowsResolver` drops a window naming the day's own parent — the
    one filter the grid, Home's view of today (`HomeViewModel`, the today card's until calendar K1)
    and the widget all read, so don't re-inline it. Four things
    not to undo. **The wire form is `ContactWindowCodec` strings** (`"9|15:00|19:00|dad"`), never
    Gson over the data class, and `encodeAll` is canonical (sorted, de-duplicated). **A missing
    `contactWindows` key is not "none"**: an older build rewrites the whole document without it on
    every save, so the mirror keeps its own copy when the key is absent, and this build always
    writes the key on a pattern write (`[]` for none). **Proposal and swap writes carry the stored
    list verbatim** (`SharedCustody.contactWindowsWire`, `CustodyProposal.contactWindowsWire`):
    `firestore.rules`' `contactWindowsKeptOrDropped` refuses a proposal-only or swap write that
    *changes* the list — a pattern change riding on a write whose banner is suppressed — and allows
    one that *drops* it, which is what an older co-parent's write does. Re-encoding from the model
    there would be refused the day a newer build wrote an entry this one cannot decode. And **the
    MON-6 midweek toggle is not a window**: it is the whole day with the overnight, stays as it
    was, and no saved schedule is converted between the two. On the grid a window is a band in the
    window parent's tint with a full-hue edge (Day/Week) and a full-hue corner triangle (Month),
    both over the `DayCellFills` layers rather than a new fill competing with them.

25. **Every saved revision of a shared event is kept whole, and nobody can change it afterwards**
    (MON-4, September 2026, owner decision; schema 37). `docs/DESIGN-court-record.md` §4 is the
    design. Each create, update and delete of a non-private event through `EventRepositoryImpl`
    queues one row in Room's `event_version_outbox` and `data/versions/EventVersionRecorder`
    uploads it to the top-level `event_versions/{versionId}`: the event document exactly as
    `toFirestoreMap()` built it for that save (plus the tombstone fields on a delete),
    `editorUid`, `deviceTimeMillis`, and `recordedAt`, which the rule pins to `request.time`.
    `data/versions/EventVersionDocument.kt` is the one definition of that wire form. Six things
    not to undo. **`update` and `delete` stay `false` for every client** — that one line is the
    guarantee the export sells; the only path that removes a revision is account deletion, as
    admin, and only the departing parent's own. **`recordedAt` is written with
    `FieldValue.serverTimestamp()`, never a client value** — the rule refuses anything else, and
    the export labels the two clocks separately because they answer different questions (when the
    parent acted; when the server saw it). **A revision is queued in Room before the event's own
    upload, and deleted only once the server has it** — a failed event write re-queues the event
    (it is marked synced only on success) but re-sends it as it stands then, so a revision riding
    on that write would be lost exactly when the phone was offline; a
    `PERMISSION_DENIED` on a retry is checked with `exists()` against the server, because a second
    `set()` of a landed id is an update the rule refuses. **`event_versions` is not in
    `TOMBSTONED_COLLECTIONS`, and not in `SHARED_AUDIENCE_COLLECTIONS`** — a revision survives its
    event's 90-day sweep (a deletion is the edit a dispute is about), and unpair does not narrow it
    (the ex-partner keeps what they could see, as with the chat). **Private events produce no
    revision** (item 3), checked by the callers *and* by `EventVersionRecorder.record`. And
    **there is no stored revision number**: two phones offline would mint the same one and the
    create-only rule would refuse the second for ever; order comes from the two clocks and the
    export numbers revisions when it renders. Calendar friends cannot read revisions — the
    history is the parents' communication record, not the calendar. Done since (schema 39): the
    compared timestamp is `EventEntity.updatedAtMillis` (item 13), so a revision's embedded
    `updatedAt` is UTC text from an upgraded build and a wall clock from an older one — the export
    keeps labelling `deviceTimeMillis` and `recordedAt` as the clocks. **An older build's edits are
    recorded by the server** (September 2026, design §11): `recordServerEventRevision`
    (`functions/event-revisions.js`) writes `event_versions/srv_<eventId>_<commit time>` with
    `recordedBy: 'server'`, `deviceTimeMillis: null` and the editor the saved document names, only
    when no phone's revision matches the write key (`saved|<updatedAt>` / `deleted|<deletedAtMillis>`,
    defined in `EventVersionDocument.writeKey` and the function alike — change both). It skips a
    write that leaves the key unchanged (sweeps, backfills, re-uploads), a removed document and a
    private one. The export drops a server revision when a phone's revision of the same save exists
    and labels the rest `export_action_server_recorded`. Clients may neither write `recordedBy` nor
    create a `srv_` id. Do not make the events rule require a revision instead — it would refuse
    every edit from an older build. A server revision proves that the document changed, not who
    changed it: `lastModifiedBy` is not pinned.

26. **The export is a communication record, says so on its face, and is made on the phone**
    (MON-3, September 2026; the owner's MON-4 answer). Family tab → *Export the record*
    (`presentation/export`) picks a period and writes a CSV or an A4 PDF to `cache/exports/`,
    shared through the existing `FileProvider` (`file_paths.xml` → `exports/`). What goes in is
    decided in pure Kotlin — `domain/export/CommunicationRecordBuilder` builds the model,
    `CommunicationRecordCsv` and `RecordLayout` lay it out, `data/export/ExportFileWriter` only
    draws with `android.graphics.pdf.PdfDocument` — so the JVM tests reach every rule. Seven things
    not to undo. **The `export_statement_*` paragraphs are printed first in both formats** —
    "a record of what the parents recorded and wrote … not of what happened" is the owner's
    answer, not copy; don't shorten it, and a new format prints it too. **Revisions show both
    clocks under their own labels**, a revision still in the outbox says "not yet received by the
    server" rather than borrowing its device time, and an event saved before revisions existed is
    printed as its *current state*, never dressed up as a "created" revision dated today. **Read
    from the server with `Source.SERVER`, and say so when it failed** — `RecordSources.serverReached`
    false prints `export_record_incomplete` on the face; a record assembled silently from the cache
    is a record of one phone. **Never a private event, never a child's or pet's record** — the
    source reads events, messages and expenses only, and the builder drops `isPrivate` again
    whatever it is handed (item 3; design §4 on the medical profile). **Names, never roles** —
    every uid and slot goes through `parentLabelByUid`/`parentLabel` (the hard rule above).
    **CSV is RFC 4180 plus a formula guard** — CRLF, quoted fields with doubled quotes, one width
    for every record (the preamble is padded), and a cell starting `= + - @ \t \r` gets a leading
    apostrophe *inside* the quotes: half the file is the other parent's words. And **it is
    ungated**: MON-1 has not set a price, so there is no entitlement check and none is to be faked
    with a flag — the gate is MON-11's. Times use `RecordFormat` (fixed `Locale.ROOT` patterns
    with the offset printed); event start/end are the naive wall-clock values the schema stores,
    and the statement says so.
    **A reply says what it answers** (25 November 2026, chat replies; design item 8).
    `RecordMessage.replyTo` (`RecordReply`: the original's author by name, its time and its excerpt)
    prints in the PDF as "In reply to {name}'s message of {time}: “{excerpt}”" under the entry's
    sender line and before its words, and in the CSV's last column, "In reply to" (blank for an
    ordinary message and every other row kind; the same
    `RecordReplyText.line` writes both, in the record's zone, `export_in_reply_to` filled in one pass
    so a name that reads `%2$s` prints as written). Four things not to undo. **The original is
    looked up in everything the source handed over, before the period and the sticker filter**, so a
    reply inside the period to a message outside it still names it. **`CommunicationRecordSource`
    hands stickers over flagged** (`MessageInput.isSticker`) and `CommunicationRecordBuilder` still
    drops them from the printed messages, so the record gains no sticker entries but a reply to one
    prints "a sticker" rather than nothing (item 47). **A reply whose original is not in this
    phone's data prints a fixed line**, "In reply to an earlier message not in this record"
    (`RecordReplyTo.NotInRecord`, `export_reply_not_in_record`), in the PDF and the CSV column alike,
    so the same reply carries a reference on both parents' exports even when only one can quote it;
    never "unavailable", and never a server read for it. And **the excerpt is the whole original**
    (`ReplyExcerpt.forRecord`: its lines joined by spaces, cut at 80 characters with an ellipsis, or a
    file's name), not the thread's first line, so a record never reads as if the original said less
    than it did; the CSV column joins the last position, so every existing column keeps its place.
    **A registered export carries a record ID the server holds its SHA-256 under** (MON-16,
    `docs/DESIGN-court-record.md` §10; `functions/export-receipts.js`, `web/verify/`). Six more
    things not to undo. **The ID is reserved before the file is rendered, and the hash is of the
    exact bytes saved** — `ExportViewModel` reserves, renders with the ID, hashes, registers, then
    saves those same bytes; `ExportFileWriter.render`/`save` are split for that and nothing may
    touch the bytes between. **No file names an ID the server holds no hash for**: a phone that
    cannot reserve renders `export_verify_not_registered` on the face (and in every PDF footer),
    and one whose registration fails after a reservation renders the file *again* without the ID —
    never "registered" by default (`CommunicationRecord.verification` defaults to `Unregistered`),
    and the screen says so before the share sheet opens. **`verifyExport` is unauthenticated and
    answers with the receipt alone** — registered at, period, format, size and the fixed words "one
    of the family's parents"; never a name, a uid, a `familyId` or whether the account still exists.
    **`export_receipts` is closed to every client** (`allow read, write: if false`); only the
    callables touch it, as admin. **`recordedAt` is the function's clock** and a receipt is
    create-once: a second hash under a registered ID is refused, the same hash returns the original
    time. And **account deletion scrubs a registered receipt, never deletes it** — `generatorUid`
    and `familyId` blanked, the hash kept — because erasing one parent must not un-verify evidence
    the other has filed; reservations that never received a hash are deleted. The verification
    address is `BuildConfig.EXPORT_VERIFY_URL`, blank until `web/verify/` is hosted, and blank omits
    the line rather than printing a dead link. The chat immutability pin §4 called missing lives in
    `firestore-tests/rules/event-versions.test.js`'s last block: both parents, every field,
    `set()`, delete and a stranger, with `isRead` as the control.
    **The parenting plan is an optional last section** (MON-5 in the record, September 2026; a
    checkbox, on by default, `domain/export/RecordPlan.kt`). It prints `parenting_plan_disclaimer`
    and says it is the plan as it stood at export time, not for the period; lists every catalogue
    question, each parent's answer **by name**, and agreement exactly as
    `ParentingPlanComparison.statusOf` derives it — never a stored flag; keeps answers under retired
    ids under a "no longer asked" heading rather than dropping them (item 21); reads with
    `Source.SERVER` and, when that fails, prints this phone's copy *labelled as such* and marks the
    record incomplete; and says "no parenting plan recorded" rather than inventing one.

27. **A calendar-feed token is the whole authorisation, so it is hashed, scoped and never served
    past what the app itself would show** (MON-17, September 2026). `functions/calendar-feed.js`
    holds the pure half (token, RFC 5545 text, the custody port); `functions/index.js` the
    `createCalendarFeed`/`listCalendarFeeds`/`revokeCalendarFeed` callables and the `calendarFeed`
    HTTPS function; `presentation/settings/CalendarFeedScreen.kt` the one screen. Five things not
    to undo. **Only `sha256(token)` is stored** — it is the `calendar_feeds` document id — and the
    token leaves the server once, in `createCalendarFeed`'s URL; the app lists and revokes by a
    separate random `feedId` and keeps nothing on the device. Never log a feed path or a token.
    **`calendar_feeds` is closed to every client** (`allow read, write: if false`, pinned by
    `firestore-tests/rules/calendar-feeds.test.js`): a readable collection says which families have
    a link, a writable one mints a feed into somebody else's family. **A private event (item 3) and
    a tombstoned one (item 14) are never served**, nor one whose `familyId` is not the feed's or
    whose creator is not one of that family's two parents — the M-6 rule, and do not soften it with
    a fallback for unstamped events. **Parents are named, never slotted**: titles come from
    `users/{uid}.name`, the slot from `families/{id}.slots`, and a pair still sharing one slot gets
    no custody layer rather than a guess. And **the custody port must agree with
    `CustodyResolver`/`ContactWindowCodec`/`SeasonalLayerCodec`** — accepted swaps first, then the
    deciding seasonal layer (item 30), then the whole-day pattern, windows dropped when they name
    the day's own parent; change the Kotlin, add a fixture to
    `functions/test/calendar-feed.test.js`. A link is served only while its family is live (both
    profiles name each other); an unpair, an account deletion or 90 idle days end it with the same
    404 as an unknown token.

28. **Chat search reads this phone's Room copy of the open thread and nothing else; the pause
    before sending never blocks and never keeps what it looked at** (MON-15, MON-19, September
    2026). `ChatSearchRepository` has no Firestore branch on purpose — a server-side search would
    need an index that shows message text to a service — and it is bounded by the conversation on
    screen, which follows `ChatPartnerSource` (M-8). `MessageDao.searchCandidates` is only a
    `LIKE … ESCAPE '\'` prefilter: SQLite folds ASCII case and nothing else, so the decision is
    `domain/chat/ChatSearch` over `TextFold` (case and diacritics ignored, "cas" finds "čas"). Don't
    "simplify" it into a bare `LIKE` — four of the five languages break — and don't put an FTS4 table
    in front of it: `unicode61` matches token prefixes and does not fold й/ё/ї, so it would drop
    messages the search accepts (measured, ROADMAP MON-15; `ChatSearchTest` pins both). If a thread
    is ever measured slow, the prefilter is a `TextFold`ed column under the same `LIKE`. The hold (`SendHold`, on by default since October 2026 — `PreferencesRepositoryImpl`) keeps a
    message out of Room and the outbox until the pause ends, which is what makes Undo real, and hands
    a held message back to the draft store if the ViewModel is cleared rather than sending it. The
    hint (`ToneCheck`) is three string tests computed while rendering: it never disables Send, is
    never stored, logged or sent, and never calls itself "AI" — a tone model is MON-12.
    **Voice dictation is on-device only, and free** (September 2026, owner decision: the audio must
    not leave the phone). The composer's microphone (`ChatDictation.kt`, the pill's trailing icon,
    so the send button keeps its place; in `:shared-ui` since MON-24 phase 2, slice 11b, drawn only
    where the platform's `Dictation.available` agrees too, with its language from
    `Dictation.rememberLanguageTag`, the app's `presentation/chat/DictationLanguage.kt` on Android)
    goes through `domain/dictation/SpeechDictation`, bound to
    `data/dictation/OnDeviceSpeechDictation`: `SpeechRecognizer.createOnDeviceSpeechRecognizer`,
    shown only on API 33+ where `isOnDeviceRecognitionAvailable` says so — below that, or without
    one, there is **no button**, because `createSpeechRecognizer` binds whatever service the phone
    chose (usually Google's, which may send audio) and `EXTRA_PREFER_OFFLINE` is only a preference.
    Never switch it to the network recognizer or a cloud speech API without an owner decision, and
    update the privacy policy and `DATA-SAFETY.md` if that is ever decided. RECORD_AUDIO is asked on
    the first tap (`rememberMicrophonePermissionRequester`), dictated words are *appended* to the
    draft (`DictationText.merge`), audio buffers are never read, and the session ends when the
    parent types, sends, leaves or the app stops (`DictationViewModel`, device check §3.21).

29. **A professional reads one family, with both parents' consent, until a date, and never the
    chat** (MON-18, September 2026). A mediator, lawyer, guardian ad litem or therapist holds
    `professional_grants/{familyId}__{proUid}`, written only by `acceptProfessionalInvitation` —
    a **fourth** callable beside pairing, guest and calendar friend. `acceptPairingInvitation`
    refuses `kind: 'professional'` by name (redeeming it there would make a mediator a parent of
    the family they observe), and the guest and friend callables refuse it as not theirs; test all
    three whenever a kind is added. Five things not to invert. **Two consents to open, one to
    close**: `consents` is a `{parentUid: epochMillis}` map, the callable writes only the inviting
    parent's key, the rules let each parent add **only their own** (the nested `hasOnly` of item
    21), and `isProfessionalOf` admits nothing until the map `hasAll(familyParents)`; either parent
    **deletes** the grant alone, and there is deliberately no "withdraw my consent" edit — a parent
    who no longer consents revokes. **Always expiring**: the invitation rule refuses an end more
    than 180 days out, the callable clamps to 180 days from redemption and refuses a missing end,
    the rule compares `expiresAtMillis` against `request.time`, and `sweepLapsedProfessionalGrants`
    only tidies the row afterwards (it shares `sweepLapsedByExpiry` with the friend sweep, so a
    grant with no numeric expiry is never matched). **One family**: the grant id is built from the
    record's `familyId` and the caller's uid, the stored `familyId`/`proUid` must repeat it, and
    an event additionally needs its creator in `familyParents` — the same two checks as
    `isCalendarFriendOf`, for the same reason (M-6). Unpair deletes the family's grants; account
    deletion deletes both directions. **Read-only, and three collections only**: `events` (last
    disjunct), `parenting_plans/{familyId}` and `custody_models/{familyId}` (`get`, including a
    document not yet written). Never `conversations`/`messages`, `expenses`, `budgets`,
    `child_info`, `pets`, `family_settings`, `families` or `users` — `professional-access.test.js`
    pins each; don't widen it for an export, attach the export instead (MON-3/MON-16). **No Room
    table**: grants and the professional's reads are Firestore listeners (`ProfessionalRepository`),
    so a professional's phone never stores somebody else's family and the schema did not move. The
    professional's calendar is a list that **names** whose day it is rather than colouring it —
    this phone cannot know the palette each parent chose (design item 12). The push
    `professional_access_requested` is server-only, like `pairing_accepted`, and says consent is
    being asked for, never that access began.

30. **A seasonal layer replaces the pattern for its dates, lives inside the one custody document,
    and reaches the co-parent only as a proposal** (MON-14, September 2026; schema 38).
    `domain/custody/SeasonalLayer.kt` is the one definition — `{id, name, from, to (inclusive),
    patternDays, momDayIndices, startDate, contactWindows, priority}` — and
    `CustodyModel.getCustodyFor` answers from the highest-precedence layer covering a date
    (`SeasonalLayer.PRECEDENCE`: priority, then the later start, then the id) before the base
    pattern; `CustodyResolver` still puts accepted swaps above both, and stays the one lookup.
    `contactWindowsOn` answers from the deciding layer too — a layer replaces the whole pattern,
    afternoons included — and item 24 holds inside it. Five things not to undo. **The wire form is
    `SeasonalLayerCodec` strings** (`L1;id;priority;from;to;anchor;cycle;days;windows;name`, name
    percent-encoded), never Gson over the data class, and `encodeAll` is canonical. **An entry this
    build cannot read is kept verbatim** (`CustodyModel.unreadableLayers`), decides nothing and is
    written back — dropping it would let an older build erase a newer one's summer. **Item 24's
    three wire rules apply unchanged under the key `seasonalLayers`**: a missing key is an older
    build's write and the mirror keeps its copy; a pattern write always writes the key (`[]` for
    none); proposal and swap writes carry the stored list verbatim
    (`SharedCustody.seasonalLayersWire`, `CustodyProposal.seasonalLayersWire`), and
    `firestore.rules`' `seasonalLayersKeptOrDropped` refuses one that changes it. **Saving the base
    pattern carries the agreed layers** (`CustodyModelRepository.withActiveLayers`) — the form
    knows nothing of layers, and without that every fortnight edit would propose deleting the
    summer. And **a layer change is a pattern change**: `submitSeasonalLayers` goes through
    `submitPattern`, so a paired family gets a proposal, never an overwrite, and the section
    refuses to send while the co-parent's own proposal waits — and so does the repository: a pair
    with a shared document never falls back to `saveAndActivate`, which would push the pattern
    over the agreed one and the waiting proposal; it answers `COPARENT_PROPOSAL_WAITING` or
    `NOT_SENT` and writes nothing. The grid shows a layer only through the custody band it
    already draws — **no new colour, and no per-month banner** (the variable-height strip `CalendarScreen` removed for
    school vacations). `functions/calendar-feed.js` ports the codec and the precedence; change the
    Kotlin, change the fixture both suites share. **Holiday fairness (MON-20) only counts**:
    `HolidayFairnessCalculator` reads the same resolver, so swaps and layers count as drawn and a
    contact window is never a night; its "Propose a change" opens the layer editor.
    **An accepted schedule change keeps the past as history layers** (owner decision, 24 October
    2026: "change the colour only into the future"). `domain/custody/CustodyHistory.kt` freezes the
    outgoing base pattern over the days before the proposal takes effect — the later of its start
    date and the accepter's own date (`effectiveFrom`) — as ordinary layers with three marks: an id
    starting `hist-` (`isHistory`), priority −1000 (a real past layer still decides its dates; the
    new base pattern does not), and an English stored name ("Earlier schedule until …") that only an
    older build's list shows. Five things not to undo. **Only `CustodyProposalTransition.accept`
    makes them** — an unpaired save rewrites the past on purpose (it corrects a setup mistake), and
    an accepter on an older build makes none (an accepted loss, owner decision). **Layers, not a new
    key**, so an older build, the calendar feed and the export draw the kept past unchanged; don't
    move them to a key of their own. **They reach back to the outgoing anchor and at most three
    years, in layers of at most `MAX_LAYER_DAYS`**, never a longer one an older build cannot read;
    inside `MAX_LAYERS` the oldest history goes first, never a real layer; and a change that starts
    sooner cuts short the history of one still waiting to start. **They are hidden, and carried**:
    the seasonal editor lists real layers only, and every edit works on the full list. And **the
    calendar's proposal preview starts at `effectiveFrom`**, so it never previews a repainted past.
    A child's own schedule (item 33) has no history yet.

31. **A shared file is indexed in Firestore, stored in Storage under its family's path, and never
    reached by a download URL** (MON-23, September 2026). Two surfaces: the **vault**,
    `family_documents/{docId}` (Family tab → Documents, `presentation/documents`), with the
    bytes at `family_documents/{familyId}/{docId}/{fileName}`; and **chat attachments**, bytes at
    `chat_attachments/{conversationId}/{messageId}/{fileName}`, referenced from the message.
    `domain/files/SharedFilePolicy` holds the cap (under 20 MB) and the types (PDF, JPEG, PNG,
    HEIC/HEIF, WebP) that both rule files repeat — change all three together. Eight things not to
    undo.
    **One Room table, the vault index cache, and nothing else** (schema 43,
    `family_documents_cache`). The vault is a Firestore listener (`FamilyDocumentIndex`);
    `FamilyDocumentIndexCache` stores every **server-confirmed** snapshot as the family's whole set
    of rows (tombstones kept with `deletedAtMillis`, never listed) and lists them, under
    `documents_possibly_outdated`, only while the listener fails or answers from Firestore's own
    cache. It is the **index only** — the bytes stay in Storage and `SharedFileCache` — with **no
    outbox and no upload**: every write goes to Firestore first and reaches the cache only through
    the next server answer. Every read is scoped to one `familyId`, the repository refuses a family
    the signed-in uid is not in, and `clearAllTables` wipes it on an account switch. An empty cache
    is not an empty vault: with nothing stored it says "unavailable" or nothing, never "no
    documents". Don't add a column that uploads, a second cache for file bytes, or a read that isn't
    scoped to a family. A chat reference rides the `attachments` list `Message` already had, as a
    `ChatAttachmentCodec` string (`att1|path|type|size|sha256|name`) — never Gson over the data
    class, and never a new column.
    **The Storage gate is the path.** `storage.rules`' `isOneOfPair` splits the first segment —
    `FamilyKey.of`, the two uids — so the emulator runs every case
    (`firestore-tests/rules/storage-shared-files.test.js`); the cross-service `firestore.get()`
    it cannot run is not used. The cost is written in the rule: a path names its pair for ever,
    so a parent can still fetch that file after an unpair — which is now the point: **an unpair no
    longer narrows the vault** (owner decision, 25 October 2026; `family_documents` left
    `SHARED_AUDIENCE_COLLECTIONS` for `ERASED_AUDIENCE_COLLECTIONS`, which only account deletion
    uses). Both parents keep reading an ended family's documents, read-only, from Family → Earlier
    families (`Screen.Documents.forEarlierFamily`), and a create needs a **live** family
    (`isLiveFamilyMember`). Documents an earlier unpair narrowed are not restored. Don't widen a
    block to "signed in"; don't add `list`.
    **No download URL, ever.** A token URL bypasses Storage rules for whoever holds it.
    `SharedFileStorage` has no `downloadUrl` call; a reader downloads as themselves, and
    `vaultKeysOnly` refuses a `downloadUrl` field.
    **The digest is checked, not decorative.** Every upload stamps `uploader` and `sha256` in custom
    metadata (the rule requires both), `SharedFileCache` renames a download into place only when
    its SHA-256 matches, and the export lists attachments by name and SHA-256
    (`RecordFormat.messageText`), never by their bytes. Nothing may overwrite a stored object
    (`resource == null` in the rule — the emulator treated an overwrite as a create).
    **A chat message is written only after its file is stored.** `MessageRepositoryImpl.deliver`
    calls `AttachmentUploadGate.ensureUploaded` (`ChatAttachmentOutbox`) before the Firestore write,
    so a message whose upload failed stays SENDING/ERROR, shows "Not uploaded yet" and no tick, and
    the ordinary outbox retries it with its staged file in `files/chat_outbox/{messageId}/`. Don't
    move the gate after the write. A bubble only opens a reference stored under its own message
    (`ChatAttachmentCodec.belongsTo`).
    **Shared by definition.** A vault document has no private form (item 3 does not apply), needs
    a family (`isFamilyMember`, not `familyIsMineOrBlank`), and its audience is bounded by
    `isMyAudience` *and* by the family id, so a parent with two families cannot file one family's
    court order into the other's. The screen says so before anything is added.
    **Only the uploader renames, re-files or deletes, and a delete is a tombstone** (item 14).
    `sweepDeletedDocuments` removes a vault tombstone **and its file** after 90 days
    (`FILES_SWEPT_WITH_TOMBSTONE`); no client can delete a chat file at all.
    **Account deletion reaches both**: the departing parent's vault documents and their folders
    (`AUTHORED_FILES.family_documents`, keyed on the stored `familyId`, never a blank prefix), and
    every conversation's `chat_attachments/{id}/` with the thread.
    None of it works live until `firebase deploy --only storage` — the known issue below.
    **Record photos follow the same shape since L-4** (Legal item 8): the same `SharedFileStorage`
    and `SharedFileCache`, a `ph1|` reference instead of `att1|`, and `solo_{uid}` folders before a
    family exists.

32. **The parenting plan never becomes a schedule by itself; a proposal cites it and never parses
    it** (MON-21, September 2026, owner decision). `domain/parentingplan/PlanScheduleLink.kt`
    names the schedule questions (`SCHEDULE_QUESTIONS`: `care_weekday` → base pattern,
    `holidays_school`/`holidays_special` → a seasonal layer) and offers **Propose as the schedule**
    only when `ParentingPlanComparison.statusOf` is `AGREED`, the account is paired, and no
    co-parent proposal waits (`CustodyProposalTransition.pendingFromCoParent`, shared with the
    seasonal section). Four things not to undo. **The parent builds the pattern** in the ordinary
    editor under a read-only quote of the answer; nothing turns the free text into a pattern, and
    saving goes through `submitPattern`/`submitSeasonalLayers` unchanged — a paired family gets a
    proposal, never an overwrite. **The citation is one top-level key, `proposalPlanCitation`,
    beside `proposal`**, as a `PlanCitationCodec` string (`"p1|<questionId>|<16 hex of SHA-256>"`),
    never Gson; `CustodyProposal.planCitationWire` carries it **verbatim**, unreadable ones
    included, so a swap write re-sends what was there. The hashed text is both agreed answers,
    sorted and joined (one text when identical), so either phone derives the same hash. **The
    rules bound it and tie it to the proposal**: it is in the proposal-only and swap `hasOnly`
    lists, `planCitationValid` requires a string of at most 128 characters beside a `proposal` and
    lets only that proposal's author put or change it, and `planCitationKeptOrDropped` keeps a swap
    from changing it while an older build may drop it; accept, decline and withdraw clear it with
    the proposal. And **the reader re-derives, never trusts**: the proposal card says "From the
    parenting plan" only while the plan still hashes to the citation, "changed since" once it does
    not, and nothing for a missing key (an older build), an unreadable one or an unknown question
    — never an error. The calendar feed never reads `proposal`, so it never reads this.
    The same live `pendingProposalCitation` is printed by Home's proposal pop-up
    (`presentation/home/AwaitingDialogs.kt`, which takes a `ProposalAsk` and an `AwaitingActions`
    so its signature stays small) and by Home's Details sheet (`RequestDetailsSheet`, through
    `HomeRequestsContext.proposalCitation`); the calendar's review banner printed it too
    (`ChangeRequestBanner`'s `detail` line) until calendar K1 took that banner off the grid. Don't
    re-derive it per screen.
    **The export reads the citation from the chat, not the custody document**: the
    `CUSTODY_PROPOSED` card carries the same codec string as `activity.planCitation`, because
    messages can't be edited and the document drops the key once the proposal is answered. The
    record prints the question as cited when the proposal was made (`RecordFormat.planCitation`),
    never re-hashed against today's plan.

33. **A child's own schedule overrides the family's inside the one custody document, and is the
    family schedule everywhere it is not asked for** (FAM-4, September 2026; schema 42).
    `domain/custody/ChildScheduleOverride.kt` is the one definition — `{childId, patternDays,
    momDayIndices, startDate, contactWindows}` — stored under `childOverrides` as
    `ChildOverrideCodec` strings (`C1;child:<id>;<anchor>;<cycle>;<slot-1 days>;<windows>`, the
    child in its `FamilyMemberRef` form), never Gson, never a second document per child (SEC-4's
    comparison would multiply). Room keeps it in `custody_models.childOverridesJson` (null = none,
    `ChildOverrideJson`). Five things not to undo. **An override is self-contained**: the family's
    seasonal layers and accepted swaps do not move an overridden child, and `getCustodyFor` never
    reads overrides — `ChildCustody` is the separate question. **Item 24's three wire rules apply
    under `childOverrides`**: a missing key keeps the mirror's copy (`ChildOverrideJson.mirrored`),
    a pattern write always writes the key, proposal and swap writes carry
    `SharedCustody`/`CustodyProposal.childOverridesWire` verbatim, and `firestore.rules`'
    `childOverridesKeptOrDropped` refuses one that changes it; unreadable entries (another version,
    a second entry for one child, past 16) are kept verbatim. **Saving the base pattern carries the
    agreed overrides** (`CustodyModelRepository.withActiveLayers`), and **a change is a pattern
    change** — `submitChildOverride` goes through `submitPattern`, so a paired family gets a
    proposal. **It appears at two, never at one**: the calendar band follows a child only when the
    member filter is exactly that child (`presentation/calendar/ChildCustodyBand.kt`, which also
    switches the swap markers and long-press off — a swap is about the family schedule), Home's
    hero adds "<child> is with <parent> today" per child only on a day they are apart
    (`ChildrenToday`, names, never colours), and custody setup's "Different schedule for a child"
    scopes the same editor to one child (`CustodySetupViewModel.editSchedule`) and is hidden below
    two children. **The calendar feed stays the family schedule** and ignores the key. See
    `docs/DESIGN-custody-per-child.md`.

34. **The private journal never leaves the phone** (MON-22, schema 41). `journal_entries` has no
    `syncedToFirestore` column, no Firestore data source, no rule and no push;
    `JournalRepositoryImpl` depends on `JournalDao` alone, and every query is scoped to the author.
    `clearAllTables` (account switch, deletion) wipes it; sign-out keeps it. `familyId` is stamped
    at create and never re-derived (item 18). The only exit is the export's "My private journal"
    checkbox, **off by default**, which prints this parent's entries for the period after the
    expenses, labelled in both formats as one parent's private notes the other never saw, with that
    phone's clock (`domain/export/RecordJournal.kt`). Don't add a sync path, a backup or an outbox
    column.

35. **The school import talks from the phone to the school, keeps no Bakaláři password, and never
    deletes by absence** (MON-8, September 2026; Bakaláři first, EduPage the second source since
    November 2026, below). `data/school/bakalari/` is the client (`/api/login`
    with `client_id=ANDR`, `/api/3/timetable/actual`, `/api/3/events`, the school directory at
    `sluzby.bakalari.cz`), parsed by hand over a JSON tree (kotlinx.serialization's `JsonElement`
    since MON-24, read as leniently as Gson's tree was) — no reflected DTO, so R8 has nothing to
    rename. `SchoolImportPlanner` is the pure decision. **The client and the directory are on
    Ktor in `shared-data/` since MON-24 phase 2** (OkHttp before; the parsers, the authorizer,
    the store and the importer followed in Task 8i — see "Where a `data/…` path lives"), and send what OkHttp 4.12 sent, form
    encoding and address included: `BakalariRequestShapeTest` and `WebAddressVectorsTest` hold the
    bytes, because the event ids below hash the address `BakalariUrls.normalize` writes. It also
    waits and follows redirects as OkHttp did (`HttpTimeouts.SCHOOL`, `Redirects.OKHTTP_4`: a sign-in
    answered 307 or 308 is posted again; `BakalariRedirectsTest`), because Ktor's own redirect plugin
    follows GET only. And it names itself as OkHttp did, `User-Agent: okhttp/4.12.0`
    (`Redirects.userAgent`): Ktor's engines say `ktor-client` when a request sets none, and a
    school's proxy may let through only the agents it knows. Ktor also adds `Accept: */*` where the
    client asks for no type (the sign-in and the `/api` check), which OkHttp did not send. Don't hand
    an address or a form to Ktor's own encoders, and don't let a logging plugin near the client (the
    form carries the password). Six things not to undo.
    - **The password is used once and dropped.** A connection is one `EncryptedPreferences` key,
      `school_connection_<16 hex of sha256(uid|baseUrl|username)>`, holding the tokens, the child,
      the family and a ledger of imported ids, and naming its owner uid — the store refuses it to
      another account. The refresh token rotates: `BakalariAuthorizer` holds a mutex and **stores
      the new token before using it**, and an `invalid_grant` means "ask for the password again",
      never "delete the connection". Sign-out, an account switch and deletion remove every
      connection, each through `SchoolConnectionStore.clearAll()`; a Google Calendar disconnect
      does **not** — since October 2026 it removes Google's own keys and nothing else
      (`EncryptedPreferences.removeGoogleCalendarAccount`). The keys stay exempt from
      `EncryptedPreferences.clear()` like the slot markers, an exemption made while that disconnect
      still called `clear()`; keep it, since the three explicit calls are what forget them.
    - **One connection is one child in one family, chosen explicitly.** The family is asked for at
      two or more and never pre-selected; the child is pre-selected only when there is exactly
      one. Imported events are `eventType = "school"`, not private, `forMembers = [child:<id>]`,
      `parentOwner` the importer's own slot.
    - **An event is shared with its own family's co-parent** (`domain/family/FamilyAudience`): the
      import runs in the background for the family its connection names, whichever the switcher
      shows, so `EventRepositoryImpl.shareTargets` and `SyncService`'s upload name the other parent
      of the event's `familyId` while that pairing is live, and fall back to the family on screen
      otherwise. Don't go back to "the partner on screen" for every event.
    - **Ids are derived**: `"school-" +` 32 hex of sha256(`"bakalari|" + baseUrl + "|" + username +
      "|" + kind + "|" + key`), kinds `event`, `hours`, `dayoff`. Two parents connecting the same
      school account de-duplicate instead of doubling up.
    - **Nothing is deleted by absence and nothing is resurrected.** A school's summer purge empties
      its responses; an import that deleted what it no longer saw would erase the term. A school-hours
      event for a day that became a day off is deleted, and **disconnecting a school deletes the
      events its ledger names for today or later** (owner, 9 December 2026, after the meeting with
      Zuzana; `SchoolAccounts.disconnect`), quietly, through the ordinary delete; past ones stay. A pending tombstone, or a
      ledger id Room no longer holds, is never re-created — the parent deleted it. An event is
      rewritten only when the school's fingerprint (title, description, start, end) changed, and
      only those fields, through `copy()`, so a parent's edit survives until the school changes
      it. Nothing before today is touched.
    - **School hours are an option of each connection, events are not** (owner decision, 21 November
      2026; `SchoolConnection.importHours`, design
      `docs/superpowers/specs/2026-11-21-school-hours-optional-design.md`). A new connection starts
      with it off, a record written before the option reads on, and the record carries
      `"importHours": false` only when off. Off, the planner creates no school-hours event and deletes
      those this connection made for today or later (the import's second deletion, its own `hours`
      kind only), and drops them from the ledger so switching on imports them afresh; events and days
      off come in either way, and so do EduPage's tests and homework (a Bakaláři connection has none). The switch is the import screen's "Lesson times" row.
    - **Quiet writes, daily job.** The import writes through the event use cases with
      `announce = false` (no chat card per event; revisions are still recorded), skips a day off the
      holiday provider already draws, merges a run of days off into one event, and runs as unique
      periodic work `school_import_daily` (network required, `KEEP`) that cancels itself when no
      connection is left; "Update now" calls `SchoolImporter.sync` directly. Windows: school events
      90 days ahead, timetable four weeks.
    Nothing here reaches our servers except the imported events themselves, which sync like any
    shared event. What a live school server answers is unverified until `docs/DEVICE-CHECKLIST.md`
    §3.18 is run.
    **EduPage is the second source** (November 2026; design
    `docs/superpowers/specs/2026-11-12-edupage-import-design.md`), behind the `SchoolSource` seam, in
    `shared-data/`'s `data/school/edupage/` (`EdupageClient`, `EdupageSource`, three parsers over a
    JSON tree, as Bakaláři's). It reads the timetable (`curentttGetData`) and the timeline (events,
    tests, homework) for the child; EduPage has no API, so the protocol is inferred from the
    open-source `edupage-api` 0.13.3, and was **checked against one live Czech school on 21 November
    2026** (a parent's account, from a cloud session; the answers' shapes, names and ids replaced, are
    the `live…` fixtures of `EdupageParsersTest`). The phone's screens and the co-parent's side are
    still `docs/DEVICE-CHECKLIST.md` §3.36. Six things not to undo, and four the live answers taught:
    - **A parent's children are `parentStudentids`**, else the pupils whose `parent1id`…`parent3id`
      name the parent; a parent's `dbi.students` is the whole class (24 pupils for one child).
    - **A school may refuse a parent the pupil's timetable** ("Insuficient priviledges",
      `rights.students: false`): the source then asks for the child's class (`table: "classes"`), which
      still carries the child's own clubs. Lessons are `card` items, not `lesson`.
    - **The timeline is the child's by `user` in the answer's `childGroups[studentId]`**, with the
      `ydNNNN@` school-year prefix ignored; names (`user_meno`) only when an answer has no groups. A
      homework's audience is a plan (`CustPlan…`), which a class name never matched.
    - **An event's title is `data.name` and its time the bell times of `data.period` for
      `data.durationperiods`** (`dbi.periods`), **else its own `data.starttime`–`data.endtime`**
      (2 December 2026, live: a fair, a theatre visit, skating carry clock times and no period, and
      were imported as whole days); only `"allday": true` or neither makes a whole day. A cancelled
      one is dropped. A homework is titled by
      `data.nazov` without the one-word mark EduPage adds once it is edited ("Změněné: …").
    - **An event's details are quoted from the school's own messages, on an exact match only**
      (owner decision, 21 November 2026: better a missing detail than somebody else's;
      `EdupageEventDetails`, `EdupageNotes`, design
      `docs/superpowers/specs/2026-11-21-edupage-event-details-design.md`). A message or
      noticeboard post to the child's groups or all the school's parents (`Rodic*`), sent before the
      event's day, whose folded text holds the event's whole name (and its date when another event
      of the child shares the name), goes into `SchoolEvent.description` under the day it was sent:
      whole when it names the event in its opening and no other date, else only the paragraph. A
      published fee (`ls` 7814) adds the school's own sentence. Never a message to this parent
      alone, never fuzzy matching or a model, never a string of ours (the text reads in the
      school's language on both phones). The timeline is read 120 days back, because EduPage filters
      it by when an item was created: a shorter window missed older events on a new connection and
      dropped a detail as its message aged.
    - **The password is stored, the one exception to "used once and dropped"** (owner decision):
      EduPage has no refresh token, only a session cookie that expires, so the connection keeps the
      password (`EdupageSecrets`: password, cookies, studentId, device token), sealed in
      `EncryptedPreferences` like every connection, signed in with once a day and whenever the
      cookie is refused. It goes only to `edupage.org` and `*.edupage.org` (`originOf` and the
      redirect rule refuse any other host), is never logged, and goes with the connection
      (disconnect, sign-out, account switch, deletion). A Bakaláři connection still stores none.
      The privacy policy, P11b, DATA-SAFETY and DPIA R16 say so; change them with this.
    - **Its own key prefix**, `school_edupage_connection_`, so an older build (which reads
      `school_connection_`) never tries Bakaláři's refresh against an EduPage record; the store's
      `clearAll()` and the `EncryptedPreferences.clear()` exemption cover both prefixes.
    - **Ids name the child, not the login**: `"edupage|" + host + "|" + studentId + "|" + kind + "|"
      + key` hashed like Bakaláři's, because one login lists several children and each parent has
      their own login for the same child. Kinds are `event`, `hours`, `dayoff` and the new `task`
      (a test or homework, a dated all-day event "Subject: title", keyed on EduPage's item id).
    - **The school's address is required** (owner, 25 November 2026): sign-in is not offered while the
      EduPage address is blank (`ConnectSchoolUiState.canSignIn`), never a lookup from the login alone.
    - **A pupil's own timeline entry is matched by name or class** (`user_meno`, whitespace and case
      folded) or whole school; anything else is not the child's and is dropped.
    - **A second factor is not handled by the app**: `EdupageException.SecondFactor` says "approve
      the sign-in in EduPage, then try again"; the app never sees the code, and the cookies it was
      given are kept for the retry. A captcha is refused the same plain way.
    - **On in release since 24 November 2026** (owner: tested on a phone): the connect screen's
      EduPage row follows `AppBuildValues.edupageImport` (`BuildConfig.EDUPAGE_IMPORT`,
      `COPLANLY_EDUPAGE_IMPORT`, default on in debug and in release; `-PCOPLANLY_EDUPAGE_IMPORT=false`
      hides it for one build). The iPhone does not offer it yet (`IosApp.start`).
      The R8 probe runs the client and parsers on `CannedEngine` (`HttpImportProbe`, the case
      "EduPage sign-in, timetable and timeline through the minified Ktor pipeline", required by
      `check-r8-probe.js`).

36. **AI assist is a server-side callable, off until configured, and never sees more than it
    needs** (MON-12, September 2026, owner decisions; `functions/ai-assist.js`, `aiAssist` in
    `functions/index.js`, `functions/README.md` "AI assist"). Claude on **Google Cloud Vertex AI in
    an EU region**, called as the functions' service account. Seven things not to undo.
    - **No key, no model call from the client, ever.** The app calls `aiAssist` in `europe-west3`;
      the model is reached only from the function. Don't add an SDK, a key or a direct endpoint to
      the app, and don't add a "just for debug" path.
    - **Off until the owner configures it.** `aiConfig` needs `AI_ENABLED=true`, an `AI_MODEL` (no
      default: availability per EU region is the owner's to check) and an `europe-…`
      `AI_VERTEX_REGION`; anything less answers `ai-disabled` and reads nothing. Don't add a default
      model or accept a non-EU region. The client's feature flag stays **off in release** until
      billing (MON-11) exists.
    - **Consent first.** `users/{uid}.aiConsent = {version, grantedAt}`, written by the owner only
      (`firestore.rules`' `aiConsentShapeValid`), deleted to withdraw; `AI_CONSENT_VERSION` (1) is
      mirrored by the app — bump both when the consent wording changes. The check runs before any
      thread is read.
    - **A reply reads 20 messages of a live thread, and nothing else.** The caller must be a
      participant, the pairing live on both profiles and the thread not kept after a departure —
      the same checks as `notifyOfChatMessage` and the `messages` rule. Attachments are named,
      never downloaded. Don't raise the cap or add other collections (events, child records) to
      the prompt without a new legal assessment: ROPA P15 and DPIA R17 are written for this scope.
    - **A summary is numbers only.** `validateMonthStats` refuses any key outside its list, so free
      text cannot ride along; no message text is read for it. A new figure is a change to that list,
      the prompt, the test and the policy.
    - **Messages are data, not instructions** (the other parent writes half of them): inert JSON
      inside tags a message cannot close, and a system prompt that says so. Keep both; the draft
      goes to the requester only, who edits and sends it — nothing here writes to the chat.
    - **Nothing is stored or logged but numbers.** One log line: uid, task, outcome, token counts,
      latency, HTTP status. Never a prompt, a message, the hint, the figures or the output — not
      even in an error. `ai_usage/{uid}` (a UTC date and a count, closed to clients, deleted with the
      account) is the only thing written. `test/ai-assist.test.js` pins each of these.
    **The CoPlanly assistant is the same rules with tools** (December 2026, owner decision after the
    meeting of 9 December; `functions/ai-agent.js`, the `aiAgent` callable, `presentation/assistant/`,
    the **Assistant tab**, the fifth, between Calendar and Chat, drawn only where AI is offered).
    The tab opens on starter questions and says the conversation stays on the phone; its prepared
    swap switches to the Calendar tab, its event opens the form. A parent asks about the family's calendar; the server answers through
    six tools, four that **read** (`custody_schedule`, `family_events`, `open_requests`,
    `coparent_busy`) and two that **prepare** (`suggest_day_swap`, `suggest_event`), which return an
    action the app opens in the calendar's swap selection or the event form (`AssistantHandoffs`) for
    the parent to send. Six things not to undo: **nothing it does writes** — no tool writes, and a
    prepared action is sent only by the parent's own Send or Save; **one live family**, the caller's,
    checked by `liveFamily`, every read keyed on its id; **the co-parent's own calendar only under
    their share** (item 53), titles only in titles mode; **no chat, health records, documents,
    expenses or another family** — a new tool is a new assessment (ROPA P15a, DPIA R17a); records go
    to the model as inert JSON, which says they are data; and **the conversation lives on the phone
    only**, sent with each question and kept nowhere, one daily count per question. The AI consent is
    version 2 since then, its wording naming the assistant. The `eu` multi-region is accepted beside
    `europe-…` regions (`aiplatform.eu.rep.googleapis.com`), since newer Claude models are offered
    there rather than in single EU regions — the owner checks the address in Model Garden.
    Not AI, and not to be confused with it: `ToneCheck` (item 28), on-device receipt OCR (item 10)
    and on-device voice-to-text — none of them may start calling this function.

37. **A pairing code names its inviter before it is redeemed, and the link is a web address only
    once its page exists** (October 2026; beta testers could neither tap the link nor tell whose
    code they held). Every way a code arrives — typed, scanned, a link, the Play install referrer —
    goes through `PairingViewModel.redeemCode`, which calls `previewPairingInvitation` and asks once;
    only its yes (`answerConfirmation`) calls the accept. A parent not yet linked is asked by the
    full-screen **invitation** (`InvitationView`, October 2026: "{first name} invites you to
    CoPlanly", one line on what it is and four rules both parents share — one shared calendar where private entries stay private), a parent already linked
    by the short "Link with {first name}?" dialog. Seven things not to undo.
    - **The preview refuses what the accept refuses.** `assertRedeemableCoParentInvite` holds the
      invitation checks both callables run, and the preview adds the already-paired and slot
      (`slotsForPairing`) refusals, so a dialog that names somebody is never followed by a
      refusal. It writes nothing.
    - **A first name, never an address.** `previewFirstName` keeps the first word and drops one
      containing `@`; nothing else about the inviter is returned. The preview is signed-in only and
      rate-limited per account (20 per ten minutes per instance, ten instances), because a code is
      a bearer credential and the preview must not become a cheaper way to sweep codes.
    - **Every redeem counts its misses** (security audit, October 2026; `functions/redeem-guard.js`).
      The four accept callables and the preview share one per-account count of unknown codes in
      `redeem_attempts/{uid}` (closed to clients, deleted with the account) and refuse an account
      past ten in an hour with `resource-exhausted`, `too-many-attempts`. Only a `not-found` counts:
      a real code refused for another reason was a hit. A new redeem callable goes through it too.
      **The check and the count are one step** (security audit, December 2026): each redeem
      reserves its attempt (`pending`) in a transaction before it runs and settles it after, so a
      burst of parallel calls cannot all pass the check; a reservation that cannot be written
      refuses (`unavailable`, `busy`), and a settle that fails leaves the attempt counted.
    - **An invitation carries no e-mail address** (security audit, December 2026). The create rule
      requires `toEmail` blank and the sender's `fromUserEmail` blank or their own verified
      address, every client writes it blank, and the pairing screen lists no invitations addressed
      to an e-mail (`PairingState`'s `incoming` is always empty). A code is how an invitation
      travels; don't bring back an e-mailed one, which named its addressee to whoever wrote it.
    - **A preview that says nothing still asks.** `PairingError.Unknown` — a backend without the
      callable (a `NOT_FOUND` with no reason, which `PairingFunctions.previewInvitation` tells apart
      from a missing invitation) or its rate limit — opens the old nameless dialog and lets the
      accept decide. Every other failure goes on the field with no dialog.
    - **The web link is shared only behind `BuildConfig.PAIRING_WEB_LINK`** (`publishedPairingWebLink`,
      false until `web/pair/` is hosted), through `pairingLinkFor`, so the share text and the QR
      never disagree. `PairingUri` *reads* both forms always, and `MainActivity` accepts the https
      one only on `PairingUri.WEB_HOST` under `/pair/`. The manifest's `autoVerify` filter opens the
      app directly once `web/.well-known/assetlinks.json` names its signing key (`web/README.md`).
    - **The page never names anybody and makes no request** (`web/pair/index.html`): it is public,
      and the name is the app's to show to a signed-in account. Its Android button is an `intent:`
      link bound to `app.coplanly` with Google Play as the fallback; its links are absolute, because
      the rewrite serves it at `/pair/CODE/`.

    - **The invitation's facts are true today and worded narrowly.** "A schedule change or a day
      swap waits for your yes" — never "nothing changes without your yes", because an older build's
      event marked important still lands without an answer (item 2). Change a fact when the rule under it changes.
    - **The Play link carries the code as the install referrer** (`playStoreUrlFor`,
      `pair=<code>`; `web/pair/`'s Play fallback too), and `PlayInstallReferrerSource` offers it to
      `MainActivity`'s pending code on every launch **until it is handed off** to a signed-in
      pairing screen (`markHandedOff`, `InstallReferrer.isHandOff`) — not merely until read, which
      lost it on a rotation or a process death before sign-in. Only into an empty slot, only as a
      prefill, and `SERVICE_UNAVAILABLE` is asked again rather than taken as "none". Its mark is a
      plain preference file, not `EncryptedPreferences`, whose `clear()` at sign-out would hand the
      code to the next account. Instrumented tests replace it
      (`FakeInstallReferrerModule`).

38. **A child's or a pet's audience is its own family's** (October 2026, tester feedback phase 0).
    Every writer of a `child_info` or `pets` audience — `SyncService.syncChildInfo`,
    `ChildInfoRepositoryImpl` (save and pull), `PetRepositoryImpl` (save, pull and
    `repairAudience`) — names the co-parent through `FamilyAudience.recordPartnerFor`, never
    `UserEntity.partnerId`, which since M-8 is only the family on screen. That is how a parent in
    two families leaked one family's children to the other: switching to the second family and
    syncing once re-uploaded every child of the first with `sharedWith: [me, the second family's
    parent]` — medical profile, allergies, medications, GDPR Art. 9 data about a child, handed to an
    adult it was never about and gone from its own family's — and every pet pull added that parent
    beside the first. The rules let it through, because item 23's bound was "any of the caller's
    co-parents". Four things not to undo.
    - **A stamped record never falls back to the family on screen.** It names its own family's
      other parent while they are one of this parent's co-parents, and nobody once that pairing has
      ended. Events keep `FamilyAudience.partnerFor`, which does fall back; a child's record must
      not, because a guess is a disclosure. The `child_info_updated` push follows the record too.
    - **An unstamped record names nobody while there are two or more co-parents**, and the family
      on screen while there is exactly one (unchanged). With two, nothing says which family it is
      about: `FamilyIdBackfill` stamps nothing (item 18), `familyToStamp` leaves an existing one
      unstamped at save, and the server declines the same guess (`ambiguous`). A child or pet
      created now is stamped with the family on screen, because it is created in it.
    - **The rules hold the same line** (item 23, `onlyFamilyAddedToItsFamily`), so an older build
      that still leaks is refused once they are deployed. `MultiFamilyRecordsTest` (e2e) runs
      Alice's real repositories and sync with the second family on screen and requires the first
      family's audience **and** the row marked synced on her phone — the second half is what shows
      her client computed an audience the rules accept, rather than the rules quietly refusing a
      leaking client. `FamilyAudienceTest` and `child-pet-family-audience.test.js` pin the rest.
    - **What was already written is repaired by an operator, not by a client.**
      `repairChildAndPetAudiences` (`functions/index.js`, the `BACKFILL_ADMIN_UIDS` allow-list,
      `functions/test/child-pet-audience-repair.test.js`) drops from every family-stamped child's
      and pet's `sharedWith` whoever is neither of the family's two parents nor, on a child's
      record, a guest its `guests` map names, and puts the family's other parent back only while
      the family is live (both profiles name each other) — an unpair's narrowing is never undone.
      It writes `sharedWith`, and `guests` where a grant was given by anyone outside the family
      (counted as `guestsDropped`), skips a blank family, and logs counts only
      (`audienceRepairCounts`). **It was not run by the owner's decision of 20 October 2026,
      reversed on 5 December 2026**: the leak is a breach of a child's health data, assessed,
      notified and repaired by `docs/legal/incidents/2026-10-cross-family-leak.md`. Its
      `{report: true}` returns the affected families to the operator alone; never put them in the
      repository, a log or a ticket.

39. **A pairing transition is a change of the co-parent set** (October 2026, tester report #4).
    `PairingRepositoryImpl.onPairingStateObserved` keys its applied marker (`AppliedPairing`) on the
    uid and every co-parent the account's own document names — `partnerIds` ∪ `partnerId`, the
    union `partnersOf` and `UserRepositoryImpl.partnerUids` follow — never on `partnerId` alone.
    `acceptPairingInvitation` keeps `partnerId` on the *first* co-parent and adds a second only to
    `partnerIds`, so a parent whose code a second co-parent redeemed saw nothing happen on their own
    open phone — no sync, no family in the switcher, no thread — until a sync tick or the push came
    along, while the accepter's phone, whose `partnerId` did move, had it at once. The set rides
    beside the state (`ObservedPairing`), not on `PairingState`: only the mirror needs it, and a
    change of the set alone must reach the mirror without re-emitting a state no screen draws
    differently. Four things not to undo.
    - **Each newcomer gets what the first pairing gets**: one `SyncRequester.requestSyncNow()`, a
      place in Room's `partnerIdsJson` and the conversation. A process that has applied nothing yet
      finds every co-parent new — still one sync request, and each thread ensured, which
      `PostPairingConversationSetup` is built to repeat on every launch.
    - **The Room list is additive.** A co-parent the server stopped naming is left for the sync to
      drop (`SyncService.syncUserData` copies the server's set over it): an own document that is
      not there at all — an offline first read with nothing cached — reads as no co-parents, and a
      list emptied on that evidence would take every family off the switcher. Newcomers go at the
      end, so the first family stays the first.
    - **The selection is reconciled, never switched.** A new family joins the switcher; it does not
      take over the screen (`MultiFamilyTest` and `OnScreenFamiliesTest` assert both). A failed or
      cancelled mirror puts the marker back with `compareAndSet` to what was applied before,
      unless another collector has moved it on, so the next emission retries.
    - **A switch to a family this device does not know yet waits sixty seconds.** The tap on a
      second family's `pairing_accepted` push can land before the listener or a sync brings that
      family in, and `SelectedFamilySource.select` used to refuse it, opening on the family already
      on screen. It now remembers the request (`pendingSwitch`, in memory, for the account that
      asked, `PENDING_SWITCH_MILLIS`), and the `reconcile()` that brings the family applies it. A
      later `select` replaces it; a lapsed one, or another account's, is dropped; a family the
      account is not in never arrives, so nothing ever comes of it.

40. **Requests are derived for the family on screen, through one source** (October 2026, tester
    feedback phase 2). `presentation/changerequests/RequestsSource` scopes the change requests, day
    swaps, events awaiting an answer, the custody proposal and the expense split proposal to the
    family the switcher shows
    (`domain/changerequests/RequestScope`), and everything that speaks of requests reads it: the
    inbox (`ChangeRequestsScreen`, titled **Requests**, in three sections — *Waiting for your
    answer*, *Waiting for {co-parent}*, *History*), Home's **Requests** block (design item 5: its
    action cards and "Waiting for {co-parent}" rows come from the inbox's own flat list and answer
    through the inbox's own actions), Home's pop-ups, the co-parent's feed behind "N new"
    (`HomeFeed`) and the Home tab's badge — so Home counts from one `RequestInbox`, its `count`, and
    the badge and the block's "N for you" are one number. **Home is where requests are counted and
    answered since calendar K1** (November 2026): the calendar's banner over the grid, which counted
    `countWithoutProposal` beside a banner of the custody proposal's own, is gone, and nothing on the
    calendar counts requests now. Seven things not to undo.
    - **Swaps and the proposal come from the family's own custody document**, asked for by its id
      (`CustodyModelRepository.observeSharedOf`), and so do the mini months' custody days — never
      from `observeShared` alone, which replays the previous family's document until the next
      one's listener answers. Room's one active custody model, which kept the previous family's
      schedule and swaps while the family on screen had no document, is how another family's swap
      reached this inbox, Home's count and its pop-up (phase 2 review). Room keeps a schedule per
      family since schema 45 (item 41); the requests still read the document, where a pending
      proposal lives.
    - **History is derived, never stored.** `RequestHistory` builds it from the records
      themselves — a decided or withdrawn change request, an answered swap, an accepted or declined
      event, a decided proposal — with who decided and when, and marks an answer this phone has not
      sent yet as queued. A stored history would be a second copy of those facts, free to drift.
    - **One flat list.** `InboxItems.of` is what the inbox draws *and* what a chat card's highlight
      and the `section` route argument scroll by (`InboxItems.arrival`); an index computed from
      anything else lands a card off, as the pending proposal once made it.
    - **Every request is withdrawn by the one who sent it, from its own card** (October 2026, owner
      request: "we can withdraw a split; let the rest be withdrawn too"). Under *Waiting for
      {co-parent}* each card carries **Withdraw request**, with no confirmation, as the split's does:
      a change request (`CANCELLED`, as before, spec §6.2), an expense split proposal (its card and
      the Expenses banner), a day swap (`DayOverrideStatus.CANCELLED`, item 44), a custody proposal
      (`CustodyModelRepository.withdrawProposal`) and an event waiting for an answer, which is
      deleted as the calendar deletes one. The co-parent learns it from a card in their own family's
      thread — `DAY_SWAP_WITHDRAWN`, `CUSTODY_WITHDRAWN`, `SPLIT_WITHDRAWN`, `EVENT_DELETED` — pushed
      like any message: a withdrawal has **no push type of its own** (item 15's four places), and
      none may be added for it without the four. A withdrawn swap is a History row ("withdrew it");
      a withdrawn custody or split proposal is not, because its document records no decision — its
      card is the record. A swap or proposal drawn for a family no longer on screen is refused
      (`stillShowsItsFamily`), as an answer is; an event is deleted from its own family.
    - **The expense split proposal is a request like the custody proposal** (October 2026, owner
      request: "I don't know whether she got it"). It is read from the family's own
      `family_settings/{familyId}` by id (`FamilySettingsRepository.observeSettingsOf`), waits in
      `Waiting.split`, counts on Home's Requests block, pops up once on the
      answering parent's Home (`HomeAsks`/`SplitAsk`, key `split_<proposedAtMillis>`), and is
      answered or withdrawn from its inbox card (`SplitProposalCard`). Its history row is the
      document's `lastDecision` — only the latest answer is stored, so older ones live in the chat.
      The proposal, each answer and a manual withdrawal post a chat card (`SPLIT_PROPOSED`,
      `SPLIT_ACCEPTED`, `SPLIT_DECLINED`, `SPLIT_WITHDRAWN`, entity `SPLIT_PROPOSAL`, every one
      opening the inbox); the proposal's base-English text names the proposer's own share, which is
      what an older build and the export print. The Expenses banners stay as they were.
    - **The creator's words reach the answering parent.** The card of an event that waits shows
      its description beside the creator's initial, its time on the reader's clock and a
      `MiniMonth`; the event form says so while the event would wait (`descriptionReachesCoParent`,
      which states `EventAcceptanceTransition.required`'s rule).

    - **Three agreements wait beside the requests, and a fourth since December 2026** (board SW-7,
      28 October 2026; the fourth, the co-parent's request to see this parent's calendar, is
      `Waiting.calendarShare`, item 53; spec
      `docs/superpowers/specs/2026-10-28-day-swap-ux-and-requests-design.md`, PR 2): the co-parent's
      child support proposal, a professional's access waiting for this parent's consent, and the
      parenting plan questions the co-parent answered that this parent has neither answered nor
      ticked as they read now, or whose tick names an older wording
      (`ParentingPlanComparison.questionsAwaitingYou`). `FamilyAgreementsSource` reads the three for
      the family on screen alone, each starting empty and turning empty when its listener fails, so
      they never hold the inbox back; `RequestInbox.withAgreements` places them in `Waiting.support`,
      `professionals` and `planQuestions`. They count on Home's Requests block (the plan as one row
      however many questions; the calendar's banner, while it existed, never counted them); they
      raise no pop-up, write no history and send
      no push. Each is a compact row (`AgreementRows.kt`) that opens its own screen — Child support,
      Professionals, the plan — where it is answered. The sender's own support proposal and a
      professional they consented to sit under *Waiting for {co-parent}* with **Withdraw request**
      (`AgreementWithdrawals`: the support store's `clearProposal`, the grant's `revoke`). Each acts
      on the family its row was drawn for and is refused after a switch; a professional's Withdraw
      asks first (it deletes the grant) and runs only while the grant still waits on the co-parent
      alone, never on one that became active. It posts no chat card, as ending a grant on the
      Professionals screen posts none; the co-parent sees the row go.
41. **The phone keeps a custody schedule per family** (October 2026, schema 45). Each
    `custody_models` row names its family in `familyId`, which is the id of the family's
    `custody_models` document. `CustodyModelRepository` answers every question from Room for the
    family on screen, through `ActiveCustodyRow.pick`. `SignedInFamilies` supplies the family on
    screen (`partnerId`) and the set of co-parents (`partnerIds`).
    The phone used to keep **one** active row for every family. A parent in two families then had
    the first family's pattern, seasonal layers and children's overrides written into the second
    family's document, by three writers:
    - the mirror's republish, when the other family's row was newer;
    - every sync's `publishLocalIfMissing`, while the second family had no document;
    - the pattern editor's `withActiveLayers`.

    Five things not to undo.
    - **A row is stamped once and never re-derived.** `saveAndActivate` stamps the family on
      screen. The mirror stamps the family whose document arrived, not the family on screen, which
      a switch may already have changed. `saveReslotted` and `archiveRejected` keep the row's own
      family. Null is a row saved while unpaired, or written before schema 45.
    - **A row naming no family belongs to the family only while the parent has exactly one
      co-parent**, the same rule as a child's record (item 38). With two co-parents it answers for
      neither, and nothing stamps it by guess: the migration leaves every existing row null. A
      one-family phone converges by itself, because the next echo of the family's document stamps
      the row.
    - **A row reaches only its own family's document** (`SignedInFamilies.pairFor`): a stamped row
      while that family is still live, an unstamped one only while there is one family. A
      republish goes to the row's own family even when the switcher has moved on. A save reads the
      family once, at its start, and `submit` carries that answer through the read, the proposal
      and the activation, so a switch mid-save cannot land one family's pattern in the other's
      document.
    - **An ended family's schedule never moves into another household** (item 18). Its row answers
      for no live family, on either side of a pairing. The sync publishes only the family's own
      row or an unstamped one. The accepter's reconciliation reads only a schedule that names no
      family (`getUnsharedModelSync`), so its outcome does not depend on whether the pairing
      reached Room first. While unpaired, the calendar still shows the ended family's schedule
      when no row names no family, so a parent carrying on alone keeps it. Re-pairing with the
      same co-parent makes it that family's again. After an unpair, Room keeps the old family on
      screen until the next sync (item 39); a schedule saved in that window is stamped with the
      family that just ended, and stays out of the next family too.
    - **A family's write takes only that family's rows and the unstamped ones out of force**
      (`CustodyModelDao.deactivateFamily`). Another family's schedule stays active. Two families'
      documents may carry one model id, because the old republish copied it with the pattern. The
      mirror therefore borrows nothing from a row of another family under the same id. A REPLACE
      may swap the two rows back and forth on each switch. Each family's mirror restores its own
      row from the family's document, so what the document holds comes back. What only the row
      held does not: contact windows, seasonal layers or children's overrides that an older build
      left out of the document (items 24, 30 and 33), and the date of an undated document. Such a
      family sets those again, as it sets an overwritten schedule again.

    Unpaired, the calendar reads a row saved without a family, else the newest row it had. That is
    what unpairing always left on screen. `MultiFamilyCustodyTest` (e2e), `CustodyModelDaoTest` and
    the unit tests hold all of this.
    A document the old build already overwrote cannot be repaired automatically, since nothing says
    which pattern was which family's. Such a family sets its schedule again.

42. **A request's deadline is a clock beside the request, and only its end is stored** (October
    2026, tester feedback phase 3a; spec
    `docs/superpowers/specs/2026-10-15-zuzana-feedback-phase-3a-requests-never-hang-design.md`;
    the deadline notice and the end on the server since MON-25, November 2026, spec
    `docs/superpowers/specs/2026-11-17-iphone-phase-4b-server-clocks-design.md`; the reminders on the
    server since iPhone phase 4 part C, spec
    `docs/superpowers/specs/2026-11-17-iphone-phase-4c-pushes-design.md`).
    A change request, a day swap, an event awaiting an answer, a custody proposal and an expense
    split proposal (`RequestKind.SPLIT`, October 2026) may carry a deadline the proposer picks (`AnswerByField`, `domain/changerequests/AnswerBy`, capped by
    `RequestCap`). It lives in **one document per request**, `request_deadlines/{id}`
    (`RequestDeadlineDocument` is the wire form, `data/requests/` the phone's steps,
    `functions/request-clocks.js` and `request-clock-steps.js` the server's), never in the record:
    a change request's update admits three keys, the custody writes are `hasOnly` lists, and an older
    build rewrites a whole change request when it answers. Nothing is added to `change_requests`,
    `custody_models` or `events` (a one-day swap only fills its existing `DayOverride.groupId`), and
    no Room table holds a clock. Ten things not to undo.
    - **States are derived, the end alone is stored.** Open, no answer with a last chance possible,
      last chance, no answer and answered come from `RequestClock` over the clock, the record and the
      phone's time, the one decision the inbox, Home, the banner, the switcher's dot (design item
      13) and the server read (`functions/request-clocks.js` ports it; the fixture
      `functions/test/fixtures/request-clock-cases.json` is read by both suites, so change the
      arithmetic in both). The server writes `outcome: "no_answer"` once (an older build's phone
      may still write it first); an orphaned clock without one (its request withdrawn or replaced)
      shows nothing. Each phone field has one writer and is written once (`firestore.rules`' five
      update shapes): delivery with the reminder plan, the first opening, each reminder shown (an
      older build's `remindersShown`; this one writes none), the last chance, and the closure an
      older build writes. The server stamps `createdAt`,
      `lastChanceAt` and `closedAt` (read with `ESTIMATE`); a phone's own times get five minutes of
      skew both ways, and the client clamps delivered and seen to `createdAt` so "opened" never
      precedes "sent".
    - **The deadline notice and the end run on the server, for both platforms** (MON-25, owner
      decision of 27 October 2026: an iPhone cannot run work at a set time). `sweepRequestClocks`
      runs every five minutes (UTC) and steps every clock whose `serverNextStepAt` is due, oldest
      first, within a four-minute budget; `onRequestClockWritten` keeps that field from the clock
      after every phone write (`nextStepAt`: the deadline, then the end once the deadline was told, a
      last chance's end, or a phone-closed proposal's `closedAt` to check its withdrawal);
      `backfillRequestClockSchedule` (operator-only) fills it for the clocks open at deploy. **Seven
      fields are the server's alone** — `serverNextStepAt`, `serverToldDeadlineAt`,
      `serverToldNoAnswerAt`, `serverSettledAt`, and since part C the reminders'
      `serverReminderTimesMillis`, `serverRemindersSent` and `serverLastReminderAt` — written as
      admin; no client write may carry one,
      which the rules get from each shape's `hasOnly` without naming them. **One step is one
      transaction** (`stepClock`): it re-reads the clock, acts only while it is still due, reads the
      record, and commits the closure, the `REQUEST_UNANSWERED` card (`srv_unanswered_<clockId>`),
      the push (`srv_<type>_<clockId>`) and a proposal's withdrawal together, so two sweeps cannot
      both act and a last-minute answer is never closed over. The trigger ignores a write of only
      those fields, so it never re-arms what a step settled. A phone schedules no job for a clock at
      all: one an older build left queued (reminder, deadline or end) finishes without acting
      (`RequestClockWorker.finishesWithoutActing`). `RequestClockScheduler` survives with `cancelAll`
      alone, so sign-out, an account switch and deletion still clear an older build's queued jobs.
    - **The proposer is told by a push, at any hour** (`request_deadline_passed` while a last
      chance can still be given, `request_no_answer` at the end; item 15). Server-only types, each
      carrying `familyId` and the answering parent's first name (`previewFirstName`), opening the
      Requests inbox on the schedule channel. A proposer who switched pushes off gets neither and
      reads the state in the inbox and the card in the thread; there is no local fallback. An
      iPhone receives them since part C registers its push token.
    - **The proposer's uid is in the id** (`RequestDeadlineId`: `swap_`, `change_` or
      `event_<uid>_<ref>`, `proposal_<uid>_<familyId>_<proposedAt>`,
      `split_<uid>_<familyId>_<proposedAtMillis>`), the create rule rebuilds it
      from the caller, and a phone ignores a clock whose id does not spell its own fields — otherwise the other parent
      could create the clock first and strip the deadline, or have this phone deliver and remind a
      clock of their own making.
    - **The read is keyed on `participants` alone, on purpose**: a clock outlives an unpair, as
      `event_versions` and the chat do. Creating one needs a live family; account deletion removes
      every clock naming the departing uid, for both parents (`deleteAccountDataImpl`).
    - **Every step acts in the clock's `familyId`, never the family on screen** — the phone's
      last chance (`RequestRecords`) and the server's reminder, deadline push, end card and
      withdrawal, which
      read the family as live only while the clock's id names the two parents and the proposer's
      profile still names the responder. Nothing here may go through `currentPair()`.
    - **What cannot be taken back is decided on the server's own copy of the record**: the server
      reads it inside the step's transaction, and a record it cannot read leaves the clock due for
      the next run, never "No answer"; a reminder is decided the same way, so none is sent about a
      request already answered, withdrawn or past its last chance. A last chance reads the server (`ReadSource.SERVER`), and a refused one is reported
      to the proposer, never retried.
    - **The answering parent's reminders are the server's, for both platforms** (iPhone phase 4
      part C, owner decision of 17 November 2026: the server reads the request when it sends, so no
      reminder is ever about a request that no longer waits). `RequestClockKeeper.sweep`, run on
      every full sync, only delivers the clocks this parent must answer, and the delivery write still
      carries the phone's plan (`ReminderPlan`, up to three times, in the phone's zone). The sweep
      sends a `request_reminder` push (item 15: server-only, to the answering parent alone, with
      `familyId`, the proposer's first name as `actorName`, `requestKind` and `answerBy`, opening the
      Requests inbox on the schedule channel; `notification_queue/srv_request_reminder_<clockId>_<time>`)
      at each planned time. **Which plan**: the phone's once it delivered (`deliveredAtMillis`),
      else the server's own, which it writes once into `serverReminderTimesMillis` with
      `functions/reminder-plan.js`, a port of `ReminderPlan` held to it by the shared fixture
      `functions/test/fixtures/reminder-plan-cases.json` (`ReminderPlanFixtureTest` reads it too;
      change both), in the answering parent's **`users/{uid}.timeZone`** — an IANA name of at most 64
      characters, written by the owner's app with the profile (`UserRepository.recordTimeZone`, once
      per account per process) — and with no zone stored it plans nothing and waits for the phone.
      **Never twice**: `serverLastReminderAt` is the latest planned time acted on, and only later
      times are sent, whichever plan named them — a phone's plan names only times after its
      delivery, which follows every server send; reminders that fell due together go as one push.
      **Never at night**: a reminder due in 21:00–08:00 of the stored zone moves to the next 08:00,
      or is dropped when that is past the deadline. With no zone stored the quiet hours cannot be
      checked, so a reminder from an older build's plan may go a few minutes into 21:00 when the
      sweep runs late — accepted, commented in `remindOrPlan`. None during a last chance — the
      last-chance push is the reminder. **A reminder counts when sent**, not shown, which a push
      cannot report: `serverRemindersSent`. **A reminder to a parent with no push token is neither
      sent nor counted** (`noToken`: pushes off, an iPhone without permission, a signed-out phone):
      `sendNotification` would skip it, so nothing is queued and only `serverLastReminderAt` moves,
      and the proposer's "reminded N of M" never counts one that never left the server. The screens read `RequestDeadline.plannedReminders` and
      `remindersSent` (`CardClock`, `RequestClockText`): sent is the larger of the server's count and
      an older build's `remindersShown`, and planned is the phone's count, else the server plan's
      size, **clamped to at least sent**, so the card never says "3 of 2". While an older Android
      build is still in use it reminds from its own plan too, so a parent may be reminded twice
      (accepted for the transition, as in part B).
    - **An older build's late answer counts.** No rule refuses an answer because a clock says "No
      answer" — that would put a read into three hot rules for an edge only an older build reaches
      — and History shows the answer it is. Only a custody or an expense split proposal is
      withdrawn at the end (`withdrawnAtEnd`), by an `update()` that deletes only the proposal (and
      a custody proposal's plan citation), and only while the stored proposal is still the clock's
      `proposedAt`: a change request is never set `CANCELLED`
      (`updateStatus`'s `set()` from Room would overwrite a last-minute answer). A withdrawal the
      server could not make stays due and is retried, and a proposal an older phone closed is
      checked once for its withdrawal. Past a proposal's (custody or
      split) deadline, before any last chance, the answering parent's card keeps **Decline** and never
      Accept (`CardClock.declineOnly`), because the waiting proposal refuses their every schedule
      change until the server withdraws it; swaps, change requests and events show no
      answer then (`hidesAnswers`).
    - **The two chat cards push nobody.** `REQUEST_LAST_CHANCE` and `REQUEST_UNANSWERED` are in
      `functions/index.js`' `SILENT_CARD_KINDS` (with the cards item 15 lists, whose news has a push
      type of its own), which `notifyOfChatMessage` skips: the last chance has its own push
      (`request_last_chance`) and the end its own (`request_no_answer`). Opening a request pushes
      nobody either; DPIA R22. An older build beside the server may post a second "No answer" card
      on a slow network, and its proposer may be told twice until they update (spec §5.5, accepted
      for the transition).

43. **A family's records are read for the family on screen** (October 2026, tester report: the
    family with Carol showed the family with Igor's expenses). `data/family/FamilyView.kt`'s
    `inFamilyOnScreen` filters what `EventRepositoryImpl`, `ExpenseRepositoryImpl`,
    `ChildInfoRepositoryImpl.getAllChildInfo` and `PetRepositoryImpl.getAllPets` emit, following
    the signed-in Room row, so a switch re-filters without a reload. It hides **only the records of
    the parent's other live families and, while the parent is in a live family, of an ended one**
    (owner decision, 25 October 2026: "full isolation" — after unpairing from Zuzana and linking
    with Lana, Zuzana's expenses still showed). A record naming no family stays visible (the "mine
    alone" of item 18), and with one family nothing else is hidden; a parent in no live family still
    sees an ended family's records, marked, so an unpair never empties the app. An ended family's
    records are read under **Family → Earlier families** (`EarlierFamiliesScreen`,
    `EarlierFamilies.of`), read-only: its events, expenses with their totals, children, pets,
    journal notes, its documents (item 31) and its export (`Screen.Export.forEarlierFamily`, named
    from `known_families`). The archive and the export read `…InEveryFamily()`, never the filtered
    lists. Visible is not the same
    as counted: `FamilyView.placeOf` says where a shown record belongs, and item 46 says what each
    place means for totals, colours and marks. A co-parent's record that names no family belongs
    to the family with its author (`creatorOf`). A background job that
    must see every family — health-consent withdrawal, the school import's child picker — reads
    `getAllChildInfoInEveryFamily()`. Room still holds every family; this is a read filter, not
    a second store.

44. **An agreed day swap stands until another agreement replaces it** (October 2026, tester
    feedback: "I agreed the day would be with him, then I fell ill — let me propose a change and
    keep the agreement documented"). A new offer of a day carries the answer it replaces in
    `DayOverride.earlier` (`DayOverrideDecisionCodec`, `d1|toParent|requestedBy|requestedAt|status|
    decidedBy|decidedAt|groupId`), and `DayOverride.agreedToParent` — the entry's own slot once
    accepted, else the latest accepted earlier answer — is what `CustodyResolver`, the grid's swap
    fill, the month review and the calendar feed (`agreedToParent` in `calendar-feed.js`) read. So
    while the change waits, or after it is declined, the day stays where it was agreed; History
    keeps the earlier answer as its own row (`RequestHistory.earlierSwapAnswers`) and its accepted
    live rows with a day ahead carry **Propose a change** (the calendar's `DaySwapSheet`, each day
    offered back). Three things not to undo. **`firestore.rules` writes `earlier` only as the app
    does** (`earlierWrittenAsTheAppDoes`, `dayOverrideAnswer`): an offer carries exactly the replaced
    entry's list plus its answer, or no list; an answer keeps it — the list moves a day, so a forged
    acceptance in it is an agreement nobody gave. **The string order is a contract with the rule**;
    change both. And **an older build cannot carry the key**: its whole-document writes are refused
    while any day holds one, until it is updated.
    **An offer can be withdrawn by its author while it waits** (October 2026, item 40): the entry
    becomes `CANCELLED` (`DayOverrideTransition.withdraw`), credited to the author in `decidedBy`,
    with its slot, group and `earlier` list as they were, so a withdrawn change leaves the day where it
    was agreed, and a later offer of the day carries the withdrawal in `earlier` like any answer. The
    rule's fourth shape (`validDayOverrideAt`) admits exactly that write and only from the author:
    the co-parent's no is a decline. A withdrawal starts no clock, posts `DAY_SWAP_WITHDRAWN` and no
    push. **An older build drops an entry in a state it cannot name**, as it drops any unknown status,
    and then cannot write a swap while the document holds one — the same cost as `earlier`, accepted
    for the same reason.
    **Any days, answered day by day** (21 October 2026, tester feedback). The month grid's
    selection is any days, not a run (`SwapSelection`): a tap on a picked day unpicks it alone, and
    one offer can give this parent's days and take the co-parent's, each day going to whoever does
    not have it. The answering parent may answer each day (`SwapDayAnswers` →
    `ChangeRequestViewModel.decideSwapDays`, one run per answer, so one card per answer); a
    part-answered offer still waits, and History keeps one row per answer
    (`RequestHistory.fromSwap`). The inbox card and Home's pop-up draw the months the days fall in
    (`swapMiniMonths`, `MiniMonthMark.SWAP_DAY`, each day in the wash of whom it would go to), and
    Day view says where the day's swap stands and acts on it (`DaySwapStrip`). Nothing in the
    stored form changed: a group was always written one date at a time.

45. **Settle up is a card in the record, and the payer's phone draws the payment code on Home and
    Expenses** (October 2026, tester reports: the settle-up draft could be edited before it was
    sent; "a QR code for the amount"; moved out of the chat in November 2026, owner decision).
    `SettleUpDialog` asks first and `SettleUpMessages` posts `SETTLE_UP_OWED`/`SETTLE_UP_OWING`
    (amount as a plain two-decimal string, currency, month); the reader words it by who reads it
    (`ActivityKind.readerPays`, `ActivityCardText.settleUpResource`), and a message cannot be
    edited. **The card is written for the record and no longer drawn in the thread** (design item
    8); the dialog tells the asker that the co-parent sees it on Home under Money. **What a parent
    does about the month is `SettleUpPanel`** (`presentation/payments/`, design item 1), under the
    balance on Home's Money card and in the Expenses summary header, both through
    `rememberSettleUpSource` so the two never disagree: ask to settle (the payee, owed money), pay
    (the payer), waiting for the co-parent, confirm "Money arrived" (the payee, once the payer said
    paid) and settled — `settleUpPanelState` decides from the month's balance and its recorded
    payment (item 48), the payment first. Each parent may add the IBAN they are paid on,
    `users/{uid}.paymentIban` (`PaymentAccounts`, Firestore only, mod-97 checked; the rules bound
    its shape), and the payer's panel (the matrix and the shared PNG from the platform's `QrCodes`,
    ZXing in the app's `AndroidQrCodes`) draws `PaymentQr`: Czech QR Platba for a CZ account, Slovak PAY
    by square (raw LZMA1 through `org.tukaani:xz` on Android and the common `Lzma1Encoder` port on
    the iPhone, which part E1 holds byte for byte to xz-java) for an SK one, the EPC code for another euro
    account, and nothing for another currency — the IBAN to copy and **Share QR code** either way,
    because a bank's app cannot scan the screen it runs on, and "I paid" (also without an account:
    a parent may pay by other means). Four things not to undo. **The code and the two buttons live
    in the panel and nowhere else** — `SettleUpPayment.kt`, which drew them under the chat card, is
    gone; don't bring them back to the thread. **The codes
    are made on the phone and nothing goes to a bank**; the privacy policy says so. **PAY by square
    is pinned byte for byte to liblzma's encoder** (`PaymentQrTest`); change the document and the
    expected text together, from a reference encoder, never by editing both to agree. And **a real
    bank's app reading the code is device check §3.25**, not something CI proves.

46. **A record belongs to its own family, and to no family by guess** (isolation audit, October
    2026; owner request: "the families must be isolated one hundred per cent"). Every writer of an
    audience, a chat card or a push names the other parent of the record's own family, through
    `FamilyAudience.partnerFor`/`recordPartnerFor`, never the family on screen. The rule has four
    cases:
    - **A stamped record of a live family** goes to that family's other parent.
    - **A stamped record of an ended family** is history. It goes to nobody, not even after an
      edit, and never moves into the next family (owner decision).
    - **A co-parent's record with no family** belongs to the family with its author.
    - **This parent's own record with no family** goes to nobody (`RecordPlace.ONLY_ME`). It
      stays that way until `FamilyIdBackfill` can stamp it (item 18) or the parent assigns it.

    `FamilyView.placeOf` answers the same question for the screens, as a `RecordPlace`:
    - `ON_SCREEN` is drawn and counted as usual.
    - `ONLY_ME` is drawn with `RecordPlaceMark` ("Only me"). `EARLIER_FAMILY` is not drawn while the
      parent is in a live family (item 43); with none, it is drawn marked "From an earlier family",
      in a neutral colour, without a person row. Neither is counted in a live family's totals or
      balance (`FamilyView.counts`).
    - `OTHER_FAMILY` is never drawn.

    **A private event is placed by no family** (`Event.placementFamilyId`; tester report, 25
    October 2026). It belongs to nobody but its author, and every Google Calendar import is one, so
    its stamp says only which family was on screen when it was written. Placed by that stamp, a
    parent's whole imported calendar vanished the day that family ended. It is "only mine" and
    shown in every family; the stamp itself stays as it was.

    `MainActivity` provides `LocalFamilyView` from `FamilyViewViewModel`.

    **This parent is asked once where their records of no family belong** (owner decision).
    `data/family/UnassignedRecords` lists their own events (not private), expenses, children, pets
    and, from two families, a custody schedule of no family. The Family tab shows a row while
    any wait (`UnassignedRecordsRow`). Home asks once per set of co-parents, from two families
    (`UnassignedRecordsPrompt`). The screen (`presentation/family/UnassignedRecordsScreen`) gives
    each record one of the parent's live families or "Keep it only mine", which is remembered per
    account and stops the question. Four things about it:
    - **An ended family is offered only to put an event, a child or a pet away** (tester report,
      25 October 2026: children of an ended family stayed in the new family's filter strip). Such a
      record is stamped with the ended family and goes to nobody, so it leaves every live family
      for Family → Earlier families. Only a family this phone has evidence of is offered: one a
      record or a `known_families` row names. An expense or a schedule never goes to one.
    - **An event, a child or a pet is stamped and queued**, and the sync uploads it with that
      family's audience.
    - **An expense is added again** through `ExpenseRepository.addExpense`. The co-parent is told
      of a new expense, and it divides between the family's two parents at its recorded share.
    - **A schedule goes only to the family on screen**, through `submitPattern`, so a family that
      has one gets a proposal.

    **Everything else a screen reads or writes follows the family on screen, and a write keeps
    the family it started in.**
    - **Money.** `ExpenseViewModel` restarts the remote expense listener on every switch: it
      `collectLatest`s `FamilyViewSource`'s family on screen. The tab's ViewModel outlives a switch,
      so before this it went on listening to the first family. `FamilySettingsRepository.
      observeSplit()` gives the split of the family on screen, cached per family. Propose, accept,
      decline and withdraw take the family the screen showed. `addExpense` reads the family and
      the co-parent once for the whole save. Totals, balances, Home's Money card and the month
      review count only `FamilyView.counts`. A settle-up card goes to the family whose balance was
      tapped.
    - **Screens.** `CustodyModelRepository.observeShared()` answers only for the family on screen.
      The profile and pairing screens name that family's co-parent, and unpair sends their uid.
      The following are kept to the family on screen:
      - professionals' grants;
      - school connections, plus those of no family;
      - the journal, plus notes of no family or of an ended family.
      The event draft, Home's "Later" and the calendar's dismissed custody change are stored per
      family. The vault, the calendar feed and the custody form follow a switch.
    - **Writes that cannot follow.** The Requests inbox refuses a decision after a switch
      (`ChangeRequestViewModel`): the decision would be written into the other family.
    - **School imports.** A school connection of no family takes the child's own family, or the
      only family. With two families and no hint it imports nothing (`SchoolSyncResult.
      NeedsFamily`) and says so.
    - **Google Calendar.** A re-import updates only Google's fields and keeps the row's family. A
      new import gets a family only while there is exactly one co-parent.
    - **Photos.** A stored record of no family files its photo under `solo_{uid}` while there are
      two co-parents (`StoredRecordFamilies`).
    - **Export.** It leaves out a record of no family that another family's co-parent wrote.

    Five things not to undo.
    - **No fallback to the family on screen** in `partnerFor`, for any record. A guess there is a
      disclosure, and it is what sent an ended family's events to the new co-parent on every
      re-upload.
    - **A change request is addressed to the event's own family's co-parent**
      (`RequestChangeViewModel.recipientOf`), and refused with `change_request_error_not_in_family`
      when there is none. The chat's event picker offers events of every family.
    - **A stamp is never changed once written.** The rules refuse it (`firestore.rules`), so
      a conflict won locally writes back the server's stamp when this phone still holds the record
      unstamped, and adopts it (`data/sync/StampedFamily`, used by `SyncService` and
      `PetRepositoryImpl.adoptServerStamp`). Without that, a phone that missed its backfill would
      send `""` over the stamp for ever.
    - **The server holds the same lines**, so an older build that still leaks is refused once the
      rules are deployed:
      - an outsider of one family (a co-parent, a friend, a professional, a guest) is refused
        every record of the other, pinned by `firestore-tests/rules/cross-family-outsiders.test.js`;
      - unpair narrows only the ended family's records;
      - a guest or friend grant is honoured only for its own family.
    - **Two tests sweep for leaks without knowing where one would land.** `FamilyIsolationTest`
      (e2e) uses three parents: Alice in two families, and the second family with a friend, a
      professional and a child's guest. It fills each family with a canary word. Then it checks
      that every document in the emulator carrying a family's canary names only that family, that
      no table on the other side's phones holds it, that no reader is pushed it, and that each
      reader of the second family is refused each record of the first.
      `OnScreenIsolationTest` walks Alice's screens with the second family on screen: each one
      first draws that family's marker, and none shows the first family's canary.

47. **Stickers are between the receiver and the sender, and only a sticker's sentence says "dad"
    or "mom"** (October 2026, Zuzana's notes 6 and 8, owner answers of 23 October;
    `docs/DESIGN-stickers-and-subscription.md` §1). `stickers/{id}` is read by `to` and `from`
    alone, never by a guest, a friend or a professional. **A sent sticker is also a card in the
    pair's thread** (owner decision, 25 October 2026: `STICKER_SENT`, worded by the sender's neutral
    phrase on both phones), which pushes nobody (`SILENT_CARD_KINDS`) and which the export leaves out
    of its messages (a reply to one still prints "a sticker" as what it answers, item 26).
    **It stays drawn in the thread** (owner decision, November 2026): `isShownInThread` keeps
    `STICKER_SENT` while it hides every other card (design item 8), and it counts as unread like a
    message.
    A parent sends one of seven fixed kinds (`StickerKind`, no free text) with a `sticker_received`
    push. **The app gives none of its own** (second audit, 24 October 2026, owner decision): it gave
    `on_time` and `regular` for answering before a request's deadline, and answer times read as a
    score between two parents in conflict. `StickerKind` keeps both, so the ones already given are
    still worded and shown; don't bring an award back, and never tie one to a deadline. Five things
    not to undo.
    - **The role is asked, never guessed.** `users/{uid}.parentRole` (`ParentRoles`, Firestore
      only), with a neutral answer. Home asks while the server says it is missing
      (`ParentRoleAnswer.Unanswered`), with no "Later"; a cached or failed read is `Loading` and
      asks nothing. The on-screen e2e tests answer it in `AliceOnScreenTest`'s setup — a new
      screen test that starts `MainActivity` on the emulators gets that for free; one that does
      not extend it must answer it too, or the dialog stands over every screen.
    - **The rules keep the app's id shape** (receiver, kind, ISO week), for what an older build
      may still write; this build writes no app sticker.
    - **Stickers are counted against nobody.** Only a parent's sticker pushes, and nothing about
      stickers reaches the other parent beyond "delivered" or "seen" on the ones they sent.
    - **The receiving phone words the sticker** (`StickerText`) from its own role; the sender sees
      the neutral phrase. Don't send the sentence, and don't read the co-parent's role.
    - **They live on the Family tab, not Home** (new-user review, October 2026): `HomeStickers` is
      drawn at the bottom of `FamilyScreen`; Home keeps only the role question.
    - **They end with the family.** `unpairCoParent` deletes the ended family's stickers and
      account deletion every one naming the parent; a phone shows the family on screen's (item 46).

48. **A payment between the parents is said by the payer and confirmed by the payee, each once**
    (owner decision, 25 October 2026: "when I settle up and send the money, it should say it is
    settled"). `payments/{familyId}__{kind}__{yyyy-MM}__{currency}` (`PaymentId`, `PaymentDocument`,
    `PaymentStore`): `kind` is `expenses` (a settle-up) or `support` (child support, item 49). Four
    things not to undo. **Each step is written by the parent it is about, with the server's clock**:
    the rule requires `payerUid == paidBy == request.auth.uid` and `paidAt == request.time` on create,
    and the payee's one update writes only `confirmedAt` and `confirmedBy`; nobody says the other
    paid or received. **The id spells the document's own fields** and the rule rebuilds it, so a
    payment cannot be filed under another family or month, and there is one per month and currency.
    **No Room table** — the state is the server's, as for the requests' clocks. **A recorded
    payment changes no expense and no balance figure**: "I paid" and "Money arrived" are
    `SettleUpPanel`'s, on Home's Money card and in the Expenses header (item 45), which then say who waits on whom
    ("Waiting for Bob", "Waiting for you") or "Settled", and the chat cards (`SETTLE_UP_PAID`,
    `SETTLE_UP_CONFIRMED`) are posted for the record, not drawn in the thread. Kept after an
    unpair as the family's history; deleted with either account.
49. **Child support is agreed like the expense split: a proposal the other parent accepts as it
    stands** (owner decisions, 25 October 2026). `support_agreements/{familyId}`
    (`SupportAgreementStore`, `SupportAgreementDocument`): `agreement` `{amount, currency,
    dayOfMonth 1–28, payerUid, fromMonth}` and at most one `proposal` with `proposedBy` and
    `proposedAtMillis`. The rules let a parent write only their own proposal, never over the
    co-parent's waiting one; the other parent accepts by copying it into `agreement` field for
    field, and either parent clears it (a decline or a withdrawal). Even the first agreement is a
    proposal: money is never set for somebody else. **Separate from expenses, never in their
    balance.** Each month is a `payments` document of kind `support`, paid and confirmed as in item
    48. The cards (`SUPPORT_*`) push as chat messages; since November 2026 the thread does not draw
    them and their push opens Home (design item 8), where a waiting proposal is a row of the
    Requests block that opens Family → Money → Child support (`SupportScreen`). **The reminder is on the payer's phone only**
    (`SupportReminders` in `EncryptedPreferences`, `SupportReminderWorker` every six hours,
    `SupportReminderRule`): from 0, 1, 3 or 7 days before the due day, once a month, never once
    paid, never in the quiet hours, and silent when the server cannot be read. Unpair and account
    deletion delete the agreement.
50. **`known_families` remembers each family while it is live** (schema 46): the co-parent's name
    and the two slots, written by `KnownFamilies` on every sync from the co-parent's profile and
    `families/{id}.slots`. It is what names an ended family once its co-parent's profile is
    unreadable, and what answers a family's slots offline (item 19). A cache of server answers,
    never uploaded; a failed read never blanks what was known; `clearAllTables` wipes it.
51. **An account keeps a way in, names no other account, and Apple's tokens stay on the server**
    (MON-24 phase 4, part A, November 2026; spec
    `docs/superpowers/specs/2026-11-16-iphone-phase-4-design.md` §3). Sign in with Apple on both
    platforms (`IosCredentialSignIn` over `AppleSignInBridge.swift`; Firebase's web flow in
    `AndroidCredentialSignIn`), and Settings → Account → **Sign-in methods** (`SignInMethodsScreen`,
    `SignInMethodsViewModel`) adds or removes e-mail, Google and Apple through the `AccountLinking`
    seam (`FirebaseAccountLinking`, `IosAccountLinking`), not `AccountSignIn`. Six things not to undo.
    - **The last method is never removable** (`unlinkRefusal`, `SignInMethods.kt`; `unlinkApple`
      refuses `last-method` too). Only e-mail, Google and Apple count: a phone or other provider is
      ignored, since the app offers none.
    - **No lookup, ever.** A method another account holds links nothing, signs nobody out and names
      nothing (`LinkFailure.InUseByAnotherAccount`); `account-exists-with-different-credential` gets
      one generic sentence (`AuthError.ExistsWithDifferentMethod`). No `fetchSignInMethodsForEmail`,
      and no merge on the server. The net is **"Already use CoPlanly?"** (`NewAccountQuestion`,
      `NewAccountAsk`, key `new_account_ask_<uid>`), asked once per uid after an Apple or Google
      sign-in Firebase reports as new; its "Sign out and try again" deletes the empty account first.
    - **Apple's key and refresh tokens live on the server alone.** The five `APPLE_*` values are in
      `functions/.env`; `exchangeAppleAuthCode` keeps the token in `apple_tokens/{uid}` (closed to
      every client) only once the caller's linked Apple ID is the token's own, and `unlinkApple` and
      `deleteAccount` revoke it. Apple's `invalid_grant` counts as already revoked, and **deletion
      deletes the document even when the revoke fails** (least retention). The exchange sends no
      `redirect_uri` (the iPhone sheet's code has none). An Apple method added on Android stores
      nothing: Firebase's web flow hands over no code.
    - **The nonce is made in Kotlin** (`AppleNonce`); Swift gets only its SHA-256, Firebase the raw.
      Apple's name, given only at the first sign-in, seeds a **blank** profile name, never over one;
      a relay address is never a name (`ProfileIdentity`).
    - **The flag gates adding Apple, nothing else**: `BuildConfig.APPLE_SIGN_IN`
      (`-PCOPLANLY_APPLE_SIGN_IN`, on in debug) and the iPhone's `CoplanlyAppleSignIn` (YES in Debug,
      NO in Release), read as `AppBuildValues.appleSignIn`. An Apple already linked stays listed and
      removable with it off. Turning it on in release is its own pull request, after the console
      steps in `functions/README.md`.
    - **A failed pending link on Android restarts the sheet** (`isOwnAppleLink`), and a link
      re-reads the methods (`AccountLinking.refresh`).

52. **A family is paid for once, by its server-written document, and reading stays free** (MON-11,
    December 2026; spec `docs/superpowers/specs/2026-12-03-family-subscription-design.md`, owner
    decisions of 3 December 2026). A linked family has 30 days free from the pairing (14 until 9 December 2026; a trial already started keeps its end), then needs a
    subscription to create or change (149 CZK a month, 1,490 CZK a year, on Google Play). Seven
    things not to undo.
    - **Three documents, all the server's.** `family_billing/{familyId}` (members, the trial, `comped`,
      the paying subscription, `otherActiveSubscriptions`) is readable by `get` to its members and
      written by Cloud Functions alone; `billing_purchases/{token hash}` and `billing_comps/{email}`
      are closed to every client (`firestore-tests/rules/family-billing.test.js`). Never let a client
      write a state, a date or `comped`.
    - **One rule, two languages, one fixture.** `functions/billing.js`' `evaluate` and
      `domain/billing/EntitlementRule` decide solo, unknown, comped, subscribed, trial and locked in
      that order, both held to `functions/test/fixtures/entitlement-cases.json`. Change the two and
      the fixture together. An unknown family (no document, a failed read) is **open**: a phone that
      cannot read the state never locks a parent out.
    - **The line is spec §5: reading, the chat and answering are free for ever**, and so are a solo
      parent, a child's card and the pets, an export of an ended family or a departed co-parent's
      thread, and deleting the account. A new create-or-change path is gated through
      `LocalPaidActionGate.guard(PaidFeature.…)` at its entry (`AppDestination`, the screen's button)
      and, where a callable does it, `assertFamilyEntitledImpl` on the server. A new answer path is
      never gated.
    - **No rule gates on billing.** `firestore.rules` does not read `family_billing`: a lapsed family
      must still answer, sync and delete, and an older build must keep working. The gate is the app's
      and the callables'; a determined client is not what it is for.
    - **One subscription per payer covers every family they are in**, found by the purchaser's uid
      (`billing_purchases.purchaserUid`, the obfuscated account id `sha256(uid)` on Play). When both
      parents pay, both are told (`otherActiveSubscriptions`), and neither is charged twice by us.
    - **The comp list never enters the repository**, which is public: testers' addresses live only
      in `billing_comps`, seeded by `tools/billing/seed-comps.js` from a file it refuses inside the
      working tree, and are matched only to an address the sign-in provider verified. Don't write a
      tester's address in a fixture, a doc, a test or a commit message.
    - **Off until release, in two switches.** The server's `BILLING_ENABLED` (on only in
      `functions/.env.demo-coplanly` for the emulators) and the app's `BuildConfig.BILLING`
      (`-PCOPLANLY_BILLING`, on in debug, off in release; on the iPhone `CoplanlyBilling`, absent so
      off, with `NoStoreBilling` until its purchases are built). With either off nothing is gated or
      sold. A purchase is verified on the server (`verifyPlaySubscription`, Play Developer API) and
      followed by RTDN (`onPlayBillingNotification`, topic `play-billing`) and the daily
      `sweepFamilyBilling`; the phone never decides a purchase is valid. Account deletion deletes the
      families' billing documents and the purchaser's purchase records, and does not cancel a Play
      subscription (the privacy policy says so).
    - **The end of the trial is pushed twice, by the server, and names nobody** (design
      `docs/superpowers/specs/2026-12-04-trial-ending-notifications-design.md`). `sweepTrialNotices`
      (`functions/trial-notices.js`, daily at 08:00 UTC, nothing while billing is off) queues
      `trial_ending_soon` when at most three days and more than one are left and `trial_ends_today`
      when at most a day is left, to each parent of a live family still in `trial` who has a push
      token; each stage once, recorded in `family_billing.trialNotices` (`{soon, today}`, epoch
      millis) inside the transaction that queues it; a family whose step fails is logged and the
      sweep goes on. Both types are server-only (item 15's four places), carry `endsAt` (epoch
      millis as text) which the phone says on its reader's clock as it says `answerBy`, ride the
      money channel and open `PushDestination.SUBSCRIPTION`. **Never word them as "in 3 days" or
      "today"**: a daily sweep sends with two to three days left, and the end of a night pairing
      falls on the next calendar day — the first version said both and was wrong by up to a day.
      Don't add a name (it would have to be declined in cs, ru and uk), a third reminder, or a push
      after the lock without an owner decision.

53. **A private event still never reaches `events`; a parent's busy time reaches the co-parent only
    as a layer of its own, by her consent** (December 2026, MON-26; design
    `docs/superpowers/specs/2026-12-04-coparent-calendar-sharing-design.md`). The viewer asks
    (`calendar_shares/{familyId}__{ownerUid}`, `CalendarShareStore`), the owner answers busy times,
    everything (titles) or no, and her phone publishes `availability/{familyId}__{ownerUid}`
    (`AvailabilityPublisher`, after every sync, a Google import and, debounced, a save): 60 days of
    intervals from `AvailabilitySources`, encoded by `AvailabilityCodec`, two flat fields the rules
    bound without a loop. **A layer claims only what it holds**: past the codec's cap (1,000
    intervals) its `windowTo` is the start of the first interval it dropped
    (`EncodedAvailability.coveredToMillis`), never the 60-day end, so the viewer reads "not shared
    after" rather than "free" there; the kept hash counts the cut. The viewer's phone reads it live (`AvailabilitySource`,
    `CoParentCalendarSource`) and draws it (design items 1 and 5, the event form's
    `CoParentConflict`). Eight things not to undo, the anti-goals of the design.
    - **Nothing of this writes `events`** (item 3): the export, the calendar feed, friends,
      professionals and revisions read `events`, so a private event must never be moved there to be
      shared — not even with a "viewable" mark (the design's rejected approach B).
    - **Busy-only is enforced, not hidden.** In busy mode the codec drops every title and merges
      intervals on the phone, and `availabilityShape` refuses a `busy` layer carrying `titles`. **The
      read follows the share**: a layer with titles is unreadable the moment the share says `busy`,
      before the owner's phone rewrites it, and `CalendarShareStore` deletes the layer in the
      narrowing's or closing's own transaction. A layer that cannot be read is `Unavailable`, never
      the last intervals read; the avatar stays while it is (access is still granted), and the
      calendar's line and the event form say the calendar cannot be loaded right now. **Its listener
      recovers by itself** (`AvailabilitySource`, the CQ-8 shape `ChatMirror` has): a bounded fast
      retry, then a fresh listener every `RESTART_DELAY_MILLIS` (five minutes) for as long as a
      screen collects it. Don't make the inner retry unbounded or shorten the restart.
    - **Another family's events are busy, never titled, in either mode**, live or ended, and count
      only when the owner created them or they are important (item 46); this family's shared events, school hours,
      waiting, declined and deleted events never count, and neither does a Google import marked
      free or declined, and no Google import on any path while `CALENDAR_SHARING_GOOGLE` is off
      (`isGoogleLeftOut`). **An import is known by its mark, never its event type**, which the parent
      may edit in the form: `events.availability` (schema 48, on the phone only, never uploaded) is
      `busy` or `free` on every Google import, written by the import and brought up to date by a
      re-import, and null on everything else (`AvailabilityCandidate.fromGoogle`; a row imported
      before the mark falls back to the type `google` until the next import marks it). Nothing but
      the import may write that column. A private event's title is shared in titles mode whatever
      family it was stamped with (`placementFamilyId`); **a private event with no creator stamp never
      counts** (`isOwnPrivate`), for item 16's reason: on a phone older than the account-switch
      guard such a row may be another account's, and counting it could publish another person's
      time. Only an old Android build wrote such rows; editing one keeps the null creator.
    - **Titles need a recorded consent** on the owner's profile, `users/{uid}.calendarTitlesConsent
      {version, grantedAt}` (`UserRepository.setCalendarTitlesConsent`, `calendarTitlesConsentShapeValid`),
      checked inside the grant's transaction against `CALENDAR_TITLES_CONSENT_VERSION`, and the grant
      carries `titlesConsentVersion`. **Before bumping that version**, make an existing titles grant
      fall back to busy times: today a new version only asks again before the next "Everything".
    - **No Room copy, ever**: the viewer reads a listener; nothing of the owner's survives the share,
      a sign-out or a family switch (`CoParentCalendarSource` answers None at once on a switch). **The viewer's phone forgets a closed share's layer** (M9): once a server read confirms `closed`, `AvailabilitySource.forgetClosedLayer` (which `CoParentCalendarSource` only launches) deletes the cached layer (`CalendarShareStore.purgeLayerCopy`), once per `decidedAt` (marker `availability_purged_<shareId>`); a stale cached `closed` never purges, a failure is logged and not retried, and there is no unpair hook (the listener sees that deletion). The
      owner's phone keeps only a hash of the last layer (`availability_hash_<shareId>`) and never
      reads her own layer, which the rules refuse her.
    - **No nagging and no score.** A "No" or a closing is a state that holds seven days, on the
      server's clock, before the viewer may ask again, and the viewer cannot delete a declined or
      closed share to skip it; a request is an agreement row on Home (`Waiting.calendarShare`, no
      pop-up, no chat card); no count or share of anybody's time is drawn.
    - **It ends with the family and the account**: `unpairCoParent` deletes the family's two shares and
      two layers by id inside its own transaction (`deleteCalendarSharing`, M8), so an unpair never
      leaves one behind, and `acceptPairingInvitation` deletes any leftover the same way when the pair
      re-forms; `deleteAccountDataImpl` deletes every document naming the uid in `familyParents`. The two
      pushes, `calendar_share_requested` and `calendar_share_answered` (with `shareMode`), are client
      types in item 15's four places; a narrowing or closing pushes nobody.
    - **Two flags, both off in release**: `BuildConfig.CALENDAR_SHARING` (`-PCOPLANLY_CALENDAR_SHARING`;
      the iPhone's `CoplanlyCalendarSharing`) turns the feature on; `CALENDAR_SHARING_GOOGLE`
      (`-PCOPLANLY_CALENDAR_SHARING_GOOGLE`; `CoplanlyCalendarSharingGoogle`) adds Google imports,
      off until the owner and counsel settle Google's Limited Use and the consent screen. With it
      off imports are left out entirely and the answer sheet does not mention Google. **Turning the
      Google flag on is its own pull request** that changes the policy's Google paragraph,
      `web/index.html` (Legal item 10) and the ROPA's P11 and P16 together. Device check §3.51.
      With the first flag off the two pushes are dropped on the phone, never by a server switch
      (`PushPayload.CALENDAR_SHARING_TYPES`): `PushNotifier` posts nothing (the sync still runs),
      the notification extension does not word them from its own `CoplanlyCalendarSharing` key
      (`wordPushFrom`, so iOS shows the neutral alert), and `LaunchLinks.forPush` opens nothing.

## Legal and GDPR (September 2026) — keep consistent

`docs/legal/LEGAL-REVIEW-2026-09.md` reviewed the app as a data-protection and consumer lawyer
would. Its §3 lists what still blocks publication, and §4 is the console checklist. The rules
below hold what it fixed in place.

1. **The documents change with the code, in the same pull request.** They are written from the
   code, not from a template: `PRIVACY-POLICY.md`, `RECORDS-OF-PROCESSING.md`, `DATA-SAFETY.md`,
   and `DPIA.md`'s risk register when a risk moves. Update them whenever you change what is
   collected, who can read it, where it is processed, or how long it stays. After an edit,
   regenerate `web/privacy/` and `web/terms/` (`web/README.md`). A policy that says less than the
   code does is the defect L-1 was.
2. **Every Cloud Function runs in `europe-west3`.** Declare each one through `regional` in
   `functions/index.js`, never `functions.` directly.
   - Five places name the region: `FUNCTIONS_REGION` there, `FUNCTIONS_REGION` in
     `shared-data`'s `di/koin/FunctionsRegion.kt`,
     `web/verify/`'s `PRODUCTION_FUNCTIONS_BASE`, `tools/e2e/pairing-smoke.js` and
     `web-tests/support/emulators.js`. Change them together.
   - `tools/check-e2e-coverage.js` finds callables declared either way.
3. **The app holds no health data about an adult.** The parent's own allergies and medical profile
   were removed (L-1).
   - `UserEntity.allergiesJson`/`medicalProfileJson` are dead columns, cleared by migration 43→44.
   - `firestore.rules` refuses a `users/{uid}` write that adds or changes `medicalProfile` or
     `allergies`.
   - `purgeParentHealthFields` (operator-run) erases what older builds left.
   - Don't add a health field to a parent's profile. The co-parent reads `users/{uid}`.
4. **A child's health details sit behind a recorded, explicit consent** (L-2; GDPR Art. 9(2)(a),
   Art. 7(1)).
   - `domain/consent/HealthConsent.kt` holds `HEALTH_CONSENT_VERSION`. **Bump it when the dialog's
     wording changes**: a stored lower version locks the section again.
   - Only `UserRepository.setHealthConsent` writes `healthDataConsent` (Room first, then a Firestore
     merge). `updateUser` never sends it, so a stale row cannot grant or withdraw.
   - Withdrawal (`HealthConsentManager`) clears the medical details of children *this* parent
     created, and only after every medical photo is deleted, all or nothing. The co-parent's
     entries rest on the co-parent's own consent.
   - A new medical field of a child goes behind the same gate.
5. **A departed parent's thread is kept 30 days for the one who remains** (L-5).
   - `deleteAccount` marks the conversation with `retainedUntilMillis`/`departedUid`/`departedName`
     instead of deleting it, when another participant still has a profile.
   - `sweepRetentionLimits` deletes it, files included, once the deadline passes.
   - The marks are server-only, and a marked thread takes no new message (`firestore.rules`).
   - The remaining parent gets `coparent_account_deleted`, **instead of** `pairing_removed`, never
     both. They read and export the thread through `DepartedThreadSource`, which holds the marks in
     memory, not in Room. The export route takes the thread as `export?thread=`.
   - Don't shorten the 30 days without the owner, and don't delete the co-parent's messages at
     once again: that erased evidence without notice.
6. **Every retention period is enforced by a sweep, not by a promise.**
   - Receipts: **10 years** from registration; unregistered reservations **7 days**
     (`export-receipts.js`).
   - Invitations never accepted: **30 days** after expiry, **90** after creation if they have no
     expiry. Accepted co-parent invitations are never swept: `hadAnotherCoParent` and the
     `familyId` stamping read them.
   - **An account unused for 24 months** (Firebase Auth's last sign-in or token refresh) is warned
     by push and email and deleted **60 days** later unless used (`sweepInactiveAccounts`,
     `functions/inactive-accounts.js`, L-16, owner decision 5 December 2026), through
     `deleteAccountDataImpl` as "Delete account" does. Three guards not to drop: never on
     unreadable metadata, the account re-read before each deletion, at most 50 a run. Off until
     `INACTIVE_ACCOUNTS_ENABLED=true`, which waits for the email provider's DPA.
   - The table in the privacy policy is the list. A new collection arrives with its period and its
     sweep.
7. **What signing in agrees to is on the sign-in screen** (`AuthLegalNotice`).
   - The age line is always shown. The terms clause and its link appear only while
     `BuildConfig.TERMS_URL` is set (`AppBuildValues.termsUrl`, like `privacyPolicyUrl`, read through
     the platform since MON-24 phase 2, slice 11f) and the phone can open a link (`OpenUrl.available`),
     and Settings links both.
   - Telemetry is never described as "anonymous". It carries a pseudonymous installation
     identifier (L-13).
7a. **The first screen says what happens to a parent's data, and asks only one thing** (GDPR Art.
   13, owner decision of 5 December 2026). `TelemetryConsentScreen` (the `PrivacyConsent` route,
   before sign-in) opens with four facts (`consent_data_*`): what the co-parent sees, that a
   child's health details wait for their own consent, that records are kept in the EU, and that
   everything can be exported or deleted. Then comes the telemetry question. Three things not to
   undo.
   - **The facts are a notice, not a consent**: no tick box. The core service rests on the contract
     (Art. 6(1)(b)). A bundled "I agree to everything" would be invalid (Art. 7(4), EDPB 05/2020),
     and a withdrawal would stop the calendar.
   - **Each optional processing keeps its own consent at the point of use**: health details,
     telemetry, AI help, and event names shown to the co-parent.
   - **A fact changes with the rule under it**, in all five languages.
8. **A record's photo is stored under its family's path, read only by the family's two parents,
   and never reached by a download URL** (L-4, September 2026; MON-23's shape, item 31). Medical,
   a child's portrait, pet, receipt and event photos live at `{prefix}/{owner}/{recordId}/{random}.jpg`
   (`domain/files/RecordPhotoPaths`), `{owner}` the record's family id, or `solo_{uid}` while the
   uploader has no co-parent. One interface, `RecordPhotoStorage` (`FirebaseImageStorage`), for
   all five. **The portrait** (`RecordPhotoKind.CHILD`, `child_photos/`, November 2026) is the
   record's single `photo` field (schema 47; a top-level Firestore key both writers write, read
   through `ChildInfoPhotos.decodePortrait`, which an older build's `set()` drops — declared in the
   wire contract). It is **not health data**: no consent gate, and `HealthConsentManager`'s
   withdrawal leaves it. In `functions/record-photos.js` a collection maps to a list of layouts, so
   `child_info` has two (`medicalPhotos`, `photo`) for the sweep, `AUTHORED_FILES` and the move.
   Seven things not to undo.
   - **The gate is the path.** `storage.rules` lets the two uids of a family id read, create and
     delete (`isOneOfPair`), and the uploader alone a `solo_` path. **Both parents may delete** a
     family photo (either may edit the record); nothing may be overwritten (`resource == null`); a
     create stamps `uploader` and `sha256`, is an image and is under 10 MB (`RecordPhotoPolicy`,
     pinned by `RecordPhotoTest`). The flat layouts from before L-4 match no block.
   - **No download URL, ever.** The record's existing field (`imageUrl`, `receiptUrl`, the entries
     of `medicalPhotos`/`photos` — names kept, no schema bump; the portrait's `photo` is the one
     new field) holds a `RecordPhotoCodec` string,
     `ph1|path|contentType|size|sha256`, never Gson. A screen draws it through `AppImage` (the image
     seam, `presentation/platform/PlatformImages.kt`, MON-24 phase 2), whose Android half is Coil 2
     with `RecordPhotoFetcher` (registered by `CoPlanlyApplication` as `ImageLoaderFactory`), which
     downloads as the signed-in user into `SharedFileCache` and keeps a copy only when the digest
     matches.
   - **Only the two parents see a photo** (owner decision). `RecordPhotoAccess.viewable` answers null
     for anybody the path does not name — a guest, a calendar friend, a professional — and for a
     reference filed under another record or family; the screen then draws the record without the
     photo, no placeholder. The viewer is `LocalPhotoViewerUid` (provided by `MainActivity`; its
     default, null, draws nothing).
   - **A legacy value is never fetched.** A download URL or flat path from an older build decodes to
     null, is not shown, and is dropped on the next save; `purgeLegacyPhotoPaths` (operator-run)
     deletes those objects and clears those fields server-side. Pre-release test data, by owner
     decision — don't add a migration.
   - **A `solo_` photo moves when the pair forms, and only then.** `movePhotosToFamily`
     (`functions/record-photos.js`) runs from `onFamilyCreated` and `backfillRecordFamilyIds`, only
     for a family `stampOwnBlankFamilyIds` resolved (item 22), only on the uploader's own records
     naming it: copy, rewrite the reference, then delete. The client resolves a `solo_` reference
     on a family's record to the family path itself (`RecordPhotoPaths.candidatesFor`), so a phone
     that writes its stale reference back does not hide the photo from the co-parent.
   - **Replacing is upload-then-delete.** Every upload is a new random name; the old object is
     deleted after the save (medical and pet photos: delete first and keep the reference if that
     fails, as before).
   - **Files go with records.** `sweepDeletedDocuments` removes a record's photo folders with its
     tombstone (`FILES_SWEPT_WITH_TOMBSTONE`), account deletion those of the departing parent's
     records plus their `solo_` folders (`AUTHORED_FILES`); a photo they added to the co-parent's
     record stays with that record.
   The cost is MON-23's: a path does not narrow at unpair. A new Storage prefix follows this shape.
   None of it is live until `firebase deploy --only storage`, then `purgeLegacyPhotoPaths` once.
9. **Erasure reaches the families a parent already left** (September 2026). Unpair leaves a
   `parenting_plans/{familyId}` in place, so `deleteAccountDataImpl` finds former co-parents
   through accepted co-parent invitations (`coParentsByInvitation`, the same evidence
   `hadAnotherCoParent` reads) and deletes the departing uid's key from `answers`, `agreedTo`,
   `catalogueVersions` and `updatedAt` there — the former co-parent's half stays. Invitations the
   departing parent *accepted* keep `acceptedBy` (the sender's evidence of an earlier
   relationship; don't delete them) and lose `toEmail`. Co-parent invitations the departing
   parent *sent* and somebody accepted stay too, as the history of that family and the accepter's
   evidence (`keepAcceptedCoParentInvitations`; audit F8, owner decision, October 2026), with
   `fromUserName`, `fromUserEmail` and `toEmail` blanked; every other invitation they sent is
   deleted. Without them the server's backfill stamped the remaining parent's records from that
   family into their next one. A departing guest leaves a child record's `guests` map as well as
   its `sharedWith`.
10. **Google Calendar is read, never written, and what is read stays on the phone** (October 2026,
    ahead of Google's verification of the OAuth consent screen). `GoogleCalendarAccess.SCOPE` is
    `calendar.events.owned.readonly`: the events of calendars the parent owns, which the primary
    calendar, the only one imported, always is. `GoogleCalendarApi` has one call, `listEvents`.
    Its create, update and delete had no caller and went with the full `calendar` scope. Since
    MON-24 phase 2 it is a Ktor call to Calendar API v3 `events.list` in `shared-data/` (it was
    google-api-client's), sending the request that library sent (`GoogleCalendarRequestShapeTest`)
    with the access token alone (`GoogleCredential`), with its timeouts and redirects, and reading
    the page by hand as strictly as its parser did: a page or a time it could not read still fails
    the import (`GoogleCalendarApiTest`, `GoogleDateTimeTest`).
    `CalendarSyncRepository` (in `shared-data` with `GoogleCalendarAutoImport` since MON-24 phase 2,
    Task 8g) stores every import as a private event (item 3 of "Things that are
    easy to get wrong"), so nothing read from Google reaches our servers unless the parent makes
    an event shared. **The import runs on its own while the switch is on** (owner request, 28 October
    2026): `SyncWorker` calls `GoogleCalendarAutoImport.importIfDue` after every sync — app start,
    each return to the foreground, the calendar's pull to refresh and the fifteen-minute tick — at
    most once per five minutes and only on a connection this device holds. It is the button's own
    import, apart from the sync: its failure never fails or retries the sync run. Three things not to undo.
    - **The code, the privacy policy, its hosted copy and the home page name one scope.**
      `tools/check-invariants.js` check 6 fails when they part. `GoogleCalendarAccessTest` fails on
      a wider scope or on a public method beside `listEvents`. Writing to Google, or reading a
      calendar the parent does not own, takes a new consent from every connected parent, those
      texts, the consent screen's Data access and a new verification. It is an owner decision
      first.
    - **The Limited Use disclosure stays**, verbatim in English on the home page and in the policy.
      Google requires it of every app it verifies.
    - **The home page is `web/index.html`.** It says what the app does and what it does with Google
      data, in five languages, and links the policy on the same host. Whether Google accepts the
      `*.web.app` host is the owner's open question (`web/README.md`).

11. **A purchase is made, kept and undone the way consumer law requires** (legal review, December
    2026; terms §1, §3a and §12, Czech text `TERMS-OF-SERVICE.cs.md` beside the English one —
    change both together). Three things not to undo.
    - **No plan can be bought before the "start at once" tick** (`ImmediateStartConsent` in
      `PaywallSheet.kt`, Civil Code § 1823 and § 1834): a new purchase reports
      `immediateStartConsent: true` and `recordPurchase` keeps `immediateStartConsentAt` (a restore
      records none) and Play's `startedAt`.
    - **The withdrawal function** (Directive 2011/83/EU art. 11a): the purchaser's "Withdraw from
      the subscription" on the Subscription screen calls `withdrawPlaySubscription`, which revokes
      only the caller's own live purchase, only within 14 days of `startedAt`, through Play's
      `subscriptionsv2.revoke` with a prorated refund, and records `withdrawnAt`. Don't send it to an
      email address or Google Play's page instead.
    - **The terms are accepted, and recorded** (`users/{uid}.termsAccepted {version, acceptedAt}`,
      `TermsAcceptances`, `TermsAcceptanceGate` in `AppProviders`): asked once by a dialog no tap
      outside closes, while the build hosts the terms, and again after a `TERMS_VERSION` bump —
      which is how a change of the terms is put to every parent (§12). Bump it with every change a
      parent must accept, never for a typo.

## Known issues / do not "fix" silently

**Check an entry against the code before acting on it.** Two entries in this section, and one
claim in `storage.rules`, have described defects that were already fixed or limits that were
never real — a reader following them would have re-fixed working code, or accepted a constraint
that does not exist. When an item here turns out to be stale, correct it in the same commit as
whatever you were doing; a stale "known issue" costs more than a missing one.

- ~~**Deleting a child or a pet removes the Firestore document outright.**~~ **Fixed (CQ-19,
  schema 32.)** Both now take the treatment `data/sync/Tombstone.kt` defines for events and
  expenses, and the four rules item 14 states apply unchanged. Two things specific to these two
  tables are worth knowing before touching them. **`SyncService` syncs `child_info` as well as
  the repository does**, so the outbox split had to be made in both places — sending a pending
  tombstone through `upsertChildInfo`, which is a `set()`, would rewrite the document from a row
  that exists only to record its own deletion and resurrect the child on both phones. And
  **`getChildInfoById`/`getPetById` deliberately still return a tombstoned row**, mirroring
  `EventDao.getEventById`: the sync path needs "there is a row this device has deleted" and
  "there is no such row" to be different answers, so the filtering for a *user's* question
  happens at the repository boundary. The hard-delete methods on both Firestore data sources
  were removed rather than left beside the tombstone writers, since neither had a caller left —
  unlike `FirestoreEventDataSource.deleteEvent`, which keeps one (an event turned private).

- ~~**A change request says "Sent" whether or not it left the phone.**~~ **Fixed (CQ-20)**, and
  this entry outlived the fix by a while: `ChangeRequestsScreen` shows a Queued chip on
  `!syncedToFirestore` and the ViewModel's state is `Saved`, not `Sent`. Kept for the rule it
  states — "sent" is a claim the app can only make once the write landed, and `MessagesList`'s
  honest tick is the model for any new outbox. Two ways it still broke, both fixed in the phase 2
  review: an answer copied the mirrored request's synced flag (`updateStatus` now stores it unsent
  until `publish` lands), and the mirror filed Firestore's local echo of this phone's own write as
  synced — the data source marks such a document `HAS_PENDING_WRITES`, and the mirror keeps it
  queued.

- ~~**A proposed split ratio cannot be withdrawn, and the proposer is told nothing.**~~ **Fixed
  (UX-17)**: `FamilySettingsRepository.withdrawProposal` is called from `ExpenseViewModel`, and the
  Expenses screen carries the "waiting for your co-parent" banner with its Withdraw action.

- ~~**A ratio agreed before pairing reaches the pair silently.**~~ **Fixed (UX-18)** with the push
  type this entry asked for, `PushPayload.SPLIT_RATIO_AGREED`, sent by `publishCachedRatioIfMissing`
  **and** (September 2026) by `submitRatio`'s first-write branch — a pair that has no document yet
  gets its agreement from whichever screen writes first, and with the co-parent link now made
  *first* in onboarding that branch is the second parent's ordinary path, not a corner. The rule
  the entry gave still holds: never route the first agreement through `propose`.

- **The owner reports `storage.rules` deployed as of 27 October 2026** (security audit); a pet or
  medical photo upload that still fails is a new defect, not this entry. Kept for the history:
  **`storage.rules` had not been deployed past its July 2026 state, and that is why attaching a
  photo to a pet fails** — and why the MON-23 vault and chat attachments (item 31) and every
  record photo since L-4 (Legal item 8) cannot upload anything live yet. The file in this repo
  covers `receipts/`, `event_images/`, `medical_photos/` and `pet_photos/` under family-keyed
  paths, plus `family_documents/` and `chat_attachments/`; the live bucket, on the evidence, still
  covers only flat `receipts/` and `event_images/`, so `pet_photos/**` falls through to
  `match /{allPaths=**} { allow read, write: if false; }` and every pet — and, silently, every
  medical — photo upload is refused. The client
  path is sound and was ruled out end to end. **The fix is an ops action nobody has taken:
  `firebase deploy --only storage`**, which also closes the still-unchecked box at
  `docs/REVIEW-2026-07-23.md:65`. Nothing caught this for a long time: `firebase.json` configured a
  Firestore emulator only, and Storage rules had no test coverage at all. They do now
  (`firestore-tests/rules/storage-record-photos.test.js`, September 2026) — and the suite passes, which is
  the point worth understanding rather than a contradiction. It exercises the ruleset **in
  this repository**, where `pet_photos/**` is present and correct; the failure is that the
  bucket enforces an older deploy. A test can prove the file is right and still not tell you
  it was shipped. Deleting the `pet_photos` block does turn the suite red, so the coverage is
  real — it just cannot substitute for the deploy. The upload handlers now write a
  `Log.e` line so the next occurrence is at least diagnosable on a device — they reported only
  through Crashlytics before, which writes nothing to logcat.

- **The expense split is agreed per pair, and each expense is priced at the split in force when it
  was recorded.** `family_settings/{pairId}` (same derived id as `custody_models`) holds the agreed
  `momShareBasisPoints` and any pending proposal; `Expense.splitBasisPoints` is a **snapshot** of
  it. Do not "simplify" that by reading the current agreement when the balance is computed — the
  whole point is that renegotiating cannot re-price a month the two parents have already settled
  and argued about. A null on an expense means it predates the agreement and divides evenly, which
  is what it was. The ratio is also ignored while both parents still read the same slot, the same
  condition that leaves `ExpenseBalance.splitKnown` false: applying a slot-keyed share there would
  charge one parent the other's part.

- **`Expense.splitBetween` used to be empty on every row production ever wrote**, so
  `calculateExpenseBalance`'s guard never fired, `currentUserOwes` was always zero, and both
  parents were told at once that the other owed them their whole month's spend. `addExpense` now
  names both parents on a shared expense. The unit suite missed it for months because
  `ExpenseBalanceTest`'s fixture defaults `splitBetween` to both parents — a shape production never
  produced. Be suspicious of any fixture whose default is the thing under test.

- `Expense.currency` is a real per-expense field. A month mixing currencies is now summarised
  **per currency** (`calculateExpenseBalancesByCurrency` → one `ExpenseSummaryHeader` per currency
  on the Expenses screen; the Home "this month" tile joins per-currency subtotals). There is still
  no FX conversion between currencies (spec §10) — deliberately: totals stay honest within each
  currency rather than being normalised. Do not reintroduce a single cross-currency total.
  The **default** currency of a new expense is the parent's own choice in Settings when they
  made one, else the country's currency, else the currency of the last expense, else the device
  region's (`resolveDefaultCurrency`, `data/money/CurrencyHints`, release audit R-5, owner
  decision) — a Czech account on an English (US) phone used to be offered dollars.

- **A failed chat Firestore listener now reconnects, but only for a while.** Both mirror branches
  in `MessageRepositoryImpl` go through `reconnecting()` — `retryWhen` with exponential backoff,
  eight attempts, capped at a minute apart — before reaching the `.catch` that ends the mirror.
  That covers the case seen in production: on the first launch after install both listeners were
  denied ~0.5 s before `ensureConversation` created the conversation document, and the whole
  session then ran on local data while looking entirely healthy. **CQ-8 is closed** (this
  paragraph used to say it was open): `data/chat/ChatMirror` awaits `ensureConversation` before
  it subscribes and restarts the mirrors itself, so an outage longer than the backoff no longer
  ends in a degraded state that lasts until the process restarts. What the rest of this entry
  describes is the mechanism that made the old defect permanent, kept because it is the shape to
  avoid: `catch` *completes* the mirror flow, so
  `merge(mirror, local)` runs on Room alone afterwards, and `SharingStarted.WhileSubscribed`
  cannot restart it — `rememberChatUnreadCount()` in `NavGraph` holds an Activity-scoped
  `ChatViewModel` collecting `unreadCount` for the whole process lifetime, so the subscriber count
  never reaches zero. The structural fixes are awaiting `ensureConversation` before subscribing,
  or dropping that Activity-scoped collector. Don't "fix" it by removing the `.catch` — an
  uncaught failure in `viewModelScope.launch` terminates the process — and don't make the retry
  unbounded: a genuinely broken rule would then reconnect for the life of the process, and any
  test of the give-up path spins on the virtual clock instead of finishing.

- ~~**Chat follows the *first* co-parent, not the selected family.**~~ **Fixed (M-8, September
  2026).** `ChatViewModel.coParentLink`/`unreadCount` and `ChatMirror` used to key on
  `PairingRepository.observePairingState()` — the **server's** `partnerId`, `partnersOf(...)[0]` —
  so with two families the Chat tab, its badge and the process-wide mirror stayed on the first
  family whatever the switcher said. Both now read `data/chat/ChatPartnerSource`, which splits the
  question in two: the server decides **whether** there is a co-parent (`Loading` stays
  `Resolving`, `NotPaired` stays `None`, so a stale projection cannot invent a thread), and the
  projection `SelectedFamilySource` writes decides **which**, falling back to the server's partner
  for the moment after a first pairing when the Room row has not caught up. A one-family account
  resolves to the same uid either way and does not even re-emit. `ChatMirror` keeps every CQ-8
  guarantee — `ensureConversation` awaited before either listener attaches, the outer restart
  loop, the bounded inner retry, the `.catch` — and its `collectLatest` now also cancels the old
  thread's listeners on a switch: **the process-wide mirror follows exactly one family.** That is
  why cross-family badges *count* nothing: a Room `COUNT(*)` over a family nothing is mirroring
  would say 0 when it is not. The honest version shipped instead — a conversation-document
  listener per non-selected family and a **dot** on the switcher (design item 13) — so don't
  paper over it with a count. Unverified on two
  phones: see M-8's acceptance note.
  **Names, colours, Home, the export and the parenting plan followed the first co-parent too,
  until October 2026** (tester report #11): `ParentsSource`, `FamilyKindSource`, Home's changes
  header, the export's names and the parenting plan's family took the co-parent from the pairing
  state's partner, and Home's unread tile and changes feed from the Room projection read once at
  construction. So a parent who switched to their second family was shown the first co-parent's
  name and colour on the event form, over records that were rightly the second family's, and the
  first family's plan beside the second family's custody proposal. They now share
  `ChatPartnerSource.resolve`'s rule through `presentation/common/CoParentOnScreen.kt` (design
  refresh item 12), and the export waits for the co-parent by uid, so a record is never signed with
  the previous family's name.

- **Cross-time-zone chat is verified between two clients, not yet on two screens.** The August
  2026 chat sync moved message times to epoch millis specifically so two parents in different
  zones agree (see item 13 above), and it is covered by unit tests that drive the two zones
  explicitly (`ChatReadStateTimeZoneTest`) plus a 12→13 migration test. Since September 2026 the
  `e2e` CI job runs the acceptance scenario's *logic* end to end: two accounts, the production
  `MessageRepositoryImpl` on each, the real rules, one parent at UTC+14 and the other at UTC−11 —
  the message arrives unread, the Room badge count is 1 and clears on `markRead`, and the
  sender's ticks reach DELIVERED and then READ (`TwoParentChatTest`). What is still **not run** is
  the part only phones show: the badge and ticks as drawn, the times as displayed, and the push
  that wakes the other phone. Keep the device check for those; do not re-open the logic.

- ~~**The shared custody schedule orders the two phones' writes by a naive local date-time.**~~
  **Fixed (SEC-4, schema 29).** `CustodyModelEntity.lastModifiedAtMillis` is epoch millis and
  `CustodyModelRepository.isNewer` is a `>` on two of them, so two parents in different zones
  order their writes by real time. It mattered more than a displayed date: the side `isNewer`
  judges newer is not merely kept, it is **re-pushed over the other**, so the wrong schedule
  could win *and overwrite*.
  **Read `domain/custody/CustodyTimestamp.kt` before touching the wire form**, because the two
  obvious ways to carry an instant are both wrong here and the file says why. The Firestore
  field keeps its name *and* its ISO-string type, and only the zone it expresses changed, to
  UTC. Changing the type would leave a co-parent on an older build reading a blank — and a
  blank compares equal to their last dismissal, so every future change would go silently
  un-announced, which is the one failure this product must not have. Adding a numeric field
  beside it would put a new key in `affectedKeys()`, and `firestore.rules` gates a proposal or
  swap write with `hasOnly([...])` — the first such write from an upgraded build would be
  denied outright. Widening those lists is not the way out: `lastModifiedAt` is absent from
  them precisely so a swap cannot re-date the document and win every later comparison.
  Two things that still hold: a value written by an older build carries no offset to recover,
  so reading it as UTC is wrong by that device's offset — irreducible, and no worse than it
  already was; and `saveReslotted`/`archiveRejected` still keep the stored dates on purpose,
  because re-dating them makes this device win every comparison forever
  (`CustodyModelRepositoryTest` pins both).

- ~~**The calendar never renders `EventUiState.Error`.**~~ **Fixed** — and this entry described
  the defect for some time after it was gone. `CalendarScreen`'s `LaunchedEffect(uiState)` has an
  `is EventUiState.Error` branch raising a snackbar with a Retry action wired to
  `EventViewModel.refresh()`, which is the fix this entry used to prescribe, strings and all.
  Kept rather than deleted because the reasoning is worth finding: `EventViewModel` raises
  `Error` from eleven places, a failed *write* is the dangerous one (a parent drags an event, the
  optimistic UI moves it, the write fails, the next sync puts it back), and `Loading` is still the
  wrong thing to render on the grid — the query flips to `Loading` on every re-anchor and the grid
  would flicker.

- `firestore.rules` (strict) was realigned with the real document schema (ISO **string**
  dates, presence-based key validation, `change_requests`/`expenses` collections added,
  over-strict `lastModifiedBy`/`canModify` gates dropped) so it no longer rejects the app's
  own writes, and now also covers `invitations`, `conversations` and `messages` for
  co-parent pairing and chat, plus `custody_models` for the shared custody schedule. (This
  sentence used to name `custody_schedules` instead: that block was dead — the Room table it
  was named after has no Firestore data source — and it has since been **deleted**. Do not put
  it back; see the audit bullet below, which exists for exactly that reflex.) It was
  deployed live to `coparently-a39c9`
  as of this change (`firebase deploy --only firestore:rules`), replacing the permissive
  `firestore.rules.simple` the project ran on until the client's last write to another
  user's `users/{uid}` document was removed. `firestore.rules.simple` remains in the repo
  only as a historical fallback — it is no longer deployed.
- The `budgets` collection now has a rule block (`firestore.rules`, gated on
  `createdByFirebaseUid` + `isPartnerOf`, deployed live). The gap this closed was worse
  than the pre-fix `expenses` bug: budget documents written by
  `BudgetRepositoryImpl.addBudget()` carried **no owner field at all** — not even a wrong
  one — so there was nothing a rule could gate on. The fix stamps `createdByFirebaseUid`
  on write and filters `FirestoreBudgetDataSource.getAllBudgets()` on it via
  `creatorUids`/`whereIn`, the same shape as `expenses`. `addBudget`/`deleteBudget` also
  gained the same try/catch guard `ExpenseRepositoryImpl` has, since an uncaught
  `PERMISSION_DENIED` (or any Firestore error) from an unguarded suspend call inside
  `viewModelScope.launch` crashes the app, not just fails the sync. **Caveat:** any
  `budgets` documents that synced to Firestore *before* this fix have no
  `createdByFirebaseUid` field and will silently stop matching the filtered read query
  (no error — they're just excluded from `whereIn`'s results). Room stays the source of
  truth so nothing visibly disappears on the device that created them, but they won't
  restore on a reinstall or a second device until re-saved. No backfill migration was run
  as part of this fix. **The client half described here no longer exists** (September 2026):
  `BudgetRepositoryImpl` and `FirestoreBudgetDataSource` were deleted with the rest of the
  unreachable budgets client, and this build neither writes nor reads the collection. The rule
  block stays for older builds; `tools/e2e/coverage.json` exempts `budgets` for that reason.
- A full audit (grep every `.collection(...)` call in `app/src/main/java` and
  `functions/index.js`, diff against `firestore.rules`' match blocks) found two more
  mismatches. One is now fixed; the other is left as-is because it is not reachable in
  production:
  - `FirestoreMedicalDataSource`/`FirestoreEducationDataSource` and their unbound
    `MedicalRepositoryImpl`/`EducationRepositoryImpl` were the unreachable half of this,
    and they have since been **deleted** — this bullet described them as still present for
    some time after they were gone. The rule it argued for was correctly never written:
    don't add rules for collections no client reaches.
  - `custody_schedules` (Room's `CustodyScheduleEntity`/`CustodyScheduleDao`, the legacy
    per-parent custody table) has no Firestore data source and never will — it stays
    Room-only. Its rule block, which matched no client code, has been deleted from
    `firestore.rules`; the live custody rule now guards the real synced collection,
    `custody_models` (one document per pair, gated on `participants`, with `allow get`
    rather than `allow read` so no list query can ever be issued, and with
    `lastModifiedBy == request.auth.uid` required on create and update — the change banner
    suppresses a reader's own uid, so an unvalidated author field lets either parent
    overwrite the shared schedule without the other being told). Since the security audit of
    December 2026 a proposal written or changed must name its writer (`proposedBy`), a recorded
    decision must be the writer's answer to the other parent's proposal as it stood, clearing it
    (`custodyProposalTruthful`; `splitDecisionTruthful` holds `family_settings` to the same), and
    neither document can be deleted by a client — a deleted schedule or split took the agreed
    history with it. Do not resurrect the
    `custody_schedules` block just because the Room table name is still there.
- `strings.xml` is **no longer gitignored** (older docs/audit §2.1 claim otherwise —
  stale). No secrets live in resources, and none in the APK at all: since SEC-1 the Google
  OAuth client secret lives only in `functions/.env` (`GOOGLE_OAUTH_CLIENT_ID`,
  `GOOGLE_OAUTH_CLIENT_SECRET`), and the code exchange and token refresh run server-side
  (`exchangeGoogleAuthCode`/`refreshGoogleAccessToken`, reached through
  `GoogleOAuthFunctions` from `CredentialManagerService`). `BuildConfig.GOOGLE_CLIENT_SECRET`
  is gone — don't bring it back. `GEMINI_API_KEY` is gone with the AI subsystem — don't
  reintroduce a model key in the client either. Server secrets belong in `functions/.env`,
  never in a tracked file.
- **Text a ViewModel or a service produces is a `UiText`, resolved in composition** (CQ-14,
  September 2026). `presentation/common/UiText.kt` (in `:shared-ui`'s `commonMain` since MON-24
  phase 2, slice 9c) holds *which* string — `Res` with a Compose Multiplatform `StringResource` and
  arguments (`UiText.Res(Res.string.x, listOf(…))`), `Plural` with a `PluralStringResource`, `Date`
  (a kotlinx-datetime date, formatted in the reader's locale at resolution), `Weekday`, or `Raw`
  for what is already the user's own words — and the screen calls `asString()`, or, inside a
  snackbar/Toast lambda, `asString(resolver)` with the `rememberUiTextResolver()` it took in
  composition, which carries the composition's language and date locale (it replaced
  `asString(context)` with the Activity's `Context`; never resolve with the application's). An
  argument that is not a `UiText` is printed with `toString()`, all Compose Multiplatform's
  `%<n>$s` and `%<n>$d` do, so pass a `%<n>$d` an `Int` or a `Long`, never a formatted number; and a
  literal percent sign beside arguments goes in as an argument, never as `%%` ("Localization"). Still don't inject `Context` into
  a ViewModel: the application's configuration can lag AppCompat's per-app locale on older APIs,
  while composition follows the Activity. Three rules. **A screen that branches on an outcome
  gets a typed code, not text** — `CalendarScreen` used to compare the literal
  `"Event rescheduled"` to decide whether to offer Undo (UX-12); it now reads
  `EventOperation.RESCHEDULED`. **Never render `e.message`**: it is English and sometimes a class
  name — log it, and show a localised sentence (`UiError.message` is logs-only). **Which sentence
  is decided by what the ViewModel knows** (CQ-11): one that knows which operation failed uses its
  own resource (`change_request_error_apply_failed`, `pets_delete_failed`, …); only one whose
  failures arrive as an arbitrary `Throwable` from a use case — today `EventViewModel` alone —
  classifies them with `ErrorHandler.handleError` into an `AppError` and words that by type
  (`presentation/common/ErrorText.kt`). Don't route the first kind through `ErrorHandler`: a
  sentence chosen by exception type is vaguer than the one the call site already has.
  **The data layer reports facts, not sentences** — `CalendarSyncRepository`'s `SyncResult`
  carries counts, dates and a `SyncFailure`, and `SyncViewModel` words them. Stored fallbacks
  (`"Untitled Event"` on an import, a chat `senderName` of `"Unknown"`) are data, not UI text,
  and stay as they are: localising them would write one parent's language into a record the
  other reads.
- Calendar range/day queries now match multi-day & overnight events by overlap
  (`getSingleEventsByDateRange` / `getEventsByDate`), not start date only.
- Unit tests for ChildInfo/Pairing/Settings/Sync ViewModels were once removed as stale (they
  targeted long-gone APIs). **All four are back**: `ChildInfoViewModelTest`,
  `PairingViewModelTest`, `SyncServiceTest` and — since September 2026, starting with the push
  switch — `SettingsViewModelTest`. As of CQ-13 **every ViewModel has a test file**; a new
  ViewModel arrives with one.

- **`ChildInfoViewModel`'s editor state is loaded by id, never from the head of a list.**
  `loadChildInfo()` serves the list screen and touches nothing else; `loadChildInfoById()` is the
  only writer of `currentChildInfo`, and it cancels a previous observation before starting the
  next. This used to be the other way round — `init` collected `getAllChildInfo()` for the
  ViewModel's whole lifetime and set `_currentChildInfo = childInfoList.first()` on **every**
  emission — so while a parent edited child B, any write touching `child_info` (a background sync
  tick was enough) reset the state to child A and repopulated the visible form. The damage was at
  save: the snapshot-and-`copy()` base had become child A, so the write landed on **child A's real
  row**, id and `createdAt` included, carrying child B's field values. Keep the split: a screen
  that shows every child reads the list it already holds (`ChildInfoScreen` reads
  `state.childInfoList`), and an editor that owns exactly one child observes that one by id.

## Localization (i18n) — July 2026, keep consistent

The app ships in 5 languages: **English (base `values/`), Czech, German, Russian,
Ukrainian** (`values-cs/`, `values-de/`, `values-ru/`, `values-uk/`). Rules:

- **The strings live in `shared-ui/src/commonMain/composeResources/values*/`** (MON-24 phase 2,
  Task 9): the 63 feature files of each locale that were `app/src/main/res/values*/`, same names,
  moved with `git mv`. Compose Multiplatform 1.9.3's resource plugin generates `Res` from them
  (`com.coparently.app.resources`, public), and the app's `stringsToAndroidRes` task
  (`app/build.gradle.kts`) copies them **byte for byte** into a generated resource directory of
  every variant (`app/build/generated/res/stringsToAndroidRes/`, through AGP's
  `addGeneratedSourceDirectory`), so `R.string`/`R.plurals` keep Android's own reading for the
  app, its unit and screenshot tests, the widget, pushes and notices. `app/src/main/res/values/`
  keeps only `colors.xml` and `themes.xml`; `values-night/` and `xml/` stay too. Don't add a
  string under `app/src/main/res/` again, and don't edit the generated copy. The task lives in the
  app's build file, not in a `tools/` script plugin, because a script applied with
  `apply(from = …)` cannot see AGP's classes.
- **One text, two readers, read alike.** aapt2 (with `String.format`) and Compose
  Multiplatform's plugin (with its own formatter) unescape and format differently: CMP 1.9.3
  unescapes only `\n`, `\t`, `\uXXXX` and `\\`, keeps whitespace and an unescaped `"` as written,
  and replaces only `%<n>$s` and `%<n>$d`. So an apostrophe is written **`\u0027`** and a straight
  quote **`\u0022`** (never `\'`, `\"`), a line break `\n`, no whitespace run or edge, no `%s`,
  `%d` or `%.1f`, and no markup. Check 7 of `node tools/check-invariants.js` refuses each of those
  offline, and `StringsParityTest`/`PluralsParityTest` (`app/src/test/.../resources/`, Robolectric)
  compare both readings of every string, array and plural (counts 0–200) in the five languages.
  Where they differ, the **source text** changes so both read it alike, never one consumer. **A
  literal percent sign beside arguments is an argument too**: `String.format` prints `%%` as `%`
  and CMP leaves it doubled, and no spelling of the sign reads as one in both (a bare `%` beside
  arguments is refused by `String.format`), so check 7 refuses `%%` beside arguments in every key.
  The expense split's shares (`expenses_split_shares_*`, "You pay 70 %, Bob pays 30 %") were the
  one exception until slice 11e of MON-24, read through `R.string` alone; they take the sign as
  their last argument now, `expenses_percent_sign` (`%`, not translated), and read the same text in
  both readers, held by `StringsParityTest` like every other key.
- **Which reader a composable uses follows where it lives.** Code in `:shared-ui` (the theme's
  colour names, the common components' own labels, since slice 9b, and every `UiText`, since
  slice 9c) reads
  `org.jetbrains.compose.resources.stringResource(Res.string.…)`; code still in the app reads
  `androidx.compose.ui.res.stringResource(R.string.…)`, and one file may import both (the overloads
  differ by type). They pick the language differently: `R.string` from the Activity's
  configuration, which AppCompat's per-app choice sets; Compose Multiplatform from Compose's
  `Locale.current`, the process's default locale. `PerAppLocaleTest` holds the two to the same
  language on the API 26 and 30 legs (the 16 KB leg skips it with every `@UsesFakeFirebase` test),
  and `DEVICE-CHECKLIST.md` §3.6 asks for it on Android 12 or older; don't make a moved composable
  take a `Context` to read `R.string` instead. **Both readers speak one language, the one the
  owner's rule names** (owner decision, 4 November 2026, slice 9d): **the phone's first language
  when the app ships it (en, cs, de, ru, uk), otherwise English — and a per-app choice still
  wins.** The phone's second and later languages are never used. Android on its own does
  otherwise: it matches the device's *whole list* against everything the APK translates,
  libraries included (AppCompat ships `values-sk`, `-pl`, `-be`, `-sr` …), so a phone in Irish
  then Czech read Czech and one in Slovak then Czech read English only by accident, and it leaves
  Compose's `Locale.current` on the raw first locale. The rule is `domain/language/AppLanguageRule`
  (pure, in `shared/`, so the iPhone can apply it; `AppLanguageRuleTest` runs on the JVM and iOS),
  and its English fallback is **European English, `en-150`** (`AppLanguageRule.FALLBACK_LOCALE`,
  owner decision of the same day): English words on a 24-hour clock with the day before the month
  ("4 Nov 2026", "18:00", "04/11/2026"), Monday first, and an amount with the symbol after it —
  "1.234,50 €" on Android 8–10 and "1,234.50 €" from Android 11, whose CLDR 36 dropped en_150's own
  decimal comma (checked against the CLDR and ICU data of every Android ICU from 58 to 76). Don't go
  back to English with the phone's region: CLDR had no `en_SK`, `en_PL`, `en_ES` or `en_HU` before
  release 47, so on every Android the app runs on those fell to US English, a 12-hour clock and the
  month first. **The phone's region is read from the phone** (`DeviceRegion`: `AndroidDeviceRegion`,
  the first system locale's, on Android; `IosDeviceRegion` on the iPhone) for the currency hint and
  the onboarding's country guess — never from `Locale.getDefault()`, whose country is "150" on a
  fallback. **And every 12/24-hour decision is made in the context the text is worded in**
  (`DateFormat.is24HourFormat` of the activity, of `inAppLanguage()` in pushes, request notices,
  event reminders and the widget; `ClockFormat` follows the activity), so a Slovak phone whose clock
  is on "use locale default" reads 24 hours on every surface, and a parent who chose a 12-hour clock
  in system settings keeps it. Android's half is `utils/AppLocale.kt`. Six things not to undo.
  - **An activity gets its base context in that locale** (`attachBaseContext` →
    `newBase.inAppLanguage()`, before `super`, in `MainActivity` and `QRScannerActivity`). AppCompat
    1.7's `attachBaseContext2` finds the locale as a difference from the canonical configuration and
    keeps it in its overlay beside night mode; below Android 13 it puts a per-app choice on top. A
    new activity does the same, and stays an `AppCompatActivity`.
  - **Every reader outside an activity words through `Context.inAppLanguage()`**, a configuration
    context made afresh for each use (only the locale and its layout direction overridden, so night
    mode and font scale stay the base's): `CoPlanlyMessagingService`'s `PushNotifier` and its
    channels, `DueReminders` and `EventReminderScheduler` (an event reminder, its
    channel and its start time), `SupportReminderWorker`, the Today widget's lines
    (`TodayWidget.provideGlance`), `SchoolImportWordingSource` and `AndroidPairingWording`. Never
    wrap the application context once and keep it — it would miss a change of language — and never
    read `R.string` from a bare application or service context: that is Android's resolution, not
    the rule's. (The credential classes read only the untranslated `default_web_client_id`.)
  - **The process's defaults follow it** (`AppLocale.follow`: `LocaleList.setDefault` with that
    locale first, which sets `java.util.Locale`'s too, and the phone's other languages after it —
    only the first decides the language, and the rest is what text drawing reads for a Han glyph
    or a hyphenation, so don't cut the list to one) in `CoPlanlyApplication.onCreate` and
    `onConfigurationChanged`, and in each activity's `onCreate` after `super` and `MainActivity.
    onResume`: the framework resets them to its own resolution on every configuration change, before
    the application hears of it, and a change it counts as none reaches no callback. So Compose
    Multiplatform's strings, `java.time` and number formats speak what `R.string` does.
  - **The per-app choice** is `LocaleManager.getApplicationLocales()` on Android 13 and later;
    below that AppCompat's, which only an activity loads, so `AppLocale.rememberChoice` (in
    `MainActivity.onCreate`) mirrors it in the plain preference file `app_language` for a push or a
    worker in a process no activity has started, and `AndroidAppLanguages.apply` mirrors a new choice the
    moment it is made, so the mirror never lags it. A push below 13 therefore follows the choice
    too, which it never did before. **Below 13, "System default" over a choice restarts the app**
    (`presentation/settings/SystemDefaultRelaunch`): AppCompat would otherwise hold an empty request
    for the rest of the process and give every activity Android's own resolution, under
    `follow`'s locale — two languages and two directions on one screen. No AppCompat API takes the
    request back to none, so the app deletes AppCompat's stored choice itself, opens `MainActivity`
    on a fresh task and ends the process; the next one holds no request and speaks the rule. It
    never restarts on 13 and later, nor when nothing changed ("System default" again changes
    nothing below 13, since AppCompat would take the empty list as a request too), and a restarted
    process has nothing to restart for. Don't replace it with an override on top of AppCompat's:
    `updateAppConfiguration` would then see a locale difference on every `onCreate` and recreate
    in a loop.
  - **The phone's first language** is `LocaleManager.getSystemLocales()` on 13 and later (the
    order the person set) and `Resources.getSystem()`'s below (the framework's display order: a first
    language the system itself cannot show reads as the one it shows). Never `LocaleList.getDefault()`,
    which `follow` sets.
  - **Tests**: `AppLocaleTest` (Robolectric: the contexts read English on a phone in Irish, Czech in
    Czech, German under a per-app German, the mirror below 13; a Slovak phone reads `en-150` on a
    24-hour clock unless its own setting says 12, and its region is still SK),
    `PreferencesRepositoryCurrencyTest` and `OnboardingViewModelTest` (the guesses read the phone's
    region with the default locale set to `en-150`), `ShippedLanguagesTest` (the rule's
    list is the picker's, `locales_config.xml`'s and the string folders'),
    `SystemDefaultRelaunchTest` (when "System default" restarts, and that the restart leaves
    AppCompat's storage with no choice, read through the library's own helper), and `PerAppLocaleTest`
    on the emulators. `docs/DEVICE-CHECKLIST.md` §3.6 asks for Slovak then Czech (English), Czech
    first (Czech) and a per-app choice on a phone. Consequences the rule brings, not defects: on a
    Slovak phone the holidays' local names and the dates are English too; what the system draws
    itself (the launcher's label, the permission dialogs, Credential Manager's sheet, the widget
    picker's description) stays in the system's own language. **Dictation is the exception**: the
    words are the parent's, so `rememberDictationLanguageTag` dictates in the per-app choice, else
    the phone's first language (`AppLocale.deviceFirst`), never the English fallback — a Slovak
    phone dictates Slovak, as it did before the rule.

- **Language selection**: the owner's rule above by default (the phone's first language when
  shipped, else English), plus a manual per-app override — the
  "Language" card in Settings (the `AppLanguage` enum in `:shared-ui`'s
  `presentation/settings/AppLanguage.kt`; the choice and `AppCompatDelegate.setApplicationLocales`
  in the app's `AndroidAppLanguages`, the `AppLanguages` platform interface's Android half since
  MON-24 phase 2, slice 11f). The choice is persisted by the
  `autoStoreLocales` manifest service and mirrored to the Android 13+ system per-app
  language setting. There is no DataStore/ViewModel state for it — AppCompat is the
  source of truth (the `app_language` preference below 13 is only `AppLocale`'s mirror of it).
- **Infra invariants**: `MainActivity`/`QRScannerActivity` must stay `AppCompatActivity`
  (not `ComponentActivity`) and `Theme.CoPlanly` must stay an AppCompat theme — per-app
  locales silently stop working otherwise. (It is `Theme.AppCompat.DayNight.NoActionBar` since
  UX-13, with a per-theme `@color/window_background` so a dark cold start does not flash white;
  `values-night/` is a night qualifier holding that colour, not a locale, and holds no strings.)
  `res/xml/locales_config.xml`, the `AppLanguage` enum, `AppLanguageRule.SHIPPED` and the
  `values-<language>` folders under `shared-ui/src/commonMain/composeResources/` must list the same
  locale set (`ShippedLanguagesTest`).
- **Adding a string** = add the key to the feature's base
  `shared-ui/src/commonMain/composeResources/values/<feature>_strings.xml` AND to all four locale
  variants of that file; `R.string.<key>` and `Res.string.<key>` are both generated from it. Missing translations fall back to English
  at runtime. **Lint will not catch a missing one**: `MissingTranslation` is switched off
  outright in `app/build.gradle.kts` (`disable += "MissingTranslation"`), not demoted to a
  warning — a disabled check does not run, so it reports nothing under any severity. Verify
  locale completeness by grep instead, e.g.
  `git grep -c 'name="your_key"' -- 'shared-ui/src/commonMain/composeResources/values*/*.xml'`,
  which should return five files and also catches a duplicate the lint check never would.
  `node tools/check-invariants.js` does that sweep over every key at once — and compares each
  translation's format arguments, since a dropped `%1$s` throws `IllegalFormatException` only on
  the device of whoever reads that language. CI runs it as the `invariants` job.
- In composables use `stringResource(...)`; for text consumed inside non-composable
  lambdas (snackbars, coroutines) capture the string in composable scope first. Text that comes
  from a ViewModel or a service is a `UiText` (`presentation/common/UiText.kt`, in `:shared-ui`,
  CQ-14) — never a `String` built there — built from `Res.string`/`Res.plurals` and resolved in a
  lambda through `rememberUiTextResolver()`. Language
  endonyms in the picker ("Čeština", "Русский", …) are `translatable="false"`.
- Dates/day/month names come from `java.time` formatters with the default locale —
  never from string arrays.
- **A time of day goes through `utils/LocalizedDates.kt`'s `shortTime()`** (or `dateWithTime`),
  never a literal `"HH:mm"` (release audit R-9, owner decision: the reader's clock). Since MON-24
  phase 2 (Task 11, slice 11a) that file is in `:shared-ui`'s `androidMain`, package and names
  unchanged, and a shared screen reaches the same rules through `utils/ReaderDateText` (an `expect`
  over kotlinx-datetime values: `date`, `month`, `pattern`, `time`, `dateWithTime`, `hour`,
  `answerBy`, `isoDate`), whose Android `actual` calls those `java.time` functions, so the text is
  byte for byte the same by construction (a direct delegate; `ReaderDateTextTest` holds the
  delegation — under Gradle's plain JVM `getBestDateTimePattern` has no ICU, so its skeleton cases
  fall back to the medium style on both sides and say nothing of a device's patterns), and whose
  iPhone `actual` is Foundation's; `readerMediumDate` beside it is a date in the language's medium
  style (a chat thread's day separator, slice 11b). **Money is the same kind of seam** (slice 11b):
  `utils/ReaderMoneyText.amount(text, currency)` writes an amount the app carries as plain decimal
  text in the reader's conventions, whose Android `actual` is `BigDecimal` and `currencyFormat` (in
  `:shared-ui`'s `androidMain` since then, `presentation/expenses/CurrencyFormat.kt`, package and
  signature unchanged, so the app's callers compile as they were) and whose iPhone `actual` is
  `NSNumberFormatter`'s currency style.
  `ClockFormat`, `monthInFormatForm`, `unbreakableDate` and the skeleton constants are common
  (`utils/ClockFormat.kt`); `ClockFormat.follow(context)` and `localeUses24Hour(locale)` are
  Android extensions beside the `java.time` code. It follows
  the device's 12/24-hour setting, which `MainActivity` reads into `ClockFormat` on create and on
  every resume; code that can run without the activity — the widget, a reminder — passes
  `DateFormat.is24HourFormat(context)` itself. The one `"HH:mm"` left is a wire format
  (`ContactWindowCodec`), and the export's `RecordFormat` keeps its fixed `Locale.ROOT` patterns
  on purpose. The Day and Week views' hour gutter follows the same clock through `hourLabel`
  (L-7: "09" on 24 hours, "9 AM" on 12), and only a 12-hour clock widens it
  (`Dimensions.hourGutterWidthFor`), so the 24-hour layout never moves.
- There is no `values-en/` — base `values/` IS English; don't recreate it (in
  `composeResources/`, where Compose Multiplatform falls back to it the way Android does).
- **English is written in sentence case** (October 2026 audit, D-21): "Event title", "Week on /
  week off", "Save changes" — only the first word and proper names (Google Calendar, CoPlanly)
  are capitalised, as Material 3 and the rest of the app do. Title Case crept into 101 labels
  before this was written down.

## Language conventions

- The user communicates in Russian; reply in Russian in chat.
- All repository content — code, comments, docs, commit messages — is **English**.
