# Campus Sync — Data model

This document describes the Firestore collections used by Iterations 1 to 8
(events and notices, Learn resources, doubts and peer tutoring, the marketplace,
message boards including Ghost Mode, the partner finder, karma, the Safety and
Trust module: Campus SOS, campus alerts, badges, and report triage, the Alumni
module: automatic alumni status, alumni profiles and directory, mentorship
requests, career posts, and the jobs board, and the Settings module: per-user
privacy and notification preferences plus account deletion).

## `/colleges/{collegeId}`

Added manually in the Firebase console.

| Field | Type | Notes |
|---|---|---|
| `name` | string | Shown in the sign-up college picker. |
| `emailDomains` | array of strings | Domains allowed for that college, without `@`. |
| `securityPhone` | string | Optional campus security number shown on the Safety hub. Console-only; up to 20 characters. |
| `createdAt` | timestamp | When the document was added. |

`collegeId` is the document ID. It is stored on the student's profile as
`collegeId` and never changes after onboarding.

Colleges are readable by everyone because the sign-up screen needs the list
before an account exists. They are never writable from the app.

Example:

```text
colleges/demo-university
  name: "Demo University"
  emailDomains: ["youruniversity.edu", "students.youruniversity.edu"]
  securityPhone: "+91 98765 43210"
  createdAt: <timestamp>
```

## `/users/{uid}`

Created during onboarding. The document ID is the Firebase Auth UID; there is no
separate `uid` field.

| Field | Type | Notes |
|---|---|---|
| `name` | string | Full name. Editable. |
| `username` | string | Lowercase, unique, 3–20 chars. Editable. |
| `collegeId` | string | Document ID from `/colleges`. Immutable. |
| `department` | string | Editable. |
| `year` | string | For example `2nd year` or `Graduate`. Editable. |
| `graduationYear` | number | Four-digit year. Editable. |
| `graduationMonth` | number | 1–12, defaults to `5` (May) when absent. Editable. A graduation month still counts as studying; the app converts the account in the month after it. |
| `alumniSince` | timestamp | Absent until the account becomes alumni, then the server time of that one-way change. Not editable. |
| `bio` | string | Optional, up to 300 characters; empty when not set. Editable. |
| `avatarUrl` | string | Optional public `https://` profile photo link, up to 500 characters. Empty shows initials. Editable. |
| `skills` | array of strings | Editable. Trimmed and saved lowercase so **Discover students** can match `array-contains`. |
| `interests` | array of strings | Editable. Trimmed and saved lowercase. |
| `role` | string | `student` or `alumni`. The owner may change `student` → `alumni` once, and only after the graduation month (rules check the server date); `alumniSince` must equal the server time in the same write. Any other role change is console-only. |
| `badges` | array of strings | Starts empty. Immutable from the client. |
| `karma` | number | Starts at `0`. Never decreases from the client and only grows by `1`, `2`, `5`, or `10` (see `/karmaLedger`). |
| `flair` | string | Empty, or one of `early_bird`, `night_owl`, `bookworm`, `code_monkey`. Cosmetic; the owner may set only one their karma has reached. Nothing is deducted. |
| `emergencyContactName` | string | Optional, up to 60 characters. Editable by the owner. Shown on the Safety hub, not copied elsewhere. |
| `emergencyContactPhone` | string | Optional, up to 20 characters. Editable by the owner. Copied into that student's Campus SOS alert so security can call it. |
| `createdAt` | timestamp | Set by the server on creation. |

Example:

```text
users/<auth-uid>
  name: "Ananya Rao"
  username: "ananya_rao"
  collegeId: "demo-university"
  department: "Computer Science"
  year: "2nd year"
  graduationYear: 2029
  graduationMonth: 5
  bio: "Android developer and campus event regular."
  avatarUrl: ""
  skills: ["Kotlin", "Figma", "Public speaking"]
  interests: ["Technology", "Music", "Volunteering"]
  role: "student"
  badges: []
  karma: 0
  emergencyContactName: "Meera Rao"
  emergencyContactPhone: "+91 98765 43210"
  createdAt: <server timestamp>
```

Only the owner can create the document, and only with `role = "student"`,
`karma = 0`, and `badges = []`. Creation also requires a **verified email** and a
`collegeId` whose `emailDomains` array contains the account's email domain, so the
college cannot be chosen freely from the client. The owner can update the personal
fields and `flair`, but cannot change `collegeId`, `role`, `badges`, or
`createdAt`. `karma` may only grow, by one of the four fixed award amounts.

Another student in the same college may also raise `karma` by one fixed step and
change nothing else, because an award is written by the student who caused it.
Rules cannot name the matching ledger entry from the user document, so that half
of the pairing lives in `/karmaLedger`; see the limitations at the end.

## `/adminManagers/{collegeId}`

The `uid` string identifies the admin appointed to manage accounts for this
college. A Firebase project administrator sets the document. Verified admins in
the college can read it, and clients have no write access. The app allows its
appointed admin to change another admin's role to `student` in the same college.

## `/usernames/{username}`

A reservation document that keeps usernames unique.

| Field | Type | Notes |
|---|---|---|
| `uid` | string | The user who owns the username. |

`username` is the normalized document ID (lowercase, trimmed). Signing up creates
the user document and the username reservation in one Firestore batch, so both
succeed or both fail. Changing a username updates the user document, creates the
new reservation, and deletes the old one in the same batch.

## `/posts/{postId}`

A feed post. The feed query is
`where collegeId == my college, order by createdAt desc, limit 10`, paged with
`startAfter(createdAt)`.

| Field | Type | Notes |
|---|---|---|
| `authorId` | string | Firebase Auth UID. Immutable. |
| `authorName` | string | Copied from the author's profile so the feed needs no extra reads. |
| `authorUsername` | string | Copied from the author's profile. |
| `collegeId` | string | Author's college; the feed is scoped to it. |
| `text` | string | Up to 1000 characters. May be empty when images exist. |
| `imageUrls` | array of strings | Up to 4 photos, each an `https://` link or a compressed JPEG data value. |
| `likedBy` | array of strings | UIDs that liked the post. The like count is `likedBy.size()`. |
| `commentCount` | number | Denormalized count, incremented by one in the comment batch. |
| `createdAt` | timestamp | Server timestamp. |

Example:

```text
posts/<post-id>
  authorId: "<auth-uid>"
  authorName: "Ananya Rao"
  authorUsername: "ananya_rao"
  collegeId: "demo-university"
  text: "Study group for data structures this Thursday at 6pm in the library."
  imageUrls: ["https://example.com/library.jpg"]
  likedBy: ["<other-uid>"]
  commentCount: 2
  createdAt: <server timestamp>
```

Rules ensure the author fields match the caller's own profile, likes can only
add or remove the caller's own UID, and only the author can edit or delete.

## `/posts/{postId}/comments/{commentId}`

Threaded comments, one level deep.

| Field | Type | Notes |
|---|---|---|
| `authorId` | string | Firebase Auth UID. |
| `authorName` | string | Copied from the author's profile. |
| `authorUsername` | string | Copied from the author's profile. |
| `text` | string | 1–500 characters. |
| `parentId` | string | Empty for a top-level comment, otherwise the top-level comment ID. |
| `createdAt` | timestamp | Server timestamp. |

A reply always points at a top-level comment, so the UI renders two levels. A
reply to a reply is attached to the same top-level comment.

Adding a comment writes the comment and increments the post's `commentCount` in
one batch. Deleting a post does not cascade: its subcollection documents become
unreachable because the rules require the parent post to exist.

## `/stories/{storyId}`

A 24-hour story. The story bar query is
`where collegeId == my college, order by createdAt desc, limit 50`.

| Field | Type | Notes |
|---|---|---|
| `authorId` | string | Firebase Auth UID. |
| `authorName` | string | Copied from the author's profile. |
| `authorUsername` | string | Copied from the author's profile. |
| `collegeId` | string | Author's college. |
| `type` | string | `text` or `image`. |
| `text` | string | Up to 200 characters. Required for text stories, optional caption for image stories. |
| `imageUrl` | string | Public `https://` link; empty for text stories. |
| `seenBy` | array of strings | UIDs that viewed the story. The size is the "Seen by" count. |
| `expiresAt` | timestamp | Set to now + 24 hours when created. |
| `createdAt` | timestamp | Server timestamp. |

### How expiry works without Cloud Functions

The Spark plan does not allow Cloud Functions, so there is no scheduled cleanup
job. Expiry uses two mechanisms instead:

1. **Client filtering.** The app only shows stories whose `expiresAt` is in the
   future, both in the story bar and in the viewer.
2. **Firestore TTL policy.** Set a TTL policy on the `stories` collection with the
   `expiresAt` timestamp field. Firestore deletes expired documents automatically
   (typically within 24 hours of expiry), with no function, server, or billing.

See `docs/SETUP.md` for the two-minute console setup.

Read rules intentionally do not compare `expiresAt` with `request.time`: list
rules cannot be filtered by time, and doing so would make the whole story query
fail. Expiry is therefore enforced by the two mechanisms above.

## `/notices/{noticeId}`

A college-wide announcement. The list query is
`where collegeId == my college, order by pinned desc, createdAt desc, limit 10`,
paged with `startAfter(pinned, createdAt)`.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Author's college; every student in it can read the notice. |
| `title` | string | 1–120 characters. |
| `body` | string | Up to 2000 characters. |
| `authorId` | string | Firebase Auth UID. Must equal the caller. |
| `authorName` | string | Copied from the author's profile. |
| `pinned` | boolean | Starts `false`; pinned notices sort first. |
| `createdAt` | timestamp | Server timestamp. |

Only students whose `role` is `admin` or `faculty`, or who carry the
`student_council` badge, can create a notice or change `pinned`. The author or a
college admin can delete one; there is no other edit. Rules read `/users/{uid}`
to check the role and badges, so the client cannot grant itself the permission.

Example:

```text
notices/<notice-id>
  collegeId: "demo-university"
  title: "Library closes at 8pm this week"
  body: "The main library shortens its hours for exam week."
  authorId: "<auth-uid>"
  authorName: "Ananya Rao"
  pinned: true
  createdAt: <server timestamp>
```

## `/events/{eventId}`

A campus event. Any verified student with a profile can host one. Two queries
feed the Events tab, both upcoming only and sorted by start time:

- **My College:** `where collegeId == my college, startsAt > now,
  order by startsAt, limit 10`.
- **Discover:** `where visibility == "public", startsAt > now,
  order by startsAt, limit 10`.

A category chip adds `where category == <value>` to either query.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Host's college. |
| `collegeName` | string | Copied from `/colleges` so Discover needs no extra read. |
| `hostId` | string | Firebase Auth UID. Must equal the caller. |
| `hostName` | string | Copied from the host's profile. |
| `title` | string | 1–100 characters. |
| `description` | string | Up to 2000 characters. |
| `category` | string | `tech`, `cultural`, `sports`, `workshop`, `career`, or `other`. |
| `bannerUrl` | string | Optional public `https://` link, up to 500 characters. |
| `venue` | string | 1–200 characters. |
| `startsAt` | timestamp | Start time. The tab lists only future events. |
| `endsAt` | timestamp | Must be at or after `startsAt`. |
| `capacity` | number | `0` means unlimited. |
| `registrationOpen` | boolean | Starts `true`; only the host changes it. |
| `visibility` | string | `college` (own college only) or `public` (every college). |
| `registeredCount` | number | Denormalized count of registrations. |
| `createdAt` | timestamp | Server timestamp. |

