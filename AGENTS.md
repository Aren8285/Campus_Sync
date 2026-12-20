# AGENTS.md — Campus Sync

Read this file before changing anything. These rules apply to every iteration of the app.

## Product constraints

Campus Sync is an Android social app for college students.

- Kotlin + Jetpack Compose (Material 3), MVVM, and Hilt.
- Firebase Auth + Cloud Firestore only, on the free **Spark** plan.
- **No Cloud Functions and no Firebase Storage.** Do not add features or dependencies that require them. Photos are either an external `https://` link or a compressed JPEG carried inside the Firestore document as a `data:image/jpeg;base64,` value. Never add an object-storage bucket or an upload library.
- Chat works over Firestore listeners. **Push is receive-only on the client:** the app registers an FCM token, queues a small `/pushQueue` job beside each message, and shows incoming notifications. A trusted sender is required to deliver pushes; the optional owner-deployed relay in `docs/PUSH.md` and `tools/push-relay` drains that queue without Cloud Functions. Never put service-account credentials or a sending secret in the app or the repository.

## Stack and versions

- AGP 9.5.2 with built-in Kotlin 2.2.10, Gradle 9.6.0, `compileSdk`/`targetSdk` 37, `minSdk` 29.
- Compose BOM 2026.02.01, Material 3.
- KSP 2.3.10 and Hilt 2.60.1. AGP 9 support requires **Hilt >= 2.59.2** and **KSP >= 2.3.6**; KSP must stay compatible with the Kotlin version AGP uses.
- Firebase BoM 34.19.0 (Auth, Firestore, Analytics). Firebase 35.x is built with Kotlin 2.4 metadata and will not compile with this project's Kotlin 2.2.10; upgrade Kotlin/AGP before bumping Firebase.
- Navigation Compose, Hilt Navigation Compose, Lifecycle ViewModel Compose, Coil 3.4.0, DataStore Preferences, material-icons-extended. Coil 3.5+ also requires Kotlin 2.4 metadata.
- Firebase Cloud Messaging is included for chat notifications. It is BoM-managed, so no version is pinned separately; it was approved with the chat iteration.

All versions live in `gradle/libs.versions.toml`. Add or upgrade dependencies there and reference them through `libs.*`; never hardcode a version in a module build file. Do not add a new library or change dependency versions without the owner's approval.

## Architecture

- **MVVM + unidirectional data flow.** Composables render state and send events. ViewModels own state and call repositories. Repositories own data access.
- **Package layout** under `com.campussync.app`:
  - `core/di` — Hilt modules (Firebase instances, app-wide services).
  - `core/navigation` — destinations, nav graph, app shell.
  - `core/session` — the app-wide session gate (signed out, unverified, onboarding, ready).
  - `core/ui/theme` — colors, typography, Material theme.
  - `core/ui/components` — shared UI such as `UiState`, `LoadingView`, `ErrorView`, `EmptyView`.
  - `data/local` — small local stores such as the sign-up draft.
  - `data/model` — Firestore DTOs and app data models.
  - `data/repository` — repository implementations and Firestore mapping.
  - `domain/repository` — repository interfaces and business rules.
  - `feature/<name>/` — one package each for auth, profile, feed, chat, boards, events, knowledge, market, collab, safety, alumni, settings. Keep that feature's screens and ViewModels here.
- Annotate the Application with `@HiltAndroidApp`, activities with `@AndroidEntryPoint`, and ViewModels with `@HiltViewModel` using constructor injection. Use `hiltViewModel()` in Compose. Do not use service locators or manual Firebase singletons.
- Inject `FirebaseAuth` and `FirebaseFirestore` from `core/di/FirebaseModule.kt`; do not call `FirebaseAuth.getInstance()` / `FirebaseFirestore.getInstance()` elsewhere.
- The root `SessionViewModel` decides between signed out, unverified, onboarding, and ready. Do not add a navigation route that lets an unverified or un-onboarded student into the main tabs.

