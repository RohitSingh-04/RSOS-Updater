package com.rsos.rsosupdater.data;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.rsos.rsosupdater.R;
import com.rsos.rsosupdater.model.AppStateItem;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppIconCache {

    private final Context context;
    private final PackageManager pm;
    private final LruCache<String, Bitmap> memoryCache;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public AppIconCache(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.pm = this.context.getPackageManager();
        this.memoryCache = new LruCache<String, Bitmap>(64) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return 1;
            }
        };
    }

    public void loadIcon(@NonNull AppStateItem item, @NonNull ImageView imageView) {
        String key = item.directoryApp.entryKey + ":" + (item.effectivePackageName != null ? item.effectivePackageName : "");
        imageView.setTag(key);

        Bitmap cached = memoryCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            imageView.setImageBitmap(cached);
            return;
        }

        imageView.setImageResource(R.drawable.ic_app_placeholder);

        executor.execute(() -> {
            Bitmap loaded = resolveBitmap(item);
            if (loaded != null) {
                memoryCache.put(key, loaded);
                mainHandler.post(() -> {
                    if (key.equals(imageView.getTag())) {
                        imageView.setImageBitmap(loaded);
                    }
                });
            }
        });
    }

    public void invalidate(@NonNull String entryKey) {
        for (String k : memoryCache.snapshot().keySet()) {
            if (k.startsWith(entryKey + ":")) {
                memoryCache.remove(k);
            }
        }
    }

    @Nullable
    private Bitmap resolveBitmap(@NonNull AppStateItem item) {
        // 1. Installed app icon via PackageManager
        if (item.installedInfo.isInstalled && item.effectivePackageName != null) {
            try {
                Drawable d = pm.getApplicationIcon(item.effectivePackageName);
                Bitmap bmp = drawableToBitmap(d);
                if (bmp != null) return bmp;
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }

        // 2. Downloaded APK archive icon
        if (item.downloadRecord != null) {
            File apkFile = new File(item.downloadRecord.filePath);
            if (apkFile.exists() && apkFile.length() > 0L) {
                PackageInfo pkgInfo = getArchiveInfo(apkFile);
                if (pkgInfo != null && pkgInfo.applicationInfo != null) {
                    pkgInfo.applicationInfo.sourceDir = apkFile.getAbsolutePath();
                    pkgInfo.applicationInfo.publicSourceDir = apkFile.getAbsolutePath();
                    Drawable d = pm.getApplicationIcon(pkgInfo.applicationInfo);
                    Bitmap bmp = drawableToBitmap(d);
                    if (bmp != null) return bmp;
                }
            }
        }

        // 3. Remote icon_url if provided in app.json
        if (item.directoryApp.iconUrl != null && !item.directoryApp.iconUrl.isEmpty()) {
            Bitmap bmp = downloadBitmap(item.directoryApp.iconUrl);
            if (bmp != null) return bmp;
        }

        return null;
    }

    @SuppressWarnings("deprecation")
    @Nullable
    private PackageInfo getArchiveInfo(@NonNull File apkFile) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return pm.getPackageArchiveInfo(apkFile.getAbsolutePath(), PackageManager.PackageInfoFlags.of(0));
        }
        return pm.getPackageArchiveInfo(apkFile.getAbsolutePath(), 0);
    }

    @Nullable
    private Bitmap downloadBitmap(@NonNull String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setInstanceFollowRedirects(true);
            if (conn.getResponseCode() == HttpURLConnection.HTTP_OK) {
                try (InputStream is = conn.getInputStream()) {
                    return BitmapFactory.decodeStream(is);
                }
            }
        } catch (IOException ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    @Nullable
    private Bitmap drawableToBitmap(@Nullable Drawable drawable) {
        if (drawable == null) return null;
        if (drawable instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) drawable).getBitmap();
            if (b != null) return b;
        }
        int w = Math.max(1, drawable.getIntrinsicWidth());
        int h = Math.max(1, drawable.getIntrinsicHeight());
        if (w == 1 && h == 1) {
            w = 128;
            h = 128;
        }
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        drawable.draw(canvas);
        return bitmap;
    }
}