Rules let any verified student read a `public` event, and a `college` event only
when the reader's `collegeId` matches. Only the host edits the details, opens or
closes registration, or deletes the event. `registeredCount` may move by exactly
+1 or −1 and never past `capacity`.

## `/events/{eventId}/registrations/{uid}`

One student's registration. The document ID is the student's UID, so a student
can register only once.

| Field | Type | Notes |
|---|---|---|
| `uid` | string | Must equal the caller and the document ID. |
| `name` | string | Copied from the student's profile. |
| `username` | string | Copied from the student's profile. |
| `collegeId` | string | The student's college. |
| `createdAt` | timestamp | Server timestamp. |
| `checkedIn` | boolean | Starts `false`; only the event host changes it. |
| `checkInCode` | string | Random 12 characters (`A–Z` without `I`/`O`, `2–9`). Part of the ticket QR. |
| `checkedInAt` | timestamp or null | When the host checked the student in; `null` after an undo. |
| `checkedInBy` | string | Host UID that checked the student in; empty after an undo. |

Registering writes this document and increments the event's `registeredCount` in
one batch. Because both writes share the batch, `getAfter()` sees the new counter,
so rules can require that registration is open, that the event is visible to the
student, that the counter moved by exactly one, and that it stayed within
capacity. Unregistering deletes the document and decrements the counter by one in
the same batch. The app generates `checkInCode` at registration time.

The host reads the full list of registrations for their own event; every other
student can read only their own document. The host sees names and usernames,
others see just the count. Because `checkInCode` lives on this document, that
read rule is also what keeps a ticket code private to its owner and the host.

### Tickets and check-in

The attendee's ticket is a QR code that encodes one short string:

```text
CS1|{eventId}|{uid}|{checkInCode}
```

The app draws the code locally with ZXing from data it has already loaded, so the
ticket screen keeps working offline once it is open. While the screen is open the
window brightness is raised, and it is restored when the screen closes.

The host scans that string with CameraX and ML Kit. The host's device then reads
`/events/{eventId}/registrations/{uid}` and compares the stored `checkInCode`.
When it matches and `checkedIn` is `false`, the host writes `checkedIn = true`,
`checkedInAt`, and `checkedInBy` in one update. A repeat scan shows **Already
checked in**, and invalid or foreign codes show **Invalid ticket**. The host can
also search by username and tap **Check in** without the camera.

Rules allow only the event host to update a registration, only the three
check-in fields, and only `false → true` (check in) or `true → false` (undo). A
student can never set their own `checkedIn` flag.

