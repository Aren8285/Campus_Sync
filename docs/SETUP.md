# Campus Sync — Firebase setup

Register an Android app with package name `com.campussync.app` in your Firebase
project (or select its existing registration). In **Project settings → Your apps**,
download `google-services.json` and place it beside `app/build.gradle.kts`.
This file is ignored by Git. Gradle uses it to configure the existing Auth and
Firestore SDKs. Keep service-account private keys out of the Android app.

Enable **Google** under **Authentication → Sign-in method** and add the signing
certificate's **SHA-1** to the Android app registration before downloading the
file. The updated JSON supplies the web OAuth client ID used by Credential Manager.
Register the fingerprint for each signing certificate used to distribute the app.

For a new project, enable Email/Password (step 1), create the `(default)`
Cloud Firestore database (step 2), and add at least one college with its allowed
email domains (step 3). From the folder containing `firebase.json`, sign in
with the Firebase CLI and publish the rules and indexes. Replace `YOUR_PROJECT_ID`
with the `project_info.project_id` from your Android configuration file.

```bash
firebase login
firebase deploy --only firestore --project YOUR_PROJECT_ID
```

## Pending Firebase steps (Ghost Mode)

The Ghost Mode feature is built into the app, but the Firebase project still needs
these owner actions:

- [ ] **Republish `firestore.rules`** (step 6). The new rules add
  `ghostIdentities`, `ghostAliases`, `ghostLimits`, `ghostReports`, and
  `revealLogs` blocks.
- [ ] **Create the `revealLogs` composite index** (step 7): `boardId` ascending,
  `createdAt` descending.
- [ ] **Do not create the new collections by hand.** The app creates
  `ghostIdentities`, `ghostAliases`, `ghostLimits`, `ghostReports`, and
  `revealLogs` automatically when they are first needed. They appear in the
  console after the first anonymous post, report, or reveal.
- [ ] **Keep at least one board moderator** in `moderatorIds` (step 4). Without a
  moderator, nobody can read ghost identities, restore hidden items, or use
  **Reveal author**.

## Pending Firebase steps (Events Part 1)

Notices, events, and event registrations are built into the app. The Firebase
project still needs these owner actions:

- [ ] **Republish `firestore.rules`** (step 6). The new rules add `notices` and
  `events` blocks, the `registrations` subcollection block, and an `event` report
  type.
- [ ] **Create the new composite indexes** (step 7): the `notices` index, the four
  `events` indexes, and the `registrations` collection-group index.
- [ ] **Do not create `notices`, `events`, or `registrations` by hand.** The app
  creates them the first time a notice is posted, an event is hosted, or a
  student registers.
- [ ] **Give notice writers a role or badge.** A student can post and pin notices
  only with `role` set to `admin` or `faculty`, or with `student_council` in
  `badges`. Both are console-only fields: open **Authentication → Users**, copy
  the UID, then edit `/users/{uid}` in Firestore. Leave students at
  `role: "student"` if they should not post.

## Pending Firebase steps (Events Part 2)

QR tickets, the host scanner, and local reminders are built into the app. The
Firebase project still needs one owner action:

- [ ] **Republish `firestore.rules`** (step 6). The registration block now requires
  a 12-character `checkInCode` on create and only lets the event host update
  `checkedIn`, `checkedInAt`, and `checkedInBy`.
- [ ] **No new collections or indexes.** Tickets and check-in use the existing
  `/events/{eventId}/registrations` documents. The host reads that list with a
  single-field order, which Firestore indexes automatically.
- [ ] **Re-register existing test registrations.** A registration created before
  this update has no `checkInCode`, so its ticket screen asks the student to
  unregister and register again. Nothing needs to be migrated in the console.

Nothing needs console setup for the camera or for reminders: the camera permission
is requested at runtime by the app, and the "Event reminders" notification channel
is created on the first app start.

## Pending Firebase steps (Learn Part 1)

Notes, PYQs, and study resources are built into the app. The Firebase project
still needs these owner actions:

- [ ] **Republish `firestore.rules`** (step 6). The new rules add the `resources`
  block, its `ratings` subcollection, a `bookmarks` subcollection under
  `/users/{uid}`, and a `resource` report type.
- [ ] **Create the new composite indexes** (step 7): the twelve `resources`
  indexes listed there.
- [ ] **Do not create `resources` by hand.** The app creates each resource, its
  ratings, and each student's bookmarks the first time they are used. There is no
  console data and no file storage: every item is a public link.
- [ ] **Decide who may upload.** Any verified student can upload. If you want it
  limited, that needs a role check in the rules, which is not part of Part 1.

Only one filter works at a time on top of the segment and college: semester,
subject, exam year, or exam type. That is a deliberate limit that keeps the index
count low (see `docs/DATA_MODEL.md`).

## Pending Firebase steps (Learn Part 2)

Doubt solving and peer tutoring are built into the app. The Firebase project still
needs these owner actions:

- [ ] **Republish `firestore.rules`** (step 6). The new rules add `doubts` with its
  `answers` subcollection, `tutors`, `tutorRequests`, `tutorReviews`, and the
  `doubt` and `doubt_answer` report types.
- [ ] **Create the new composite indexes** (step 7): the eighteen `doubts`,
  `answers`, `tutors`, and `tutorRequests` indexes listed there.
- [ ] **Do not create `doubts`, `tutors`, `tutorRequests`, or `tutorReviews` by
  hand.** The app writes them the first time they are used. There is no console
  data for either feature.
- [ ] **Know the app-side limit.** A student can have at most three pending tutor
  requests; that check lives in the app, because rules cannot count other
  documents. A tutor review is only possible after a request is completed.

Doubt filters combine the Open/Solved/All chips with at most one of semester or
subject, sorted New or Top. The tutors list has a single subject filter. Both
limits keep the index list short (see `docs/DATA_MODEL.md`).

## Pending Firebase steps (Marketplace)

The market is built into the app. The Firebase project still needs these owner
actions:

