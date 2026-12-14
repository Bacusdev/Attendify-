
# Attendify Pro

Offline-first, multi-device school attendance for Philippine schools using **LRN-based QR IDs**.
Kotlin · Jetpack Compose · CameraX + ML Kit (QR only) · Room · WorkManager · Firebase Auth/Firestore/Functions.

> **Status:** written without access to an Android SDK or network. It has **not been compiled or run**.
> See "Verification status" below before relying on anything.

## How duplicates are prevented
Attendance key = `LRN_yyyy-MM-dd_SESSION`.
1. **Device (Room):** unique index on (school, LRN, date, session); `INSERT IGNORE`.
2. **Server (Firestore rules):** document id must equal the key and attendance is **create-only**, so the first write wins and any second device is rejected. Uploads run in a transaction and mark losers `DUPLICATE` (kept, never deleted).
3. Original `scanTimestamp` (device clock) and `serverReceivedAt` (server time, enforced by rules) are stored separately, plus `originDeviceId`.

## QR codes
Payload is `ATTENDIFY1:<22-char random token>`. No LRN, no name. Regenerate = new token (old one stops working). Revoke = flag on the student.
Camera scanning uses the bundled ML Kit model, so recognition never needs internet.

## Setup
1. Create a Firebase project; enable **Email/Password** auth and **Firestore** (production mode).
2. Add an Android app `com.attendify.pro`, download `google-services.json` into `app/` (git-ignored).
3. Provision accounts (no passwords live in the app): create the user in Firebase Auth, then add `users/{uid}` = `{ role: "ADMIN"|"TEACHER", schoolId: "<id>", sections: ["7-Rizal"] }` via console or Admin SDK.
4. Deploy: `firebase deploy --only firestore:rules,functions` (functions need the Blaze plan; region `asia-southeast1`).
5. First launch: sign in (online), register the device (name + section). After that scanning works offline.

## Build the APK
```
gradle wrapper --gradle-version 8.9     # once, then commit gradlew + gradle/wrapper
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
```
Release: configure your own keystore (never commit it) and run `assembleRelease`.
CI (`.github/workflows/android-ci.yml`) runs tests, lint and builds the APK. Add the repo secret `GOOGLE_SERVICES_JSON`; without it CI uses a placeholder file just to compile.

## Verification status (honest)
| Item | Status |
|---|---|
| Kotlin unit tests (LRN, QR, student service, CSV, scan processor, sessions, sync engine, permissions) | Written, **not run** |
| Firestore rules tests (duplicates, revoked device, section, unauthorized edits) | Written, **not run** (need emulator) |
| Gradle build / APK | **Not built** |
| Room DAOs, CameraX scanner, Compose UI, Firebase calls | Written, **no instrumented/UI tests** |
| Cloud Function `correctAttendance` | Syntax-checked only, not deployed |

## Known limitations / TODO
- Student photo field exists but there is no photo picker/sync yet.
- Student register/edit, device registration, session close and corrections need internet (server-enforced uniqueness). Scanning and attendance recording do not.
- Teachers can read all students in their school (section limits are enforced on attendance writes, not student reads).
- Audit entries for client actions are client-authored (append-only); corrections are audited server-side.
- Room database is not encrypted (consider SQLCipher). Dashboard date is fixed when the screen opens.
- Dependency versions were chosen from memory; bump if Gradle complains.
