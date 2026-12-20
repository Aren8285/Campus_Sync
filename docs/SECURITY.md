# Campus Sync — Security model

What protects student data, what the app does not protect, and what an owner still
has to configure. Last reviewed: November 28, 2026.

The rules, not the UI, are the security boundary. Every statement below describes
what `firestore.rules` enforces or what the client does in addition.

## Trust boundaries

| Boundary | Control |
|---|---|
| Signed-out visitor | `/colleges` is public so sign-up can list colleges. Everything else requires an account. |
| Unverified account | **No Firestore access.** `isSignedIn()` requires `request.auth.token.email_verified == true`, so an account created with someone else's address cannot write until the link is opened. |
| Verified student, no profile | Can read `/usernames` (uniqueness check) and `/colleges`. Cannot read feeds, profiles, or chats until the profile exists. |
| College membership | A profile can only be created with the college whose `emailDomains` contains the account's email domain. `collegeId` is immutable afterwards. |
| Same-college student | Can read profiles, posts, comments, and stories in that college. Cannot read another college's content. |
| Chat member | The only readers and writers of `/chats/{id}` and its messages. Membership is checked with `get()` on the parent chat. |
| Owner (device tokens, settings) | Only the owner can read, write, or delete `/users/{uid}/devices` and `/users/{uid}/settings/preferences`. |
| Student sending Campus SOS | Only they can create or cancel their own alert. A missing alert document is readable so the app can check for one. |
| College safety staff | Security badge or admin role, same college: can read that college's SOS alerts, acknowledge and resolve them, post campus alerts, and triage reports. `role` and `badges` are console-only. |
| Relay (server) | Uses a service account, bypasses rules, and is the only reader of `/pushQueue` and other students' device tokens. Credentials never enter the app or the repository. |

## What the rules enforce

- **Verification and college binding.** Profile creation requires a verified
  email, and the email's domain must be in the chosen college's `emailDomains`
  list. This closes the gap where the college picker was only validated on the
  device. Direct chats additionally require both profiles to share a college.
- **No cross-college reads.** Profiles, posts, comments, stories, blocks, and
  chats are scoped by `collegeId` or `members`. Direct chats also verify that the
  other student's profile is in the caller's college. The follow graph is the exception:
  each student can read only edges they are part of, and chat creation checks both
  directions with `exists()`, which does not require read access.
- **Immutable media fields.** Image fields accept an `https://` link of at most
  500 characters or a compressed JPEG data value inside the size cap (24 KB for
  avatars, 144 KB elsewhere). Messages are either text or an image, never both.
  Cleartext `http://`, `file://`, and `content://` values are rejected at the
  database, not just hidden in the UI.
- **Owner-only mutations.** Likes change only the caller's UID, `seenBy` only adds
  the caller, `readAt`/`mutedBy` only change the caller's entry, and profile edits
  cannot touch `collegeId`, `karma`, `badges`, or `createdAt`. The owner profile
  branch requires `karma` to stay exactly the same and excludes it from the
  editable keys, so a modified client cannot raise its own karma even in the fixed
  steps the other-student branch allows.
- **Privacy is a rule, not a screen.** A direct-chat create reads the recipient's
  owner-only `/users/{uid}/settings/preferences` document. If `messagePrivacy` is
  `followers` and neither student follows the other, the database refuses the chat.
  The app turns that refusal into a plain "This student only accepts messages from
  followers" message. Profile visibility has only the `college` value, which the
  existing same-college read rules already enforce.
