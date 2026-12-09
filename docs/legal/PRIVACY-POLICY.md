# CoPlanly — Privacy Policy

> **DRAFT, not yet published.** Reviewed against the GDPR, the Czech implementing act and the
> code in `LEGAL-REVIEW-2026-09.md` (September 2026), which also lists what blocks publication.
> It still needs the company's Czech counsel to sign it off — this app processes **a child's
> health data** (GDPR Art. 9) — and every `{{PLACEHOLDER}}` filled in.
>
> Written from the actual data model — the Firestore collections, the Storage buckets and the
> third parties the code really talks to — rather than from a template. If the code changes,
> this changes with it. See `docs/legal/DATA-SAFETY.md` for the same facts in the shape the
> Play Console asks for.
>
> ### Owner must fill
>
> Everything else in this document was filled from the code (September 2026) and the controller from
> the commercial register (Alamar P.M., s.r.o., December 2026). These are the
> facts only the owner can supply; each is a `{{PLACEHOLDER}}` in the text below.
>
> | Placeholder | What goes in |
> | --- | --- |
> | `{{DATE}}` (twice) | The publication date, and the date the policy takes effect |
> | `{{EMAIL_PROVIDER}}` | The service the "Trigger Email from Firestore" extension sends through (SendGrid, Mailgun or another SMTP provider), its company and where it processes, once the owner has chosen it — see `functions/README.md`, "sweepInactiveAccounts". Its DPA goes in the ROPA's processor table |
> | `{{AI_VERTEX_REGION}}` | The Vertex AI region the writing help runs in (`AI_VERTEX_REGION` in `functions/.env`, an EU region such as `europe-west1`) — see "Writing help (AI)". Remove the section instead if the feature is not offered at publication |
> | `{{AI_PROVIDER_RETENTION}}` | What Google keeps of a writing-help request on its side (prompt caching, abuse monitoring) under the project's Vertex AI settings, once the owner has checked and configured them — see `functions/README.md`, "AI assist" |
>
> The controller is a Czech *s.r.o.* (owner decision, September 2026). No DPO is appointed at
> launch; the reasoning is `LEGAL-REVIEW-2026-09.md` L-14. Every section below was reviewed there.
>
> Delete this whole box before publishing; `tools/wrap-legal-page.js` keeps a draft banner on
> the page until the last placeholder is gone.

**Last updated:** {{DATE}}
**Effective:** {{DATE}}

## Who we are

CoPlanly ("the app") is operated by Alamar P.M., s.r.o., Jaurisova 515/4, Michle, 140 00 Praha 4, Czech Republic
(IČO 28391845, registered in the commercial register kept by the Municipal Court in Prague, file C 138282). We are the **data controller** for the personal data described here.

Contact for any privacy question, including the rights listed below: coplanly@gmail.com.

We have not appointed a Data Protection Officer; the privacy contact above is read by a named
person at the company, who handles every request.

## What CoPlanly is for

CoPlanly is a shared calendar for parents raising a child in two homes. Two parents each hold
an account, link them to one another, and share a custody schedule, events, expenses, records
about their child, and a private message thread.

That shape has a consequence worth stating plainly, because it is unusual: **most of what you
enter is deliberately visible to your co-parent.** Sharing is the product, not a side effect.
Where something is *not* shared, we say so below.

## What we collect, and why

### Your account

- Email address and display name; a profile photo if you sign in with Google. If you sign in with
  Apple, Apple gives us an email address — your own, or a private relay address Apple forwards to
  you if you chose "Hide My Email" — and, only the first time and only if you share it, your name.
- Which ways you sign in (email and password, Google, Apple), as Firebase Authentication records
  them. You can add or remove one in Settings → Account → Sign-in methods; the last one cannot be
  removed. Adding a way that already belongs to another CoPlanly account adds nothing, and the app
  never tells you anything about that other account.