The **Report** tab in Events lists the events the caller hosts (latest start
first, up to 50, filtered by `hostId` and the caller's `collegeId`). Opening one
shows an event report built from the event document and the host-only
registration listener: registered count, showed up, no-shows, attendance rate,
and the attendee list with **Check in** and **Undo** controls. No extra collection
is written for statistics.

### Event reminders

Reminders are local, not data: when a student registers, the app schedules one
WorkManager notification 24 hours before the start and one 1 hour before, skipping
times already in the past. Unregistering, deleting the event, or an event that has
already started cancels them. On every app start the app reloads the **Going**
list and replaces all scheduled reminders, which restores them after a reinstall
or reboot; at most 20 events are scheduled. Nothing about reminders is stored in
Firestore and nothing is sent from a server.

## `/resources/{resourceId}`

Notes, previous-year papers (PYQs), and general study resources share one
collection. Any verified student uploads; everything is visible to the uploader's
college only. Files are never uploaded: `linkUrl` points at a public `https://`
link the student pastes, for example a Google Drive file shared as "Anyone with
the link".

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Author's college. Only that college can read the resource. |
| `type` | string | `note`, `pyq`, or `resource`. The Learn segments filter on it. |
| `title` | string | 1–100 characters. |
| `description` | string | Optional, up to 500 characters. |
| `subject` | string | 1–60 characters. The Subject filter uses exact matches. |
| `department` | string | Optional, up to 60 characters. Informational only. |
| `semester` | number | 1–8. |
| `linkUrl` | string | Public `https://` link, up to 500 characters. Cleartext links are rejected. |
| `linkKind` | string | `pdf`, `doc`, `slides`, `image`, `video`, `website`, or `other`. |
| `tags` | array of strings | Up to 5 short tags. |
| `authorId` | string | Firebase Auth UID. Must equal the caller on create. |
| `authorName` | string | Copied from the author's profile. |
| `upvotedBy` | array of strings | UIDs that upvoted, at most one entry per student. |
| `score` | number | Always the size of `upvotedBy`; rules check both together. |
| `ratingSum` | number | Sum of the ratings below the resource. |
| `ratingCount` | number | Number of rating documents. |
| `bookmarkCount` | number | Number of students who bookmarked it. |
| `reportCount` | number | Starts at `0`; the report flow also writes `/reports`. |
| `examYear` | number | PYQs only, 1990–2100. Must be absent on notes and resources. |
| `examType` | string | PYQs only: `midterm`, `endsem`, `quiz`, or `other`. Must be absent otherwise. |
| `createdAt` | timestamp | Server timestamp. |

### Queries

Only one filter may be combined with `type` + `collegeId`. The supported
combinations are:

- No filter, sorted **New** or **Top**.
- `semester == n`, sorted **New** or **Top**.
- `subject == "..."`, sorted **New** or **Top**.
- `examYear == yyyy` (PYQs), sorted **New** or **Top**.
- `examType == "..."` (PYQs), sorted **New** or **Top**.
- Title search: a `title` range (`>= text`, `<= text + "\uF8FF"`) ordered by
  `title`. Sort and filters are hidden while searching, because a prefix range has
  to order by `title`.

Each page is 10 resources; **Load more** continues from the last document.
**Top** sorts by `score` and then `createdAt`, so equal scores stay stable. "My
uploads" reads `authorId == me` newest first (20 items); bookmarks are fetched by
Document ID with one `whereIn` and re-sorted to the saved order on the client.

The Subject and Year chips are built from the values already loaded on the screen
rather than from a separate collection. A filter the student picks stays active
while they page, so a subject with no loaded items only appears after it is seen
once.

### Rules

Creating requires a verified email, the caller's own `collegeId`, `authorId`
equal to the caller, `authorName` equal to the profile name, empty upvote and
counter fields, a server `createdAt`, and a well-formed https link. PYQ fields are
required for `type == "pyq"` and forbidden otherwise. Only the author can delete
or edit the text and link fields; the college, author, type, and counters are not
in the editable set.

`upvotedBy`/`score` may only change by adding or removing the caller's own UID,
and `score` must equal the list size. `ratingSum`/`ratingCount` may only change
together with a ratings document written in the same batch (checked with
`getAfter()` and the previous rating). `bookmarkCount` may only move by ±1 with the
matching `/users/{uid}/bookmarks/{resourceId}` document. `reportCount` goes up by
exactly one.

## `/resources/{resourceId}/ratings/{uid}`

One rating per student; the document ID is the rater's UID, so a second write is
an update rather than a second vote.

| Field | Type | Notes |
|---|---|---|
| `value` | number | 1–5 stars. |
| `createdAt` | timestamp | Server timestamp on the first rating; unchanged on edits. |

Only the rater can read or write their own rating; the resource shows the average.
Changing a rating rewrites `value` and leaves `createdAt` alone. A first rating
adds its value and one to `ratingCount`; a change adds only the difference and
keeps the count. The resource update and the rating write happen in one batch, so
`getAfter()` proves they belong together. Ratings cannot be deleted.

## `/users/{uid}/bookmarks/{resourceId}`

A saved Learn item. Document ID is the resource ID, so saving twice is a no-op.

| Field | Type | Notes |
|---|---|---|
| `resourceId` | string | Must equal the document ID. |
| `type` | string | `note`, `pyq`, or `resource`, copied for display. |
| `title` | string | Up to 100 characters, copied so the list needs no extra reads. |
| `createdAt` | timestamp | Server timestamp. |

Private to the owner. Creating or deleting one happens in the same batch as the
resource's `bookmarkCount` ±1, and the resource rules require that pairing.

## `/listings/{listingId}`

One marketplace listing. Listings are visible to the seller's college only. The
app connects students; it never handles payment or delivery, and `price` has no
currency unit — the number is shown exactly as the seller typed it.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Seller's college. Only that college can read the listing. |
| `sellerId` | string | Must equal the caller on create. |
| `sellerName` | string | Copied from the seller's profile. |
| `sellerUsername` | string | Copied from the seller's profile. |
| `title` | string | 1–100 characters. Search is a prefix range on this field. |
| `description` | string | Up to 1000 characters. |
| `category` | string | `books`, `furniture`, `electronics`, `clothing`, `stationery`, or `other`. |
| `dealType` | string | `sell`, `free`, or `exchange`. |
| `price` | number | Above zero only for `sell`; exactly `0` for `free` and `exchange`. |
| `condition` | string | `new`, `like_new`, `good`, or `fair`. |
| `imageUrls` | array of strings | Optional, at most 4 public `https://` links. |
| `pickupLocation` | string | Optional, up to 100 characters. |
| `status` | string | `available`, `reserved`, or `sold`. |
| `buyerId` | string | Absent until the seller marks it sold and names the buyer by username. |
| `wishlistCount` | number | Starts at `0`; moves by one with each wishlist entry. |
| `reportCount` | number | Starts at `0`; `/reports` holds the actual reports. |
| `createdAt` | timestamp | Server timestamp. |
| `expiresAt` | timestamp | `createdAt` + 60 days, re-checked by rules within a one-day clock tolerance. |

Browse queries combine `collegeId`, the status group, and at most **one** extra
filter (category, deal type, or condition), sorted **New** (`createdAt` desc) or
**Price low to high** (`price` asc, then `createdAt` desc), 10 per page. The
**Show sold** switch changes only the `in` list on `status`, so both modes share
the same indexes.

Search replaces the filters and the sort with a title-prefix range ordered by
`title` (10 results, no paging while searching). Expired listings and blocked
sellers are filtered in the app, because rules cannot filter list queries by
`request.time`.

The seller alone can edit the details, delete, move the status, and extend
`expiresAt`. Marking sold may name a buyer, whose UID is resolved from
`/usernames`; rules require a real same-college student and not the seller.

## `/users/{uid}/wishlist/{listingId}`

A saved listing, private to its owner.

| Field | Type | Notes |
|---|---|---|
| `listingId` | string | Must equal the document ID. |
| `title` | string | Copy of the listing title, so the list needs no extra reads. |
| `createdAt` | timestamp | Server timestamp. |

Adding or removing one entry runs in a batch with the listing's `wishlistCount +1`
or `−1`. Rules bound that change to exactly one, but cannot tie it to the
wishlist document.

## `/sellerReviews/{listingId}_{buyerId}`

A buyer's review of a seller for one sold listing. The document ID is
`{listingId}_{buyerId}`, so one listing gives one buyer one review.

| Field | Type | Notes |
|---|---|---|
| `sellerId` | string | Copied from the sold listing. |
| `buyerId` | string | Must equal the caller and the listing's `buyerId`. |
| `listingId` | string | The sold listing. |
| `value` | number | 1–5 stars. |
| `comment` | string | Optional, up to 200 characters. |
| `createdAt` | timestamp | Server timestamp. |

Creating a review requires a sold listing whose named buyer is the caller (and
not the seller), and it runs in one batch with the seller's stats update. Reviews
cannot be edited or deleted. Only the buyer and the seller can read one.

## `/sellerStats/{sellerId}`

A seller's rating aggregate, kept out of `/users` so only the review path writes
it. Readable by the seller's college, which is what shows the average on listings
and on the public profile.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | The seller's college. |
| `ratingSum` | number | Sum of the review values. |
| `ratingCount` | number | Number of reviews. |

The document is created empty (zeroes) in the same batch as the seller's first
listing. A review may only move it by `+1` count and `+1..+5` sum.

## `/doubts/{doubtId}`

A question asked in the Learn tab. Any verified student in the same college can
ask, answer, and upvote.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Asker's college. Only that college can read the doubt. |
| `authorId` | string | Firebase Auth UID. Must equal the caller on create. |
| `authorName` | string | Copied from the asker's profile. |
| `title` | string | 1–120 characters. |
| `body` | string | 1–1500 characters. |
| `subject` | string | 1–60 characters. The Subject filter uses exact matches. |
| `department` | string | Optional, up to 60 characters. |
| `semester` | number | 1–8. |
| `imageUrls` | array of strings | Optional, at most 3 public `https://` links. |
| `status` | string | `open` or `solved`. |
| `acceptedAnswerId` | string | Absent while open; set when the asker accepts an answer. |
| `answerCount` | number | Starts at `0`; moves by one with each answer. |
| `upvotedBy` | array of strings | Students who upvoted, at most one entry each. |
| `score` | number | Always the size of `upvotedBy`. |
| `reportCount` | number | Starts at `0`; `/reports` holds the actual reports. |
| `createdAt` | timestamp | Server timestamp. |

Queries combine `collegeId` with the Open/Solved chips and at most **one** extra
filter (semester or subject), sorted **New** (`createdAt` desc) or **Top**
(`score` desc, then `createdAt` desc), 10 per page.

Accepting is one batch: the doubt gets `status = "solved"` and
`acceptedAnswerId`, the chosen answer gets `accepted = true`, and a previously
accepted answer gets `accepted = false`. Rules require all three, require the
answer to belong to this doubt, and refuse an answer written by the asker. The
accepted answer cannot be deleted, so a solved doubt never loses its proof.

## `/doubts/{doubtId}/answers/{answerId}`

| Field | Type | Notes |
|---|---|---|
| `authorId` | string | Must equal the caller on create. |
| `authorName` | string | Copied from the profile. |
| `body` | string | 1–1500 characters. |
| `imageUrls` | array of strings | Optional, at most 2 public `https://` links. |
| `upvotedBy` | array of strings | One entry per student. |
| `score` | number | Always the size of `upvotedBy`. |
| `accepted` | boolean | Starts `false`; only the asker toggles it. |
| `createdAt` | timestamp | Server timestamp. |

Adding an answer writes the answer and `answerCount + 1` in one batch; deleting
one writes the delete and `answerCount − 1`. The list reads the newest 50 answers
and shows the accepted one first, then the highest scored. "My answers" is one
collection-group query on `authorId` (newest first, 20 items).

## `/tutors/{uid}`

One tutor profile per student. The document ID is the student's UID, so a student
can publish only their own profile. Inactive tutors stay readable but leave the
list.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Owner's college; only that college can read it. |
| `name` | string | Copied from the profile on create. |
| `username` | string | Copied from the profile on create. |
| `subjects` | array of strings | Up to 8. The Subject filter uses `array-contains`. |
| `bio` | string | Up to 300 characters. |
| `availability` | string | Up to 200 characters of free text, for example `Weekends 5-8 pm`. |
| `mode` | string | `online`, `in_person`, or `both`. |
| `active` | boolean | Off hides the tutor from the list. |
| `sessionsCompleted` | number | Starts at `0`; +1 when the tutor completes a request. |
| `ratingSum` | number | Sum of the review values. |
| `ratingCount` | number | Number of reviews. |
| `createdAt` | timestamp | Server timestamp. |

The list is `collegeId == mine, active == true`, newest first, 10 per page, with
an optional `subjects` array-contains filter. Only the owner edits the profile
fields and `active`.

## `/tutorRequests/{requestId}`

One session request from a student to a tutor.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | The tutor's college. |
| `tutorId` | string | Tutor's UID. Must differ from the student. |
| `studentId` | string | Must equal the caller on create. |
| `studentName` | string | Copied from the student's profile. |
| `tutorName` | string | Copied from the tutor document. |
| `subject` | string | 1–60 characters, normally one of the tutor's subjects. |
| `message` | string | Optional, up to 300 characters. |
| `preferredTime` | string | Optional, up to 100 characters. |
| `status` | string | `pending`, `accepted`, `declined`, `completed`, or `cancelled`. |
| `createdAt` | timestamp | Server timestamp. |
| `updatedAt` | timestamp | Server timestamp on every status change. |

Only the two students on the request can read it. Status moves only forward and
only for the right side: the tutor accepts or declines a pending request, the
tutor completes an accepted one, and the student cancels a pending or accepted
one. A student may have at most **3 pending** requests; the app checks that before
creating one, but rules cannot count documents (see the limitations below).

## `/tutorReviews/{requestId}`

The student's rating of a completed session. The document ID is the request ID, so
one session gets at most one review.

| Field | Type | Notes |
|---|---|---|
| `tutorId` | string | Copied from the request. |
| `studentId` | string | Must equal the caller. |
| `value` | number | 1–5 stars. |
| `comment` | string | Optional, up to 200 characters. |
| `createdAt` | timestamp | Server timestamp. |

Creating a review requires a completed request that belongs to the caller, and it
runs in one batch with the tutor's `ratingSum + value` and `ratingCount + 1`.
Reviews cannot be edited or deleted. Read access is limited to the two students on
the request.

## `/boards/{boardId}`

A message board for one college. The app creates the three starter boards
`<collegeId>_general`, `<collegeId>_study`, and `<collegeId>_campus` on first
open. A college admin (`role: "admin"` in `/users/{uid}`) can add topic boards
from the board list; the app picks the document ID. Boards are also managed in
the Firebase console (see `docs/SETUP.md`).

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Must match the document ID in `/colleges`. Only that college can read the board. |
| `name` | string | Shown in the board list, sorted alphabetically. |
| `description` | string | Optional one-line explanation. |
| `moderatorIds` | array of strings | UIDs allowed to pin, delete, restore hidden anonymous items, and reveal anonymous authors on this board. May be empty. |
| `createdAt` | timestamp | When the board was added in the console. |

Suggested console starter boards: `General`, `Hostel`, `Placements`, `Memes`.

Example:

```text
boards/general
  collegeId: "demo-university"
  name: "General"
  description: "Anything campus-related."
  moderatorIds: ["<auth-uid>"]
  createdAt: <timestamp>
```

Reads and the board list are limited to students in `collegeId`, so boards never
appear in another college. A verified student of the college can create the three
starter boards with their fixed names and descriptions. An admin of the college
can create a topic board with a name of 1–60 characters and a description of up
to 300 characters; its `collegeId` must be the admin's own college, and a starter
board ID cannot be reused. Nobody can rename, delete, or change `moderatorIds`
from the app. The console bypasses rules, which is how the owner manages
existing boards and moderators.

## `/boards/{boardId}/threads/{threadId}`

A discussion thread. The board query orders pinned threads first, then by
`createdAt` (New) or `score` (Top), 10 per page.

| Field | Type | Notes |
|---|---|---|
| `boardId` | string | Must equal the board document ID in the path. |
| `collegeId` | string | Author's college; the read rule is scoped to it. |
| `authorId` | string | Firebase Auth UID. Present only on normal threads; anonymous threads must omit it. |
| `authorName` | string | Copied from the author's profile. Present only on normal threads. |
| `title` | string | 1–120 characters. |
| `body` | string | Up to 2000 characters. |
| `score` | number | Always `upvotedBy.size() - downvotedBy.size()`. |
| `upvotedBy` | array of strings | UIDs that upvoted. |
| `downvotedBy` | array of strings | UIDs that downvoted. |
| `commentCount` | number | Incremented by one in the comment batch. |
| `createdAt` | timestamp | Server timestamp. |
| `pinned` | boolean | Starts `false`; only a board moderator can change it. |
| `isAnonymous` | boolean | `true` for a Ghost Mode thread, `false` for a normal one. |
| `anonAlias` | string | The alias shown instead of a name. Only present when anonymous. |
| `reportCount` | number | Anonymous reports on this thread. At 3 the app hides it from normal users. |

Normal threads require `authorId` to equal the caller and `authorName` to match
their profile. Anonymous threads must not contain either field at all; rules
reject them. The real author is stored separately in
`/ghostIdentities/{threadId}` (see below).

A student has at most one vote: they can appear in `upvotedBy` or
`downvotedBy`, never both. Voting runs in a transaction that rewrites both lists
and recomputes `score`. Rules require the score to equal the list difference and
only allow the caller's own UID to be added or removed, so a modified client
cannot change another student's vote or fake the score.

## `/boards/{boardId}/threads/{threadId}/comments/{commentId}`

A nested reply. Depth 0 is a top-level comment; replies go up to depth 3.

| Field | Type | Notes |
|---|---|---|
| `authorId` | string | Firebase Auth UID. Present only on normal comments; anonymous comments must omit it. |
| `authorName` | string | Copied from the author's profile. Present only on normal comments. |
| `body` | string | 1–500 characters. |
| `parentId` | string or null | `null` for a top-level comment, otherwise the parent comment ID. |
| `depth` | number | `0`–`3`. Must be the parent's depth plus one. |
| `score` | number | Always `upvotedBy.size() - downvotedBy.size()`. |
| `upvotedBy` | array of strings | UIDs that upvoted. |
| `downvotedBy` | array of strings | UIDs that downvoted. |
| `createdAt` | timestamp | Server timestamp. |
| `isAnonymous` | boolean | `true` for a Ghost Mode comment. |
| `anonAlias` | string | Alias shown instead of a name. Only present when anonymous. |
| `reportCount` | number | Anonymous reports on this comment. At 3 the app hides it from normal users. |

Anonymous comments omit `authorId` and `authorName`; the private identity is
`/ghostIdentities/{commentId}`. The alias is reused from
`/ghostAliases/{threadId}_{uid}`, so a student keeps one alias per thread.

Rules check that a reply's parent exists in the same thread and is exactly one
level shallower, so the depth field cannot be faked. Adding a comment writes the
comment and increments the thread's `commentCount` in one batch.

Deleting a comment with replies is blocked in the repository so replies are not
orphaned; delete the replies first. Deleting a thread leaves its comments
unreachable because the read rule requires the thread to exist.

## Ghost Mode records

Ghost Mode keeps the public thread or comment authorless and stores the private
link in separate documents. The app writes the public item and its private
records in one Firestore batch. Rules can enforce the shape and access of each
document, but they cannot read another document written in the same batch, so
the pairing itself is a client responsibility (see the limitations at the end).

### `/ghostIdentities/{itemId}`

The private link between an anonymous item and its real author. The document ID
is the thread ID for an anonymous thread and the comment ID for an anonymous
comment.

| Field | Type | Notes |
|---|---|---|
| `uid` | string | Real author's Firebase Auth UID. |
| `collegeId` | string | Author's college; must match the caller. |
| `boardId` | string | Board that contains the item. |
| `threadId` | string | The containing thread; equal to `itemId` for a thread. |
| `type` | string | `thread` or `comment`. |
| `createdAt` | timestamp | Server timestamp, written with the public item. |

Readable only by a moderator of `boardId`. The author cannot read their own
identity document; rules still use it to prove ownership for deletes. The app
deletes it in the same batch as the public item. If it is missing, only a
moderator can delete the orphaned public item.

### `/ghostAliases/{threadId}_{uid}`

One alias per student per thread, so anonymous comments in the same thread keep
the same name.

| Field | Type | Notes |
|---|---|---|
| `uid` | string | Must equal the caller. |
| `threadId` | string | Thread the alias belongs to. |
| `alias` | string | Random name such as `Quiet Panda 42`, 3–40 characters. |
| `createdAt` | timestamp | Server timestamp. |

Readable and creatable only by the owner; never updated or deleted by the app.
The alias is also copied onto each anonymous item because list queries cannot
join collections.

### `/ghostLimits/{uid}_{yyyyMMdd}`

The daily anonymous allowance: at most five anonymous threads and comments per
student per UTC day.

| Field | Type | Notes |
|---|---|---|
| `uid` | string | Must equal the caller. |
| `date` | string | UTC date as `yyyyMMdd`. |
| `count` | number | Starts at 1; each anonymous write adds exactly 1, never above 5. |
| `updatedAt` | timestamp | Server timestamp. |

Readable only by the owner. Rules allow create with `count == 1` and update
with `count == old + 1`, capped at 5. The app reads the counter and writes the
increment in the same batch as the anonymous item.

### `/boards/{boardId}/threads/{threadId}/ghostReports/{reporterUid}`

A report of an anonymous thread or comment. The document ID is the reporter's
UID, so each student can report an item once.

| Field | Type | Notes |
|---|---|---|
| `reporterId` | string | Must equal the caller. |
| `itemId` | string | Thread ID or comment ID. |
| `itemType` | string | `thread` or `comment`. |
| `reason` | string | `spam`, `harassment`, `hate_speech`, `misinformation`, or `other`. |
| `details` | string | Optional text, up to 500 characters. |
| `createdAt` | timestamp | Server timestamp. |

The reporter must be in the same college, and the reported item must be
anonymous. The app also increments the item's `reportCount` by 1 in the same
batch. At `reportCount >= 3` the item is labelled **Hidden pending review** in
moderator views and filtered out for everyone else. Reports are write-only from
the app. A moderator can restore the item (reset `reportCount` to 0) or delete
it. Restoring keeps the report documents, so the same reporters cannot report it
again.

### `/revealLogs/{logId}`

An audit record for a moderator revealing an anonymous author. The document ID
is auto-generated.

| Field | Type | Notes |
|---|---|---|
| `moderatorUid` | string | Must equal the caller. |
| `boardId` | string | Board where the reveal happened. |
| `itemId` | string | Anonymous thread or comment ID. |
| `reason` | string | Required, 1–500 characters. |
| `createdAt` | timestamp | Server timestamp. |

Create-only for a moderator of `boardId`, and only when the matching ghost
identity exists. Readable only by board moderators; never updated or deleted.
The app writes the log first and only then reads the identity and profile, so a
failed audit write reveals nothing.

## `/blocks/{blockId}`

A one-way block created by a student. Document ID is
`{blockerUid}_{blockedUid}`, which makes create/delete idempotent.

| Field | Type | Notes |
|---|---|---|
| `blockerId` | string | The student who blocked someone. Must equal the caller. |
| `blockedId` | string | The blocked student. |
| `createdAt` | timestamp | Server timestamp. |

Blocks are private: only the blocker can read them. The feed, story bar, post
detail, board thread list, thread comments, and the Learn lists hide content from
blocked students on the client.

## `/sosAlerts/{alertId}`

A Campus SOS alert. The document ID is the student's UID, so a student has one
alert document: a new SOS overwrites the previous one, and only after it was
cancelled or resolved. That is the app's one-live-alert rule.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | The sender's college. Only that college's safety staff can read it. |
| `userId` | string | The sender's UID. Must equal the document ID and the caller. |
| `userName` | string | Copied from the profile. |
| `username` | string | Copied from the profile. |
| `phone` | string | The profile's `emergencyContactPhone`, or empty. |
| `latitude` | number | Optional, from the phone's last known location. Absent when location was not allowed. |
| `longitude` | number | Optional, as above. |
| `locationNote` | string | Typed text such as `Library 2nd floor`, up to 200 characters. |
| `status` | string | `active`, `acknowledged`, `resolved`, or `cancelled`. |
| `acknowledgedBy` | string or null | UID of the staff member who acknowledged it; `null` before that. |
| `acknowledgedByName` | string | That staff member's name, or empty. |
| `createdAt` | timestamp | Server timestamp. |
| `updatedAt` | timestamp | Server timestamp on every change. |

Rules allow the owner to create with `status = "active"` and to cancel an active
alert (`active → cancelled`, nothing else changes). Starting a new alert over a
cancelled or resolved one rewrites every field and is checked like a create.
Security and admins can only move `active → acknowledged → resolved`; they cannot
create, edit the other fields, or delete an alert. Reads are limited to the owner
and to security/admin in the alert's college, and a missing document is readable
so the app can check whether the student has an alert.

## `/campusAlerts/{alertId}`

A college-wide safety broadcast written by security or an admin.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Everyone in this college can read it. |
| `title` | string | 1–100 characters. |
| `body` | string | 1–500 characters. |
| `severity` | string | `info`, `warning`, or `urgent`. |
| `authorId` | string | Must equal the caller. |
| `authorName` | string | Copied from the profile. |
| `authorBadge` | string | `security` or `admin`, matching the author's role or badge. |
| `createdAt` | timestamp | Server timestamp. |
| `expiresAt` | timestamp | Optional. The app hides an expired alert; there is no scheduled delete. |

Read by the whole college, created and deleted only by security or admins in that
college. There is no update rule; a wrong alert is deleted and reposted. The Home
banner shows the newest unexpired urgent alert and can be dismissed for the rest
of the session.

## `/reports/{reportId}`

A moderation report. Reporters cannot read reports back. Security and admins in
the same college read and triage them in the Moderation screen.

| Field | Type | Notes |
|---|---|---|
| `reporterId` | string | Must equal the caller. |
| `reportedUserId` | string | Author of the reported content. |
| `collegeId` | string | The reporter's college, written by the app. Required for a moderator to see it. |
| `targetType` | string | `post`, `comment`, `story`, `user`, `thread`, `board_comment`, `event`, `resource`, `doubt`, `doubt_answer`, `listing`, `career_post`, or `job_post`. |
| `targetId` | string | Document ID of the reported item (or the UID for a user). |
| `reason` | string | `spam`, `harassment`, `hate_speech`, `misinformation`, or `other`. |
| `details` | string | Optional text, up to 500 characters. |
| `status` | string | `open` on create; a moderator sets `reviewed` or `dismissed`. |
| `resolutionNote` | string | Optional, up to 200 characters, written with the status. |
| `reviewedBy` | string | The moderator's UID, written with the status. |
| `reviewedAt` | timestamp | Server timestamp, written with the status. |
| `createdAt` | timestamp | Server timestamp. |

A moderator update may change only those four fields, must set the status to
`reviewed` or `dismissed`, and must write their own UID. Reports from before the
Safety iteration have no `collegeId`, so no college moderator can list them; they
stay in the console (and can be deleted there).

Named threads and board comments use `/reports` with `targetType` `thread` or
`board_comment`; events, resources, doubts, answers, listings, career posts, and
job posts use `event`, `resource`, `doubt`, `doubt_answer`, `listing`,
`career_post`, or `job_post`. Anonymous items use the separate `/ghostReports`
path below so the real author is never needed for the write.

## `/alumniProfiles/{uid}`

One profile per alumnus, written only by that alumnus. Readable by everyone in the
same college and shown in the Alumni directory. Name, username, college,
department, and graduation year are copied from `/users/{uid}` and are immutable
here.

| Field | Type | Notes |
|---|---|---|
| `uid` | string | Equals the document ID. |
| `collegeId` | string | From the user profile. Immutable. |
| `name` / `username` | string | Copied from the user profile at save time. |
| `company` | string | Up to 80 characters. |
| `jobTitle` | string | Up to 80 characters. |
| `industry` | string | Up to 60 characters, stored lowercase; the directory filter matches it exactly. |
| `location` | string | Up to 80 characters. |
| `expertise` | array of strings | Up to 8, trimmed lowercase. |
| `bio` | string | Up to 500 characters. |
| `linkedinUrl` | string | Empty, or a public `https://` link up to 200 characters. |
| `openToMentor` | bool | Shows the **Open to mentor** chip and allows mentorship requests. |
| `graduationYear` | number | Copied from the user profile. |
| `department` | string | Copied from the user profile. |
| `createdAt` / `updatedAt` | timestamp | Server timestamps. |

Only an account whose role is `alumni` can create or edit its own document. An
update touches only company, title, industry, location, expertise, bio, the
LinkedIn link, `openToMentor`, and `updatedAt`.

## `/mentorRequests/{requestId}`

A mentorship request from one student to one alumnus in the same college.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | The student's college. |
| `mentorId` | string | An `alumniProfiles` document in the same college with `openToMentor = true`. |
| `studentId` | string | Must equal the caller, and the caller must still be a student. |
| `mentorName` / `studentName` | string | Copied from the two profiles. |
| `topic` | string | 1–100 characters. |
| `message` | string | Up to 500 characters. |
| `status` | string | `pending`, `accepted`, `declined`, `completed`, or `cancelled`. |
| `sessionNote` | string | Empty on create; the alumnus may add up to 500 characters when marking the request completed. Both sides see it. |
| `createdAt` / `updatedAt` | timestamp | Server timestamps. |

Transitions: `pending` → `accepted` or `declined` (mentor), `accepted` →
`completed` (mentor, with the note), `pending` or `accepted` → `cancelled`
(student). The app stops a student at two pending requests; rules cannot count
documents, so that limit is a client check.

## `/careerPosts/{postId}`

Career advice, an AMA, or a story written by an alumnus and read by the college.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Author's college. |
| `authorId` / `authorName` | string | Must match the alumnus writing it. |
| `title` | string | 1–120 characters. |
| `body` | string | Up to 2000 characters. |
| `kind` | string | `advice`, `ama`, or `story`. |
| `upvotedBy` | array of strings | Starts empty; each student adds or removes only their own UID. |
| `score` | number | Always `upvotedBy.size()`. |
| `commentCount` | number | Moves by one with each comment write. |
| `createdAt` | timestamp | Server timestamp. Newest-first only. |

### `/careerPosts/{postId}/comments/{commentId}`

Flat comments: `authorId`, `authorName`, `body` (1–500 characters), and
`createdAt`. Anyone in the college may comment, and only the comment's author may
delete their own comment. The post's `commentCount` is increased or decreased in
the same batch; rules check the one-step change but cannot see the comment
document itself.

## `/jobPosts/{postId}`

A job, internship, or referral shared with the college by an alumnus, faculty
member, or admin.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Author's college. |
| `authorId` / `authorName` | string | Must match the caller's profile. |
| `authorRole` | string | The caller's role: `alumni`, `faculty`, or `admin`. |
| `company` | string | 1–80 characters. |
| `title` | string | 1–100 characters. |
| `description` | string | 1–1500 characters. |
| `type` | string | `internship`, `full_time`, or `referral`. |
| `location` | string | Up to 80 characters. |
| `applyUrl` | string | Empty, or a public `https://` link up to 200 characters. |
| `contactNote` | string | Up to 200 characters. |
| `status` | string | `open`; the author may set `closed`. |
| `createdAt` | timestamp | Server timestamp. |
| `expiresAt` | timestamp | 60 days after creation, with a one-day rule tolerance. The app hides expired posts. |

Only the author closes or deletes a post. Expiry is enforced on the client because
a Firestore list rule cannot filter on `request.time`.

## `/follows/{followId}`

## `/follows/{followId}`

The follow graph. Document ID is `{followerUid}_{followeeUid}`.

| Field | Type | Notes |
|---|---|---|
| `followerId` | string | Must equal the caller. |
| `followeeId` | string | The student being followed. |
| `createdAt` | timestamp | Server timestamp. |

Following is the app's "known contact" signal for messaging. A direct chat opens
immediately when either student follows the other; otherwise it starts as a
message request. Each student can read only edges they are on (as follower or
followee); rules check both directions with `exists()`, which does not need read
access.

## `/chats/{chatId}`

A one-to-one conversation or a group chat. Direct chats use the deterministic ID
`dm_{uidA}_{uidB}` with the two UIDs sorted, so a pair cannot have two
conversations. Creating a direct chat requires both students to have the same
`collegeId`; group members are checked by the client only (see
[`docs/SECURITY.md`](SECURITY.md)).

| Field | Type | Notes |
|---|---|---|
| `type` | string | `direct` or `group`. |
| `title` | string | Group name, 1–60 characters. Empty for direct chats. |
| `members` | array of strings | The whole access model: only these UIDs can read or write. Maximum 50. |
| `memberNames` | map of string to string | Display names by UID, so the inbox needs no profile reads. |
| `admins` | array of strings | Group admins. Always a subset of `members`, never empty for a group. Empty for direct chats. The creator starts as the only admin and can promote others. |
| `createdBy` | string | Creator UID. |
| `status` | string | `accepted` or `request`. |
| `requestedBy` | string | UID that started a pending request, otherwise empty. |
| `lastMessage` | map | `{senderId, senderName, type, text, at}`; `text` is a 140-character preview. |
| `lastMessageAt` | timestamp | Sorts the inbox. Set on create so a new chat appears immediately. |
| `readAt` | map of string to timestamp | Per-member read marker used for receipts and the unread dot. |
| `mutedBy` | array of strings | UIDs that muted the chat. |

The inbox query is `whereArrayContains("members", myUid),
orderBy("lastMessageAt", desc), limit 50`.

### Message requests

A direct chat starts as `status: "request"` when neither student follows the
other. Only `requestedBy` can write messages while it is pending. The recipient
accepts (status becomes `accepted`) or declines (the chat document is deleted, so
the pair can start again later; the messages under it become unreachable). Rules require a pending request to be created by
its sender and an accepted direct chat to have a follow edge in either direction,
so the request flow cannot be skipped by writing the status directly.

### Read receipts and typing

Read receipts use `readAt[myUid]`, set to the server timestamp when the student
opens the conversation or a new message arrives. A message counts as read by a
member when their marker is at or after that message's `createdAt`. The inbox
shows an unread dot when the newest message is newer than the marker.

Typing is a short-lived subcollection document per member with a single
`updatedAt` timestamp. Clients show a name for 8 seconds after the last update and
ignore stale markers. There is no Cloud Function to clean escaped markers, and
none is needed: they are ignored once stale and reused on the next update.

## `/chats/{chatId}/messages/{messageId}`

| Field | Type | Notes |
|---|---|---|
| `senderId` | string | Firebase Auth UID. |
| `senderName` | string | Copied from the sender's profile when the message is sent. |
| `type` | string | `text` or `image`. |
| `text` | string | Up to 2000 characters; empty only for image messages. |
| `imageUrl` | string | An `https://` link or a compressed JPEG data value of at most 144 KB. |
| `createdAt` | timestamp | Server timestamp. |

A message is exactly one kind: `text` needs non-empty `text` and an empty
`imageUrl`; `image` needs an `https://` link (the caption may be empty). Rules
reject cleartext links.

A thread loads the newest 100 messages, ordered newest first in the query and
displayed oldest first. Sending writes the message, the chat preview, and deletes
the sender's typing marker in one batch. Messages are immutable.

## `/chats/{chatId}/typing/{memberUid}`

| Field | Type | Notes |
|---|---|---|
| `updatedAt` | timestamp | Server timestamp, rewritten while the member types. |

Only the owner of the path can write it, and only members of the chat can read it.

## `/users/{uid}/devices/{registrationId}`

An FCM registration token for one device, written by the app so a trusted sender
can target it. Owner-only.

| Field | Type | Notes |
|---|---|---|
| `token` | string | FCM registration token; equal to the document ID. |
| `platform` | string | Always `android`. |
| `updatedAt` | timestamp | Last time the token was registered. |

## `/users/{uid}/settings/preferences`

One document per student holding privacy choices and a server-side mirror of the
notification switches. The local DataStore copy is what the app runs on; this
document is the owner's record and the only place rules can read privacy from.

| Field | Type | Notes |
|---|---|---|
| `messagePrivacy` | string | `everyone` or `followers`. Defaults to `everyone` when the document is missing. |
| `profileVisibility` | string | Always `college`; the app offers no other value because rules cannot enforce one. |
| `showTyping` | boolean | Controls only this student's typing indicator. |
| `ghostDefault` | boolean | Whether the board composer's **Post anonymously** switch starts on. |
| `notifyMessages` | boolean | Chat push receiver switch. |
| `notifyEvents` | boolean | Event reminder switch; also cancels or reschedules the WorkManager reminders. |
| `notifyCampusAlerts` | boolean | Stored for a future alert sender; campus alerts are in-app today. |
| `notifySos` | boolean | Security and admins only; SOS always ignores quiet hours. |
| `notifyMentorship` | boolean | Stored for a future mentorship sender. |
| `quietHoursEnabled` | boolean | Turns the quiet window on or off. |
| `quietStart`, `quietEnd` | number | Minutes after midnight, `0`–`1439`. |
| `updatedAt` | timestamp | Must equal the server time on every write. |

Owner-only for read, create, update, and delete. Direct-chat creation reads the
recipient's document through a rule helper, so **followers only** is enforced by
the database, not just the screen. The notification mirror is a merge write so a
toggle change does not erase the privacy fields.

## Account deletion

The delete screen re-authenticates with the password, then removes the owner's
data in this order: device tokens, bookmarks, wishlist, settings (including the
preferences document), tutor profile, alumni profile, follow edges where the
student is the follower, blocks where the student is the blocker, the username
reservation, optionally the student's own posts, stories and listings (up to 100
of each), then `/users/{uid}`, and finally the Firebase Auth user. A failed step
is skipped and reported; the Auth user is last so a partial cleanup still leaves a
way to sign in and retry.