- [ ] **Republish `firestore.rules`** (step 6). The new rules add `listings`,
  `sellerStats`, `sellerReviews`, the `users/{uid}/wishlist` subcollection, and the
  `listing` report type.
- [ ] **Create the new composite indexes** (step 7): the ten `listings` indexes
  listed there.
- [ ] **Do not create `listings`, `sellerStats`, `sellerReviews`, or `wishlist` by
  hand.** The app writes them on first use; there is no console data for this
  feature.
- [ ] **Review reports by hand.** `listing` reports land in `/reports` and the app
  has no moderation screen. Nobody and no job checks for scams, stolen photos, or
  advance-payment requests.
- [ ] **Know the app-side parts.** Expired listings and blocked sellers are filtered
  in the app; the 3-pending-requests and wishlist/counter pairings cannot be fully
  enforced by rules (see `docs/DATA_MODEL.md`).

The browse list combines the status group with at most one of category, deal type,
or condition, sorted New or Price low to high. Search replaces the filters. That
limit keeps the index list short.

## Pending Firebase steps (Collab + Karma)

Study/project partner posts, skill discovery, and karma are built into the app.
The Firebase project still needs these owner actions:

- [ ] **Republish `firestore.rules`** (step 6). The new rules add `partnerPosts`
  with its `requests` subcollection, `karmaLedger`, `karmaDaily`, and the
  `users` branches that let karma grow by a fixed step and `flair` change.
- [ ] **Create the new composite indexes** (step 7): the three `partnerPosts`
  indexes, the `requests` collection-group index, the two `users` indexes, and the
  `karmaLedger` index (seven in total).
- [ ] **Do not create `partnerPosts`, `requests`, `karmaLedger`, or `karmaDaily` by
  hand.** The app writes them the first time a post, request, or award happens.
- [ ] **Re-save existing profiles once.** Skills are now stored lowercase so
  **Discover students** can match `skills` with `array-contains`. Profiles saved
  before this change keep their old casing (for example `Kotlin`) and are not
  found until the student opens **Edit profile** and saves.
- [ ] **Know what rules can and cannot enforce.** The ledger rule requires the
  receiver's karma to grow by the exact delta in the same commit; the users rule
  only bounds growth to +1/+2/+5/+10. Rules cannot name today's
  `/karmaDaily/{uid}_{yyyyMMdd}` document, so the +30/day cap is enforced by the
  app and bounded by the rules. Karma stays cosmetic; see the limitations in
  `docs/DATA_MODEL.md`.

Partner lists filter by one subject, sorted newest first, 10 per page. **Discover
students** searches one skill and orders by name, 10 per page. Karma is only
written through the ledger, and the leaderboard is a plain `karma desc` query in
the student's college.

## Pending Firebase steps (Safety and Trust)

Campus SOS, campus alerts, badges, and the moderator console are built into the
app. The Firebase project still needs these owner actions:

- [ ] **Republish `firestore.rules`** (step 6). The new rules add `sosAlerts`,
  `campusAlerts`, the `users` emergency-contact fields, and read/update access on
  `reports` for security and admins.
- [ ] **Create the new composite indexes** (step 7): the `sosAlerts` index, the two
  `campusAlerts` indexes, and the `reports` index (four in total, sixty-five
  overall).
- [ ] **Do not create `sosAlerts`, `campusAlerts`, or `reports` by hand.** The app
  writes SOS and campus alerts on first use, and reports are created by students.
- [ ] **Grant badges and the admin role in the console.** Open **Firestore Database
  → Data → `users`**, select the student's document, edit the `badges` array, and
  add **Add array element** with one of the exact strings:
  `verified_faculty`, `student_council`, `security`, or `class_rep`. For an admin,
  change the `role` field from `student` to `admin` (the app never writes either
  field). Ask the student to reopen the app so the profile reloads. Security and
  admins then get the Moderation button, SOS alert access, and the campus alert
  composer for their own college only.
- [ ] **Add the campus security number (optional).** In **Firestore Database →
  Data → `colleges`**, open each college document and add a string field
  `securityPhone` (up to 20 characters, for example `+91 98765 43210`). The Safety
  hub shows a **Call** button for it when present.
- [ ] **Clear old test reports.** Reports written before this iteration have no
  `collegeId`, so the Moderation screen cannot list them. Delete them in the
  console, or review them there once and move on.
- [ ] **Test SOS with the college security team before launch.** Use two accounts in
  the same college: one student sends and cancels an alert, one security account
  acknowledges and resolves it. Check the notification, the SOS history tab, and
  the campus alert banner. Remember that security sees an alert only while the app
  is open, and that Campus SOS must never be presented as a replacement for calling
  112.
- [ ] **Know what rules can and cannot enforce.** Alerts can be sent by any verified
  account in the college, coordinates are client-supplied, and there is no daily
  SOS limit. Badges and `role` are console-only, so console access is the
  moderation trust root. See the limitations in `docs/DATA_MODEL.md`.

## Pending Firebase steps (Alumni)

Automatic alumni status, the alumni directory, mentorship, career posts, and the
jobs board are built into the app. The Firebase project still needs these owner
actions:

- [ ] **Republish `firestore.rules`** (step 6). The new rules add
  `alumniProfiles`, `mentorRequests`, `careerPosts` (with its `comments`),
  `jobPosts`, the `graduationMonth` field, the one-way `student` → `alumni`
  branch on `users`, `career_post` / `job_post` report targets, and a
  `role == "student"` check on SOS, anonymous board posts, and tutor requests.
- [ ] **Create the new composite indexes** (step 7): three on `alumniProfiles`,
  two on `mentorRequests`, one on `careerPosts`, and two on `jobPosts` (eight in
  total, seventy-three overall).
- [ ] **Do not create the new collections by hand.** `alumniProfiles`,
  `mentorRequests`, `careerPosts`, and `jobPosts` appear on first use.
- [ ] **Check graduation data before it matters.** `graduationYear` and
  `graduationMonth` come from the student at sign-up and in **Edit profile**; the
  month defaults to May. The app converts a student to alumni the next time they
  open it after that month, using the server date. If an account should not be
  alumni yet, correct its `graduationYear` / `graduationMonth` in
  **Firestore Database → Data → `users`** before that happens.
