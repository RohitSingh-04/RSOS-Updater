package com.rsos.rsosupdater.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

public class DirectoryApp {
    @NonNull
    public final String entryKey;
    @NonNull
    public final String appName;
    @Nullable
    public final String packageName;
    @NonNull
    public final String latestVersionName;
    public final long latestVersionCode;
    @NonNull
    public final String releaseDate;
    @NonNull
    public final String downloadUrl;
    @NonNull
    public final String description;
    @Nullable
    public final String iconUrl;
    @NonNull
    public final String category;
    @Nullable
    public final Boolean declaredSystemApp;
    public final long declaredSizeBytes;
    @Nullable
    public final String sha256;

    public DirectoryApp(
            @NonNull String entryKey,
            @NonNull String appName,
            @Nullable String packageName,
            @NonNull String latestVersionName,
            long latestVersionCode,
            @NonNull String releaseDate,
            @NonNull String downloadUrl,
            @NonNull String description,
            @Nullable String iconUrl,
            @NonNull String category,
            @Nullable Boolean declaredSystemApp,
            long declaredSizeBytes,
            @Nullable String sha256
    ) {
        this.entryKey = entryKey;
        this.appName = appName;
        this.packageName = packageName;
        this.latestVersionName = latestVersionName;
        this.latestVersionCode = latestVersionCode;
        this.releaseDate = releaseDate;
        this.downloadUrl = downloadUrl;
        this.description = description;
        this.iconUrl = iconUrl;
        this.category = category;
        this.declaredSystemApp = declaredSystemApp;
        this.declaredSizeBytes = declaredSizeBytes;
        this.sha256 = sha256;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DirectoryApp)) return false;
        DirectoryApp that = (DirectoryApp) o;
        return latestVersionCode == that.latestVersionCode
                && declaredSizeBytes == that.declaredSizeBytes
                && entryKey.equals(that.entryKey)
                && appName.equals(that.appName)
                && Objects.equals(packageName, that.packageName)
                && latestVersionName.equals(that.latestVersionName)
                && releaseDate.equals(that.releaseDate)
                && downloadUrl.equals(that.downloadUrl)
                && description.equals(that.description)
                && Objects.equals(iconUrl, that.iconUrl)
                && category.equals(that.category)
                && Objects.equals(declaredSystemApp, that.declaredSystemApp)
                && Objects.equals(sha256, that.sha256);
    }

    @Override
    public int hashCode() {
        return Objects.hash(entryKey, appName, packageName, latestVersionName, latestVersionCode,
                releaseDate, downloadUrl, description, iconUrl, category, declaredSystemApp,
                declaredSizeBytes, sha256);
    }
}
