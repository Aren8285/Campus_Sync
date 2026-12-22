# Campus Sync — Roadmap

Update this checklist in the same change as the work it describes. Keep completed items
ticked and add new work here instead of leaving TODOs in code.

## Iteration 0 — Project skeleton

- [x] Gradle: Google Services plugin, Hilt with KSP, version catalog entries
- [x] Firebase BoM with Auth, Firestore, and Analytics
- [x] Navigation Compose, Hilt Navigation Compose, Lifecycle ViewModel Compose
- [x] Coil, DataStore Preferences, material-icons-extended
- [x] Package layout: `core`, `data`, `domain`, and 12 feature packages
- [x] Placeholder Screen + ViewModel for every feature package
- [x] Hilt Application class and single `MainActivity`
- [x] Material 3 light/dark theme
- [x] Bottom navigation: Home, Events, Learn, Market, Profile
- [x] Shared `UiState`, `LoadingView`, `ErrorView`, `EmptyView`
- [x] Hilt module providing `FirebaseAuth` and `FirebaseFirestore`
- [x] Starter `firestore.rules` (own `/users/{uid}` document only)
- [x] `AGENTS.md`, roadmap, and `.gitignore` updates

## Iteration 1 — Authentication, college selection, and profiles

- [x] Welcome, sign-up, login, and forgot-password screens
- [x] College list loaded from Firestore with a sign-up dropdown
- [x] College email-domain validation against the selected college
- [x] Email verification email, resend, and verification gate
- [x] Session gate: welcome, verify, onboarding, or main tabs
- [x] Auth repository with friendly Firebase error messages
- [x] Onboarding: username, department, year, graduation year, bio, skills, interests
- [x] Unique usernames via `/usernames/{username}` in the same batch as the profile
- [x] Profile tab with initials avatar, edit screen, public profile, and logout
- [x] Optional profile photo through a public `https://` link, with initials as
      the loading/failure fallback
- [x] 300-character bio cap enforced in the form and in rules
- [x] Firestore rules for colleges, users, and username reservations
- [x] `docs/SETUP.md` and `docs/DATA_MODEL.md`
- [ ] Automated tests for auth, repositories, and validation (follow-up)

## Iteration 2 — Feed, stories, and safety

- [x] Create post with text and up to four external image links
- [x] College-scoped, paginated feed with pull-to-refresh and "Load more"
- [x] Like/unlike and delete-own-post actions
- [x] Comments with one-level threaded replies and a comment count
- [x] Share post through the Android share sheet
- [x] Stories with text or image, 24-hour `expiresAt`, and client filtering
- [x] Story viewer with progress bars and a "Seen by" count
- [x] Story cleanup through a Firestore TTL policy on `stories.expiresAt`
      (no Cloud Functions on the Spark plan)
- [x] Block and report student, post, and comment actions
- [x] `/reports` moderation reports (write-only at first; the Safety iteration
      gave them a college and a moderator queue)
- [x] Firestore rules and composite indexes for `/posts`, comments, `/stories`,
      `/blocks`, and `/reports`
- [ ] Automated tests for pagination, comment threading, and story expiry
      (follow-up)

## Iteration 3 — Events

- [x] College notices on the Events tab: pinned first, 10 per page, "Load more"
- [x] Notice writing, pinning, and deletion limited to admins, faculty, and
      student-council members through `/users/{uid}` role and badge checks
- [x] Events tab with **My College**, **Discover**, and **Going** lists, category
      chips, upcoming-only results, and 10 per page
- [x] Public events readable across colleges; college events stay in their college
- [x] Event detail with banner, host, venue, and a live countdown
      ("2d 04h 12m", **Live now**, **Ended**)
- [x] Create and edit event form with date and time pickers and a capacity
- [x] Registration and unregistration in one batch with `registeredCount`
- [x] Rules use `getAfter()` to require open registration, a visible event, a ±1
      counter, and capacity
- [x] Host view of registered students; other students see only the count
- [x] "My registered events" list and "Add to calendar" through the system intent
- [x] Event reports reuse the existing report flow (`targetType: "event"`)
- [x] Rules and indexes for `/notices`, `/events`, and `/events/{id}/registrations`
- [x] QR ticket: 12-character `checkInCode` per registration, "My ticket" screen
      with a locally drawn QR, and raised screen brightness while it is open
