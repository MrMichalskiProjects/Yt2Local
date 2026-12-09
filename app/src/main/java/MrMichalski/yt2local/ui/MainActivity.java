package MrMichalski.yt2local.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.ActivityMainBinding;
import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.store.LibraryRegistry;
import MrMichalski.yt2local.store.PlaylistStore;
import MrMichalski.yt2local.util.Async;

public class MainActivity extends AppCompatActivity
        implements PlaylistAdapter.OnClick, DownloadManager.TrackListener,
        DownloadManager.QueueListener {

    private ActivityMainBinding binding;
    private PlaylistAdapter adapter;
    private LibraryRegistry registry;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        adapter = new PlaylistAdapter(this);
        binding.list.setLayoutManager(new LinearLayoutManager(this));
        binding.list.setAdapter(adapter);

        binding.fab.setOnClickListener(v ->
                startActivity(new Intent(this, AddPlaylistActivity.class)));

        binding.toolbar.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_settings) {
                startActivity(new Intent(this, SettingsActivity.class));
                return true;
            }
            if (id == R.id.action_refresh) {
                rescanAll();
                return true;
            }
            return false;
        });

        DownloadManager.get(this).addTrackListener(this);
        DownloadManager.get(this).addQueueListener(this);
        askForNotificationPermission();
    }

    private void askForNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS);
    }

    private final ActivityResultLauncher<String> requestNotifications = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
            });

    @Override
    protected void onResume() {
        super.onResume();
        registry = LibraryRegistry.load(this);
        render();
    }

    @Override
    protected void onDestroy() {
        DownloadManager.get(this).removeTrackListener(this);
        DownloadManager.get(this).removeQueueListener(this);
        super.onDestroy();
    }

    private void render() {
        adapter.submit(registry.entries());
        binding.empty.setVisibility(registry.entries().isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void rescanAll() {
        binding.busy.setVisibility(View.VISIBLE);
        Async.io(() -> {
            LibraryRegistry reg = LibraryRegistry.load(this);
            reg.prune(this);
            for (LibraryRegistry.Entry e : new java.util.ArrayList<>(reg.entries())) {
                try {
                    Playlist p = PlaylistStore.load(this, e.folder());
                    reg.put(p, e.tree());
                } catch (Exception ignored) {
                }
            }
            reg.save(this);
            return reg;
        }, result -> {
            binding.busy.setVisibility(View.GONE);
            if (result.ok() && result.value != null) {
                registry = result.value;
                render();
            } else {
                Snackbars.show(binding.getRoot(), getString(R.string.load_failed, result.message()));
            }
        });
    }

    @Override
    public void onPlaylistClicked(LibraryRegistry.Entry entry) {
        startActivity(PlaylistActivity.intent(this, entry.folderUri, entry.treeUri));
    }

    @Override
    public void onTrackFinished(String folderUri, String trackId, TrackState state, String error) {
        if (registry == null) return;
        Playlist p = DownloadManager.get(this).attached(folderUri);
        LibraryRegistry.Entry e = registry.find(folderUri);
        if (p == null || e == null) return;
        synchronized (p) {
            e.trackCount = p.tracks.size();
            e.downloadedCount = p.countDownloaded();
        }
        render();
    }

    @Override
    public void onQueueChanged(int remaining, int active) {
        binding.busy.setVisibility(remaining + active > 0 ? View.VISIBLE : View.GONE);
    }
}
