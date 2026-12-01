package com.rsos.rsosupdater.download;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.rsos.rsosupdater.RsosUpdaterApp;
import com.rsos.rsosupdater.data.DownloadDatabase;
import com.rsos.rsosupdater.model.DownloadRecord;
import com.rsos.rsosupdater.model.DownloadState;
import com.rsos.rsosupdater.notifications.NotificationHelper;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class DownloadService extends Service {

    private static final String ACTION_DOWNLOAD = "com.rsos.rsosupdater.action.DOWNLOAD";
    private static final String EXTRA_ENTRY_KEY = "extra_entry_key";
    private static final String EXTRA_AUTO_INSTALL = "extra_auto_install";

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Set<String> runningEntries = ConcurrentHashMap.newKeySet();
    private final AtomicInteger pendingTasks = new AtomicInteger(0);

    public static void enqueueDownload(
            @NonNull Context context,
            @NonNull String entryKey,
            boolean autoInstallAfter
    ) {
        Intent intent = new Intent(context, DownloadService.class);
        intent.setAction(ACTION_DOWNLOAD);
        intent.putExtra(EXTRA_ENTRY_KEY, entryKey);
        intent.putExtra(EXTRA_AUTO_INSTALL, autoInstallAfter);
        ContextCompat.startForegroundService(context, intent);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        RsosUpdaterApp app = RsosUpdaterApp.from(this);
        NotificationHelper notificationHelper = app.getNotificationHelper();

        int activeCount = Math.max(1, pendingTasks.get());
        ServiceCompat.startForeground(
                this,
                NotificationHelper.FG_DOWNLOAD_SERVICE_ID,
                notificationHelper.buildForegroundServiceNotification("Preparing download...", activeCount),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        );

        if (intent != null && ACTION_DOWNLOAD.equals(intent.getAction())) {
            String entryKey = intent.getStringExtra(EXTRA_ENTRY_KEY);
            boolean autoInstall = intent.getBooleanExtra(EXTRA_AUTO_INSTALL, true);
            if (entryKey != null && runningEntries.add(entryKey)) {
                pendingTasks.incrementAndGet();
                executor.execute(() -> runDownloadTask(app, entryKey, autoInstall));
            } else if (pendingTasks.get() == 0) {
                stopSelfSafe();
            }
        } else if (pendingTasks.get() == 0) {
            stopSelfSafe();
        }

        return START_REDELIVER_INTENT;
    }

    private void runDownloadTask(
            @NonNull RsosUpdaterApp app,
            @NonNull String entryKey,
            boolean autoInstall
    ) {
        DownloadDatabase db = app.getDownloadDatabase();
        DownloadManager dm = app.getDownloadManager();
        NotificationHelper nh = app.getNotificationHelper();

        try {
            DownloadRecord record = db.getDownload(entryKey);
            if (record == null || record.state == DownloadState.PAUSED) {
                return;
            }

            updateForegroundSummary(nh, "Downloading " + record.appName, Math.max(1, pendingTasks.get()));
            ApkDownloader.ControlToken token = dm.registerToken(entryKey);
            ApkDownloader downloader = new ApkDownloader(
                    this,
                    db,
                    app.getRepository(),
                    nh
            );

            ApkDownloader.Outcome outcome = downloader.download(record, token);
            dm.unregisterToken(entryKey);

            if (outcome == ApkDownloader.Outcome.COMPLETED && autoInstall) {
                app.getAppInstaller().verifyAndInstallAsync(entryKey);
            } else if (outcome == ApkDownloader.Outcome.FAILED) {
                String err = record.errorMessage != null ? record.errorMessage : "Download failed";
                app.getBulkCoordinator().onAppFinished(entryKey, false, err);
            } else if (outcome == ApkDownloader.Outcome.CANCELLED) {
                app.getBulkCoordinator().onAppFinished(entryKey, false, "Download cancelled");
            }
        } finally {
            runningEntries.remove(entryKey);
            if (pendingTasks.decrementAndGet() <= 0) {
                stopSelfSafe();
            }
        }
    }

    private void updateForegroundSummary(@NonNull NotificationHelper nh, @NonNull String text, int count) {
        ServiceCompat.startForeground(
                this,
                NotificationHelper.FG_DOWNLOAD_SERVICE_ID,
                nh.buildForegroundServiceNotification(text, count),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        );
    }

    private void stopSelfSafe() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
