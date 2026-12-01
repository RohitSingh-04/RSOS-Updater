package com.rsos.rsosupdater.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public class AppPreferences {
    public static final String DIRECTORY_URL =
            "https://raw.githubusercontent.com/RohitSingh-04/rsos-onclite-components/main/RSOS-System-App-Directory/app.json";
    public static final long AUTO_CHECK_INTERVAL_DAYS = 20L;

    private static final String PREFS_NAME = "rsos_updater_prefs";
    private static final String KEY_AUTO_CHECK_ENABLED = "auto_check_enabled";
    private static final String KEY_LAST_CHECK_TIMESTAMP = "last_check_timestamp";
    private static final String KEY_LAST_CHECK_ERROR = "last_check_error";
    private static final String KEY_DIRECTORY_FETCHED_AT = "directory_fetched_at";
    private static final String KEY_LAST_NOTIFIED_UPDATES_HASH = "last_notified_updates_hash";
    private static final String CACHE_FILE_NAME = "directory_cache.json";

    private final Context context;
    private final SharedPreferences prefs;

    public AppPreferences(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public boolean isAutoCheckEnabled() {
        return prefs.getBoolean(KEY_AUTO_CHECK_ENABLED, true);
    }

    public void setAutoCheckEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK_ENABLED, enabled).apply();
    }

    public long getLastCheckTimestamp() {
        return prefs.getLong(KEY_LAST_CHECK_TIMESTAMP, 0L);
    }

    public void setLastCheckTimestamp(long timestampMs) {
        prefs.edit().putLong(KEY_LAST_CHECK_TIMESTAMP, timestampMs).apply();
    }

    @Nullable
    public String getLastCheckError() {
        return prefs.getString(KEY_LAST_CHECK_ERROR, null);
    }

    public void setLastCheckError(@Nullable String error) {
        prefs.edit().putString(KEY_LAST_CHECK_ERROR, error).apply();
    }

    public long getDirectoryFetchedAt() {
        return prefs.getLong(KEY_DIRECTORY_FETCHED_AT, 0L);
    }

    @Nullable
    public String getLastNotifiedUpdatesHash() {
        return prefs.getString(KEY_LAST_NOTIFIED_UPDATES_HASH, null);
    }

    public void setLastNotifiedUpdatesHash(@Nullable String hash) {
        prefs.edit().putString(KEY_LAST_NOTIFIED_UPDATES_HASH, hash).apply();
    }

    public void saveCachedDirectoryJson(@NonNull String rawJson, long fetchedAtMs) {
        File cacheFile = new File(context.getFilesDir(), CACHE_FILE_NAME);
        File tempFile = new File(context.getFilesDir(), CACHE_FILE_NAME + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tempFile)) {
            fos.write(rawJson.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        } catch (IOException e) {
            return;
        }
        if (tempFile.renameTo(cacheFile)) {
            prefs.edit().putLong(KEY_DIRECTORY_FETCHED_AT, fetchedAtMs).apply();
        }
    }

    @Nullable
    public String getCachedDirectoryJson() {
        File cacheFile = new File(context.getFilesDir(), CACHE_FILE_NAME);
        if (!cacheFile.exists() || cacheFile.length() == 0L) {
            return null;
        }
        try (FileInputStream fis = new FileInputStream(cacheFile);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int read;
            while ((read = fis.read(buf)) != -1) {
                baos.write(buf, 0, read);
            }
            return baos.toString(StandardCharsets.UTF_8.name());
        } catch (IOException e) {
            return null;
        }
    }
}
