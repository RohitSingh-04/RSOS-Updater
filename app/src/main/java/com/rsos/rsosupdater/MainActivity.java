package com.rsos.rsosupdater;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;
import com.rsos.rsosupdater.data.DirectoryRepository;
import com.rsos.rsosupdater.notifications.NotificationHelper;
import com.rsos.rsosupdater.pm.AppInstaller;
import com.rsos.rsosupdater.ui.DirectoryFragment;
import com.rsos.rsosupdater.ui.SettingsFragment;
import com.rsos.rsosupdater.ui.UpdatesFragment;

public class MainActivity extends AppCompatActivity {

    private BottomNavigationView bottomNavigation;
    private RsosUpdaterApp app;
    private AppInstaller appInstaller;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_main);

        AppBarLayout appBar = findViewById(R.id.appBarLayout);
        bottomNavigation = findViewById(R.id.bottomNavigation);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            appBar.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
            bottomNavigation.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
            return insets;
        });

        app = RsosUpdaterApp.from(this);
        appInstaller = app.getAppInstaller();

        MaterialButton btnTopCheckUpdates = findViewById(R.id.btnTopCheckUpdates);
        btnTopCheckUpdates.setOnClickListener(v -> app.getRepository().fetchDirectoryAsync(true));

        bottomNavigation.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_directory) {
                switchFragment(new DirectoryFragment(), "dir");
                return true;
            } else if (id == R.id.nav_updates) {
                switchFragment(new UpdatesFragment(), "updates");
                return true;
            } else if (id == R.id.nav_settings) {
                switchFragment(new SettingsFragment(), "settings");
                return true;
            }
            return false;
        });

        if (savedInstanceState == null) {
            if (NotificationHelper.TAB_UPDATES.equals(getIntent().getStringExtra(NotificationHelper.EXTRA_OPEN_TAB))) {
                bottomNavigation.setSelectedItemId(R.id.nav_updates);
            } else {
                bottomNavigation.setSelectedItemId(R.id.nav_directory);
            }
        }

        observeGlobalEvents();
        requestNotificationPermissionIfNeeded();

        // Refresh directory on initial launch if no cached directory yet or on fresh start
        app.getRepository().fetchDirectoryAsync(false);
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (NotificationHelper.TAB_UPDATES.equals(intent.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB))) {
            openUpdatesTab();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        appInstaller.setActivityForeground(true);
        app.getRepository().refreshStates();
    }

    @Override
    protected void onPause() {
        super.onPause();
        appInstaller.setActivityForeground(false);
    }

    public void openUpdatesTab() {
        bottomNavigation.setSelectedItemId(R.id.nav_updates);
    }

    private void switchFragment(@NonNull Fragment fragment, @NonNull String tag) {
        Fragment existing = getSupportFragmentManager().findFragmentByTag(tag);
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragmentContainer, existing != null ? existing : fragment, tag)
                .commit();
    }

    private void observeGlobalEvents() {
        app.getRepository().getAppsLiveData().observe(this, items -> {
            int updateCount = items != null ? DirectoryRepository.extractUpdates(items).size() : 0;
            BadgeDrawable badge = bottomNavigation.getOrCreateBadge(R.id.nav_updates);
            if (updateCount > 0) {
                badge.setVisible(true);
                badge.setNumber(updateCount);
            } else {
                badge.setVisible(false);
            }
        });

        appInstaller.getConfirmIntentEvent().observe(this, confirmIntent -> {
            if (confirmIntent != null) {
                appInstaller.consumeConfirmIntentEvent();
                try {
                    startActivity(confirmIntent);
                } catch (Exception e) {
                    Snackbar.make(findViewById(R.id.main),
                            "Unable to open installation confirmation dialog",
                            Snackbar.LENGTH_LONG).show();
                }
            }
        });

        appInstaller.getUnknownSourcesPermissionNeededEvent().observe(this, needed -> {
            if (Boolean.TRUE.equals(needed)) {
                appInstaller.consumeUnknownSourcesPermissionNeededEvent();
                new AlertDialog.Builder(this)
                        .setTitle("Install Permission Required")
                        .setMessage("RSOS Updater needs 'Install unknown apps' permission to install verified APKs in standard mode.")
                        .setPositiveButton("Open Settings", (dialog, which) -> {
                            Intent intent = new Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + getPackageName())
                            );
                            startActivity(intent);
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        });

        appInstaller.getInstallMessageEvent().observe(this, msg -> {
            if (msg != null && !msg.isEmpty()) {
                appInstaller.consumeInstallMessageEvent();
                Snackbar.make(findViewById(R.id.main), msg, Snackbar.LENGTH_LONG).show();
            }
        });
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
    }
}