- Optionally, your date of birth and phone number.
- An authentication identifier from Firebase Authentication.
- Which parent slot you occupy in your family, and who your linked co-parent is.
- Your country and, where it matters for holidays, your region.
- **Your phone's time zone** (a name such as "Europe/Prague"), which the app saves with your
  profile when you open it. Our server uses it for one thing: to time the reminders about a
  request you have not answered yet so that none comes at night on your clock (see "When a
  request is to be answered by"). Your co-parent can read it, as they read the rest of your
  profile. It is replaced when you open the app in another zone, and deleted with your account.
- If you agreed to it, when you gave consent to entering health details about your child, and
  to which version of the wording (see below).
- If you agreed to it, when you gave consent to showing your co-parent the names of your events,
  and to which version of the wording (see "Your calendar, shown to your co-parent, only if you
  agree"). Your co-parent can read this record, as they read the rest of your profile.
- How the stickers you receive address you — "dad", "mom" or a neutral "parent" — which the app
  asks once. It is used only to word your stickers (everywhere else the app uses your name), and
  your co-parent can see it.

We do **not** ask for or keep any health information about you, the parent. (Earlier test
versions of the app had an optional medical section on a parent's own profile; it has been
removed and what was entered in it deleted.)

### Signing in with Apple

If you sign in with Apple, or add Apple as a way to sign in, on an **iPhone**, the app sends the
one-time authorisation code Apple gives it to our server (a Google Cloud Function in
`europe-west3`), which exchanges it with Apple for a **refresh token** and keeps that token in a
place no app can read. We keep it for one reason, which Apple requires: so that we can **revoke**
CoPlanly's access to your Apple ID when you remove Apple from your sign-in methods or delete your
account. We do not use it to sign you in or to read anything from Apple. It is kept while Apple is
one of your sign-in methods, and revoked and deleted when you remove Apple or delete your account.
If Apple cannot be reached when you delete your account, the token is deleted anyway; you can then
remove CoPlanly yourself under your Apple ID's settings ("Sign in with Apple"). An Apple sign-in
added **on Android** goes through a web page from Apple and Firebase, which gives the app no such
code, so nothing is kept for it.

**Why:** to give you an account, to show your co-parent who they are linked with, and to
decide what each of you may read. **Legal basis:** performance of our contract with you
(Art. 6(1)(b)). The consent record is kept to show that you gave consent (Art. 7(1)).

### What you enter about your family

- **Calendar events** — titles, times, locations, notes, event types, and optional photos.
  Every saved version of an event you share is kept, with who saved it and when, so the two of
  you can export the history of your calendar. Neither parent can edit or delete a saved
  version; the versions you saved are removed when you delete your account. Private events
  have no saved versions.
- **The custody schedule** — the pattern you agree and any one-off day swaps.
- **Change requests** — a proposed change to an event or a day, with the reason you give, and
  your co-parent's answer.
- **The expense split** — the share of shared expenses each of you pays, a proposal to change it
  (who proposed it and when) and the latest answer. A proposal, its answer and a withdrawal also
  appear as notes in your conversation with your co-parent.
- **When a request is to be answered by.** A change request, a day swap, a custody proposal, a
  proposal to change the expense split and an event that waits for your co-parent's answer can
  carry a deadline you choose. With it we keep,
  next to the request: the deadline and the first moment the request would change something; when
  your co-parent's phone received the request; when they first opened it; the times that phone
  chose to remind them (at most three, none at night), or the times our server chose when that
  phone had not received the request yet, and how many reminders our server has sent; whether
  you gave one last chance, and until when; and whether the request ended with no answer, and
  when. **The parent who
  sent the request sees when the other opened it** — as they see a message's read mark. Opening a
  request notifies nobody. **The reminders are sent by our server** to the parent who has to
  answer, as notifications that name the other parent by first name and the deadline: before
  sending each one it checks that the request still waits, so none comes about a request already
  answered, withdrawn or ended, and none between 21:00 and 08:00 in the time zone their phone
  saved with their profile (above); for an account whose app never saved one, the plan their own
  phone made decides. A reminder counts as sent when our server sends it, since
  a phone cannot report whether it showed one; a reminder to a parent whose phone holds no
  notification token (notifications switched off, or signed out) is neither sent nor counted. **Our server watches the deadline**: it checks the request every
  few minutes, and when the deadline passes without an answer it sends **you, the parent who sent
  it,** a notification, and a second one if the request then ends with no answer, when it also
  closes the request, notes it in your conversation and withdraws a waiting custody or expense
  split proposal. These two notifications name your co-parent by first name and say nothing else
  about the request; they are not sent if you switched notifications off, and your co-parent gets
  none of them. A request sent without a deadline, or from an older version of the app, carries
  none of this.
- **The parenting plan** — each parent's written answers to the plan's questions and which of
  the other parent's answers they marked as agreed. Each of you can change only your own half.
- **Your bank account for settling up (optional)** — an IBAN you type when you ask your co-parent
  to settle a month's expenses. It is stored on your profile, and your co-parent's phone reads it
  to show them a QR payment code for the amount (Czech QR Platba, Slovak PAY by square, or the
  European EPC code). The code is made on their phone and goes to no one else; we send nothing to
  any bank. You can change or remove the IBAN whenever you settle up, and it is deleted with your
  account.
- **Payments between the two of you** — when one of you says they paid a month's settle-up or a
  month's child support, and when the other says the money arrived: the family, the month, the
  currency, the amount, who paid and who was paid, and the two times. Each of you can record only
  your own step, and neither can be changed afterwards. We never see or move the money itself; this
  is what you tell each other. Both steps also appear as notes in your conversation. Kept after
  the two of you unlink, as your family's history, and deleted when either of you deletes their
  account.
- **Child support (optional)** — the monthly amount, its currency, the day of the month, who pays
  and from which month, and a proposal to change it (who proposed it and when). It applies only
  once the other parent accepts it as proposed. A reminder before the day, if the paying parent
  turns it on, is a notification on their own phone; we send nothing for it. Deleted when the two
  of you unlink or either of you deletes their account.
- **Stickers** — a small badge such as "You are a great parent". Your co-parent can send you one
  of a fixed set of phrases (there is no free text). Earlier test builds also gave one for
  answering a request before its deadline; this version gives none, and the ones already given
  stay on your shelf. We store who sent it, to whom, in which family, the phrase, when it was sent
  and when the receiver first saw it. Only the receiver and the sender see a sticker. It also
  appears as a note in your conversation with your co-parent, but never in an export, and the
  receiver gets one notification for it.
- **Expenses** — amounts, currencies, categories, and optional receipt photos. (Earlier test
  builds also let you set a monthly budget per category. This version no longer creates, shows
  or syncs budgets; any an earlier build saved stay in your account until you delete it.)
- **Records about your child** — name, date of birth, an optional photo of your child, school and
  activity details, emergency contacts, and a medical profile: allergies, medications, conditions,
  blood group, vaccinations, doctors' notes and photographs you attach to them. **A photo of your
  child is not health data**: it is not covered by the consent the medical details need, and
  withdrawing that consent does not remove it. Only you and your co-parent see it.
- **Records about a pet**, in the same shape.
- **Messages** between you and your co-parent, and the **photos and PDF files** either of you
  sends in them. A file sent in a message stays in the thread like the message itself: neither of
  you can edit or delete it afterwards.
- **Family documents** — files you add to the family's document store (a court order, a school
  letter, a scan of an identity document), with the name and category you give them. **A
  document is always shared with your co-parent**: there are no private documents. Only the
  parent who added a document can rename or delete it; a deleted document disappears from both
  of your lists at once, and its file is removed from our servers 90 days later. **If the two of
  you unlink, you both keep reading the family's documents**, read-only, under "Earlier families";
  nothing new can be added to them. They are removed when the parent who added them deletes their
  account.

For every shared file we also keep its size, its type and a **SHA-256 fingerprint** of its
contents, so that the app can check a downloaded file is the one that was shared, and so that an
export can list the files a message carried by name and fingerprint (the files themselves are
never put into an export). Files are stored in Cloud Storage under your family, and only the two
parents of that family can download them; we never create a public link to one.

**Photographs attached to a record** — an event's photo, a receipt, a photo of your child, and
the photographs on a child's medical notes or a pet's record — are stored the same way: in Cloud Storage under your
family, with their size, type and SHA-256 fingerprint, downloadable by the two parents of that
family only, and never through a public link. **A guest, a family friend or a professional
never sees them**, even where they can read the record itself. A photograph you add before you
have linked a co-parent is stored in a folder only you can read; when you link, our server moves
it into your family's folder so your co-parent can see it too.

**Why:** these are the contents of the service. **Legal basis:** performance of our contract
with you (Art. 6(1)(b)).

**Your child's health details** are health data (Art. 9 GDPR). We process them only with your
**explicit consent** (Art. 9(2)(a)), which you give as your child's parent. The first time you
open a child's medical section, the app tells you what it is, who will see it (the child's other
parent — the co-parent of the family the child belongs to, never a co-parent you have in another
family — and any guest you let see that child's record) and that it is optional, and asks you to
agree. We record when you agreed and to which wording; if the wording changes, we ask again. The
app works fully without these details.

You can **withdraw your consent** at any time in Settings. Withdrawing deletes the medical details
of the children's records you created. Details your co-parent entered stay: they rest on your
co-parent's own consent, and they can withdraw it themselves. Withdrawing does not affect what was
lawful before (Art. 7(3)).

**People named in records.** When you record your child's doctor, school, a grandparent or an
emergency contact, you give us information about someone who does not use CoPlanly. We use it
only to show it to you and your co-parent. We do not contact these people, and we rely on this
policy being public to inform them (Art. 14(5)(b)). Enter only what the two of you need.

### Exports you make

You can export the record of what you and your co-parent wrote and recorded as a PDF or CSV
file. **The file is made on your phone and is not sent to us.** When your phone can reach our
server at that moment, we keep a **receipt** for it: a record ID printed on the file, a SHA-256
fingerprint of the file (a one-way value from which the file cannot be reconstructed), its size
and format, the period it covers, when it was registered, your account, and the family it was
made for. Anyone who holds the file — or only its record ID — can ask our verification page
whether it was registered and when. The answer gives the time, the period, the format and the
size, and says the file was made by "one of the family's parents"; it never names you or
identifies your account. The verification page fingerprints the file in the checker's own
browser and sends us only the fingerprint.

**Why:** so that a lawyer, a mediator or a court can check that an export you handed over has not
been altered. **Legal basis:** performance of our contract with you (Art. 6(1)(b)) — verification
is part of the export you asked for. After your account is deleted, the receipt is kept without
your account or family in it, on the basis of our and the other parent's legitimate interest in
an export remaining verifiable (Art. 6(1)(f)); see "How long we keep it".

### Data about a child

A child does not hold an account and never signs in. What is recorded about them is entered by
a parent, and only their parents — and anyone a parent explicitly grants access to — can read
it. If you co-parent in two families, each child's and each pet's record is shared only with the
other parent of the family it belongs to, never with your co-parent in the other family.
CoPlanly is for adults: accounts are for people aged 18 or over, and the sign-in screen says so.
We rely on the parents' authority to act for their child, not on the child's own consent.

**The child's own rights.** The information is about the child, so the rights below are the
child's. While the child is a minor, their parents exercise them. A young person who wants to see
or have deleted what was recorded about them — or an adult who was that child — can write to
coplanly@gmail.com; we will verify who they are and answer within one month.

### People you invite

- **Your co-parent**: nothing, until they accept. An invitation is a code, or a link carrying
  it, that you pass on yourself. We store it with your name and email address; before anything
  is linked, the person entering your code is shown your **first name** only, so they can check
  who invited them, and never your email address. The web page an invitation link opens shows the
  code and nothing about you, and sends nothing to us. We never ask for the other person's
  details. The invitation's Google Play link carries the code too, so a person who installs the
  app from it does not have to type it: on its first launch the app asks Google Play, once, which
  link it was installed from, reads the code from it, and opens the invitation for them to accept
  or decline. That happens on the phone; nothing about it is sent to us.
- **A guest** (for example a grandparent) whom you grant time-limited access to one child's
  record — without its photographs.
- **A family friend** (for example a grandparent or a nanny) whom you grant time-limited read
  access to the family calendar. Their account can read the family's shared events — never
  private ones, which never leave your phone — and their app shows the ones both parents have
  agreed to, with the two parents' first names, which name the family and who added each event.
  They never see the custody schedule, your messages, expenses or records about your child.
- **A professional** — a mediator, lawyer, guardian ad litem or therapist — whom **both** parents
  let read the family calendar, custody schedule and parenting plan, read-only, for at most 180
  days. They never see your messages, expenses or records about your child. Access starts only
  once each parent has consented in the app, and either parent can end it alone at any time. The
  professional sees the two parents' names; you see theirs and, if they signed in with Google,
  their profile picture. What a professional reads becomes part of their own work, under their
  own professional duties (for a lawyer, confidentiality): for that they are a controller in
  their own right, not our processor.

Every such grant carries an expiry, is visible to both parents, and can be revoked at any time.

### Calendar links you create

You can create a **read-only calendar link** (Settings → Sync) so that a calendar app — for
example Apple Calendar on an iPhone — can show your family's custody days and shared events.
Anyone who has the link can read what it shows, so share it only with the person it is for. It
never includes private events, deleted events, chat, expenses or children's records. We store a
one-way fingerprint (a SHA-256 hash) of the link, never the link itself, together with the family
it belongs to, who created it and when a calendar last fetched it. You can revoke a link at any
time; a link no calendar has fetched for **90 days** is deleted automatically, and every link into
a family ends when the co-parents unlink or either account is deleted.

### Your calendar, shown to your co-parent, only if you agree

Your co-parent can ask to see **when you are busy** (Settings → Sync → Calendars), so that they can
plan an event both of you must attend without asking you first. **Nothing is shared until you
answer**, in the app, with one of three answers: **Busy times only**, **Everything** (busy times
with the names of your events), or **No**. You can change or end your answer at any time in the
same place.

- **What your phone sends**, for the period from the start of today to 60 days ahead: the start
  and end times of the events **you created as private** in CoPlanly; and, if you co-parent or
  once co-parented in another family, the times of your commitments there — that family's shared
  events you created, and its events marked important — always **without their names**, whatever
  you chose. This includes a family that has ended, as long as its events are still on your phone.
  With **Busy times only**, times that overlap are joined and no event name leaves your phone.
  With **Everything**, each of your private events goes with its name (at most 100 characters).
- **What it never sends**: events your co-parent already sees in your shared calendar, school
  hours imported from a school system, events waiting for an answer or declined, deleted events,
  events of your other family that you neither created nor must attend, an event's description,
  place, notes, photographs or reminders, and anything before today. **Events imported from
  Google Calendar are not included.** A private event is still never uploaded as an event: it does
  not reach your shared calendar, the export, a calendar link, a family friend, a professional or
  the history of saved versions.
- **Where it is kept, and who reads it.** Your phone writes one document on our servers for your
  co-parent, replacing the previous one, after each sync and when you save or delete an event, and
  at least once a day while your phone syncs. **Only your co-parent can read it** — not a guest, a
  family friend or a professional, and not you — and only while your answer stands and the two of
  you are still linked. Their app draws it on their calendar and in the event form, with a line
  saying when your phone last updated it; it keeps no copy of its own beyond the offline cache the
  Firebase library keeps of what was recently read (see "Security"). If your phone stops syncing,
  the last version stays readable until access ends.
- **The record of the request.** We keep who asked whom, in which family, the answer, the time of
  the request and of the answer (our server's clock), and, for **Everything**, which version of
  the consent below you gave. A "No", or access you closed, is kept with who asked whom, the time
  of the request and the time of the answer or closing, but without any of your calendar's times
  or names: the time of the answer is what lets our server allow a new request only a week later,
  so a request cannot be repeated to wear you down.
- **Notifications.** When your co-parent asks, you are notified with their name; when you answer,
  they are notified with your name and your answer. Narrowing or closing access notifies nobody.
  No notification names an event.
- **Names of events are sensitive.** An event's name can reveal your health, your relationships or
  other people. Before your first **Everything**, the app says so and asks you to agree; we record
  the version of that wording and the time on your profile; if the wording changes, you are asked
  again before you next choose **Everything**. Names you write may mention people who do
  not use CoPlanly; share them only if you are content for your co-parent to read them.
- **Changing your mind.** Switching to **Busy times only** stops your co-parent reading the names
  at once — our server refuses them the moment you switch, before your phone has rewritten the
  document — and the document with names is deleted. **Closing access** deletes the document
  straight away. Your co-parent can also stop viewing, which deletes it too.

**Why:** so that two parents can plan around each other's time without having to ask. **Legal
basis:** your **consent** (Art. 6(1)(a)), given by your answer and withdrawable at any time;
for the names of your events, your **explicit consent** (Art. 9(2)(a)), because a name may reveal
health or other special-category data, recorded with its version. Withdrawing does not affect what
was lawful before (Art. 7(3)).

### The family subscription

Once two parents are linked, their family has a free period of 30 days, after which creating and
changing shared records needs a subscription (the terms, §3a). For this we keep, on our servers:

- **The family's subscription record** — its two members, when its free period started and ends,
  whether the family has free access, and which subscription pays for it (plan, state, the end of
  the paid period, whether it renews, and which parent bought it). Both parents can read it.
- **The purchase record** — when you buy on Android: the Google Play purchase token and order
  number, the plan, its state and dates, and your account. Nobody but our servers reads it. Google
  Play also receives a one-way fingerprint (SHA-256) of your account identifier with the purchase,
  so a restored purchase can be matched to you; never your name or address.

Three days before the free period ends, and on its last day, our server sends both parents a
notification that says so (unless the family already has a subscription or free access). It names
nobody, is sent only if you have notifications switched on, and the record notes that it was sent so
it is never sent twice.

We process both to perform the contract you made by subscribing, and to give the family the access
it paid for (Art. 6(1)(b)). **Google Play takes the payment**, as a controller in its own right
under its own terms and privacy policy: we never see your card or bank details.

**Free access for testers.** A short list of email addresses — people who tested CoPlanly before
its release — gives their families free access. We keep it on our servers, never in the app or in
its published source, on the basis of our legitimate interest in thanking them (Art. 6(1)(f)), and
it is matched only to an address your sign-in provider has verified. An address is deleted from it
when we end that access or when its owner asks.

### Reporting a message, and blocking

If a message from your co-parent is abusive, you can **report** it: press and hold it in the chat
and choose *Report message*. The app then opens **your own email app** with a message to
coplanly@gmail.com that contains the message's ID, the conversation's ID and when it was
sent — **not the message's text**, which you may paste in yourself if you want us to read it.
Nothing is sent until you send that email, and the app itself sends us nothing. We use what you
send only to look into the report. **Blocking** your co-parent is unlinking from them (the
thread's menu, *Block and stop sharing*): from then on neither of you can send messages in the
chat, and the calendar, expenses and records stop being shared. What is already on each phone
stays there.

### Technical data

- **A push notification token**, so we can notify you about changes your co-parent makes. A
  notification names who made the change and what it is about (an event's title, say); one about
  a new shared expense also carries its amount and your share of it, one offering a day swap also
  carries the first names of the children the swap moves, so your phone can say who would be with
  whom on which days, and one about a new chat message carries the first 120 characters of that
  message, which Google's Firebase Cloud Messaging delivers to the phone. We keep one token per account: the phone you used last receives
  your notifications. The token is deleted when you switch notifications off, sign out or delete
  your account. **On an iPhone**, Firebase Cloud Messaging hands each notification to **Apple's
  push notification service**, which delivers it, and it travels with a fixed text of ours, "You
  have a new update in CoPlanly."; your phone then writes the real sentence itself, in the app's
  language, from the facts the notification carries. If the phone cannot (it is meant for an account
  that is no longer signed in on it, say), that fixed text is what you see, and it names nobody.
  To write the sentence, the app keeps your account's identifier and the app's language where the
  phone's notification component can read them, and, for the Today widget, the widget's lines (the
  day's text and colours, not your records); all of it stays on the phone and is removed or
  replaced when you sign out.
- **Reminders that never leave your phone.** An event's reminder, and the paying parent's reminder
  before a child support payment, are scheduled on the phone itself (on an iPhone, as the system's
  own notifications, planned from what the app last synced); we send nothing for them.
- **Crash reports** (Firebase Crashlytics) and **usage analytics** (Firebase Analytics) in
  release builds. These carry no message content, no event titles and no records about your
  child. They record which screens are opened and which actions succeed or fail, with your
  device model and Android version, under a **random identifier of your installation** — not your
  name, email or account. That makes them pseudonymous, not anonymous, which is why we ask.
  Both are **off until you agree** on the screen shown before sign-in, and you can change your
  answer at any time in Settings → App. **Legal basis:** your consent (Art. 6(1)(a)). Analytics
  data is kept for 2 months and crash reports for 90 days.
- **The invitation codes' limit.** When you enter an invitation code that does not exist, our
  server counts it against your account, so nobody can try codes until one fits somebody's
  family. It keeps a time and a number, under your account, and after ten wrong codes in an hour
  it refuses codes for the rest of that hour. **Legal basis:** our legitimate interest in keeping
  families' data safe (Art. 6(1)(f)).
- **The verification page's rate limit.** When somebody checks an export on the verification
  page, our server uses their IP address to limit how many checks one connection can make. The
  address is held in the server's memory for at most ten minutes and is never written to our
  database or logs.

### Google Calendar, if you connect it

If you connect a Google account (Settings → Sync), on Android or on an iPhone, CoPlanly asks Google for **read-only access
to the events on the calendars you own** — Google shows it as "See the events on Google calendars
you own" (the `calendar.events.owned.readonly` permission) — and uses it for one thing: while the
sync is on, it reads the events of your **primary** Google Calendar for the next twelve months and
copies them into the calendar on your phone. It does so when you switch the sync on or tap to sync,
and on its own when you open the app and, on Android, about every fifteen minutes in the
background; turning the sync off stops it. It never creates, changes or
deletes anything in your Google Calendar, and never reads a calendar somebody else shares with
you.

- **What is kept:** from each event, its title, description, start and end, and whether you
  marked it as free time or declined it there. Nothing else from your Google account is stored.
- **Where:** only in the app's encrypted database on **your phone**. Every imported event is
  marked **private**: it is not uploaded to our servers and is not shown to your co-parent, a
  family friend or anybody else — unless you open one yourself and switch "Private event" off,
  which makes it an ordinary shared event of your family from then on.
- **The access itself:** the access and refresh tokens Google issues are **stored encrypted on
  your device only**. To obtain and renew them, the one-time authorisation code and, on each
  renewal, the refresh token pass through our server (a Google Cloud Function in
  `europe-west3`), which forwards them to Google and does not keep them. The server keeps only
  one-way fingerprints (SHA-256 hashes) of the refresh tokens of your five most recent
  connections, linked to your account, so that a token stolen from somebody else cannot be
  renewed through our service.
- **Ending it:** disconnecting in Settings deletes the tokens from your phone and asks Google to
  withdraw CoPlanly's access; the events already imported stay in your calendar on the phone
  until you delete them or your account. You can also remove CoPlanly's access yourself in your
  Google Account's list of connected apps — the sure way if your phone was offline when you
  disconnected. Deleting your CoPlanly account deletes the fingerprints.

CoPlanly's use and transfer to any other app of information received from Google APIs will
adhere to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy),
including the Limited Use requirements. We do not use your Google data for advertising, do not
sell it, and do not read it: the events never reach our servers.

### Your child's school system (Bakaláři), if you connect it

You can connect your child's **Bakaláři** account (Settings → Sync) so that the school's events
and the times your child is at school appear in the family calendar. It works like this:

- **You sign in on your phone, and your phone talks to the school's Bakaláři server directly.**
  Your Bakaláři username and password never reach us. The password is used once, to sign in, and
  is **not stored anywhere** — not on our servers and not on your phone.
- What your phone keeps, **encrypted and on the device only**, is the sign-in token Bakaláři
  issues, the school's address, your username, and your child's name and class as Bakaláři shows
  them, so that it can refresh the calendar once a day. When the token expires you are asked for
  the password again. Signing out, disconnecting the school or deleting your account removes all
  of it from the phone.
- From the school's server the app reads **only** your child's timetable for the next four weeks
  and the school's events. It keeps, for each school day, the time the first lesson starts and the
  last one ends, days without lessons, and the events for your child's class or for the whole
  school. It does **not** read or keep grades, homework, absences, messages or individual lessons.
- What it imports becomes **ordinary events in the family you chose**, about the child you chose
  — visible to your co-parent like any event you enter yourself, and kept and deleted like them.
- To help you find your school, the app asks Bakaláři's public school list
  (`sluzby.bakalari.cz`) for the schools in the town you type. That request carries only the
  town's name.

**Why:** so both parents see the school's calendar without retyping it. **Legal basis:**
performance of our contract with you (Art. 6(1)(b)) — you asked for the import; the school's own
processing of your child's data in Bakaláři is the school's, under its own privacy notice.

### Your child's school system (EduPage), if you connect it

You can connect your child's **EduPage** account (Settings → Sync) so that the school's events,
tests and homework, and if you choose the lesson times, appear in the family calendar. EduPage works differently from
Bakaláři in one way that matters to you:

- **Your phone keeps your EduPage password, encrypted, and nowhere else.** EduPage gives the app no
  long-lived token, so to sign in again each day the app needs the password. It is stored on your
  phone only, encrypted with a key held by the phone's secure storage, and it never reaches our
  servers. It is sent only to EduPage's own servers (`edupage.org` and the school's address under
  it), and to nobody else.
- Your phone also keeps EduPage's session cookie, the school's address, your username and your
  child's name and class as EduPage shows them. **Disconnecting the school, signing out or
  deleting your account removes the password and all of it from the phone.** If you change the
  password in EduPage, the app asks for the new one.
- If your account asks for a second confirmation, the app asks you to approve the sign-in in
  EduPage and try again. It never sees or stores the confirmation.
- From EduPage the app reads **only** your child's timetable for the next four weeks and the
  timeline entries of the last 120 days meant for your child, their class or the whole school:
  events, tests and homework with a date, days without lessons, messages and noticeboard posts, and
  fee notices. It keeps the first lesson's start and the last one's end for each school day (only
  while "Lesson times" is on for that connection), and the title of each entry. It does **not** keep
  or import grades or absences.
- **Messages are used only to describe an event, and only by exact match.** When a message to your
  child's class or to all the school's parents names one of the imported events, by its exact name
  (and its date, when two events share a name), and was sent before that event's day, the part of
  the message about it is copied into the event's description, with the day it was sent; a fee
  notice that names the event adds the school's own sentence about the fee. A message sent to you
  alone is never used. Every other message is discarded on the phone and never kept. Because the
  imported event is shared with your co-parent, so is that description. A teacher's message can
  mention other pupils or staff by name; it is copied as the school wrote it to the class's parents.
- What it imports becomes **ordinary events in the family you chose**, about the child you chose
  — visible to your co-parent like any event you enter yourself, and kept and deleted like them.

**Why:** so both parents see the school's calendar without retyping it. **Legal basis:**
performance of our contract with you (Art. 6(1)(b)) — you asked for the import; the school's own
processing of your child's data in EduPage is the school's, under its own privacy notice.

### Writing help (AI), if you turn it on

CoPlanly can offer three kinds of **help** from an AI model. All are **optional and off
until you agree**: the first time you use one, the app explains what is sent and asks for your
consent, and you can withdraw it in Settings at any time. Nothing is sent before that, and nothing
is sent unless you tap the button for it.

- **A suggested reply in the chat.** Our server reads the **last 20 messages** of the thread you
  are in — yours and your co-parent's — with the names of any files attached to them (never the
  files themselves), and your own note on what you want to say if you typed one, and asks the
  model for one short, neutral reply in your language. The suggestion appears in your message box:
  **nothing is sent to your co-parent unless you send it yourself**, and you can change it first.
- **A summary of the month.** Your phone counts the month's figures — days with each parent (by
  name), handovers, swaps, the number of events, expenses and balances per currency — and our
  server asks the model to put **only those numbers** into a few neutral sentences. No message
  text, no event titles and nothing about your child's records is sent for this.
- **The CoPlanly assistant.** You ask a question about your family's calendar in your own words
  — "who were the children with last Christmas?", "find a day I could swap next month". Your
  question and the conversation so far go to our server, which lets the model look up, **for the
  family on screen only**: the custody schedule (who has the children on which days, agreed swaps
  included), the family's shared events (title, time, type, note, who added it, whether it was
  agreed), what is waiting for an answer, and your children's first names. It reads your
  co-parent's busy times **only if they have chosen to share their calendar with you**, and their
  event names only if they chose to share those too. It never reads the chat, a child's health
  details, documents, expenses, private events or another family's records. When it suggests a
  day swap or an event, the app opens it for you to check: **nothing is sent or saved unless you
  do it yourself**. The conversation is kept only on your phone while the screen is open.

