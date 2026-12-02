# RSOS Updater — Working Guide & User Manual

This guide explains how **RSOS Updater** works internally and how to use every feature in the application.

---

## Part 1: How to Use RSOS Updater

### 1. Directory Tab
The **Directory** tab displays every application listed in the remote `app.json` catalog.

- **Search:** Type an app name, package name, category, or description in the search bar to filter results live.
- **Filter Chips:** Select `All`, `Updates`, `System`, `User`, or any category chip populated from the directory.
- **Refresh:** Pull down on the list or tap **Refresh** to reload the directory metadata.
- **Check for Updates:** Tap **Check for Updates** in the top bar at any time to immediately fetch the latest `app.json`, compare versions against installed apps, and display either the update count or `"All applications are up to date"`.
- **Card Actions:**
  - **Install:** Downloads, verifies, and installs an app that is not yet installed.
  - **Update:** Downloads, verifies, and installs a newer version for an already-installed app (user or system app).
  - **Pause / Resume / Cancel:** Control active downloads directly from the card or notification shade. Partial bytes are preserved on Pause and resumed via HTTP `Range` requests.
  - **Retry:** Appears if a download or verification/installation step fails.
  - **Install APK:** Appears when an APK has finished downloading and is ready for verification and installation.
  - **Open / Installed:** Launches an up-to-date app (or shows `Installed` for non-launchable system/background packages). If the device already has a newer version than the directory, downgrades are blocked.

### 2. Updates Tab
The **Updates** tab lists only applications that have a newer version available in the directory.

- **Badge Count:** The bottom navigation bar shows a numeric badge with the number of available updates.
- **Individual Updates:** Update, pause, resume, cancel, or retry any listed app independently.
- **Update All:** Downloads all pending updates, verifies each APK independently, installs verified APKs sequentially via `PackageInstaller`, shows an **Overall Update Progress** bar, and displays a **Bulk Update Summary** detailing which apps succeeded or failed.

### 3. Settings Tab
The **Settings** tab manages background scheduling, permissions, and storage:

- **Automatically Check for Updates (Default: ON):**
  - When **ON**, schedules a persistent `WorkManager` job every **20 days** (requiring network connectivity) to check for directory updates and post a notification if new updates are found. Automatic checks never auto-download or auto-install.
  - When **OFF**, cancels the 20-day background schedule. Manual **Check for Updates** remains available at all times.
- **Installer & System Permissions:**
  - Shows whether privileged silent install (`android.permission.INSTALL_PACKAGES`) is granted by the OS.
  - Shows and provides quick configuration links for **Install unknown apps** (required for standard user-confirmed installs) and **Notifications**.
  - Shows **Package visibility** status (`QUERY_ALL_PACKAGES`).
- **Clear Downloaded APK Cache:** Removes completed or stale `.apk` files from private app storage without affecting active or paused downloads.

---

## Part 2: Internal Architecture & Working Guide

### 1. Directory Sync & Caching Flow
1. [`DirectoryRepository`](../app/src/main/java/com/rsos/rsosupdater/data/DirectoryRepository.java) downloads `app.json` over HTTPS (following redirects up to 10 hops) and parses it via [`DirectoryParser`](../app/src/main/java/com/rsos/rsosupdater/data/DirectoryParser.java). Every entry must declare a non-empty `package_name`, which serves as its stable `entryKey`.
2. [`AppIconCache`](../app/src/main/java/com/rsos/rsosupdater/data/AppIconCache.java) downloads app icons asynchronously from the JSON `icon_url` into an `LruCache`, falling back to `ic_app_placeholder` if missing or unavailable.
3. On success, the raw JSON is atomically written to `filesDir/directory_cache.json` and `last_check_timestamp` is persisted in [`AppPreferences`](../app/src/main/java/com/rsos/rsosupdater/data/AppPreferences.java).
4. On network or JSON parse errors, the previous cached directory remains intact and an explicit error banner with **Retry** is surfaced—never falsely reporting `"All applications are up to date"`.

### 2. `PackageManager` State & System App Updates
1. [`PackageStateHelper`](../app/src/main/java/com/rsos/rsosupdater/pm/PackageStateHelper.java) queries `PackageManager` directly by `package_name` as the authoritative source for installation status, `longVersionCode`, `versionName`, and flags (`FLAG_SYSTEM`, `FLAG_UPDATED_SYSTEM_APP`).
2. When an app is installed, Android flags win for System vs. User classification; when uninstalled, JSON `is_system` is used as a fallback; when package visibility is restricted, status is reported as `VISIBILITY_RESTRICTED` (`Unknown (Restricted)`) rather than guessing.
3. System app updates are committed through Android's `PackageInstaller`. Android installs the updated APK into `/data/app` and sets `FLAG_UPDATED_SYSTEM_APP` while keeping the original system APK untouched under `/system`.
4. [`PackageChangeReceiver`](../app/src/main/java/com/rsos/rsosupdater/pm/PackageChangeReceiver.java) listens for `PACKAGE_ADDED`, `PACKAGE_REPLACED`, and `PACKAGE_REMOVED` so UI state refreshes immediately even if apps are modified outside the updater.

