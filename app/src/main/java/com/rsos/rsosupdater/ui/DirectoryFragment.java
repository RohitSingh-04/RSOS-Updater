package com.rsos.rsosupdater.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.rsos.rsosupdater.MainActivity;
import com.rsos.rsosupdater.R;
import com.rsos.rsosupdater.RsosUpdaterApp;
import com.rsos.rsosupdater.data.DirectoryRepository;
import com.rsos.rsosupdater.download.DownloadManager;
import com.rsos.rsosupdater.model.AppInstallStatus;
import com.rsos.rsosupdater.model.AppStateItem;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class DirectoryFragment extends Fragment implements AppListAdapter.AppActionListener {

    private static final String FILTER_ALL = "All";
    private static final String FILTER_SYSTEM = "System";
    private static final String FILTER_USER = "User";
    private static final String FILTER_UPDATES = "Updates";

    private DirectoryRepository repository;
    private DownloadManager downloadManager;
    private AppListAdapter adapter;

    private TextView tvDirectoryStatus;
    private MaterialCardView cardSummaryBanner;
    private TextView tvSummaryBanner;
    private MaterialButton btnSummaryAction;
    private MaterialCardView cardErrorBanner;
    private TextView tvErrorBanner;
    private ChipGroup chipGroupFilters;
    private LinearProgressIndicator progressLoading;
    private SwipeRefreshLayout swipeRefresh;
    private TextView tvEmpty;

    private List<AppStateItem> allItems = new ArrayList<>();
    private String searchQuery = "";
    private String selectedFilter = FILTER_ALL;
    private Set<String> lastCategories = new LinkedHashSet<>();

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState
    ) {
        return inflater.inflate(R.layout.fragment_directory, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        RsosUpdaterApp app = RsosUpdaterApp.from(requireContext());
        repository = app.getRepository();
        downloadManager = app.getDownloadManager();

        tvDirectoryStatus = view.findViewById(R.id.tvDirectoryStatus);
        MaterialButton btnRefresh = view.findViewById(R.id.btnRefreshDirectory);
        cardSummaryBanner = view.findViewById(R.id.cardSummaryBanner);
        tvSummaryBanner = view.findViewById(R.id.tvSummaryBanner);
        btnSummaryAction = view.findViewById(R.id.btnSummaryAction);
        cardErrorBanner = view.findViewById(R.id.cardErrorBanner);
        tvErrorBanner = view.findViewById(R.id.tvErrorBanner);
        MaterialButton btnErrorRetry = view.findViewById(R.id.btnErrorRetry);
        TextInputEditText etSearch = view.findViewById(R.id.etSearch);
        chipGroupFilters = view.findViewById(R.id.chipGroupFilters);
        progressLoading = view.findViewById(R.id.progressDirectoryLoading);
        swipeRefresh = view.findViewById(R.id.swipeRefreshDirectory);
        RecyclerView rvDirectory = view.findViewById(R.id.rvDirectory);
        tvEmpty = view.findViewById(R.id.tvDirectoryEmpty);

        adapter = new AppListAdapter(app.getIconCache(), this);
        rvDirectory.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvDirectory.setAdapter(adapter);

        swipeRefresh.setOnRefreshListener(() -> repository.fetchDirectoryAsync(false));
        btnRefresh.setOnClickListener(v -> repository.fetchDirectoryAsync(false));
        btnErrorRetry.setOnClickListener(v -> repository.fetchDirectoryAsync(true));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                applyFilters();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        rebuildFilterChips(new LinkedHashSet<>());

        repository.getAppsLiveData().observe(getViewLifecycleOwner(), items -> {
            allItems = items != null ? items : new ArrayList<>();
            updateDynamicCategoryChips();
            applyFilters();
            updateStatusHeader();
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
                cardErrorBanner.setVisibility(View.VISIBLE);
                tvErrorBanner.setText(error);
            } else {
                cardErrorBanner.setVisibility(View.GONE);
            }
        });

        repository.getCheckSummaryLiveData().observe(getViewLifecycleOwner(), summary -> {
            if (summary != null && !summary.isEmpty()) {
                cardSummaryBanner.setVisibility(View.VISIBLE);
                tvSummaryBanner.setText(summary);
                int updatesCount = repository.getAvailableUpdates().size();
                if (updatesCount > 0) {
                    btnSummaryAction.setText("View Updates");
                    btnSummaryAction.setOnClickListener(v -> {
                        repository.clearCheckSummary();
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).openUpdatesTab();
                        }
                    });
                } else {
                    btnSummaryAction.setText("Dismiss");
                    btnSummaryAction.setOnClickListener(v -> repository.clearCheckSummary());
                }
            } else {
                cardSummaryBanner.setVisibility(View.GONE);
            }
        });
    }

    private void updateStatusHeader() {
        long lastCheck = RsosUpdaterApp.from(requireContext()).getPreferences().getLastCheckTimestamp();
        int total = allItems.size();
        int updates = DirectoryRepository.extractUpdates(allItems).size();
        if (lastCheck <= 0L && total == 0) {
            tvDirectoryStatus.setText("Tap Refresh or Check for Updates to load directory.");
        } else {
            String timeStr = lastCheck > 0L
                    ? DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(lastCheck))
                    : "Cached";
            tvDirectoryStatus.setText(String.format(
                    Locale.ROOT,
                    "%d apps • %d updates • %s",
                    total,
                    updates,
                    timeStr
            ));
        }
    }

    private void updateDynamicCategoryChips() {
        Set<String> categories = new LinkedHashSet<>();
        for (AppStateItem item : allItems) {
            if (!item.directoryApp.category.isEmpty()) {
                categories.add(item.directoryApp.category);
            }
        }
        if (!categories.equals(lastCategories)) {
            lastCategories = categories;
            rebuildFilterChips(categories);
        }
    }

    private void rebuildFilterChips(@NonNull Set<String> categories) {
        chipGroupFilters.removeAllViews();
        List<String> labels = new ArrayList<>();
        labels.add(FILTER_ALL);
        labels.add(FILTER_UPDATES);
        labels.add(FILTER_SYSTEM);
        labels.add(FILTER_USER);
        for (String cat : categories) {
            if (!labels.contains(cat)) {
                labels.add(cat);
            }
        }

        if (!labels.contains(selectedFilter)) {
            selectedFilter = FILTER_ALL;
        }

        for (String label : labels) {
            Chip chip = new Chip(requireContext());
            chip.setText(label);
            chip.setCheckable(true);
            chip.setChecked(label.equals(selectedFilter));
            chip.setOnClickListener(v -> {
                selectedFilter = label;
                applyFilters();
            });
            chipGroupFilters.addView(chip);
        }
    }

    private void applyFilters() {
        List<AppStateItem> filtered = new ArrayList<>();
        for (AppStateItem item : allItems) {
            if (!matchesFilterChip(item)) continue;
            if (!matchesSearch(item)) continue;
            filtered.add(item);
        }
        adapter.submitList(filtered);
        tvEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private boolean matchesFilterChip(@NonNull AppStateItem item) {
        if (FILTER_ALL.equals(selectedFilter)) return true;
        if (FILTER_SYSTEM.equals(selectedFilter)) return item.isSystemApp();
        if (FILTER_USER.equals(selectedFilter)) return !item.isSystemApp();
        if (FILTER_UPDATES.equals(selectedFilter)) {
            return item.installStatus == AppInstallStatus.UPDATE_AVAILABLE;
        }
        return item.directoryApp.category.equalsIgnoreCase(selectedFilter);
    }

    private boolean matchesSearch(@NonNull AppStateItem item) {
        if (searchQuery.isEmpty()) return true;
        if (item.directoryApp.appName.toLowerCase(Locale.ROOT).contains(searchQuery)) return true;
        if (item.effectivePackageName != null
                && item.effectivePackageName.toLowerCase(Locale.ROOT).contains(searchQuery)) {
            return true;
        }
        if (item.directoryApp.description.toLowerCase(Locale.ROOT).contains(searchQuery)) return true;
        return item.directoryApp.category.toLowerCase(Locale.ROOT).contains(searchQuery);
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