- [ ] **Set roles in the console when needed.** The app can only change a user's
  own role from `student` to `alumni`. To make someone faculty or an admin, open
  their `users` document in the console and edit `role`. Alumni profiles unlock
  only when `role` is exactly `alumni`.
- [ ] **Test with two accounts in the same college.** One student asks an alumnus
  for mentorship and the alumnus accepts, completes it, and adds a session note.
  Also create a career post and a job, upvote and comment on the post, apply to the
  job, close it as the author, and report one post to check the Moderation queue.
- [ ] **Know what rules can and cannot enforce.** Rules prove the role, the
  college, ownership, https links, and status transitions. They cannot run on a
  schedule, count a student's pending mentorship requests, or verify a mentor or a
  job. See the Alumni limitations in `docs/DATA_MODEL.md`.

## Pending Firebase steps (Settings)

The Settings hub, privacy choices, notification switches, delete-account flow and
data export are built into the app. The Firebase project still needs these owner
actions:

- [ ] **Republish `firestore.rules`** (step 6). The new rules add the owner-only
  `/users/{uid}/settings/preferences` document, let the owner delete their own
  `/users/{uid}` document, let the owner delete their `alumniProfiles` entry, and
  make direct-chat creation check the recipient's `messagePrivacy` value.
- [ ] **Do not create the settings document by hand.** The app creates
  `/users/{uid}/settings/preferences` the first time a student saves a privacy
  choice or changes a notification switch. Students who never opened Settings have
  no document, and rules treat that as "everyone can message me".
- [ ] **No new composite indexes.** The Blocked users screen reads one
  `blockerId` field and looks up those profiles by document ID, and the saved
  items and export screens reuse existing queries. `firestore.indexes.json` is
  unchanged.
- [ ] **No console step for the system parts.** The share sheet uses a FileProvider
  inside the app's cache, and the notification button opens Android's own app
  notification page. Neither needs a Firebase setting.
- [ ] **Test account deletion with a throwaway account.** Delete it from
  **Settings → Account → Delete account**. Check that the Firebase Authentication
  user is gone, `/users/{uid}` is gone, the username is free, and the device-token,
  bookmark, wishlist and settings documents are gone. Posts, comments, messages,
  and listings are not bulk-deleted unless the student turns on the optional
  content switch, so some may remain under their name. That is expected.
- [ ] **Know the enforcement boundary.** Rules prove ownership, enforce
  "followers only" for direct chats, and refuse client changes to `role`, `badges`,
  `collegeId`, and `karma`. They cannot enforce a notification switch or quiet
  hours on a push that a server sends, and they cannot delete messages or comments
  in bulk. See the limits in `docs/SECURITY.md`.

## 1. Turn on email/password sign-in

1. Open **Firebase Console → Authentication**.
2. Open the **Sign-in method** tab.
3. Enable **Email/Password** and save.

## 2. Create Firestore

1. Open **Firebase Console → Firestore Database**.
2. Create a database in production mode.
3. Pick a location close to your campus and create it.

Campus Sync uses the Spark plan and does not use Cloud Functions or Firebase
Storage. Do not enable either.

## 3. Add college documents

Students pick a college from this collection during sign-up.

For VJTI, use document ID `mc.vjti.ac.in`, name `VJTI`, and
`emailDomains: ["mc.vjti.ac.in"]`. Both sign-in methods then use the same campus.

Google and email/password signup check registered domains first, including student domains with
custom endings. Without a registered match, a student with a verified email at a
recognized academic domain (such as `.edu`, `.ac.in`, or `.edu.in`) can join a
campus whose ID is the full lowercase email domain. VJTI displays as VJTI.
Other unregistered domains display as the domain until a college document
supplies a name. To name such a campus later, use the domain as its document
ID so existing profiles keep their campus. To group multiple domains under one
college, register them on the same document before students join.

1. Open **Firestore Database → Data**.
2. Click **Start collection** and use the collection ID `colleges`.
3. For the document ID, type a short lowercase ID such as `demo-university`.
   This ID is what the app stores as `collegeId`.
4. Add exactly these fields:

| Field | Type | Example value |
|---|---|---|
| `name` | string | `Demo University` |
| `emailDomains` | array | `youruniversity.edu` |
| `createdAt` | timestamp | the current date and time |

For `emailDomains`, add one array element per allowed domain. The value must be
the part **after the @** in the student's email, in lowercase, with no `@` and no
wildcards. For example:

- `ananya@youruniversity.edu` → add `youruniversity.edu`
- `rahul@students.youruniversity.edu` → add `students.youruniversity.edu`

A sample document looks like this:

```text
Collection: colleges
Document ID: demo-university

name:          "Demo University"
emailDomains:  ["youruniversity.edu", "students.youruniversity.edu"]
createdAt:     November 23, 2026 at 9:00:00 PM UTC+5:30
```

Add one document for every college. The app shows them alphabetically.

The domains are not just a hint for the picker: when a student finishes
onboarding, rules check that the email address on the verified account belongs to
the chosen college's `emailDomains`. A profile cannot be created for a college the
student's email does not match.

> **Testing tip:** add a test college whose `emailDomains` contains the domain of
> an email address you can actually open, so you can receive the verification
> email. Firebase must be able to send email to that address.

Do **not** create `users` or `usernames` documents by hand. The app creates them
during onboarding and when usernames change.

## 4. Create message boards

Boards are console data; the app cannot create them. Every board belongs to one
college.

1. Open **Firestore Database → Data**.
2. Click **Start collection** and use the collection ID `boards`.
3. Use a short lowercase document ID such as `general`.
4. Add these fields:

| Field | Type | Example value |
|---|---|---|
| `collegeId` | string | `demo-university` (must match the `/colleges` document ID exactly) |
| `name` | string | `General` |
| `description` | string | `Anything campus-related.` |
| `moderatorIds` | array | your UID, or `[]` when nobody should moderate |
| `createdAt` | timestamp | the current date and time |