- [x] Host scanner with CameraX and bundled ML Kit QR decoding, a 3-second repeat
      guard, and clear **Checked in**, **Already checked in**, and **Invalid
      ticket** results
- [x] Manual username check-in when the camera is unavailable
- [x] Checked-in badge, "18 / 32 checked in" count, and **Undo** for the host
- [x] Host-only check-in rules for `checkedIn`, `checkedInAt`, and `checkedInBy`
- [x] **Report** tab in Events: each organizer sees their own hosted events and
      opens an event report with registered, showed-up, no-show, and attendance
      rate numbers plus per-student **Check in** and **Undo** controls
- [x] Local WorkManager reminders 24 hours and 1 hour before an event, cancelled
      on unregister or delete, and rescheduled at app start (max 20 events)
- [x] New approved libraries (CameraX, bundled ML Kit barcode scanning, ZXing,
      WorkManager) documented in `docs/DECISIONS.md`
- [ ] Event reminder on/off toggle in Settings (TODO left in `SettingsScreen`)
- [ ] Server-enforced registration counter and capacity race (rules cannot bind a
      counter change to a specific registration document; see `docs/DATA_MODEL.md`)
- [ ] Check-in that does not trust the host device (would need a signed ticket or
      a server to verify the code)
- [ ] Search and date-range filters beyond the category chips
- [ ] Attendance export (CSV or share sheet) from the event report
- [ ] Report totals across all hosted events on one page

## Iteration 4 — Learn (knowledge)

- [x] One `/resources` collection for notes, PYQs, and study resources, with a
      `type` field and college-only visibility
- [x] External `https://` links instead of uploads, with a "share from Google
      Drive" hint in the form
- [x] Learn tab with **Notes**, **PYQs**, and **Resources** segments, 10 per page
      and **Load more**
- [x] Title-prefix search plus one filter at a time (semester, subject, exam year,
      exam type) and **New** / **Top** sorting
- [x] Upload form with a type selector, link kind, tags, and PYQ-only exam year
      and exam type
- [x] Detail screen with **Open link**, upvote, 1–5 star rating, bookmark, report,
      and delete for the author
- [x] **My uploads** and **Bookmarks** from the Learn header
- [x] Transactional upvotes, one rating per student, and rule-verified rating,
      bookmark, and score counters
- [x] Rules and indexes for `/resources`, its `ratings`, and
      `/users/{uid}/bookmarks`
- [x] Karma for a resource upvote (+1) through the shared ledger
- [ ] Full-text or subject search and multi-filter combinations (needs more
      indexes or a search service)
- [ ] Server-side link scanning and content review (links are not checked)
- [ ] Edit an existing upload (only delete exists today)
- [x] Doubt solving: **Doubts** segment with Open/Solved/All chips, one extra
      filter (semester or subject), New/Top, 10 per page
- [x] Ask-a-doubt form with title, body, subject, semester, and up to three image
      links
- [x] Doubt detail with answers (accepted first), answer composer, upvotes on
      doubts and answers, delete, and reports (`doubt`, `doubt_answer`)
- [x] Asker-only **Accept** in one batch (doubt solved, chosen answer accepted,
      previous answer cleared); accepting your own answer is refused
- [x] `answerCount` moves by exactly one with each answer; accepted answers cannot
      be deleted
- [x] **My doubts** and **My answers** from the Learn header menu
- [x] Peer tutoring: **Tutors** segment, one-subject filter, 10 per page, and
      rating on each card
- [x] Become/edit a tutor profile with an `active` switch
- [x] Tutor detail with a session-request form and **Message tutor** through the
      existing direct chat
- [x] **My tutoring** with requests sent and received, accept/decline, complete,
      cancel, and one review per completed session
- [x] Rules and indexes for `/doubts`, its answers, `/tutors`, `/tutorRequests`,
      and `/tutorReviews`
- [x] Karma for an accepted answer (+10), an answer upvote (+1), and a completed
      tutor session (+5) through the shared ledger
- [ ] Server-enforced limits: three pending requests, one review per session, and
      rating counters bound to their review document
- [ ] Notifications for new answers, accepted answers, and tutor requests
- [ ] Edit a doubt or an answer instead of deleting and reposting

