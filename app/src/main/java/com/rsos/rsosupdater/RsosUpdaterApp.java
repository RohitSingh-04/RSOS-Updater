package com.rsos.rsosupdater;

import android.app.Application;
import android.content.Context;

import androidx.annotation.NonNull;

import com.rsos.rsosupdater.data.AppIconCache;
import com.rsos.rsosupdater.data.AppPreferences;
import com.rsos.rsosupdater.data.DirectoryRepository;
import com.rsos.rsosupdater.data.DownloadDatabase;
import com.rsos.rsosupdater.download.BulkUpdateCoordinator;
import com.rsos.rsosupdater.download.DownloadManager;
import com.rsos.rsosupdater.notifications.NotificationHelper;
import com.rsos.rsosupdater.pm.ApkVerifier;
import com.rsos.rsosupdater.pm.AppInstaller;
import com.rsos.rsosupdater.pm.PackageStateHelper;
import com.rsos.rsosupdater.worker.UpdateScheduler;

import java.util.List;

public class RsosUpdaterApp extends Application {

    private AppPreferences preferences;
    private DownloadDatabase downloadDatabase;
    private PackageStateHelper packageStateHelper;
    private ApkVerifier apkVerifier;
    private AppIconCache iconCache;
    private NotificationHelper notificationHelper;
    private DirectoryRepository repository;
    private BulkUpdateCoordinator bulkCoordinator;
    private AppInstaller appInstaller;
    private DownloadManager downloadManager;

    @NonNull
    public static RsosUpdaterApp from(@NonNull Context context) {
        return (RsosUpdaterApp) context.getApplicationContext();
    }

    @Override
    public void onCreate() {
        super.onCreate();

        preferences = new AppPreferences(this);
        downloadDatabase = new DownloadDatabase(this);
        packageStateHelper = new PackageStateHelper(this);
        apkVerifier = new ApkVerifier(this);
        iconCache = new AppIconCache(this);
        notificationHelper = new NotificationHelper(this);
        notificationHelper.createNotificationChannels();

        repository = new DirectoryRepository(this, preferences, downloadDatabase, packageStateHelper);
        bulkCoordinator = new BulkUpdateCoordinator(repository, downloadDatabase, notificationHelper);
        appInstaller = new AppInstaller(
                this,
                downloadDatabase,
                repository,
                packageStateHelper,
                apkVerifier,
                notificationHelper,
                iconCache
        );
        downloadManager = new DownloadManager(
                this,
                downloadDatabase,
                repository,
                notificationHelper,
                appInstaller,
                bulkCoordinator
        );

        appInstaller.setBulkCoordinator(bulkCoordinator);
        bulkCoordinator.attachDependencies(downloadManager, appInstaller);

        List<String> interrupted = downloadDatabase.reconcileOnStartup();
        repository.loadCachedDirectory();
        for (String entryKey : interrupted) {
            UpdateScheduler.scheduleInterruptedDownloadResume(this, entryKey);
        }

        UpdateScheduler.ensureScheduledIfEnabled(this, preferences);
    }

    @NonNull
    public AppPreferences getPreferences() {
        return preferences;
    }

    @NonNull
    public DownloadDatabase getDownloadDatabase() {
        return downloadDatabase;
    }

    @NonNull
    public PackageStateHelper getPackageStateHelper() {
        return packageStateHelper;
    }

    @NonNull
    public AppIconCache getIconCache() {
        return iconCache;
    }

    @NonNull
    public NotificationHelper getNotificationHelper() {
        return notificationHelper;
    }

    @NonNull
    public DirectoryRepository getRepository() {
        return repository;
    }

    @NonNull
    public BulkUpdateCoordinator getBulkCoordinator() {
        return bulkCoordinator;
    }

    @NonNull
    public AppInstaller getAppInstaller() {
        return appInstaller;
    }

    @NonNull
    public DownloadManager getDownloadManager() {
        return downloadManager;
    }
}