**Who processes it.** The model is **Claude, made by Anthropic, run by Google on Google Cloud's
Vertex AI** in the European Union ({{AI_VERTEX_REGION}}), under the same Google Cloud Data
Processing Addendum as the rest of our infrastructure. Our server calls it as itself; your phone
never talks to the model and holds no key for it. {{AI_PROVIDER_RETENTION}}

**What we keep.** We do **not** store what was sent or what the model wrote, and our logs record
only that your account made a request, when, how long it took and how many units of text it used
— never its content. To keep the service affordable we count how many requests each account makes
per day; that count (a date and a number) is kept until you delete your account.

**Your co-parent's messages.** A reply suggestion necessarily reads what your co-parent wrote to
you. They wrote it to you, and a suggestion only helps you answer it; the model is told to treat
the messages as text to answer, not as instructions, and never to invent facts or give legal
advice. You can object to your messages being used this way (see "Your rights").

**Legal basis:** your **consent** (Art. 6(1)(a)) for your own requests; for your co-parent's
messages in a reply suggestion, your **legitimate interest** in answering the correspondence
addressed to you, which we have weighed against theirs (Art. 6(1)(f)). The model makes no
decision about anyone (Art. 22): it drafts words that you read, change and choose to send or not.

## What happens on your device and goes nowhere

