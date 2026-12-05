# RSOS Updater

**RSOS Updater** is a native Android application directory and update manager written in **Java** for RSOS devices. It dynamically fetches an application catalog from a remote JSON directory, compares versions authoritatively against Android's `PackageManager`, performs persistent resumable APK downloads with HTTP `Range` support, verifies APK integrity and signing certificates, and installs updates for both user and preinstalled system applications via `PackageInstaller`.

> Looking for the full operational walkthrough and usage instructions? See **[docs/guide.md](docs/guide.md)**.

---
## Screenshots
<table>
  <tr>
    <td align="center">
      <img src="https://github.com/user-attachments/assets/6874df19-2bbf-4d01-9682-bb89d773f896" width="220" alt="Home Screen" /><br />
      <sub><b>RSOS Home Screen</b></sub>
    </td>
    <td align="center">
      <img src="https://github.com/user-attachments/assets/044280b3-bc86-4735-bf05-bc01fc81dac4" width = "220" alt="Installing apk"/><br/>
      <sub><b>Installing apk</b></sub>
    </td>
    <td align="center">
      <img src="https://github.com/user-attachments/assets/a1b20953-070d-42f9-8497-c1214da7d77a" width="220" alt="Downloaded APK" /><br />
      <sub><b>Downloaded APK</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="https://github.com/user-attachments/assets/276fcca3-ce33-4253-a1fb-8677911d7e88" width="220" alt="Permission popup" /><br />
      <sub><b>Permission popup</b></sub>
    </td>
    <td align="center">
      <img src="https://github.com/user-attachments/assets/351ae335-97d0-4ff2-8c2b-94acd7e3753b" width = "220" alt="Grant Permission"/><br/>
      <sub><b>Grant Permission</b></sub>
    </td>
    <td align="center">
      <img src="https://github.com/user-attachments/assets/0a1792a1-7e0c-4334-894e-ec164f87f93a" width="220" alt="Updates Frequency Section" /><br />
      <sub><b>Updates Frequency Section</b></sub>
    </td>
  </tr>
</table>

---
## Key Features