## Firestore rules

- **All Firestore access goes through repository classes** in `data/repository`. Screens and ViewModels must never touch Firestore directly, handle `DocumentSnapshot`s, or expose Firebase types. Repositories return domain models and `Flow`/`suspend` functions, and map failures to app-level errors.
- `firestore.rules` is the source of truth for access:
  - `/colleges` is publicly readable so the sign-up screen can load colleges before an account exists. Nobody can write it from the app.
  - `/users/{uid}` is readable by the owner and by students in the same college. "Signed in" means a **verified** email everywhere: an unverified account has no Firestore access. The owner can create it only with `role = "student"`, `karma = 0`, and `badges = []`, and only for a college whose `emailDomains` contains the account's email domain. When no such college document exists, the profile may instead use the verified email's own academic domain as `collegeId` (for example `mc.vjti.ac.in`), and only when that domain ends in an academic suffix that `collegeAcceptsMyEmail` lists. It can update only the editable profile fields.
  - `/usernames/{username}` is readable by signed-in students; it can be created only when free and owned by the caller, and the owner can delete it when changing username.
  - `/posts` is readable by students in the post's college. The author writes the post, anyone in the college can add or remove only their own UID in `likedBy`, comments bump `commentCount` by one, and only the author edits or deletes. Comments are a subcollection with one-level threading.
  - `/stories` is readable by students in the story's college. The author creates it with `expiresAt` at most 25 hours ahead; viewers can only add themselves to `seenBy`.
  - `/boards/{boardId}` holds the boards of one college: the three starter boards `<collegeId>_general`, `<collegeId>_study`, and `<collegeId>_campus`, plus topic boards created in the app by a student whose `/users/{uid}` role is `admin`. A verified student of the college may create a starter board with its fixed name and description. An admin of that college may create a topic board with a name (1–60 characters) and description (up to 300 characters), and the new board always gets the admin's own `collegeId`. Every board read and the board list are scoped to the caller's college, and threads and comments must match both the caller's college and the board's college, so data never crosses colleges. Nobody can rename, delete, or assign moderators from the app. Boards created in the console stay readable.
  - `/blocks/{blockerUid}_{blockedUid}` is private to the blocker.
  - `/reports` is write-only from the app; review reports in the Firebase console.
  - `/follows/{followerUid}_{followeeUid}` is the follow graph. A student can read only edges they are on; only the follower writes or deletes an edge. Messaging checks both directions server-side with `exists()`, which does not need read access.
  - `/chats/{chatId}` is readable and writable only by its `members`. A direct chat also requires both students to share a college, and is created accepted only when either side follows the other; otherwise it starts as a `request` that only the recipient can accept, and only its sender can write until then. Group admins rename, add or remove members, and promote or demote admins; members can leave, mute, and move only their own `readAt` marker. Messages are immutable; typing markers are owner-only; `/users/{uid}/devices` registration tokens are owner-only. `/pushQueue` is write-only for clients, and a job is accepted only when its ID is a message the caller actually sent in that chat; only the trusted relay reads or deletes jobs, and it copies the notification text from the message itself.
  Every new collection, query, or feature must come with an explicit rules update in the same change.
