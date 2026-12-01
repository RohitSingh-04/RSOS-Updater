package com.rsos.rsosupdater.download;

import android.content.Context;
import android.os.StatFs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.rsos.rsosupdater.data.DirectoryRepository;
import com.rsos.rsosupdater.data.DownloadDatabase;
import com.rsos.rsosupdater.model.DownloadRecord;
import com.rsos.rsosupdater.model.DownloadState;
import com.rsos.rsosupdater.notifications.NotificationHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

public class ApkDownloader {

    public static class ControlToken {
        public volatile boolean paused = false;
        public volatile boolean cancelled = false;
    }

    public enum Outcome {
        COMPLETED,
        PAUSED,
        CANCELLED,
        FAILED
    }

    private static final long STORAGE_SAFETY_MARGIN_BYTES = 4L * 1024L * 1024L;

    private final Context context;
    private final DownloadDatabase downloadDb;
    private final DirectoryRepository repository;
    private final NotificationHelper notificationHelper;

    public ApkDownloader(
            @NonNull Context context,
            @NonNull DownloadDatabase downloadDb,
            @NonNull DirectoryRepository repository,
            @NonNull NotificationHelper notificationHelper
    ) {
        this.context = context.getApplicationContext();
        this.downloadDb = downloadDb;
        this.repository = repository;
        this.notificationHelper = notificationHelper;
    }