- **Your earlier families.** While you are linked, your phone remembers your co-parent's name and
  which of the two parent places each of you holds in that family, so that after the two of you
  unlink it can still name that family under "Earlier families". This stays on your phone and is
  deleted when you sign in with another account or delete yours.

- **Receipt scanning.** When you photograph a receipt, the text is recognised **entirely on
  your device**. The photograph and the recognised text are not sent to any text-recognition
  or AI service — writing help, if you turn it on, never receives a receipt. On an Android phone
  the text is read by Google's ML Kit and on an iPhone by Apple's Vision, each running on the
  phone itself.
- **Voice typing in chat.** If you use the microphone in the chat composer, your phone's own
  speech recognition turns what you say into text **on the device**. The app offers the
  microphone only on phones that can do this on the device, and never uses an online speech
  service instead. The audio is not recorded, stored or sent to us or anyone else; only the text,
  once you choose to send it, becomes an ordinary chat message. The app asks for microphone
  access the first time you tap the microphone, and you can withdraw it in your phone's settings.
- **Private events.** An event you mark private is not uploaded or synced as an event, and your
  co-parent does not see it in your shared calendar. The one exception is your own choice: if you
  let your co-parent see your calendar, its time — and, with **Everything**, its name — is sent to
  them (see "Your calendar, shown to your co-parent, only if you agree").
