package com.rsos.rsosupdater.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

public class InstalledAppInfo {
    public final boolean isInstalled;
    public final boolean visibilityRestricted;
    @Nullable
    public final String packageName;
    @Nullable
    public final String versionName;
    public final long longVersionCode;
    public final boolean isSystemApp;
    public final boolean isUpdatedSystemApp;
    @Nullable
    public final String appLabel;
    public final int applicationFlags;

    public InstalledAppInfo(
            boolean isInstalled,
            boolean visibilityRestricted,
            @Nullable String packageName,
            @Nullable String versionName,
            long longVersionCode,
            boolean isSystemApp,
            boolean isUpdatedSystemApp,
            @Nullable String appLabel,
            int applicationFlags
    ) {
        this.isInstalled = isInstalled;
        this.visibilityRestricted = visibilityRestricted;
        this.packageName = packageName;
        this.versionName = versionName;
        this.longVersionCode = longVersionCode;
        this.isSystemApp = isSystemApp;
        this.isUpdatedSystemApp = isUpdatedSystemApp;
        this.appLabel = appLabel;
        this.applicationFlags = applicationFlags;
    }

    @NonNull
    public static InstalledAppInfo notInstalled(@Nullable String packageName) {
        return new InstalledAppInfo(false, false, packageName, null, -1L, false, false, null, 0);
    }

    @NonNull
    public static InstalledAppInfo restricted(@Nullable String packageName) {
        return new InstalledAppInfo(false, true, packageName, null, -1L, false, false, null, 0);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof InstalledAppInfo)) return false;
        InstalledAppInfo that = (InstalledAppInfo) o;
        return isInstalled == that.isInstalled
                && visibilityRestricted == that.visibilityRestricted
                && longVersionCode == that.longVersionCode
                && isSystemApp == that.isSystemApp
                && isUpdatedSystemApp == that.isUpdatedSystemApp
                && applicationFlags == that.applicationFlags
                && Objects.equals(packageName, that.packageName)
                && Objects.equals(versionName, that.versionName)
                && Objects.equals(appLabel, that.appLabel);
    }

    @Override
    public int hashCode() {
        return Objects.hash(isInstalled, visibilityRestricted, packageName, versionName,
                longVersionCode, isSystemApp, isUpdatedSystemApp, appLabel, applicationFlags);
    }
}
