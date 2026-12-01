package com.rsos.rsosupdater.worker;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.rsos.rsosupdater.data.AppPreferences;

import java.util.concurrent.TimeUnit;

public final class UpdateScheduler {

    public static final String UNIQUE_AUTO_CHECK_WORK = "rsos_auto_update_check_20d";

    private UpdateScheduler() {
    }

    public static void ensureScheduledIfEnabled(@NonNull Context context, @NonNull AppPreferences prefs) {
        if (prefs.isAutoCheckEnabled()) {
            scheduleAutoCheck(context, ExistingPeriodicWorkPolicy.KEEP);
        } else {
            cancelAutoCheck(context);
        }
    }

    public static void scheduleAutoCheck(
            @NonNull Context context,
            @NonNull ExistingPeriodicWorkPolicy policy
    ) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                AutoUpdateCheckWorker.class,
                AppPreferences.AUTO_CHECK_INTERVAL_DAYS,
                TimeUnit.DAYS
        )
                .setConstraints(constraints)
                .build();

        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniquePeriodicWork(UNIQUE_AUTO_CHECK_WORK, policy, request);
    }

    public static void cancelAutoCheck(@NonNull Context context) {
        WorkManager.getInstance(context.getApplicationContext())
                .cancelUniqueWork(UNIQUE_AUTO_CHECK_WORK);
    }

    public static void scheduleInterruptedDownloadResume(@NonNull Context context, @NonNull String entryKey) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        Data input = new Data.Builder()
                .putString(DownloadResumeWorker.KEY_ENTRY_KEY, entryKey)
                .build();

        OneTimeWorkRequest req = new OneTimeWorkRequest.Builder(DownloadResumeWorker.class)
                .setConstraints(constraints)
                .setInputData(input)
                .build();

        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork("resume_" + entryKey, ExistingWorkPolicy.KEEP, req);
    }
}