5. Add one document per board. A useful starter set:

| Document ID | `name` |
|---|---|
| `general` | `General` |
| `hostel` | `Hostel` |
| `placements` | `Placements` |
| `memes` | `Memes` |

6. To make someone a moderator, open **Authentication → Users**, copy their UID,
   and add it to `moderatorIds`. Moderators can pin any thread, delete any thread
   or comment, restore hidden anonymous items, and reveal anonymous authors on
   that board. Leave the array empty if nobody should.

Students see only boards whose `collegeId` matches their profile. Do **not** create
threads or comments in the console; the app writes those.

## 5. Expire stories without Cloud Functions

Stories last 24 hours. The Spark plan does not include Cloud Functions, so the
project uses Firestore's built-in TTL (time-to-live) policy instead of a
scheduled function. The app already hides expired stories; TTL deletes them.

1. Open **Firestore Database**.
2. Open the **Time-to-live** tab (in some console versions: **TTL**).
3. Click **Create policy**.
4. Collection group: `stories`.
5. Timestamp field: `expiresAt`.
6. Create the policy.

That is the whole cleanup job. Firestore deletes each story shortly after its
`expiresAt` timestamp, with no function, server, or extra billing. Expired
stories are also filtered out on the client, so students never see them even
before the deletion runs.

Add one more policy for queued push jobs so an undrained queue cannot grow:

1. Click **Create policy** again.
2. Collection group: `pushQueue`.
3. Timestamp field: `expireAt`.
4. Create the policy.

The push relay from step 8 deletes the jobs it delivers; this policy removes the
ones it never got to.

## 6. Publish the security rules

1. Open **Firestore Database → Rules**.
2. Replace the editor contents with the contents of the project's
   `firestore.rules` file.
3. Click **Publish**.

The board rules are included: students read boards for their college, write
threads and comments, vote only on their own behalf, and moderators alone can
pin. Boards themselves remain console-only.

Ghost Mode rules are included too. Anonymous threads and comments are stored
without `authorId` or `authorName`; the real UID is in a private
`ghostIdentities` document that only board moderators can read. The daily limit
counter can only go up by one and never above five, and reveal actions must
write a `revealLogs` audit record with a reason before the identity is read.

The events rules let any verified student host an event and read public events
from other colleges. Registrations compare the event's counter after the batch
with its capacity, so registration is only accepted while it is open and the
event is not full. Notice rules check your `/users/{uid}` role and badges before
allowing a post or a pin. Registration documents now also require a 12-character
`checkInCode`, and only the event host can move the three check-in fields.

The Learn rules require a verified email, the author's own `collegeId` and UID, a
public `https://` link, and zeroed counters on create. PYQ fields are required on
PYQs and rejected on notes and resources. Rating and bookmark counters can only
change together with the matching rating or bookmark document written in the same
batch, and the score always equals the size of `upvotedBy`.

Doubt rules keep each question in its college, require the asker's own UID and
name, allow at most three (doubts) or two (answers) `https://` image links, and
force `status = "open"` with no accepted answer on create. Only the asker can
accept: the batch must mark the doubt solved, point `acceptedAnswerId` at a real
answer in that doubt, set that answer `accepted`, and clear any previous accepted
answer; an answer written by the asker is refused. `answerCount` may only move by
exactly one, and an accepted answer cannot be deleted.

Tutoring rules give each student one tutor document (their own UID), require the
tutor's college to match the reader's, and let only the owner edit the profile
fields or flip `active`. Session requests can only be read by the two students on
them, and their status moves only pending → accepted/declined (tutor), accepted →
completed (tutor), or pending/accepted → cancelled (student). A review requires a
completed request that belongs to the caller and moves the tutor's rating counters
in the same batch.

Market rules keep each listing in the seller's college, require the seller's own
UID, names, and profile username, limit image links to four `https://` addresses,
and enforce the price rule (`sell` above zero, `free`/`exchange` exactly zero).
Only the seller can edit the details, delete, move the status among the three
allowed values, and extend `expiresAt` (never shorten it). A named buyer must be a
real same-college student and not the seller. Wishlist and report counts move by
exactly one, and a seller review requires a sold listing whose `buyerId` is the
caller, writing the review and the seller's stats in the same batch.

Colleges are readable by everyone on purpose: the sign-up screen has to show the
college list before the student has an account. Nobody can write colleges from
the app; you add them in the console.

Safety rules are included. A Campus SOS document is keyed by the student's UID; only
the owner creates or cancels an alert, and starting a new one over a finished alert
rewrites every field. Security and admins in the same college can only move
`active → acknowledged → resolved` and cannot create or delete alerts. Campus
alerts are readable by the whole college but written only by security or admins,
with `authorBadge` checked against the caller's role or badge. Reports now carry
`collegeId`, are readable only by same-college security and admins, and can be
closed once as `reviewed` or `dismissed` with a note of at most 200 characters.
The `users` rules still reject any client change to `role` or `badges`, and allow
the owner to set the optional emergency contact fields (60 and 20 characters).

The settings rules add an owner-only
`/users/{uid}/settings/preferences` document with a fixed shape: message privacy
is `everyone` or `followers`, profile visibility is always `college`, and the
notification switches and quiet-hour minutes are booleans and integers. Direct
chat creation reads the recipient's copy and refuses a new chat when the choice
is `followers` and neither student follows the other. The owner may delete their
own `/users/{uid}` document, which is the last data step of account deletion.

The rules also require a **verified email** for every other collection. An account
that has not opened the verification link cannot read or write profiles, posts, or
chats even if a modified client skips the verification screen. See
[`docs/SECURITY.md`](SECURITY.md) for the full model.

## 7. Create the composite indexes

The feed, story, chat, board, notice, event, Learn, doubt, tutoring, market,
collab, karma, safety, and alumni queries need seventy-three composite indexes.
You can either let the app create them on first use (Firebase logs a link in
Logcat) or create them now.

From the project root, with the Firebase CLI installed and logged in:

