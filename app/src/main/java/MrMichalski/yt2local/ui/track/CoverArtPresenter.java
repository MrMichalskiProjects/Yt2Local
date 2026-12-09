package MrMichalski.yt2local.ui.track;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Size;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.ui.CoverArtCache;
import MrMichalski.yt2local.ui.CoverArtLoader;
import MrMichalski.yt2local.util.Async;

final class CoverArtPresenter {

    private static final int MAX_HEIGHT_DP = 280;

    private final Context appContext;
    private final View content;
    private final View card;
    private final ImageView image;

    @Nullable private String wantedFile;
    @Nullable private String displayedFile;
    private boolean fitPending;
    private boolean released;

    CoverArtPresenter(View content, View card, ImageView image) {
        this.appContext = content.getContext().getApplicationContext();
        this.content = content;
        this.card = card;
        this.image = image;
    }

    void show(Playlist playlist, Track track) {
        wantedFile = track.file;
        if (track.file == null) {
            showPlaceholder();
            prefetchNeighbors(playlist, track);
            return;
        }

        String file = track.file;
        if (!file.equals(displayedFile)) showPlaceholder();

        Size box = box();
        String key = CoverArtCache.key(playlist.folderUri, file, track.downloadedAt,
                box.getWidth());
        Bitmap cached = CoverArtCache.get(key);
        if (cached != null) {
            showCover(file, cached);
            prefetchNeighbors(playlist, track);
            return;
        }
        if (!CoverArtCache.beginLoad(key)) {
            prefetchNeighbors(playlist, track);
            return;
        }
        load(playlist.folderUri, file, box, key, () -> prefetchNeighbors(playlist, track));
    }

    void release() {
        released = true;
    }

    private void prefetchNeighbors(Playlist playlist, Track track) {
        Track previous;
        Track next;
        synchronized (playlist) {
            previous = playlist.neighbor(track, -1);
            next = playlist.neighbor(track, 1);
        }
        prefetch(playlist, previous);
        prefetch(playlist, next);
    }

    private void prefetch(Playlist playlist, @Nullable Track track) {
        if (track == null || track.file == null) return;
        Size box = box();
        String key = CoverArtCache.key(playlist.folderUri, track.file, track.downloadedAt,
                box.getWidth());
        if (CoverArtCache.get(key) != null || !CoverArtCache.beginLoad(key)) return;
        load(playlist.folderUri, track.file, box, key, null);
    }

    private void load(String folder, String file, Size box, String key, @Nullable Runnable after) {
        Async.io(() -> CoverArtLoader.decode(appContext, folder, file, box.getWidth(),
                box.getHeight()), result -> {
            CoverArtCache.endLoad(key);
            Bitmap bitmap = result.ok() ? result.value : null;
            if (bitmap != null) CoverArtCache.put(key, bitmap);

            if (!released && file.equals(wantedFile)) {
                if (bitmap != null) {
                    showCover(file, bitmap);
                } else {
                    showPlaceholder();
                }
            }
            if (!released && after != null) after.run();
        });
    }

    private void showCover(String file, Bitmap bitmap) {
        image.setImageBitmap(bitmap);
        displayedFile = file;
        fitCard();
    }

    private void showPlaceholder() {
        image.setImageResource(R.drawable.ic_track_placeholder);
        displayedFile = null;
        fitCard();
    }

    private Size box() {
        int padding = content.getPaddingLeft() + content.getPaddingRight();
        int maxWidth = content.getWidth() - padding;
        if (maxWidth <= 0) {
            maxWidth = content.getResources().getDisplayMetrics().widthPixels - padding;
        }
        float density = content.getResources().getDisplayMetrics().density;
        return new Size(maxWidth, Math.round(MAX_HEIGHT_DP * density));
    }

    private void fitCard() {
        if (content.getWidth() <= 0) {
            fitCardAfterLayout();
            return;
        }

        Size box = box();
        Size size = new Size(box.getHeight(), box.getHeight());
        Bitmap bitmap = currentBitmap();
        if (bitmap != null) {
            size = CoverArtLoader.fitSize(bitmap.getWidth(), bitmap.getHeight(),
                    box.getWidth(), box.getHeight());
        }

        ViewGroup.LayoutParams params = card.getLayoutParams();
        if (params.width == size.getWidth() && params.height == size.getHeight()) return;
        params.width = size.getWidth();
        params.height = size.getHeight();
        card.setLayoutParams(params);
    }

    private void fitCardAfterLayout() {
        if (fitPending) return;
        fitPending = true;
        content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                v.removeOnLayoutChangeListener(this);
                v.post(() -> {
                    fitPending = false;
                    if (!released) fitCard();
                });
            }
        });
    }

    @Nullable
    private Bitmap currentBitmap() {
        Drawable drawable = image.getDrawable();
        return drawable instanceof BitmapDrawable bitmapDrawable
                ? bitmapDrawable.getBitmap() : null;
    }
}
