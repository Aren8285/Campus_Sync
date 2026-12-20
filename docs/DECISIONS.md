# Campus Sync — Decisions

Short records of technical choices that are not obvious from the code. Each one
lists what was chosen, why, and what it costs.

## Event tickets: CameraX, ML Kit, ZXing, WorkManager

Events Part 2 adds QR tickets, a host scanner, and local reminders. All four
libraries are in `gradle/libs.versions.toml`; none of them changes the app's
architecture or needs a server.

### CameraX 1.4.2 (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`)

- **Why:** the official Android camera library. It follows the activity lifecycle
  through `camera-lifecycle`, so the camera stops when the screen leaves the
  foreground without custom bookkeeping, and `PreviewView` gives a ready preview
  surface for Compose's `AndroidView`.
- **Why not raw Camera2:** Camera2 needs a lot of state handling (device
  capabilities, session configuration, rotation) for a single preview plus one
  analyser.
- **Cost:** four artifacts instead of one, and the camera is only used by the
  scanner screen.
- **Kotlin:** 1.4.2 is built with an older Kotlin toolchain, so it reads correctly
  with this project's Kotlin 2.2.10 (the Coil/Firebase problems were *newer*
  metadata, not older).

### ML Kit barcode scanning, bundled (`com.google.mlkit:barcode-scanning:17.3.0`)

- **Why:** scanning happens at an event door, often with no reception. The bundled
  model ships inside the app, so decoding works offline and on devices without
  Google Play Services.
- **Why not `play-services-mlkit-barcode-scanning`:** that variant downloads the
  model on first use, which can fail exactly when a host needs it. It saves APK
  size at the cost of the first scan.
- **Why not ZXing for scanning too:** ZXing's decoder works on bitmaps and needs a
  hand-written frame pipeline; ML Kit accepts a CameraX `ImageProxy` directly and
  is maintained for this case.
- **Cost:** the bundled model is the biggest part of the APK size increase.
- **Kotlin:** Java-only library, so no Kotlin metadata concerns.

### ZXing core 3.5.3 (`com.google.zxing:core`)

- **Why:** generating the attendee's QR code is a pure formatting job. ZXing is
  small, pure Java, and works offline, so a ticket opens instantly with no network
  and no Play Services. It is used only to *encode*; scanning is ML Kit.
- **Why not generate the QR on a server or with a web service:** the project has
  no server on the Spark plan, and a ticket must work offline.
- **Cost:** one small dependency and a local bitmap build; the code avoids the
  `android-core` helper module because the bitmap is written directly.

### WorkManager 2.10.0 (`work-runtime-ktx`)

- **Why:** reminders must fire while the app is closed, survive a reboot, and
  work with no server. WorkManager persists one-time work with an initial delay
  and reschedules after reboot; it is the Android-recommended tool for deferrable
  local work.
- **Why not `AlarmManager`:** exact alarms need a special permission on Android 12
  and later, and this project targets SDK 37. A reminder that arrives within a few
  minutes of the target is fine for an event.
- **Why not Firestore + a relay:** the project has no trusted sender for events and
  no Cloud Functions. Local notifications need neither.
- **Cost:** WorkManager does not guarantee exact timing. It also adds the
  `androidx.work` artifacts and their startup initializer.
- **Kotlin:** 2.10.0 is built with Kotlin 2.0 metadata, which Kotlin 2.2.10 reads
  without trouble.

### Permissions

- **`CAMERA`** is declared in the manifest and requested at runtime only when the
  host opens the scanner. If it is denied, the scanner still offers the manual
  username check-in, so a host is never blocked.
- **`POST_NOTIFICATIONS`** was already handled by `MainActivity`; the reminder
  worker reuses that check and shows nothing when the permission is missing.
- `<uses-feature android:hardware.camera android:required="false">` keeps the app
  installable on devices without a camera.

### Colour and design

The ticket, scanner overlay, badges, and reminder notifications use only the
existing black-and-white theme. The QR bitmap itself is drawn black on white by
ZXing because that is what scanners read; it is displayed as a bitmap rather than
as theme colours.

## Photo hosting: Cloudinary unsigned upload

- **What:** when `CLOUDINARY_CLOUD_NAME` and `CLOUDINARY_UPLOAD_PRESET` are set in
  the git-ignored `local.properties`, `PhotoPicker` sends the compressed JPEG to
  Cloudinary's upload endpoint with an unsigned preset and stores the returned
  `secure_url` in Firestore. The app is the middle man: the student picks a photo
  in the app and never pastes a link. Existing Firestore rules already accept
  `https://` links up to 500 characters, so no rules change is needed.
- **Why Cloudinary:** it supports unsigned client-side uploads by design. The
  preset name is public configuration, not an API secret. The app sends only
  `upload_preset` and `file`; the folder, allowed formats, and any incoming
  transformation are fixed on the preset in the console. That keeps the secret
  out of the APK and out of git. The free plan is metered in monthly credits
  (25 at the time of writing), and uploads are small because the app already caps
  photos at 24 KB or 144 KB.
- **Why not the Cloudinary Android SDK:** it is a new dependency, and the upload
  is one multipart POST. `PhotoHost` uses the built-in `HttpURLConnection` and
  `org.json`, so no library or version changes.
- **Why not Supabase Storage or Imgur:** Supabase storage needs a Supabase
  account and signed or open policies, and its anon key would allow uploads to
  the bucket; Imgur has stricter API terms and no useful image controls. Signed
  uploads from any provider would need a server, which the Spark plan does not
  allow.
- **Fallback:** without the two `local.properties` values, or when the upload
  fails, the same compressed JPEG is stored inline in the Firestore document as
  before. The picker shows a short note when that fallback happens. This keeps
  attachments working offline and keeps a new deployment usable before the
  owner creates the Cloudinary preset.
- **Cost and limits:** the preset is public, so a modified client can upload
  files that fit the preset's folder, formats, and any transformation. Monitor
  usage in the Cloudinary console. Uploaded images are public `https://` links;
  deleting a post does not delete the hosted image because deleting requires the
  API secret, which stays out of the app. Clean those up in the Media Library.
  Cloudinary URLs stay well under the 500-character field cap, and a longer URL
  is treated as a failed upload so it falls back inline.