```bash
firebase deploy --only firestore:indexes --project YOUR_PROJECT_ID
```

Or create them by hand in **Firestore Database → Indexes → Composite**:

| Collection | Fields |
|---|---|
| `posts` | `collegeId` ascending, `createdAt` descending |
| `stories` | `collegeId` ascending, `createdAt` descending |
| `stories` | `collegeId` ascending, `authorId` ascending, `createdAt` ascending |
| `chats` | `members` array-contains, `lastMessageAt` descending |
| `boards` | `collegeId` ascending, `name` ascending |
| `threads` | `collegeId` ascending, `pinned` descending, `createdAt` descending |
| `threads` | `collegeId` ascending, `score` descending, `createdAt` descending |
| `revealLogs` | `boardId` ascending, `createdAt` descending |
| `notices` | `collegeId` ascending, `pinned` descending, `createdAt` descending |
| `events` | `collegeId` ascending, `startsAt` ascending |
| `events` | `collegeId` ascending, `category` ascending, `startsAt` ascending |
| `events` | `visibility` ascending, `startsAt` ascending |
| `events` | `visibility` ascending, `category` ascending, `startsAt` ascending |
| `registrations` (collection group) | `uid` ascending, `createdAt` descending |
| `resources` | `collegeId` ascending, `type` ascending, `createdAt` descending |
| `resources` | `collegeId` ascending, `type` ascending, `score` descending, `createdAt` descending |
| `resources` | `collegeId` ascending, `type` ascending, `title` ascending |
| `resources` | `collegeId`, `type`, `semester`, `createdAt` descending |
| `resources` | `collegeId`, `type`, `semester`, `score` descending, `createdAt` descending |
| `resources` | `collegeId`, `type`, `subject`, `createdAt` descending |
| `resources` | `collegeId`, `type`, `subject`, `score` descending, `createdAt` descending |
| `resources` | `collegeId`, `type`, `examYear`, `createdAt` descending |
| `resources` | `collegeId`, `type`, `examYear`, `score` descending, `createdAt` descending |
| `resources` | `collegeId`, `type`, `examType`, `createdAt` descending |
| `resources` | `collegeId`, `type`, `examType`, `score` descending, `createdAt` descending |
| `resources` | `authorId` ascending, `createdAt` descending |
| `doubts` | `collegeId`, `createdAt` descending |
| `doubts` | `collegeId`, `score` descending, `createdAt` descending |
| `doubts` | `collegeId`, `status`, `createdAt` descending |
| `doubts` | `collegeId`, `status`, `score` descending, `createdAt` descending |
| `doubts` | `collegeId`, `semester`, `createdAt` descending |
| `doubts` | `collegeId`, `semester`, `score` descending, `createdAt` descending |
| `doubts` | `collegeId`, `subject`, `createdAt` descending |
| `doubts` | `collegeId`, `subject`, `score` descending, `createdAt` descending |
| `doubts` | `collegeId`, `status`, `semester`, `createdAt` descending |
| `doubts` | `collegeId`, `status`, `semester`, `score` descending, `createdAt` descending |
| `doubts` | `collegeId`, `status`, `subject`, `createdAt` descending |
| `doubts` | `collegeId`, `status`, `subject`, `score` descending, `createdAt` descending |
| `doubts` | `authorId`, `createdAt` descending |
| `answers` (collection group) | `authorId`, `createdAt` descending |
| `tutors` | `collegeId`, `active`, `createdAt` descending |
| `tutors` | `collegeId`, `active`, `subjects` array-contains, `createdAt` descending |
| `tutorRequests` | `studentId`, `updatedAt` descending |
| `tutorRequests` | `tutorId`, `updatedAt` descending |
| `listings` | `collegeId`, `status`, `createdAt` descending |
| `listings` | `collegeId`, `status`, `price` ascending, `createdAt` descending |
| `listings` | `collegeId`, `status`, `category`, `createdAt` descending |
| `listings` | `collegeId`, `status`, `category`, `price` ascending, `createdAt` descending |
| `listings` | `collegeId`, `status`, `dealType`, `createdAt` descending |
| `listings` | `collegeId`, `status`, `dealType`, `price` ascending, `createdAt` descending |
| `listings` | `collegeId`, `status`, `condition`, `createdAt` descending |
| `listings` | `collegeId`, `status`, `condition`, `price` ascending, `createdAt` descending |
| `listings` | `collegeId`, `status`, `title` |
| `listings` | `sellerId`, `createdAt` descending |
| `partnerPosts` | `collegeId`, `kind`, `createdAt` descending |
| `partnerPosts` | `collegeId`, `kind`, `subject`, `createdAt` descending |
| `partnerPosts` | `authorId`, `createdAt` descending |
| `requests` (collection group) | `uid`, `createdAt` descending |
| `users` | `collegeId`, `karma` descending |
| `users` | `collegeId`, `skills` array-contains, `name` ascending |
| `karmaLedger` | `userId`, `createdAt` descending |
| `sosAlerts` | `collegeId`, `status`, `updatedAt` descending |
| `campusAlerts` | `collegeId`, `createdAt` descending |
| `campusAlerts` | `collegeId`, `severity`, `createdAt` descending |
| `reports` | `collegeId`, `createdAt` descending |

The `registrations`, `answers`, and `requests` rows are **collection group**
indexes, so pick **Collection group** (not **Collection**) when you create them by
hand, and use the collection IDs `registrations`, `answers`, and `requests`. Every
other row is a normal collection index; all fields are ascending unless the row
says descending. For the skill row, pick **Array contains** for `skills`.

Index builds take a few minutes. Until they finish, the feed, story bar, or chat
inbox shows an error with a retry action and Logcat prints the console link.

## 8. Message notifications without Cloud Functions

Chat messages arrive in real time from Firestore without notifications. Push is
optional: the Spark plan cannot run Cloud Functions, and no Android app can send
an FCM message because that needs a trusted credential.

The project works around that with a small queue and a relay you own:

