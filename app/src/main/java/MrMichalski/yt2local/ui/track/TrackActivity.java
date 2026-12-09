package MrMichalski.yt2local.ui.track;

import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.databinding.ActivityTrackBinding;
import MrMichalski.yt2local.engine.AudioTags;
import MrMichalski.yt2local.model.FileNames;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Remote;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.store.PlaylistStore;
import MrMichalski.yt2local.ui.Snackbars;
import MrMichalski.yt2local.usecase.SwapUndo;

public class TrackActivity extends AppCompatActivity implements TrackScreen {

    private ActivityTrackBinding binding;
    private TrackViewModel vm;
    private TrackDialogs dialogs;
    private TrackMenu menu;
    private TrackStatusBinder status;
    private CoverArtPresenter cover;
    private SwipeNavigator swipe;
    @Nullable private AlertDialog undoDialog;

    private final ActivityResultLauncher<String[]> pickAudio = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) vm.swapRecordingFromFile(uri);
            });

    private final ActivityResultLauncher<String[]> pickImage = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) vm.swapCoverArtFromFile(uri);
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityTrackBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        vm = new ViewModelProvider(this).get(TrackViewModel.class);
        dialogs = new TrackDialogs(this, binding.getRoot());
        menu = new TrackMenu(TrackActions.all());
        status = new TrackStatusBinder(binding.status, binding.progress);
        cover = new CoverArtPresenter(binding.content, binding.coverCard, binding.coverArt);
        swipe = new SwipeNavigator(this, binding.content, new SwipeNavigator.Callback() {
            @Override
            public boolean canMove(int delta) {
                return vm.neighbor(delta) != null;
            }

            @Override
            public void onMove(int delta) {
                vm.moveBy(delta);
                binding.scroll.scrollTo(0, 0);
            }
        });

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.toolbar.setOnMenuItemClickListener(item -> menu.dispatch(item, vm.current(), this));
        menu.prepare(binding.toolbar.getMenu(), null);

        observe();
        vm.start(TrackResult.requestOf(getIntent()));
    }

    private void observe() {
        vm.busy().observe(this, busy ->
                binding.loading.setVisibility(busy ? View.VISIBLE : View.GONE));
        vm.track().observe(this, this::render);
        vm.progress().observe(this, percent -> status.bind(vm.current(), percent));
        vm.undo().observe(this, this::showUndo);
        vm.result().observe(this, outcome -> setResult(RESULT_OK, TrackResult.toIntent(outcome)));
        vm.messages().observe(this, event -> {
            String message = event.take();
            if (message != null) Snackbars.show(binding.getRoot(), message);
        });
        vm.finished().observe(this, event -> {
            String message = event.take();
            if (message == null) return;
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (swipe != null) swipe.onTouchEvent(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onDestroy() {
        if (undoDialog != null) undoDialog.dismiss();
        if (cover != null) cover.release();
        super.onDestroy();
    }

    private void render(@Nullable Track t) {
        if (t == null) return;

        binding.toolbar.setTitle(t.title == null || t.title.isEmpty()
                ? getString(R.string.track_view_title)
                : t.title);
        binding.title.setText(t.title);
        binding.artist.setText(t.artist == null || t.artist.isEmpty()
                ? getString(R.string.track_unknown_artist)
                : t.artist);
        binding.origin.setText(originText(t));
        renderMetadataWarning(t);
        status.bind(t, vm.currentProgress());
        menu.prepare(binding.toolbar.getMenu(), t);

        Playlist p = vm.playlist();
        if (p != null) cover.show(p, t);
    }

    private String originText(Track t) {
        if (t.origin == null || t.origin.isManual()) {
            return getString(R.string.track_origin_manual);
        }
        Playlist p = vm.playlist();
        Remote remote = p == null ? null : p.remote(t.origin.remote);
        String name = remote != null && remote.title != null && !remote.title.isEmpty()
                ? remote.title : t.origin.remote;
        if (t.origin.isGone()) return getString(R.string.track_origin_gone, name);
        if (t.origin.isUnavailable()) {
            return getString(R.string.track_origin_unavailable_remote, name);
        }
        return getString(R.string.track_origin_remote, name);
    }

    private void renderMetadataWarning(Track t) {
        if (t.file == null || AudioTags.supportsFile(t.file)) {
            binding.metadataWarning.setVisibility(View.GONE);
            return;
        }
        binding.metadataWarning.setText(getString(R.string.metadata_unsupported,
                FileNames.extensionOf(t.file, "")));
        binding.metadataWarning.setVisibility(View.VISIBLE);
    }

    private void showUndo(@Nullable SwapUndo undo) {
        if (undoDialog != null) {
            undoDialog.dismiss();
            undoDialog = null;
        }
        if (undo == null) return;
        undoDialog = dialogs.swapResult(new TrackDialogs.UndoChoice() {
            @Override
            public void keep() {
                vm.keepOldRecording();
            }

            @Override
            public void deletePermanently() {
                vm.deleteOldRecording();
            }

            @Override
            public void revert() {
                vm.revertSwap();
            }

            @Override
            public void dismiss() {
                vm.dismissUndo();
            }
        });
    }

    @Override
    public void edit(Track track) {
        dialogs.edit(track, (name, author) -> vm.saveEdits(track, name, author));
    }

    @Override
    public void download(Track track) {
        vm.download(track);
    }

    @Override
    public void cancelDownload(Track track) {
        vm.cancelDownload(track);
    }

    @Override
    public void swapRecording(Track track) {
        int title = track.isDownloaded() ? R.string.swap_recording : R.string.insert_recording;
        dialogs.chooseSource(title,
                () -> dialogs.askForUrl(title, R.string.recording_url_hint,
                        url -> vm.swapRecordingFromUrl(track, url)),
                () -> pickAudio.launch(new String[]{"audio/*"}));
    }

    @Override
    public void swapCoverArt(Track track) {
        dialogs.chooseSource(R.string.swap_cover_art,
                () -> dialogs.askForUrl(R.string.swap_cover_art, R.string.cover_art_url_hint,
                        vm::swapCoverArtFromUrl),
                () -> pickImage.launch(new String[]{"image/*"}));
    }

    @Override
    public void remove(Track track) {
        Playlist p = vm.playlist();
        if (p == null) return;
        dialogs.remove(track, PlaylistStore.forgottenPath(p), new TrackDialogs.RemoveChoice() {
            @Override
            public void forget() {
                vm.forget(track, R.string.forget_done);
            }

            @Override
            public void delete() {
                vm.delete(track);
            }

            @Override
            public void remove() {
                vm.forget(track, R.string.remove_done);
            }
        });
    }
}