Rules allow each of those deletes only for the owner. Comments, messages,
registrations, mentor requests, and other students' copies are not deleted. Even
with the optional content switch, a student's displayed name can remain on old
comments and messages, which is why the screen says **Your posts may remain under
your name.**

The data export is built on the device from the owner's own profile, preferences
and karma ledger (up to 100 entries) and shared as a JSON file through Android's
share sheet. It is not stored in Firestore.

## `/pushQueue/{jobId}`

A pending push notification. The sender writes it right after a message commit,
using the message ID as the document ID so the same message cannot be queued
twice. Rules require that message to exist and to have been sent by the caller in
this chat, so a job cannot notify a chat without a message.

| Field | Type | Notes |
|---|---|---|
| `chatId` | string | Chat the message belongs to. |
| `senderId` | string | Must equal the caller and be a chat member. |
| `createdAt` | timestamp | Server timestamp; the relay drains oldest first. |
| `expireAt` | timestamp | Now + 24 hours; a TTL policy removes undrained jobs. |

There is deliberately no notification text here: the relay reads the message
named by the job ID for the sender name and preview, so a queue write cannot forge
notification copy. Clients cannot read the queue. The trusted relay uses the Admin
SDK, which bypasses rules, so no client needs read access to the queue or to other
students' device tokens. See `docs/PUSH.md`.

