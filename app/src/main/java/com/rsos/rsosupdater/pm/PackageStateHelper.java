package com.rsos.rsosupdater.pm;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.rsos.rsosupdater.model.AppInstallStatus;
import com.rsos.rsosupdater.model.DirectoryApp;
import com.rsos.rsosupdater.model.InstalledAppInfo;

import java.util.List;
import java.util.Locale;

public class PackageStateHelper {
    private final Context context;
    private final PackageManager pm;

    public PackageStateHelper(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.pm = this.context.getPackageManager();
    }

    public boolean isPackageVisibilityRestricted() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return false;
        }
        int permResult = pm.checkPermission(Manifest.permission.QUERY_ALL_PACKAGES, context.getPackageName());
        if (permResult == PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        try {
            List<ApplicationInfo> apps = getInstalledApplicationsCompat();
            // On any Android device, QUERY_ALL_PACKAGES allows seeing system packages (> 2).
            return apps.size() <= 1;
        } catch (SecurityException e) {
            return true;
        }
    }

    @NonNull
    public InstalledAppInfo queryInstalledInfo(
            @Nullable String packageName,
            @NonNull String fallbackAppName
    ) {
        if (packageName != null && !packageName.trim().isEmpty()) {
            String trimmedPkg = packageName.trim();
            try {
                PackageInfo info = getPackageInfoCompat(trimmedPkg, 0);
                return toInstalledAppInfo(info);
            } catch (PackageManager.NameNotFoundException e) {
                if (isPackageVisibilityRestricted()) {
                    return InstalledAppInfo.restricted(trimmedPkg);
                }
                return InstalledAppInfo.notInstalled(trimmedPkg);
            } catch (SecurityException e) {
                return InstalledAppInfo.restricted(trimmedPkg);
            }
        }

        // If directory omitted package_name, attempt best-effort match by installed app label.
        if (isPackageVisibilityRestricted()) {
            return InstalledAppInfo.restricted(null);
        }
        String targetNorm = normalizeName(fallbackAppName);
        if (!targetNorm.isEmpty()) {
            try {
                List<PackageInfo> packages = getInstalledPackagesCompat();
                for (PackageInfo pkgInfo : packages) {
                    if (pkgInfo.packageName.equals(context.getPackageName())) {
                        continue;
                    }
                    ApplicationInfo ai = pkgInfo.applicationInfo;
                    if (ai == null) continue;
                    CharSequence labelCs = pm.getApplicationLabel(ai);
                    String label = labelCs != null ? labelCs.toString() : "";
                    if (normalizeName(label).equals(targetNorm)) {
                        return toInstalledAppInfo(pkgInfo);
                    }
                }
            } catch (SecurityException e) {
                return InstalledAppInfo.restricted(null);
            }
        }
        return InstalledAppInfo.notInstalled(null);
    }

    @NonNull
    public AppInstallStatus resolveInstallStatus(
            @NonNull DirectoryApp remote,
            @NonNull InstalledAppInfo installed
    ) {
        if (installed.visibilityRestricted) {
            return AppInstallStatus.VISIBILITY_RESTRICTED;
        }
        if (!installed.isInstalled) {
            return AppInstallStatus.NOT_INSTALLED;
        }
        if (remote.latestVersionCode > 0 && installed.longVersionCode > 0) {
            int cmp = Long.compare(installed.longVersionCode, remote.latestVersionCode);
            if (cmp < 0) return AppInstallStatus.UPDATE_AVAILABLE;
            if (cmp > 0) return AppInstallStatus.NEWER_INSTALLED;
            return AppInstallStatus.INSTALLED_UP_TO_DATE;
        }
        int cmp = compareVersionStrings(installed.versionName, remote.latestVersionName);
        if (cmp < 0) return AppInstallStatus.UPDATE_AVAILABLE;
        if (cmp > 0) return AppInstallStatus.NEWER_INSTALLED;
        return AppInstallStatus.INSTALLED_UP_TO_DATE;
    }

    public boolean isLaunchable(@Nullable String packageName) {
        if (packageName == null || packageName.isEmpty()) return false;
        Intent launch = pm.getLaunchIntentForPackage(packageName);
        return launch != null;
    }

    @Nullable
    public Intent getLaunchIntent(@Nullable String packageName) {
        if (packageName == null || packageName.isEmpty()) return null;
        return pm.getLaunchIntentForPackage(packageName);
    }

    public boolean hasSilentInstallPrivilege() {
        return context.checkSelfPermission("android.permission.INSTALL_PACKAGES")
                == PackageManager.PERMISSION_GRANTED;
    }

    public boolean canRequestPackageInstalls() {
        return pm.canRequestPackageInstalls();
    }

    @NonNull
    private InstalledAppInfo toInstalledAppInfo(@NonNull PackageInfo info) {
        ApplicationInfo ai = info.applicationInfo;
        int flags = ai != null ? ai.flags : 0;
        boolean isSystem = (flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        boolean isUpdatedSystem = (flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
        String label = ai != null ? String.valueOf(pm.getApplicationLabel(ai)) : info.packageName;
        return new InstalledAppInfo(
                true,
                false,
                info.packageName,
                info.versionName,
                info.getLongVersionCode(),
                isSystem,
                isUpdatedSystem,
                label,
                flags
        );
    }

    @SuppressWarnings("deprecation")
    @NonNull
    private PackageInfo getPackageInfoCompat(@NonNull String packageName, int flags)
            throws PackageManager.NameNotFoundException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags));
        }
        return pm.getPackageInfo(packageName, flags);
    }

    @SuppressWarnings("deprecation")
    @NonNull
    private List<ApplicationInfo> getInstalledApplicationsCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0));
        }
        return pm.getInstalledApplications(0);
    }

    @SuppressWarnings("deprecation")
    @NonNull
    private List<PackageInfo> getInstalledPackagesCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0));
        }
        return pm.getInstalledPackages(0);
    }

    @NonNull
    private static String normalizeName(@Nullable String name) {
        if (name == null) return "";
        return name.toLowerCase(Locale.ROOT).replaceAll("[_\\-\\s]+", "");
    }

    public static int compareVersionStrings(@Nullable String installedVer, @Nullable String remoteVer) {
        String v1 = stripBuildMetadata(installedVer);
        String v2 = stripBuildMetadata(remoteVer);
        if (v1.isEmpty() && v2.isEmpty()) return 0;
        if (v1.isEmpty()) return -1;
        if (v2.isEmpty()) return 1;

        String[] p1 = v1.split("[._\\-]");
        String[] p2 = v2.split("[._\\-]");
        int len = Math.max(p1.length, p2.length);
        for (int i = 0; i < len; i++) {
            String s1 = i < p1.length ? p1[i] : "0";
            String s2 = i < p2.length ? p2[i] : "0";
            Long n1 = tryParseLong(s1);
            Long n2 = tryParseLong(s2);
            if (n1 != null && n2 != null) {
                int cmp = Long.compare(n1, n2);
                if (cmp != 0) return cmp;
            } else {
                int cmp = s1.compareToIgnoreCase(s2);
                if (cmp != 0) return cmp;
            }
        }
        return 0;
    }

    @NonNull
    private static String stripBuildMetadata(@Nullable String version) {
        if (version == null) return "";
        String trimmed = version.trim();
        if (trimmed.startsWith("v") || trimmed.startsWith("V")) {
            trimmed = trimmed.substring(1);
        }
        int plusIndex = trimmed.indexOf('+');
        if (plusIndex >= 0) {
            trimmed = trimmed.substring(0, plusIndex);
        }
        return trimmed;
    }

    @Nullable
    private static Long tryParseLong(@NonNull String value) {
        if (value.isEmpty()) return null;
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) return null;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