1. The app writes a job to `/pushQueue` next to each message it sends.
2. A relay (Firebase Admin SDK, run by any free scheduler) drains the queue and
   sends data-only FCM messages to the other members' devices.
3. The app receives them, skips muted chats, and opens the conversation on tap.

The client cannot read `/pushQueue`; only the relay can, with credentials that
never enter the app or this repository. Setup, cost, and limits are in
[`docs/PUSH.md`](PUSH.md): enable the TTL policy from step 5, create a service
account, store its JSON as the `FIREBASE_SERVICE_ACCOUNT` secret, and enable
`.github/workflows/push-relay.yml`. The service account needs **Cloud Datastore
User** and **Firebase Cloud Messaging API Admin**; neither the app nor this
repository ever holds the key. The relay reads notification copy from the message
itself, so the queue cannot forge it.

Without the relay nothing is pushed and the TTL policy clears the jobs. Realtime
messages still work normally.

To check the receive side without the relay, copy a device `token` from
`/users/{uid}/devices` in the console and send a **data-only** test message from
**Firebase Console → Messaging** with the keys `chatId`, `senderName`, and
`body`. A notification block would be displayed by Android itself, so the app
could not skip muted chats.

Firebase 25.1 deprecated registration tokens in favour of Firebase Installation
IDs; tokens still work and are accepted by both the relay and the console.

## 9. Test the flow

1. Run the app.
2. Tap **Create account**.
3. Enter a full name, a college email at an allowed domain, a password of at
   least 6 characters, and pick the matching college.
4. Check the email inbox and open the verification link.
5. Return to the app and tap **I verified, continue**.
6. Finish onboarding: username, department, year, graduation year, optional bio,
   skills, and interests.
7. Open the **Home** tab and tap **Share something with your college**.
8. Add text and up to four public image links, then tap **Post**.
9. Like the post, open it, comment, and reply to your own comment.
10. Add a story from the story bar, then open it and check the progress bars.
11. Open a student profile from a post and try **Block** and **Report**.
12. Sign in with a second account in the same college to test likes, comments,
    story "Seen by", and that blocked students disappear from the feed.
13. Open **Messages** from the feed header or the Profile tab. Pick a classmate
    and start a chat. Without a follow edge it arrives as a message request:
    accept it on the other account, then send messages both ways.
14. Follow a classmate from their profile first, then tap **Message**: the chat
    opens immediately. Check the typing indicator, the "Read" label, and that a
    chat with no new messages loses its unread dot.
15. Create a group with a name and two classmates. Check admin rename, add and
    remove member, leave group, and mute (the mute icon appears in the inbox).
16. Share an image by pasting a public `https://` link in the chat composer.
17. Optional: deploy the relay from `docs/PUSH.md`, then send a message from the
    second account and check that the notification arrives and opens the chat.
18. Tap the **boards** icon in the Home header. Open a board you created.
19. Tap **New thread**, add a title and body, and post it. The new thread opens.
20. Upvote and downvote the thread and a comment. The score moves by one, and
    pressing the same arrow again removes your vote. Switch from up to down on
    one item and check that the score moves by two.
21. Reply to a comment, then reply to that reply (up to three levels). Delete your
    own thread. From a moderator account, pin another thread and check it stays
    first under **New**; try pinning from a normal account and confirm the pin
    action is not available.
22. Report a thread or comment and block its author. The content disappears from
    the board for that account.
23. Tap **New thread**, turn on **Post anonymously**, and post. The thread shows a
    random alias with a ghost icon and **OP**, and tapping the alias does not open
    a profile. Reload and check the alias stays the same.
24. Add an anonymous comment in the same thread; it reuses the same alias. From a
    second account, add another anonymous comment and confirm it has a different
    alias.
25. From three different accounts, report the anonymous thread. Normal accounts
    lose it; a moderator sees **Hidden pending review** with **Restore** and
    **Delete**. Restore it and confirm it returns for normal accounts.
26. As a moderator, tap **Reveal author** on an anonymous item, type a reason, and
    confirm the name and username appear. Check that a `revealLogs` document was
    written in the console.
27. Make six anonymous posts or comments in one UTC day. The sixth is blocked with
    the daily-limit message.
28. Open the **Events** tab. With an admin, faculty, or student-council profile,
    tap **New notice**, post one, and pin it. It moves to the top for everyone in
    the college. A normal student account sees the list but no **New notice**
    button.
29. From any verified account, tap **Host an event**, fill in the title,
    category, venue, start and end times, and a capacity, then publish. It appears
    under **My College** in start-time order.
30. Host a second event with visibility **All colleges**, sign in with an account
    from another college, and check that it appears under **Discover**. A
    college-only event must not appear there.
31. Use a category chip and confirm the list filters. Scroll to the bottom to check
    **Load more** adds the next ten.
32. Open an event and watch the countdown update every second. Near the start time
    it changes to **Live now**, and after the end time to **Ended**.
33. Register from a second account and reload the host's screen: the host sees
    **Registered students** with names and usernames, and the counter and capacity
    update. Try to register past capacity and confirm the app refuses.
34. Tap **Add to calendar** on an upcoming event and confirm the system calendar
    opens with the title, time, and venue filled in.
35. Register for an event, then find it under **Going**. Unregister and confirm it
    disappears.
36. As the host, close registration, then try to register from another account.
    Edit the event, delete it, and confirm it leaves every list.
37. Report an event from a non-host account and check the `/reports` document in
    the console uses `targetType: "event"`.
38. Register for an event and tap **My ticket**. A large black QR code on a white
    background appears with the event title, your name, and your username, and the
    screen gets brighter. Leave and return; the code still shows with no network.
39. As the host, open the event and tap **Scan tickets**. Allow the camera, point
    it at the attendee's ticket, and confirm **Checked in: Name** appears. Scan the
    same ticket again and confirm **Already checked in**.
40. Scan a QR code from a different event (or any other QR code) and confirm
    **Invalid ticket**.
41. Deny the camera permission, use the username search in the scanner, and tap
    **Check in**; the badge appears in the host's registered list.
