package MrMichalski.yt2local.ui;

import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.net.Uri;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import MrMichalski.yt2local.store.Saf;

public final class CoverArtCache {

    private static final int MIN_THUMBNAILS_KB = 4 * 1024;

    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(16 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };

    private static final LruCache<String, Bitmap> THUMBNAILS = new LruCache<>(MIN_THUMBNAILS_KB) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };

    private static final Map<String, Map<String, Uri>> FOLDERS = new ConcurrentHashMap<>();

    private static final Map<String, Integer> VERSIONS = new ConcurrentHashMap<>();

    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
    private static final Set<String> MISSING = ConcurrentHashMap.newKeySet();

    private static boolean trimCallbackRegistered;

    private CoverArtCache() {
    }

    static void sizeThumbnailsFor(Context ctx, int tracks, int sizePx) {
        long needKb = (long) tracks * sizePx * sizePx * 4 / 1024 * 5 / 4;
        long capKb = Runtime.getRuntime().maxMemory() / 1024 / 4;
        int budgetKb = (int) Math.max(MIN_THUMBNAILS_KB, Math.min(needKb, capKb));
        THUMBNAILS.resize(budgetKb);
        registerTrimCallback(ctx);
    }

    private static void registerTrimCallback(Context ctx) {
        if (trimCallbackRegistered) return;
        trimCallbackRegistered = true;
        ctx.getApplicationContext().registerComponentCallbacks(new ComponentCallbacks2() {
            @Override
            public void onTrimMemory(int level) {
                if (level >= TRIM_MEMORY_BACKGROUND) {
                    THUMBNAILS.evictAll();
                } else if (level >= TRIM_MEMORY_UI_HIDDEN) {
                    THUMBNAILS.trimToSize(MIN_THUMBNAILS_KB);
                }
            }

            @Override
            public void onLowMemory() {
                THUMBNAILS.evictAll();
            }

            @Override
            public void onConfigurationChanged(@NonNull Configuration newConfig) {
            }
        });
    }

    public static String key(String folderUri, String file, @Nullable String version,
                             int boxWidth) {
        int edit = VERSIONS.getOrDefault(fileKey(folderUri, file), 0);
        return folderUri + "|" + file + "|" + (version == null ? "" : version)
                + "|" + edit + "|" + boxWidth;
    }

    public static void invalidateFile(String folderUri, String file) {
        VERSIONS.merge(fileKey(folderUri, file), 1, Integer::sum);
    }

    private static String fileKey(String folderUri, String file) {
        return folderUri + "|" + file;
    }

    @Nullable
    public static Bitmap get(String key) {
        return CACHE.get(key);
    }

    public static void put(String key, Bitmap bitmap) {
        CACHE.put(key, bitmap);
    }

    @Nullable
    static Bitmap getThumbnail(String key) {
        return THUMBNAILS.get(key);
    }

    static void putThumbnail(String key, Bitmap bitmap) {
        THUMBNAILS.put(key, bitmap);
    }

    @Nullable
    static Map<String, Uri> cachedChildren(String folderUri) {
        return FOLDERS.get(folderUri);
    }

    static Map<String, Uri> refreshChildren(Context ctx, String folderUri) {
        Map<String, Uri> children = Saf.listChildren(ctx, Uri.parse(folderUri));
        FOLDERS.put(folderUri, children);
        return children;
    }

    public static boolean beginLoad(String key) {
        return LOADING.add(key);
    }

    public static void endLoad(String key) {
        LOADING.remove(key);
    }

    static void markMissing(String key) {
        MISSING.add(key);
    }

    static boolean isMissing(String key) {
        return MISSING.contains(key);
    }
}
