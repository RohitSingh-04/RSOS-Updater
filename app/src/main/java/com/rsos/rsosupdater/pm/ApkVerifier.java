package com.rsos.rsosupdater.pm;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.rsos.rsosupdater.model.DirectoryApp;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class ApkVerifier {

    public static class VerificationResult {
        public final boolean valid;
        @Nullable
        public final String packageName;
        public final long versionCode;
        @Nullable
        public final String versionName;
        @Nullable
        public final String errorMessage;

        private VerificationResult(
                boolean valid,
                @Nullable String packageName,
                long versionCode,
                @Nullable String versionName,
                @Nullable String errorMessage
        ) {
            this.valid = valid;
            this.packageName = packageName;
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.errorMessage = errorMessage;
        }

        @NonNull
        public static VerificationResult ok(
                @NonNull String packageName,
                long versionCode,
                @Nullable String versionName
        ) {
            return new VerificationResult(true, packageName, versionCode, versionName, null);
        }

        @NonNull
        public static VerificationResult fail(@NonNull String message) {
            return new VerificationResult(false, null, -1L, null, message);
        }
    }

    private final PackageManager pm;

    public ApkVerifier(@NonNull Context context) {
        this.pm = context.getApplicationContext().getPackageManager();
    }

    @NonNull
    public VerificationResult verify(
            @NonNull File apkFile,
            @NonNull DirectoryApp directoryApp
    ) {
        if (!apkFile.exists() || !apkFile.isFile() || apkFile.length() <= 0L) {
            return VerificationResult.fail("APK file is missing or empty.");
        }

        // Optional SHA-256 verification if provided by directory metadata
        if (directoryApp.sha256 != null && !directoryApp.sha256.trim().isEmpty()) {
            String expected = directoryApp.sha256.trim().toLowerCase(Locale.ROOT);
            String actual = computeSha256(apkFile);
            if (actual == null || !actual.equals(expected)) {
                return VerificationResult.fail("APK checksum mismatch. File may be corrupted or tampered.");
            }
        }

        PackageInfo apkInfo = getArchivePackageInfo(apkFile);
        if (apkInfo == null || apkInfo.applicationInfo == null || apkInfo.packageName == null) {
            return VerificationResult.fail("Corrupt or invalid APK archive.");
        }

        String apkPkg = apkInfo.packageName;
        long apkVersionCode = apkInfo.getLongVersionCode();
        String apkVersionName = apkInfo.versionName;

        // Verify package name against directory metadata when present
        if (directoryApp.packageName != null && !directoryApp.packageName.trim().isEmpty()) {
            String expectedPkg = directoryApp.packageName.trim();
            if (!expectedPkg.equals(apkPkg)) {
                return VerificationResult.fail(
                        "Package name mismatch: expected " + expectedPkg + ", got " + apkPkg
                );
            }
        }

        // Verify version code against directory metadata when present
        if (directoryApp.latestVersionCode > 0 && apkVersionCode != directoryApp.latestVersionCode) {
            return VerificationResult.fail(
                    "Version code mismatch: expected " + directoryApp.latestVersionCode
                            + ", got " + apkVersionCode
            );
        }

        // Verify APK has valid signing certificates
        SigningInfo apkSigningInfo = apkInfo.signingInfo;
        if (apkSigningInfo == null) {
            return VerificationResult.fail("APK has no signing certificate information.");
        }
        Signature[] apkSigners = apkSigningInfo.getApkContentsSigners();
        if (apkSigners == null || apkSigners.length == 0) {
            return VerificationResult.fail("APK is unsigned.");
        }

        // Check against currently installed application (if installed)
        PackageInfo installedInfo = queryInstalledWithSignatures(apkPkg);
        if (installedInfo != null) {
            long installedVersionCode = installedInfo.getLongVersionCode();
            if (apkVersionCode < installedVersionCode) {
                return VerificationResult.fail(
                        "Downgrade rejected: APK version code (" + apkVersionCode
                                + ") is lower than installed (" + installedVersionCode + ")."
                );
            }
            if (apkVersionCode == installedVersionCode
                    && PackageStateHelper.compareVersionStrings(apkVersionName, installedInfo.versionName) < 0) {
                return VerificationResult.fail("Downgrade rejected: APK version is older than installed.");
            }

            SigningInfo installedSigning = installedInfo.signingInfo;
            if (installedSigning == null) {
                return VerificationResult.fail("Unable to verify installed app signing certificate.");
            }
            if (!areSignaturesCompatible(installedSigning, apkSigningInfo)) {
                return VerificationResult.fail(
                        "Signing certificate mismatch with installed application (" + apkPkg + ")."
                );
            }
        }

        return VerificationResult.ok(apkPkg, apkVersionCode, apkVersionName);
    }

    private boolean areSignaturesCompatible(
            @NonNull SigningInfo installed,
            @NonNull SigningInfo candidate
    ) {
        Signature[] installedCurrent = installed.getApkContentsSigners();
        Signature[] candidateCurrent = candidate.getApkContentsSigners();
        if (installedCurrent == null || installedCurrent.length == 0
                || candidateCurrent == null || candidateCurrent.length == 0) {
            return false;
        }

        Set<String> installedSet = toDigestSet(installedCurrent);
        Set<String> candidateSet = toDigestSet(candidateCurrent);

        // Exact signer match (single or multi-signer)
        if (installedSet.equals(candidateSet)) {
            return true;
        }

        // Signing certificate rotation lineage check:
        // If candidate APK rotated its key, its signingCertificateHistory includes the lineage
        // proving the installed signer authorized the new signing certificate.
        if (candidate.hasPastSigningCertificates() && installedCurrent.length == 1) {
            Signature[] candidateHistory = candidate.getSigningCertificateHistory();
            if (candidateHistory != null && candidateHistory.length > 0) {
                String installedDigest = digestSignature(installedCurrent[0]);
                Set<String> candidateHistorySet = toDigestSet(candidateHistory);
                if (candidateHistorySet.contains(installedDigest)) {
                    // Verify lineage consistency if installed app also had history
                    if (installed.hasPastSigningCertificates()) {
                        Signature[] installedHistory = installed.getSigningCertificateHistory();
                        if (installedHistory != null && installedHistory.length > 0) {
                            Set<String> installedHistSet = toDigestSet(installedHistory);
                            return candidateHistorySet.containsAll(installedHistSet);
                        }
                    }
                    return true;
                }
            }
        }

        return false;
    }

    @NonNull
    private Set<String> toDigestSet(@NonNull Signature[] signatures) {
        Set<String> set = new HashSet<>();
        for (Signature sig : signatures) {
            set.add(digestSignature(sig));
        }
        return set;
    }

    @NonNull
    private String digestSignature(@NonNull Signature signature) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(signature.toByteArray());
            return bytesToHex(digest);
        } catch (NoSuchAlgorithmException e) {
            return signature.toCharsString();
        }
    }

    @SuppressWarnings("deprecation")
    @Nullable
    private PackageInfo getArchivePackageInfo(@NonNull File apkFile) {
        int flags = PackageManager.GET_SIGNING_CERTIFICATES;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return pm.getPackageArchiveInfo(
                    apkFile.getAbsolutePath(),
                    PackageManager.PackageInfoFlags.of(flags)
            );
        }
        return pm.getPackageArchiveInfo(apkFile.getAbsolutePath(), flags);
    }

    @SuppressWarnings("deprecation")
    @Nullable
    private PackageInfo queryInstalledWithSignatures(@NonNull String packageName) {
        int flags = PackageManager.GET_SIGNING_CERTIFICATES;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags));
            }
            return pm.getPackageInfo(packageName, flags);
        } catch (PackageManager.NameNotFoundException | SecurityException e) {
            return null;
        }
    }

    @Nullable
    private static String computeSha256(@NonNull File file) {
        try (FileInputStream fis = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[16384];
            int read;
            while ((read = fis.read(buffer)) != -1) {
                md.update(buffer, 0, read);
            }
            return bytesToHex(md.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            return null;
        }
    }

    @NonNull
    private static String bytesToHex(@NonNull byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        }
        return sb.toString();
    }
}
