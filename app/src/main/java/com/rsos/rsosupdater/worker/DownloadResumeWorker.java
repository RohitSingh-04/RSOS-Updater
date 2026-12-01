package com.rsos.rsosupdater.worker;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.rsos.rsosupdater.RsosUpdaterApp;
import com.rsos.rsosupdater.data.DownloadDatabase;
import com.rsos.rsosupdater.download.ApkDownloader;
import com.rsos.rsosupdater.download.DownloadManager;
import com.rsos.rsosupdater.model.DownloadRecord;

public class DownloadResumeWorker extends Worker {

    public static final String KEY_ENTRY_KEY = "entry_key";

    public DownloadResumeWorker(
            @NonNull Context context,
            @NonNull WorkerParameters workerParams
    ) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        String entryKey = getInputData().getString(KEY_ENTRY_KEY);
        if (entryKey == null || entryKey.isEmpty()) {
            return Result.failure();
        }

        RsosUpdaterApp app = RsosUpdaterApp.from(getApplicationContext());
        DownloadDatabase db = app.getDownloadDatabase();
        DownloadRecord record = db.getDownload(entryKey);
        if (record == null || record.userPaused) {
            return Result.success();
        }

        DownloadManager dm = app.getDownloadManager();
        ApkDownloader.ControlToken token = dm.registerToken(entryKey);
        try {
            ApkDownloader downloader = new ApkDownloader(
                    getApplicationContext(),
                    db,
                    app.getRepository(),
                    app.getNotificationHelper()
            );
            ApkDownloader.Outcome outcome = downloader.download(record, token);
            if (outcome == ApkDownloader.Outcome.COMPLETED) {
                app.getAppInstaller().verifyAndInstallAsync(entryKey);
                return Result.success();
            } else if (outcome == ApkDownloader.Outcome.FAILED) {
                return Result.retry();
            }
            return Result.success();
        } finally {
            dm.unregisterToken(entryKey);
        }
    }
}
