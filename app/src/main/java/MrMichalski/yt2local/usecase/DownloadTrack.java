package MrMichalski.yt2local.usecase;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

public final class DownloadTrack {

    private final DownloadQueue queue;

    public DownloadTrack(DownloadQueue queue) {
        this.queue = queue;
    }

    public boolean start(Playlist playlist, Track track) {
        synchronized (playlist) {
            if (!track.prepareDownload()) return false;
        }
        queue.enqueue(playlist, track);
        return true;
    }

    public void cancel(Playlist playlist, Track track) {
        queue.cancel(playlist, track);
    }
}