## Iteration 5 — Market

- [x] Buy/sell/free/exchange listings with category, condition, pickup location,
      up to four image links, and a 60-day expiry
- [x] Browse with category chips, one extra filter (deal type or condition),
      New / Price low to high, title-prefix search, 10 per page, and a
      **Show sold** switch
- [x] Create and edit a listing with the price rules (above zero for sell, zero for
      free and exchange)
- [x] Listing detail with images, seller link, status badge, wishlist heart, report
      (`listing`), and **Chat with seller** that prefills an editable
      "About: {title}" line
- [x] Seller actions: edit, mark available/reserved/sold (with an optional buyer by
      username), delete, and renew for 60 days near expiry
- [x] **My listings** and **Wishlist** from the Market header menu
- [x] Seller reviews on a sold listing (`/sellerReviews/{listingId}_{buyerId}`) with
      rating counters in `/sellerStats`, shown on listings and the public profile
- [x] "Stay safe" tip on the listing screen: public campus places, inspect first,
      no advance payment
- [x] Rules and indexes for `/listings`, `/sellerStats`, `/sellerReviews`, and the
      wishlist subcollection
- [ ] Payment or escrow handling (out of scope: the app only connects students)
- [ ] Moderation queue for listings and seller reviews (owner action in the console)
- [ ] Server-enforced wishlist/review pairing and the 3-pending rule
- [x] Karma for a seller review (+2) through the shared ledger

## Iteration 6 — Chat, messaging, and notifications

- [x] One-to-one conversations with realtime messages and last-message previews
- [x] Unread dots and per-chat mute
- [x] Group chats: create, rename, add/remove members, leave, and admin roles
- [x] Read receipts and typing indicators
- [x] Image sharing through external `https://` links or a photo chosen with the
      system picker
- [x] Message requests for students you do not follow, with accept and decline
- [x] Follow graph (`/follows`) as the known-contact signal for messaging
- [x] FCM registration, notification channel, and notification tap that opens the chat
- [x] Rules and indexes for `/chats`, messages, typing, `/follows`, and devices
- [x] Push sending without Cloud Functions: `/pushQueue` jobs plus the optional
      owner-deployed relay in `docs/PUSH.md` and `tools/push-relay`
- [ ] Deploy the push relay (owner action; chat works without it)
- [ ] Pagination for chat history older than the newest 100 messages (follow-up)
- [ ] Migrate FCM registration tokens to Firebase Installation IDs when a sender
      that targets them exists (follow-up)
- [ ] Remove the device token from the previous account on logout, for shared
      devices (follow-up; the receive side already checks membership)

## Iteration 7 — Message boards and Collab

- [x] College-scoped board list, reachable from the Home header
- [x] Thread list with New/Top sorting, pinned first, 10 per page and "Load more"
- [x] Create-thread composer with title and body limits
- [x] Thread detail with up/down votes, nested comments (max depth 3), and replies
- [x] Delete own thread/comment, moderator deletes, and moderator pinning
- [x] Report threads/comments and hide blocked students' threads/comments
- [x] Transactional one-vote-per-student scoring enforced by rules
- [x] Rules and indexes for `/boards`, `threads`, and board `comments`
- [x] College admins can create topic boards from the board list ("New board");
      every board, thread, and comment is scoped to one college, and the rules
      require the admin's own `collegeId` on create
- [ ] Board rename, delete, and moderator management in the app (console only today)
- [x] Ghost Mode: anonymous threads and comments with a random alias
- [x] One alias per student per thread, ghost icon, and **OP** on the thread author
- [x] Private `/ghostIdentities/{itemId}` readable only by board moderators;
      authors delete through the identity, moderators delete anything
- [x] Five anonymous posts/comments per UTC day via `/ghostLimits` batch counters
- [x] `/ghostReports` plus `reportCount`; three reports hide an item with a
      moderator **Hidden pending review** label, **Restore**, and **Delete**
- [x] Moderator **Reveal author** with a required reason and `/revealLogs` audit
- [x] Rules for ghost identities, aliases, limits, reports, and reveal logs; index
      for `revealLogs`
