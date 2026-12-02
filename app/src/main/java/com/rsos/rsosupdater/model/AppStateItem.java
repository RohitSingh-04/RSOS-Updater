package com.rsos.rsosupdater.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

public class AppStateItem {
    @NonNull
    public final DirectoryApp directoryApp;
    @NonNull
    public final String effectivePackageName;
    @NonNull
    public final InstalledAppInfo installedInfo;
    @NonNull
    public final AppInstallStatus installStatus;
    @Nullable
    public final DownloadRecord downloadRecord;
    public final boolean launchable;

    public AppStateItem(
            @NonNull DirectoryApp directoryApp,
            @NonNull String effectivePackageName,
            @NonNull InstalledAppInfo installedInfo,
            @NonNull AppInstallStatus installStatus,
            @Nullable DownloadRecord downloadRecord,
            boolean launchable
    ) {
        this.directoryApp = directoryApp;
        this.effectivePackageName = effectivePackageName;
        this.installedInfo = installedInfo;
        this.installStatus = installStatus;
        this.downloadRecord = downloadRecord;
        this.launchable = launchable;
    }

    public boolean isSystemApp() {
        if (installedInfo.isInstalled) {
            return installedInfo.isSystemApp || installedInfo.isUpdatedSystemApp;
        }
        if (installedInfo.visibilityRestricted) {
            return false;
        }
        return Boolean.TRUE.equals(directoryApp.declaredSystemApp);
    }

    @NonNull
    public String getAppTypeLabel() {
        if (installedInfo.isInstalled) {
            if (installedInfo.isUpdatedSystemApp) {
                return "System App (Updated)";
            }
            if (installedInfo.isSystemApp) {
                return "System App";
            }
            return "User App";
        }
        if (installedInfo.visibilityRestricted) {
            return "Unknown (Restricted)";
        }
        if (directoryApp.declaredSystemApp != null) {
            return directoryApp.declaredSystemApp ? "System App" : "User App";
        }
        return "Application";
    }

    @NonNull
    public DownloadState getEffectiveDownloadState() {
        return downloadRecord != null ? downloadRecord.state : DownloadState.IDLE;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AppStateItem)) return false;
        AppStateItem that = (AppStateItem) o;
        return launchable == that.launchable
                && directoryApp.equals(that.directoryApp)
                && effectivePackageName.equals(that.effectivePackageName)
                && installedInfo.equals(that.installedInfo)
                && installStatus == that.installStatus
                && Objects.equals(downloadRecord, that.downloadRecord);
    }

    @Override
    public int hashCode() {
        return Objects.hash(directoryApp, effectivePackageName, installedInfo,
                installStatus, downloadRecord, launchable);
    }
}
