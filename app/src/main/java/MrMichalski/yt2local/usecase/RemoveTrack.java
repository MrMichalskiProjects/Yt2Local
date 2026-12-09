package MrMichalski.yt2local.usecase;

import java.io.IOException;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.store.Timestamps;

public final class RemoveTrack {

    private final PlaylistWriter writer;
    private final AudioDisposal disposal;

    public RemoveTrack(PlaylistWriter writer, AudioDisposal disposal) {
        this.writer = writer;
        this.disposal = disposal;
    }

    public int remove(Playlist playlist, Track track) throws IOException {
        String file;
        synchronized (playlist) {
            file = track.file;
        }
        if (file != null) disposal.dispose(file);

        synchronized (playlist) {
            int position = playlist.tracks.indexOf(track);
            playlist.addTombstoneFor(track, Timestamps.now());
            playlist.remove(track);
            writer.save(playlist);
            return position;
        }
    }
}
