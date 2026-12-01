package com.rsos.rsosupdater.pm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.rsos.rsosupdater.RsosUpdaterApp;

public class PackageChangeReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_PACKAGE_ADDED.equals(action)
                || Intent.ACTION_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_PACKAGE_REMOVED.equals(action)) {
            RsosUpdaterApp.from(context).getRepository().refreshStates();
        }
    }
}
