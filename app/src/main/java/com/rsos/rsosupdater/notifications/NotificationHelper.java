package com.rsos.rsosupdater.notifications;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.rsos.rsosupdater.MainActivity;
import com.rsos.rsosupdater.R;
import com.rsos.rsosupdater.model.AppStateItem;
import com.rsos.rsosupdater.model.BulkUpdateState;
import com.rsos.rsosupdater.model.DownloadRecord;

import java.util.List;
import java.util.Locale;

public class NotificationHelper {

    public static final String CHANNEL_DOWNLOADS = "rsos_downloads";
    public static final String CHANNEL_INSTALLATIONS = "rsos_installations";
    public static final String CHANNEL_UPDATES = "rsos_updates";

    public static final String EXTRA_OPEN_TAB = "extra_open_tab";
    public static final String TAB_UPDATES = "updates";

    public static final int FG_DOWNLOAD_SERVICE_ID = 40001;
    private static final int DOWNLOAD_ID_BASE = 41000;
    private static final int INSTALL_ID_BASE = 45000;
    private static final int UPDATES_SUMMARY_ID = 50001;
    private static final int BULK_UPDATE_ID = 50002;

    private final Context context;
    private final NotificationManagerCompat nm;

    public NotificationHelper(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.nm = NotificationManagerCompat.from(this.context);
    }

    public void createNotificationChannels() {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;

        NotificationChannel downloads = new NotificationChannel(
                CHANNEL_DOWNLOADS,
                "APK Downloads",
                NotificationManager.IMPORTANCE_LOW
        );
        downloads.setDescription("Progress and completion notifications for APK downloads");

        NotificationChannel installs = new NotificationChannel(
                CHANNEL_INSTALLATIONS,
                "App Installations",
                NotificationManager.IMPORTANCE_DEFAULT
        );
        installs.setDescription("Installation progress, confirmations, and results");

        NotificationChannel updates = new NotificationChannel(
                CHANNEL_UPDATES,
                "App Updates",
                NotificationManager.IMPORTANCE_DEFAULT
        );
        updates.setDescription("Notifications when RSOS application updates are discovered");

        manager.createNotificationChannel(downloads);
        manager.createNotificationChannel(installs);
        manager.createNotificationChannel(updates);
    }

