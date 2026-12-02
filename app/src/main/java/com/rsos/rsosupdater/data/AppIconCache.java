package com.rsos.rsosupdater.data;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.rsos.rsosupdater.R;
import com.rsos.rsosupdater.model.AppStateItem;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppIconCache {

    private final LruCache<String, Bitmap> memoryCache;
    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public AppIconCache() {
        this.memoryCache = new LruCache<String, Bitmap>(64) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return 1;
            }
        };
    }

    public void loadIcon(@NonNull AppStateItem item, @NonNull ImageView imageView) {
        String iconUrl = item.directoryApp.iconUrl;
        if (iconUrl == null || iconUrl.trim().isEmpty()) {
            imageView.setTag(null);
            imageView.setImageResource(R.drawable.ic_app_placeholder);
            return;
        }

        String resolvedUrl = normalizeIconUrl(iconUrl.trim());
        String key = item.directoryApp.packageName + ":" + resolvedUrl;
        imageView.setTag(key);

        Bitmap cached = memoryCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            imageView.setImageBitmap(cached);
            return;
        }

        imageView.setImageResource(R.drawable.ic_app_placeholder);

        executor.execute(() -> {
            Bitmap loaded = downloadBitmap(resolvedUrl);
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

    @NonNull
    static String normalizeIconUrl(@NonNull String url) {
        // Convert GitHub web blob URLs (https://github.com/owner/repo/blob/branch/path)
        // to raw content URLs so BitmapFactory receives image bytes instead of HTML.
        final String prefix = "https://github.com/";
        if (url.startsWith(prefix)) {
            int blobIdx = url.indexOf("/blob/", prefix.length());
            if (blobIdx > prefix.length()) {
                String ownerRepo = url.substring(prefix.length(), blobIdx);
                String rest = url.substring(blobIdx + "/blob/".length());
                return "https://raw.githubusercontent.com/" + ownerRepo + "/" + rest;
            }
        }
        return url;
    }

    @Nullable
    private Bitmap downloadBitmap(@NonNull String urlStr) {
        String currentUrl = urlStr;
        for (int redirect = 0; redirect < 5; redirect++) {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(currentUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("User-Agent", "RSOSUpdater/1.0");
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_TEMP
                        || code == HttpURLConnection.HTTP_MOVED_PERM
                        || code == HttpURLConnection.HTTP_SEE_OTHER
                        || code == 307
                        || code == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.isEmpty()) {
                        return null;
                    }
                    currentUrl = new URL(url, location).toExternalForm();
                    continue;
                }
                if (code == HttpURLConnection.HTTP_OK) {
                    try (InputStream is = conn.getInputStream()) {
                        return BitmapFactory.decodeStream(is);
                    }
                }
                return null;
            } catch (IOException ignored) {
                return null;
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return null;
    }
}
