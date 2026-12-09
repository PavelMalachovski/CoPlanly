# CoPlanly Cloud Functions

Firebase Cloud Functions для обработки push-уведомлений и автоматизации в приложении CoPlanly.

## Функции

### 1. sendNotification
Отправляет push-уведомления пользователям при создании записи в коллекции `notification_queue`.

**Триггер:** onCreate в `notification_queue/{notificationId}`

**Поля документа notification_queue:**
```javascript
{
  targetUserId: string,        // Firebase UID пользователя
  data: {
    title: string,             // Заголовок уведомления
    body: string,              // Текст уведомления
    type: string,              // Тип уведомления (optional)
    eventId: string,           // ID события (optional)
    childInfoId: string        // ID информации о ребенке (optional)
  },
  status: 'pending',           // Статус: pending/sent/failed/skipped
  createdAt: timestamp,
  sentAt: timestamp,           // Время отправки (optional)
  error: string                // Сообщение об ошибке (optional)
}
```

### 2. cleanupOldNotifications
Автоматически удаляет старые уведомления (старше 30 дней).

**Триггер:** Каждый день в 2:00 UTC

### 3. recordServerEventRevision
Records an `event_versions` revision (`recordedBy: 'server'`, id `srv_<eventId>_<commit time>`) for
an event write no phone recorded — an older build's save (MON-4). Skips writes that leave the
write key unchanged, removed documents and private ones. See `event-revisions.js` and
`docs/DESIGN-court-record.md` §11.

**Триггер:** onWrite в `events/{eventId}`

### 4. maintainGuestExpiryIndex
Keeps `child_info/{id}.guestsMinExpiresAtMillis` — the earliest guest-grant expiry, absent with no
guests — true to the record's `guests` map, so `sweepExpiredGuests` can range-query it instead of
reading the whole collection (audit L-10). A trigger because the app saves child records with a
whole-document `set()` that drops a server-only field. Writes only when the value differs, so its own
write ends the loop.

**Триггер:** onWrite в `child_info/{childInfoId}`

## Установка

### 1. Установить Firebase CLI
```bash
npm install -g firebase-tools
```

### 2. Войти в Firebase
```bash
firebase login
```

### 3. Инициализировать проект (если еще не сделано)
```bash
firebase init functions
```
Выберите:
- JavaScript
- Use ESLint: Yes
- Install dependencies: Yes

### 4. Установить зависимости
```bash
cd functions
npm install
```

### Versions and the v1 API

`firebase-admin` 13 and `firebase-functions` 6 (September 2026; L-3 of
`docs/AUDIT-2026-09-30.md`). firebase-functions 4.x declared a peer range ending at
firebase-admin 12, and 6.1.1 is the first release that admits 13. From 6.x the package's root
export is the 2nd-generation API, so `index.js` requires **`firebase-functions/v1`** — the same
1st-generation API as before (`regional = functions.region(...)`, `https.onCall`,
`firestore.document(...)`, `pubsub.schedule`), and nothing else about how a function is declared
changed. Keep that import when adding a function; a bare `require('firebase-functions')` hands out
the v2 API, which has no `region()`. The Firebase CLI warns that firebase-functions is outdated
until 7.x; moving to 7 or to the v2 API is a separate step, because it redeploys every function as
2nd generation.

## Разработка

### Локальное тестирование
```bash
# Запустить эмуляторы Firebase
firebase emulators:start

# Или только Functions
npm run serve
```

### Проверка кода
```bash
npm run lint
```

## Деплой

### Деплой всех функций
```bash
firebase deploy --only functions
```

### Деплой конкретной функции
```bash
firebase deploy --only functions:sendNotification
```

## Требования к Android приложению

### 1. FCM Token
Приложение должно сохранять FCM токен в документе пользователя:

```kotlin
// В FcmService.kt
fun updateUserToken(token: String) {
    val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
    FirebaseFirestore.getInstance()
        .collection("users")
        .document(userId)
        .update("fcmToken", token)
}
```

### 2. Notification Channel
Создать канал уведомлений в Android приложении:

```kotlin
// В MainActivity или Application
private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel = NotificationChannel(
            "coparently_notifications",
            "CoPlanly Notifications",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications about co-parenting events"
            enableLights(true)
            lightColor = Color.GREEN
            enableVibration(true)
        }

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(channel)
    }
}
```

## Структура базы данных

### Коллекция users
```javascript
{
  uid: string,
  email: string,
  partnerId: string,
  fcmToken: string,  // FCM token для push-уведомлений
  createdAt: timestamp
}
```

### Коллекция notification_queue
```javascript
{
  targetUserId: string,
  data: {
    title: string,
    body: string,
    type: string,
    eventId: string,
    childInfoId: string
  },
  status: 'pending' | 'sent' | 'failed' | 'skipped',
  createdAt: timestamp,
  sentAt: timestamp,
  messageId: string,
  error: string
}
```

## Мониторинг

### Просмотр логов
```bash
# Все логи
firebase functions:log

# Логи конкретной функции
firebase functions:log --only sendNotification

# Последние N записей
firebase functions:log --limit 50
```

### Метрики в Firebase Console
1. Перейти в Firebase Console > Functions
2. Выбрать функцию для просмотра:
   - Количество вызовов
   - Время выполнения
   - Ошибки
   - Использование памяти

## Troubleshooting

### Ошибка: "registration-token-not-registered"
FCM токен недействителен. Функция автоматически удаляет токен из документа пользователя.
Приложение должно обновить токен при следующем запуске.

### Ошибка: "No FCM token"
Пользователь еще не зарегистрировал FCM токен.
Проверьте, что приложение корректно сохраняет токен в Firestore.

### Уведомления не приходят
1. Проверьте, что FCM токен сохранен в документе пользователя
2. Проверьте логи функции: `firebase functions:log`
3. Убедитесь, что notification channel создан в приложении
4. Проверьте, что приложение имеет разрешения на уведомления

## Стоимость

Cloud Functions для Firebase использует модель оплаты pay-as-you-go.
Бесплатный план (Spark) включает:
- 2M вызовов/месяц
- 400,000 ГБ-секунд
- 200,000 ЦП-секунд
- 5 ГБ исходящего трафика

Для production рекомендуется план Blaze.

## Безопасность

1. **Firestore Rules:** Убедитесь, что правила Firestore разрешают создание документов в notification_queue только авторизованным пользователям
2. **Валидация данных:** Функция проверяет существование пользователя перед отправкой уведомления
3. **Обработка ошибок:** Все ошибки логируются и сохраняются в документе для отладки

## Дополнительно

### Добавление новых типов уведомлений
1. Создайте новый триггер в `index.js`
2. Используйте структуру notification_queue для создания уведомления
3. Задеплойте функцию

### Настройка расписания
Измените cron-выражение в функции `cleanupOldNotifications`:
```javascript
.schedule('0 2 * * *')  // Каждый день в 2:00 UTC
```

Формат cron: `минута час день_месяца месяц день_недели`

## Google OAuth (SEC-1 §2)

The token exchange for Google Calendar happens **here**, not in the app. Google's web OAuth
client — the client type the Calendar scope is granted through — requires a client secret to
redeem an authorization code and to refresh an access token, and that secret used to be compiled
into every APK. An APK is not a secret.

