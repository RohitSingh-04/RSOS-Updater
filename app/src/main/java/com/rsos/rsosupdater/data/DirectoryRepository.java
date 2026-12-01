package com.rsos.rsosupdater.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.rsos.rsosupdater.model.AppInstallStatus;
import com.rsos.rsosupdater.model.AppStateItem;
import com.rsos.rsosupdater.model.BulkUpdateState;
import com.rsos.rsosupdater.model.DirectoryApp;
import com.rsos.rsosupdater.model.DownloadRecord;
import com.rsos.rsosupdater.model.InstalledAppInfo;
import com.rsos.rsosupdater.pm.PackageStateHelper;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class DirectoryRepository {

    public static class FetchResult {
        public final boolean success;
        @NonNull
        public final List<AppStateItem> allItems;
        @NonNull
        public final List<AppStateItem> availableUpdates;
        @Nullable
        public final String errorMessage;

        public FetchResult(
                boolean success,
                @NonNull List<AppStateItem> allItems,
                @NonNull List<AppStateItem> availableUpdates,
                @Nullable String errorMessage
        ) {
            this.success = success;
            this.allItems = allItems;
            this.availableUpdates = availableUpdates;
            this.errorMessage = errorMessage;
        }
    }

    private final AppPreferences preferences;
    private final DownloadDatabase downloadDb;
    private final PackageStateHelper packageHelper;
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();

    private final MutableLiveData<List<AppStateItem>> appsLiveData = new MutableLiveData<>(Collections.emptyList());
    private final MutableLiveData<Boolean> loadingLiveData = new MutableLiveData<>(false);
    private final MutableLiveData<String> errorLiveData = new MutableLiveData<>(null);
    private final MutableLiveData<String> checkSummaryLiveData = new MutableLiveData<>(null);
    private final MutableLiveData<BulkUpdateState> bulkUpdateLiveData = new MutableLiveData<>(BulkUpdateState.idle());

    private volatile List<DirectoryApp> cachedRemoteApps = Collections.emptyList();

    public DirectoryRepository(
            @NonNull Context context,
            @NonNull AppPreferences preferences,
            @NonNull DownloadDatabase downloadDb,
            @NonNull PackageStateHelper packageHelper
    ) {
        this.preferences = preferences;
        this.downloadDb = downloadDb;
        this.packageHelper = packageHelper;
    }

    @NonNull
    public LiveData<List<AppStateItem>> getAppsLiveData() {
        return appsLiveData;
    }

    @NonNull
    public LiveData<Boolean> getLoadingLiveData() {
        return loadingLiveData;
    }

    @NonNull
    public LiveData<String> getErrorLiveData() {
        return errorLiveData;
    }

    @NonNull
    public LiveData<String> getCheckSummaryLiveData() {
        return checkSummaryLiveData;
    }

    @NonNull
    public LiveData<BulkUpdateState> getBulkUpdateLiveData() {
        return bulkUpdateLiveData;
    }

    public void postBulkUpdateState(@NonNull BulkUpdateState state) {
        bulkUpdateLiveData.postValue(state);
    }

    public void clearCheckSummary() {
        checkSummaryLiveData.postValue(null);
    }

    public void loadCachedDirectory() {
        String cachedJson = preferences.getCachedDirectoryJson();
        if (cachedJson != null) {
            try {
                cachedRemoteApps = DirectoryParser.parse(cachedJson);
            } catch (JSONException ignored) {
                cachedRemoteApps = Collections.emptyList();
            }
        }
        refreshStates();
    }

    public void fetchDirectoryAsync(boolean isManualUpdateCheck) {
        if (Boolean.TRUE.equals(loadingLiveData.getValue())) {
            return;
        }
        loadingLiveData.postValue(true);
        errorLiveData.postValue(null);

        networkExecutor.execute(() -> {
            FetchResult result = fetchDirectorySync(isManualUpdateCheck);
            loadingLiveData.postValue(false);
            if (result.success) {
                if (isManualUpdateCheck) {
                    int count = result.availableUpdates.size();
                    if (count == 0) {
                        checkSummaryLiveData.postValue("All applications are up to date");
                    } else if (count == 1) {
                        checkSummaryLiveData.postValue("1 application update available");
                    } else {
                        checkSummaryLiveData.postValue(count + " application updates available");
                    }
                }
            } else {
                errorLiveData.postValue(result.errorMessage);
            }
        });
    }

    @NonNull
    public FetchResult fetchDirectorySync(boolean clearPreviousError) {
        try {
            String rawJson = downloadStringWithRedirects(AppPreferences.DIRECTORY_URL);
            List<DirectoryApp> parsed = DirectoryParser.parse(rawJson);
            long now = System.currentTimeMillis();
            preferences.saveCachedDirectoryJson(rawJson, now);
            preferences.setLastCheckTimestamp(now);
            preferences.setLastCheckError(null);

            cachedRemoteApps = parsed;
            List<AppStateItem> combined = buildCombinedItems(parsed);
            appsLiveData.postValue(combined);
            if (clearPreviousError) {
                errorLiveData.postValue(null);
            }

            List<AppStateItem> updates = extractUpdates(combined);
            return new FetchResult(true, combined, updates, null);
        } catch (IOException e) {
            String msg = "Network error while checking updates: "
                    + (e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
            preferences.setLastCheckError(msg);
            refreshStates();
            return new FetchResult(false, getCurrentItemsSnapshot(), Collections.emptyList(), msg);
        } catch (JSONException e) {
            String msg = "Invalid directory JSON format: " + e.getMessage();
            preferences.setLastCheckError(msg);
            refreshStates();
            return new FetchResult(false, getCurrentItemsSnapshot(), Collections.emptyList(), msg);
        }
    }

    public void refreshStates() {
        List<AppStateItem> combined = buildCombinedItems(cachedRemoteApps);
        appsLiveData.postValue(combined);
    }

    @NonNull
    public List<AppStateItem> getCurrentItemsSnapshot() {
        List<AppStateItem> value = appsLiveData.getValue();
        if (value != null && !value.isEmpty()) {
            return value;
        }
        return buildCombinedItems(cachedRemoteApps);
    }

    @Nullable
    public AppStateItem findItemByEntryKey(@NonNull String entryKey) {
        for (AppStateItem item : getCurrentItemsSnapshot()) {
            if (item.directoryApp.entryKey.equals(entryKey)) {
                return item;
            }
        }
        return null;
    }

    @NonNull
    public List<AppStateItem> getAvailableUpdates() {
        return extractUpdates(getCurrentItemsSnapshot());
    }

    @NonNull
    public static List<AppStateItem> extractUpdates(@NonNull List<AppStateItem> items) {
        List<AppStateItem> updates = new ArrayList<>();
        for (AppStateItem item : items) {
            if (item.installStatus == AppInstallStatus.UPDATE_AVAILABLE) {
                updates.add(item);
            }
        }
        return updates;
    }

    @NonNull
    public static String computeUpdatesSignature(@NonNull List<AppStateItem> updates) {
        List<AppStateItem> sorted = new ArrayList<>(updates);
        sorted.sort(Comparator.comparing(a -> a.directoryApp.entryKey));
        StringBuilder sb = new StringBuilder();
        for (AppStateItem item : sorted) {
            sb.append(item.directoryApp.entryKey)
                    .append('|')
                    .append(item.directoryApp.latestVersionName)
                    .append('|')
                    .append(item.directoryApp.latestVersionCode)
                    .append(';');
        }
        return sb.toString();
    }

    @NonNull
    private List<AppStateItem> buildCombinedItems(@NonNull List<DirectoryApp> remoteApps) {
        Map<String, DownloadRecord> downloads = downloadDb.getAllDownloadsMap();
        List<AppStateItem> result = new ArrayList<>(remoteApps.size());

        for (DirectoryApp app : remoteApps) {
            String candidatePkg = app.packageName;
            if (candidatePkg == null || candidatePkg.isEmpty()) {
                candidatePkg = downloadDb.getDiscoveredPackage(app.entryKey);
            }

            InstalledAppInfo installed = packageHelper.queryInstalledInfo(candidatePkg, app.appName);
            String effectivePkg = installed.packageName != null ? installed.packageName : candidatePkg;
            AppInstallStatus installStatus = packageHelper.resolveInstallStatus(app, installed);
            boolean launchable = effectivePkg != null && installed.isInstalled && packageHelper.isLaunchable(effectivePkg);

            DownloadRecord record = downloads.get(app.entryKey);
            result.add(new AppStateItem(
                    app,
                    effectivePkg,
                    installed,
                    installStatus,
                    record != null ? record.copy() : null,
                    launchable
            ));
        }

        return result;
    }

    @NonNull
    private String downloadStringWithRedirects(@NonNull String urlString) throws IOException {
        String currentUrl = urlString;
        for (int redirect = 0; redirect < 10; redirect++) {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(currentUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(20000);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("User-Agent", "RSOSUpdater/1.0");
                conn.setRequestProperty("Accept", "application/json");
                conn.setRequestProperty("Cache-Control", "no-cache");

                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_TEMP
                        || code == HttpURLConnection.HTTP_MOVED_PERM
                        || code == HttpURLConnection.HTTP_SEE_OTHER
                        || code == 307
                        || code == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.isEmpty()) {
                        throw new IOException("Redirect without Location header (HTTP " + code + ")");
                    }
                    currentUrl = new URL(url, location).toExternalForm();
                    continue;
                }

                if (code != HttpURLConnection.HTTP_OK) {
                    throw new IOException("HTTP " + code + " " + conn.getResponseMessage());
                }

                try (InputStream is = conn.getInputStream();
                     ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = is.read(buffer)) != -1) {
                        baos.write(buffer, 0, read);
                    }
                    return new String(baos.toByteArray(), StandardCharsets.UTF_8);
                }
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }
        throw new IOException("Too many HTTP redirects");
    }
}
