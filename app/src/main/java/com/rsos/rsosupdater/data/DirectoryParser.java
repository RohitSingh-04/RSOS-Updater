package com.rsos.rsosupdater.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.rsos.rsosupdater.model.DirectoryApp;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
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
            String url = optNonEmpty(obj, "url", "apk_url", "apkUrl", "download_url", "downloadUrl");
            if (appName == null || url == null) {
                continue;
            }

            String packageName = optNonEmpty(obj, "package_name", "packageName", "package", "pkg", "application_id");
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

            String entryKey = buildEntryKey(packageName, appName, url);

            result.add(new DirectoryApp(
                    entryKey,
                    appName,
                    packageName,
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

    @NonNull
    private static String buildEntryKey(
            @Nullable String packageName,
            @NonNull String appName,
            @NonNull String url
    ) {
        if (packageName != null && !packageName.isEmpty()) {
            return packageName;
        }
        String normName = appName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
        return "app_" + normName + "_" + shortHash(url);
    }

    @NonNull
    private static String shortHash(@NonNull String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6 && i < hash.length; i++) {
                sb.append(String.format(Locale.ROOT, "%02x", hash[i] & 0xff));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(input.hashCode());
        }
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
