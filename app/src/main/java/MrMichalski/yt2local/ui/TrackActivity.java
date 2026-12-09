package MrMichalski.yt2local.ui;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Size;
import android.view.GestureDetector;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.ActivityTrackBinding;
import MrMichalski.yt2local.databinding.DialogEditTrackBinding;
import MrMichalski.yt2local.databinding.DialogSingleInputBinding;
import MrMichalski.yt2local.databinding.DialogSwapResultBinding;
import MrMichalski.yt2local.engine.AudioTags;
import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.model.FileNames;
import MrMichalski.yt2local.model.Media;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Remote;
import MrMichalski.yt2local.model.SourceKey;
import MrMichalski.yt2local.model.Tombstone;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.store.PlaylistStore;
import MrMichalski.yt2local.store.Saf;
import MrMichalski.yt2local.store.Timestamps;
import MrMichalski.yt2local.util.Async;

public class TrackActivity extends AppCompatActivity implements DownloadManager.Listener {

    private static final String EXTRA_FOLDER = "folderUri";
    private static final String EXTRA_TRACK_ID = "trackId";

    static final String RESULT_TRACK_ID = "resultTrackId";
    static final String RESULT_CHANGED_IDS = "resultChangedIds";
    static final String RESULT_REMOVED = "resultRemoved";
    static final String RESULT_POSITION = "resultPosition";

    private static final String STATE_CHANGED = "changed";
    private static final String STATE_CHANGED_IDS = "changedIds";

    private static final int COVER_ART_MAX_HEIGHT_DP = 280;
    private static final int SWIPE_DP = 80;

    private ActivityTrackBinding binding;

    private String folderUri;
    private String trackId;

    @Nullable private Playlist playlist;
    @Nullable private Track track;
    private float progressPercent = -1f;
    private boolean changed;
    private final Set<String> changedIds = new LinkedHashSet<>();

    private GestureDetector gestureDetector;

    private boolean animating;
    private boolean coverFitPending;
    @Nullable private String displayedCoverFile;

    @Nullable private Uri pendingSwap;
    @Nullable private SwapResult pendingSwapResult;