42. Confirm the host list shows "1 / 32 checked in" (or the real numbers), a
    **Checked in** badge, and an **Undo** action that clears it.
43. Register for an event that starts more than a day away, wait for the scheduled
    reminder (or shorten the delay for a test build), and tap it: the event opens.
    Unregister and confirm no reminder arrives.
44. Open the **Learn** tab. The three segments are **Notes**, **PYQs**, and
    **Resources**. Tap **Upload**, upload a file to Google Drive, share it as
    "Anyone with the link", and paste that link with a title, subject, and
    semester. A normal `http://` link is rejected.
45. Switch to **PYQs** and upload with the exam year and exam type. The PYQ fields
    only appear for PYQs; a note saved without them opens normally.
46. Open the item, tap **Open link**, and check the browser opens. Upvote it, rate
    it from a second account, change that rating, and confirm the average and the
    count in the detail screen move the way the rules describe (a change keeps the
    count the same). Bookmark it and check **bookmarks** in the console under
    `/users/{uid}/bookmarks`, then open the Learn header icon to see **My uploads**
    and **Bookmarks**.
47. Use the semester, subject, year, and exam-type chips one at a time, then switch
    **New** / **Top** and press **Load more**. Type into the search field: results
    are titles that start with that text, newest first.
48. Report someone else's resource and check `/reports` uses
    `targetType: "resource"`. As the author, delete your item and confirm it leaves
    every list. Block its author from another account and confirm it disappears.
49. Open **Learn → Doubts**, tap **Ask a doubt**, and post a question with an
    optional image link. It appears under **Open**.
50. From a second account, answer it. The answer count goes up, and the answer
    appears below the question.
51. As the asker, tap **Accept** on that answer. The doubt moves to **Solved**, the
    answer shows the check icon and sits first, and accepting your own answer is
    not offered.
52. Try **Delete** on the accepted answer as its author: it is refused. Delete an
    unaccepted answer instead and check the count drops. Upvote the doubt and an
    answer, then report one and check `targetType: "doubt"` or
    `"doubt_answer"` in `/reports`.
53. Open the Learn header menu → **My doubts** and **My answers**; both lists show
    your items and open the doubt.
54. Open **Learn → Tutors** and tap **Become a tutor**. Add subjects, a bio, an
    availability line, and a mode, then save. The card appears in the list with
    your rating.
55. From a second account, open your card, send a session request, then use
    **Message tutor** and confirm the chat opens. Send three more requests: the
    fourth is refused with the three-pending message.
56. In **My tutoring**, accept the request as the tutor, mark it completed, and
    rate it from the student account. Check the tutor's rating and session count
    update. Try to rate the same session twice and confirm the app refuses.
57. Open **Market**, tap **Sell something**, and post a book listing with a price.
    It appears under **Books** with its price, condition, and pickup location.
58. Tap the listing, then the heart, and check it appears under the header menu →
    **Wishlist** and that the wishlist count on the listing went up by one.
59. From a second account, open the same listing and tap **Chat with seller**. The
    chat opens with an editable "About: {title}" line and nothing is sent until
    the student taps send.
60. As the seller, open **My listings**, then the listing, and try **Mark
    reserved**, **Mark available**, and **Mark sold** with the second account's
    username as buyer. Check the status badge changes each time.
61. From the buyer account, open the sold listing and tap **Rate the seller**. The
    rating appears on the listing and on the seller's public profile. Rating the
    same sale twice is refused.
62. As the seller, tap **Edit**, change the title, and save. Confirm the old title
    is gone everywhere, and that **Delete** removes the listing.
63. Report a listing from another account and check `/reports` uses
    `targetType: "listing"`. Try to edit another student's listing and confirm the
    rules refuse it.

## Troubleshooting

- **"No colleges are available yet"** — add a document to `colleges`, then tap
  Refresh.
- **"Use your ... email address"** — the domain after the @ is not in that
  college's `emailDomains` array. Check spelling and lowercase.
- **Permission denied** — publish the latest `firestore.rules`. The account's
  email must be verified (the app refreshes its token after verification), and the
  student's `/users/{uid}` document must exist before viewing the feed or other
  profiles. A profile also requires the email domain to match the chosen college.
- **Feed fails with "The query requires an index"** — create the composite
  indexes from step 7, or open the link in the error. This is expected on a new
  project.
- **Images do not load** — the app stores image links, not uploads. Use a public
  `https://` link that returns an image file.
- **A story stays visible after 24 hours** — check that the TTL policy from
  step 5 exists on `stories.expiresAt`, and that the device clock is correct.
- **Reports** — the app cannot read `/reports`. Open the collection in the
  Firebase console to review them.
- **Chat inbox fails with "The query requires an index"** — create the `chats`
  index from step 7. Firestore needs it for `members` + `lastMessageAt`.
- **Boards are empty, or threads fail with "The query requires an index"** — add
  board documents whose `collegeId` matches the student's college (step 4) and
  create the three board indexes from step 7. A student sees only boards for
  their own college, so a mismatched `collegeId` looks like an empty list.
- **Anonymous posting says the daily limit is reached** — the limit is five
  anonymous threads and comments per UTC day. Wait for the next UTC day, or use a
  non-anonymous post.
- **Reveal author fails** — the account must be in that board's `moderatorIds`,
  and the item must still have its private `ghostIdentities` document. Publish
  the latest rules and check the board document.
- **A reported anonymous item disappeared** — that is expected once three
  students report it. A board moderator can open it from the board list, choose
  **Restore**, or delete it.
- **No push notification** — the relay is not deployed or not running, or the
  queue TTL removed the job. Check the relay log and `/pushQueue` in the console;
  realtime messages still work. Also check the notification permission, that the
  device token exists, and that the chat is not muted. Notifications are skipped
  when the signed-in student is no longer a member of the chat.
- **A chat shows "Message request sent"** — the other student does not follow you
  and you do not follow them. They accept it from the requests section of their
  Messages screen.
- **Events or notices fail with "The query requires an index"** — create the
  five event and notice indexes from step 7. The **Going** list needs the
  `registrations` collection-group index, which is a different type of index.
