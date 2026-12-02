package com.rsos.rsosupdater.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.rsos.rsosupdater.model.DirectoryApp;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class DirectoryParser {

    private DirectoryParser() {
    }

    @NonNull
    public static List<DirectoryApp> parse(@NonNull String rawJson) throws JSONException {
        String trimmed = rawJson.trim();
        if (trimmed.isEmpty()) {
            throw new JSONException("Empty directory JSON");
        }

        JSONArray array;
        if (trimmed.startsWith("[")) {
            array = new JSONArray(trimmed);
        } else if (trimmed.startsWith("{")) {
            JSONObject root = new JSONObject(trimmed);
            array = optArray(root, "apps", "applications", "directory", "data", "items");
            if (array == null) {
                throw new JSONException("Directory JSON object missing applications array");
            }
        } else {
            throw new JSONException("Invalid JSON format for directory");
        }

        List<DirectoryApp> result = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.optJSONObject(i);
            if (obj == null) continue;

            String appName = optNonEmpty(obj, "app_name", "name", "appName", "title");
            String packageName = optNonEmpty(obj, "package_name", "packageName", "package", "pkg", "application_id");
            String url = optNonEmpty(obj, "url", "apk_url", "apkUrl", "download_url", "downloadUrl");
            if (appName == null || packageName == null || url == null) {
                continue;
            }

            String latestVersion = optNonEmpty(obj, "latest_version", "version_name", "versionName", "version");
            if (latestVersion == null) {
                latestVersion = "0.0.0";
            }
            long versionCode = optLong(obj, -1L,
                    "latest_version_code", "latestVersionCode", "version_code", "versionCode");
            String releaseDate = optNonEmpty(obj, "release_date", "releaseDate", "updated_at");
            if (releaseDate == null) {
                releaseDate = "";
            }

            String description = optNonEmpty(obj, "description", "desc", "summary");
            if (description == null) {
                description = releaseDate.isEmpty()
                        ? "RSOS Application Package"
                        : "RSOS Application Package • Released " + releaseDate;
            }

            String iconUrl = optNonEmpty(obj, "icon_url", "iconUrl", "icon");
            Boolean declaredSystem = parseSystemFlag(obj);
            String category = optNonEmpty(obj, "category", "group", "tag");
            if (category == null) {
                category = Boolean.TRUE.equals(declaredSystem) ? "System" : "General";
            }

            long sizeBytes = optLong(obj, -1L, "size", "file_size", "fileSize", "size_bytes");
            String sha256 = optNonEmpty(obj, "sha256", "checksum", "hash");

            result.add(new DirectoryApp(
                    packageName,
                    appName,
                    latestVersion,
                    versionCode,
                    releaseDate,
                    url,
                    description,
                    iconUrl,
                    category,
                    declaredSystem,
                    sizeBytes,
                    sha256
            ));
        }

        return result;
    }

    @Nullable
    private static JSONArray optArray(@NonNull JSONObject root, @NonNull String... keys) {
        for (String key : keys) {
            JSONArray arr = root.optJSONArray(key);
            if (arr != null) return arr;
        }
        return null;
    }

    @Nullable
    private static String optNonEmpty(@NonNull JSONObject obj, @NonNull String... keys) {
        for (String key : keys) {
            if (obj.has(key) && !obj.isNull(key)) {
                String val = obj.optString(key, "").trim();
                if (!val.isEmpty() && !"null".equalsIgnoreCase(val)) {
                    return val;
                }
            }
        }
        return null;
    }

    private static long optLong(@NonNull JSONObject obj, long defaultVal, @NonNull String... keys) {
        for (String key : keys) {
            if (obj.has(key) && !obj.isNull(key)) {
                long val = obj.optLong(key, defaultVal);
                if (val != defaultVal) return val;
            }
        }
        return defaultVal;
    }

    @Nullable
    private static Boolean parseSystemFlag(@NonNull JSONObject obj) {
        if (obj.has("is_system") && !obj.isNull("is_system")) {
            return obj.optBoolean("is_system");
        }
        if (obj.has("isSystem") && !obj.isNull("isSystem")) {
            return obj.optBoolean("isSystem");
        }
        if (obj.has("system") && !obj.isNull("system")) {
            return obj.optBoolean("system");
        }
        String type = optNonEmpty(obj, "app_type", "appType", "type");
        if (type != null) {
            String lower = type.toLowerCase(Locale.ROOT);
            if (lower.contains("system")) return Boolean.TRUE;
            if (lower.contains("user")) return Boolean.FALSE;
        }
        return null;
    }
}