## `/partnerPosts/{postId}`

A study or project partner request, visible to the author's college only. Lists
are `collegeId == mine, kind == study|project`, newest first, 10 per page, with an
optional `subject == "..."` filter.

| Field | Type | Notes |
|---|---|---|
| `collegeId` | string | Author's college. Immutable. |
| `authorId` | string | Must equal the caller on create. |
| `authorName` | string | Copied from the author's profile. |
| `authorUsername` | string | Copied from the author's profile. |
| `kind` | string | `study` or `project`. |
| `title` | string | 1–100 characters. |
| `description` | string | Up to 500 characters. |
| `subject` | string | 1–60 characters. The Subject filter uses exact matches. |
| `skillsNeeded` | array of strings | Up to 6 short skills. |
| `availability` | string | Up to 100 characters of free text. |
| `teamSize` | number | Project posts only, 2–8. Study posts must not have the field at all. |
| `status` | string | `open` or `closed`. Only the author changes it. |
| `requestCount` | number | Starts at `0` and only ever grows by one with a new request. |
| `createdAt` | timestamp | Server timestamp. |

The list shows both statuses with a **Closed** chip so one query covers open and
closed posts. **My posts** reads `authorId == me`, newest first, 20 items.

**Suggested for you** is computed on the client from the first page only: +2 for
each of the student's skills or interests found in the post's subject or
`skillsNeeded`, +1 when their department appears in that same text, then the four
highest scores. No extra query is made.

Only the author can close, reopen, or delete a post. Adding a request writes the
request and `requestCount + 1` in one batch, and `getAfter()` proves the pairing.
Withdrawing a request deletes it but leaves the counter, so the number means
"requests received".

## `/partnerPosts/{postId}/requests/{uid}`

One student's request to join a post. The document ID is the requester's UID, so
each student can ask once.

| Field | Type | Notes |
|---|---|---|
| `uid` | string | Must equal the caller and the document ID. |
| `name` | string | Copied from the requester's profile. |
| `username` | string | Copied from the requester's profile. |
| `message` | string | Up to 300 characters; may be empty. |
| `status` | string | `pending`, `accepted`, or `declined`. |
| `createdAt` | timestamp | Server timestamp. |

Readable by the requester and the post's author. Only the author accepts or
declines, and only while the request is `pending`. A requester can withdraw only
a pending request: an accepted one stays as the evidence behind partner karma.
After acceptance the app shows a **Message** button that opens the normal direct
chat.

## `/karmaLedger/{entryId}`

One karma award. Entries are create-only and readable only by the student who
received the karma, so the history cannot be edited or erased from the app.

| Field | Type | Notes |
|---|---|---|
| `userId` | string | Receiver. Must differ from the actor. |
| `collegeId` | string | Receiver's college; must equal the actor's college. |
| `delta` | number | Fixed by `reason`: 1, 2, 5, or 10. |
| `reason` | string | `answer_accepted` (+10), `doubt_answer_upvote` (+1), `resource_upvote` (+1), `tutor_session_completed` (+5), `partner_accepted` (+2), `seller_review` (+2). |
| `refType` | string | `doubt_answer`, `resource`, `tutor_request`, `partner_post`, or `listing`. |
| `refId` | string | The item that caused the award, up to 200 characters. |
| `actorId` | string | Must equal the caller. |
| `createdAt` | timestamp | Server timestamp. |

