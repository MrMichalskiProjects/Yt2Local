package MrMichalski.yt2local.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.net.URL;
import java.util.List;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.ActivityAddPlaylistBinding;
import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.engine.PlaylistResolver;
import MrMichalski.yt2local.engine.Ytdlp;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.UpstreamEntry;
import MrMichalski.yt2local.store.LibraryRegistry;
import MrMichalski.yt2local.store.PlaylistStore;
import MrMichalski.yt2local.store.Saf;
import MrMichalski.yt2local.util.Async;

public class AddPlaylistActivity extends AppCompatActivity {

    private ActivityAddPlaylistBinding binding;

    @Nullable private Uri treeUri;
    @Nullable private PlaylistResolver.Resolved resolved;

    private final ActivityResultLauncher<Uri> pickFolder = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(), uri -> {
                if (uri == null) return;
                getContentResolver().takePersistableUriPermission(uri, Saf.TAKE_FLAGS);
                treeUri = uri;
                binding.folderPath.setText(getString(R.string.save_to, Saf.describe(uri)));
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAddPlaylistBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.chooseFolder.setOnClickListener(v -> pickFolder.launch(lastUsedRoot()));
        binding.fetch.setOnClickListener(v -> fetch());
        binding.saveAndDownload.setOnClickListener(v -> save(true));
        binding.saveOnly.setOnClickListener(v -> save(false));

        prefillFrom(getIntent());
    }

    private void prefillFrom(@Nullable Intent intent) {
        if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
        String shared = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (shared != null && !shared.trim().isEmpty()) {
            binding.url.setText(shared.trim());
        }
    }

    @Nullable
    private Uri lastUsedRoot() {
        LibraryRegistry reg = LibraryRegistry.load(this);
        return reg.roots().isEmpty() ? null : Uri.parse(reg.roots().get(0));
    }

    private void fetch() {
        String url = binding.url.getText() == null ? "" : binding.url.getText().toString().trim();

        setBusy(true);
        binding.previewCard.setVisibility(View.GONE);

        Async.io(() -> {
            Ytdlp.ensureInit(this);
            return PlaylistResolver.resolve(url);
        }, result -> {
            setBusy(false);
            if (!result.ok() || result.value == null) {
                Snackbars.show(binding.getRoot(),
                        getString(R.string.fetch_failed, result.message()));
                return;
            }
            resolved = result.value;
            binding.previewTitle.setText(getString(R.string.fetched_summary,
                    resolved.title, availableCount(resolved.entries)));
            if (resolved.unavailableEntries > 0) {
                binding.previewNote.setText(
                        getString(R.string.fetched_unavailable, resolved.unavailableEntries));
                binding.previewNote.setVisibility(View.VISIBLE);
            } else {
                binding.previewNote.setVisibility(View.GONE);
            }
            binding.previewCard.setVisibility(View.VISIBLE);
        });
    }

    private static int availableCount(List<UpstreamEntry> entries) {
        int n = 0;
        for (UpstreamEntry e : entries) {
            if (e.available) n++;
        }
        return n;
    }

    private void save(boolean startDownloads) {
        if (resolved == null) return;
        if (treeUri == null) {
            Snackbars.show(binding.getRoot(), getString(R.string.error_need_folder));
            return;
        }

        final Uri tree = treeUri;
        final PlaylistResolver.Resolved r = resolved;
        setBusy(true);

        Async.io(() -> {
            Playlist p = PlaylistStore.create(this, Saf.treeRoot(tree),
                    r.title, r.provider, r.playlistId, r.url, r.entries);

            LibraryRegistry reg = LibraryRegistry.load(this);
            reg.rememberRoot(tree);
            reg.put(p, tree);
            reg.save(this);
            return p;
        }, result -> {
            setBusy(false);
            if (!result.ok() || result.value == null) {
                Snackbars.show(binding.getRoot(),
                        getString(R.string.save_failed, result.message()));
                return;
            }
            Playlist p = result.value;
            if (startDownloads) {
                DownloadManager dm = DownloadManager.get(this);
                Playlist shared = dm.attach(p);
                dm.enqueue(shared, shared.pendingOrFailed());
                DownloadService.start(this);
            }
            startActivity(PlaylistActivity.intent(this, p.folderUri, tree.toString()));
            finish();
        });
    }

    private void setBusy(boolean busy) {
        binding.busy.setVisibility(busy ? View.VISIBLE : View.GONE);
        binding.fetch.setEnabled(!busy);
        binding.saveAndDownload.setEnabled(!busy);
        binding.saveOnly.setEnabled(!busy);
        binding.chooseFolder.setEnabled(!busy);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        prefillFrom(intent);
    }
}
