package com.rsos.rsosupdater.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.rsos.rsosupdater.R;
import com.rsos.rsosupdater.data.AppIconCache;
import com.rsos.rsosupdater.model.AppInstallStatus;
import com.rsos.rsosupdater.model.AppStateItem;
import com.rsos.rsosupdater.model.DownloadRecord;
import com.rsos.rsosupdater.model.DownloadState;
import com.rsos.rsosupdater.notifications.NotificationHelper;

import java.util.List;
import java.util.Objects;

public class AppListAdapter extends ListAdapter<AppStateItem, AppListAdapter.AppViewHolder> {

    public interface AppActionListener {
        void onInstallOrUpdate(@NonNull AppStateItem item);
        void onPause(@NonNull AppStateItem item);
        void onResume(@NonNull AppStateItem item);
        void onCancel(@NonNull AppStateItem item);
        void onRetry(@NonNull AppStateItem item);
        void onInstallDownloaded(@NonNull AppStateItem item);
        void onOpenApp(@NonNull AppStateItem item);
    }

    private static final String PAYLOAD_DOWNLOAD = "payload_download";

    private static final DiffUtil.ItemCallback<AppStateItem> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<AppStateItem>() {
                @Override
                public boolean areItemsTheSame(@NonNull AppStateItem oldItem, @NonNull AppStateItem newItem) {
                    return oldItem.directoryApp.entryKey.equals(newItem.directoryApp.entryKey);
                }

                @Override
                public boolean areContentsTheSame(@NonNull AppStateItem oldItem, @NonNull AppStateItem newItem) {
                    return oldItem.equals(newItem);
                }

                @Override
                public Object getChangePayload(@NonNull AppStateItem oldItem, @NonNull AppStateItem newItem) {
                    if (oldItem.directoryApp.equals(newItem.directoryApp)
                            && Objects.equals(oldItem.effectivePackageName, newItem.effectivePackageName)
                            && oldItem.installedInfo.equals(newItem.installedInfo)
                            && oldItem.installStatus == newItem.installStatus
                            && oldItem.launchable == newItem.launchable) {
                        return PAYLOAD_DOWNLOAD;
                    }
                    return null;
                }
            };

    private final AppIconCache iconCache;
    private final AppActionListener listener;

    public AppListAdapter(@NonNull AppIconCache iconCache, @NonNull AppActionListener listener) {
        super(DIFF_CALLBACK);
        this.iconCache = iconCache;
        this.listener = listener;
    }