    private final ActivityResultLauncher<String[]> pickAudio = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                if (playlist == null || track == null) {
                    pendingSwap = uri;
                } else {
                    swapFromFile(uri);
                }
            });

    private final ActivityResultLauncher<String[]> pickImage = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) swapCoverArtFromFile(uri);
            });

    public static Intent intent(Context ctx, String folderUri, String trackId) {
        Intent i = new Intent(ctx, TrackActivity.class);
        i.putExtra(EXTRA_FOLDER, folderUri);
        i.putExtra(EXTRA_TRACK_ID, trackId);
        return i;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityTrackBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        folderUri = getIntent().getStringExtra(EXTRA_FOLDER);
        trackId = getIntent().getStringExtra(EXTRA_TRACK_ID);

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.toolbar.setOnMenuItemClickListener(this::onMenu);

        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onFling(@Nullable MotionEvent e1, @Nullable MotionEvent e2,
                                   float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;

                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                float threshold = SWIPE_DP * getResources().getDisplayMetrics().density;
                if (Math.abs(dx) < threshold || Math.abs(dx) <= Math.abs(dy)) return false;

                moveTrack(dx < 0 ? 1 : -1);
                return true;
            }
        });

        if (savedInstanceState != null) {
            String[] ids = savedInstanceState.getStringArray(STATE_CHANGED_IDS);
            if (ids != null) Collections.addAll(changedIds, ids);
            if (savedInstanceState.getBoolean(STATE_CHANGED)) markChanged();
        }

        DownloadManager.get(this).addListener(this);
        load();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_CHANGED, changed);
        outState.putStringArray(STATE_CHANGED_IDS, changedIds.toArray(new String[0]));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (gestureDetector != null) gestureDetector.onTouchEvent(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onDestroy() {
        DownloadManager.get(this).removeListener(this);
        super.onDestroy();
    }

    private void markChanged() {
        markChanged(trackId);
    }

    private void markChanged(@Nullable String id) {
        changed = true;
        if (id != null) changedIds.add(id);
        Intent data = new Intent();
        data.putExtra(RESULT_TRACK_ID, id != null ? id : trackId);
        data.putExtra(RESULT_CHANGED_IDS, changedIds.toArray(new String[0]));
        data.putExtra(RESULT_REMOVED, false);
        setResult(RESULT_OK, data);
    }

    private void markRemoved(String id, int position) {
        Intent data = new Intent();
        data.putExtra(RESULT_TRACK_ID, id);
        data.putExtra(RESULT_CHANGED_IDS, changedIds.toArray(new String[0]));
        data.putExtra(RESULT_REMOVED, true);
        data.putExtra(RESULT_POSITION, position);
        setResult(RESULT_OK, data);
    }

    private void load() {
        binding.loading.setVisibility(View.VISIBLE);
        final Context ctx = getApplicationContext();
        Async.io(() -> PlaylistSessions.loadOrAttach(ctx, folderUri), result -> {
            if (isFinishing() || isDestroyed()) return;
            binding.loading.setVisibility(View.GONE);
            if (!result.ok() || result.value == null) {
                Snackbars.show(binding.getRoot(),
                        getString(R.string.load_failed, result.message()));
                finish();
                return;
            }
            playlist = result.value;
            synchronized (playlist) {
                track = playlist.findById(trackId);
            }
            if (track == null) {
                Snackbars.show(binding.getRoot(), getString(R.string.track_not_found));
                finish();
                return;
            }
            render();
            loadArtwork();
            if (pendingSwap != null) {
                Uri source = pendingSwap;
                pendingSwap = null;
                swapFromFile(source);
            }
        });
    }

    private void moveTrack(int delta) {
        final Playlist p = playlist;
        if (p == null || animating) return;

        final Track next;
        synchronized (p) {
            int index = p.tracks.indexOf(track);
            if (index < 0) return;
            int target = index + delta;
            if (target < 0 || target >= p.tracks.size()) return;
            next = p.tracks.get(target);
        }

        if (next == null || next == track) return;

        animating = true;
        int width = binding.content.getWidth();
        if (width <= 0) {
            width = Math.round(320 * getResources().getDisplayMetrics().density);
        }
        final float outX = delta > 0 ? -width : width;
        final float inX = -outX;

        binding.content.animate()
                .translationX(outX)
                .alpha(0f)
                .setDuration(160)
                .withEndAction(() -> {
                    trackId = next.id;
                    track = next;
                    progressPercent = -1f;
                    pendingSwap = null;
                    render();
                    loadArtwork();
                    updateMenu();
                    binding.scroll.scrollTo(0, 0);

                    binding.content.setTranslationX(inX);
                    binding.content.setAlpha(0f);
                    binding.content.animate()
                            .translationX(0f)
                            .alpha(1f)
                            .setDuration(180)
                            .withEndAction(() -> animating = false);
                });
    }

    private void render() {
        Track t = track;
        if (t == null) return;

        binding.toolbar.setTitle(t.title == null || t.title.isEmpty()
                ? getString(R.string.track_view_title)
                : t.title);
        binding.title.setText(t.title);
        binding.artist.setText(t.artist == null || t.artist.isEmpty()
                ? getString(R.string.track_unknown_artist)
                : t.artist);
        binding.origin.setText(originText(t));
        renderMetadataWarning();

        bindState();
        updateMenu();
    }

    private String originText(Track t) {
        if (t.origin == null || t.origin.isManual()) {
            return getString(R.string.track_origin_manual);
        }
        Playlist p = playlist;
        Remote remote = p == null ? null : p.remote(t.origin.remote);
        String name = remote != null && remote.title != null && !remote.title.isEmpty()
                ? remote.title : t.origin.remote;
        if (t.origin.isGone()) {
            return getString(R.string.track_origin_gone, name);
        }
        if (t.origin.isUnavailable()) {
            return getString(R.string.track_origin_unavailable_remote, name);
        }
        return getString(R.string.track_origin_remote, name);
    }

    private void renderMetadataWarning() {
        Track t = track;
        if (t == null || t.file == null || canEditMetadata(t)) {
            binding.metadataWarning.setVisibility(View.GONE);
            return;
        }

        String extension = FileNames.extensionOf(t.file, "");
        binding.metadataWarning.setText(getString(R.string.metadata_unsupported, extension));
        binding.metadataWarning.setVisibility(View.VISIBLE);
    }

    private void bindState() {
        Track t = track;
        if (t == null) return;

        int accent = MaterialColors.getColor(binding.status,
                androidx.appcompat.R.attr.colorPrimary);
        int error = MaterialColors.getColor(binding.status,
                androidx.appcompat.R.attr.colorError);
        int muted = MaterialColors.getColor(binding.status,
                com.google.android.material.R.attr.colorOnSurfaceVariant);

        switch (t.state) {
            case DOWNLOADING:
                binding.progress.setVisibility(View.VISIBLE);
                if (progressPercent > 0f) {
                    binding.progress.setIndeterminate(false);
                    binding.progress.setProgress(Math.round(progressPercent));
                } else {
                    binding.progress.setIndeterminate(true);
                }
                binding.status.setVisibility(View.VISIBLE);
                binding.status.setText(R.string.track_downloading);
                binding.status.setTextColor(accent);
                break;

            case FAILED:
                binding.progress.setVisibility(View.GONE);
                binding.status.setVisibility(View.VISIBLE);
                binding.status.setText(getString(R.string.track_failed,
                        t.error == null ? "" : t.error));
                binding.status.setTextColor(error);
                break;

            case MISSING:
                binding.progress.setVisibility(View.GONE);
                binding.status.setVisibility(View.VISIBLE);
                binding.status.setText(R.string.track_missing);
                binding.status.setTextColor(error);
                break;

            case PENDING:
                binding.progress.setVisibility(View.GONE);
                binding.status.setVisibility(View.VISIBLE);
                binding.status.setText(R.string.track_pending);
                binding.status.setTextColor(muted);
                break;

            case DOWNLOADED:
            default:
                binding.progress.setVisibility(View.GONE);
                binding.status.setVisibility(View.GONE);
                break;
        }
    }

    private void loadArtwork() {
        Track t = track;
        Playlist p = playlist;
        if (t == null || p == null) return;

        if (t.file == null) {
            showCoverPlaceholder();
            prefetchNeighbors();
            return;
        }

        final String file = t.file;
        final String folder = p.folderUri;
        if (!file.equals(displayedCoverFile)) showCoverPlaceholder();

        Size box = coverBox();
        final String key = CoverArtCache.key(folder, file, t.downloadedAt, box.getWidth());
        Bitmap cached = CoverArtCache.get(key);
        if (cached != null) {
            showCover(cached);
            prefetchNeighbors();
            return;
        }

        if (!CoverArtCache.beginLoad(key)) {
            prefetchNeighbors();
            return;
        }

        startCoverLoad(folder, file, box, key, this::prefetchNeighbors);
    }

    private void startCoverLoad(String folder, String file, Size box, String key,
                                @Nullable Runnable after) {
        final Context ctx = getApplicationContext();
        Async.io(() -> CoverArtLoader.decode(ctx, folder, file, box.getWidth(), box.getHeight()),
                result -> {
                    onCoverLoaded(key, file, result);
                    if (after != null) after.run();
                });
    }

    private void onCoverLoaded(String key, String file, Async.Result<Bitmap> result) {
        CoverArtCache.endLoad(key);
        Bitmap bitmap = result.ok() ? result.value : null;
        if (bitmap != null) CoverArtCache.put(key, bitmap);

        if (isFinishing() || isDestroyed()) return;
        Track current = track;
        if (current == null || !file.equals(current.file)) return;

        if (bitmap != null) {
            showCover(bitmap);
        } else {
            showCoverPlaceholder();
        }
    }

    private void showCover(Bitmap bitmap) {
        binding.coverArt.setImageBitmap(bitmap);
        displayedCoverFile = track == null ? null : track.file;
        fitCoverCard();
    }

    private void showCoverPlaceholder() {
        binding.coverArt.setImageResource(R.drawable.ic_track_placeholder);
        displayedCoverFile = null;
        fitCoverCard();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private Size coverBox() {
        View content = binding.content;
        int maxWidth = content.getWidth() - content.getPaddingLeft() - content.getPaddingRight();
        if (maxWidth <= 0) {
            maxWidth = getResources().getDisplayMetrics().widthPixels
                    - content.getPaddingLeft() - content.getPaddingRight();
        }
        return new Size(maxWidth, dp(COVER_ART_MAX_HEIGHT_DP));
    }

    private void fitCoverCard() {
        if (binding.content.getWidth() <= 0) {
            fitCoverCardAfterLayout();
            return;
        }

        Size box = coverBox();
        Size size = new Size(box.getHeight(), box.getHeight());

        Bitmap bitmap = currentCoverBitmap();
        if (bitmap != null) {
            size = CoverArtLoader.fitSize(bitmap.getWidth(), bitmap.getHeight(),
                    box.getWidth(), box.getHeight());
        }

        ViewGroup.LayoutParams params = binding.coverCard.getLayoutParams();
        if (params.width == size.getWidth() && params.height == size.getHeight()) return;
        params.width = size.getWidth();
        params.height = size.getHeight();
        binding.coverCard.setLayoutParams(params);
    }

    private void fitCoverCardAfterLayout() {
        if (coverFitPending) return;
        coverFitPending = true;
        binding.content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                v.removeOnLayoutChangeListener(this);
                v.post(() -> {
                    coverFitPending = false;
                    fitCoverCard();
                });
            }
        });
    }

    @Nullable
    private Bitmap currentCoverBitmap() {
        Drawable drawable = binding.coverArt.getDrawable();
        return drawable instanceof BitmapDrawable bitmapDrawable
                ? bitmapDrawable.getBitmap() : null;
    }

    private static Size fitSize(int width, int height, int maxWidth, int maxHeight) {
        float scale = Math.min((float) maxWidth / width, (float) maxHeight / height);
        return new Size(
                Math.max(1, Math.round(width * scale)),
                Math.max(1, Math.round(height * scale)));
    }

    private void prefetchNeighbors() {
        final Playlist p = playlist;
        if (p == null) return;

        int index;
        synchronized (p) {
            index = p.tracks.indexOf(track);
        }
        if (index < 0) return;

        prefetchCoverArt(p, index - 1);
        prefetchCoverArt(p, index + 1);
    }

    private void prefetchCoverArt(Playlist p, int index) {
        final Track neighbor;
        synchronized (p) {
            if (index < 0 || index >= p.tracks.size()) return;
            neighbor = p.tracks.get(index);
        }
        if (neighbor.file == null) return;

        final String folder = p.folderUri;
        final String file = neighbor.file;
        Size box = coverBox();
        final String key = CoverArtCache.key(folder, file, neighbor.downloadedAt, box.getWidth());
        if (CoverArtCache.get(key) != null || !CoverArtCache.beginLoad(key)) return;

        startCoverLoad(folder, file, box, key, null);
    }

    private void updateMenu() {
        if (binding == null) return;
        onPrepareOptionsMenu(binding.toolbar.getMenu());
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        Track t = track;
        boolean downloading = t != null && t.state == TrackState.DOWNLOADING;
        boolean downloaded = t != null && t.isDownloaded();

        menu.findItem(R.id.action_edit).setVisible(t != null);
        MenuItem download = menu.findItem(R.id.action_download);
        download.setVisible(t != null && !downloading && canDownload(t));
        if (t != null && needsOriginal(t)) {
            download.setTitle(R.string.redownload_original);
        } else {
            download.setTitle(downloaded ? R.string.redownload : R.string.download);
        }
        menu.findItem(R.id.action_cancel_download).setVisible(downloading);
        MenuItem recording = menu.findItem(R.id.action_swap_recording);
        recording.setVisible(t != null && !downloading);
        recording.setTitle(downloaded ? R.string.swap_recording : R.string.insert_recording);
        menu.findItem(R.id.action_swap_cover_art).setVisible(downloaded && canEditMetadata(t));
        menu.findItem(R.id.action_remove_track).setVisible(t != null && !downloading);
        return super.onPrepareOptionsMenu(menu);
    }

    private static boolean canEditMetadata(@Nullable Track track) {
        if (track == null || track.file == null) return false;
        return AudioTags.supports(FileNames.extensionOf(track.file, ""));
    }

    private boolean onMenu(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_edit) {
            showEditDialog();
            return true;
        }
        if (id == R.id.action_download) {
            download();
            return true;
        }
        if (id == R.id.action_cancel_download) {
            cancelDownload();
            return true;
        }
        if (id == R.id.action_swap_recording) {
            showSwapChooser();
            return true;
        }
        if (id == R.id.action_swap_cover_art) {
            showSwapCoverArtChooser();
            return true;
        }
        if (id == R.id.action_remove_track) {
            showRemoveDialog();
            return true;
        }
        return false;
    }

    private void showEditDialog() {
        Track t = track;
        if (t == null) return;

        DialogEditTrackBinding dialog = DialogEditTrackBinding.inflate(getLayoutInflater());
        dialog.name.setText(t.title);
        dialog.author.setText(t.artist == null ? "" : t.artist);
        dialog.swap.setOnClickListener(v -> {
            CharSequence name = dialog.name.getText();
            dialog.name.setText(dialog.author.getText());
            dialog.author.setText(name);
        });

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.edit_track)
                .setView(dialog.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, which) -> {
                    String name = dialog.name.getText() == null
                            ? "" : dialog.name.getText().toString().trim();
                    String author = dialog.author.getText() == null
                            ? "" : dialog.author.getText().toString().trim();
                    saveEdits(name, author);
                })
                .show();
    }

    private void saveEdits(String name, String author) {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;

        final String title = name.isEmpty() ? getString(R.string.track_untitled) : name;
        final String artist = author.isEmpty() ? null : author;

        Async.io(() -> {
            synchronized (p) {
                t.title = title;
                t.artist = artist;
                t.edit("title");
                t.edit("artist");
                PlaylistStore.save(this, p);
            }
            return true;
        }, result -> {
            if (isFinishing() || isDestroyed()) return;
            if (!result.ok()) {
                Snackbars.show(binding.getRoot(),
                        getString(R.string.save_failed, result.message()));
                return;
            }
            markChanged(t.id);
            render();
        });
    }

    private static boolean canDownload(@Nullable Track t) {
        if (t == null) return false;
        if (t.media != null && t.media.hasUrl()) return true;
        return originalUrl(t) != null;
    }

    private static boolean needsOriginal(@Nullable Track t) {
        return t != null && t.isOverridden()
                && (t.media == null || !t.media.hasUrl()) && originalUrl(t) != null;
    }

    @Nullable
    private static String originalUrl(@Nullable Track t) {
        if (t == null || t.origin == null || !t.origin.isRemote()) return null;
        String url = t.origin.upstream == null ? null : t.origin.upstream.url;
        return url == null || url.trim().isEmpty() ? null : url;
    }

    private static boolean restoreOriginalMedia(Track t) {
        String url = originalUrl(t);
        if (url == null || t.origin == null || t.origin.key == null) return false;
        t.media = new Media(t.origin.key, url, null);
        return true;
    }

    private void download() {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;

        synchronized (p) {
            if (t.media == null || !t.media.hasUrl()) {
                boolean wasFile = t.media != null && t.media.isFile();
                if (!restoreOriginalMedia(t)) return;
                if (wasFile) t.keepPreviousFile = true;
            }
            t.state = TrackState.PENDING;
            t.error = null;
        }
        progressPercent = -1f;

        DownloadManager.get(this).enqueue(p, Collections.singletonList(t));
        DownloadService.start(this);
        markChanged();
        bindState();
        updateMenu();
    }

    private void cancelDownload() {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;

        DownloadManager.get(this).cancel(p, t);
        progressPercent = -1f;
        markChanged();
        bindState();
        updateMenu();
    }

    private void showSwapChooser() {
        String[] options = {
                getString(R.string.swap_from_url),
                getString(R.string.swap_from_file),
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(recordingActionTitle())
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        showSwapUrlDialog();
                    } else {
                        pickAudio.launch(new String[]{"audio/*"});
                    }
                })
                .show();
    }

    private int recordingActionTitle() {
        Track t = track;
        return t != null && t.isDownloaded()
                ? R.string.swap_recording
                : R.string.insert_recording;
    }

    private void showSwapCoverArtChooser() {
        String[] options = {
                getString(R.string.swap_from_url),
                getString(R.string.swap_from_file),
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.swap_cover_art)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        showCoverArtUrlDialog();
                    } else {
                        pickImage.launch(new String[]{"image/*"});
                    }
                })
                .show();
    }

    private void showCoverArtUrlDialog() {
        DialogSingleInputBinding dialog = DialogSingleInputBinding.inflate(getLayoutInflater());
        dialog.inputLayout.setHint(getString(R.string.cover_art_url_hint));

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.swap_cover_art)
                .setView(dialog.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, which) -> {
                    String url = dialog.input.getText() == null
                            ? "" : dialog.input.getText().toString().trim();
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                        Snackbars.show(binding.getRoot(), getString(R.string.swap_url_invalid));
                        return;
                    }
                    swapCoverArtFromUrl(url);
                })
                .show();
    }

    private void swapCoverArtFromFile(Uri source) {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;
        final Context ctx = getApplicationContext();
        binding.loading.setVisibility(View.VISIBLE);

        Async.io(() -> {
            byte[] image;
            try (InputStream in = ctx.getContentResolver().openInputStream(source)) {
                if (in == null) throw new IOException("cannot read " + source);
                image = readAll(in);
            }
            String mime = ctx.getContentResolver().getType(source);
            if (mime == null || !mime.startsWith("image/")) {
                mime = imageMime(displayName(ctx, source));
            }
            writeArtwork(ctx, p, t, image, mime);
            return true;
        }, result -> finishCoverArtSwap(p, t, result));
    }

    private void swapCoverArtFromUrl(String url) {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;
        final Context ctx = getApplicationContext();
        binding.loading.setVisibility(View.VISIBLE);

        Async.io(() -> {
            ImageData image = downloadImage(url);
            writeArtwork(ctx, p, t, image.bytes, image.mime);
            return true;
        }, result -> finishCoverArtSwap(p, t, result));
    }

    private void finishCoverArtSwap(Playlist p, Track t, Async.Result<Boolean> result) {
        if (isFinishing() || isDestroyed()) return;
        binding.loading.setVisibility(View.GONE);
        if (!result.ok()) {
            Snackbars.show(binding.getRoot(),
                    getString(R.string.cover_art_swap_failed, result.message()));
            return;
        }
        markChanged(t.id);
        invalidateCoverArt(p, t);
        if (t.id.equals(trackId)) loadArtwork();
        Snackbars.show(binding.getRoot(), getString(R.string.cover_art_swap_done));
    }

    private static void invalidateCoverArt(@Nullable Playlist p, @Nullable Track t) {
        if (p == null || t == null || t.file == null) return;
        CoverArtCache.invalidateFile(p.folderUri, t.file);
    }

    private void writeArtwork(Context ctx, Playlist p, Track t, byte[] image, String mime)
            throws Exception {
        if (t.file == null) throw new IOException(ctx.getString(R.string.cover_art_not_downloaded));

        String extension = FileNames.extensionOf(t.file, "m4a");
        if (!AudioTags.supports(extension)) {
            throw new IOException(ctx.getString(R.string.tags_unsupported, extension));
        }

        Uri folder = Uri.parse(p.folderUri);
        File artDir = new File(ctx.getCacheDir(), "artwork");
        if (!artDir.exists() && !artDir.mkdirs()) {
            throw new IOException("cannot create the artwork cache directory");
        }
        File tagged = new File(artDir, "art-" + System.currentTimeMillis() + "." + extension);

        synchronized (p) {
            Uri old = Saf.findChild(ctx, folder, t.file);
            if (old == null) throw new IOException("the audio file was not found");

            try {
                copyToFile(ctx, old, tagged);
                AudioTags.writeArtwork(tagged, image, mime);

                String tempName = Saf.uniqueName(Saf.listChildren(ctx, folder),
                        "art-" + t.id + "." + extension, null);
                Uri copy = Saf.copyInto(ctx, tagged, folder, tempName,
                        PlaylistStore.mimeForExtension(extension));

                if (!Saf.delete(ctx, old)) {
                    Saf.delete(ctx, copy);
                    throw new IOException("could not replace the audio file");
                }

                String finalName = tempName;
                Uri renamed = Saf.rename(ctx, copy, t.file);
                if (renamed != null) {
                    String actual = Saf.nameOf(ctx, renamed);
                    if (actual != null) finalName = actual;
                }

                t.file = finalName;
                t.bytes = tagged.length();
                PlaylistStore.save(ctx, p);
            } finally {
                tagged.delete();
            }
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] chunk = new byte[64 * 1024];
        int n;
        while ((n = in.read(chunk)) > 0) {
            out.write(chunk, 0, n);
        }
        return out.toByteArray();
    }

    private static String imageMime(String displayName) {
        String extension = FileNames.extensionOf(displayName, "jpg");
        return switch (extension) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            case "gif" -> "image/gif";
            default -> "image/jpeg";
        };
    }

    private static ImageData downloadImage(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "Yt2Local");
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);

            String mime = connection.getContentType();
            if (mime == null || !mime.startsWith("image/")) {
                mime = imageMime(url);
            }

            try (InputStream in = connection.getInputStream()) {
                return new ImageData(readAll(in), mime);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static final class ImageData {
        final byte[] bytes;
        final String mime;

        ImageData(byte[] bytes, String mime) {
            this.bytes = bytes;
            this.mime = mime;
        }
    }

    private void showSwapUrlDialog() {
        DialogSingleInputBinding dialog = DialogSingleInputBinding.inflate(getLayoutInflater());
        dialog.inputLayout.setHint(getString(R.string.recording_url_hint));

        new MaterialAlertDialogBuilder(this)
                .setTitle(recordingActionTitle())
                .setView(dialog.getRoot())
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, (d, which) -> {
                    String url = dialog.input.getText() == null
                            ? "" : dialog.input.getText().toString().trim();
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                        Snackbars.show(binding.getRoot(), getString(R.string.swap_url_invalid));
                        return;
                    }
                    swapFromUrl(url);
                })
                .show();
    }

    private void swapFromUrl(String url) {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;

        synchronized (p) {
            t.media = new Media(SourceKey.normalizeUrl(url), url, null);
            t.state = TrackState.PENDING;
            t.error = null;
        }
        progressPercent = -1f;

        DownloadManager.get(this).enqueue(p, Collections.singletonList(t));
        DownloadService.start(this);
        markChanged();
        bindState();
        updateMenu();
    }

    private void swapFromFile(Uri source) {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;

        binding.loading.setVisibility(View.VISIBLE);
        markChanged();
        final Context ctx = getApplicationContext();
        final String tagTitle = t.title;
        final String tagArtist = t.artist;

        Async.io(() -> {
            String displayName = displayName(ctx, source);
            String type = ctx.getContentResolver().getType(source);
            String extension = audioExtension(displayName, type);
            String mime = PlaylistStore.mimeForExtension(extension);
            if ("application/octet-stream".equals(mime) && type != null && type.startsWith("audio/")) {
                mime = type;
            }
            if (!AudioTags.supports(extension)) {
                throw new IOException(ctx.getString(R.string.tags_unsupported, extension));
            }

            Uri folder = Uri.parse(p.folderUri);
            File tagDir = new File(ctx.getCacheDir(), "swap");
            if (!tagDir.exists() && !tagDir.mkdirs()) {
                throw new IOException("cannot create the tag cache directory");
            }
            File tagged = new File(tagDir, "swap-" + System.currentTimeMillis() + "." + extension);

            Uri copyUri;
            long copyBytes;
            String copyName;
            try {
                copyToFile(ctx, source, tagged);
                AudioTags.write(tagged, tagTitle, tagArtist);

                String tempName = Saf.uniqueName(Saf.listChildren(ctx, folder),
                        "swap-" + t.id + "." + extension, null);
                copyUri = Saf.copyInto(ctx, tagged, folder, tempName, mime);
                copyName = Saf.nameOf(ctx, copyUri);
                if (copyName == null) copyName = tempName;
                copyBytes = tagged.length();
            } finally {
                tagged.delete();
            }

            int duration = durationSec(ctx, copyUri);

            synchronized (p) {
                Map<String, Uri> children = Saf.listChildren(ctx, folder);
                if (!p.tracks.contains(t)) {
                    Saf.delete(ctx, copyUri);
                    throw new IOException("the track was removed");
                }

                String oldFile = t.file;
                long oldBytes = t.bytes;
                String oldFormat = t.format;
                int oldDuration = t.durationSec;
                String oldDownloadedAt = t.downloadedAt;
                TrackState oldState = t.state;
                String oldError = t.error;
                Media oldMedia = t.media;

                Saf.Copy trashed = null;
                Uri old = oldFile == null ? null : children.get(oldFile);
                if (old != null && !old.equals(copyUri)) {
                    Uri trash = Saf.ensureFolder(ctx, folder, "trash");
                    if (trash == null) {
                        Saf.delete(ctx, copyUri);
                        throw new IOException("could not create trash/");
                    }
                    String trashName = Saf.uniqueName(Saf.listChildren(ctx, trash), oldFile, null);
                    try {
                        trashed = Saf.copyNew(ctx, old, trash, trashName,
                                PlaylistStore.mimeForExtension(FileNames.extensionOf(oldFile, "bin")));
                        if (!Saf.delete(ctx, old)) {
                            Saf.delete(ctx, trashed.uri);
                            throw new IOException("could not move the old file to trash");
                        }
                    } catch (IOException | RuntimeException e) {
                        Saf.delete(ctx, copyUri);
                        throw e;
                    }
                    children.remove(oldFile);
                }

                int position = p.tracks.indexOf(t);
                String desired = Saf.uniqueName(children,
                        t.fileNameFor(position >= 0 ? position : 0, extension), copyUri);
                String finalName = copyName;
                if (!desired.equals(copyName)) {
                    Uri renamed = Saf.rename(ctx, copyUri, desired);
                    if (renamed != null) {
                        String actual = Saf.nameOf(ctx, renamed);
                        finalName = actual == null ? desired : actual;
                    }
                }

                t.file = finalName;
                t.bytes = copyBytes;
                t.format = null;
                t.media = new Media(SourceKey.FILE, null, displayName);
                t.keepPreviousFile = false;
                if (duration > 0) t.durationSec = duration;
                t.downloadedAt = Timestamps.now();
                t.state = TrackState.DOWNLOADED;
                t.error = null;
                PlaylistStore.save(ctx, p);

                if (trashed == null) return null;
                return new SwapResult(oldFile, oldBytes, oldFormat, oldDuration,
                        oldDownloadedAt, oldState, oldError, oldMedia, trashed.uri);
            }
        }, result -> {
            if (isFinishing() || isDestroyed()) return;
            binding.loading.setVisibility(View.GONE);
            if (!result.ok()) {
                Snackbars.show(binding.getRoot(),
                        getString(R.string.swap_failed, result.message()));
                return;
            }
            render();
            invalidateCoverArt(p, t);
            loadArtwork();
            if (result.value == null) {
                Snackbars.show(binding.getRoot(), getString(R.string.swap_done));
            } else {
                pendingSwapResult = result.value;
                showSwapResultDialog();
            }
        });
    }

    private void showSwapResultDialog() {
        SwapResult undo = pendingSwapResult;
        if (undo == null) return;

        DialogSwapResultBinding dialog = DialogSwapResultBinding.inflate(getLayoutInflater());
        androidx.appcompat.app.AlertDialog alert = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.swap_old_recording_title)
                .setView(dialog.getRoot())
                .create();

        dialog.moveToTrash.setOnClickListener(v -> {
            alert.dismiss();
            pendingSwapResult = null;
            Snackbars.show(binding.getRoot(), getString(R.string.swap_done));
        });
        dialog.deletePermanently.setOnClickListener(v -> {
            alert.dismiss();
            pendingSwapResult = null;
            deleteTrashed(undo);
        });
        dialog.revert.setOnClickListener(v -> {
            alert.dismiss();
            pendingSwapResult = null;
            revertSwap(undo);
        });
        alert.setOnCancelListener(d -> pendingSwapResult = null);
        alert.show();
    }

    private void deleteTrashed(SwapResult undo) {
        final Context ctx = getApplicationContext();
        Async.io(() -> {
            if (!Saf.delete(ctx, undo.trashedUri)) {
                throw new IOException("could not delete the file");
            }
            return true;
        }, result -> {
            if (isFinishing() || isDestroyed()) return;
            if (!result.ok()) {
                Snackbars.show(binding.getRoot(),
                        getString(R.string.swap_delete_failed, result.message()));
            }
        });
    }

    private void revertSwap(SwapResult undo) {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;
        final String id = t.id;

        binding.loading.setVisibility(View.VISIBLE);
        final Context ctx = getApplicationContext();

        Async.io(() -> {
            synchronized (p) {
                Uri folder = Uri.parse(p.folderUri);
                Map<String, Uri> children = Saf.listChildren(ctx, folder);
                String extension = FileNames.extensionOf(undo.oldFile, "bin");
                String tempName = Saf.uniqueName(children,
                        "revert-" + System.currentTimeMillis() + "." + extension, null);
                Saf.Copy restored = Saf.copyNew(ctx, undo.trashedUri, folder, tempName,
                        PlaylistStore.mimeForExtension(extension));

                Uri newFile = t.file == null ? null : children.get(t.file);
                if (newFile != null && !newFile.equals(restored.uri)) {
                    if (!Saf.delete(ctx, newFile)) {
                        Saf.delete(ctx, restored.uri);
                        throw new IOException("could not delete the new file");
                    }
                }

                String finalName = restored.name;
                if (!undo.oldFile.equals(restored.name)) {
                    Uri renamed = Saf.rename(ctx, restored.uri, undo.oldFile);
                    if (renamed != null) {
                        String actual = Saf.nameOf(ctx, renamed);
                        finalName = actual == null ? undo.oldFile : actual;
                    }
                }
                Saf.delete(ctx, undo.trashedUri);

                t.file = finalName;
                t.bytes = undo.oldBytes;
                t.format = undo.oldFormat;
                t.durationSec = undo.oldDuration;
                t.downloadedAt = undo.oldDownloadedAt;
                t.state = undo.oldState;
                t.error = undo.oldError;
                t.media = undo.oldMedia;
                PlaylistStore.save(ctx, p);
            }
            return true;
        }, result -> {
            if (isFinishing() || isDestroyed()) return;
            binding.loading.setVisibility(View.GONE);
            if (!result.ok()) {
                Snackbars.show(binding.getRoot(),
                        getString(R.string.swap_revert_failed, result.message()));
                return;
            }
            markChanged(id);
            render();
            invalidateCoverArt(p, t);
            loadArtwork();
            Snackbars.show(binding.getRoot(), getString(R.string.swap_reverted));
        });
    }

    private static final class SwapResult {
        final String oldFile;
        final long oldBytes;
        @Nullable final String oldFormat;
        final int oldDuration;
        @Nullable final String oldDownloadedAt;
        final TrackState oldState;
        @Nullable final String oldError;
        final Media oldMedia;
        final Uri trashedUri;

        SwapResult(String oldFile, long oldBytes, @Nullable String oldFormat, int oldDuration,
                   @Nullable String oldDownloadedAt, TrackState oldState,
                   @Nullable String oldError, Media oldMedia, Uri trashedUri) {
            this.oldFile = oldFile;
            this.oldBytes = oldBytes;
            this.oldFormat = oldFormat;
            this.oldDuration = oldDuration;
            this.oldDownloadedAt = oldDownloadedAt;
            this.oldState = oldState;
            this.oldError = oldError;
            this.oldMedia = oldMedia;
            this.trashedUri = trashedUri;
        }
    }

    private static void copyToFile(Context ctx, Uri source, File target) throws IOException {
        try (InputStream in = ctx.getContentResolver().openInputStream(source);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) throw new IOException("cannot read " + source);
            byte[] chunk = new byte[64 * 1024];
            int n;
            while ((n = in.read(chunk)) > 0) {
                out.write(chunk, 0, n);
            }
            out.flush();
        }
    }

    private static String audioExtension(String displayName, @Nullable String type) {
        String fromName = FileNames.extensionOf(displayName, "");
        if (!fromName.isEmpty()) return fromName;
        String fromType = type == null
                ? null : MimeTypeMap.getSingleton().getExtensionFromMimeType(type);
        return fromType == null || fromType.isEmpty() ? "m4a" : fromType;
    }

    private static int durationSec(Context ctx, Uri doc) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(ctx, doc);
            String ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return ms == null ? 0 : (int) Math.round(Long.parseLong(ms) / 1000.0);
        } catch (Exception e) {
            return 0;
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }

    private static String displayName(Context ctx, Uri uri) {
        try (Cursor c = ctx.getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0);
                if (name != null && !name.isEmpty()) return name;
            }
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null || last.isEmpty() ? "audio" : last;
    }

    private static void addTombstone(Playlist p, Track t) {
        if (t.origin == null || !t.origin.isRemote()
                || t.origin.remote == null || t.origin.key == null) {
            return;
        }
        for (Tombstone tb : p.removed) {
            if (t.origin.remote.equals(tb.remote) && t.origin.key.equals(tb.key)
                    && t.origin.occurrence == tb.occurrence) {
                return;
            }
        }
        p.removed.add(Tombstone.of(t.origin.remote, t.origin, t.title, Timestamps.now()));
    }

    private void forget(Track target, int doneMessage) {
        final Playlist p = playlist;
        final Track t = target;
        if (p == null || t == null) return;

        binding.loading.setVisibility(View.VISIBLE);
        final Context ctx = getApplicationContext();

        Async.io(() -> {
            synchronized (p) {
                int position = p.tracks.indexOf(t);
                PlaylistStore.forgetAudio(ctx, p, t);
                addTombstone(p, t);
                p.remove(t);
                PlaylistStore.save(ctx, p);
                return position;
            }
        }, result -> {
            if (isFinishing() || isDestroyed()) return;
            binding.loading.setVisibility(View.GONE);
            if (!result.ok()) {
                Snackbars.show(binding.getRoot(),
                        getString(R.string.forget_failed, result.message()));
                return;
            }
            markRemoved(t.id, result.value == null ? -1 : result.value);
            Toast.makeText(this, doneMessage, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void showRemoveDialog() {
        Track t = track;
        if (t == null) return;

        if (!t.isDownloaded()) {
            confirmRemove(t);
            return;
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.track_action_title, t.title))
                .setNeutralButton(R.string.forget_track, (d, which) -> confirmForget(t))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete_track,
                        (d, which) -> confirmDeletePermanently(t))
                .create();
        showWithDestructivePositive(dialog);
    }

    private void confirmForget(Track t) {
        Playlist p = playlist;
        if (p == null) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.forget_track_title, t.title))
                .setMessage(getString(R.string.forget_track_message,
                        PlaylistStore.forgottenPath(p)))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.forget_track,
                        (d, which) -> forget(t, R.string.forget_done))
                .show();
    }

    private void confirmRemove(Track t) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.remove_track_title, t.title))
                .setMessage(R.string.remove_track_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.remove_track,
                        (d, which) -> forget(t, R.string.remove_done))
                .show();
    }

    private void confirmDeletePermanently(Track t) {
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.delete_track_title, t.title))
                .setMessage(R.string.delete_track_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete_track, (d, which) -> deleteTrack(t))
                .create();
        showWithDestructivePositive(dialog);
    }

    private void showWithDestructivePositive(AlertDialog dialog) {
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setTextColor(MaterialColors.getColor(binding.getRoot(),
                        androidx.appcompat.R.attr.colorError)));
        dialog.show();
    }

    private void deleteTrack(Track target) {
        final Playlist p = playlist;
        final Track t = target;
        if (p == null || t == null) return;

        binding.loading.setVisibility(View.VISIBLE);
        final Context ctx = getApplicationContext();

        Async.io(() -> {
            synchronized (p) {
                int position = p.tracks.indexOf(t);
                addTombstone(p, t);
                PlaylistStore.deleteAudio(ctx, p, t);
                p.remove(t);
                PlaylistStore.save(ctx, p);
                return position;
            }
        }, result -> {
            if (isFinishing() || isDestroyed()) return;
            binding.loading.setVisibility(View.GONE);
            if (!result.ok()) {
                Snackbars.show(binding.getRoot(),
                        getString(R.string.delete_failed, result.message()));
                return;
            }
            markRemoved(t.id, result.value == null ? -1 : result.value);
            Toast.makeText(this, R.string.delete_done, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    @Override
    public void onTrackProgress(String folderUri, String trackId, float percent, long eta) {
        if (this.folderUri.equals(folderUri) && this.trackId.equals(trackId)) {
            progressPercent = percent;
            bindState();
        }
    }

    @Override
    public void onTrackFinished(String folderUri, String trackId, TrackState state, String error) {
        if (!this.folderUri.equals(folderUri) || !this.trackId.equals(trackId)) return;
        progressPercent = -1f;
        bindState();
        updateMenu();
        if (state == TrackState.DOWNLOADED) {
            markChanged();
            invalidateCoverArt(playlist, track);
            loadArtwork();
        }
    }

    @Override
    public void onQueueChanged(int remaining, int active) {
    }
}