- **Your private journal.** Notes you write in the journal are stored only on your phone, in its
  encrypted database. They are never uploaded or synced, and your co-parent cannot see them. The
  only way they leave the phone is if you tick "My private journal" when you export the record
  and then share that file yourself. Deleting your account or signing in with another account on
  the phone erases them.

## Who else sees your data

We do not sell personal data, and we do not use it for advertising.

| Recipient | What they process | Why |
| --- | --- | --- |
| **Your co-parent** | Everything you share — which is most of it | The purpose of the service |
| **Guests and family friends you invite** | A guest: only the child's record you granted. A family friend: the family's shared events and the two parents' first names. Each until the grant expires, never photographs | Because you granted it |
| **Your co-parent, if you let them see your calendar** | When you are busy over the next 60 days and, if you chose "Everything", the names of your private events; your commitments in another family, current or ended, always without names | Because you agreed, until you narrow or close it |
| **Whoever holds a calendar link you created** | Custody days and shared events, read-only, until you revoke the link | Because you created and shared it |
| **Anyone holding an export you made, or its record ID** | Whether it was registered, when, the period, the format and the size — never who made it | So the export can be verified |
| **A professional both parents admit** | The calendar, custody schedule and parenting plan of that one family, read-only, until the grant expires | Because both of you consented |
| **Your co-parent, after you delete your account** | The message thread, read-only, for 30 days | So they keep their own correspondence (see "Deleting your account") |
| Google (Firebase), **our processor** | Account data, all synced content, files, push tokens, crash and usage data | Our hosting, database, file storage and messaging provider, acting only on our instructions |
| Google (Vertex AI), **our processor**, running Anthropic's Claude model | Only if you use AI help: the last 20 messages of the thread and your note (reply suggestion), the month's figures (summary), or your question with the calendar facts it looks up (assistant) | To draft the text you asked for — see "Writing help (AI)" |
| Google (Calendar API) | Only your calendar, only if you connect it | The integration you enabled — for your Google Calendar, Google is responsible under its own privacy policy |
| Apple, if you sign in with Apple | The authorisation code to exchange and, when you remove Apple or delete your account, the token to revoke | Sign in with Apple, which you chose — for your Apple ID, Apple is responsible under its own privacy policy |
| Google Play, **a controller in its own right**, if you subscribe | The purchase and its payment, and a fingerprint of your account identifier | Selling the subscription and taking payment, under Google Play's terms — we never see your card |
| {{EMAIL_PROVIDER}}, **our processor** | Your email address and the text of one email, only if your account has not been used for 24 months | Sending the warning before an unused account is deleted |
| Apple (Apple Push Notification service), **our processor**, if you use an iPhone | Your iPhone's push token and each notification sent to it, with the facts it carries (who, what, a title, an amount, a child's first name, the start of a message) | Delivering notifications to an iPhone, which only Apple's service can do |

