package MrMichalski.yt2local.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.ActivityTrackBinding;
import MrMichalski.yt2local.databinding.DialogEditTrackBinding;
import MrMichalski.yt2local.databinding.DialogSingleInputBinding;
import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.store.PlaylistStore;
import MrMichalski.yt2local.store.Saf;
import MrMichalski.yt2local.util.Async;

import java.util.Collections;

public class TrackActivity extends AppCompatActivity implements DownloadManager.Listener {

    private static final String EXTRA_FOLDER = "folderUri";
    private static final String EXTRA_VIDEO_ID = "videoId";

    static final String RESULT_VIDEO_ID = "resultVideoId";
    static final String RESULT_REMOVED = "resultRemoved";
    static final String RESULT_POSITION = "resultPosition";

    private static final int THUMBNAIL_DP = 280;

    private ActivityTrackBinding binding;

    private String folderUri;
    private String videoId;

    @Nullable private Playlist playlist;
    @Nullable private Track track;
    private float progressPercent = -1f;

    public static Intent intent(Context ctx, String folderUri, String videoId) {
        Intent i = new Intent(ctx, TrackActivity.class);
        i.putExtra(EXTRA_FOLDER, folderUri);
        i.putExtra(EXTRA_VIDEO_ID, videoId);
        return i;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityTrackBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        folderUri = getIntent().getStringExtra(EXTRA_FOLDER);
        videoId = getIntent().getStringExtra(EXTRA_VIDEO_ID);

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.toolbar.setOnMenuItemClickListener(this::onMenu);

        DownloadManager.get(this).addListener(this);
        load();
    }

    @Override
    protected void onDestroy() {
        DownloadManager.get(this).removeListener(this);
        super.onDestroy();
    }

    private void markChanged() {
        Intent data = new Intent();
        data.putExtra(RESULT_VIDEO_ID, videoId);
        data.putExtra(RESULT_REMOVED, false);
        setResult(RESULT_OK, data);
    }

    private void markRemoved(int position) {
        Intent data = new Intent();
        data.putExtra(RESULT_VIDEO_ID, videoId);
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
                track = playlist.findByVideoId(videoId);
            }
            if (track == null) {
                Snackbars.show(binding.getRoot(), getString(R.string.track_not_found));
                finish();
                return;
            }
            render();
            loadArtwork();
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
        binding.origin.setText(R.string.track_origin_unavailable);

        bindState();
        invalidateOptionsMenu();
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

        binding.thumbnail.setImageResource(R.drawable.ic_track_placeholder);
        if (t.file == null) return;

        final String file = t.file;
        final String folder = p.folderUri;
        final Context ctx = getApplicationContext();
        final int target = Math.round(THUMBNAIL_DP * getResources().getDisplayMetrics().density);

