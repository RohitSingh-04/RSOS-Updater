package com.rsos.rsosupdater.notifications;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.rsos.rsosupdater.RsosUpdaterApp;
import com.rsos.rsosupdater.download.DownloadManager;

public class NotificationActionReceiver extends BroadcastReceiver {

    public static final String ACTION_PAUSE = "com.rsos.rsosupdater.notif.ACTION_PAUSE";
    public static final String ACTION_RESUME = "com.rsos.rsosupdater.notif.ACTION_RESUME";
    public static final String ACTION_CANCEL = "com.rsos.rsosupdater.notif.ACTION_CANCEL";
    public static final String ACTION_RETRY = "com.rsos.rsosupdater.notif.ACTION_RETRY";
    public static final String ACTION_INSTALL = "com.rsos.rsosupdater.notif.ACTION_INSTALL";
    public static final String EXTRA_ENTRY_KEY = "extra_entry_key";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String entryKey = intent.getStringExtra(EXTRA_ENTRY_KEY);
        if (entryKey == null || entryKey.isEmpty()) return;

        RsosUpdaterApp app = RsosUpdaterApp.from(context);
        DownloadManager dm = app.getDownloadManager();
        String action = intent.getAction();

        switch (action) {
            case ACTION_PAUSE:
                dm.pauseDownload(entryKey);
                break;
            case ACTION_RESUME:
                dm.resumeDownload(entryKey, true);
                break;
            case ACTION_CANCEL:
                dm.cancelDownload(entryKey);
                break;
            case ACTION_RETRY:
                dm.retryDownload(entryKey, true);
                break;
            case ACTION_INSTALL:
                dm.installDownloadedApk(entryKey);
                break;
        }
    }
}
