package com.rsos.rsosupdater.worker;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.rsos.rsosupdater.RsosUpdaterApp;
import com.rsos.rsosupdater.data.AppPreferences;
import com.rsos.rsosupdater.data.DirectoryRepository;
import com.rsos.rsosupdater.notifications.NotificationHelper;

public class AutoUpdateCheckWorker extends Worker {

    public AutoUpdateCheckWorker(
            @NonNull Context context,
            @NonNull WorkerParameters workerParams
    ) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        RsosUpdaterApp app = RsosUpdaterApp.from(getApplicationContext());
        AppPreferences prefs = app.getPreferences();

        if (!prefs.isAutoCheckEnabled()) {
            return Result.success();
        }

        DirectoryRepository repository = app.getRepository();
        DirectoryRepository.FetchResult result = repository.fetchDirectorySync(false);
        if (!result.success) {
            return Result.retry();
        }

        NotificationHelper nh = app.getNotificationHelper();
        if (!result.availableUpdates.isEmpty()) {
            String signature = DirectoryRepository.computeUpdatesSignature(result.availableUpdates);
            String previousSig = prefs.getLastNotifiedUpdatesHash();
            if (!signature.equals(previousSig)) {
                nh.notifyUpdatesAvailable(result.availableUpdates, true);
                prefs.setLastNotifiedUpdatesHash(signature);
            }
        } else {
            String previousSig = prefs.getLastNotifiedUpdatesHash();
            if (previousSig != null && !previousSig.isEmpty()) {
                prefs.setLastNotifiedUpdatesHash(null);
                nh.notifyAutoCheckUpToDate();
            }
        }

        return Result.success();
    }
}
