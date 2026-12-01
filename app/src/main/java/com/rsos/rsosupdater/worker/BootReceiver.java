package com.rsos.rsosupdater.worker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.rsos.rsosupdater.RsosUpdaterApp;

import java.util.List;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            RsosUpdaterApp app = RsosUpdaterApp.from(context);
            UpdateScheduler.ensureScheduledIfEnabled(context, app.getPreferences());
            List<String> interrupted = app.getDownloadDatabase().reconcileOnStartup();
            for (String entryKey : interrupted) {
                UpdateScheduler.scheduleInterruptedDownloadResume(context, entryKey);
            }
            app.getRepository().refreshStates();
        }
    }
}