- **Dynamic Application Directory**
  - Fetches and parses the remote [`app.json`](https://github.com/RohitSingh-04/rsos-onclite-components/blob/main/RSOS-System-App-Directory/app.json) without hardcoded app entries.
  - Supports search by app name, package name, description, or category, plus dynamic filter chips (`All`, `Updates`, `System`, `User`, and JSON categories) and pull-to-refresh.
  - Retains the last valid cached directory when offline.

- **Authoritative `PackageManager` & System App Detection**
  - Queries `PackageManager` (`longVersionCode`, `versionName`, `FLAG_SYSTEM`, `FLAG_UPDATED_SYSTEM_APP`) and handles `NameNotFoundException` and package visibility restrictions.
  - Strictly enforces version rules: installs missing apps, updates older versions, shows `Open` / `Installed` when up to date, and never downgrades when a newer version is already installed.
  - Updates preinstalled system applications cleanly under `/data/app` via Android's `PackageInstaller` while preserving `/system`.

- **Persistent & Resumable APK Downloads**
  - Foreground `dataSync` service (`DownloadService`) backed by SQLite (`DownloadDatabase`) and `.part` files in app-private storage.
  - Supports HTTP `Range` / `If-Range` resumption across pause/resume, app closure, and device reboots (with `BootReceiver` + `DownloadResumeWorker`), storage space checks, and duplicate download prevention.

- **Strict Pre-Install Verification & `PackageInstaller`**
  - Verifies APK archive validity, package name, version code, optional SHA-256 checksum, downgrade protection, and signing certificate compatibility (including Android signing certificate rotation lineage).
  - Inspects actual installation privileges (`INSTALL_PACKAGES` vs `REQUEST_INSTALL_PACKAGES`) to perform silent installation only when legitimately authorized, falling back to standard user-confirmed installation otherwise.

- **Notifications, 20-Day Auto Checks & Bulk Updates**
  - Separate notification channels for downloads (Pause/Resume/Cancel/Retry/Install actions), installations, and update alerts (with deduplication so unchanged updates do not spam).
  - Automatic background checks every **20 days** via `WorkManager` (ON by default, configurable in Settings).
  - Instant manual **Check for Updates** button and a dedicated **Updates** tab with **Update All**, overall progress, and a per-app success/failure summary.

---

## Remote `app.json` Schema

The directory parser (`DirectoryParser`) requires `app_name`, `package_name`, and `url` for each entry, and reads optional metadata such as `latest_version`, `latest_version_code`, `category`, `is_system`, `icon_url`, `release_date`, and `sha256`:

```json
[
  {
    "app_name": "RSOS Updater",
    "package_name": "com.rsos.rsosupdater",
    "latest_version": "1.0.1",
    "latest_version_code": 2,
    "category": "General",
    "is_system": false,
    "release_date": "02/12/2026",
    "icon_url": "https://raw.githubusercontent.com/RohitSingh-04/RSOS-Updater/main/app/src/main/ic_launcher-playstore.png",
    "url": "https://github.com/RohitSingh-04/RSOS-Updater/releases/download/v1.0.1/RSOS-Updater.apk"
  }
]
```

- `package_name` is the canonical entry key and is queried directly via `PackageManager`.
- `icon_url` is the sole icon source (with automatic placeholder fallback when unavailable).
- `is_system` supplies the expected app type for uninstalled apps, while Android `PackageManager` flags (`FLAG_SYSTEM`, `FLAG_UPDATED_SYSTEM_APP`) are authoritative for installed apps.

---

## Project Structure

```text
app/src/main/java/com/rsos/rsosupdater/
├── MainActivity.java                 # Top bar, BottomNavigationView, global install/permission prompts
├── RsosUpdaterApp.java               # App initialization, notification channels, startup reconciliation
├── data/
│   ├── AppIconCache.java             # Async icon_url loader & LRU cache
│   ├── AppPreferences.java           # Settings, timestamps, update signature & directory JSON cache
│   ├── DirectoryParser.java          # Remote app.json parser (mandatory package_name)
│   ├── DirectoryRepository.java      # Network fetch, caching, PackageManager + download state merge
│   └── DownloadDatabase.java         # SQLite persistence for downloads
├── download/
│   ├── ApkDownloader.java            # HTTP Range downloader with redirect & storage checks
│   ├── BulkUpdateCoordinator.java    # "Update All" orchestration and final summary
│   ├── DownloadManager.java          # Download lifecycle control & deduplication
│   └── DownloadService.java          # Foreground dataSync service
├── model/                            # AppStateItem, DirectoryApp, InstalledAppInfo, DownloadRecord, etc.
├── notifications/
│   ├── NotificationActionReceiver.java
│   └── NotificationHelper.java       # 3 channels + actionable notifications
├── pm/
│   ├── ApkVerifier.java              # Integrity, metadata, downgrade & signature/rotation checks
│   ├── AppInstaller.java             # Sequential PackageInstaller session manager
│   ├── InstallResultReceiver.java    # PackageInstaller status & user confirmation handling
│   ├── PackageChangeReceiver.java    # External package add/replace/remove listener
│   └── PackageStateHelper.java       # PackageManager queries, flags & version comparisons
├── ui/
│   ├── AppListAdapter.java           # ListAdapter with DiffUtil payload updates
│   ├── DirectoryFragment.java
│   ├── UpdatesFragment.java
│   └── SettingsFragment.java
└── worker/
    ├── AutoUpdateCheckWorker.java    # 20-day periodic WorkManager task
    ├── BootReceiver.java             # Post-reboot download & schedule recovery
    ├── DownloadResumeWorker.java     # WorkManager resume for interrupted downloads
    └── UpdateScheduler.java          # PeriodicWorkRequest scheduling & cancellation
```

---

## Requirements & Build

- **Language:** Java 11
- **Min SDK:** 29 (Android 10)
- **Compile / Target SDK:** 37
- **Build & Test:**

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```