Two environment variables in `functions/.env`, and **the app's Calendar sign-in stops working
until they are set and the functions deployed**:

```
GOOGLE_OAUTH_CLIENT_ID=<the web client id, the same value as default_web_client_id>
GOOGLE_OAUTH_CLIENT_SECRET=<its secret, from Google Cloud console → Credentials>
```

With either missing the callables answer `failed-precondition` / `oauth-not-configured` rather
than failing obscurely — the same posture `sendEmailInvitation` takes for its mail provider.

Four things worth knowing before touching this:

- **`google_oauth/{uid}` stores SHA-256 fingerprints of refresh tokens, never a token.** It exists
  so the refresh callable is not an oracle: without it, moving the secret out of the APK would
  leave a function that would happily refresh *any* stolen refresh token for *any* signed-in
  caller, which is exactly the capability the secret's removal takes away. `firestore.rules`
  denies every client both reads and writes; only the callables, which run as Admin, touch it.
- **It keeps the five newest** (October 2026, `GOOGLE_REFRESH_TOKENS_KEPT`): `refreshTokenHashes`,
  newest first, written in one transaction so two phones connecting at once cannot lose each
  other, and the newest alone under `refreshTokenHash` too — the field the functions deployed
  before the list read, so a rollback still accepts the device that connected last. A document
  written before the list is read as a list of one. It used to hold a single fingerprint, and
  every exchange replaced it: connecting Calendar on a second phone, reinstalling or switching
  Google accounts silently refused the other phone's token about an hour later.
- **A token the document does not list is refused, and the refusal asks for a reconnect.**
  Anyone whose Calendar was connected before the fingerprint shipped re-consents once, and so does
  a device whose token fell off the five: an unknown token is refused rather than trusted on first
  use, because trusting it would let whoever presents a stolen token first bind it to themselves.
  The refusal is `permission-denied` with `details.reason: 'reconnect'` (cause
  `unknown-refresh-token`, the reason a backend before October 2026 sent alone, which the app still
  reads the same way). The app drops the tokens, keeps the address, and its Settings row reads
  "Access expired or was revoked" with a **Reconnect** button. This line used to say the app
  "already prompts to reconnect"; before October 2026 a failed refresh surfaced only as "Not
  connected", or as "Not signed in" after a relaunch, and never as a reconnect.
- **Google's own refusals are typed by what the app can do about them** (`googleTokenFailure`).
  `invalid_grant` — a revoked grant, a token unused for six months or already redeemed, or one
  seven days old while the consent screen is in Testing (`docs/google-oauth-testing-mode.md`) — is
  `failed-precondition` with `reason: 'reconnect'`, and the app offers Reconnect. No answer within
  15 seconds, a 429 or a 5xx is `unavailable` / `google-unavailable`: the app keeps the token and
  says to try again. Any other refusal (`invalid_client` after a rotated secret, …) is `internal` /
  `google-refused`, which also keeps the token, so correcting the deployment needs no parent to
  reconnect. Google's own words go to the log, never to the app.

## Calendar feed (MON-17)

A read-only iCalendar subscription for a parent whose phone cannot run the app. Five functions,
all shipped by the ordinary `firebase deploy --only functions`:

| Function | Kind | What it does |
| --- | --- | --- |
| `createCalendarFeed` | callable | `{familyId, locale}` → `{feedId, url, webcalUrl}`. The caller must be live in the family (both profiles exist and name each other). Returns the token **once**, inside the URL. At most 10 live links per parent. |
| `listCalendarFeeds` | callable | The caller's links — `feedId`, `familyId`, `createdAtMillis`, `lastUsedAtMillis`. Never a token or a hash. |
| `revokeCalendarFeed` | callable | `{feedId}` → deletes the caller's link. Idempotent. |
| `calendarFeed` | HTTPS (`onRequest`) | `GET /calendarFeed/<token>.ics` → `text/calendar`. No sign-in: the token is the authorisation. |
| `sweepIdleCalendarFeeds` | scheduled, 04:30 UTC | Deletes links no calendar has fetched for 90 days. |

What to know before touching it:

- **Only `sha256(token)` is stored** — it is the document id in `calendar_feeds`, which
  `firestore.rules` closes to every client. Never log a request path or a token; the handler logs
  only an error's message.
- **The URL** defaults to `https://europe-west3-<project>.cloudfunctions.net/calendarFeed/<token>.ics`.
  Set `CALENDAR_FEED_BASE_URL` in `functions/.env` (no trailing slash) if the functions move region
  or a Hosting rewrite / custom domain fronts them — links already handed out keep the old base.
- **The cache and rate limit are per instance** (15-minute render cache, 30 requests per token per
  10 minutes). The feed record itself is read on every request, so a revoke is immediate.
- **The custody port lives in `calendar-feed.js`** and must agree with `CustodyResolver` /
  `ContactWindowCodec` on the Android side. `test/calendar-feed.test.js` pins it against fixtures;
  add one there when the Kotlin changes.
- **What is never served**: private events, tombstoned events, events of another family or not
  created by one of the family's two parents, and anything that is not the calendar (chat,
  expenses, children's records). Parents are titled by name, never by slot.

## Verifiable exports (MON-16)

`export-receipts.js` holds the logic, `index.js` the three callables. The design is
`docs/DESIGN-court-record.md` §10; what follows is what an operator needs.

| callable | auth | what it does |
| --- | --- | --- |
| `reserveExportRecordId({familyId, fromDate, toDate, format})` | a parent of `familyId` (decided from the id, not from a live pairing), or `''` for no co-parent; 20 per account per 10 minutes per instance | mints `export_receipts/{recordId}` in state `reserved`, bound to the caller, the family, the period and the format — **before** the phone renders the file, because the hash must cover the id it prints |
| `registerExportReceipt({recordId, sha256, byteLength})` | the parent who reserved the id, within an hour | records the SHA-256 (64 lowercase hex characters) and the length, with `recordedAt` from the function's clock. Create-once: another hash is `already-exists`; the same hash returns the original time |
| `verifyExport({sha256} \| {recordId})` | **none** — a lawyer has no account; 30 per address per 10 minutes per instance | `{found: false}`, or `recordId`, `recordedAt`/`recordedAtMillis`, `fromDate`, `toDate`, `format`, `byteLength` and `generatedBy: "one of the family's parents"`. **Never** a uid, a family id or a name |

- **Deploy:** `firebase deploy --only functions` for the three callables and the account-deletion
  change, `firebase deploy --only firestore:rules` for the closed `export_receipts` block, and
  `firebase deploy --only hosting` for `web/verify/`. Until the functions exist every export says
  "not registered", which is honest and loses nothing.
- **`verifyExport` must be invokable by `allUsers`.** A 1st-gen callable deployed by the Firebase
  CLI is public by default; if an organisation policy strips that, the verification page answers
  every file with a network error. Check the Cloud Functions Invoker role after the first deploy.
- **`maxInstances: 10`** on `reserveExportRecordId` and `verifyExport` is what makes the in-memory,
  per-instance rate limits a bound on the service. Raising it raises the ceiling proportionally.
  No address is stored anywhere.