    @NonNull
    public Outcome download(@NonNull DownloadRecord record, @NonNull ControlToken token) {
        File apkFile = new File(record.filePath);
        File partFile = DownloadDatabase.getPartFile(apkFile);

        // If already completely downloaded, short-circuit cleanly
        if (apkFile.exists() && apkFile.length() > 0L
                && (record.totalBytes <= 0L || apkFile.length() == record.totalBytes)) {
            record.state = DownloadState.COMPLETED;
            record.downloadedBytes = apkFile.length();
            record.totalBytes = apkFile.length();
            record.errorMessage = null;
            record.updatedAt = System.currentTimeMillis();
            downloadDb.upsertDownload(record);
            repository.refreshStates();
            return Outcome.COMPLETED;
        }

        if (token.cancelled) {
            cleanupCancelled(record, apkFile, partFile);
            return Outcome.CANCELLED;
        }
        if (token.paused) {
            markPaused(record, partFile);
            return Outcome.PAUSED;
        }

        long existingBytes = partFile.exists() ? partFile.length() : 0L;
        record.state = DownloadState.DOWNLOADING;
        record.userPaused = false;
        record.errorMessage = null;
        record.downloadedBytes = existingBytes;
        record.updatedAt = System.currentTimeMillis();
        downloadDb.upsertDownload(record);
        repository.refreshStates();
        notificationHelper.notifyDownloadProgress(record);

        HttpURLConnection conn = null;
        try {
            conn = openConnectionWithRedirects(record, existingBytes);
            int status = conn.getResponseCode();

            if (status == 416) {
                // Range Not Satisfiable: either complete or stale partial file
                long contentRangeTotal = parseTotalFromContentRange(conn.getHeaderField("Content-Range"));
                conn.disconnect();
                conn = null;
                if (contentRangeTotal > 0 && existingBytes == contentRangeTotal) {
                    if (finalizeApkFile(partFile, apkFile)) {
                        markCompleted(record, apkFile.length());
                        return Outcome.COMPLETED;
                    }
                }
                if (partFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    partFile.delete();
                }
                existingBytes = 0L;
                conn = openConnectionWithRedirects(record, 0L);
                status = conn.getResponseCode();
            }

            boolean append;
            long totalBytes;
            if (status == HttpURLConnection.HTTP_PARTIAL) {
                append = true;
                String contentRange = conn.getHeaderField("Content-Range");
                long parsedTotal = parseTotalFromContentRange(contentRange);
                long contentLen = conn.getContentLengthLong();
                if (parsedTotal > 0) {
                    totalBytes = parsedTotal;
                } else if (contentLen > 0) {
                    totalBytes = existingBytes + contentLen;
                } else {
                    totalBytes = record.totalBytes;
                }
            } else if (status == HttpURLConnection.HTTP_OK) {
                append = false;
                existingBytes = 0L;
                totalBytes = conn.getContentLengthLong();
            } else {
                throw new IOException("Server returned HTTP " + status + " " + conn.getResponseMessage());
            }

            String acceptRanges = conn.getHeaderField("Accept-Ranges");
            if (acceptRanges != null) {
                record.acceptRanges = "bytes".equalsIgnoreCase(acceptRanges.trim());
            } else if (status == HttpURLConnection.HTTP_PARTIAL) {
                record.acceptRanges = true;
            }
            String etag = conn.getHeaderField("ETag");
            if (etag != null && !etag.isEmpty()) {
                record.etag = etag;
            }
            String lastMod = conn.getHeaderField("Last-Modified");
            if (lastMod != null && !lastMod.isEmpty()) {
                record.lastModified = lastMod;
            }

            record.totalBytes = totalBytes;
            record.downloadedBytes = existingBytes;

            // Storage space check before writing
            long bytesRemaining = totalBytes > existingBytes ? (totalBytes - existingBytes) : 0L;
            if (!hasEnoughStorage(bytesRemaining)) {
                throw new IOException("Insufficient storage space on device");
            }

            downloadDb.upsertDownload(record);
            repository.refreshStates();

            byte[] buffer = new byte[32768];
            long lastNotifyMs = 0L;
            int lastPercent = -2;

            try (InputStream is = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(partFile, append)) {
                int read;
                while ((read = is.read(buffer)) != -1) {
                    if (token.cancelled) {
                        fos.flush();
                        cleanupCancelled(record, apkFile, partFile);
                        return Outcome.CANCELLED;
                    }
                    if (token.paused) {
                        fos.flush();
                        markPaused(record, partFile);
                        return Outcome.PAUSED;
                    }

                    fos.write(buffer, 0, read);
                    existingBytes += read;
                    record.downloadedBytes = existingBytes;

                    long now = System.currentTimeMillis();
                    int pct = record.getProgressPercent();
                    if (now - lastNotifyMs >= 250L || pct != lastPercent) {
                        lastNotifyMs = now;
                        lastPercent = pct;
                        record.updatedAt = now;
                        downloadDb.upsertDownload(record);
                        repository.refreshStates();
                        notificationHelper.notifyDownloadProgress(record);
                    }
                }
                fos.flush();
            }

            if (token.cancelled) {
                cleanupCancelled(record, apkFile, partFile);
                return Outcome.CANCELLED;
            }
            if (token.paused) {
                markPaused(record, partFile);
                return Outcome.PAUSED;
            }

            if (totalBytes > 0L && existingBytes < totalBytes) {
                throw new IOException("Download interrupted before completion ("
                        + existingBytes + "/" + totalBytes + " bytes)");
            }

            if (!finalizeApkFile(partFile, apkFile)) {
                throw new IOException("Failed to finalize downloaded APK file");
            }

            markCompleted(record, apkFile.length());
            return Outcome.COMPLETED;
        } catch (IOException e) {
            if (token.cancelled) {
                cleanupCancelled(record, apkFile, partFile);
                return Outcome.CANCELLED;
            }
            if (token.paused) {
                markPaused(record, partFile);
                return Outcome.PAUSED;
            }
            long actualPartBytes = partFile.exists() ? partFile.length() : 0L;
            record.downloadedBytes = actualPartBytes;
            record.state = DownloadState.FAILED;
            record.errorMessage = e.getMessage() != null ? e.getMessage() : "Download failed";
            record.updatedAt = System.currentTimeMillis();
            downloadDb.upsertDownload(record);
            repository.refreshStates();
            notificationHelper.notifyDownloadFailed(record);
            return Outcome.FAILED;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    @NonNull
    private HttpURLConnection openConnectionWithRedirects(
            @NonNull DownloadRecord record,
            long existingBytes
    ) throws IOException {
        String currentUrl = record.url;
        for (int hop = 0; hop < 10; hop++) {
            URL url = new URL(currentUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent", "RSOSUpdater/1.0");
            if (existingBytes > 0L) {
                conn.setRequestProperty("Range", "bytes=" + existingBytes + "-");
                if (record.etag != null && !record.etag.isEmpty()) {
                    conn.setRequestProperty("If-Range", record.etag);
                } else if (record.lastModified != null && !record.lastModified.isEmpty()) {
                    conn.setRequestProperty("If-Range", record.lastModified);
                }
            }

            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307
                    || code == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isEmpty()) {
                    throw new IOException("Redirect without Location header");
                }
                currentUrl = new URL(url, location).toExternalForm();
                continue;
            }
            return conn;
        }
        throw new IOException("Too many HTTP redirects");
    }

    private static long parseTotalFromContentRange(@Nullable String contentRange) {
        if (contentRange == null) return -1L;
        int slash = contentRange.lastIndexOf('/');
        if (slash < 0 || slash + 1 >= contentRange.length()) return -1L;
        String totalPart = contentRange.substring(slash + 1).trim();
        if ("*".equals(totalPart)) return -1L;
        try {
            return Long.parseLong(totalPart);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private boolean hasEnoughStorage(long bytesNeeded) {
        try {
            File dir = DownloadDatabase.getApkStorageDir(context);
            StatFs statFs = new StatFs(dir.getAbsolutePath());
            long available = statFs.getAvailableBytes();
            return available >= (bytesNeeded + STORAGE_SAFETY_MARGIN_BYTES);
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static boolean finalizeApkFile(@NonNull File partFile, @NonNull File apkFile) {
        if (apkFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            apkFile.delete();
        }
        return partFile.renameTo(apkFile);
    }

    private void markCompleted(@NonNull DownloadRecord record, long finalSize) {
        record.state = DownloadState.COMPLETED;
        record.downloadedBytes = finalSize;
        record.totalBytes = finalSize;
        record.userPaused = false;
        record.errorMessage = null;
        record.updatedAt = System.currentTimeMillis();
        downloadDb.upsertDownload(record);
        repository.refreshStates();
        notificationHelper.notifyDownloadCompleted(record);
    }

    private void markPaused(@NonNull DownloadRecord record, @NonNull File partFile) {
        record.downloadedBytes = partFile.exists() ? partFile.length() : 0L;
        record.state = DownloadState.PAUSED;
        record.userPaused = true;
        record.errorMessage = null;
        record.updatedAt = System.currentTimeMillis();
        downloadDb.upsertDownload(record);
        repository.refreshStates();
        notificationHelper.notifyDownloadPaused(record);
    }

    private void cleanupCancelled(
            @NonNull DownloadRecord record,
            @NonNull File apkFile,
            @NonNull File partFile
    ) {
        if (partFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            partFile.delete();
        }
        if (apkFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            apkFile.delete();
        }
        downloadDb.deleteDownload(record.entryKey);
        repository.refreshStates();
        notificationHelper.cancelDownloadNotification(record.entryKey);
    }
}
