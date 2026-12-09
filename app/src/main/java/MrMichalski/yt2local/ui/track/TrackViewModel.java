package MrMichalski.yt2local.ui.track;

import android.app.Application;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.engine.DownloadManager;
import MrMichalski.yt2local.engine.UrlImageSource;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.store.PickedDocument;
import MrMichalski.yt2local.ui.CoverArtCache;
import MrMichalski.yt2local.ui.PlaylistSessions;
import MrMichalski.yt2local.usecase.ImageSource;
import MrMichalski.yt2local.usecase.PickedImageSource;
import MrMichalski.yt2local.usecase.RemoveTrack;
import MrMichalski.yt2local.usecase.SwapUndo;
import MrMichalski.yt2local.usecase.TrackException;
import MrMichalski.yt2local.util.Async;

public final class TrackViewModel extends AndroidViewModel
        implements DownloadManager.TrackListener {

    private static final String KEY_TRACK_ID = "trackId";
    private static final String KEY_CHANGED_IDS = "changedIds";

    private final SavedStateHandle saved;
    private final DownloadManager downloads;

    private final MutableLiveData<Track> track = new MutableLiveData<>();
    private final MutableLiveData<Float> progress = new MutableLiveData<>(-1f);
    private final MutableLiveData<Boolean> busy = new MutableLiveData<>(false);
    private final MutableLiveData<SwapUndo> undo = new MutableLiveData<>();
    private final MutableLiveData<OneShot<String>> messages = new MutableLiveData<>();
    private final MutableLiveData<OneShot<String>> finished = new MutableLiveData<>();
    private final MutableLiveData<TrackResult.Outcome> result = new MutableLiveData<>();

    private final Set<String> changedIds = new LinkedHashSet<>();
    @Nullable private String folderUri;
    @Nullable private Playlist playlist;
    @Nullable private TrackDependencies deps;
    @Nullable private Track undoTrack;
    @Nullable private Uri pendingSwap;
    private int running;
    private boolean started;

    public TrackViewModel(Application app, SavedStateHandle saved) {
        super(app);
        this.saved = saved;
        ArrayList<String> ids = saved.get(KEY_CHANGED_IDS);
        if (ids != null) changedIds.addAll(ids);
        downloads = DownloadManager.get(app);
        downloads.addTrackListener(this);
    }

    LiveData<Track> track() {
        return track;
    }

    LiveData<Float> progress() {
        return progress;
    }

    LiveData<Boolean> busy() {
        return busy;
    }

    LiveData<SwapUndo> undo() {
        return undo;
    }

    LiveData<OneShot<String>> messages() {
        return messages;
    }

    LiveData<OneShot<String>> finished() {
        return finished;
    }

    LiveData<TrackResult.Outcome> result() {
        return result;
    }

    @Nullable
    Track current() {
        return track.getValue();
    }

    @Nullable
    Playlist playlist() {
        return playlist;
    }

    float currentProgress() {
        Float value = progress.getValue();
        return value == null ? -1f : value;
    }

    void start(TrackResult.Request request) {
        if (started) return;
        started = true;
        folderUri = request.folderUri;
        String savedId = saved.get(KEY_TRACK_ID);
        String trackId = savedId != null ? savedId : request.trackId;
        if (!changedIds.isEmpty()) publish(false, -1);

        Application app = getApplication();
        begin();
        Async.io(() -> PlaylistSessions.loadOrAttach(app, request.folderUri), r -> {
            end();
            if (!r.ok() || r.value == null) {
                finish(app.getString(R.string.load_failed, r.message()));
                return;
            }
            Playlist p = r.value;
            Track t;
            synchronized (p) {
                t = p.findById(trackId);
            }
            if (t == null) {
                finish(app.getString(R.string.track_not_found));
                return;
            }
            playlist = p;
            deps = TrackDependencies.create(app, p);
            show(t);
            if (pendingSwap != null) {
                Uri source = pendingSwap;
                pendingSwap = null;
                swapRecordingFromFile(source);
            }
        });
    }

    @Nullable
    Track neighbor(int delta) {
        Playlist p = playlist;
        Track t = current();
        if (p == null || t == null) return null;
        synchronized (p) {
            return p.neighbor(t, delta);
        }
    }

    void moveBy(int delta) {
        Track next = neighbor(delta);
        if (next == null) return;
        pendingSwap = null;
        progress.setValue(-1f);
        show(next);
    }

    void saveEdits(Track t, String name, String author) {
        Playlist p = playlist;
        TrackDependencies d = deps;
        if (p == null || d == null) return;
        run(() -> {
            d.editTrack.apply(p, t, name, author);
            return true;
        }, R.string.save_failed, ok -> {
            markChanged(t);
            refresh(t);
        });
    }

    void download(Track t) {
        Playlist p = playlist;
        TrackDependencies d = deps;
        if (p == null || d == null || !d.downloadTrack.start(p, t)) return;
        queued(t);
    }

    void cancelDownload(Track t) {
        Playlist p = playlist;
        TrackDependencies d = deps;
        if (p == null || d == null) return;
        d.downloadTrack.cancel(p, t);
        queued(t);
    }

    void swapRecordingFromUrl(Track t, String url) {
        Playlist p = playlist;
        TrackDependencies d = deps;
        if (p == null || d == null) return;
        d.swapRecording.fromUrl(p, t, url);
        queued(t);
    }

    void swapRecordingFromFile(Uri uri) {
        Playlist p = playlist;
        TrackDependencies d = deps;
        Track t = current();
        if (p == null || d == null || t == null) {
            pendingSwap = uri;
            return;
        }
        markChanged(t);
        PickedDocument source = new PickedDocument(getApplication(), uri);
        run(() -> d.swapRecording.fromFile(p, t, source), R.string.swap_failed, swapUndo -> {
            coverChanged(p, t);
            if (swapUndo == null) {
                message(R.string.swap_done);
            } else {
                undoTrack = t;
                undo.setValue(swapUndo);
            }
        });
    }

    void swapCoverArtFromUrl(String url) {
        swapCoverArt(new UrlImageSource(url));
    }

    void swapCoverArtFromFile(Uri uri) {
        swapCoverArt(new PickedImageSource(new PickedDocument(getApplication(), uri)));
    }

    private void swapCoverArt(ImageSource source) {
        Playlist p = playlist;
        TrackDependencies d = deps;
        Track t = current();
        if (p == null || d == null || t == null) return;
        run(() -> {
            d.swapCoverArt.swap(p, t, source);
            return true;
        }, R.string.cover_art_swap_failed, ok -> {
            markChanged(t);
            coverChanged(p, t);
            message(R.string.cover_art_swap_done);
        });
    }

    void keepOldRecording() {
        clearUndo();
        message(R.string.swap_done);
    }

    void dismissUndo() {
        clearUndo();
    }

    void deleteOldRecording() {
        SwapUndo u = undo.getValue();
        TrackDependencies d = deps;
        clearUndo();
        if (u == null || d == null) return;
        run(() -> {
            d.revertSwap.discard(u);
            return true;
        }, R.string.swap_delete_failed, ok -> {
        });
    }

    void revertSwap() {
        SwapUndo u = undo.getValue();
        Track t = undoTrack;
        Playlist p = playlist;
        TrackDependencies d = deps;
        clearUndo();
        if (u == null || t == null || p == null || d == null) return;
        run(() -> {
            d.revertSwap.revert(p, t, u);
            return true;
        }, R.string.swap_revert_failed, ok -> {
            markChanged(t);
            coverChanged(p, t);
            message(R.string.swap_reverted);
        });
    }

    void forget(Track t, @StringRes int doneMessage) {
        TrackDependencies d = deps;
        if (d != null) remove(t, d.forgetTrack, R.string.forget_failed, doneMessage);
    }

    void delete(Track t) {
        TrackDependencies d = deps;
        if (d != null) remove(t, d.deleteTrack, R.string.delete_failed, R.string.delete_done);
    }

    private void remove(Track t, RemoveTrack removeTrack, @StringRes int failure,
                        @StringRes int doneMessage) {
        Playlist p = playlist;
        if (p == null) return;
        run(() -> removeTrack.remove(p, t), failure, position -> {
            publish(true, position == null ? -1 : position);
            finish(getApplication().getString(doneMessage));
        });
    }

    @Override
    public void onTrackProgress(String folder, String trackId, float percent, long eta) {
        if (isCurrent(folder, trackId)) progress.setValue(percent);
    }

    @Override
    public void onTrackFinished(String folder, String trackId, TrackState state,
                                @Nullable String error) {
        if (!isCurrent(folder, trackId)) return;
        Track t = current();
        Playlist p = playlist;
        progress.setValue(-1f);
        if (t == null) return;
        if (state == TrackState.DOWNLOADED && p != null) {
            markChanged(t);
            coverChanged(p, t);
        } else {
            refresh(t);
        }
    }

    @Override
    protected void onCleared() {
        downloads.removeTrackListener(this);
    }

    private boolean isCurrent(String folder, String trackId) {
        Track t = current();
        return t != null && folder.equals(folderUri) && trackId.equals(t.id);
    }

    private void show(Track t) {
        saved.set(KEY_TRACK_ID, t.id);
        track.setValue(t);
    }

    private void refresh(Track t) {
        if (t == current()) track.setValue(t);
    }

    private void queued(Track t) {
        if (t == current()) progress.setValue(-1f);
        markChanged(t);
        refresh(t);
    }

    private void coverChanged(Playlist p, Track t) {
        if (t.file != null) CoverArtCache.invalidateFile(p.folderUri, t.file);
        refresh(t);
    }

    private void clearUndo() {
        undoTrack = null;
        undo.setValue(null);
    }

    private void markChanged(Track t) {
        changedIds.add(t.id);
        saved.set(KEY_CHANGED_IDS, new ArrayList<>(changedIds));
        publish(false, -1);
    }

    private void publish(boolean removed, int position) {
        result.setValue(new TrackResult.Outcome(changedIds, removed, position));
    }

    private void message(@StringRes int text) {
        messages.setValue(new OneShot<>(getApplication().getString(text)));
    }

    private void finish(String text) {
        finished.setValue(new OneShot<>(text));
    }

    private <T> void run(Callable<T> work, @StringRes int failure, Consumer<T> success) {
        begin();
        Async.io(work, r -> {
            end();
            if (!r.ok()) {
                messages.setValue(new OneShot<>(getApplication().getString(failure, describe(r))));
                return;
            }
            success.accept(r.value);
        });
    }

    private void begin() {
        running++;
        busy.setValue(true);
    }

    private void end() {
        running = Math.max(0, running - 1);
        busy.setValue(running > 0);
    }

    private String describe(Async.Result<?> r) {
        if (r.error instanceof TrackException e) {
            return switch (e.reason) {
                case NOT_DOWNLOADED ->
                        getApplication().getString(R.string.cover_art_not_downloaded);
                case UNSUPPORTED_FORMAT ->
                        getApplication().getString(R.string.tags_unsupported, e.detail);
            };
        }
        return r.message();
    }
}
