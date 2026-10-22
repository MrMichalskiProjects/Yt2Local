package MrMichalski.yt2local.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.ActivityPlaylistBinding;
import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.store.LibraryRegistry;
import MrMichalski.yt2local.store.PlaylistStore;
import MrMichalski.yt2local.util.Async;

import java.util.Collections;

public class PlaylistActivity extends AppCompatActivity
        implements TrackAdapter.Callbacks, DownloadManager.Listener {

    private static final String EXTRA_FOLDER = "folderUri";
    private static final String EXTRA_TREE = "treeUri";

    private ActivityPlaylistBinding binding;
    private TrackAdapter adapter;

    private String folderUri;
    private String treeUri;
    @Nullable private Playlist playlist;

    public static Intent intent(Context ctx, String folderUri, String treeUri) {
        Intent i = new Intent(ctx, PlaylistActivity.class);
        i.putExtra(EXTRA_FOLDER, folderUri);
        i.putExtra(EXTRA_TREE, treeUri);
        return i;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPlaylistBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        folderUri = getIntent().getStringExtra(EXTRA_FOLDER);
        treeUri = getIntent().getStringExtra(EXTRA_TREE);

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.toolbar.setOnMenuItemClickListener(this::onMenu);
        binding.list.setLayoutManager(new LinearLayoutManager(this));

        DownloadManager.get(this).addListener(this);
        load();
    }

    @Override
    protected void onDestroy() {
        DownloadManager.get(this).removeListener(this);
        DownloadManager.get(this).flushNow();
        super.onDestroy();
    }

    private void load() {
        binding.loading.setVisibility(View.VISIBLE);
        Async.io(() -> {
            Playlist attached = DownloadManager.get(this).attached(folderUri);
            if (attached != null) return attached;
            Playlist loaded = PlaylistStore.load(this, Uri.parse(folderUri));
            return DownloadManager.get(this).attach(loaded);
        }, result -> {
            binding.loading.setVisibility(View.GONE);
            if (!result.ok() || result.value == null) {
                Snackbars.show(binding.getRoot(), getString(R.string.load_failed, result.message()));
                return;
            }
            playlist = result.value;
            binding.toolbar.setTitle(playlist.title);

            adapter = new TrackAdapter(playlist.tracks, this);
            ItemTouchHelper helper = new ItemTouchHelper(new ReorderCallback(adapter));
            adapter.setTouchHelper(helper);
            binding.list.setAdapter(adapter);
            helper.attachToRecyclerView(binding.list);

            updateStatus(DownloadManager.get(this).remaining(),
                    DownloadManager.get(this).activeCount());
            refreshRegistryCounts();
        });
    }

    private boolean onMenu(android.view.MenuItem item) {
        if (playlist == null) return false;
        int id = item.getItemId();

        if (id == R.id.action_download_all) {
            DownloadManager dm = DownloadManager.get(this);
            dm.enqueue(playlist, playlist.pendingOrFailed());
            DownloadService.start(this);
            if (adapter != null) adapter.notifyDataSetChanged();
            return true;
        }
        if (id == R.id.action_cancel_downloads) {
            DownloadManager.get(this).cancelAll();
            if (adapter != null) adapter.notifyDataSetChanged();
            return true;
        }
        if (id == R.id.action_open_source) {
            if (playlist.sourceUrl != null) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(playlist.sourceUrl)));
            }
            return true;
        }
        if (id == R.id.action_delete_playlist) {
            confirmDeletePlaylist();
            return true;
        }
        return false;
    }

    private void confirmDeletePlaylist() {
        final Playlist p = playlist;
        if (p == null) return;

        android.widget.CheckBox alsoFiles = new android.widget.CheckBox(this);
        alsoFiles.setText(R.string.delete_playlist_and_files);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        alsoFiles.setPadding(pad, pad / 2, pad, 0);

        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.delete_playlist_title, p.title))
                .setMessage(R.string.delete_playlist_message)
                .setView(alsoFiles)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.action_delete_playlist, (d, w) -> {
                    boolean deleteFiles = alsoFiles.isChecked();
                    Async.io(() -> {
                        if (deleteFiles) PlaylistStore.deleteFolder(this, p);
                        LibraryRegistry reg = LibraryRegistry.load(this);
                        reg.remove(p.folderUri);
                        reg.save(this);
                        return true;
                    }, r -> finish());
                })
                .show();
    }

    @Override
    public void onTrackClicked(Track track) {
        if (playlist == null) return;

        boolean hasFile = track.file != null;
        String[] options = hasFile
                ? new String[]{getString(R.string.redownload),
                               getString(R.string.remove_from_playlist),
                               getString(R.string.remove_and_delete_file)}
                : new String[]{getString(R.string.redownload),
                               getString(R.string.remove_from_playlist)};

        new MaterialAlertDialogBuilder(this)
                .setTitle(track.displayName())
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        redownload(track);
                    } else if (which == 1) {
                        removeTrack(track, false);
                    } else {
                        removeTrack(track, true);
                    }
                })
                .show();
    }

    private void redownload(Track track) {
        if (playlist == null || track.url == null) return;
        DownloadManager dm = DownloadManager.get(this);
        synchronized (playlist) {
            track.state = TrackState.PENDING;
            track.error = null;
        }
        dm.enqueue(playlist, Collections.singletonList(track));
        DownloadService.start(this);
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void removeTrack(Track track, boolean deleteFile) {
        final Playlist p = playlist;
        if (p == null) return;

        Async.io(() -> {
            if (deleteFile) PlaylistStore.deleteAudio(this, p, track);
            synchronized (p) {
                p.remove(track);
                PlaylistStore.save(this, p);
            }
            return true;
        }, r -> {
            if (!r.ok()) {
                Snackbars.show(binding.getRoot(), getString(R.string.save_failed, r.message()));
                return;
            }
            if (adapter != null) adapter.notifyDataSetChanged();
            refreshRegistryCounts();
        });
    }

    @Override
    public void onReorderCommitted() {
        final Playlist p = playlist;
        if (p == null) return;
        Async.io(() -> {
            synchronized (p) {
                p.renumber();
                PlaylistStore.save(this, p);
            }
            return true;
        }, r -> {
            if (!r.ok()) {
                Snackbars.show(binding.getRoot(), getString(R.string.save_failed, r.message()));
            }
        });
    }

    private void refreshRegistryCounts() {
        final Playlist p = playlist;
        if (p == null || treeUri == null) return;
        Async.io(() -> {
            LibraryRegistry reg = LibraryRegistry.load(this);
            synchronized (p) {
                reg.put(p, Uri.parse(treeUri));
            }
            reg.touch(p.folderUri);
            reg.save(this);
            return true;
        }, r -> { });
    }

    private void updateStatus(int remaining, int active) {
        if (remaining + active == 0) {
            binding.status.setVisibility(View.GONE);
        } else {
            binding.status.setVisibility(View.VISIBLE);
            binding.status.setText(getString(R.string.queue_status, active, remaining));
        }
    }

    @Override
    public void onTrackProgress(String folderUri, String videoId, float percent, long eta) {
        if (adapter != null && this.folderUri.equals(folderUri)) {
            adapter.setProgress(videoId, percent);
        }
    }

    @Override
    public void onTrackFinished(String folderUri, String videoId, TrackState state, String error) {
        if (adapter != null && this.folderUri.equals(folderUri)) {
            adapter.clearProgress(videoId);
            refreshRegistryCounts();
        }
    }

    @Override
    public void onQueueChanged(int remaining, int active) {
        updateStatus(remaining, active);
    }
}