    @NonNull
    @Override
    public AppViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_app_card, parent, false);
        return new AppViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull AppViewHolder holder, int position) {
        holder.bindFull(getItem(position), iconCache, listener);
    }

    @Override
    public void onBindViewHolder(
            @NonNull AppViewHolder holder,
            int position,
            @NonNull List<Object> payloads
    ) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_DOWNLOAD)) {
            holder.bindDownloadAndActions(getItem(position), listener);
        } else {
            super.onBindViewHolder(holder, position, payloads);
        }
    }

    static class AppViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivAppIcon;
        final TextView tvAppName;
        final TextView tvPackageName;
        final TextView tvAppTypeBadge;
        final TextView tvCategoryBadge;
        final TextView tvStatusBadge;
        final TextView tvAppDescription;
        final TextView tvInstalledVersion;
        final TextView tvLatestVersion;
        final LinearLayout layoutProgressSection;
        final LinearProgressIndicator progressBarDownload;
        final TextView tvDownloadPercent;
        final TextView tvDownloadSize;
        final TextView tvDownloadError;
        final MaterialButton btnSecondaryAction;
        final MaterialButton btnCancelAction;
        final MaterialButton btnPrimaryAction;

        AppViewHolder(@NonNull View itemView) {
            super(itemView);
            ivAppIcon = itemView.findViewById(R.id.ivAppIcon);
            tvAppName = itemView.findViewById(R.id.tvAppName);
            tvPackageName = itemView.findViewById(R.id.tvPackageName);
            tvAppTypeBadge = itemView.findViewById(R.id.tvAppTypeBadge);
            tvCategoryBadge = itemView.findViewById(R.id.tvCategoryBadge);
            tvStatusBadge = itemView.findViewById(R.id.tvStatusBadge);
            tvAppDescription = itemView.findViewById(R.id.tvAppDescription);
            tvInstalledVersion = itemView.findViewById(R.id.tvInstalledVersion);
            tvLatestVersion = itemView.findViewById(R.id.tvLatestVersion);
            layoutProgressSection = itemView.findViewById(R.id.layoutProgressSection);
            progressBarDownload = itemView.findViewById(R.id.progressBarDownload);
            tvDownloadPercent = itemView.findViewById(R.id.tvDownloadPercent);
            tvDownloadSize = itemView.findViewById(R.id.tvDownloadSize);
            tvDownloadError = itemView.findViewById(R.id.tvDownloadError);
            btnSecondaryAction = itemView.findViewById(R.id.btnSecondaryAction);
            btnCancelAction = itemView.findViewById(R.id.btnCancelAction);
            btnPrimaryAction = itemView.findViewById(R.id.btnPrimaryAction);
        }

        void bindFull(
                @NonNull AppStateItem item,
                @NonNull AppIconCache iconCache,
                @NonNull AppActionListener listener
        ) {
            Context ctx = itemView.getContext();
            iconCache.loadIcon(item, ivAppIcon);

            tvAppName.setText(item.directoryApp.appName);
            tvPackageName.setText(item.directoryApp.packageName);

            tvAppTypeBadge.setText(item.getAppTypeLabel());
            if (item.installedInfo.visibilityRestricted) {
                tvAppTypeBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.rsos_surface));
                tvAppTypeBadge.setTextColor(ContextCompat.getColor(ctx, R.color.rsos_text_secondary));
            } else if (item.isSystemApp()) {
                tvAppTypeBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.rsos_badge_system_bg));
                tvAppTypeBadge.setTextColor(ContextCompat.getColor(ctx, R.color.rsos_badge_system_fg));
            } else {
                tvAppTypeBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.rsos_badge_user_bg));
                tvAppTypeBadge.setTextColor(ContextCompat.getColor(ctx, R.color.rsos_badge_user_fg));
            }

            tvCategoryBadge.setText(item.directoryApp.category);
            bindStatusBadge(ctx, item.installStatus);

            tvAppDescription.setText(item.directoryApp.description);

            String installedText;
            if (item.installStatus == AppInstallStatus.VISIBILITY_RESTRICTED) {
                installedText = "Installed: Restricted";
            } else if (item.installedInfo.isInstalled) {
                String vName = item.installedInfo.versionName != null ? item.installedInfo.versionName : "?";
                installedText = "Installed: " + vName + " (" + item.installedInfo.longVersionCode + ")";
            } else {
                installedText = "Installed: Not installed";
            }
            tvInstalledVersion.setText(installedText);

            StringBuilder latestSb = new StringBuilder("Latest: ").append(item.directoryApp.latestVersionName);
            if (item.directoryApp.latestVersionCode > 0) {
                latestSb.append(" (").append(item.directoryApp.latestVersionCode).append(")");
            }
            if (!item.directoryApp.releaseDate.isEmpty()) {
                latestSb.append(" • ").append(item.directoryApp.releaseDate);
            }
            tvLatestVersion.setText(latestSb.toString());

            bindDownloadAndActions(item, listener);
        }

        private void bindStatusBadge(@NonNull Context ctx, @NonNull AppInstallStatus status) {
            switch (status) {
                case UPDATE_AVAILABLE:
                    tvStatusBadge.setText("Update Available");
                    tvStatusBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.rsos_badge_update_bg));
                    tvStatusBadge.setTextColor(ContextCompat.getColor(ctx, R.color.rsos_badge_update_fg));
                    break;
                case INSTALLED_UP_TO_DATE:
                    tvStatusBadge.setText("Up to Date");
                    tvStatusBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.rsos_badge_ok_bg));
                    tvStatusBadge.setTextColor(ContextCompat.getColor(ctx, R.color.rsos_badge_ok_fg));
                    break;
                case NEWER_INSTALLED:
                    tvStatusBadge.setText("Newer Installed");
                    tvStatusBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.rsos_badge_system_bg));
                    tvStatusBadge.setTextColor(ContextCompat.getColor(ctx, R.color.rsos_badge_system_fg));
                    break;
                case VISIBILITY_RESTRICTED:
                    tvStatusBadge.setText("Visibility Restricted");
                    tvStatusBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.rsos_error_bg));
                    tvStatusBadge.setTextColor(ContextCompat.getColor(ctx, R.color.rsos_error_fg));
                    break;
                case NOT_INSTALLED:
                default:
                    tvStatusBadge.setText("Not Installed");
                    tvStatusBadge.setBackgroundColor(ContextCompat.getColor(ctx, R.color.rsos_surface));
                    tvStatusBadge.setTextColor(ContextCompat.getColor(ctx, R.color.rsos_text_secondary));
                    break;
            }
        }

        void bindDownloadAndActions(@NonNull AppStateItem item, @NonNull AppActionListener listener) {
            Context ctx = itemView.getContext();
            DownloadRecord rec = item.downloadRecord;
            DownloadState dlState = item.getEffectiveDownloadState();

            // Error display
            if (rec != null && rec.errorMessage != null && !rec.errorMessage.isEmpty()
                    && (dlState == DownloadState.FAILED || dlState == DownloadState.COMPLETED || dlState == DownloadState.PAUSED)) {
                tvDownloadError.setVisibility(View.VISIBLE);
                tvDownloadError.setText(rec.errorMessage);
            } else {
                tvDownloadError.setVisibility(View.GONE);
            }

            // Progress section
            if (rec != null && (dlState == DownloadState.QUEUED
                    || dlState == DownloadState.DOWNLOADING
                    || dlState == DownloadState.PAUSED
                    || dlState == DownloadState.COMPLETED
                    || dlState == DownloadState.VERIFYING
                    || dlState == DownloadState.INSTALLING
                    || (dlState == DownloadState.FAILED && rec.downloadedBytes > 0))) {
                layoutProgressSection.setVisibility(View.VISIBLE);
                int pct = rec.getProgressPercent();

                if (dlState == DownloadState.VERIFYING) {
                    progressBarDownload.setIndeterminate(true);
                    tvDownloadPercent.setText("Verifying APK…");
                    tvDownloadSize.setText(NotificationHelper.formatBytes(rec.totalBytes));
                } else if (dlState == DownloadState.INSTALLING) {
                    progressBarDownload.setIndeterminate(false);
                    progressBarDownload.setProgress(Math.max(0, pct), true);
                    tvDownloadPercent.setText("Installing • " + Math.max(0, pct) + "%");
                    tvDownloadSize.setText(NotificationHelper.formatBytes(rec.totalBytes));
                } else if (dlState == DownloadState.QUEUED) {
                    progressBarDownload.setIndeterminate(true);
                    tvDownloadPercent.setText("Queued…");
                    tvDownloadSize.setText(rec.totalBytes > 0
                            ? NotificationHelper.formatBytes(rec.totalBytes)
                            : "");
                } else if (dlState == DownloadState.COMPLETED) {
                    progressBarDownload.setIndeterminate(false);
                    progressBarDownload.setProgress(100, true);
                    tvDownloadPercent.setText("100% • Ready to install");
                    tvDownloadSize.setText(NotificationHelper.formatBytes(rec.totalBytes));
                } else {
                    if (pct < 0) {
                        progressBarDownload.setIndeterminate(true);
                        tvDownloadPercent.setText(dlState == DownloadState.PAUSED ? "Paused" : "Downloading…");
                        tvDownloadSize.setText(NotificationHelper.formatBytes(rec.downloadedBytes));
                    } else {
                        progressBarDownload.setIndeterminate(false);
                        progressBarDownload.setProgress(pct, true);
                        String prefix = dlState == DownloadState.PAUSED ? "Paused • "
                                : (dlState == DownloadState.FAILED ? "Stopped • " : "");
                        tvDownloadPercent.setText(prefix + pct + "%");
                        tvDownloadSize.setText(NotificationHelper.formatBytes(rec.downloadedBytes)
                                + " / " + NotificationHelper.formatBytes(rec.totalBytes));
                    }
                }
            } else {
                layoutProgressSection.setVisibility(View.GONE);
            }

            // Reset buttons
            btnSecondaryAction.setVisibility(View.GONE);
            btnCancelAction.setVisibility(View.GONE);
            btnPrimaryAction.setEnabled(true);
            btnPrimaryAction.setBackgroundTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.rsos_primary)));
            btnPrimaryAction.setTextColor(ContextCompat.getColor(ctx, R.color.white));

            switch (dlState) {
                case QUEUED:
                case DOWNLOADING:
                    btnPrimaryAction.setText("Pause");
                    btnPrimaryAction.setOnClickListener(v -> listener.onPause(item));
                    btnCancelAction.setVisibility(View.VISIBLE);
                    btnCancelAction.setOnClickListener(v -> listener.onCancel(item));
                    showOpenIfLaunchable(item, listener);
                    break;

                case PAUSED:
                    btnPrimaryAction.setText("Resume");
                    btnPrimaryAction.setOnClickListener(v -> listener.onResume(item));
                    btnCancelAction.setVisibility(View.VISIBLE);
                    btnCancelAction.setOnClickListener(v -> listener.onCancel(item));
                    showOpenIfLaunchable(item, listener);
                    break;

                case COMPLETED:
                    btnPrimaryAction.setText("Install APK");
                    btnPrimaryAction.setOnClickListener(v -> listener.onInstallDownloaded(item));
                    btnCancelAction.setVisibility(View.VISIBLE);
                    btnCancelAction.setOnClickListener(v -> listener.onCancel(item));
                    showOpenIfLaunchable(item, listener);
                    break;

                case VERIFYING:
                    btnPrimaryAction.setText("Verifying…");
                    btnPrimaryAction.setEnabled(false);
                    break;

                case INSTALLING:
                    btnPrimaryAction.setText("Installing…");
                    btnPrimaryAction.setEnabled(false);
                    break;

                case FAILED:
                    btnPrimaryAction.setText("Retry");
                    btnPrimaryAction.setOnClickListener(v -> listener.onRetry(item));
                    btnCancelAction.setVisibility(View.VISIBLE);
                    btnCancelAction.setOnClickListener(v -> listener.onCancel(item));
                    showOpenIfLaunchable(item, listener);
                    break;

                case IDLE:
                case INSTALLED:
                case CANCELLED:
                default:
                    bindIdlePrimaryButton(ctx, item, listener);
                    break;
            }
        }

        private void showOpenIfLaunchable(@NonNull AppStateItem item, @NonNull AppActionListener listener) {
            if (item.launchable) {
                btnSecondaryAction.setVisibility(View.VISIBLE);
                btnSecondaryAction.setText("Open");
                btnSecondaryAction.setOnClickListener(v -> listener.onOpenApp(item));
            }
        }

        private void bindIdlePrimaryButton(
                @NonNull Context ctx,
                @NonNull AppStateItem item,
                @NonNull AppActionListener listener
        ) {
            switch (item.installStatus) {
                case NOT_INSTALLED:
                    btnPrimaryAction.setText("Install");
                    btnPrimaryAction.setOnClickListener(v -> listener.onInstallOrUpdate(item));
                    break;

                case UPDATE_AVAILABLE:
                    btnPrimaryAction.setText("Update");
                    btnPrimaryAction.setOnClickListener(v -> listener.onInstallOrUpdate(item));
                    showOpenIfLaunchable(item, listener);
                    break;

                case INSTALLED_UP_TO_DATE:
                    if (item.launchable) {
                        btnPrimaryAction.setText("Open");
                        btnPrimaryAction.setOnClickListener(v -> listener.onOpenApp(item));
                    } else {
                        btnPrimaryAction.setText("Installed");
                        btnPrimaryAction.setEnabled(false);
                        btnPrimaryAction.setBackgroundTintList(
                                ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.rsos_card_stroke)));
                        btnPrimaryAction.setTextColor(ContextCompat.getColor(ctx, R.color.rsos_text_secondary));
                    }
                    break;

                case NEWER_INSTALLED:
                    if (item.launchable) {
                        btnPrimaryAction.setText("Open");
                        btnPrimaryAction.setOnClickListener(v -> listener.onOpenApp(item));
                    } else {
                        btnPrimaryAction.setText("Installed");
                        btnPrimaryAction.setEnabled(false);
                        btnPrimaryAction.setBackgroundTintList(
                                ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.rsos_card_stroke)));
                        btnPrimaryAction.setTextColor(ContextCompat.getColor(ctx, R.color.rsos_text_secondary));
                    }
                    break;

                case VISIBILITY_RESTRICTED:
                    btnPrimaryAction.setText("Install");
                    btnPrimaryAction.setOnClickListener(v -> listener.onInstallOrUpdate(item));
                    break;
            }
        }
    }
}
