package com.rsos.rsosupdater.download;

import androidx.annotation.NonNull;

import com.rsos.rsosupdater.data.DirectoryRepository;
import com.rsos.rsosupdater.data.DownloadDatabase;
import com.rsos.rsosupdater.model.AppStateItem;
import com.rsos.rsosupdater.model.BulkUpdateState;
import com.rsos.rsosupdater.model.DownloadRecord;
import com.rsos.rsosupdater.model.DownloadState;
import com.rsos.rsosupdater.notifications.NotificationHelper;
import com.rsos.rsosupdater.pm.AppInstaller;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class BulkUpdateCoordinator {

    private final DirectoryRepository repository;
    private final DownloadDatabase downloadDb;
    private final NotificationHelper notificationHelper;
    private DownloadManager downloadManager;
    private AppInstaller appInstaller;

    private final Map<String, BulkUpdateState.ItemResult> trackedItems = new LinkedHashMap<>();
    private boolean active = false;
    private boolean finished = false;

    public BulkUpdateCoordinator(
            @NonNull DirectoryRepository repository,
            @NonNull DownloadDatabase downloadDb,
            @NonNull NotificationHelper notificationHelper
    ) {
        this.repository = repository;
        this.downloadDb = downloadDb;
        this.notificationHelper = notificationHelper;
    }

    public void attachDependencies(
            @NonNull DownloadManager downloadManager,
            @NonNull AppInstaller appInstaller
    ) {
        this.downloadManager = downloadManager;
        this.appInstaller = appInstaller;
    }

    public synchronized boolean isActive() {
        return active;
    }

    public synchronized void startBulkUpdate(@NonNull List<AppStateItem> updates) {
        if (active || updates.isEmpty()) {
            return;
        }
        trackedItems.clear();
        active = true;
        finished = false;

        for (AppStateItem item : updates) {
            trackedItems.put(
                    item.directoryApp.entryKey,
                    new BulkUpdateState.ItemResult(
                            item.directoryApp.entryKey,
                            item.directoryApp.appName,
                            false,
                            false,
                            "Queued for update"
                    )
            );
        }
        publishState("Starting updates for " + updates.size() + " apps...");

        for (AppStateItem item : updates) {
            DownloadRecord existing = downloadDb.getDownload(item.directoryApp.entryKey);
            if (existing != null
                    && existing.state == DownloadState.COMPLETED
                    && new File(existing.filePath).exists()) {
                existing.isBulkUpdate = true;
                downloadDb.upsertDownload(existing);
                appInstaller.verifyAndInstallAsync(item.directoryApp.entryKey);
            } else {
                downloadManager.startOrResumeDownload(item, true, true);
            }
        }
    }

    public synchronized void onAppFinished(
            @NonNull String entryKey,
            boolean success,
            @NonNull String message
    ) {
        if (!active || !trackedItems.containsKey(entryKey)) {
            return;
        }
        BulkUpdateState.ItemResult prev = trackedItems.get(entryKey);
        if (prev == null || prev.finished) {
            return;
        }

        trackedItems.put(
                entryKey,
                new BulkUpdateState.ItemResult(entryKey, prev.appName, true, success, message)
        );
        evaluateCompletion();
    }

    public synchronized void dismissSummary() {
        if (active) return;
        trackedItems.clear();
        finished = false;
        repository.postBulkUpdateState(BulkUpdateState.idle());
    }

    private void evaluateCompletion() {
        int total = trackedItems.size();
        int completed = 0;
        int succeeded = 0;
        int failed = 0;
        String nextPending = null;

        for (BulkUpdateState.ItemResult r : trackedItems.values()) {
            if (r.finished) {
                completed++;
                if (r.success) succeeded++;
                else failed++;
            } else if (nextPending == null) {
                nextPending = r.appName;
            }
        }

        if (completed >= total && total > 0) {
            active = false;
            finished = true;
            String summary = "Completed: " + succeeded + " succeeded, " + failed + " failed";
            BulkUpdateState state = new BulkUpdateState(
                    false,
                    true,
                    total,
                    completed,
                    succeeded,
                    failed,
                    summary,
                    new ArrayList<>(trackedItems.values())
            );
            repository.postBulkUpdateState(state);
            notificationHelper.notifyBulkUpdateSummary(state);
        } else {
            String step = nextPending != null
                    ? "Updating " + nextPending + " (" + completed + "/" + total + " complete)"
                    : "Updating (" + completed + "/" + total + " complete)";
            publishState(step);
        }
    }

    private void publishState(@NonNull String message) {
        int total = trackedItems.size();
        int completed = 0;
        int succeeded = 0;
        int failed = 0;
        for (BulkUpdateState.ItemResult r : trackedItems.values()) {
            if (r.finished) {
                completed++;
                if (r.success) succeeded++;
                else failed++;
            }
        }
        repository.postBulkUpdateState(new BulkUpdateState(
                active,
                finished,
                total,
                completed,
                succeeded,
                failed,
                message,
                new ArrayList<>(trackedItems.values())
        ));
    }
}
