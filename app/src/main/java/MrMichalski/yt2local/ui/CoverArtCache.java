package MrMichalski.yt2local.ui;

import android.graphics.Bitmap;
import android.util.LruCache;

import androidx.annotation.Nullable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class CoverArtCache {

    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(16 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };

    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();

    private CoverArtCache() {
    }

    static String key(String folderUri, String file, int boxWidth) {
        return folderUri + "|" + file + "|" + boxWidth;
    }

    @Nullable
    static Bitmap get(String key) {
        return CACHE.get(key);
    }

    static void put(String key, Bitmap bitmap) {
        CACHE.put(key, bitmap);
    }

    static boolean beginLoad(String key) {
        return LOADING.add(key);
    }

    static void endLoad(String key) {
        LOADING.remove(key);
    }

    static void clear() {
        CACHE.evictAll();
    }
}
