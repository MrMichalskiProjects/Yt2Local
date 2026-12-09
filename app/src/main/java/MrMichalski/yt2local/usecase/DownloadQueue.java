package MrMichalski.yt2local.usecase;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

public interface DownloadQueue {

    void enqueue(Playlist playlist, Track track);

    void cancel(Playlist playlist, Track track);
}
