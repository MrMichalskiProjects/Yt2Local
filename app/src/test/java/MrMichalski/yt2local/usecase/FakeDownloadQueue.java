package MrMichalski.yt2local.usecase;

import java.util.ArrayList;
import java.util.List;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

final class FakeDownloadQueue implements DownloadQueue {

    final List<Track> enqueued = new ArrayList<>();
    final List<Track> cancelled = new ArrayList<>();

    @Override
    public void enqueue(Playlist playlist, Track track) {
        enqueued.add(track);
    }

    @Override
    public void cancel(Playlist playlist, Track track) {
        cancelled.add(track);
    }
}
