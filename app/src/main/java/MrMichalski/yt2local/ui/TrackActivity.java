package MrMichalski.yt2local.ui;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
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
import java.util.Map;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.ActivityTrackBinding;
import MrMichalski.yt2local.databinding.DialogEditTrackBinding;
import MrMichalski.yt2local.databinding.DialogSingleInputBinding;
import MrMichalski.yt2local.databinding.DialogSwapResultBinding;
import MrMichalski.yt2local.engine.AudioTags;
import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.model.FileNames;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.store.PlaylistStore;
import MrMichalski.yt2local.store.Saf;
import MrMichalski.yt2local.store.Timestamps;
import MrMichalski.yt2local.util.Async;

public class TrackActivity extends AppCompatActivity implements DownloadManager.Listener {

    private static final String EXTRA_FOLDER = "folderUri";
    private static final String EXTRA_VIDEO_ID = "videoId";

    static final String RESULT_VIDEO_ID = "resultVideoId";
    static final String RESULT_REMOVED = "resultRemoved";
    static final String RESULT_POSITION = "resultPosition";

    private static final String STATE_CHANGED = "changed";

    private static final int COVER_ART_DP = 280;

    private ActivityTrackBinding binding;

    private String folderUri;
    private String videoId;

    @Nullable private Playlist playlist;
    @Nullable private Track track;
    private float progressPercent = -1f;
    private boolean changed;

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

        if (savedInstanceState != null && savedInstanceState.getBoolean(STATE_CHANGED)) {
            markChanged();
        }

        DownloadManager.get(this).addListener(this);
        load();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_CHANGED, changed);
    }

    @Override
    protected void onDestroy() {
        DownloadManager.get(this).removeListener(this);
        super.onDestroy();
    }

    private void markChanged() {
        changed = true;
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
            if (pendingSwap != null) {
                Uri source = pendingSwap;
                pendingSwap = null;
                swapFromFile(source);
            }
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

        binding.coverArt.setImageResource(R.drawable.ic_track_placeholder);
        if (t.file == null) return;

        final String file = t.file;
        final String folder = p.folderUri;
        final Context ctx = getApplicationContext();
        final int target = Math.round(COVER_ART_DP * getResources().getDisplayMetrics().density);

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
            binding.coverArt.setImageBitmap(result.value);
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
        menu.findItem(R.id.action_cancel_download).setVisible(downloading);
        menu.findItem(R.id.action_swap_recording).setVisible(downloaded);
        menu.findItem(R.id.action_swap_cover_art).setVisible(downloaded);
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

    private void cancelDownload() {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) return;

        DownloadManager.get(this).cancel(p, t);
        progressPercent = -1f;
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
                        pickAudio.launch(new String[]{"audio/*"});
                    }
                })
                .show();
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
            writeArtwork(ctx, image, mime);
            return true;
        }, result -> finishCoverArtSwap(result));
    }

    private void swapCoverArtFromUrl(String url) {
        final Context ctx = getApplicationContext();
        binding.loading.setVisibility(View.VISIBLE);

        Async.io(() -> {
            ImageData image = downloadImage(url);
            writeArtwork(ctx, image.bytes, image.mime);
            return true;
        }, this::finishCoverArtSwap);
    }

    private void finishCoverArtSwap(Async.Result<Boolean> result) {
        if (isFinishing() || isDestroyed()) return;
        binding.loading.setVisibility(View.GONE);
        if (!result.ok()) {
            Snackbars.show(binding.getRoot(),
                    getString(R.string.cover_art_swap_failed, result.message()));
            return;
        }
        markChanged();
        loadArtwork();
        Snackbars.show(binding.getRoot(), getString(R.string.cover_art_swap_done));
    }

    private void writeArtwork(Context ctx, byte[] image, String mime) throws Exception {
        final Playlist p = playlist;
        final Track t = track;
        if (p == null || t == null) throw new IOException("track not loaded");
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
                        "art-" + t.videoId + "." + extension, null);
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
                        "swap-" + t.videoId + "." + extension, null);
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
                        t.fileNameFor(position >= 0 ? position : t.order, extension), copyUri);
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
                if (duration > 0) t.durationSec = duration;
                t.downloadedAt = Timestamps.now();
                t.state = TrackState.DOWNLOADED;
                t.error = null;
                PlaylistStore.save(ctx, p);

                if (trashed == null) return null;
                return new SwapResult(oldFile, oldBytes, oldFormat, oldDuration,
                        oldDownloadedAt, oldState, oldError, trashed.uri);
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
            markChanged();
            render();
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
        final Uri trashedUri;

        SwapResult(String oldFile, long oldBytes, @Nullable String oldFormat, int oldDuration,
                   @Nullable String oldDownloadedAt, TrackState oldState,
                   @Nullable String oldError, Uri trashedUri) {
            this.oldFile = oldFile;
            this.oldBytes = oldBytes;
            this.oldFormat = oldFormat;
            this.oldDuration = oldDuration;
            this.oldDownloadedAt = oldDownloadedAt;
            this.oldState = oldState;
            this.oldError = oldError;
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