    public boolean canPostNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return nm.areNotificationsEnabled();
    }

    @NonNull
    public Notification buildForegroundServiceNotification(@NonNull String statusText, int activeCount) {
        String title = activeCount > 1
                ? "Downloading " + activeCount + " RSOS applications"
                : "Downloading RSOS application";
        return new NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle(title)
                .setContentText(statusText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(createMainIntent(null))
                .build();
    }

    public void notifyDownloadProgress(@NonNull DownloadRecord record) {
        if (!canPostNotifications()) return;
        int id = downloadIdFor(record.entryKey);
        int percent = record.getProgressPercent();
        String sizeText = formatBytes(record.downloadedBytes)
                + (record.totalBytes > 0 ? " / " + formatBytes(record.totalBytes) : "");
        String contentText = percent >= 0
                ? percent + "% • " + sizeText
                : "Downloading • " + sizeText;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle("Downloading " + record.appName)
                .setContentText(contentText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(createMainIntent(null))
                .setProgress(100, Math.max(0, percent), percent < 0)
                .addAction(0, "Pause", createActionIntent(NotificationActionReceiver.ACTION_PAUSE, record.entryKey, id + 1))
                .addAction(0, "Cancel", createActionIntent(NotificationActionReceiver.ACTION_CANCEL, record.entryKey, id + 2));

        notifySafe(id, builder.build());
    }

    public void notifyDownloadPaused(@NonNull DownloadRecord record) {
        if (!canPostNotifications()) return;
        int id = downloadIdFor(record.entryKey);
        int percent = record.getProgressPercent();
        String text = percent >= 0
                ? "Paused at " + percent + "% (" + formatBytes(record.downloadedBytes) + ")"
                : "Paused (" + formatBytes(record.downloadedBytes) + ")";

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle(record.appName)
                .setContentText(text)
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .setContentIntent(createMainIntent(null))
                .setProgress(100, Math.max(0, percent), false)
                .addAction(0, "Resume", createActionIntent(NotificationActionReceiver.ACTION_RESUME, record.entryKey, id + 3))
                .addAction(0, "Cancel", createActionIntent(NotificationActionReceiver.ACTION_CANCEL, record.entryKey, id + 4));

        notifySafe(id, builder.build());
    }

    public void notifyDownloadCompleted(@NonNull DownloadRecord record) {
        if (!canPostNotifications()) return;
        int id = downloadIdFor(record.entryKey);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle(record.appName + " downloaded")
                .setContentText("Ready to verify and install (" + formatBytes(record.totalBytes > 0 ? record.totalBytes : record.downloadedBytes) + ")")
                .setAutoCancel(true)
                .setContentIntent(createMainIntent(null))
                .addAction(0, "Install", createActionIntent(NotificationActionReceiver.ACTION_INSTALL, record.entryKey, id + 5));

        notifySafe(id, builder.build());
    }

    public void notifyDownloadFailed(@NonNull DownloadRecord record) {
        if (!canPostNotifications()) return;
        int id = downloadIdFor(record.entryKey);
        String msg = record.errorMessage != null ? record.errorMessage : "Download failed";
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle(record.appName + " download failed")
                .setContentText(msg)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(msg))
                .setAutoCancel(true)
                .setContentIntent(createMainIntent(null))
                .addAction(0, "Retry", createActionIntent(NotificationActionReceiver.ACTION_RETRY, record.entryKey, id + 6))
                .addAction(0, "Cancel", createActionIntent(NotificationActionReceiver.ACTION_CANCEL, record.entryKey, id + 7));

        notifySafe(id, builder.build());
    }

    public void cancelDownloadNotification(@NonNull String entryKey) {
        nm.cancel(downloadIdFor(entryKey));
    }

    public void notifyInstallProgress(@NonNull String entryKey, @NonNull String appName, int progress) {
        if (!canPostNotifications()) return;
        int id = installIdFor(entryKey);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_INSTALLATIONS)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle("Installing " + appName)
                .setContentText(progress >= 0 ? progress + "%" : "Preparing installation...")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(100, Math.max(0, progress), progress < 0)
                .setContentIntent(createMainIntent(null));

        notifySafe(id, builder.build());
    }

    public void notifyInstallPendingUserAction(
            @NonNull String entryKey,
            @NonNull String appName,
            @NonNull Intent confirmIntent
    ) {
        if (!canPostNotifications()) return;
        int id = installIdFor(entryKey);
        PendingIntent pi = PendingIntent.getActivity(
                context,
                id + 9,
                confirmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_INSTALLATIONS)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle("Confirm installation: " + appName)
                .setContentText("Tap to review and confirm installing " + appName)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pi)
                .addAction(0, "Install", pi);

        notifySafe(id, builder.build());
    }

    public void notifyInstallSuccess(@NonNull String entryKey, @NonNull String appName, boolean isUpdate) {
        if (!canPostNotifications()) return;
        cancelDownloadNotification(entryKey);
        int id = installIdFor(entryKey);
        String msg = isUpdate ? appName + " updated successfully" : appName + " installed successfully";
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_INSTALLATIONS)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle(appName)
                .setContentText(msg)
                .setAutoCancel(true)
                .setContentIntent(createMainIntent(null));

        notifySafe(id, builder.build());
    }

    public void notifyInstallFailure(@NonNull String entryKey, @NonNull String appName, @NonNull String reason) {
        if (!canPostNotifications()) return;
        cancelDownloadNotification(entryKey);
        int id = installIdFor(entryKey);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_INSTALLATIONS)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle(appName + " installation failed")
                .setContentText(reason)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(reason))
                .setAutoCancel(true)
                .setContentIntent(createMainIntent(TAB_UPDATES));

        notifySafe(id, builder.build());
    }

    public void notifyUpdatesAvailable(@NonNull List<AppStateItem> updates, boolean fromAutoCheck) {
        if (!canPostNotifications() || updates.isEmpty()) return;
        int count = updates.size();
        String title = count == 1
                ? "1 RSOS update available"
                : count + " RSOS updates available";

        StringBuilder names = new StringBuilder();
        for (int i = 0; i < updates.size() && i < 4; i++) {
            if (i > 0) names.append(", ");
            AppStateItem item = updates.get(i);
            names.append(item.directoryApp.appName)
                    .append(" (")
                    .append(item.directoryApp.latestVersionName)
                    .append(")");
        }
        if (updates.size() > 4) {
            names.append(" and ").append(updates.size() - 4).append(" more");
        }

        String prefix = fromAutoCheck ? "Scheduled update check: " : "";
        String body = prefix + names;

        PendingIntent openUpdates = createMainIntent(TAB_UPDATES);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_UPDATES)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(openUpdates)
                .addAction(0, "Open Updates", openUpdates);

        notifySafe(UPDATES_SUMMARY_ID, builder.build());
    }

    public void notifyAutoCheckUpToDate() {
        if (!canPostNotifications()) return;
        PendingIntent openMain = createMainIntent(TAB_UPDATES);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_UPDATES)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle("RSOS Update Check Complete")
                .setContentText("All RSOS applications are up to date.")
                .setAutoCancel(true)
                .setContentIntent(openMain);

        notifySafe(UPDATES_SUMMARY_ID, builder.build());
    }

    public void notifyBulkUpdateSummary(@NonNull BulkUpdateState state) {
        if (!canPostNotifications()) return;
        String title = "Bulk update finished";
        String body = String.format(
                Locale.ROOT,
                "%d succeeded, %d failed out of %d updates.",
                state.successCount,
                state.failedCount,
                state.totalCount
        );
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_UPDATES)
                .setSmallIcon(R.drawable.ic_stat_rsos)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(createMainIntent(TAB_UPDATES))
                .addAction(0, "View Summary", createMainIntent(TAB_UPDATES));

        notifySafe(BULK_UPDATE_ID, builder.build());
    }

    private PendingIntent createMainIntent(@Nullable String openTab) {
        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (openTab != null) {
            intent.putExtra(EXTRA_OPEN_TAB, openTab);
        }
        int reqCode = openTab != null ? openTab.hashCode() : 100;
        return PendingIntent.getActivity(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private PendingIntent createActionIntent(@NonNull String action, @NonNull String entryKey, int requestCode) {
        Intent intent = new Intent(context, NotificationActionReceiver.class);
        intent.setAction(action);
        intent.putExtra(NotificationActionReceiver.EXTRA_ENTRY_KEY, entryKey);
        return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private void notifySafe(int id, @NonNull Notification notification) {
        if (!canPostNotifications()) {
            return;
        }
        try {
            nm.notify(id, notification);
        } catch (SecurityException ignored) {
        }
    }

    private int downloadIdFor(@NonNull String entryKey) {
        return DOWNLOAD_ID_BASE + Math.abs(entryKey.hashCode() % 3000);
    }

    private int installIdFor(@NonNull String entryKey) {
        return INSTALL_ID_BASE + Math.abs(entryKey.hashCode() % 3000);
    }

    @NonNull
    public static String formatBytes(long bytes) {
        if (bytes < 0) return "Unknown size";
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(Locale.ROOT, "%.1f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(Locale.ROOT, "%.1f MB", mb);
        double gb = mb / 1024.0;
        return String.format(Locale.ROOT, "%.2f GB", gb);
    }
}