The document ID is `{reason}_{refId}_{actorId}`, so the same action can never pay
twice: the second write would be an update, and updates are refused. Un-upvoting,
withdrawing, or deleting never removes an entry or lowers karma.

### How an award is written

`KarmaAwarder` appends three writes to the batch or transaction that performs the
action (accept an answer, upvote, review, accept a partner request), so the action
and the award land together:

1. the ledger entry above;
2. `/karmaDaily/{receiverId}_{yyyyMMdd}` with `count + 1` and `total + delta`;
3. the receiver's `users.karma + delta`.

The ledger create rule re-checks the whole thing with `getAfter()`: the receiver's
karma must equal its previous value plus exactly `delta` in the same commit, the
actor must be the caller, the receiver must be another student in the same
college, and `delta` must be the fixed amount of the reason.

The app skips the award when the receiver is the actor, when the receiver is
missing, when the same entry already exists, or when the daily total would pass
30.

## `/karmaDaily/{receiverId}_{yyyyMMdd}`

The daily award counter. It exists so the app can stop at +30 karma per receiver
per day.

| Field | Type | Notes |
|---|---|---|
| `userId` | string | The receiver. |
| `collegeId` | string | The receiver's college. |
| `date` | string | UTC date as `yyyyMMdd`; also part of the document ID. |
| `count` | number | Number of awards that day. |
| `total` | number | Karma awarded that day, never above 30. |
| `updatedAt` | timestamp | Server timestamp. |

Rules bound every step: create starts at `count = 1` with a total of at most 10,
an update must be `count + 1` with a total that rises by at most 10 and never
passes 30, and the ID must be `userId + "_" + date`. They cannot prove the
matching ledger entry exists, because its ID is not derivable from this document.

### Karma levels and flair

Levels and flairs are client constants (`core/karma/KarmaPolicy.kt`) and cost
nothing:

- Levels: 0–24 **Newbie**, 25–99 **Helper**, 100–249 **Contributor**,
  250–499 **Mentor**, 500+ **Legend**.
- Flairs: **Early Bird** at 25, **Night Owl** at 50, **Bookworm** at 100,
  **Code Monkey** at 200. The owner stores one in `users.flair` or clears it;
rules check only that their own karma has reached it.

The leaderboard is `collegeId == mine, order by karma desc, limit 20`, and **My
karma** reads the newest 30 entries with `userId == me`.

## Access summary

| Collection | Read | Create | Update | Delete |
|---|---|---|---|---|
| `/colleges` | anyone | nobody | nobody | nobody |
| `/users/{uid}` | owner + same college | owner, student defaults | owner editable fields + `graduationMonth` + `flair`; owner `student` → `alumni` once after graduation; owner `karma` must stay unchanged; another same-college student may raise only `karma` by a fixed step | owner (account deletion) |
| `/usernames/{username}` | signed-in | signed-in, if free and owned | nobody | owner |
| `/posts/{postId}` | same college | author, valid author fields | author edit; likes; comment count +1 | author |
| `/posts/{postId}/comments` | same college | same college, one-level parent | nobody | nobody |
| `/stories/{storyId}` | same college | author, expiry within 25h | viewers add only themselves to `seenBy` | author |
| `/notices/{noticeId}` | same college | admin, faculty, or student council | pin only, privileged students | author or college admin |
| `/events/{eventId}` | public events: anyone signed in; college events: same college | any verified student as host | host details, host registration on/off, counter ±1 | host |
| `/events/{eventId}/registrations` | own document or the event host | open, visible event, +1 counter, within capacity, 12-character code | host check-in only: `checkedIn`, `checkedInAt`, `checkedInBy` | own document, −1 counter |
| `/resources/{resourceId}` | same college | author fields, https link, zeroed counters, PYQ fields only for PYQs | author text/link edit; own upvote; rule-checked rating, bookmark, and report counters | author |
| `/resources/{resourceId}/ratings` | own rating only | owner only, value 1–5 | owner only, value change | nobody |
| `/users/{uid}/bookmarks` | owner only | owner only, `resourceId` = document ID | nobody | owner only |
| `/doubts/{doubtId}` | same college | asker fields, https links, `open`, zeroed counters | own upvote; asker accepts (rule-checked counters) | asker |
| `/doubts/{doubtId}/answers` | same college | same college, author fields, `accepted = false` | own upvote; asker sets `accepted` (batch with the doubt) | answer author, if not accepted |
| `/tutors/{uid}` | same college | owner only, profile fields, zeroed counters | owner profile and `active`; +1 completed session; rating counters +1 | owner |
| `/tutorRequests/{requestId}` | the two students | student, `pending`, names from the profiles | status transitions only (see above) | nobody |
| `/tutorReviews/{requestId}` | the two students | student after a completed request, value 1–5 | nobody | nobody |
| `/listings/{listingId}` | same college | seller fields, https links, price rules, `available` | seller details, status/buyer, expiry extension; wishlist ±1; report +1 | seller |
| `/users/{uid}/wishlist` | owner only | owner only, `listingId` = document ID | nobody | owner only |
| `/sellerReviews/{listingId}_{buyerId}` | buyer and seller | the named buyer of a sold listing, value 1–5 | nobody | nobody |
| `/sellerStats/{sellerId}` | same college | seller only, zeroed counters | rating counters +1 count, +1..+5 sum | nobody |
| `/boards/{boardId}` | same college | starter boards by same-college students; topic boards by same-college admins with their own `collegeId` | nobody | nobody |
| `/boards/{boardId}/threads` | same college | same college, named or anonymous author fields, score 0, unpinned | own vote; comment count +1; moderator pin; ghost report +1 | author (by `authorId` or ghost identity) or board moderator |
| `/boards/{boardId}/threads/{threadId}/comments` | same college | same college, depth = parent + 1, max 3, named or anonymous | own vote; ghost report +1 | author (by `authorId` or ghost identity) or board moderator |
| `/boards/{boardId}/threads/{threadId}/ghostReports` | nobody | same college, anonymous item, one per reporter | nobody | nobody |
| `/ghostIdentities/{itemId}` | board moderators | same college, identity fields, batch-written | nobody | author or board moderator |
| `/ghostAliases/{threadId_uid}` | owner only | owner only, ID must match thread and UID | nobody | nobody |
| `/ghostLimits/{uid_date}` | owner only | owner only, `count` starts at 1 | owner only, +1 and max 5 | nobody |
| `/revealLogs/{logId}` | board moderators | board moderator, identity must exist, reason required | nobody | nobody |
| `/blocks/{blockId}` | blocker only | blocker only | nobody | blocker only |
| `/sosAlerts/{alertId}` | owner + college security/admin (missing document readable) | owner only, ID = UID, `active` | owner cancel; owner restart after a finished alert; security/admin status chain | nobody |
| `/campusAlerts/{alertId}` | same college | security/admin, `authorBadge` matching the caller | nobody | security/admin |
| `/reports/{reportId}` | same-college security/admin | signed-in, `open`, reporter's college | security/admin: `status`, `resolutionNote`, `reviewedBy`, `reviewedAt` | nobody |
| `/alumniProfiles/{uid}` | same college | owner, role `alumni`, copied identity fields, bounded text, https link | owner: editable fields and `updatedAt` only | nobody |
| `/mentorRequests/{requestId}` | the student and the mentor | student only, a mentor who is open in the same college, `pending`, empty note | mentor accepts/declines/completes; student cancels | nobody |
| `/careerPosts/{postId}` | same college | alumni only, bounded text, zeroed counters | own upvote; comment count ±1 | author |
| `/careerPosts/{postId}/comments` | same college | same college, 1–500 characters | nobody | comment author |
| `/jobPosts/{postId}` | same college | alumni, faculty, or admin, bounded fields, https link, expiry window, `open` | author closes (`status = closed`) | author |
| `/follows/{followId}` | edges involving caller | follower only, ID must match | nobody | follower only |
| `/chats/{chatId}` | members only | creator, direct or group rules | members: own read marker, own mute, preview, admin/member changes, accept request | pending requests only |
| `/chats/{chatId}/messages` | members only | members with valid sender fields; request sender while pending | nobody | nobody |
| `/chats/{chatId}/typing` | members only | owner only | owner only | owner only |
| `/users/{uid}/devices` | owner only | owner only | owner only | owner only |
| `/users/{uid}/settings/preferences` | owner only | owner only, fixed shape | owner only, fixed shape | owner only |
| `/pushQueue/{jobId}` | nobody | chat member, job ID must be their own message | nobody | nobody |
| `/partnerPosts/{postId}` | same college | author fields, `open`, zero counter | author status; request count +1 with the requester's new request | author |
| `/partnerPosts/{postId}/requests` | requester and post author | requester only, `pending`, +1 counter | post author accepts or declines a pending request | requester, while pending |
| `/karmaLedger/{entryId}` | receiver and the actor who created it | actor only, receiver in the same college, fixed delta, paired with `users.karma` via `getAfter()` | nobody | nobody |
| `/karmaDaily/{receiverId_date}` | same college | actor only, `count = 1`, total ≤ 10 | +1 count, total ≤ 30 | nobody |

`resource == null` is allowed on the two karma collections and on partner posts
and requests, so the app can read a document it is about to create (or one that
was deleted) without a permission error; a missing document still returns
`exists() == false`.

## Indexes

`firestore.indexes.json` contains the composite indexes:

