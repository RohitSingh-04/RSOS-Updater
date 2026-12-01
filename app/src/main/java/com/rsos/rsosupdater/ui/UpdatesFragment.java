package com.rsos.rsosupdater.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.rsos.rsosupdater.R;
import com.rsos.rsosupdater.RsosUpdaterApp;
import com.rsos.rsosupdater.data.DirectoryRepository;
import com.rsos.rsosupdater.download.BulkUpdateCoordinator;
import com.rsos.rsosupdater.download.DownloadManager;
import com.rsos.rsosupdater.model.AppInstallStatus;
import com.rsos.rsosupdater.model.AppStateItem;
import com.rsos.rsosupdater.model.BulkUpdateState;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class UpdatesFragment extends Fragment implements AppListAdapter.AppActionListener {

    private DirectoryRepository repository;
    private DownloadManager downloadManager;
    private BulkUpdateCoordinator bulkCoordinator;
    private AppListAdapter adapter;

    private TextView tvUpdatesHeader;
    private TextView tvUpdatesSubheader;
    private MaterialButton btnUpdateAll;
    private MaterialCardView cardUpdatesError;
    private TextView tvUpdatesError;
    private MaterialCardView cardBulkProgress;
    private TextView tvBulkTitle;
    private MaterialButton btnDismissBulkSummary;
    private LinearProgressIndicator progressBulkOverall;
    private TextView tvBulkSubtitle;
    private TextView tvBulkResultsList;
    private LinearProgressIndicator progressLoading;
    private SwipeRefreshLayout swipeRefresh;
    private LinearLayout layoutEmpty;

    private List<AppStateItem> currentUpdateItems = new ArrayList<>();

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_updates, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        RsosUpdaterApp app = RsosUpdaterApp.from(requireContext());
        repository = app.getRepository();
        downloadManager = app.getDownloadManager();
        bulkCoordinator = app.getBulkCoordinator();

        tvUpdatesHeader = view.findViewById(R.id.tvUpdatesHeader);
        tvUpdatesSubheader = view.findViewById(R.id.tvUpdatesSubheader);
        MaterialButton btnCheckNow = view.findViewById(R.id.btnUpdatesCheckNow);
        btnUpdateAll = view.findViewById(R.id.btnUpdateAll);
        cardUpdatesError = view.findViewById(R.id.cardUpdatesError);
        tvUpdatesError = view.findViewById(R.id.tvUpdatesError);
        MaterialButton btnRetry = view.findViewById(R.id.btnUpdatesRetry);

        cardBulkProgress = view.findViewById(R.id.cardBulkProgress);
        tvBulkTitle = view.findViewById(R.id.tvBulkTitle);
        btnDismissBulkSummary = view.findViewById(R.id.btnDismissBulkSummary);
        progressBulkOverall = view.findViewById(R.id.progressBulkOverall);
        tvBulkSubtitle = view.findViewById(R.id.tvBulkSubtitle);
        tvBulkResultsList = view.findViewById(R.id.tvBulkResultsList);

        progressLoading = view.findViewById(R.id.progressUpdatesLoading);
        swipeRefresh = view.findViewById(R.id.swipeRefreshUpdates);
        RecyclerView rvUpdates = view.findViewById(R.id.rvUpdates);
        layoutEmpty = view.findViewById(R.id.layoutUpdatesEmpty);

        adapter = new AppListAdapter(app.getIconCache(), this);
        rvUpdates.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvUpdates.setAdapter(adapter);

        swipeRefresh.setOnRefreshListener(() -> repository.fetchDirectoryAsync(true));
        btnCheckNow.setOnClickListener(v -> repository.fetchDirectoryAsync(true));
        btnRetry.setOnClickListener(v -> repository.fetchDirectoryAsync(true));
        btnUpdateAll.setOnClickListener(v -> {
            if (!currentUpdateItems.isEmpty()) {
                bulkCoordinator.startBulkUpdate(currentUpdateItems);
            }
        });
        btnDismissBulkSummary.setOnClickListener(v -> bulkCoordinator.dismissSummary());

        repository.getAppsLiveData().observe(getViewLifecycleOwner(), items -> {
            List<AppStateItem> updates = new ArrayList<>();
            if (items != null) {
                for (AppStateItem item : items) {
                    if (item.installStatus == AppInstallStatus.UPDATE_AVAILABLE
                            || (item.downloadRecord != null && item.downloadRecord.isBulkUpdate
                            && item.downloadRecord.state.isBusy())) {
                        updates.add(item);
                    }
                }
            }
            currentUpdateItems = DirectoryRepository.extractUpdates(items != null ? items : new ArrayList<>());
            adapter.submitList(updates);
            updateHeaderAndButtons(updates);
        });

        repository.getLoadingLiveData().observe(getViewLifecycleOwner(), loading -> {
            boolean isLoading = Boolean.TRUE.equals(loading);
            progressLoading.setVisibility(isLoading ? View.VISIBLE : View.GONE);
            if (!isLoading) {
                swipeRefresh.setRefreshing(false);
            }
        });

        repository.getErrorLiveData().observe(getViewLifecycleOwner(), error -> {
            if (error != null && !error.isEmpty()) {
                cardUpdatesError.setVisibility(View.VISIBLE);
                tvUpdatesError.setText(error);
            } else {
                cardUpdatesError.setVisibility(View.GONE);
            }
        });

        repository.getBulkUpdateLiveData().observe(getViewLifecycleOwner(), this::renderBulkState);
    }

    private void updateHeaderAndButtons(@NonNull List<AppStateItem> displayedUpdates) {
        int count = currentUpdateItems.size();
        if (count == 0) {
            tvUpdatesHeader.setText(R.string.all_apps_up_to_date);
        } else if (count == 1) {
            tvUpdatesHeader.setText("1 update available");
        } else {
            tvUpdatesHeader.setText(count + " updates available");
        }

        long lastCheck = RsosUpdaterApp.from(requireContext()).getPreferences().getLastCheckTimestamp();
        String lastErr = RsosUpdaterApp.from(requireContext()).getPreferences().getLastCheckError();
        if (lastErr != null && !lastErr.isEmpty()) {
            tvUpdatesSubheader.setText("Last check failed — cached results shown");
        } else if (lastCheck > 0L) {
            tvUpdatesSubheader.setText("Last checked: "
                    + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(lastCheck)));
        } else {
            tvUpdatesSubheader.setText("Tap Check for Updates to fetch the latest directory.");
        }

        btnUpdateAll.setEnabled(count > 0 && !bulkCoordinator.isActive());
        layoutEmpty.setVisibility(displayedUpdates.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void renderBulkState(@Nullable BulkUpdateState state) {
        if (state == null || (!state.active && !state.finished)) {
            cardBulkProgress.setVisibility(View.GONE);
            btnUpdateAll.setEnabled(!currentUpdateItems.isEmpty());
            return;
        }

        cardBulkProgress.setVisibility(View.VISIBLE);
        btnUpdateAll.setEnabled(!state.active && !currentUpdateItems.isEmpty());
        progressBulkOverall.setProgress(state.getOverallPercent(), true);

        if (state.active) {
            tvBulkTitle.setText(String.format(
                    Locale.ROOT,
                    "Updating %d of %d applications…",
                    Math.min(state.totalCount, state.completedCount + 1),
                    state.totalCount
            ));
            btnDismissBulkSummary.setVisibility(View.GONE);
        } else {
            tvBulkTitle.setText("Bulk Update Summary");
            btnDismissBulkSummary.setVisibility(View.VISIBLE);
        }

        tvBulkSubtitle.setText(state.currentStepMessage);

        StringBuilder sb = new StringBuilder();
        for (BulkUpdateState.ItemResult r : state.results) {
            if (sb.length() > 0) sb.append('\n');
            String prefix = !r.finished ? "• " : (r.success ? "✓ " : "✕ ");
            sb.append(prefix).append(r.appName).append(": ").append(r.statusMessage);
        }
        tvBulkResultsList.setText(sb.toString());
    }

    @Override
    public void onInstallOrUpdate(@NonNull AppStateItem item) {
        downloadManager.startOrResumeDownload(item, true, false);
    }

    @Override
    public void onPause(@NonNull AppStateItem item) {
        downloadManager.pauseDownload(item.directoryApp.entryKey);
    }

    @Override
    public void onResume(@NonNull AppStateItem item) {
        downloadManager.resumeDownload(item.directoryApp.entryKey, true);
    }

    @Override
    public void onCancel(@NonNull AppStateItem item) {
        downloadManager.cancelDownload(item.directoryApp.entryKey);
    }

    @Override
    public void onRetry(@NonNull AppStateItem item) {
        downloadManager.retryDownload(item.directoryApp.entryKey, true);
    }

    @Override
    public void onInstallDownloaded(@NonNull AppStateItem item) {
        downloadManager.installDownloadedApk(item.directoryApp.entryKey);
    }

    @Override
    public void onOpenApp(@NonNull AppStateItem item) {
        Intent launch = RsosUpdaterApp.from(requireContext())
                .getPackageStateHelper()
                .getLaunchIntent(item.effectivePackageName);
        if (launch != null) {
            startActivity(launch);
        } else {
            Toast.makeText(requireContext(), "Application cannot be launched", Toast.LENGTH_SHORT).show();
        }
    }
}
