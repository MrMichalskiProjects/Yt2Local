package MrMichalski.yt2local.engine;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;

import MrMichalski.yt2local.model.FileNames;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.store.PlaylistStore;
import MrMichalski.yt2local.store.Timestamps;

import com.yausername.youtubedl_android.YoutubeDL;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class DownloadManager {

    private static final String TAG = "DownloadManager";
    private static final long FLUSH_INTERVAL_SEC = 5;

    private static volatile DownloadManager instance;

    private final Context appContext;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<TrackListener> trackListeners =
            new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<QueueListener> queueListeners =
            new CopyOnWriteArrayList<>();

    private final ThreadPoolExecutor workers;
    private final ScheduledExecutorService writer =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "playlist-writer");
                t.setDaemon(true);
                return t;
            });

    private final Map<String, Session> sessions = new LinkedHashMap<>();
    private final Set<String> cancelled = ConcurrentHashMap.newKeySet();
    private final AtomicInteger queued = new AtomicInteger();
    private final AtomicInteger active = new AtomicInteger();
    private final AtomicLong generation = new AtomicLong();

    public interface TrackListener {
        default void onTrackProgress(String folderUri, String trackId, float percent,
                                     long etaSeconds) {
        }

        void onTrackFinished(String folderUri, String trackId, TrackState state,
                             @Nullable String error);
    }

    public interface QueueListener {
        void onQueueChanged(int remaining, int active);
    }

    private static final class Session {
        final Playlist playlist;
        boolean dirty;

        Session(Playlist playlist) {
            this.playlist = playlist;
        }
    }

    private DownloadManager(Context ctx) {
        this.appContext = ctx.getApplicationContext();
        int n = Settings.parallelism(appContext);
        this.workers = new ThreadPoolExecutor(n, n, 30, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, "yt-dl-worker");
            t.setDaemon(true);
            return t;
        });
        this.workers.allowCoreThreadTimeOut(true);
        this.writer.scheduleWithFixedDelay(this::flushDirty,
                FLUSH_INTERVAL_SEC, FLUSH_INTERVAL_SEC, TimeUnit.SECONDS);
    }

    public static DownloadManager get(Context ctx) {
        DownloadManager local = instance;
        if (local == null) {
            synchronized (DownloadManager.class) {
                local = instance;
                if (local == null) {
                    local = new DownloadManager(ctx);
                    instance = local;
                }
            }
        }
        return local;
    }

    public void addTrackListener(TrackListener l) {
        trackListeners.add(l);
    }

    public void removeTrackListener(TrackListener l) {
        trackListeners.remove(l);
    }

    public void addQueueListener(QueueListener l) {
        queueListeners.add(l);
    }

    public void removeQueueListener(QueueListener l) {
        queueListeners.remove(l);
    }

    public void setParallelism(int n) {
        n = Math.max(Settings.MIN_PARALLELISM, Math.min(Settings.MAX_PARALLELISM, n));
        if (n > workers.getMaximumPoolSize()) {
            workers.setMaximumPoolSize(n);
            workers.setCorePoolSize(n);
        } else {
            workers.setCorePoolSize(n);
            workers.setMaximumPoolSize(n);
        }
        Settings.setParallelism(appContext, n);
    }

    public int remaining() {
        return queued.get();
    }

    public int activeCount() {
        return active.get();
    }

    public boolean isBusy() {
        return queued.get() > 0 || active.get() > 0;
    }

    public synchronized Playlist attach(Playlist playlist) {
        Session existing = sessions.get(playlist.folderUri);
        if (existing != null) return existing.playlist;
        sessions.put(playlist.folderUri, new Session(playlist));
        return playlist;
    }

    @Nullable
    public synchronized Playlist attached(String folderUri) {
        Session s = sessions.get(folderUri);
        return s == null ? null : s.playlist;
    }

    public void enqueue(Playlist playlist, List<Track> tracks) {
        long gen = generation.get();
        Playlist shared = attach(playlist);
        List<Track> toRun = new ArrayList<>(tracks.size());
        synchronized (shared) {
            for (Track requested : tracks) {
                Track t = shared.findById(requested.id);
                if (t == null || t.state == TrackState.DOWNLOADING || t.isDownloaded()) continue;
                if (t.media == null || !t.media.hasUrl()) continue;
                t.state = TrackState.DOWNLOADING;
                t.error = null;
                toRun.add(t);
            }
        }
        if (toRun.isEmpty()) return;

        queued.addAndGet(toRun.size());
        notifyQueue();
        for (Track t : toRun) {
            workers.execute(() -> runTask(shared, t, gen));
        }
    }

    private void runTask(Playlist playlist, Track track, long gen) {
        if (gen != generation.get() || cancelled.remove(processId(playlist, track))) {
            skipTask(playlist, track);
            return;
        }
        queued.decrementAndGet();
        active.incrementAndGet();
        notifyQueue();
        try {
            runOne(playlist, track);
        } finally {
            active.decrementAndGet();
            notifyQueue();
        }
    }

    private void skipTask(Playlist playlist, Track track) {
        synchronized (playlist) {
            if (track.state == TrackState.DOWNLOADING) {
                track.state = TrackState.PENDING;
                track.error = null;
            }
        }
        markDirty(playlist);
        queued.decrementAndGet();
        notifyQueue();
    }

    public void cancel(Playlist playlist, Track track) {
        Playlist shared = attach(playlist);
        Track t = shared.findById(track.id);
        if (t == null) return;

        String pid = processId(shared, t);
        synchronized (shared) {
            if (t.state != TrackState.DOWNLOADING) return;
            cancelled.add(pid);
            t.state = TrackState.PENDING;
            t.error = null;
        }

        Ytdlp.cancel(pid);
        markDirty(shared);
        notifyFinished(shared.folderUri, t.id, TrackState.PENDING, null);
        notifyQueue();
        writer.execute(this::flushDirty);
    }

    public void cancelAll() {
        generation.incrementAndGet();
        cancelled.clear();
        synchronized (this) {
            for (Session s : sessions.values()) {
                synchronized (s.playlist) {
                    for (Track t : s.playlist.tracks) {
                        if (t.state == TrackState.DOWNLOADING) {
                            Ytdlp.cancel(processId(s.playlist, t));
                            t.state = TrackState.PENDING;
                            s.dirty = true;
                        }
                    }
                }
            }
        }
        notifyQueue();
        writer.execute(this::flushDirty);
    }

    private void runOne(Playlist playlist, Track track) {
        String pid = processId(playlist, track);
        if (cancelled.remove(pid)) {
            synchronized (playlist) {
                if (track.state == TrackState.DOWNLOADING) {
                    track.state = TrackState.PENDING;
                    track.error = null;
                }
            }
            markDirty(playlist);
            notifyFinished(playlist.folderUri, track.id, TrackState.PENDING, null);
            return;
        }

        File temp = new File(new File(appContext.getCacheDir(), "dl"), pid);
        TrackState result = TrackState.FAILED;
        String error = null;

        try {
            Ytdlp.ensureInit(appContext);

            Ytdlp.Downloaded downloaded = Ytdlp.download(
                    track.media.url, temp, pid, Settings.sleepRequests(appContext),
                    (percent, eta, line) -> notifyProgress(playlist.folderUri, track.id,
                            percent, eta));

            File media = prepareDownloadedMedia(track, temp, downloaded.file);

            String previousFile;
            synchronized (playlist) {
                previousFile = track.file;
            }
            if (track.keepPreviousFile && previousFile != null) {
                PlaylistStore.trashAudio(appContext, playlist, previousFile);
                track.keepPreviousFile = false;
            }

            String extension = FileNames.extensionOf(media.getName(), "m4a");
            String fileName;
            synchronized (playlist) {
                int position = playlist.tracks.indexOf(track);
                fileName = track.fileNameFor(position >= 0 ? position : 0, extension);
            }

            PlaylistStore.importAudio(appContext, playlist, media, fileName);

            synchronized (playlist) {
                if (track.file != null && !track.file.equals(fileName)) {
                    Track stale = new Track();
                    stale.file = track.file;
                    PlaylistStore.deleteAudio(appContext, playlist, stale);
                }
                track.file = fileName;
                track.bytes = media.length();
                track.format = downloaded.formatId;
                if (downloaded.sourceKey != null && track.media != null
                        && track.origin != null && track.media.key != null
                        && track.media.key.startsWith("url:")
                        && !track.media.key.equals(track.origin.key)) {
                    track.media.key = downloaded.sourceKey;
                }
                track.downloadedAt = Timestamps.now();
                track.state = TrackState.DOWNLOADED;
                track.error = null;
            }
            result = TrackState.DOWNLOADED;

        } catch (YoutubeDL.CanceledException e) {
            result = TrackState.PENDING;
            error = null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            result = TrackState.PENDING;
        } catch (Exception e) {
            error = shortMessage(e);
            Log.w(TAG, "download failed for " + track.id, e);
        } finally {
            synchronized (playlist) {
                if (result != TrackState.DOWNLOADED) {
                    track.state = result;
                    track.error = error;
                }
            }
            markDirty(playlist);
            cancelled.remove(pid);
            deleteRecursively(temp);
            notifyFinished(playlist.folderUri, track.id, result, error);
            if (!isBusy()) {
                writer.execute(this::flushDirty);
            }
        }
    }

    private File prepareDownloadedMedia(Track track, File downloadDir, File downloadedFile) {
        File media = downloadedFile;
        String extension = FileNames.extensionOf(media.getName(), "m4a");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && "webm".equals(extension)) {
            try {
                media = OggRemuxer.remux(media, downloadDir);
            } catch (Exception e) {
                Log.w(TAG, "could not remux " + media.getName() + " to Ogg", e);
            }
        }

        try {
            AudioTags.write(media, track.title, track.artist);
        } catch (Exception | LinkageError e) {
            Log.w(TAG, "could not tag " + media.getName(), e);
        }

        try {
            YoutubeCoverArt.Image cover = YoutubeCoverArt.fetch(track.media,
                    track.origin == null ? null : track.origin.upstream);
            if (cover != null) {
                AudioTags.writeArtwork(media, cover.bytes, cover.mime);
            }
        } catch (Exception | LinkageError e) {
            Log.w(TAG, "could not write cover art to " + media.getName(), e);
        }

        return media;
    }

    private static String processId(Playlist playlist, Track track) {
        return Integer.toHexString(playlist.folderUri.hashCode()) + "-" + track.id;
    }

    private synchronized void markDirty(Playlist playlist) {
        Session s = sessions.get(playlist.folderUri);
        if (s != null) s.dirty = true;
    }

    private void flushDirty() {
        List<Session> pending = new ArrayList<>();
        synchronized (this) {
            for (Session s : sessions.values()) {
                if (s.dirty) {
                    s.dirty = false;
                    pending.add(s);
                }
            }
        }
        for (Session s : pending) {
            try {
                synchronized (s.playlist) {
                    PlaylistStore.save(appContext, s.playlist);
                }
            } catch (Exception e) {
                synchronized (this) {
                    s.dirty = true;
                }
                Log.e(TAG, "could not save " + s.playlist.slug, e);
            }
        }
    }

    public void flushNow() {
        writer.execute(this::flushDirty);
    }

    private void notifyProgress(String folderUri, String trackId, float percent, long eta) {
        main.post(() -> {
            for (TrackListener l : trackListeners) {
                l.onTrackProgress(folderUri, trackId, percent, eta);
            }
        });
    }

    private void notifyFinished(String folderUri, String trackId, TrackState state, String error) {
        main.post(() -> {
            for (TrackListener l : trackListeners) {
                l.onTrackFinished(folderUri, trackId, state, error);
            }
        });
    }

    private void notifyQueue() {
        int r = queued.get();
        int a = active.get();
        main.post(() -> {
            for (QueueListener l : queueListeners) {
                l.onQueueChanged(r, a);
            }
        });
    }

    private static String shortMessage(Exception e) {
        String msg = e.getMessage();
        if (msg == null || msg.trim().isEmpty()) return e.getClass().getSimpleName();
        for (String line : msg.split("\n")) {
            String s = line.trim();
            if (s.startsWith("ERROR:")) return s.substring(6).trim();
        }
        String first = msg.trim().split("\n")[0];
        return first.length() > 300 ? first.substring(0, 300) + "..." : first;
    }

    private static void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) {
                deleteRecursively(c);
            }
        }
        f.delete();
    }
}