| Collection | Fields | Used by |
|---|---|---|
| `posts` | `collegeId` asc, `createdAt` desc | Paginated college feed |
| `stories` | `collegeId` asc, `createdAt` desc | Story bar |
| `stories` | `collegeId` asc, `authorId` asc, `createdAt` asc | Story viewer |
| `chats` | `members` array-contains, `lastMessageAt` desc | Chat inbox |
| `boards` | `collegeId` asc, `name` asc | Board list |
| `threads` | `collegeId` asc, `pinned` desc, `createdAt` desc | Board threads, New sort |
| `threads` | `collegeId` asc, `score` desc, `createdAt` desc | Board threads, Top sort |
| `revealLogs` | `boardId` asc, `createdAt` desc | Moderation audit review by board and time |
| `notices` | `collegeId` asc, `pinned` desc, `createdAt` desc | Notices list, pinned first |
| `events` | `collegeId` asc, `startsAt` asc | My College events, all categories |
| `events` | `collegeId` asc, `category` asc, `startsAt` asc | My College events, category chip |
| `events` | `visibility` asc, `startsAt` asc | Discover, all categories |
| `events` | `visibility` asc, `category` asc, `startsAt` asc | Discover, category chip |
| `registrations` (collection group) | `uid` asc, `createdAt` desc | My registered events |
| `resources` | `collegeId`, `type`, `createdAt` desc | Learn lists, New |
| `resources` | `collegeId`, `type`, `score` desc, `createdAt` desc | Learn lists, Top |
| `resources` | `collegeId`, `type`, `title` asc | Title-prefix search |
| `resources` | `collegeId`, `type`, `semester`, `createdAt` desc | Semester filter, New |
| `resources` | `collegeId`, `type`, `semester`, `score` desc, `createdAt` desc | Semester filter, Top |
| `resources` | `collegeId`, `type`, `subject`, `createdAt` desc | Subject filter, New |
| `resources` | `collegeId`, `type`, `subject`, `score` desc, `createdAt` desc | Subject filter, Top |
| `resources` | `collegeId`, `type`, `examYear`, `createdAt` desc | PYQ year filter, New |
| `resources` | `collegeId`, `type`, `examYear`, `score` desc, `createdAt` desc | PYQ year filter, Top |
| `resources` | `collegeId`, `type`, `examType`, `createdAt` desc | PYQ exam type filter, New |
| `resources` | `collegeId`, `type`, `examType`, `score` desc, `createdAt` desc | PYQ exam type filter, Top |
| `resources` | `authorId`, `createdAt` desc | My uploads |
| `doubts` | `collegeId`, `createdAt` desc | Doubts, all statuses, New |
| `doubts` | `collegeId`, `score` desc, `createdAt` desc | Doubts, all statuses, Top |
| `doubts` | `collegeId`, `status`, `createdAt` desc | Open or Solved, New |
| `doubts` | `collegeId`, `status`, `score` desc, `createdAt` desc | Open or Solved, Top |
| `doubts` | `collegeId`, `semester`, `createdAt` desc | Semester filter, New |
| `doubts` | `collegeId`, `semester`, `score` desc, `createdAt` desc | Semester filter, Top |
| `doubts` | `collegeId`, `subject`, `createdAt` desc | Subject filter, New |
| `doubts` | `collegeId`, `subject`, `score` desc, `createdAt` desc | Subject filter, Top |
| `doubts` | `collegeId`, `status`, `semester`, `createdAt` desc | Open/Solved + semester, New |
| `doubts` | `collegeId`, `status`, `semester`, `score` desc, `createdAt` desc | Open/Solved + semester, Top |
| `doubts` | `collegeId`, `status`, `subject`, `createdAt` desc | Open/Solved + subject, New |
| `doubts` | `collegeId`, `status`, `subject`, `score` desc, `createdAt` desc | Open/Solved + subject, Top |
| `doubts` | `authorId`, `createdAt` desc | My doubts |
| `answers` (collection group) | `authorId`, `createdAt` desc | My answers |
| `tutors` | `collegeId`, `active`, `createdAt` desc | Active tutors |
| `tutors` | `collegeId`, `active`, `subjects` array-contains, `createdAt` desc | Tutor subject filter |
| `tutorRequests` | `studentId`, `updatedAt` desc | Requests I sent |
| `tutorRequests` | `tutorId`, `updatedAt` desc | Requests I received |
| `listings` | `collegeId`, `status`, `createdAt` desc | Browse, New |
| `listings` | `collegeId`, `status`, `price` asc, `createdAt` desc | Browse, price |
| `listings` | `collegeId`, `status`, `category`, `createdAt` desc | Category, New |
| `listings` | `collegeId`, `status`, `category`, `price` asc, `createdAt` desc | Category, price |
| `listings` | `collegeId`, `status`, `dealType`, `createdAt` desc | Deal type, New |
| `listings` | `collegeId`, `status`, `dealType`, `price` asc, `createdAt` desc | Deal type, price |
| `listings` | `collegeId`, `status`, `condition`, `createdAt` desc | Condition, New |
| `listings` | `collegeId`, `status`, `condition`, `price` asc, `createdAt` desc | Condition, price |
| `listings` | `collegeId`, `status`, `title` | Title search |
| `listings` | `sellerId`, `createdAt` desc | My listings |
| `partnerPosts` | `collegeId`, `kind`, `createdAt` desc | Partner lists, New |
| `partnerPosts` | `collegeId`, `kind`, `subject`, `createdAt` desc | Partner subject filter, New |
| `partnerPosts` | `authorId`, `createdAt` desc | My posts |
| `requests` (collection group) | `uid`, `createdAt` desc | My requests |
| `users` | `collegeId`, `karma` desc | Karma leaderboard |
| `users` | `collegeId`, `skills` array-contains, `name` asc | Discover students by skill |
| `karmaLedger` | `userId`, `createdAt` desc | My karma history |
| `sosAlerts` | `collegeId`, `status`, `updatedAt` desc | Live SOS list and SOS history |
| `campusAlerts` | `collegeId`, `createdAt` desc | Campus alerts list |
| `campusAlerts` | `collegeId`, `severity`, `createdAt` desc | Home urgent banner |
| `reports` | `collegeId`, `createdAt` desc | Moderator report queue |
| `alumniProfiles` | `collegeId`, `name` | Alumni directory, no filter |
| `alumniProfiles` | `collegeId`, `industry`, `name` | Directory, industry filter |
| `alumniProfiles` | `collegeId`, `openToMentor`, `name` | Directory, open-to-mentor filter |
| `mentorRequests` | `studentId`, `createdAt` desc | Mentorship I sent |
| `mentorRequests` | `mentorId`, `createdAt` desc | Mentorship I received |
| `careerPosts` | `collegeId`, `createdAt` desc | Career list, New |
| `jobPosts` | `collegeId`, `status`, `createdAt` desc | Jobs list, all types |
| `jobPosts` | `collegeId`, `status`, `type`, `createdAt` desc | Jobs list, one type filter |

Feed comments and board comments only order by `createdAt`, which Firestore
indexes automatically. Block lookups filter only on `blockerId`. Ghost reports
are written one document at a time and are not queried by the app. Event
registrations for one event order by `createdAt` alone, which is automatic.

## Future notes

- `avatarUrl` is intentionally empty until avatar support is added. No Firebase
  Storage is used.
- `badges` is read-only from the client. `karma` only grows through the ledger
  amounts described above, and `flair` is a free cosmetic unlock.
- Image fields hold an external `https://` link of at most 500 characters or a
  compressed JPEG as `data:image/jpeg;base64,…`. The project uses no Firebase
  Storage. When `CLOUDINARY_CLOUD_NAME` and `CLOUDINARY_UPLOAD_PRESET` are set in
  the git-ignored `local.properties`, the picker uploads the compressed JPEG to
  Cloudinary through an unsigned preset and stores the returned
  `https://res.cloudinary.com/...` link, which uses the same `https://` field
  rule; the inline JPEG is the fallback when the upload fails or is not
  configured. The photo picker scales and compresses the image first: 256 px and
  24 KB for avatars (`avatarUrl`), 1024 px and 144 KB for every other field, so
  an inline encoded value stays at or below 32,023 and 192,023 characters. Four
  full-size photos stay below the 1 MiB document limit. This includes
  `avatarUrl`: the profile header shows the photo when set and falls back to
  initials while it loads, on failure, or when the field is empty.
- Reports are readable in the app only by security and admins in the reporter's
  college. Students still cannot read a report back, and console access remains
  the way to review anything the app cannot show.
- Chat history is a fixed newest-100 window. Loading older pages needs a cursor
  query and is a documented follow-up, not an unbounded listener.
- Chat push is receive-only on the client. FCM sending needs a trusted sender
  with a service-account credential, so the app queues jobs in `/pushQueue` and the
  optional relay in `docs/PUSH.md` delivers them with the Admin SDK. Credentials
  never ship in the app. `/users/{uid}/devices` holds the tokens it targets.
- Firebase 25.1 deprecated FCM registration tokens in favour of Firebase
  Installation IDs. The app still stores tokens because they remain co-supported
  and are what a console test sender targets; migrating is a follow-up.

## Learn limitations

Learn runs on Firestore rules and client batches, with no trusted server:

- **Links are not scanned.** Rules only check that `linkUrl` starts with
  `https://`. A student can paste a phishing page, an infected file, or adult
  content, and the app cannot tell. A dead Drive link also looks the same as a
  live one. Moderation is manual through **Report** and the `/reports` queue.
- **Counters are bound to documents, not to intent.** A rating or bookmark moves
  its counter only together with the matching rating or bookmark document, but
  nothing proves the student opened the link before rating it, and nothing stops
  a throwaway account in the same college from adding one more five-star rating.
- **`reportCount` has no per-student guard.** Rules accept a +1 from any student
  who can read the resource, and cannot prove the same student did not repeat it.
  The counter is informational; the `/reports` documents are the real queue.
- **Deleting a resource does not cascade.** Its `/ratings` documents stay behind
  (unreachable), and other students' bookmark documents stay too; the bookmark
  list reads the resources themselves, so deleted items simply stop appearing.
- **Search is a prefix only.** Searching matches titles that start with the typed
  text, not words in the middle, and the Subject and Year chips come from the
  values already loaded rather than from a keywords index.
- **Karma is not built.** Upvotes and opening a link do not award anything yet;
  the repository and detail screen carry TODOs for the Collab + Karma iteration.

## Marketplace limitations

There is no payment, escrow, delivery, or dispute handling: the app only connects
a buyer and a seller, and everything else happens between them. Without a
trusted server:

- **Nothing proves a deal happened.** The seller marks an item sold, so a fake
  "sale" is possible, and the named buyer can review it.
- **Fake reviews from throwaway accounts** are possible for any sold listing; rules
  check the listing, the buyer, and the value range, not whether money moved.
- **Rating counters are only bounded.** Rules see `ratingCount + 1` and a
  `ratingSum` rise of 1–5, not which review document was written (the review ID is
  built from the listing ID), so a modified client could add up to 5 without a
  review. A real review still requires a sold listing.
- **Wishlist counts can drift.** Rules allow exactly ±1 per write but cannot tie
  the change to the wishlist document, so repeated writes could inflate a count.
- **Scams are not detected.** There is no image scanning, no seller verification
  beyond the college, and no report review in the app. Unrealistic prices, stolen
  photos, or advance-payment requests have to be handled with `/reports` and
  human review in the Firebase console.
- **Expired listings are hidden in the app only.** Rules cannot filter list
  queries by `request.time`, so pagination may occasionally return fewer than ten
  items on a page full of expired listings.
- **Search is prefix-only**, matches titles exactly as typed from the start, and
  is limited to ten results while searching.
- **Blocked sellers are filtered in the app**, not by rules, so blocking hides
  their listings in the list but not on a direct link.
- **Karma is not built.** Posting, selling, and buying award nothing yet.

## Doubt solving and tutoring limitations

Doubts and tutoring are enforced by Firestore rules and client batches, with no
trusted server:

- **Three pending requests are app-side only.** Rules can check a request's own
  fields but cannot count a student's other pending requests, so a modified client
  can open more than three. The app refuses the fourth.
- **Tutor rating counters are loosely bound.** Rules can require
  `ratingCount + 1` and a `ratingSum` rise of 1 to 5, but they cannot see which
  review document was written in the batch (the review ID is the request ID, which
  the tutor rule cannot name). A modified client can therefore add up to 5 to a
  tutor's rating sum without a real completed session. Real reviews always come
  from a completed request.
- **Fake reviews from throwaway accounts** are possible once a session is
  completed: rules check the request and the value range, not who the student is.
  Nothing here proves a session actually happened.
- **Counters can be nudged within their rules.** An answer's author can still
  delete their own unaccepted answer at any time, and any student can report the
  same item repeatedly; `reportCount` has no per-student guard and is only
  informational.
- **Accepting trusts the asker's device.** Rules prove that the account asked the
  question, that the answer belongs to it, and that the answer is not their own,
  but not that the answer really solved anything.
- **Answers are read through their doubt.** The answers block reads the parent
  doubt to check the college. That is one document read per answer evaluated,
  which is why answers are capped at 50 per doubt.
- **Deleting a doubt leaves its answers behind.** Firestore has no cascade and
  the app does not delete subcollections, so those answer documents stay in the
  database unreachable from the UI.
