package com.rsos.rsosupdater.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.rsos.rsosupdater.model.DownloadRecord;
import com.rsos.rsosupdater.model.DownloadState;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DownloadDatabase extends SQLiteOpenHelper {

    private static final String DB_NAME = "rsos_updater.db";
    private static final int DB_VERSION = 1;

    private static final String TABLE_DOWNLOADS = "downloads";
    private static final String TABLE_DISCOVERED = "discovered_packages";

    private static final String COL_ENTRY_KEY = "entry_key";
    private static final String COL_PACKAGE_NAME = "package_name";
    private static final String COL_APP_NAME = "app_name";
    private static final String COL_URL = "url";
    private static final String COL_FILE_PATH = "file_path";
    private static final String COL_TOTAL_BYTES = "total_bytes";
    private static final String COL_DOWNLOADED_BYTES = "downloaded_bytes";
    private static final String COL_ETAG = "etag";
    private static final String COL_LAST_MODIFIED = "last_modified";
    private static final String COL_ACCEPT_RANGES = "accept_ranges";
    private static final String COL_STATE = "state";
    private static final String COL_USER_PAUSED = "user_paused";
    private static final String COL_ERROR_MESSAGE = "error_message";
    private static final String COL_TARGET_VERSION_NAME = "target_version_name";
    private static final String COL_TARGET_VERSION_CODE = "target_version_code";
    private static final String COL_EXPECTED_SHA256 = "expected_sha256";
    private static final String COL_IS_BULK_UPDATE = "is_bulk_update";
    private static final String COL_INSTALL_PROGRESS = "install_progress";
    private static final String COL_UPDATED_AT = "updated_at";

    private final Context appContext;

    public DownloadDatabase(@NonNull Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
        this.appContext = context.getApplicationContext();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_DOWNLOADS + " ("
                + COL_ENTRY_KEY + " TEXT PRIMARY KEY,"
                + COL_PACKAGE_NAME + " TEXT,"
                + COL_APP_NAME + " TEXT NOT NULL,"
                + COL_URL + " TEXT NOT NULL,"
                + COL_FILE_PATH + " TEXT NOT NULL,"
                + COL_TOTAL_BYTES + " INTEGER NOT NULL DEFAULT -1,"
                + COL_DOWNLOADED_BYTES + " INTEGER NOT NULL DEFAULT 0,"
                + COL_ETAG + " TEXT,"
                + COL_LAST_MODIFIED + " TEXT,"
                + COL_ACCEPT_RANGES + " INTEGER NOT NULL DEFAULT 0,"
                + COL_STATE + " TEXT NOT NULL,"
                + COL_USER_PAUSED + " INTEGER NOT NULL DEFAULT 0,"
                + COL_ERROR_MESSAGE + " TEXT,"
                + COL_TARGET_VERSION_NAME + " TEXT NOT NULL DEFAULT '',"
                + COL_TARGET_VERSION_CODE + " INTEGER NOT NULL DEFAULT -1,"
                + COL_EXPECTED_SHA256 + " TEXT,"
                + COL_IS_BULK_UPDATE + " INTEGER NOT NULL DEFAULT 0,"
                + COL_INSTALL_PROGRESS + " INTEGER NOT NULL DEFAULT 0,"
                + COL_UPDATED_AT + " INTEGER NOT NULL DEFAULT 0"
                + ")");

        db.execSQL("CREATE TABLE " + TABLE_DISCOVERED + " ("
                + COL_ENTRY_KEY + " TEXT PRIMARY KEY,"
                + COL_PACKAGE_NAME + " TEXT NOT NULL"
                + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_DOWNLOADS);
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_DISCOVERED);
        onCreate(db);
    }

    @NonNull
    public static File getApkStorageDir(@NonNull Context context) {
        File dir = new File(context.getApplicationContext().getFilesDir(), "apks");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    @NonNull
    public static File getApkFile(@NonNull Context context, @NonNull String entryKey) {
        String safeName = entryKey.replaceAll("[^a-zA-Z0-9._-]", "_");
        return new File(getApkStorageDir(context), safeName + ".apk");
    }

    @NonNull
    public static File getPartFile(@NonNull File apkFile) {
        return new File(apkFile.getAbsolutePath() + ".part");
    }

    public synchronized void upsertDownload(@NonNull DownloadRecord record) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put(COL_ENTRY_KEY, record.entryKey);
        cv.put(COL_PACKAGE_NAME, record.packageName);
        cv.put(COL_APP_NAME, record.appName);
        cv.put(COL_URL, record.url);
        cv.put(COL_FILE_PATH, record.filePath);
        cv.put(COL_TOTAL_BYTES, record.totalBytes);
        cv.put(COL_DOWNLOADED_BYTES, record.downloadedBytes);
        cv.put(COL_ETAG, record.etag);
        cv.put(COL_LAST_MODIFIED, record.lastModified);
        cv.put(COL_ACCEPT_RANGES, record.acceptRanges ? 1 : 0);
        cv.put(COL_STATE, record.state.name());
        cv.put(COL_USER_PAUSED, record.userPaused ? 1 : 0);
        cv.put(COL_ERROR_MESSAGE, record.errorMessage);
        cv.put(COL_TARGET_VERSION_NAME, record.targetVersionName);
        cv.put(COL_TARGET_VERSION_CODE, record.targetVersionCode);
        cv.put(COL_EXPECTED_SHA256, record.expectedSha256);
        cv.put(COL_IS_BULK_UPDATE, record.isBulkUpdate ? 1 : 0);
        cv.put(COL_INSTALL_PROGRESS, record.installProgress);
        cv.put(COL_UPDATED_AT, record.updatedAt);
        db.insertWithOnConflict(TABLE_DOWNLOADS, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    @Nullable
    public synchronized DownloadRecord getDownload(@NonNull String entryKey) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(
                TABLE_DOWNLOADS, null,
                COL_ENTRY_KEY + " = ?", new String[]{entryKey},
                null, null, null
        )) {
            if (c.moveToFirst()) {
                return readRecord(c);
            }
        }
        return null;
    }

    @NonNull
    public synchronized Map<String, DownloadRecord> getAllDownloadsMap() {
        Map<String, DownloadRecord> map = new HashMap<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(TABLE_DOWNLOADS, null, null, null, null, null, null)) {
            while (c.moveToNext()) {
                DownloadRecord r = readRecord(c);
                map.put(r.entryKey, r);
            }
        }
        return map;
    }

    @NonNull
    public synchronized List<DownloadRecord> getAllDownloads() {
        return new ArrayList<>(getAllDownloadsMap().values());
    }

    public synchronized void deleteDownload(@NonNull String entryKey) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete(TABLE_DOWNLOADS, COL_ENTRY_KEY + " = ?", new String[]{entryKey});
    }

    public synchronized void saveDiscoveredPackage(@NonNull String entryKey, @NonNull String packageName) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put(COL_ENTRY_KEY, entryKey);
        cv.put(COL_PACKAGE_NAME, packageName);
        db.insertWithOnConflict(TABLE_DISCOVERED, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    @Nullable
    public synchronized String getDiscoveredPackage(@NonNull String entryKey) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(
                TABLE_DISCOVERED, new String[]{COL_PACKAGE_NAME},
                COL_ENTRY_KEY + " = ?", new String[]{entryKey},
                null, null, null
        )) {
            if (c.moveToFirst()) {
                return c.getString(0);
            }
        }
        return null;
    }

    /**
     * Reconciles persisted download states with actual files on disk after app restart or reboot.
     * Returns a list of entryKeys that were actively downloading/queued when interrupted (not user-paused).
     */
    @NonNull
    public synchronized List<String> reconcileOnStartup() {
        List<String> interruptedKeys = new ArrayList<>();
        List<DownloadRecord> all = getAllDownloads();
        long now = System.currentTimeMillis();

        for (DownloadRecord record : all) {
            File apkFile = new File(record.filePath);
            File partFile = getPartFile(apkFile);

            if (record.state == DownloadState.DOWNLOADING || record.state == DownloadState.QUEUED) {
                long partLen = partFile.exists() ? partFile.length() : 0L;
                record.downloadedBytes = partLen;
                if (record.userPaused) {
                    record.state = DownloadState.PAUSED;
                    record.updatedAt = now;
                    upsertDownload(record);
                } else if (apkFile.exists() && apkFile.length() > 0L) {
                    record.state = DownloadState.COMPLETED;
                    record.downloadedBytes = apkFile.length();
                    record.totalBytes = apkFile.length();
                    record.updatedAt = now;
                    upsertDownload(record);
                } else {
                    record.state = DownloadState.PAUSED;
                    record.errorMessage = "Download interrupted; ready to resume";
                    record.updatedAt = now;
                    upsertDownload(record);
                    interruptedKeys.add(record.entryKey);
                }
            } else if (record.state == DownloadState.PAUSED) {
                long partLen = partFile.exists() ? partFile.length() : 0L;
                if (partLen == 0L && (!apkFile.exists() || apkFile.length() == 0L)) {
                    deleteDownload(record.entryKey);
                } else if (partLen != record.downloadedBytes) {
                    record.downloadedBytes = partLen;
                    record.updatedAt = now;
                    upsertDownload(record);
                }
            } else if (record.state == DownloadState.VERIFYING || record.state == DownloadState.INSTALLING) {
                if (apkFile.exists() && apkFile.length() > 0L) {
                    record.state = DownloadState.COMPLETED;
                    record.installProgress = 0;
                    record.errorMessage = null;
                    record.updatedAt = now;
                    upsertDownload(record);
                } else {
                    deleteDownload(record.entryKey);
                }
            } else if (record.state == DownloadState.COMPLETED) {
                if (!apkFile.exists() || apkFile.length() == 0L) {
                    deleteDownload(record.entryKey);
                }
            }
        }
        return interruptedKeys;
    }

    public synchronized int clearCompletedAndStaleApks() {
        int removed = 0;
        List<DownloadRecord> all = getAllDownloads();
        for (DownloadRecord r : all) {
            if (!r.state.isBusy() && r.state != DownloadState.PAUSED) {
                File apk = new File(r.filePath);
                File part = getPartFile(apk);
                if (apk.exists() && apk.delete()) removed++;
                if (part.exists() && part.delete()) removed++;
                deleteDownload(r.entryKey);
            }
        }
        File dir = getApkStorageDir(appContext);
        File[] files = dir.listFiles();
        if (files != null) {
            Map<String, DownloadRecord> active = getAllDownloadsMap();
            for (File f : files) {
                boolean referenced = false;
                for (DownloadRecord r : active.values()) {
                    if (f.getAbsolutePath().equals(r.filePath)
                            || f.getAbsolutePath().equals(r.filePath + ".part")) {
                        referenced = true;
                        break;
                    }
                }
                if (!referenced && f.delete()) {
                    removed++;
                }
            }
        }
        return removed;
    }

    @NonNull
    private DownloadRecord readRecord(@NonNull Cursor c) {
        String stateStr = c.getString(c.getColumnIndexOrThrow(COL_STATE));
        DownloadState state;
        try {
            state = DownloadState.valueOf(stateStr);
        } catch (IllegalArgumentException e) {
            state = DownloadState.IDLE;
        }
        return new DownloadRecord(
                c.getString(c.getColumnIndexOrThrow(COL_ENTRY_KEY)),
                c.getString(c.getColumnIndexOrThrow(COL_PACKAGE_NAME)),
                c.getString(c.getColumnIndexOrThrow(COL_APP_NAME)),
                c.getString(c.getColumnIndexOrThrow(COL_URL)),
                c.getString(c.getColumnIndexOrThrow(COL_FILE_PATH)),
                c.getLong(c.getColumnIndexOrThrow(COL_TOTAL_BYTES)),
                c.getLong(c.getColumnIndexOrThrow(COL_DOWNLOADED_BYTES)),
                c.getString(c.getColumnIndexOrThrow(COL_ETAG)),
                c.getString(c.getColumnIndexOrThrow(COL_LAST_MODIFIED)),
                c.getInt(c.getColumnIndexOrThrow(COL_ACCEPT_RANGES)) == 1,
                state,
                c.getInt(c.getColumnIndexOrThrow(COL_USER_PAUSED)) == 1,
                c.getString(c.getColumnIndexOrThrow(COL_ERROR_MESSAGE)),
                c.getString(c.getColumnIndexOrThrow(COL_TARGET_VERSION_NAME)),
                c.getLong(c.getColumnIndexOrThrow(COL_TARGET_VERSION_CODE)),
                c.getString(c.getColumnIndexOrThrow(COL_EXPECTED_SHA256)),
                c.getInt(c.getColumnIndexOrThrow(COL_IS_BULK_UPDATE)) == 1,
                c.getInt(c.getColumnIndexOrThrow(COL_INSTALL_PROGRESS)),
                c.getLong(c.getColumnIndexOrThrow(COL_UPDATED_AT))
        );
    }
}