- [ ] Server-enforced Ghost Mode audit and rate limits (rules and batches cannot
      prove same-batch pairing; see `docs/DATA_MODEL.md` limitations)
- [ ] Rules- or query-level hiding of reported ghost items (today filtering is on
      the client so list queries keep working)
- [x] Study partner and project partner posts with one subject filter, newest
      first, 10 per page, status chip, and **Load more**
- [x] Post detail with a join request and message, author Accept/Decline, Close
      post, Delete, and **Message** after acceptance (existing direct chat)
- [x] **My posts** and **My requests** from the Collab header menu
- [x] Client-side **Suggested for you** row (+2 per matching skill/interest, +1 for
      the department, first page only, no extra queries)
- [x] **Discover students** by one skill with lowercase `array-contains` tags,
      10 per page, opening the public profile
- [x] Collab entry from the Home header menu and a Profile shortcut
- [x] Karma field with level titles, **My karma** (level, progress, last 30
      entries), college leaderboard (top 20), and a cosmetic flair picker shown
      next to the name
- [x] `KarmaAwarder` writes ledger, daily counter, and user karma in the action's
      own batch or transaction; deterministic entry IDs make every award once-only
- [x] Rules for `partnerPosts`, its `requests`, `karmaLedger`, `karmaDaily`, and
      the `users` karma/flair branches; seven new composite indexes
- [ ] Server-side karma authority: a modified client can still farm karma with
      throwaway accounts and can skip the daily counter (see
      `docs/DATA_MODEL.md` limitations)

## Iteration 8 — Safety, alumni, and settings

- [x] Block/report flows (delivered with the feed in Iteration 2)
- [x] Campus SOS: hold-to-send alert, optional last-known location, typed note,
      one live alert per student, cancel, and a 60-second cooldown after cancelling
- [x] Safety hub: disclaimer, tappable emergency numbers, college `securityPhone`,
      campus alerts list, and the live security/admin alert list with acknowledge,
      resolve, and Open in Maps
- [x] Emergency contact fields in **Edit profile**, copied into a SOS alert
- [x] Campus alerts: security/admin broadcasts, 10 per page, urgent highlight,
      optional expiry, and a dismissible Home banner for the newest urgent alert
- [x] Badges shown on profiles (own and public) from data already loaded; role and
      badges remain console-only
- [x] Moderator console: college report queue with reviewed/dismissed notes, Ghost
      report guidance, and SOS history
- [x] Rules, helper functions, and four new composite indexes for SOS, campus
      alerts, and report triage
- [ ] Background SOS delivery to security (needs an approved server or a queue the
      optional push relay also understands)
- [ ] SOS response drill with the college security team on real devices
- [x] Blocked-student management screen with **Unblock**
- [x] Privacy controls: message privacy (`everyone` / `followers only`, enforced
      in the rules at chat creation), college-only profile visibility, typing
      status, and Ghost Mode default
- [x] Settings hub reached from the Profile tab and the Home header menu, replacing
      the placeholder screen and its reminder TODO
- [x] Account screen: read-only email and college, change password with current
      password re-authentication, resend verification, log out, and an explicit
      note that changing the college email is not supported
- [x] Notification switches in DataStore mirrored to the preferences document:
      messages, event reminders, campus alerts, SOS (security and admins only),
      and mentorship; quiet hours with start/end pickers; a button to Android's
      notification settings
- [x] Chat pushes, event reminders, and SOS notifications read the switches;
      event reminders are cancelled and rescheduled with the toggle; SOS ignores
      quiet hours
- [x] Appearance: System/Light/Dark and Small/Default/Large, applied immediately
      across the app without leaving the black-and-white palette
- [x] Saved items: resource bookmarks and market wishlist on one screen with chips
- [x] Data and storage: JSON export of profile, settings and karma through the
      share sheet (FileProvider, no new permission), and a clear-image-cache button
- [x] Language screen (English only, with a note) and all new labels in
      `strings.xml`
- [x] Help and legal: short FAQ, bug report email with device and app version,
      placeholder Terms and Privacy screens
- [x] About screen with app name, version name/code and **Made for colleges**
- [x] Delete account: warning, typed **DELETE**, password re-authentication, ordered
      cleanup that tolerates partial failure, optional own posts/stories/listings
      (100 each), Auth user last, and an honest note that content may remain
