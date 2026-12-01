package com.rsos.rsosupdater.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.work.ExistingPeriodicWorkPolicy;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.rsos.rsosupdater.R;
import com.rsos.rsosupdater.RsosUpdaterApp;
import com.rsos.rsosupdater.data.AppPreferences;
import com.rsos.rsosupdater.notifications.NotificationHelper;
import com.rsos.rsosupdater.pm.PackageStateHelper;
import com.rsos.rsosupdater.worker.UpdateScheduler;

import java.text.DateFormat;
import java.util.Date;

public class SettingsFragment extends Fragment {

    private AppPreferences preferences;
    private PackageStateHelper packageHelper;
    private NotificationHelper notificationHelper;

    private MaterialSwitch switchAutoCheck;
    private TextView tvLastCheckInfo;
    private TextView tvScheduleStatus;
    private TextView tvInstallPrivilegeStatus;
    private TextView tvUnknownAppsStatus;
    private MaterialButton btnGrantUnknownApps;
    private TextView tvNotificationsStatus;
    private MaterialButton btnGrantNotifications;
    private TextView tvVisibilityStatus;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        RsosUpdaterApp app = RsosUpdaterApp.from(requireContext());
        preferences = app.getPreferences();
        packageHelper = app.getPackageStateHelper();
        notificationHelper = app.getNotificationHelper();

        switchAutoCheck = view.findViewById(R.id.switchAutoCheck);
        tvLastCheckInfo = view.findViewById(R.id.tvLastCheckInfo);
        tvScheduleStatus = view.findViewById(R.id.tvScheduleStatus);
        MaterialButton btnCheckNow = view.findViewById(R.id.btnSettingsCheckNow);

        tvInstallPrivilegeStatus = view.findViewById(R.id.tvInstallPrivilegeStatus);
        tvUnknownAppsStatus = view.findViewById(R.id.tvUnknownAppsStatus);
        btnGrantUnknownApps = view.findViewById(R.id.btnGrantUnknownApps);
        tvNotificationsStatus = view.findViewById(R.id.tvNotificationsStatus);
        btnGrantNotifications = view.findViewById(R.id.btnGrantNotifications);
        tvVisibilityStatus = view.findViewById(R.id.tvVisibilityStatus);

        TextView tvSourceUrl = view.findViewById(R.id.tvDirectorySourceUrl);
        MaterialButton btnClearCache = view.findViewById(R.id.btnClearApkCache);

        tvSourceUrl.setText("Source: " + AppPreferences.DIRECTORY_URL);

        switchAutoCheck.setChecked(preferences.isAutoCheckEnabled());
        switchAutoCheck.setOnCheckedChangeListener((buttonView, isChecked) -> {
            preferences.setAutoCheckEnabled(isChecked);
            if (isChecked) {
                UpdateScheduler.scheduleAutoCheck(requireContext(), ExistingPeriodicWorkPolicy.UPDATE);
                Toast.makeText(requireContext(), "Automatic 20-day update check enabled", Toast.LENGTH_SHORT).show();
            } else {
                UpdateScheduler.cancelAutoCheck(requireContext());
                Toast.makeText(requireContext(), "Automatic update check disabled", Toast.LENGTH_SHORT).show();
            }
            refreshUi();
        });

        btnCheckNow.setOnClickListener(v -> {
            app.getRepository().fetchDirectoryAsync(true);
            Toast.makeText(requireContext(), "Checking for updates…", Toast.LENGTH_SHORT).show();
        });

        btnGrantUnknownApps.setOnClickListener(v -> {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + requireContext().getPackageName())
            );
            startActivity(intent);
        });

        btnGrantNotifications.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().getPackageName());
            startActivity(intent);
        });

        btnClearCache.setOnClickListener(v -> {
            int removed = app.getDownloadDatabase().clearCompletedAndStaleApks();
            app.getRepository().refreshStates();
            Toast.makeText(
                    requireContext(),
                    "Cleared " + removed + " cached APK file(s)",
                    Toast.LENGTH_SHORT
            ).show();
        });

        app.getRepository().getAppsLiveData().observe(getViewLifecycleOwner(), items -> refreshUi());
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshUi();
    }

    private void refreshUi() {
        if (!isAdded()) return;

        long lastCheck = preferences.getLastCheckTimestamp();
        String lastErr = preferences.getLastCheckError();
        if (lastCheck > 0L) {
            String formatted = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(new Date(lastCheck));
            tvLastCheckInfo.setText("Last successful check: " + formatted);
        } else {
            tvLastCheckInfo.setText("Last successful check: Never");
        }
        if (lastErr != null && !lastErr.isEmpty()) {
            tvLastCheckInfo.append("\nLast error: " + lastErr);
        }

        boolean enabled = preferences.isAutoCheckEnabled();
        tvScheduleStatus.setText(enabled
                ? "Schedule: Every 20 days when connected to a network"
                : "Schedule: Disabled (manual checks remain available)");

        boolean privileged = packageHelper.hasSilentInstallPrivilege();
        tvInstallPrivilegeStatus.setText(privileged
                ? "Privileged silent install (INSTALL_PACKAGES): Granted"
                : "Privileged silent install (INSTALL_PACKAGES): Not granted — standard user confirmation will be used");

        boolean canInstallUnknown = packageHelper.canRequestPackageInstalls();
        tvUnknownAppsStatus.setText(canInstallUnknown
                ? "Install unknown apps: Allowed"
                : "Install unknown apps: Permission required for standard installs");
        btnGrantUnknownApps.setVisibility(privileged || canInstallUnknown ? View.GONE : View.VISIBLE);

        boolean notifAllowed = notificationHelper.canPostNotifications();
        tvNotificationsStatus.setText(notifAllowed
                ? "Notifications: Allowed"
                : "Notifications: Disabled (recommended for download & update alerts)");
        btnGrantNotifications.setVisibility(notifAllowed ? View.GONE : View.VISIBLE);

        boolean visibilityRestricted = packageHelper.isPackageVisibilityRestricted();
        tvVisibilityStatus.setText(visibilityRestricted
                ? "Package visibility: Restricted — some installed apps may not be queryable"
                : "Package visibility: Full package query enabled (SDK " + Build.VERSION.SDK_INT + ")");
    }
}