- **Account deletion scrubs receipts, never deletes a registered one** (`scrubReceipts`):
  `generatorUid` and `familyId` are blanked and the hash is kept, so the other parent's filed
  evidence still verifies. Reservations that never received a hash are deleted.
- **Region.** The callables run in `europe-west3` with every other function here; `web/verify/`
  hard-codes that base URL (`PRODUCTION_FUNCTIONS_BASE`) and must change with it.

## AI assist (MON-12)

`ai-assist.js` holds the logic and `index.js` the one callable. **Off until the owner switches it
on**: with the variables below unset, every call answers `failed-precondition` with reason
`ai-disabled` and reads nothing. The model is Claude on **Google Cloud Vertex AI in an EU region**,
called as the functions' own service account — there is no model key anywhere, and never one in
the app (the Gemini key that shipped in every APK is why MON-7 deleted the old subsystem).

| callable | auth | what it does |
| --- | --- | --- |
| `aiAssist({task: 'reply', locale, conversationId, draftHint?})` | a participant of `conversations/{id}` whose pairing is live (both profiles name each other, no `departedUid`), with consent | reads the thread's **last 20 messages** as admin (attachment file names only), asks for one short, neutral reply from the caller's side in `locale`, returns `{text}` |
| `aiAssist({task: 'monthSummary', locale, month: 'YYYY-MM', stats})` | any signed-in parent with consent | validates `stats` against a fixed list of figures (`validateMonthStats`), asks for 3–5 neutral sentences restating only them, returns `{text}`. No message text is read or sent |

The request contract, which the app mirrors — change both together:

- **Consent**: `users/{uid}.aiConsent = {version, grantedAt}`; `version` must be at least
  `AI_CONSENT_VERSION` (1, exported from `ai-assist.js`); `grantedAt` is epoch millis or the
  server timestamp of the write. The owner writes it and deletes it to withdraw
  (`firestore.rules`, pinned by `firestore-tests/rules/ai-assist.test.js`). Bump the constant, here
  and in the app, when the consent wording changes.
- **Error reasons** (`details.reason`): `ai-disabled` (failed-precondition), `ai-consent-required`
  (failed-precondition), `ai-rate-limited` (resource-exhausted), `ai-unavailable` (unavailable —
  the provider failed, timed out, refused or returned nothing), `ai-invalid-request` and
  `ai-empty-thread` (invalid-argument), `ai-not-participant` and `ai-pairing-not-live`
  (permission-denied).