- [ ] Server-enforced notification switches and quiet hours for pushes (needs an
      approved sender; local notifications are gated today)
- [ ] Full deletion of posts, comments and messages (needs a server)
- [x] Automatic alumni status: `graduationMonth` in onboarding and **Edit profile**,
      one-way `student` → `alumni` conversion once per app session after the
      graduation month, rule-checked against the server date, with an Alumni chip
- [x] Alumni profiles and directory: one page per filter (industry or
      **Open to mentor**), 10 per page with **Load more**, detail with LinkedIn,
      Message through the existing DM flow, and **Request mentorship**
- [x] Mentorship requests: student creates, alumnus accepts/declines, completes
      with an optional session note, student cancels, **My mentorship** Sent and
      Received tabs; two pending requests enforced in the app
- [x] Career posts written by alumni, read by the college, with the board upvote
      pattern, flat comments, newest-first paging, and the existing report flow
- [x] Jobs board for alumni, faculty, and admins: type filter, 10 per page,
      60-day expiry hidden on the client, close/delete by the author, reports
- [x] Rules and eight new composite indexes for the four new collections, plus
      the rule check that alumni cannot send SOS, post anonymously, or request
      tutoring
- [ ] Alumni conversion on a schedule (needs an approved server; today it happens
      when the student next opens the app)
- [ ] Mentorship request limit in rules (needs a counter document or a server)
- [ ] Verify alumni employers, mentors, and job posts (no verification today)
- [x] Settings, privacy, notification preferences, data export, and client-side
      account deletion (see the Settings lines above)

## Security hardening (November 2026)

- [x] Verified-email requirement in rules, plus an ID-token refresh after verification
- [x] College email-domain check when a profile is created
- [x] Follow graph readable only by the students on each edge
- [x] Media limits in rules, repositories, and the image loader: `https://` links
      or a capped JPEG data value
- [x] Push jobs bound to the sender's real message; relay copies notification text
      from the message instead of the queue
- [x] Backups and device transfer disabled; lock-screen notification text hidden
- [x] Chat IDs from notification intents validated before use
- [x] `docs/SECURITY.md` with the threat model, known limits, and owner checklist
- [x] Closed a self-karma gap: the owner profile branch no longer accepts `karma`
      or `validKarma`, so a modified client cannot raise its own karma in fixed
      steps; only another same-college student can, through the ledger pattern
- [x] Owner-only delete on `/users/{uid}` and `/alumniProfiles/{uid}` for account
      deletion, plus the owner-only settings document
- [x] `followers only` message privacy enforced when a direct chat is created
- [ ] Firebase App Check (Play Integrity) for Firestore and FCM
- [ ] Firestore rules unit tests in the emulator
- [ ] Rate limiting or abuse controls for posts, follows, reports, and requests
- [ ] Verify group membership by college (needs a rules-friendly design; up to 50
      `get()` calls would exceed rule limits)

## Campus dashboard and social interactions

- [x] Share posts and events, view post likes and story viewers, and swipe between stories.
- [x] Crop gallery photos before attaching them to a chat.
- [x] Open campus lists from dashboard tiles, moderate campus content, and let the appointed account manager demote another admin.
- [x] Add the Active events dashboard index on `events(collegeId ASC, endsAt ASC)`.

## Later / blocked

- [ ] Profile photos in feed, comment, chat, and board rows. The profile screens
      use `avatarUrl`; rows would need denormalized avatar links.
- [x] Photos from the system picker in posts, stories, chat, events, Learn,
      market, and profiles, stored as compressed JPEG data inside the document.
      Original-resolution media would need object storage, which the product
      constraints do not allow.
- [x] Photos upload to Cloudinary through an unsigned preset when
      `CLOUDINARY_CLOUD_NAME` and `CLOUDINARY_UPLOAD_PRESET` are set in
      `local.properties`; only the returned `https://` link goes into Firestore,
      and the compressed JPEG stays inline as the offline/error fallback
- [ ] Signed photo uploads or server-side cleanup of orphaned Cloudinary images
      (needs an approved server; today delete them in the Cloudinary console)
- [ ] Scheduled cleanup for old data. Stories already use a Firestore TTL policy;
      other clean-up work would need an approved server option.
