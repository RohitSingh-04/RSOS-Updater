package com.rsos.rsosupdater.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

public class DownloadRecord {
    @NonNull
    public final String entryKey;
    @Nullable
    public String packageName;
    @NonNull
    public String appName;
    @NonNull
    public String url;
    @NonNull
    public String filePath;
    public long totalBytes;
    public long downloadedBytes;
    @Nullable
    public String etag;
    @Nullable
    public String lastModified;
    public boolean acceptRanges;
    @NonNull
    public DownloadState state;
    public boolean userPaused;
    @Nullable
    public String errorMessage;
    @NonNull
    public String targetVersionName;
    public long targetVersionCode;
    @Nullable
    public String expectedSha256;
    public boolean isBulkUpdate;
    public int installProgress;
    public long updatedAt;

    public DownloadRecord(
            @NonNull String entryKey,
            @Nullable String packageName,
            @NonNull String appName,
            @NonNull String url,
            @NonNull String filePath,
            long totalBytes,
            long downloadedBytes,
            @Nullable String etag,
            @Nullable String lastModified,
            boolean acceptRanges,
            @NonNull DownloadState state,
            boolean userPaused,
            @Nullable String errorMessage,
            @NonNull String targetVersionName,
            long targetVersionCode,
            @Nullable String expectedSha256,
            boolean isBulkUpdate,
            int installProgress,
            long updatedAt
    ) {
        this.entryKey = entryKey;
        this.packageName = packageName;
        this.appName = appName;
        this.url = url;
        this.filePath = filePath;
        this.totalBytes = totalBytes;
        this.downloadedBytes = downloadedBytes;
        this.etag = etag;
        this.lastModified = lastModified;
        this.acceptRanges = acceptRanges;
        this.state = state;
        this.userPaused = userPaused;
        this.errorMessage = errorMessage;
        this.targetVersionName = targetVersionName;
        this.targetVersionCode = targetVersionCode;
        this.expectedSha256 = expectedSha256;
        this.isBulkUpdate = isBulkUpdate;
        this.installProgress = installProgress;
        this.updatedAt = updatedAt;
    }

    @NonNull
    public DownloadRecord copy() {
        return new DownloadRecord(
                entryKey, packageName, appName, url, filePath,
                totalBytes, downloadedBytes, etag, lastModified, acceptRanges,
                state, userPaused, errorMessage, targetVersionName, targetVersionCode,
                expectedSha256, isBulkUpdate, installProgress, updatedAt
        );
    }

    public int getProgressPercent() {
        if (state == DownloadState.INSTALLING) {
            return Math.max(0, Math.min(100, installProgress));
        }
        if (totalBytes <= 0L) {
            return -1;
        }
        return (int) Math.max(0L, Math.min(100L, (downloadedBytes * 100L) / totalBytes));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DownloadRecord)) return false;
        DownloadRecord that = (DownloadRecord) o;
        return totalBytes == that.totalBytes
                && downloadedBytes == that.downloadedBytes
                && acceptRanges == that.acceptRanges
                && userPaused == that.userPaused
                && targetVersionCode == that.targetVersionCode
                && isBulkUpdate == that.isBulkUpdate
                && installProgress == that.installProgress
                && updatedAt == that.updatedAt
                && entryKey.equals(that.entryKey)
                && Objects.equals(packageName, that.packageName)
                && appName.equals(that.appName)
                && url.equals(that.url)
                && filePath.equals(that.filePath)
                && Objects.equals(etag, that.etag)
                && Objects.equals(lastModified, that.lastModified)
                && state == that.state
                && Objects.equals(errorMessage, that.errorMessage)
                && targetVersionName.equals(that.targetVersionName)
                && Objects.equals(expectedSha256, that.expectedSha256);
    }

    @Override
    public int hashCode() {
        return Objects.hash(entryKey, packageName, appName, url, filePath, totalBytes,
                downloadedBytes, etag, lastModified, acceptRanges, state, userPaused, errorMessage,
                targetVersionName, targetVersionCode, expectedSha256, isBulkUpdate,
                installProgress, updatedAt);
    }
}