### 3. Persistent Resumable Downloads
1. [`DownloadManager`](../app/src/main/java/com/rsos/rsosupdater/download/DownloadManager.java) rejects duplicate download requests for an already-queued/active `entryKey` and records state in [`DownloadDatabase`](../app/src/main/java/com/rsos/rsosupdater/data/DownloadDatabase.java).
2. [`DownloadService`](../app/src/main/java/com/rsos/rsosupdater/download/DownloadService.java) runs as a `dataSync` foreground service so downloads continue when the user leaves the Activity.
3. [`ApkDownloader`](../app/src/main/java/com/rsos/rsosupdater/download/ApkDownloader.java) writes to `<entryKey>.apk.part`:
   - Checks available device space with `StatFs` before writing.
   - Sends `Range: bytes=<offset>-` and `If-Range` headers when resuming.
   - Handles `206 Partial Content` (append), `200 OK` (restart from 0), and `416 Range Not Satisfiable`.
   - Atomically renames `.apk.part` to `.apk` only when all expected bytes are written.
4. On app startup or device reboot ([`BootReceiver`](../app/src/main/java/com/rsos/rsosupdater/worker/BootReceiver.java)), `DownloadDatabase.reconcileOnStartup()` syncs database progress with `.part` files on disk and schedules [`DownloadResumeWorker`](../app/src/main/java/com/rsos/rsosupdater/worker/DownloadResumeWorker.java) via `WorkManager` for downloads that were interrupted (not user-paused).

### 4. Verification & Installation Pipeline
1. Before committing to `PackageInstaller`, [`ApkVerifier`](../app/src/main/java/com/rsos/rsosupdater/pm/ApkVerifier.java) validates:
   - File integrity and archive parseability (`getPackageArchiveInfo` with `GET_SIGNING_CERTIFICATES`).
   - Package name and version code against directory metadata (when specified).
   - Optional SHA-256 digest.
   - Anti-downgrade check against the installed `longVersionCode` and `versionName`.
   - Signing certificate match against the installed app, including `SigningInfo.getSigningCertificateHistory()` for legitimate key rotation.
2. [`AppInstaller`](../app/src/main/java/com/rsos/rsosupdater/pm/AppInstaller.java) queues verified APKs sequentially so multiple commits during **Update All** do not collide:
   - Checks `checkSelfPermission("android.permission.INSTALL_PACKAGES") == PERMISSION_GRANTED` before requesting `USER_ACTION_NOT_REQUIRED`.
   - Otherwise uses `USER_ACTION_REQUIRED` and routes `STATUS_PENDING_USER_ACTION` to the foreground Activity (or a high-priority notification action if backgrounded).
3. [`InstallResultReceiver`](../app/src/main/java/com/rsos/rsosupdater/pm/InstallResultReceiver.java) handles `STATUS_SUCCESS`, `STATUS_FAILURE_ABORTED` (keeping the verified APK ready to retry), and all failure codes, re-querying `PackageManager` and updating [`BulkUpdateCoordinator`](../app/src/main/java/com/rsos/rsosupdater/download/BulkUpdateCoordinator.java).

### 5. Notifications & 20-Day Background Checks
- [`NotificationHelper`](../app/src/main/java/com/rsos/rsosupdater/notifications/NotificationHelper.java) creates three separate channels (`rsos_downloads`, `rsos_installations`, `rsos_updates`) and wires notification buttons through [`NotificationActionReceiver`](../app/src/main/java/com/rsos/rsosupdater/notifications/NotificationActionReceiver.java).
- [`UpdateScheduler`](../app/src/main/java/com/rsos/rsosupdater/worker/UpdateScheduler.java) schedules [`AutoUpdateCheckWorker`](../app/src/main/java/com/rsos/rsosupdater/worker/AutoUpdateCheckWorker.java) with a `20`-day `PeriodicWorkRequest` (`NetworkType.CONNECTED`). Update notifications compare a sorted update signature hash against `last_notified_updates_hash` so users are not repeatedly alerted about unchanged updates.