- **Account deletion is owner-only.** Rules let the owner delete their own profile,
  alumni profile, settings document, devices, bookmarks, wishlist, follows and
  blocks. The app re-authenticates first and deletes the Auth user last. Content
  that is not owner-deletable (comments, messages, other students' copies) is left
  alone, and the screen says so.
- **Alumni status is date-checked and one-way.** The only client role change is
  `student` → `alumni`, allowed when the stored graduation month is before the
  server's month, with `alumniSince == request.time` and no other field moving. No
  client path exists back to `student` or to `faculty`/`admin`.
- **Alumni content stays in the college.** Alumni profiles, mentorship requests,
  career posts (and comments), and job posts are readable only by the same
  `collegeId`; the profile, request, and job documents are written by their owner
  with bounded text and media that the rules validate.
- **Message requests cannot be bypassed.** An accepted direct chat requires a
  follow edge in either direction; a pending request must be created by its
  sender, and only the recipient can accept it.
- **Push queue integrity.** `pushQueue` is write-only for clients. A job's ID must
  be the ID of a message the caller actually sent in that chat, so the queue cannot
  be used to notify a chat without a message. The relay reads notification copy
  from the message, so the queue document cannot carry forged text.
- **Immutable messages.** Chat messages and typing markers have their own
  ownership checks; messages can never be edited or deleted from a client.
- **Reports are private to safety staff.** Students can submit them; only security or admins in the reporter's college can read them, and only to close them once as `reviewed` or `dismissed`. Reporters cannot read a report back.
- **Campus SOS is owner-scoped.** The alert ID is the student's UID; the owner can
  create and cancel, and may start a new alert only over a cancelled or resolved
  one. Security and admins can only move `active → acknowledged → resolved` and
  cannot create or delete alerts or edit their fields.

## Client hardening

- **Backups disabled.** `android:allowBackup="false"` plus exclusion rules for
  backup and device transfer, so a signed-in session cannot be restored onto
  another device.
- **Lock-screen privacy.** Chat notifications use `VISIBILITY_PRIVATE` with a
  generic public version, so message text is not shown on a secure lock screen.
- **Media from the phone or a link.** The photo picker shrinks and compresses the
  image on a background thread before it reaches the form. Post, story, message,
  event, Learn, market, and profile composers validate the value with the same
  check, and the shared image loader accepts only `https://` or a valid encoded
  JPEG. A photo stays inside its document, so a document read downloads it: the
  profile and chat screens cap the decoded size, and list rows show no photos.
- **No cleartext traffic.** The app does not opt into cleartext HTTP; Android's
  default network security policy blocks it.
- **Validated navigation input.** A chat ID arriving from a notification intent is
  checked against a strict pattern before it becomes a Firestore path.
- **No secrets in the app.** The FCM sender is the owner-run relay. There is no
  service-account key, signing secret, or server credential in the APK.
- **Notifications obey local switches.** Chat, event and SOS notification builders
  read a volatile settings snapshot before showing anything; messages and reminders
  are silenced during quiet hours, and SOS always breaks through. This is a guard
  rail for honest clients, not a security boundary.
- **Export stays inside the app.** The JSON export is written to the app's cache and
  shared through a FileProvider that exposes only that folder, so no storage
  permission is requested and no other app can read it in place.

## Known limitations

These are accepted for the current Spark-plan design, not oversights:

- **No App Check.** A modified client with a valid student account can call the
  Firebase APIs directly within the rules above. App Check with Play Integrity
  would raise the cost of scripting abuse; it needs a dependency and console setup,
  so it is a follow-up rather than part of this pass.
- **No server-side rate limiting.** A verified student can create posts, comments,
  follows, reports, or message requests as fast as Spark quotas allow. Rules can
  bound shape and ownership, not frequency.
- **`commentCount` can be inflated.** Rules allow a comment batch to increment by
  one; they cannot require that a comment document was written in the same batch.
- **Group membership is UID-addressed.** Rules verify the college for a direct
  chat (one read) but not for every member added to a group: up to 50 `get()` calls
  would exceed rule limits. Clients refuse to add another college's students, but
  for groups that is a UX guard, not enforcement. A UID must be known to add one.
- **SOS delivery depends on an open app.** Without a server there is no background
  push to security staff; the shell keeps a realtime listener only while the app is
  running. The optional relay in `docs/PUSH.md` was built for chat and does not
  deliver SOS alerts. An alert waits in Firestore until someone opens the app.
- **SOS input is client-supplied.** Coordinates come from the phone's last known fix
  and can be faked or stale by a modified client. One live alert per account is a
  rule, not proof of danger: any verified account can send false alerts, and there
  is no daily SOS limit.
- **Reports are triaged by account, not by policy.** Security or an admin can mark a
  report reviewed or dismissed; rules prove the caller's console-granted role or
  badge, not that the decision was fair.
- **Old reports are not visible to moderators.** Reports written before the Safety
  iteration have no `collegeId`, so they can only be reviewed in the console.
- **Alumni conversion needs an app open.** Rules cannot run on a schedule, so the
  date check happens when the student next opens the app. Graduation data is
  self-entered, which means a wrong year can make an account alumni early; only a
  console review can correct it.
- **Mentorship limits and verification are client-side.** Rules cannot count a
  student's pending mentorship requests, and nobody verifies mentors, employers, or
  job posts. A job or career post is removed only by its author or a moderator
  acting on a report.
- **Deletion is client-driven and partial.** Without a server, the app cannot
  delete comments, chat messages, registrations, mentorship requests, or another
  student's copy of a name. The optional content switch covers at most 100 posts,
  100 stories and 100 listings. Follow edges where the student is the followee stay,
  because rules only let the follower remove an edge. "Your posts may remain under
  your name" is literal.
- **Notification settings are enforced on the device.** A push sent by a server
  still arrives over FCM; the app suppresses the local notification, but the
  server does not know about quiet hours or the switches. Enforcing them before
  sending needs a trusted sender that reads the preferences document.
- **Campus-alert and mentorship switches have no sender yet.** They are stored and
  mirrored, and campus alerts currently appear only as an in-app banner. The
  screens say so instead of implying a notification exists.
- **Photo hosting uses an unsigned Cloudinary preset.** The cloud name and
  preset name are public configuration inside the APK. A modified client can
  upload files that match the preset's folder, allowed formats, and incoming
  transformation, which consumes the owner's Cloudinary credits. The preset
  cannot require that the uploader is a signed-in Campus Sync student without a
  server. Keep the preset narrow and monitor usage. Uploaded images have public
  `https://` links, and deleting a post does not remove the hosted image; use the
  Cloudinary Media Library for cleanup.
- **Typing status is self-reported.** Turning it off stops this client from writing
  typing markers; a modified client can still write them. There is no online
  presence feature.
- **Rules are not unit-tested.** They were reviewed by hand; the Firebase emulator
  suite is a follow-up.

## Owner checklist

1. Publish `firestore.rules` (Setup step 5). The old rules trust the client's
   college choice and unverified accounts.
2. Add TTL policies for `stories.expiresAt` and `pushQueue.expireAt`.
3. Restrict the Firebase API key in Google Cloud to the Android package name and
   the release SHA-1/SHA-256 fingerprints. `google-services.json` is public by
   design, so the key restriction is what stops other apps from using it.
4. Give the relay service account the smallest useful roles: **Cloud Datastore
   User** and **Firebase Cloud Messaging API Admin**. Do not use an Editor key.
5. Enable App Check once the app ships a Play Integrity build (recommended, not
   required today).
6. Grant `role = "admin"` and `badges` (including `security`) only by editing the
   user document in the Firebase console. Console access is the moderator trust
   root for Campus SOS, campus alerts, and report triage.
7. Do not commit `google-services.json`, `local.properties`, service-account JSON,
   keystores, or `tools/push-relay/node_modules`.
8. Test account deletion once with a throwaway account after republishing the
   rules, and confirm the Auth user is removed last.
9. If photo uploads are enabled, confirm the Cloudinary preset is **Unsigned**
   with a narrow folder and allowed formats, keep the two `CLOUDINARY_*` values in
   `local.properties` only, and check Cloudinary usage regularly. Never put the
   Cloudinary API secret in the app or the repository.
