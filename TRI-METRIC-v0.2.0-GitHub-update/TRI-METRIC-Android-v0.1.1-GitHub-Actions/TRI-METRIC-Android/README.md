# TRI-METRIC Android — v0.2.0

Independent, offline-first sports health and performance analytics app. This product has its own platform identity; its visual language uses a geometric white/lime V mark, black/graphite surfaces, and restrained high-contrast typography.

## v0.2.0 visual refresh
- Updated app header with a custom geometric V mark and TRI-METRIC wordmark.
- Refined black, graphite, white and acid-lime palette.
- Increased visual hierarchy and card rounding while preserving the existing local-first architecture and Health Connect / screenshot OCR flows.
- Android version: `0.2.0` (versionCode 2).


Native Android project scaffold built with Kotlin + Jetpack Compose. The product direction is offline-first: observations are stored in a Room database on the phone. No account, cloud sync, analytics SDK, or remote OCR endpoint is configured.

## Implemented in this foundation

- Dark sports-oriented Compose shell with lime accent and bottom navigation.
- Local Room database for normalized observations, provenance, import time, optional measurement time, confidence, and deduplication key.
- Health Connect permission flow and foreground reads for aggregated steps, resting heart rate, HRV (RMSSD), and sleep sessions.
- WorkManager periodic sync entry point (6-hour cadence). Background reads require the additional Health Connect background-read permission and device support; Android may defer work. A scheduled job is not a guarantee of immediate sync.
- Screenshot picker + bundled ML Kit Text Recognition, processed on-device.
- OCR preview and explicit confirmation before saving. If the screenshot does not provide a measurement timestamp, `measuredAt` stays null; import time is stored separately.
- Source adapter contract for future WHOOP, Garmin, Oura, archive, and FIT integrations.

## Not implemented yet (do not treat as connected)

- Garmin Connect, WHOOP, and Oura OAuth/API adapters. These require provider-side app registration, scopes, review/approval where applicable, and secure token handling. No API credentials are embedded.
- ZIP/CSV/FIT archive import UI and historical backfill. Existing user exports should be connected in the next milestone, preserving original timestamps and source IDs.
- Full OCR field dictionaries, date extraction, unit normalization, confidence calibration, and image retention controls. Current parser is a first-pass English-label prototype; OCR results must be checked.
- Production-grade analytics, baselines, recovery scores, and recommendations. Dashboard deliberately shows dashes until real data is available.
- APK signing and Play Store release configuration.

## Build

Open this folder in Android Studio (recent stable version), allow Gradle sync, and install on an Android 9+ device. The project uses compileSdk 36, Android Gradle Plugin 8.13.2, Kotlin 2.2.21, and JDK 17. Android SDK Platform 36 and compatible Build Tools must be installed in Android Studio SDK Manager.

This workspace did not have Android SDK or Gradle installed, so an APK could not be compiled or device-tested here. Treat this as a source project foundation, not a ready-to-install APK.

## Health Connect notes

- On Android 14+, Health Connect is part of the system. On Android 13 and lower, the Health Connect app must be installed.
- User grants each read permission explicitly. Permissions can be revoked at any time.
- Historical reads may be limited unless the app obtains the required history permission. Do not assume that a 10-year Garmin history will be available through Health Connect; use the Garmin archive import for backfill.
- Health Connect data may be supplied by different apps/devices. Keep source attribution and avoid combining unlike proprietary scores.

## Privacy design

- Database remains in app-private local storage.
- OCR runs on-device using the bundled ML Kit model.
- No screenshot is uploaded. This prototype stores extracted text for audit but does not copy the image into the database.
- Before production, add encrypted database/backup policy, user-controlled export/delete, biometric app lock, and a clear permission/data-use screen.

## Cloud APK build (GitHub Actions)

A workflow is included at `.github/workflows/build-apk.yml`. Upload this project to a GitHub repository; every push to `main`/`master` builds `app-debug.apk` and uploads it as the `TRI-METRIC-debug-apk` artifact. You can also start it from the repository's **Actions** tab using **Run workflow**. See `BUILD_APK_GITHUB_RU.md` for step-by-step Russian instructions.

The workflow currently creates a debug APK for testing. It is not a Play Store release and uses the runner's debug signing key; stable in-place upgrades require configuring a persistent release keystore securely in GitHub Secrets.
