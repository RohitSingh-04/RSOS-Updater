package com.rsos.rsosupdater.download;

import android.content.Context;

import androidx.annotation.NonNull;

import com.rsos.rsosupdater.data.DirectoryRepository;
import com.rsos.rsosupdater.data.DownloadDatabase;
import com.rsos.rsosupdater.model.AppStateItem;
import com.rsos.rsosupdater.model.DownloadRecord;
import com.rsos.rsosupdater.model.DownloadState;
import com.rsos.rsosupdater.notifications.NotificationHelper;
import com.rsos.rsosupdater.pm.AppInstaller;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class DownloadManager {

    private final Context context;
    private final DownloadDatabase downloadDb;
    private final DirectoryRepository repository;
    private final NotificationHelper notificationHelper;
    private final AppInstaller appInstaller;
    private final BulkUpdateCoordinator bulkCoordinator;

    private final Map<String, ApkDownloader.ControlToken> activeTokens = new ConcurrentHashMap<>();

    public DownloadManager(
            @NonNull Context context,
            @NonNull DownloadDatabase downloadDb,
            @NonNull DirectoryRepository repository,
            @NonNull NotificationHelper notificationHelper,
            @NonNull AppInstaller appInstaller,
            @NonNull BulkUpdateCoordinator bulkCoordinator
    ) {
        this.context = context.getApplicationContext();
        this.downloadDb = downloadDb;
        this.repository = repository;
        this.notificationHelper = notificationHelper;
        this.appInstaller = appInstaller;
        this.bulkCoordinator = bulkCoordinator;
    }

    public void startOrResumeDownload(
            @NonNull AppStateItem item,
            boolean autoInstallAfter,
            boolean isBulkUpdate
    ) {
        String entryKey = item.directoryApp.entryKey;
        if (activeTokens.containsKey(entryKey)) {
            // Prevent duplicate download tasks
            return;
        }

        DownloadRecord existing = downloadDb.getDownload(entryKey);
        if (existing != null && existing.state.isBusy()) {
            return;
        }

        File apkFile = DownloadDatabase.getApkFile(context, entryKey);
        if (existing != null
                && existing.state == DownloadState.COMPLETED
                && apkFile.exists()
                && apkFile.length() > 0L
                && existing.url.equals(item.directoryApp.downloadUrl)) {
            if (autoInstallAfter) {
                appInstaller.verifyAndInstallAsync(entryKey);
            }
            return;
        }

        DownloadRecord record;
        if (existing != null && existing.url.equals(item.directoryApp.downloadUrl)) {
            record = existing;
            record.state = DownloadState.QUEUED;
            record.userPaused = false;
            record.errorMessage = null;
            record.isBulkUpdate = record.isBulkUpdate || isBulkUpdate;
            record.updatedAt = System.currentTimeMillis();
        } else {
            File partFile = DownloadDatabase.getPartFile(apkFile);
            if (partFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                partFile.delete();
            }
            if (apkFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                apkFile.delete();
            }
            record = new DownloadRecord(
                    entryKey,
                    item.effectivePackageName,
                    item.directoryApp.appName,
                    item.directoryApp.downloadUrl,
                    apkFile.getAbsolutePath(),
                    item.directoryApp.declaredSizeBytes,
                    0L,
                    null,
                    null,
                    false,
                    DownloadState.QUEUED,
                    false,
                    null,
                    item.directoryApp.latestVersionName,
                    item.directoryApp.latestVersionCode,
                    item.directoryApp.sha256,
                    isBulkUpdate,
                    0,
                    System.currentTimeMillis()
            );
        }

        downloadDb.upsertDownload(record);
        repository.refreshStates();

        DownloadService.enqueueDownload(context, entryKey, autoInstallAfter);
    }

    public void pauseDownload(@NonNull String entryKey) {
        ApkDownloader.ControlToken token = activeTokens.get(entryKey);
        if (token != null) {
            token.paused = true;
        } else {
            DownloadRecord record = downloadDb.getDownload(entryKey);
            if (record != null && record.state == DownloadState.QUEUED) {
                record.state = DownloadState.PAUSED;
                record.userPaused = true;
                record.updatedAt = System.currentTimeMillis();
                downloadDb.upsertDownload(record);
                repository.refreshStates();
                notificationHelper.notifyDownloadPaused(record);
            }
        }
    }

    public void resumeDownload(@NonNull String entryKey, boolean autoInstallAfter) {
        AppStateItem item = repository.findItemByEntryKey(entryKey);
        if (item != null) {
            startOrResumeDownload(item, autoInstallAfter, false);
            return;
        }
        DownloadRecord existing = downloadDb.getDownload(entryKey);
        if (existing != null && !existing.state.isBusy() && !activeTokens.containsKey(entryKey)) {
            existing.state = DownloadState.QUEUED;
            existing.userPaused = false;
            existing.errorMessage = null;
            existing.updatedAt = System.currentTimeMillis();
            downloadDb.upsertDownload(existing);
            repository.refreshStates();
            DownloadService.enqueueDownload(context, entryKey, autoInstallAfter);
        }
    }

    public void retryDownload(@NonNull String entryKey, boolean autoInstallAfter) {
        DownloadRecord existing = downloadDb.getDownload(entryKey);
        if (existing != null) {
            File apkFile = new File(existing.filePath);
            if (apkFile.exists() && apkFile.length() > 0L) {
                // Retry verification/installation directly if APK already downloaded
                appInstaller.verifyAndInstallAsync(entryKey);
                return;
            }
        }
        resumeDownload(entryKey, autoInstallAfter);
    }

    public void cancelDownload(@NonNull String entryKey) {
        ApkDownloader.ControlToken token = activeTokens.get(entryKey);
        if (token != null) {
            token.cancelled = true;
        } else {
            DownloadRecord existing = downloadDb.getDownload(entryKey);
            if (existing != null) {
                File apk = new File(existing.filePath);
                File part = DownloadDatabase.getPartFile(apk);
                if (part.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    part.delete();
                }
                if (apk.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    apk.delete();
                }
                downloadDb.deleteDownload(entryKey);
                repository.refreshStates();
            }
            notificationHelper.cancelDownloadNotification(entryKey);
            bulkCoordinator.onAppFinished(entryKey, false, "Cancelled");
        }
    }

    public void installDownloadedApk(@NonNull String entryKey) {
        appInstaller.verifyAndInstallAsync(entryKey);
    }

    @NonNull
    public ApkDownloader.ControlToken registerToken(@NonNull String entryKey) {
        ApkDownloader.ControlToken token = new ApkDownloader.ControlToken();
        activeTokens.put(entryKey, token);
        return token;
    }

    public void unregisterToken(@NonNull String entryKey) {
        activeTokens.remove(entryKey);
    }

    public int getActiveCount() {
        return activeTokens.size();
    }
}
