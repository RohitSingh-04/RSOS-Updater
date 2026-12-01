package com.rsos.rsosupdater.pm;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import com.rsos.rsosupdater.RsosUpdaterApp;

public class InstallResultReceiver extends BroadcastReceiver {

    public static final String EXTRA_ENTRY_KEY = "extra_entry_key";
    public static final String EXTRA_APP_NAME = "extra_app_name";
    public static final String EXTRA_PACKAGE_NAME = "extra_package_name";
    public static final String EXTRA_IS_UPDATE = "extra_is_update";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;

        String entryKey = intent.getStringExtra(EXTRA_ENTRY_KEY);
        String appName = intent.getStringExtra(EXTRA_APP_NAME);
        String packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME);
        boolean isUpdate = intent.getBooleanExtra(EXTRA_IS_UPDATE, false);
        if (entryKey == null) return;
        if (appName == null) appName = entryKey;

        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        AppInstaller installer = RsosUpdaterApp.from(context).getAppInstaller();

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmIntent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    ? intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
                    : intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmIntent != null) {
                installer.onPendingUserAction(entryKey, appName, confirmIntent);
            } else {
                installer.onInstallResult(entryKey, appName, isUpdate,
                        PackageInstaller.STATUS_FAILURE, "Missing confirmation intent.", packageName);
            }
            return;
        }

        String rawMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        String friendlyMessage = mapStatusMessage(status, rawMessage);
        installer.onInstallResult(entryKey, appName, isUpdate, status, friendlyMessage, packageName);
    }

    private static String mapStatusMessage(int status, String rawMessage) {
        switch (status) {
            case PackageInstaller.STATUS_SUCCESS:
                return "Installation succeeded";
            case PackageInstaller.STATUS_FAILURE_ABORTED:
                return "Installation cancelled by user";
            case PackageInstaller.STATUS_FAILURE_BLOCKED:
                return "Installation blocked by device policy or permissions"
                        + (rawMessage != null ? " (" + rawMessage + ")" : "");
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                return "Package conflicts with an existing app or signature"
                        + (rawMessage != null ? " (" + rawMessage + ")" : "");
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                return "APK is incompatible with this device"
                        + (rawMessage != null ? " (" + rawMessage + ")" : "");
            case PackageInstaller.STATUS_FAILURE_INVALID:
                return "Invalid APK package"
                        + (rawMessage != null ? " (" + rawMessage + ")" : "");
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                return "Insufficient storage space to install application";
            default:
                return rawMessage != null && !rawMessage.isEmpty()
                        ? rawMessage
                        : "Installation failed (code " + status + ")";
        }
    }
}