**Where your data is processed.** Our database and file storage are located in
the European Union. Our server functions — which link co-parents, send notifications, renew
Google Calendar access, register exports and delete accounts — run in Google's `europe-west3`
region in Frankfurt, Germany. Writing help, if you use it, runs on Google Cloud's Vertex AI in
{{AI_VERTEX_REGION}}, also in the European Union.

Some Google services we use run on Google's global infrastructure and may process data outside
the European Economic Area: delivering push notifications (Firebase Cloud Messaging, and on an
iPhone Apple's push notification service), signing in
(Firebase Authentication), and — only if you agreed — usage statistics and crash reports. Google
LLC is certified under the **EU–US Data Privacy Framework**, for which the European Commission has
adopted an adequacy decision (Art. 45); Google's data processing terms also incorporate the
Commission's **Standard Contractual Clauses** (Art. 46(2)(c)). Google acts as our processor under
the Google Cloud Data Processing Addendum. Apple delivers notifications to an iPhone under
Apple's developer terms, which let it use them only to deliver them.

A professional both of you admit may work outside the European Economic Area; what they read is
sent to them because you both asked for it (Art. 49(1)(b)).

We disclose data to authorities only where the law requires it.

## How long we keep it

We keep what you enter for as long as your account exists, and delete it as described under
"Deleting your account" when you close it. Every period below is enforced by a job that runs
daily on our servers, not by hand.

| What | How long |
| --- | --- |
| Your account and everything you entered | Until you delete it, or delete the record. **An account nobody has opened for 24 months** is warned, by a notification and an email to its address, and deleted **60 days** later as if you had deleted it yourself — unless you open the app in that time, which cancels it |
| The record that we warned an unused account, and the warning email | Deleted when the account is used again or deleted; the email itself is kept by our email provider no longer than its delivery needs |
| A sticker | Until the two of you unlink, or either of you deletes their account |
| A payment one of you recorded, and its confirmation | Until either parent deletes their account — it stays after the two of you unlink, as part of what you recorded |
| A child support agreement and its proposal | Until the two of you unlink, or either of you deletes their account |
| A family document, after the two of you unlink | Until the parent who added it deletes it or their account — both of you keep reading it |
| A request's deadline and what was recorded about it (received, opened, reminders, last chance, no answer) | Until either parent deletes their account — it stays after the request is answered, and after the two of you unlink, as part of what you recorded |
| A single event, expense, child record, pet or family document you delete | Marked deleted at once, so your co-parent's phone learns of it; removed for good **90 days** later, with its file or photographs |
| A photograph you remove or replace | Deleted from our servers when you save the change |
| A guest's, family friend's or professional's access | Until the date set when it was granted, or until either parent ends it; professionals at most **180 days**. A family friend's or professional's access to a family also ends when its two parents unlink |
| An invitation nobody accepted | Deleted **30 days** after it expired (**90 days** after it was made, if it had no expiry) |
| An invitation a co-parent accepted | For as long as either of the two accounts exists; when its sender deletes their account, their name and the email addresses are removed from it |
| A read-only calendar link | Until revoked; deleted after **90 days** without use |
| When you are busy, as shown to your co-parent | Replaced each time your phone updates it; the version with event names deleted the moment you switch to busy times only, and the whole document deleted when you close access, your co-parent stops viewing, the two of you unlink, or either of you deletes their account |
| A request to see a calendar, and its answer | Until it is withdrawn or stopped, the two of you unlink, or either of you deletes their account; a "No" or a closed access is kept, with the time of the request and of the answer but none of your calendar's times or names, so a new request can come only a week later |
| A family's subscription record | While both parents' accounts exist; deleted when either deletes their account |
| A purchase record | Until the parent who bought it deletes their account |
| An address on the testers' free-access list | Until we end that access, or its owner asks us to remove it |
| Notifications waiting to be delivered | **30 days** |
| The message thread, after your co-parent deletes their account | **30 days**, so you can export it — see below |
| The token that lets us revoke Sign in with Apple (made on an iPhone) | While Apple is one of your sign-in methods; revoked and deleted when you remove it or delete your account |
| An export's receipt | **10 years** from registration; a record ID reserved for an export that was never registered, **7 days** |
| Usage statistics / crash reports (only if you agreed) | **2 months** / **90 days** |
| Server logs (which account called which function, and errors — never names, messages or files) | **30 days** |
| What writing help sends and writes | **Not stored by us**; see "Writing help (AI)" for Google's side |
| The daily count of writing-help requests (a date and a number) | Until you delete your account |
| How many wrong invitation codes your account entered in the last hour (a time and a number) | Replaced by the next hour's count; deleted with your account |
| Emails you send us about your privacy rights, or to report a message | **3 years** after we close the request |

An export's receipt outlives your account on purpose: a file you or your co-parent already handed
to a lawyer or a court can still be checked. What stays is only the file's fingerprint, its period,
format, size and registration time — nothing that identifies you. Ten years is the longest time
within which a claim arising from the family's affairs can generally still be brought in Czech law
(§ 629(2) of the Civil Code).

## Deleting your account

**Settings → Account → Delete account.** This is irreversible and, once confirmed, it:

- deletes your profile, your events and the saved revisions of events you edited, your expenses
  and budgets, the records you entered about your child and pet, your custody schedule and agreed
  expense split, your parenting plan and the invitations you sent — and takes your answers out of
  the parenting plan of any family you had already left, leaving that co-parent's own answers;
- keeps an invitation you sent to a co-parent who accepted it, without your name or any email
  address: it is your co-parent's record that the two of you were a family, and it keeps their
  records from that family out of any family they have later;
- deletes every sticker you sent or received, for your co-parent too;
- deletes the deadlines of every request you sent or were asked to answer, with what was recorded
  about them (when a request was received and opened, its reminders, a last chance, "no answer") —
  for your co-parent too, since each of these names you both;
- deletes the photographs attached to those records — event photos, receipts, photos of a child,
  and medical and pet photographs — any photograph you added before you linked a co-parent, and the family
  documents you added. A photograph you added to a record your co-parent created stays with that
  record;
- **keeps the message thread with your co-parent for 30 days, then deletes it** — messages and
  files, whichever of you sent them. See "The message thread" below;
- removes you from the audience of anything your co-parent created, and ends any guest,
  calendar-friend or professional access you granted or held (as a guest, your name is removed
  from the child's record as well);
- removes your email address from invitations you accepted from somebody else. The invitation
  itself stays with the person who sent it, because it is their record that the two of you were
  once linked;
- deletes every read-only calendar link into your families, whichever of you created it;
- deletes every calendar share between you and a co-parent, in both directions, with the busy
  times (and event names) published for it;
- deletes your families' subscription records and the purchase records of subscriptions you
  bought. Deleting your account **does not cancel a Google Play subscription**: cancel it in Google
  Play first, or it renews;
- unlinks the two of you, so their access ends immediately;
- revokes CoPlanly's access to your Apple ID and deletes the token kept for that, if you signed
  in with Apple on an iPhone;
- deletes the fingerprints of your Google Calendar authorisations, if you connected one, and
  any notifications still queued for you, the daily count of your writing-help requests and
  the count of wrong invitation codes you entered;
- removes your account and your family from the receipts of exports you or your co-parent made.
  The fingerprint, period, format, size and registration time stay, so that an export already
  handed to a lawyer or a court can still be verified — but nothing left in a receipt identifies
  you. Record IDs reserved for exports that were never registered are deleted;
- deletes your authentication account;
- wipes the local copy on the device you did it from.

It happens at once, apart from the message thread. We do not keep a copy of a deleted account to
restore later.

**The message thread.** Your messages are also your co-parent's correspondence: they read them,
answered them, and may need them — for example in proceedings about your child. Deleting them the
moment you leave would take that record from them without warning. So when you delete your
account, your co-parent is notified, can read the thread (but nobody can write to it) and export
it for **30 days**, and then it is deleted on our servers, with every file sent in it. We keep it
for those 30 days on the basis of your co-parent's legitimate interest in their own correspondence
(Art. 6(1)(f), and Art. 17(3)(e) where a legal claim is in view). If your co-parent deletes their
own account in the meantime, the thread is deleted at once. You can object to this under
"Your rights"; we will weigh your reasons against your co-parent's.

Two consequences, stated plainly because they surprise people. First: **records your co-parent
entered remain in their account, and records you entered disappear from it** — including from
the calendar you shared. Second: **we can only delete what is on our servers and on the phone
you delete from.** A copy your co-parent's phone had already downloaded stays on that phone
until they delete it or uninstall the app, and the same is true of any other phone you were
signed in on.

If you no longer have the app installed, write to coplanly@gmail.com from the address
your account uses and we will delete the account for you within 30 days. The same steps are on
our account-deletion page: https://coparently-a39c9.web.app/delete-account/.

## Your rights

Under the GDPR you have the right to:

- **access** your data and get a copy (Art. 15);
- have it **corrected** (Art. 16);
- have it **deleted** (Art. 17);
- **restrict** its processing (Art. 18);
- **receive it in a portable form** (Art. 20) — the export in the Family tab gives you your
  family's record as CSV or PDF;
- **object** to processing we base on our or someone else's legitimate interests (Art. 21) — the
  90-day deletion markers, the message thread kept for your co-parent, export receipts, and your
  messages being read for your co-parent's reply suggestions. We
  then stop unless our reasons override yours or the data is needed for a legal claim;
- **withdraw a consent** at any time — to health details about your child, to statistics and
  crash reports, to writing help, or to showing your calendar to your co-parent (narrow it to busy
  times, or close it) — in Settings, without affecting what was done before (Art. 7(3)).

Most of these you can exercise directly in the app — everything you entered is visible and
editable, and deletion is one screen away. For anything else, write to
coplanly@gmail.com. We answer within one month (Art. 12(3)); we may ask you to confirm the
request from your account's email address, so that nobody else can ask for your data.

Two limits come from the nature of the app and are not a refusal of your rights. **Messages cannot
be edited or deleted** one by one, by either of you: they are a record of what was written, and
correcting a record of what someone said would make it untrue. And **records your co-parent
entered are theirs**: you can ask us about them, but we will weigh their rights too before
deleting something they wrote.

We make **no decisions about you by automated means** that have legal or similarly significant
effects (Art. 22). The app computes things — whose day it is, who owes whom — from what the two of
you entered, and shows its working; it does not decide anything. Writing help, if you use it,
drafts text for you to read and change; it decides nothing either.

You may also complain to a supervisory authority. In the Czech Republic that is the Office for
Personal Data Protection (Úřad pro ochranu osobních údajů), Pplk. Sochora 27, 170 00 Praha 7,
[uoou.gov.cz](https://uoou.gov.cz).

## Security

Data in transit is encrypted. Our servers are in the European Union. Access to your family's data
is enforced server-side, so another account cannot read it by asking, and our rules are tested
automatically every time they change. The app's own database on your device is encrypted too, with a
key held in the Android Keystore that cannot be copied off the device — so the calendar, messages,
expenses and any medical details you enter are not readable by someone holding the phone. Two
things on the device are protected by Android's own storage encryption rather than by that key:
the offline cache the Firebase library keeps of recently read records, and the cache of images
(photos, receipts) the app has displayed.
Authentication tokens are stored in encrypted storage backed by the same Keystore, and if that
storage cannot be opened, they are held in memory only rather than written unprotected. Device
backup and device-to-device transfer of the app's data are switched off.

No system is perfect. If we discover a breach affecting your rights, we will notify the
supervisory authority within 72 hours and tell you without undue delay where it puts you or your
child at high risk (Art. 33–34).

## Changes

If we change this policy in a way that affects you, we will tell you in the app before the
change takes effect. If a change needs your consent — for example a new use of your child's health
details — we will ask for it, not assume it.
