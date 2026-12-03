# TRI-METRIC Android — v0.3.0 stabilization build

Independent, offline-first sports health and performance analytics app. This product has its own platform identity; its visual language uses a geometric white/lime V mark, black/graphite surfaces, and restrained high-contrast typography.

## v0.2.0 visual refresh
- Updated app header with a custom geometric V mark and TRI-METRIC wordmark.
- Refined black, graphite, white and acid-lime palette.
- Increased visual hierarchy and card rounding while preserving the existing local-first architecture and Health Connect / screenshot OCR flows.
- Base visual version: `0.2.0` (versionCode 2).

This stabilization branch advances the Android version to `0.3.0` (versionCode 3). The application ID remains `com.trimetric.app`.


Native Android project scaffold built with Kotlin + Jetpack Compose. The product direction is offline-first: observations are stored in a Room database on the phone. No account, cloud sync, analytics SDK, or remote OCR endpoint is configured.

## Implemented in this foundation

- Dark sports-oriented Compose shell with lime accent and bottom navigation.
- Local Room database for normalized observations, provenance, import time, optional measurement time, confidence, and deduplication key.
- Health Connect permission flow and foreground reads for aggregated steps, resting heart rate, HRV (RMSSD), and sleep sessions.
- WorkManager periodic sync entry point (6-hour cadence). Background reads require the additional Health Connect background-read permission and device support; Android may defer work. A scheduled job is not a guarantee of immediate sync.
- Screenshot picker + bundled ML Kit Text Recognition, processed on-device.
- OCR preview and explicit confirmation before saving. If the screenshot does not provide a measurement timestamp, `measuredAt` stays null; import time is stored separately.
- Local, versioned JSON backup and restore for all measurement fields except private OCR `rawText`. Import supports full restore and merge. Merge skips exact duplicates and stops without writing if an existing source record has different values.
- Source adapter contract for future WHOOP, Garmin, Oura, archive, and FIT integrations.

## Not implemented yet (do not treat as connected)

- Garmin Connect, WHOOP, and Oura OAuth/API adapters. These require provider-side app registration, scopes, review/approval where applicable, and secure token handling. No API credentials are embedded.
- ZIP/CSV/FIT archive import UI and historical backfill. Existing user exports should be connected in the next milestone, preserving original timestamps and source IDs.
- Full OCR field dictionaries, date extraction, unit normalization, confidence calibration, and image retention controls. Current parser is a first-pass English-label prototype; OCR results must be checked.
- Production-grade analytics, baselines, recovery scores, and recommendations. Dashboard deliberately shows dashes until real data is available.
- Play Store release configuration and production release publication.

## Build

Open this folder in Android Studio (recent stable version), allow Gradle sync, and install on an Android 9+ device. The project uses Gradle Wrapper 8.13, compileSdk 36, Android Gradle Plugin 8.13.2, Kotlin 2.2.21, and JDK 17. Android SDK Platform 36 and compatible Build Tools must be installed in Android Studio SDK Manager. From this directory, run `./gradlew :app:testDebugUnitTest :app:assembleDebug` or `gradlew.bat :app:testDebugUnitTest :app:assembleDebug` on Windows.

The Gradle Wrapper pins the Gradle distribution. The build still requires a JDK 17 installation and Android SDK Platform 36.

## Local data backup

Use the **Локальная резервная копия** controls in the app to create or restore a JSON file through Android's system file picker. The format is versioned independently of the Room schema. It preserves metric keys, numeric values, units, measurement and import timestamps, source IDs, sources, and confidence. It deliberately omits `rawText`.

Full restore replaces the app's current measurements after confirmation. Merge adds records with new `(source, sourceRecordId)` keys. Identical existing records are skipped. If a matching key has any different portable field, the merge stops without inserting any records. See `ADB_DEBUG_DATABASE_RECOVERY_RU.md` before changing the signing certificate of an installed debug build.

Room schema JSON is exported to `app/schemas/`. Keep each generated schema in version control. When the entity schema changes, increment the database version, add explicit `Migration` paths, and test upgrades from every supported schema. Do not use destructive migration fallback for user data.

## Health Connect notes

- On Android 14+, Health Connect is part of the system. On Android 13 and lower, the Health Connect app must be installed.
- User grants each read permission explicitly. Permissions can be revoked at any time.
- Historical reads may be limited unless the app obtains the required history permission. Do not assume that a 10-year Garmin history will be available through Health Connect; use the Garmin archive import for backfill.
- Health Connect data may be supplied by different apps/devices. Keep source attribution and avoid combining unlike proprietary scores.

## Privacy design

- Database remains in app-private local storage.
- OCR runs on-device using the bundled ML Kit model.
- No screenshot is uploaded. This prototype stores extracted text for audit but does not copy the image into the database.
- Backups are plain JSON selected and saved by the user. Protect the file as private health data. A database encryption policy, user-controlled deletion, biometric app lock, and a fuller permission/data-use screen remain future work.

## Cloud APK build (GitHub Actions)

A workflow is included at `.github/workflows/build-apk.yml`. Pushes to `main` build the debug APK with Gradle Wrapper and run local unit tests. You can also start the workflow from the repository's **Actions** tab. See `BUILD_APK_GITHUB_RU.md` for instructions.

The default workflow builds the debug APK. An optional manual input can build a separately signed release APK when the four `TRI_METRIC_RELEASE_*` GitHub Secrets are configured. It does not publish the release APK. The debug signing key and release key remain separate. Do not install a differently signed APK over an existing installation until its certificate and database backup have been checked.