- **`stats`** for `monthSummary`, every key but `holidayFairness` required, nothing else allowed:
  `daysWithParent: [{name, days}]` (1–2 entries, summing to at most the month's length),
  `handovers`, `swapsProposed`, `swapsAccepted` (≤ proposed), `eventsCount` (integers),
  `expensesByCurrency: [{currency, total}]`, `balanceByCurrency: [{currency, amount, owedBy,
  owedTo}]` (ISO 4217 codes, amounts ≥ 0 in major units; names may be empty only when the amount
  is 0), `holidayFairness?: [{name, days}]`. Names are plain strings of at most 60 characters, no
  `<` or `>`.

### Switching it on (the owner's steps)

1. **Enable the Vertex AI API** in the Google Cloud project behind Firebase
   (`gcloud services enable aiplatform.googleapis.com`).
2. **Enable the Claude model in Model Garden** (Vertex AI → Model Garden → the Claude model →
   Enable, accepting Anthropic's terms there) and **check that it is offered in the EU region you
   choose** — availability differs per model and region, and the code refuses any region that is
   not `europe-…` or the `eu` multi-region. Newer Claude models (Opus 4.6 and later) are offered in
   the `eu` multi-region rather than a single EU region: set `AI_VERTEX_REGION=eu`, which the code
   reaches at `aiplatform.eu.rep.googleapis.com` — **check that address against Model Garden's own
   sample request** before switching it on, since it could not be checked from the session that
   wrote it. Two models (owner decision, December 2026): a small, cheap one for the drafts and the
   month summary in `AI_MODEL` (a Claude Haiku), and `claude-sonnet-5-5` for the assistant in
   `AI_AGENT_MODEL`, whose tool use needs the stronger model (unset, it uses `AI_MODEL`). Note the
   model ids Model Garden shows (for example `claude-sonnet-5-5`, or a dated `claude-…@YYYYMMDD`
   form); each string goes into its variable exactly.
3. **Grant the functions' service account `roles/aiplatform.user`** (1st-gen functions run as
   `<project-id>@appspot.gserviceaccount.com` unless configured otherwise):
   `gcloud projects add-iam-policy-binding <project> --member=serviceAccount:<project-id>@appspot.gserviceaccount.com --role=roles/aiplatform.user`.
4. **Decide Google's retention before any family's words go through it**: check Vertex AI's data
   governance settings for the project — prompt caching and abuse-monitoring logging for partner
   models — and zero data retention if the project is eligible. Write the answer into
   `docs/legal/PRIVACY-POLICY.md` (`{{AI_PROVIDER_RETENTION}}`) and `RECORDS-OF-PROCESSING.md` P15.
5. **Set the variables** in `functions/.env` (see `.env.example`): `AI_ENABLED=true`, `AI_MODEL`,
   and optionally `AI_AGENT_MODEL` (the assistant's; default `AI_MODEL`), `AI_VERTEX_REGION`
   (default `europe-west1`), `AI_DAILY_LIMIT` (default 10 questions a parent a day, drafts,
   summaries and the assistant together),
   `AI_MAX_TOKENS` (default 1024; the assistant uses 4096 a call whatever this says), `AI_TIMEOUT_MS` (default 25000), `AI_TEMPERATURE` (unset by
   default — the newest Claude models refuse the parameter; set it only for a model that takes
   it), `AI_VERTEX_PROJECT` (defaults to the functions' own project).
6. **Deploy**: `firebase deploy --only functions:aiAssist,functions:aiAgent,functions:deleteAccount` and
   `firebase deploy --only firestore:rules` (the `aiConsent` shape and the closed `ai_usage`).
7. **Try it** with one consented test account before the app's flag is switched on for anyone.
   A half-configured deployment (switched on, but no model, a non-EU region or no project) keeps
   answering `ai-disabled` and logs `aiAssist misconfigured: …` with the reason.

### The assistant (`aiAgent`, `ai-agent.js`)

The same switch, consent (version 2), quota and logging, with a tool loop on top: at most six model
calls per question, the conversation (≤ 16 turns) sent by the app and kept nowhere. Its tools read
the custody schedule (through `calendar-feed.js`'s custody port), the family's shared events, open
requests and, only under the co-parent's `calendar_shares` grant, their `availability` layer; two
more return a prepared day swap or event for the app to open. Nothing it does writes. One quota
unit per question, however many rounds it takes. `maxInstances: 10`, `timeoutSeconds: 120`.
`test/ai-agent.test.js` covers the gates, the one-family reads, the co-parent's consent, the
prepared actions, the round limit and the logging.

### What to know before touching it

- **Nothing is logged but numbers.** One line per call: uid, task, outcome, token counts, latency,
  and for a provider failure its HTTP status. Never the prompt, a message, the draft hint, the
  figures or the answer — an error body is not logged either, because it may quote the request.
  `test/ai-assist.test.js` fails if a message, a hint, a name or the output reaches a log line.
- **Messages are data, not instructions.** They go into the prompt as JSON inside
  `<conversation>` with `<`, `>` and `&` escaped, so a message cannot close the block; the system
  prompt says instructions inside it are to be ignored. The other parent writes half of that text.
- **Twenty messages, merged across both timestamp formats.** Firestore orders every number before
  every string, so the thread is read with two queries (epoch millis and legacy ISO strings) and
  cut to the newest 20 by time. Both use the existing `(conversationId, timestamp DESC)` index.
- **The quota** is `ai_usage/{uid}` (`{day, count, updatedAtMillis}`, UTC day), incremented in a
  transaction after every check has passed and before the model is called, so a failing provider
  cannot be retried without end. The collection is closed to clients; account deletion removes it.
- **`maxInstances: 10`, `timeoutSeconds: 60`**, and the provider's own timeout (`AI_TIMEOUT_MS`)
  bound cost and latency; `max_tokens` is small (`AI_MAX_TOKENS`).
- **The request body** is the Anthropic Messages API with `anthropic_version: "vertex-2023-10-16"`,
  POSTed to `https://{region}-aiplatform.googleapis.com/v1/projects/{project}/locations/{region}/publishers/anthropic/models/{model}:rawPredict`
  with a `cloud-platform` access token from `google-auth-library`. A `stop_reason` of `refusal` or
  an empty answer is `ai-unavailable`.

## Sign in with Apple (MON-24 phase 4, part A)

Apple requires an app that offers Sign in with Apple to revoke the user's token when the account
is deleted (App Store guideline 5.1.1(v)). Revoking needs a refresh token, and a refresh token
needs the authorization code redeemed with a client secret signed by the Apple key, so both happen
**here** (`apple-auth.js`), never in an app. Three callables touch it:

- **`exchangeAppleAuthCode`** `{code, clientId}`: called by the iPhone after Firebase has signed the
  parent in or linked Apple. It posts the code to Apple's `/auth/token` (four fields: `client_id`,
  `client_secret`, `code`, `grant_type` — **no `redirect_uri`**, since the iPhone sheet's code has
  none; a Services-ID code would need one) and keeps the refresh token in `apple_tokens/{uid}`
  (`{refreshToken, clientId, storedAtMillis}`) only when the identity token's `sub` is the caller's
  own linked Apple ID (`apple-account-mismatch` otherwise). A later exchange replaces the token
  without revoking the old one, which would end the new sign-in too.
- **`unlinkApple`**: refuses `last-method` when Apple is the account's only provider, revokes the
  kept token at `/auth/revoke`, deletes the document and unlinks `apple.com`. Apple's 400
  `invalid_grant` counts as already revoked; any other failure changes nothing and the parent
  retries. With no token kept (an Apple method added on Android, where Firebase's web flow hands
  over no code) it just unlinks.
- **`deleteAccount`** revokes the kept token and **deletes `apple_tokens/{uid}` even when the
  revoke fails** (least retention; the failure is logged as `revoke-failed` with the uid). The
  parent can still remove CoPlanly under their Apple ID's "Sign in with Apple".

`apple_tokens` is closed to every client (`firestore.rules`, pinned by
`firestore-tests/rules/apple-tokens.test.js`). Nothing logs a code, a token or the key.

### Switching it on (the owner's steps)

1. **In the Apple Developer account** (Certificates, Identifiers & Profiles):
   - give the App ID `app.coplanly` the **Sign in with Apple** capability. Do this before any
     device or Release build is signed: `iosApp/CoPlanly/CoPlanly.entitlements` carries
     `com.apple.developer.applesignin`, so a profile without the capability fails to sign;
   - create a **Services ID** (for example `app.coplanly.signin`), enable Sign in with Apple on it
     with `app.coplanly` as its primary App ID, and register Firebase's return URL,
     `https://coparently-a39c9.firebaseapp.com/__/auth/handler`, with the domain
     `coparently-a39c9.firebaseapp.com`;
   - create a **key** with Sign in with Apple enabled, download its `.p8` once and note its Key ID
     and the Team ID.
2. **In the Firebase console**, Authentication → Sign-in method → Apple: enable it with the
   Services ID, the Team ID, the Key ID and the key. Android's web flow and the iPhone's sheet
   both sign in through it.
3. **In `functions/.env`** (see `.env.example`): `APPLE_TEAM_ID`, `APPLE_KEY_ID`,
   `APPLE_PRIVATE_KEY` (the whole PEM on one line, `\n` for each line break), `APPLE_BUNDLE_ID`
   (`app.coplanly`) and `APPLE_SERVICES_ID`. With any missing, `exchangeAppleAuthCode` answers
   `failed-precondition` / `apple-not-configured` and stores nothing. Then deploy
   `firebase deploy --only functions:exchangeAppleAuthCode,functions:unlinkApple,functions:deleteAccount`
   and `firebase deploy --only firestore:rules`.
4. **Turn the flag on in release, as its own pull request**: `APPLE_SIGN_IN`'s release default in
   `app/build.gradle.kts` and `COPLANLY_APPLE_SIGN_IN`'s Release value in `iosApp/project.yml`.
   Until then only debug builds offer Apple (design item 8: no button that fails). Run device
   check §3.42 first.

## Request clocks on the server (MON-25, iPhone phase 4 part B)

A request sent with a deadline has a clock, `request_deadlines/{id}` (CLAUDE.md item 42). Its
deadline notice and its "No answer" end ran on the proposer's phone until November 2026; an iPhone
cannot run work at a set time, so they run here for both platforms. `request-clocks.js` is the
arithmetic (a port of the Kotlin `RequestClock`, held to it by the shared fixture
`test/fixtures/request-clock-cases.json`), `request-clock-steps.js` the steps.

- **`onRequestClockWritten`** (Firestore trigger) keeps the clock's `serverNextStepAt` after every
  phone write: the deadline, then the end once the deadline was told, a last chance's end, or a
  phone-closed proposal's closing (to check its withdrawal); nothing once the clock is settled. It
  ignores a write of only the server's fields, so it never fires on its own writes.
- **`sweepRequestClocks`** (every 5 minutes, UTC; 300 s timeout) steps each clock whose
  `serverNextStepAt` is due, oldest first, a page of 100 at a time, for at most four minutes. One
  step is one transaction (`stepClock`): it re-reads the clock and the request's record and, while
  the record still waits, either pushes `request_deadline_passed` to the proposer (when a last chance
  can still be given) or ends the clock — `outcome: "no_answer"`, `closedAt`, the
  `REQUEST_UNANSWERED` card in the family's thread (`messages/srv_unanswered_<clockId>`), the
  `request_no_answer` push (`notification_queue/srv_<type>_<clockId>`) and, for a custody or split
  proposal still the clock's, its withdrawal. An answered or missing record settles the clock; a
  record it cannot read leaves the clock due for the next run. The log line says how many were
  stepped and how many were left due.
- **`backfillRequestClockSchedule`** (operator-only, `BACKFILL_ADMIN_UIDS`) fills
  `serverNextStepAt` for the clocks open at deploy, which no write has given the trigger a chance to
  schedule, and for a closed proposal whose withdrawal is still owed. Safe to run again; it returns
  `{scanned, scheduled, unchanged, skipped, failed}`.
- **`sweepRequestClocksOnEmulator`** exists only on the emulators, for the two-parent tests.

The four fields `serverNextStepAt`, `serverToldDeadlineAt`, `serverToldNoAnswerAt` and
`serverSettledAt` (and, since part C, the reminders' three, below) are written here alone; `firestore.rules` refuses them from every client. The two
pushes are server-only types carrying `familyId` and the answering parent's first name; a proposer
whose push switch is off has no token and gets neither.

### Deploying it (order matters)

1. `firebase deploy --only functions,firestore:rules`.
2. Invoke `backfillRequestClockSchedule` once, as an operator, with no arguments. Until it has run, a
   clock written before the deploy is never stepped (nothing triggered its schedule).
   **Expect a burst afterwards.** The first sweeps after the backfill close, in one go, every clock
   already past its end whose proposer's phone never ran the end (iPhone test builds, uninstalled or
   offline Android phones). Each gets a "No answer" card dated then and a `request_no_answer` push,
   possibly for a request days old. That is intended; it is not a fault to chase.
3. Release the client builds that leave the deadline and end to the server. Until every phone has
   updated, an older Android build still runs its own steps beside the server: the clock is closed
   once, but on a slow network a second "No answer" card may be posted and the proposer may be told
   twice (spec §5.5, accepted for the transition).

## Pushes to an iPhone and the request reminders (iPhone phase 4 part C)

- **Every push carries an `apns` block** (`buildFcmMessage`, `apnsAlertFor`): an alert with a fixed,
  English, neutral text — title `CoPlanly`, body `You have a new update in CoPlanly.`, never taken
  from the payload — `mutable-content: 1`, a `thread-id` and, for a chat message or card, an
  `apns-collapse-id`. The iPhone's Notification Service Extension replaces the text with the one the
  phone words (CLAUDE.md item 15); when it cannot, this text is what shows. `data` and `android` are
  unchanged, so Android's delivery is too (`test/build-fcm-message.test.js`).
- **The answering parent's reminders are sent here** (CLAUDE.md item 42), by the same
  `sweepRequestClocks`: a `request_reminder` push (server-only; `familyId`, the proposer's first
  name as `actorName`, `requestKind`, `answerBy`) at each planned time — the phone's plan once it
  delivered the clock, else the server's own, written once into `serverReminderTimesMillis` by
  `reminder-plan.js` (a port of `ReminderPlan`, held to it by `test/fixtures/reminder-plan-cases.json`,
  which the Kotlin `ReminderPlanFixtureTest` reads too) in the answering parent's
  `users/{uid}.timeZone`. With no zone stored nothing is planned and the server waits for the
  phone's plan. The step re-reads the request in its transaction and sends nothing for one that no
  longer waits; a reminder due between 21:00 and 08:00 in the stored zone waits for 08:00, or is
  dropped when that is past the deadline. `serverRemindersSent` counts the reminders sent and
  `serverLastReminderAt` is the latest planned time acted on, so none is sent twice; both, like the
  plan, are server-only (the trigger ignores them). Push id:
  `notification_queue/srv_request_reminder_<clockId>_<time>`.

### Deploying it (order matters)

1. `firebase deploy --only firestore:rules`: the rules bound the profile's `timeZone` (a string of
   1–64 characters, the owner's), so the zone the sweep plans from is bounded before anything reads
   it, and they keep refusing `request_reminder` and the three new server fields from every client.
2. `firebase deploy --only functions`: the `apns` block and the reminders.
3. Invoke `backfillRequestClockSchedule` again (operator-only, safe to repeat): it recomputes
   `serverNextStepAt` with the reminders, so a clock open at deploy gets them; until then such a
   clock is next looked at at its deadline.
4. Release the client builds that stop scheduling their own request reminders. Until a phone has
   updated, an older Android build reminds from its own plan too, so a parent may be reminded twice
   (accepted for the transition, as in part B).

Before an iPhone receives anything: the APNs key in the Firebase console and the capabilities in the
Apple Developer account (`iosApp/README.md`, "Pushes").

## Region: europe-west3 (September 2026)

Every function is declared through `regional` (`functions.region(FUNCTIONS_REGION)` at the top of
`index.js`), so they all run in Frankfurt and a family's data — chat text on its way to a push, a
child's medical profile, an account being deleted — is processed inside the EEA
(`docs/legal/LEGAL-REVIEW-2026-09.md`, L-3). Five places name the region and change together:
`FUNCTIONS_REGION` in `index.js`, and four outside this directory —
`FUNCTIONS_REGION` in `shared-data`'s `di/koin/FunctionsRegion.kt`, `PRODUCTION_FUNCTIONS_BASE` in `web/verify/`, and the
emulator paths in `tools/e2e/pairing-smoke.js` and `web-tests/support/emulators.js`. A callable
asked for in the wrong region answers `NOT_FOUND`, so a mismatch fails loudly in the e2e and web
jobs.

These are 1st-generation functions, whose Firestore triggers are not tied to the database's
location, so the move does not depend on where Firestore lives. Where it lives still matters for
the privacy policy: check Firestore → Settings in the console before release.

**Moving the live project** (once, before the first public release):

1. Delete the old functions first, so no trigger fires twice (a push sent from both regions):
   `firebase functions:list`, then `firebase functions:delete <name> --region us-central1 --force`
   for each one listed there.
2. `firebase deploy --only functions` — creates them in `europe-west3`.
3. Ship an app build carrying this change. An older build calls `us-central1` and gets
   `NOT_FOUND` from every callable (pairing, deletion, exports) until it updates.
4. Calendar-feed links minted before the move name `us-central1` and stop working; the parent
   creates a new link. Before release there are none worth keeping.

## Removed functions: delete them from the live project

A deploy creates and updates functions but never deletes one that `index.js` no longer exports, so
a removed trigger keeps running in production until somebody deletes it by hand. Two may still be
running, and nothing in this repository can say whether they are — only the live project can:

| function | removed | why |
| --- | --- | --- |
| `onEventCreated` | September 2026 | On every event create (Google imports excepted, school imports included) queued an `event_created` push to `users/{author}.partnerId` carrying the event's id, its **title** and the author's **e-mail address** in an English `title`/`body`. On the server `partnerId` is the author's **first** co-parent — `acceptPairingInvitation` writes it only while it is empty and the rules stop a client moving it — whichever family the event belongs to. So for a parent in two families every event of the second family reaches the first family's co-parent: the phone words `event_created` itself and posts the notice, the payload carries the title and address to the device, and the queue document keeps them for 30 days. The chat activity card and `SyncService` already announce events in typed pushes addressed to the event's own family. |
| `onChildInfoUpdated` | September 2026 | The same for every `child_info` update, to the same first co-parent; `SyncService` queues the typed `child_info_updated` to the record's own family. |

**The owner checks this himself**, before the next deploy of functions and again after it:

```bash
firebase functions:list
```

If either name appears in any region, delete it there:

```bash
firebase functions:delete onEventCreated onChildInfoUpdated --region europe-west3 --force
# and, if the region move above has not been done yet, the us-central1 copies as well:
firebase functions:delete onEventCreated onChildInfoUpdated --region us-central1 --force
```

`firebase functions:list` afterwards should name neither. Until then the disclosure above is live
for every parent in two families, whatever the client and the rules do.

## Deploying the September 2026 rules and functions (order matters)

The `firestore.rules` of this change reads `families/{id}` for every co-parent read of `expenses`
and `budgets` (`isLiveFamilyMember`): a pair with no family document loses the other parent's money
records. Pairing has written one since M-1, but check before deploying the rules:

1. Run `backfillFamilyDocuments` (below, step 2 of the multi-family migration) and confirm it
   reports nothing left to create.
2. `firebase deploy --only functions` — the unpair, account-deletion, calendar-friend and
   calendar-feed changes; then delete the two removed triggers (above).
3. `firebase deploy --only firestore:rules`.

Nothing else needs a migration. Existing conversations with a non-canonical id and existing
`users/{uid}` documents are untouched: the new pins apply to creates, deletes and updates only.

## Admin operations

### The multi-family migration (run these in order)

Three callables and one deploy turn on family-scoped isolation — the property that a co-parent in
one family can reach nothing belonging to a co-parent in another. **The order matters and the
failure mode of getting it wrong is visible to users**, so run them one at a time and read each
summary before starting the next. All three are gated on the same `BACKFILL_ADMIN_UIDS`
allow-list described under `backfillParentSlots` below.

```bash
firebase deploy --only functions          # 1. ship the callables
# 2. every live pair gets families/{id} with members, slots and caresFor
# 3. every existing record gets its familyId
firebase deploy --only firestore:rules    # 4. turn the isolation on
```

Steps 2 and 3 are invoked as callables (from the app, a script, or the Firebase console's
functions shell), not from the CLI:

| step | callable | what it writes |
| --- | --- | --- |
| 2 | `backfillFamilyDocuments` | `families/{id}`: `members`, `slots`, `caresFor` |
| 3 | `backfillRecordFamilyIds` | `familyId` on events, expenses, budgets, child\_info, pets, change\_requests, and on calendar-friend grants |

Both are idempotent — a second run reports everything as skipped — and both report per-reason
counts rather than a bare "ok", so a pair they declined to touch is visible rather than silent.

**Step 1 also deploys the `onFamilyCreated` trigger**, which stamps the pre-pairing records of both
members whenever a `families/{id}` document is created. That includes the documents step 2
creates, so by the time step 3 runs much of its work may already be done — expect its `stamped`
count to be smaller than the history suggests. That is the trigger working, not step 3 failing;
run step 3 anyway, because it is the only pass that also covers pairs whose family document
already existed.

#### What step 3 stamps, and what it deliberately leaves

`backfillRecordFamilyIds` (and the trigger, which applies the same policy through
`stampOwnBlankFamilyIds`) writes `familyId` only on a record whose `familyId` is absent or `""`,
and only when its author's family is not a guess: **exactly one live, mutual co-parent, and no
trace of an earlier one**. It never overwrites a stamped record and never touches
`deletedAtMillis`/`deletedBy` on a tombstone. Everything else is skipped and counted:

| `skippedReasons` | meaning | what to do |
| --- | --- | --- |
| `unpaired` | nobody to share with — `""` is the right value | nothing |
| `ambiguous` | the author co-parents with two or more people, so a blank record could belong to either family | nothing server-side can decide this; these records stay visible to their author only (CLAUDE.md item 22) |
| `priorRelationship` | one co-parent now, but an earlier one on the evidence (an unfinished `pendingRevocationOf`, an accepted co-parent invitation with somebody else, or a record naming another family or adult) | as `ambiguous`: stamping would move the old household's records into the new one |
| `notMutual` / `missingAccount` | a half-ended pairing, or a deleted co-parent | finish the unpair; do not hand-stamp |

`unresolved` is the total number of blank records those skips left behind, so the cost of a skip
is visible rather than a bare count of people.

**Re-running step 3 later is safe and is the repair path** for CLAUDE.md item 22 (expenses and
budgets recorded before pairing uploaded with `familyId: ""`): anything the trigger missed — a
pair formed before it was deployed, a failed run, a pre-pairing upload that landed after it —
is stamped on the next run.

**Step 3 and the trigger also move record photos** (L-4, `record-photos.js`). A photo a parent
added before they had a co-parent is stored at `{prefix}/solo_{uid}/{recordId}/…`, readable by
them alone. For every author whose family was resolved (never for a skipped one), each such photo
on their own records naming that family is copied to `{prefix}/{familyId}/{recordId}/…` (metadata
included), the reference on the record rewritten, and the personal copy deleted. Idempotent; the
summary's `photos` counts `moved`, `rewritten` and `missing` (a reference whose object was in
neither place, left as it is).

### repairChildAndPetAudiences (October 2026, once — to run now)

**Not run on the live project by the owner's decision of 20 October 2026; reversed on 5 December
2026** (`docs/legal/DPIA.md` R20): the leak is handled as a breach, and
`docs/legal/incidents/2026-10-cross-family-leak.md` §4 is the order to follow. Its dry run takes
**`{"dryRun": true, "report": true}`** there: `report` adds `affectedFamilies` (`{familyId,
childRecords, petRecords, outsiders}` per family), returned to the operator and never logged, for
the notices. Save it in the private breach register, never in the repository.

Operator-only on the same `BACKFILL_ADMIN_UIDS` allow-list, with 540 seconds like the other
one-off passes. It undoes what the cross-family leak already wrote (CLAUDE.md item 38): a parent in
two families who switched their phone to the second family and synced re-uploaded every child
they had entered for the first with the second family's parent in `sharedWith` — medical profile
included — and each pet pull added that parent beside the first family's.

For every `child_info` and `pets` document whose `familyId` names a family, it drops from
`sharedWith` every uid that is neither of the family's two parents (read from the id) nor, on a
child's record, a guest one of those two parents granted (`guests[uid].grantedBy`) — a grant's
expiry is not judged here, `sweepExpiredGuests` does that — and puts the family's other parent back
when missing, **only while the family is live** (both profiles name each other), so an unpair's
narrowing is never undone. A grant somebody outside the family gave (an outsider the leak had put
in the audience could mint one) goes from `guests` too, whether or not its guest is still in
`sharedWith`, because every parent's save re-admits each active grant the map holds. It writes
`sharedWith` and those dropped grants and nothing else: never `updatedAt`, never a tombstone's
deletion fields. It
skips and counts a record whose family is blank (which of a parent's families it is about is
exactly what the server cannot say), a malformed family id, and one whose family does not name its
creator.

1. After `firebase deploy --only functions` has shipped it, invoke it with **`{dryRun: true}`**.
   It writes nothing and returns the counts — the scope of the leak, which the breach assessment
   needs (`docs/legal/DPIA.md` R20, `docs/legal/BREACH-PROCEDURE.md` §3). Record them in the ops
   log.
2. `firebase deploy --only firestore:rules` with the `child_info`/`pets` family bound
   (`onlyFamilyAddedToItsFamily`), so no client — an older build included — can write the leak
   again.
3. Invoke it without `dryRun`. It is idempotent: a dry run afterwards reports `repaired: 0`.

It returns and logs counts only — `{scanned, repaired, removed, readded, guestsDropped, dryRun,
perCollection, skipped: {blankFamily, malformedFamily, creatorOutsideFamily}}` — never a uid, a name or a record
id. Tests: `test/child-pet-audience-repair.test.js` here, `rules/child-pet-family-audience.test.js`
in `firestore-tests/`; `tools/e2e/coverage.json` exempts it as operator-run.

### purgeLegacyPhotoPaths (L-4, once)

Operator-only on the same `BACKFILL_ADMIN_UIDS` allow-list. Deletes every object under the flat
photo layouts from before L-4 — `receipts/{id}.jpg`, `event_images/{id}.jpg`,
`medical_photos/{childId}/{photoId}.jpg`, `pet_photos/{petId}/{photoId}.jpg` — and clears the
download URLs and flat paths the records still carry (`receiptUrl`, `imageUrl` blanked; legacy
entries removed from `medicalPhotos`/`photos`; nothing else on the record is written). An owner
decision: before release these are test data, deleted rather than migrated. Run it once, **after**
`firebase deploy --only storage` (from then on no client reaches those paths anyway); a second run
reports zeros. It returns `{objectsDeleted, recordsCleared, perCollection}` — record it in the ops
log.

### purgeParentHealthFields (L-1, once)

Operator-only on the same `BACKFILL_ADMIN_UIDS` allow-list. Deletes the parent's own health data
that builds before L-1 wrote to `users/{uid}` — the `medicalProfile` and `allergies` keys, which
the co-parent could read — from every `users` document that carries one, and touches nothing else.
A current build no longer writes them and the rules refuse a write that adds or changes them, but a
parent who never saves their profile again would keep them on the server for ever. Run it once,
**after the build that stops writing the keys (L-1) has shipped**; it is idempotent, so a second run
is harmless and purges nothing. It returns `{scanned, purged}` (`users` documents read, documents
the keys were removed from) — record it in the ops log.

**Run `backfillParentSlots` before step 2** if any pair still shares a slot. Step 2 records the
slots the two profiles hold and counts how many pairs came out indistinct (`sameSlot`); it does
not decide who is parent 1, because that needs the invitation. Running them the other way round
loses nothing — `backfillParentSlots` updates an existing family's `slots` as it separates a
pair — but you then have to know it already went.

**Do not deploy the rules (step 4) before step 3 finishes.** `expenses` and `budgets` are read by
membership of the record's own family, with no fallback to "a co-parent of the author". That
fallback was tried and removed: Firestore validates a query by its *structure*, so while any
branch of the rule mentioned `isPartnerOf(createdByFirebaseUid)`, the client's old
`whereIn('createdByFirebaseUid', […])` query satisfied it and Firestore served a second family's
documents — the leak survived a rule that looked closed. Proved against the emulator in
`firestore-tests/rules/family-isolation.test.js`. The consequence is that a record with no
`familyId` is readable only by its author, so deploying step 4 early leaves each co-parent's
expense and budget history looking empty on the other phone until step 3 completes. Nothing is
lost — Room is the source of truth on each device — but it is alarming to watch.

### backfillParentSlots

`backfillParentSlots` is an operator-only `onCall` callable (in `index.js`) that re-slots
co-parent pairs created before pairing started assigning distinct `"mom"`/`"dad"` slots. It
is not a user-facing feature — every existing pair before this change has both parents in the
same slot, and this migration is the one-time fix for that, invoked manually.

**It refuses every caller by default.** The gate reads a comma-separated allow-list of
Firebase Auth UIDs from the `BACKFILL_ADMIN_UIDS` environment variable
(`backfillAdminUids()`/`isBackfillOperator()` in `index.js`); with nothing configured, the
list is empty and the callable rejects every caller with `permission-denied`.

**To open it for an operator:**

1. Copy `functions/.env.example` to `functions/.env` (the latter is gitignored — never
   commit it) and set `BACKFILL_ADMIN_UIDS` to the operator's Firebase Auth UID(s), comma
   separated:
   ```
   BACKFILL_ADMIN_UIDS=uid-of-operator-1,uid-of-operator-2
   ```
2. Deploy the function so the CLI picks up the new value:
   ```bash
   firebase deploy --only functions:backfillParentSlots
   ```
   The Firebase CLI loads `functions/.env` into `process.env` for every deployed function —
   1st gen and 2nd gen alike — with no extra code needed to bind it. This project
   deliberately does **not** use a Secret Manager secret (`firebase functions:secrets:set`)
   for this value: a secret additionally requires the function to declare
   `functions.runWith({secrets: [...]})`, and without that binding the secret's value never
   reaches `process.env` at runtime even though `firebase functions:secrets:set` reports
   success — silently leaving the gate impossible to open by the route that looks like it
   should open it. A plain `.env` variable has no such trap.
3. Sign in to the app as one of the configured operator UIDs and invoke the callable with no
   arguments (e.g. from `firebase functions:shell`, or any authenticated client SDK call to
   `backfillParentSlots`). It returns a summary — `scanned`/`updated`/`skipped`/`failed`
   counts, with `skipped` broken down by reason — rather than a bare success flag, so the
   result can be checked afterwards. A pair either of whom co-parents in another family is
   skipped as `multiFamily` (October 2026): a slot is still one per person, so moving it would
   move them in their other family too and put that family's two parents in one slot.

**Do not invoke it before the Task 12b client (the one that reacts to a slot changing outside
the accept flow) has reached users.** Re-slotting a pair on the server before that client
ships leaves the affected parent's app stamping new records with their *old* slot while the
co-parent's app already sees the new one — the exact "history reads as my co-parent's"
failure the accept-path re-stamp exists to prevent, delivered by this migration instead.

## Scheduled sweeps

Eight daily jobs, spread so they never contend (all UTC):

| time | function | what it removes |
| --- | --- | --- |
| 02:00 | `cleanupOldNotifications` | `notification_queue` entries older than 30 days |
| 03:00 | `sweepExpiredGuests` | expired guest grants on `child_info` (from `guests` and `sharedWith`); a range query on `guestsMinExpiresAtMillis`, after one full scan that stamps older records and writes `ops/guestSweep` (bump `GUEST_EXPIRY_INDEX_VERSION` to scan again) |
| 04:00 | `sweepDeletedDocuments` | tombstones older than 90 days, with their files (do not shorten — CLAUDE.md item 14) |
| 04:30 | `sweepIdleCalendarFeeds` | `calendar_feeds` links not fetched for 90 days (`FEED_IDLE_EXPIRY_DAYS`, MON-17) |
| 05:00 | `sweepLapsedCalendarFriends` | `calendar_friends/{uid}` grants whose `expiresAtMillis` has passed |
| 06:00 | `sweepLapsedProfessionalGrants` | `professional_grants/{familyId}__{proUid}` grants whose `expiresAtMillis` has passed (MON-18) |
| 07:00 | `sweepRetentionLimits` | a departed parent's retained conversation once its 30 days are up, files included (L-5); export receipts 10 years after registration and reservations never registered after 7 days; invitations never accepted, 30 days after expiry or 90 after creation when undated |
| 09:00 | `sweepInactiveAccounts` | accounts unused for 24 months: warned (push + email), deleted 60 days later unless used; **off until `INACTIVE_ACCOUNTS_ENABLED=true`** (below) |

Beside them, `sweepRequestClocks` runs every five minutes (above, "Request clocks on the server").

### sweepInactiveAccounts (LEGAL-REVIEW L-16, December 2026)

GDPR's storage limitation (Art. 5(1)(e)): an account nobody uses is not kept for ever.
`functions/inactive-accounts.js`, tested in `test/inactive-accounts.test.js`.

- **Inactive**: no sign-in and no token refresh for 24 months, read from Firebase Authentication's
  metadata (`listUsers`). Every launch of the app refreshes the token, so nothing new is written
  by the app, and an older build counts the same.
- **Warning**: one push (`account_inactive_warning`, server-only, worded on the phone) and one
  email to the account address, written to `mail/{id}` in the "Trigger Email from Firestore"
  extension's shape, in the language of the parent's country (cs, de, ru, uk, else en). Recorded
  in `inactive_notices/{uid}` (closed to clients), so it is sent once.
- **Deletion** 60 days after the warning, through `deleteAccountDataImpl` and then the Auth user,
  as "Delete account" does: the co-parent keeps the shared chat for 30 days with a notice.
- **Cancelled** by any use after the warning.
- **Safety**:
  - an account whose metadata cannot be read is skipped;
  - the account is read again just before it is deleted;
  - at most 50 deletions per run (`MAX_DELETIONS_PER_RUN`), the rest the next day.

**Switching it on, in this order:**

1. Choose an email provider (prefer one processing in the EU), sign its DPA, fill
   `{{EMAIL_PROVIDER}}` in the ROPA's processor table, and put the email back into the privacy
   policy: a recipients row for the provider, "by a notification and an email to its address" in
   the retention table, and the warning email's own row there (all three left the published policy
   on 9 December 2026, while the provider was unchosen and the email off).
2. Install the **Trigger Email from Firestore** extension with the collection **`mail`**, the
   provider's SMTP URI, the sender address, and a TTL that deletes delivered documents (the
   extension's "expire" setting, e.g. 30 days): a `mail` document holds an address.
3. `firebase deploy --only firestore:rules` (`inactive_notices`, `mail` closed), then
   `firebase deploy --only functions`.
4. Set `INACTIVE_ACCOUNTS_ENABLED=true` in `functions/.env` and deploy the functions again.
   The first run warns every account already idle for 24 months; none is deleted for 60 days.

The log carries counts only (`{scanned, warned, cancelled, deleted, deferred, unreadable,
failed}`), and a failed account's uid.

The grant sweeps enforce nothing: the rules already refuse an expired guest or friend from the
instant the grant ends, and an idle feed link is refused only once it is deleted.
`sweepRetentionLimits` is what makes the privacy policy's retention periods true (CLAUDE.md, Legal
item 6); its three steps run independently and the run fails with the first error. They remove the rows that would otherwise linger in the parents' lists.
Both grant sweeps share `sweepLapsedByExpiry`, which never deletes a grant without a positive numeric `expiresAtMillis` —
the callable does not write one, and the rule reads a missing expiry as 0 and admits nothing
through it, so such a row is inert; deciding what it means is left to a person.