        Async.io(() -> {
            Uri doc = Saf.findChild(ctx, Uri.parse(folder), file);
            if (doc == null) return null;

            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(ctx, doc);
                byte[] art = retriever.getEmbeddedPicture();
                if (art == null || art.length == 0) return null;

                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(art, 0, art.length, bounds);

                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = sampleSize(bounds, target);
                return BitmapFactory.decodeByteArray(art, 0, art.length, options);
            } catch (Exception e) {
                return null;
            } finally {
                retriever.release();
            }
        }, result -> {
            if (isFinishing() || isDestroyed()) return;
            if (!result.ok() || result.value == null) return;
            Track current = track;
            if (current == null || !file.equals(current.file)) return;
            binding.thumbnail.setImageBitmap(result.value);
        });
    }

    private static int sampleSize(BitmapFactory.Options bounds, int target) {
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return 1;

        int size = 1;
        while ((bounds.outWidth / (size * 2)) >= target
                && (bounds.outHeight / (size * 2)) >= target) {
            size *= 2;
        }
        return size;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        Track t = track;
        boolean downloading = t != null && t.state == TrackState.DOWNLOADING;
        boolean downloaded = t != null && t.isDownloaded();

        menu.findItem(R.id.action_edit).setVisible(t != null);
        menu.findItem(R.id.action_download)
                .setVisible(t != null && !downloaded && !downloading);
        menu.findItem(R.id.action_swap_recording).setVisible(downloaded);
        menu.findItem(R.id.action_swap_thumbnail).setVisible(downloaded);
        menu.findItem(R.id.action_forget).setVisible(t != null && !downloading);
        menu.findItem(R.id.action_delete_track).setVisible(t != null && !downloading);
        return super.onPrepareOptionsMenu(menu);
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
        if (id == R.id.action_swap_recording) {
            showSwapChooser();
            return true;
        }
        if (id == R.id.action_swap_thumbnail) {
            showSwapThumbnailChooser();
            return true;
        }
        if (id == R.id.action_forget) {
            forget();
            return true;
        }
        if (id == R.id.action_delete_track) {
            confirmDelete();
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
            markChanged();
            render();
        });
    }

    private void download() {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;

        synchronized (p) {
            t.state = TrackState.PENDING;
            t.error = null;
        }
        progressPercent = -1f;

        DownloadManager.get(this).enqueue(p, Collections.singletonList(t));
        DownloadService.start(this);
        markChanged();
        bindState();
        invalidateOptionsMenu();
    }

    private void showSwapChooser() {
        String[] options = {
                getString(R.string.swap_from_url),
                getString(R.string.swap_from_file),
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.swap_recording)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        showSwapUrlDialog();
                    } else {
                        Snackbars.show(binding.getRoot(), getString(R.string.not_implemented));
                    }
                })
                .show();
    }

    private void showSwapThumbnailChooser() {
        String[] options = {
                getString(R.string.swap_from_url),
                getString(R.string.swap_from_file),
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.swap_thumbnail)
                .setItems(options, (d, which) -> {
                })
                .show();
    }

    private void showSwapUrlDialog() {
        DialogSingleInputBinding dialog = DialogSingleInputBinding.inflate(getLayoutInflater());
        dialog.inputLayout.setHint(getString(R.string.recording_url_hint));

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.swap_recording)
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
            t.url = url;
            t.state = TrackState.PENDING;
            t.error = null;
        }
        progressPercent = -1f;

        DownloadManager.get(this).enqueue(p, Collections.singletonList(t));
        DownloadService.start(this);
        markChanged();
        bindState();
        invalidateOptionsMenu();
    }

    private void forget() {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;

        binding.loading.setVisibility(View.VISIBLE);
        final Context ctx = getApplicationContext();

        Async.io(() -> {
            synchronized (p) {
                int position = p.tracks.indexOf(t);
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
            markRemoved(result.value == null ? -1 : result.value);
            Toast.makeText(this, R.string.forget_done, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void confirmDelete() {
        Track t = track;
        if (t == null) return;

        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.delete_track_title, t.title))
                .setMessage(R.string.delete_track_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete_track, (d, which) -> deleteTrack())
                .show();
    }

    private void deleteTrack() {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;

        binding.loading.setVisibility(View.VISIBLE);
        final Context ctx = getApplicationContext();

        Async.io(() -> {
            synchronized (p) {
                int position = p.tracks.indexOf(t);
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
            markRemoved(result.value == null ? -1 : result.value);
            Toast.makeText(this, R.string.delete_done, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    @Override
    public void onTrackProgress(String folderUri, String videoId, float percent, long eta) {
        if (this.folderUri.equals(folderUri) && this.videoId.equals(videoId)) {
            progressPercent = percent;
            bindState();
        }
    }

    @Override
    public void onTrackFinished(String folderUri, String videoId, TrackState state, String error) {
        if (!this.folderUri.equals(folderUri) || !this.videoId.equals(videoId)) return;
        progressPercent = -1f;
        bindState();
        invalidateOptionsMenu();
        if (state == TrackState.DOWNLOADED) {
            markChanged();
            loadArtwork();
        }
    }

    @Override
    public void onQueueChanged(int remaining, int active) {
    }
}