- **No scheduled cleanup without an approved server.** The Spark plan has no Cloud Functions, so stories expire through a Firestore TTL policy on `stories.expiresAt` plus client filtering. Do not add time-based read rules: list queries cannot be filtered by `request.time` and the whole story query would fail. The same TTL approach removes undrained `/pushQueue` jobs through `expireAt`.
- Every image field holds either an external `https://` link of at most 500 characters or a compressed JPEG stored in the document. `PhotoPicker` reads the phone photo, scales it, and encodes it; `PhotoSize` caps it at 256 px and 24 KB for avatars and 1024 px and 144 KB for everything else, including chat messages. When `CLOUDINARY_CLOUD_NAME` and `CLOUDINARY_UPLOAD_PRESET` are set in the git-ignored `local.properties`, `PhotoHost` uploads that compressed JPEG to Cloudinary through an unsigned upload preset and stores the returned `secure_url` instead; if the values are missing or the upload fails, the encoded JPEG stays inline in the Firestore document. Only `upload_preset` and `file` are sent; folder, formats, and transformations live on the preset in the Cloudinary console, and no API secret or upload SDK is ever added. `isCampusImage()` is the single client check and `validPhoto()` mirrors it in the rules. Cleartext `http://`, `file://`, and `content://` values are refused everywhere, and the image loader accepts only `https://` or a valid encoded JPEG. The profile header falls back to initials when no photo is set or it cannot load. Four full-size photos stay below the 1 MiB document limit, but each read downloads the bytes, so keep photos out of list rows and keep the page limits below. Do not add Firebase Storage, another host, or an upload library without approval.
- Feed and story queries must stay bounded and paginated: page size 10 for posts, 50 for the story bar, 200 comments. Chats are bounded too: 50 chats, 100 messages, 50 students for a chat picker, and 20 typing markers.
- Keep Firestore usage Spark-plan friendly: no unbounded listeners, no document reads in loops, and paginate or limit list queries. Record any required composite indexes in `docs/ROADMAP.md`.

## UI rules

- Every screen must handle **loading, error, and empty** states, plus success. Model them with the sealed `UiState` in `core/ui/components` and render `LoadingView`, `ErrorView` (with a working retry action), and `EmptyView`.
- Hold state in ViewModels, expose `StateFlow<UiState<T>>`, and collect it lifecycle-aware in Compose.
- Material 3 only. Use `MaterialTheme.colorScheme` and `MaterialTheme.typography`; do not hardcode colors. Both light and dark themes must work.
- Put reusable UI in `core/ui/components`; keep feature-specific composables in that feature package. Prefer small stateless composables wrapped by a stateful screen composable.
- Never pass a ViewModel down into child composables; pass state and lambdas instead.

## Security and secrets

- Never put secrets in source code, resources, or version control. API keys, service-account files, keystores, and signing material must stay out of the repository.
- `app/google-services.json` and `local.properties` are local machine configuration and must stay git-ignored.
- **Verification is a server rule, not a screen.** `isSignedIn()` requires `email_verified`; never weaken it to `request.auth != null`. After verification, the app forces an ID-token refresh so the new claim is used.
- A profile can only join the college whose `emailDomains` match the account's email domain. `collegeId` is immutable, and the client's college picker is not a security boundary.
- Keep media to `https://` links and capped JPEG data in rules, repositories, and `RemoteImage`. Do not accept `http://` for any user-supplied link. Enforce the size cap on both the client and the server, because a document read downloads the whole photo.
- Backups stay disabled (`allowBackup="false"` plus the XML exclusions) so a signed-in session cannot be copied to another device.
- Chat notifications stay `VISIBILITY_PRIVATE` with a generic public version: message text must not appear on a secure lock screen.
- Treat notification data as untrusted: cap its length before display and never act on a UID or chat ID without checking membership.
- Read [`docs/SECURITY.md`](docs/SECURITY.md) before changing rules, auth, notifications, or the push relay.

## Workflow and quality

- Before finishing a change, run `./gradlew :app:assembleDebug` and fix all errors and warnings introduced by the change.
- Keep `docs/ROADMAP.md` up to date: tick completed items and add new work there instead of leaving stray TODOs. Keep `docs/SETUP.md` and `docs/DATA_MODEL.md` accurate when Firebase data changes.
- Keep imports explicit, remove dead code, and do not comment out old implementations.
- Make focused changes. Do not refactor unrelated code or add unrequested features.
- If behavior cannot be verified locally (for example, Firestore rules in the Firebase console), say so plainly instead of claiming it was tested.