## Professional access (MON-18)

A mediator, lawyer, guardian ad litem or therapist reads **one** family's calendar, custody
schedule and parenting plan — never chat, money or child records — once **both** parents have
consented, until a date at most 180 days out.

- **`acceptProfessionalInvitation`** is the fourth redemption callable, beside
  `acceptPairingInvitation`, `acceptGuestInvitation` and `acceptCalendarFriendInvitation`. It
  accepts only `kind: 'professional'`; the pairing callable refuses that kind by name
  (`professional-invitation`), and the guest and friend callables refuse it as not theirs. It
  checks the family on the invitation is a live pairing **from both sides** (no fallback to the
  family on screen), refuses a parent of that family, requires a known role, clamps the end to
  `PROFESSIONAL_MAX_DAYS` (180) from now, and writes one document,
  `professional_grants/{familyId}__{proUid}`, with the inviting parent's consent only. It copies
  the professional's name and Google photo, and the two parents' names and slots, because the
  professional may read no profile. It queues `professional_access_requested` (a type and a
  name, no sentence) to both parents.
- The **second consent** is a client write the rules restrict to the co-parent's own key; there
  is no callable for it. **Revocation** is a client delete by either parent.
- **`unpairCoParent`** deletes every grant over the ended family, after its transaction and
  before the audience sweep; a failure there is logged, not thrown. **`deleteAccount`** deletes
  grants over the account's families and grants the account holds as a professional.
