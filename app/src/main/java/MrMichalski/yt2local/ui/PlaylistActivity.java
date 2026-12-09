package MrMichalski.yt2local.ui;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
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

public class PlaylistActivity extends AppCompatActivity
        implements TrackAdapter.Callbacks, DownloadManager.Listener {

    private static final String EXTRA_FOLDER = "folderUri";
    private static final String EXTRA_TREE = "treeUri";

    private ActivityPlaylistBinding binding;
    private TrackAdapter adapter;

    private String folderUri;
    private String treeUri;
    @Nullable private Playlist playlist;

    private final ActivityResultLauncher<Intent> trackView = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (adapter != null && result.getData() != null) {
                    Intent data = result.getData();
                    String trackId = data.getStringExtra(TrackActivity.RESULT_TRACK_ID);
                    String[] changedIds = data.getStringArrayExtra(TrackActivity.RESULT_CHANGED_IDS);
                    boolean removed = data.getBooleanExtra(TrackActivity.RESULT_REMOVED, false);
                    int position = data.getIntExtra(TrackActivity.RESULT_POSITION, -1);
                    if (changedIds != null) {
                        for (String id : changedIds) adapter.notifyTrackChanged(id);
                    } else if (trackId != null) {
                        adapter.notifyTrackChanged(trackId);
                    }
                    if (removed) adapter.notifyTrackRemoved(position);
                }
                sizeThumbnailCache();
                refreshRegistryCounts();
                if (playlist != null) {
                    updateStatus(DownloadManager.get(this).remaining(),
                            DownloadManager.get(this).activeCount());
                }
            });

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
        binding.list.getRecycledViewPool().setMaxRecycledViews(0, 40);

        DownloadManager.get(this).addListener(this);
        load();
    }

    @Override
    protected void onDestroy() {
        binding.fastScroller.detach();
        binding.list.setAdapter(null);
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
            android.view.MenuItem open = binding.toolbar.getMenu()
                    .findItem(R.id.action_open_source);
            if (open != null) open.setVisible(playlist.sourceUrl() != null);

            adapter = new TrackAdapter(this, playlist.tracks, playlist.folderUri, this);
            ItemTouchHelper helper = new ItemTouchHelper(
                    new ReorderCallback(adapter, binding.fastScroller::setSuppressed));
            adapter.setTouchHelper(helper);
            binding.list.setAdapter(adapter);
            binding.fastScroller.attachTo(binding.list);
            helper.attachToRecyclerView(binding.list);
            binding.fab.post(() -> {
                ViewGroup.MarginLayoutParams lp =
                        (ViewGroup.MarginLayoutParams) binding.fab.getLayoutParams();
                binding.fastScroller.setBottomInset(binding.fab.getHeight() + 2 * lp.bottomMargin);
            });
            sizeThumbnailCache();

            updateStatus(DownloadManager.get(this).remaining(),
                    DownloadManager.get(this).activeCount());
            refreshRegistryCounts();
        });
    }

    private void sizeThumbnailCache() {
        Playlist p = playlist;
        if (p == null || adapter == null) return;
        int tracks = 0;
        synchronized (p) {
            for (Track t : p.tracks) {
                if (t.file != null && t.state != TrackState.MISSING) tracks++;
            }
        }
        CoverArtCache.sizeThumbnailsFor(this, tracks, adapter.thumbSizePx());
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
            String source = playlist.sourceUrl();
            if (source != null) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(source)));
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
        trackView.launch(TrackActivity.intent(this, folderUri, track.id));
    }

    @Override
    public void onReorderCommitted() {
        final Playlist p = playlist;
        if (p == null) return;
        Async.io(() -> {
            synchronized (p) {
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
    public void onTrackProgress(String folderUri, String trackId, float percent, long eta) {
        if (adapter != null && this.folderUri.equals(folderUri)) {
            adapter.setProgress(trackId, percent);
        }
    }

    @Override
    public void onTrackFinished(String folderUri, String trackId, TrackState state, String error) {
        if (adapter == null || !this.folderUri.equals(folderUri)) return;

        adapter.clearProgress(trackId);
        sizeThumbnailCache();
        refreshRegistryCounts();
    }

    @Override
    public void onQueueChanged(int remaining, int active) {
        updateStatus(remaining, active);
    }
}