- **"New notice" is missing, or posting is denied** — notices require
  `role: "admin"` or `role: "faculty"`, or `student_council` in `badges`. Those
  fields are set in the Firebase console, not in the app.
- **"Registration is closed" or "This event is full"** — the host closed
  registration, the capacity was reached, or the event already ended. The host
  can reopen registration from the event screen.
- **A ticket says it has no code** — that registration was created before the QR
  ticket update. Unregister and register again to get a code.
- **The scanner says "Only the host can scan tickets"** — the account signed in is
  not the event's `hostId`. Hosts scan only their own events.
- **Learn fails with "The query requires an index"** — create the twelve
  `resources` indexes from step 7, or open the link Logcat prints.
- **"Missing or insufficient permissions" on an upvote, rating, or bookmark** —
  publish the latest rules. These counters only move with their matching rating
  or bookmark document in the same batch; an old rules file or a partial write is
  denied.
- **A resource link does not open** — the link must be a public `https://` page,
  and a Drive file must be shared as "Anyone with the link". The app cannot check
  whether the file still exists.
- **Doubts or tutors fail with "The query requires an index"** — create the
  eighteen doubt and tutoring indexes from step 7, or open the link Logcat prints.
- **"You can't accept your own answer"** — that is the rule, not a bug: the asker
  accepts someone else's answer. The button is also hidden for your own answers.
- **Accepting an answer is denied** — publish the latest rules; the accept batch
  must update the doubt, the chosen answer, and any previous accepted answer
  together.
- **"You already have 3 pending requests"** — that check runs in the app. Cancel a
  pending or accepted request from **My tutoring** and try again.
- **A tutor rating looks too high** — tutor rating counters are only loosely bound
  by rules (see `docs/DATA_MODEL.md`); reset them in the console if needed.
- **"The query requires an index" on the Market tab** — create the ten `listings`
  indexes from step 7, or open the link Logcat prints.
- **A posted listing is missing** — listings expire after 60 days and are filtered
  in the app; the seller can **Renew for 60 days** from the listing screen when it
  is within seven days of expiring.
- **"No student in your college has that username"** — the buyer must have
  finished onboarding in the same college; usernames are case-insensitive.
- **Rating the seller is denied** — the listing must be marked sold with that buyer
  named, and the seller cannot be the buyer. Re-check the buyer username.
- **A listing shows the wrong price after switching to Free** — free and exchange
  listings always store a price of zero; the form clears it for you.
- **The scanner is black or the camera never starts** — the camera permission is
  denied, or another app is using the camera. Grant the permission, or use the
  username search below the preview.
- **No event reminder** — reminders are local and only for events you registered
  for while more than 24 hours (and 1 hour) remained. Notifications may also be
  turned off for the app, and WorkManager can deliver a reminder a few minutes
  late.
- **No verification email** — check spam, then use **Resend email** on the verify
  screen.
- **Username already taken** — usernames are unique and stored in
  `/usernames/{username}`. Pick another one.


## Photo attachments and starter boards (December 2026)

Photo inputs now offer Android's system photo picker, preview, replace, and remove
controls. Existing HTTPS links still work. No broad media-library permission or
Firebase Storage bucket is required. The app follows the existing profile/chat
approach: photos are decoded off the main thread, resized to at most 1024 pixels,
and compressed to at most 144 KB of JPEG bytes (24 KB / 256 pixels for avatars).
The encoded data is stored with the Firestore document. Four full-size attachments
remain below the 1 MiB document limit. This is intended for basic campus photos;
original-resolution media would require a separate object-storage design.

Deploy `firestore.rules` together with the app when publishing these changes.
Without the updated rules, phone photos in these new fields and starter-board
initialization will be denied, and the existing first-registration and first-listing
permission failures will remain. The tested rules were deployed to
`campus-sync-rapid` on 2026-12-11, and the published source was verified against
local `firestore.rules`. To deploy later rule changes, use:

```sh
firebase deploy --only firestore:rules --project campus-sync-rapid
```

Enrollment and cancellation use transactions, including the attendee ticket and
event counter. First listings create seller stats transactionally. Registration
reads authorize by the UID in the document path, so a missing ticket is readable
by its owner. The same fix allows a seller to check their missing stats record.
Counter-only event updates require the caller's corresponding registration change.
The Going tab has a UID-restricted collection-group list rule so students can
query their own tickets across events without exposing other attendees. The
existing registrations collection-group index remains in use.

Opening Message boards initializes three deterministic boards per college:
General, Study Help, and Campus Life. Concurrent clients safely reuse them. Clients
cannot rename those boards, create arbitrary boards, or assign moderators. Existing
boards and their moderators are preserved. Threads, comments, replies, and votes
continue to use the existing board features.

Run the local rule regression checks without production credentials:

```sh
java -jar <path-to-cloud-firestore-emulator.jar> --host 127.0.0.1 --port 8085 --project_id demo-campus-sync --rules firestore.rules
node tools/test-firestore-rules.mjs
```

The script resets only the hard-coded local `demo-campus-sync` emulator database.
Android validation commands (with a compatible JDK and a running Android emulator).
The test dependencies use AndroidX JUnit 1.3.0 / Espresso 3.7.0; the previous
Espresso 3.5.1 runner calls a removed InputManager method on newer Android versions:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:connectedDebugAndroidTest
```

Validation on 2026-12-11: the debug APK builds, all 9 unit tests and 4 Android
emulator tests pass, and lint reports zero errors (35 warnings and 2 hints remain).
The 8 prior lint errors were fixed by handling notification permission revocation
at each notification post and resolving settings strings with Compose resource APIs.
The lint report is generated at `app/build/reports/lint-results-debug.html`.

Firestore deployment verification is saved at
`build/deployment/firestore-verified.json`. The published source SHA-256 is
`ffd6742d3613a25956f829ce2788eb8ff7890338d2fa1bcac0d0491e51a24762`.
A snapshot of the previous release is kept locally at
`build/deployment/firestore-before.json` for rollback.