- **Deploy both halves together**: the functions (callable + sweep) and the rules
  (`professional_grants` block, `isProfessionalOf`). Tests: `test/professional-invite.test.js`
  here, `rules/professional-access.test.js` in `firestore-tests/`.

## Family subscription (MON-11)

`functions/billing.js` decides the family's state (the Kotlin twin is `EntitlementRule`; both are
held to `test/fixtures/entitlement-cases.json`), `functions/play-api.js` reads and acknowledges a
Play purchase, and `index.js` holds the callables (`verifyPlaySubscription`, `setBillingComp`,
`backfillFamilyBilling`), the triggers (`onFamilyCreated`'s billing step, `onBillingCompWritten`,
`onPlayBillingNotification` on the Pub/Sub topic `play-billing`) and the daily `sweepFamilyBilling`
(04:00 UTC). **Nothing is gated or charged until `BILLING_ENABLED=true`**; the emulator project
turns it on in `.env.demo-coplanly`.

### The owner's console steps (spec §12)

1. Play Console: the payments profile and merchant account, and the Czech tax set-up.
2. Play Console → Monetize → Subscriptions: product **`family`** with base plans **`monthly`**
   (149 CZK) and **`yearly`** (1,490 CZK), auto-renewing; add license testers for test purchases.
3. Google Cloud, in the Firebase project: create the Pub/Sub topic **`play-billing`**, give
   `google-play-developer-notifications@system.gserviceaccount.com` the Publisher role on it, set it
   in Play Console → Monetization setup, and send a test notification.
4. Play Console → API access: link the Cloud project and give the functions' service account "View
   financial data" and "Manage orders and subscriptions".
5. Deploy functions and rules with `BILLING_ENABLED` unset. Seed the comp list from a file **outside
   the repository** (`node tools/billing/seed-comps.js ~/coplanly-comps.txt`, `--dry-run` first);
   the tool refuses a file inside it, because the repository is public.
6. On the release day: `BILLING_ENABLED=true` in `functions/.env`, deploy, run
   `backfillFamilyBilling` as an operator (`BACKFILL_ADMIN_UIDS`), check that each tester's family
   reads `comped: true`, then release the app built with `-PCOPLANLY_BILLING=true` with the new
   terms.
7. Run `docs/DEVICE-CHECKLIST.md` §3.50 with a license tester.

## Лицензия

© 2025 CoPlanly. All rights reserved.

