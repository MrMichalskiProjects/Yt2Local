package MrMichalski.yt2local.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Process;
import android.util.Size;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.util.Async;

public final class CoverArtLoader {

    private static final ExecutorService THUMBNAILS = Executors.newFixedThreadPool(
            Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)), r -> {
                Thread t = new Thread(() -> {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                    r.run();
                }, "cover-thumb");
                t.setDaemon(true);
                return t;
            });

    private static final Map<String, Load> LOADS = new HashMap<>();

    private CoverArtLoader() {
    }

    @Nullable
    public static Bitmap decode(Context ctx, String folder, String file, int maxWidth,
                                int maxHeight) {
        return read(ctx, folder, file, maxWidth, maxHeight, false).bitmap;
    }

    static void loadThumbnail(ImageView view, String folder, String file,
                              @Nullable String version, int sizePx) {
        String key = CoverArtCache.key(folder, file, version, sizePx);
        detach(view);

        Bitmap cached = CoverArtCache.getThumbnail(key);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }

        view.setImageResource(R.drawable.ic_track_placeholder);
        if (CoverArtCache.isMissing(key)) return;

        Load load = LOADS.get(key);
        if (load != null) {
            attach(load, view);
            return;
        }

        load = new Load(view.getContext().getApplicationContext(), key, folder, file, sizePx);
        attach(load, view);
        LOADS.put(key, load);
        start(load);
    }

    static void detach(ImageView view) {
        Object tag = view.getTag(R.id.cover);
        view.setTag(R.id.cover, null);
        if (tag instanceof Load load) {
            load.views.remove(view);
            if (load.views.isEmpty()) {
                load.aborted = true;
            }
        }
    }

    private static void attach(Load load, ImageView view) {
        load.views.add(view);
        load.aborted = false;
        view.setTag(R.id.cover, load);
    }

    private static void start(Load load) {
        THUMBNAILS.execute(() -> {
            if (load.aborted) {
                Async.main(() -> finish(load, null, false));
                return;
            }

            Decoded decoded = read(load.ctx, load.folder, load.file,
                    load.sizePx, load.sizePx, true);
            if (decoded.bitmap != null) {
                decoded = Decoded.of(square(decoded.bitmap, load.sizePx));
            }
            Decoded result = decoded;
            Async.main(() -> finish(load, result, true));
        });
    }

    private static void finish(Load load, @Nullable Decoded decoded, boolean completed) {
        LOADS.remove(load.key);
        if (!completed) {
            if (load.views.isEmpty()) return;
            LOADS.put(load.key, load);
            load.aborted = false;
            start(load);
            return;
        }

        Bitmap thumbnail = decoded == null ? null : decoded.bitmap;
        if (thumbnail != null) {
            CoverArtCache.putThumbnail(load.key, thumbnail);
        } else if (decoded != null && decoded.noArtwork) {
            CoverArtCache.markMissing(load.key);
        }

        for (ImageView view : load.views) {
            if (view.getTag(R.id.cover) != load) continue;
            if (thumbnail != null) {
                view.setImageBitmap(thumbnail);
            } else {
                view.setImageResource(R.drawable.ic_track_placeholder);
            }
        }
        load.views.clear();
    }

    private static Decoded read(Context ctx, String folder, String file,
                                int maxWidth, int maxHeight, boolean cover) {
        Map<String, Uri> children = CoverArtCache.cachedChildren(folder);
        boolean fresh = children == null;
        if (children == null) children = CoverArtCache.refreshChildren(ctx, folder);

        Uri doc = children.get(file);
        if (doc != null) {
            Decoded decoded = readDocument(ctx, doc, maxWidth, maxHeight, cover);
            if (decoded.bitmap != null || decoded.noArtwork) return decoded;
        }

        if (fresh) return Decoded.error();

        Uri retried = CoverArtCache.refreshChildren(ctx, folder).get(file);
        if (retried == null || retried.equals(doc)) return Decoded.error();
        return readDocument(ctx, retried, maxWidth, maxHeight, cover);
    }

    private static Decoded readDocument(Context ctx, Uri doc, int maxWidth, int maxHeight,
                                        boolean cover) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(ctx, doc);
            byte[] art = retriever.getEmbeddedPicture();
            if (art == null || art.length == 0) return Decoded.none();

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(art, 0, art.length, bounds);

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sampleSize(bounds, maxWidth, maxHeight, cover);
            Bitmap bitmap = BitmapFactory.decodeByteArray(art, 0, art.length, options);
            return bitmap == null ? Decoded.error() : Decoded.of(bitmap);
        } catch (Exception e) {
            return Decoded.error();
        } finally {
            try {
                retriever.release();
            } catch (IOException ignored) {
            }
        }
    }

    private static Bitmap square(Bitmap source, int size) {
        int side = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - side) / 2;
        int y = (source.getHeight() - side) / 2;
        Bitmap cropped = Bitmap.createBitmap(source, x, y, side, side);
        return Bitmap.createScaledBitmap(cropped, size, size, true);
    }

    private static int sampleSize(BitmapFactory.Options bounds, int maxWidth, int maxHeight,
                                  boolean cover) {
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return 1;

        Size target = cover
                ? coverSize(bounds.outWidth, bounds.outHeight, maxWidth, maxHeight)
                : fitSize(bounds.outWidth, bounds.outHeight, maxWidth, maxHeight);

        int size = 1;
        while ((bounds.outWidth / (size * 2)) >= target.getWidth()
                && (bounds.outHeight / (size * 2)) >= target.getHeight()) {
            size *= 2;
        }
        return size;
    }

    public static Size fitSize(int width, int height, int maxWidth, int maxHeight) {
        float scale = Math.min((float) maxWidth / width, (float) maxHeight / height);
        return new Size(
                Math.max(1, Math.round(width * scale)),
                Math.max(1, Math.round(height * scale)));
    }

    private static Size coverSize(int width, int height, int maxWidth, int maxHeight) {
        float scale = Math.max((float) maxWidth / width, (float) maxHeight / height);
        return new Size(
                Math.max(1, Math.round(width * scale)),
                Math.max(1, Math.round(height * scale)));
    }

    private static final class Load {
        final Context ctx;
        final String key;
        final String folder;
        final String file;
        final int sizePx;
        final List<ImageView> views = new ArrayList<>();
        volatile boolean aborted;

        Load(Context ctx, String key, String folder, String file, int sizePx) {
            this.ctx = ctx;
            this.key = key;
            this.folder = folder;
            this.file = file;
            this.sizePx = sizePx;
        }
    }

    private static final class Decoded {
        @Nullable final Bitmap bitmap;
        final boolean noArtwork;

        private Decoded(@Nullable Bitmap bitmap, boolean noArtwork) {
            this.bitmap = bitmap;
            this.noArtwork = noArtwork;
        }

        static Decoded of(Bitmap bitmap) {
            return new Decoded(bitmap, false);
        }

        static Decoded none() {
            return new Decoded(null, true);
        }

        static Decoded error() {
            return new Decoded(null, false);
        }
    }
}