- **No edit screens.** A doubt, an answer, a tutor profile's identity fields, and
  a review are not editable after posting (the tutor can edit subjects, bio,
  availability, mode, and active). Delete and repost instead.
- **No notifications.** A tutor is not notified of a request and a student is not
  notified of an accepted answer; both are found in the app.
- **Karma is not built.** Upvotes, accepted answers, and completed sessions do not
  award anything yet; the repository carries TODOs for the Collab + Karma
  iteration.

## Events limitations

Events and registrations are enforced by Firestore rules and client batches. The
Spark plan has no trusted server, so these gaps remain:

- **Counter binding.** Rules cannot tell which registration document produced a
  `registeredCount` change, only that the counter moved by one and stayed within
  capacity. A modified client can move the counter without a matching
  registration document (within the capacity limit). The app always writes both
  in one batch.
- **Capacity race.** Two students registering at the same moment can both pass
  the `getAfter()` capacity check on their own batch in rare cases, because rules
  evaluate each write independently. Small overflows are possible on a free
  project; the app also pre-checks capacity before registering.
- **Check-in trust.** `checkInCode` lives in Firestore, so the host's own device
  is trusted to compare it. Rules prove the account is the host, but they cannot
  prove the scanned string was genuine; a modified host client could mark any
  registration checked in. The host already has that power legitimately, so this
  is a trust boundary rather than a hole.
- **Shared tickets.** A screenshot of a ticket can be sent to someone else. The
  only mitigation is the `checkedIn` check: the second person sees **Already
  checked in**, and the host can compare the name on the screen.
- **Reminders are device-local.** WorkManager may deliver a reminder a few minutes
  late, and a reinstall or a cleared app data loses them until the next app start
  reschedules from the **Going** list. No server is involved, by design.
- **Deleting an event** leaves its registrations unreachable rather than deleting
  them, because Firestore has no cascade and the app does not delete subcollections.
- **Notice roles.** `role` and `badges` are read-only from the client and set in
  the Firebase console, so the privilege check is only as trustworthy as the
  console data.

## Ghost Mode limitations

Ghost Mode is enforced by Firestore rules and client batches, not by a trusted
server. The project runs on the Spark plan and does not use Cloud Functions, so
these gaps are intentional and should be closed before a high-stakes deployment:

- **No server-side pairing.** Rules cannot read documents written in the same
  batch. The app creates the public item, identity, alias, limit increment, and
  ghost report together, but rules cannot prove those documents belong together.
  A modified client can skip or alter the private pieces within what each rule
  allows.
- **Daily limit.** Rules allow only +1 and cap the counter at 5, but they cannot
  prove the increment belongs to a public post, and they only check that `date`
  is eight characters. A modified client can skip the limit document or choose a
  different date. The app uses the UTC date so normal clients agree on the day.
- **Hidden is a client filter.** Rules do not hide items with
  `reportCount >= 3`; denying those reads would break list queries. The app
  filters them for normal users and shows **Hidden pending review** to
  moderators, but a same-college modified client could still fetch a hidden
  document directly.
- **Report counter.** A reporter increments `reportCount` by exactly one, but
  rules cannot verify that the matching `ghostReports` document was written. A
  modified client can inflate a counter without a report.
- **Reveal audit.** `/revealLogs` is create-only and reads the identity after the
  log write, so a failed log fails the reveal. The log records the reason and
  item, but nothing can prevent a moderator from revealing without a serious
  report; the audit trail is the accountability mechanism.
- **No audit UI.** Reveal logs and ghost reports are reviewed in the Firebase
  console or with a trusted admin tool, not inside the student app.
- **Alias matching.** The app shows the delete control for your anonymous item by
  comparing aliases. Rules still enforce real ownership through
  `/ghostIdentities`; a rare alias collision could show the control without
  granting permission.

## Collab and karma limitations

Partner posts and karma run on Firestore rules and client batches, with no trusted
server. Karma must therefore stay cosmetic:

- **Karma farming with throwaway accounts is possible.** A verified account in the
  same college can upvote, accept, or review another student's items as often as
  the app allows, and each action pays its fixed amount. The +30/day cap per
  receiver and the small fixed amounts bound the damage per account, but nothing
  proves an action was genuine.
- **The daily cap is only half enforced.** Rules cannot derive today's date, so
  they cannot name `/karmaDaily/{receiverId}_{today}` from a ledger write and
  cannot require that document to exist. They bound it instead: create with
  `count = 1` and total ≤ 10, update with `count + 1` and total ≤ 30. A modified
  client can skip the counter entirely.
- **The user document is bounded, not paired.** `users.karma` may only stay the
  same or rise by 1, 2, 5, or 10, and never falls. Rules cannot name the ledger
  entry that pays it (the ID contains the reason, the item, and the actor), so a
  modified client could add karma without writing one — its own, or another
  same-college student's, because the actor has to write the receiver's document.
  The strict half is the ledger create rule: when an entry is written, the
  receiver's karma must rise by exactly that delta in the same commit, the actor
  must be the caller, and receiver and actor must be different students.
- **Removals never take karma back.** Un-upvoting, withdrawing a partner request,
  or deleting an item leaves the ledger and the karma untouched. Karma is a quiet
  record of what happened, not a balance that goes up and down.
- **`requestCount` only grows.** A withdrawn request is deleted but the post's
  counter stays, so it counts requests received, not requests waiting.
- **Leaderboard ranks can be gamed.** It is a plain `karma desc` query over
  `/users` in one college: blocked or inactive accounts still appear, and nothing
  checks who earned what.
- **Flair is cosmetic.** The owner may set a flair their karma has reached, and
  nothing is spent. Lowering karma is impossible from the client, but the Firebase
  console bypasses rules and can change any field.
- **Existing profiles need one re-save.** Skills are stored lowercase now. A
  profile saved before this change keeps its original casing and is not found by
  **Discover students** until the student opens **Edit profile** and saves once.
- **Partner discovery is exact.** A skill search matches the stored lowercase tag
  exactly (`kotlin`, not `kotlin android`), and the list shows only the first 10
  matches per page with **Load more**.
- **Blocked students are not filtered here.** Discover and partner lists do not
  hide blocked classmates; only the feed, boards, Learn, and market do.

## Safety limitations

Campus SOS, campus alerts, and report triage run on Firestore rules and the open
app. They are not an emergency service:

- **No background push without a server.** Security staff see an alert only while
  their app is open (the shell keeps a realtime listener) or through the optional
  owner-run push relay in `docs/PUSH.md`, which was built for chat and does not
  understand SOS jobs. A closed app receives nothing, and the alert waits in
  Firestore until someone opens the Moderation or Safety screen.
- **The OS can still hide the notification.** The SOS channel is high priority and
  vibrates, but Do Not Disturb, muted notifications, or a denied notification
  permission can silence it; the app falls back to a vibration when it can.
- **Location can be faked.** Coordinates come from the phone's last known fix and
  are written by the client. A modified client can send any coordinates or none,
  and a stale fix can be minutes or hours old. The typed note is the only other
  location signal.
- **One live alert per account is a rule, not an identity check.** Anyone with a
  verified college account can send alerts, including a bad account. There is no
  per-day SOS limit, no confirmation from security, and no way to prove the person
  is in danger. Repeated false alerts can only be handled by removing the account
  in the console.
- **Status history is thin.** An alert keeps only its latest `acknowledgedBy` and
  `updatedAt`; the app does not record a timeline of acknowledgements, and a
  resolved alert cannot be reopened.
- **Report triage trusts the moderator's account.** Rules prove the caller is
  security or an admin in the report's college, not that the decision was fair.
  `resolutionNote` is free text and is not shown to the reporter.
- **Old reports are invisible.** Reports written before `collegeId` existed cannot
  be listed or opened by a college moderator; clear or review them in the console.
- **Campus alerts expire in the app only.** `expiresAt` is filtered on the client;
  there is no server-side delete, so the document stays readable (and countable)
  after it disappears from the list.
- **Badges are console data.** `role` and `badges` cannot be written by the client,
  which is the security boundary, but anyone with console access can grant them.
  Treat console access as the moderator trust root.

## Alumni limitations

Alumni status, mentorship, career posts, and jobs run on Firestore rules and the
phone. They are useful, not authoritative:

- **No scheduled conversion.** Rules cannot run on a timer and the Spark plan has
  no Cloud Functions. A student becomes alumni the next time they open the app
after their graduation month; until then they keep the student role and see the
student screens. The rule uses the server's `request.time`, so changing the
phone clock does not help.
- **Graduation data is self-entered.** `graduationYear` and `graduationMonth` are
  typed by the student (the month defaults to May). A wrong year can make an
  account alumni early or late. Rules check that the date has passed, not that it
  is true, so an admin should verify sensitive cases in the console.
- **One-way from the client.** A user can only move `student` → `alumni`; there is
  no path back and no way to become faculty or admin from the app. A console edit
  bypasses this, as with every other role.
- **Alumni keeps the college scope.** Alumni still read their college's feed,
  boards, notices, events, market, and the Alumni area because access follows
  `collegeId`, not `role`. They cannot send SOS alerts, post anonymously on
  boards, or create tutor requests; those writes now require `role == "student"`.
- **The mentorship limit is client-side.** Rules can prove the caller is a student
  and the mentor is an open alumnus in the same college, but they cannot count a
  student's pending requests. A modified client can exceed two pending requests.
- **Mentors and jobs are not verified.** Nobody checks that an alumnus really works
  where they say, that a mentor is willing, or that a job exists. A post can be
  closed or deleted by its author, but there is no employer verification, no
  application tracking, and no background removal of expired jobs.
- **Directory filtering is exact and one at a time.** Industry is matched exactly
  against the stored lowercase value, and the screen allows either an industry or
  **Open to mentor**, not both. Sorting is by name, so a page boundary that falls
  inside a group of identical names can skip the rest of that group.
- **Moderation is manual.** Career posts and jobs use the existing report flow
  (`targetType` `career_post` or `job_post`); a college moderator must review them
  in the console or the Moderation screen. There is no automatic takedown.

## Settings and deletion limitations

Settings run on the phone plus one owner-only document. The limits follow from
that:

- **Privacy is partly enforced by rules.** `followers only` is checked when a
  direct chat is created, so a modified client cannot open that chat. Profile
  visibility has only the `college` value, which existing read rules already
  enforce. Typing status is a client courtesy: turning it off stops the honest app
  from writing markers, not a modified client.
- **Notification switches are local.** Chat, event and SOS builders read them, and
  quiet hours are evaluated on the phone's clock. A push from a server still
  arrives over FCM; the app suppresses the notification, but the sender cannot know
  about quiet hours without reading this document server-side.
- **Two switches have no sender.** `notifyCampusAlerts` and `notifyMentorship` are
  stored for a future sender. Campus alerts show as an in-app banner today, and no
  mentorship notification exists yet.
- **The export is built on the phone.** It contains the profile, the preferences
  document, local settings and up to 100 karma entries. It is not a full account
  archive: posts, comments, messages, listings and registrations are not included.
- **Deletion is partial by design.** The ordered cleanup covers owner-deletable
  documents only. Comments, messages, registrations, mentorship requests, and
  follow edges where the student is the followee stay. The optional content switch
  deletes at most 100 posts, 100 stories and 100 listings in one page each.
- **No new index.** Blocked users is one `blockerId` query plus profile reads by
  document ID, which Firestore indexes automatically. `firestore.indexes.json` did
  not change.
