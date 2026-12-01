package com.rsos.rsosupdater.pm;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.rsos.rsosupdater.data.AppIconCache;
import com.rsos.rsosupdater.data.DirectoryRepository;
import com.rsos.rsosupdater.data.DownloadDatabase;
import com.rsos.rsosupdater.download.BulkUpdateCoordinator;
import com.rsos.rsosupdater.model.AppStateItem;
import com.rsos.rsosupdater.model.DownloadRecord;
import com.rsos.rsosupdater.model.DownloadState;
import com.rsos.rsosupdater.notifications.NotificationHelper;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppInstaller {

    private static class PendingInstallTask {
        @NonNull final String entryKey;
        @NonNull final String appName;
        @NonNull final String packageName;
        @NonNull final File apkFile;
        final boolean isUpdate;

        PendingInstallTask(
                @NonNull String entryKey,
                @NonNull String appName,
                @NonNull String packageName,
                @NonNull File apkFile,
                boolean isUpdate
        ) {
            this.entryKey = entryKey;
            this.appName = appName;
            this.packageName = packageName;
            this.apkFile = apkFile;
            this.isUpdate = isUpdate;
        }
    }

    private final Context context;
    private final DownloadDatabase downloadDb;
    private final DirectoryRepository repository;
    private final PackageStateHelper packageHelper;
    private final ApkVerifier apkVerifier;
    private final NotificationHelper notificationHelper;
    private final AppIconCache iconCache;

    @Nullable
    private BulkUpdateCoordinator bulkCoordinator;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Set<String> activeOrQueuedEntries = new HashSet<>();
    private final Queue<PendingInstallTask> installQueue = new ArrayDeque<>();
    private final Map<Integer, String> sessionToEntryKey = new HashMap<>();
    @Nullable
    private PendingInstallTask currentTask = null;

    private final MutableLiveData<Intent> confirmIntentEvent = new MutableLiveData<>(null);
    private final MutableLiveData<Boolean> unknownSourcesPermissionNeededEvent = new MutableLiveData<>(false);
    private final MutableLiveData<String> installMessageEvent = new MutableLiveData<>(null);

    private volatile boolean activityForeground = false;

    public AppInstaller(
            @NonNull Context context,
            @NonNull DownloadDatabase downloadDb,
            @NonNull DirectoryRepository repository,
            @NonNull PackageStateHelper packageHelper,
            @NonNull ApkVerifier apkVerifier,
            @NonNull NotificationHelper notificationHelper,
            @NonNull AppIconCache iconCache
    ) {
        this.context = context.getApplicationContext();
        this.downloadDb = downloadDb;
        this.repository = repository;
        this.packageHelper = packageHelper;
        this.apkVerifier = apkVerifier;
        this.notificationHelper = notificationHelper;
        this.iconCache = iconCache;

        registerSessionCallback();
    }

    public void setBulkCoordinator(@NonNull BulkUpdateCoordinator coordinator) {
        this.bulkCoordinator = coordinator;
    }

    public void setActivityForeground(boolean foreground) {
        this.activityForeground = foreground;
    }

    @NonNull
    public LiveData<Intent> getConfirmIntentEvent() {
        return confirmIntentEvent;
    }

    public void consumeConfirmIntentEvent() {
        confirmIntentEvent.postValue(null);
    }

    @NonNull
    public LiveData<Boolean> getUnknownSourcesPermissionNeededEvent() {
        return unknownSourcesPermissionNeededEvent;
    }

    public void consumeUnknownSourcesPermissionNeededEvent() {
        unknownSourcesPermissionNeededEvent.postValue(false);
    }

    @NonNull
    public LiveData<String> getInstallMessageEvent() {
        return installMessageEvent;
    }

    public void consumeInstallMessageEvent() {
        installMessageEvent.postValue(null);
    }

    public void verifyAndInstallAsync(@NonNull String entryKey) {
        synchronized (this) {
            if (activeOrQueuedEntries.contains(entryKey)) {
                return;
            }
            activeOrQueuedEntries.add(entryKey);
        }

        executor.execute(() -> {
            DownloadRecord record = downloadDb.getDownload(entryKey);
            AppStateItem item = repository.findItemByEntryKey(entryKey);

            if (record == null || item == null) {
                finishEarlyWithError(entryKey, entryKey, "Download record or app metadata missing.");
                return;
            }

            File apkFile = new File(record.filePath);
            record.state = DownloadState.VERIFYING;
            record.errorMessage = null;
            record.installProgress = 0;
            record.updatedAt = System.currentTimeMillis();
            downloadDb.upsertDownload(record);
            repository.refreshStates();

            ApkVerifier.VerificationResult vr = apkVerifier.verify(apkFile, item.directoryApp);
            if (!vr.valid || vr.packageName == null) {
                String err = vr.errorMessage != null ? vr.errorMessage : "APK verification failed.";
                record.state = DownloadState.FAILED;
                record.errorMessage = err;
                record.updatedAt = System.currentTimeMillis();
                downloadDb.upsertDownload(record);
                repository.refreshStates();
                notificationHelper.notifyInstallFailure(entryKey, record.appName, err);
                finishEarlyWithError(entryKey, record.appName, err);
                return;
            }

            // Persist discovered package name & refresh PackageManager state before install
            downloadDb.saveDiscoveredPackage(entryKey, vr.packageName);
            record.packageName = vr.packageName;

            boolean privileged = packageHelper.hasSilentInstallPrivilege();
            boolean canRequest = packageHelper.canRequestPackageInstalls();
            if (!privileged && !canRequest) {
                record.state = DownloadState.COMPLETED;
                record.errorMessage = "Allow 'Install unknown apps' permission to install.";
                record.updatedAt = System.currentTimeMillis();
                downloadDb.upsertDownload(record);
                repository.refreshStates();
                synchronized (this) {
                    activeOrQueuedEntries.remove(entryKey);
                }
                unknownSourcesPermissionNeededEvent.postValue(true);
                if (bulkCoordinator != null) {
                    bulkCoordinator.onAppFinished(entryKey, false, "Install unknown apps permission required");
                }
                return;
            }

            boolean isUpdate = packageHelper.queryInstalledInfo(vr.packageName, record.appName).isInstalled;
            record.state = DownloadState.INSTALLING;
            record.installProgress = 0;
            record.errorMessage = null;
            record.updatedAt = System.currentTimeMillis();
            downloadDb.upsertDownload(record);
            repository.refreshStates();

            PendingInstallTask task = new PendingInstallTask(
                    entryKey,
                    record.appName,
                    vr.packageName,
                    apkFile,
                    isUpdate
            );

            synchronized (this) {
                installQueue.offer(task);
                if (currentTask == null) {
                    startNextTaskLocked();
                }
            }
        });
    }

    private void finishEarlyWithError(@NonNull String entryKey, @NonNull String appName, @NonNull String error) {
        synchronized (this) {
            activeOrQueuedEntries.remove(entryKey);
        }
        installMessageEvent.postValue(appName + ": " + error);
        if (bulkCoordinator != null) {
            bulkCoordinator.onAppFinished(entryKey, false, error);
        }
    }

    private void startNextTaskLocked() {
        PendingInstallTask next = installQueue.poll();
        currentTask = next;
        if (next == null) {
            return;
        }
        executor.execute(() -> commitInstallSession(next));
    }

    private void commitInstallSession(@NonNull PendingInstallTask task) {
        PackageInstaller pi = context.getPackageManager().getPackageInstaller();
        PackageInstaller.Session session = null;
        int sessionId = -1;
        try {
            PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(task.packageName);
            params.setSize(task.apkFile.length());

            boolean privileged = packageHelper.hasSilentInstallPrivilege();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.setRequireUserAction(privileged
                        ? PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
                        : PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
            }

            sessionId = pi.createSession(params);
            synchronized (this) {
                sessionToEntryKey.put(sessionId, task.entryKey);
            }

            notificationHelper.notifyInstallProgress(task.entryKey, task.appName, 0);

            session = pi.openSession(sessionId);
            try (FileInputStream fis = new FileInputStream(task.apkFile);
                 OutputStream out = session.openWrite("base.apk", 0, task.apkFile.length())) {
                byte[] buffer = new byte[32768];
                int read;
                while ((read = fis.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                session.fsync(out);
            }

            Intent callbackIntent = new Intent(context, InstallResultReceiver.class);
            callbackIntent.putExtra(InstallResultReceiver.EXTRA_ENTRY_KEY, task.entryKey);
            callbackIntent.putExtra(InstallResultReceiver.EXTRA_APP_NAME, task.appName);
            callbackIntent.putExtra(InstallResultReceiver.EXTRA_PACKAGE_NAME, task.packageName);
            callbackIntent.putExtra(InstallResultReceiver.EXTRA_IS_UPDATE, task.isUpdate);

            int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE;
            PendingIntent pendingIntent = PendingIntent.getBroadcast(
                    context,
                    Math.abs(task.entryKey.hashCode()) + sessionId,
                    callbackIntent,
                    flags
            );

            session.commit(pendingIntent.getIntentSender());
            session.close();
            session = null;
        } catch (IOException | SecurityException | IllegalArgumentException e) {
            if (session != null) {
                session.abandon();
            } else if (sessionId != -1) {
                try {
                    pi.abandonSession(sessionId);
                } catch (SecurityException ignored) {
                }
            }
            String err = "Failed to start installation: "
                    + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            onInstallResult(task.entryKey, task.appName, task.isUpdate,
                    PackageInstaller.STATUS_FAILURE, err, null);
        }
    }

    public void onPendingUserAction(@NonNull String entryKey, @NonNull String appName, @NonNull Intent confirmIntent) {
        if (activityForeground) {
            confirmIntentEvent.postValue(confirmIntent);
        } else {
            Intent launchIntent = new Intent(confirmIntent);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            notificationHelper.notifyInstallPendingUserAction(entryKey, appName, launchIntent);
        }
    }

    public void onInstallResult(
            @NonNull String entryKey,
            @NonNull String appName,
            boolean isUpdate,
            int status,
            @Nullable String message,
            @Nullable String packageName
    ) {
        executor.execute(() -> {
            DownloadRecord record = downloadDb.getDownload(entryKey);

            if (status == PackageInstaller.STATUS_SUCCESS) {
                if (packageName != null && !packageName.isEmpty()) {
                    downloadDb.saveDiscoveredPackage(entryKey, packageName);
                }
                if (record != null) {
                    File apkFile = new File(record.filePath);
                    if (apkFile.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        apkFile.delete();
                    }
                    record.state = DownloadState.INSTALLED;
                    record.installProgress = 100;
                    record.errorMessage = null;
                    record.updatedAt = System.currentTimeMillis();
                    downloadDb.upsertDownload(record);
                }
                iconCache.invalidate(entryKey);
                repository.refreshStates();
                notificationHelper.notifyInstallSuccess(entryKey, appName, isUpdate);
                String successMsg = isUpdate ? "Updated successfully" : "Installed successfully";
                installMessageEvent.postValue(appName + ": " + successMsg);
                if (bulkCoordinator != null) {
                    bulkCoordinator.onAppFinished(entryKey, true, successMsg);
                }
            } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                if (record != null) {
                    File apkFile = new File(record.filePath);
                    record.state = apkFile.exists() ? DownloadState.COMPLETED : DownloadState.CANCELLED;
                    record.installProgress = 0;
                    record.errorMessage = "Installation cancelled by user";
                    record.updatedAt = System.currentTimeMillis();
                    downloadDb.upsertDownload(record);
                }
                repository.refreshStates();
                notificationHelper.notifyInstallFailure(entryKey, appName, "Installation cancelled by user");
                installMessageEvent.postValue(appName + ": Installation cancelled");
                if (bulkCoordinator != null) {
                    bulkCoordinator.onAppFinished(entryKey, false, "Cancelled by user");
                }
            } else {
                String friendly = message != null && !message.isEmpty() ? message : "Installation failed";
                if (record != null) {
                    File apkFile = new File(record.filePath);
                    record.state = apkFile.exists() ? DownloadState.FAILED : DownloadState.FAILED;
                    record.installProgress = 0;
                    record.errorMessage = friendly;
                    record.updatedAt = System.currentTimeMillis();
                    downloadDb.upsertDownload(record);
                }
                repository.refreshStates();
                notificationHelper.notifyInstallFailure(entryKey, appName, friendly);
                installMessageEvent.postValue(appName + ": " + friendly);
                if (bulkCoordinator != null) {
                    bulkCoordinator.onAppFinished(entryKey, false, friendly);
                }
            }

            synchronized (this) {
                activeOrQueuedEntries.remove(entryKey);
                if (currentTask != null && currentTask.entryKey.equals(entryKey)) {
                    currentTask = null;
                    startNextTaskLocked();
                }
            }
        });
    }

    private void registerSessionCallback() {
        PackageInstaller pi = context.getPackageManager().getPackageInstaller();
        pi.registerSessionCallback(new PackageInstaller.SessionCallback() {
            @Override
            public void onCreated(int sessionId) {
            }

            @Override
            public void onBadgingChanged(int sessionId) {
            }

            @Override
            public void onActiveChanged(int sessionId, boolean active) {
            }

            @Override
            public void onProgressChanged(int sessionId, float progress) {
                String entryKey;
                synchronized (AppInstaller.this) {
                    entryKey = sessionToEntryKey.get(sessionId);
                }
                if (entryKey == null) return;
                int pct = Math.max(0, Math.min(100, Math.round(progress * 100f)));
                executor.execute(() -> {
                    DownloadRecord record = downloadDb.getDownload(entryKey);
                    if (record != null && record.state == DownloadState.INSTALLING) {
                        record.installProgress = pct;
                        record.updatedAt = System.currentTimeMillis();
                        downloadDb.upsertDownload(record);
                        repository.refreshStates();
                        notificationHelper.notifyInstallProgress(entryKey, record.appName, pct);
                    }
                });
            }

            @Override
            public void onFinished(int sessionId, boolean success) {
                synchronized (AppInstaller.this) {
                    sessionToEntryKey.remove(sessionId);
                }
            }
        }, mainHandler);
    }
}
