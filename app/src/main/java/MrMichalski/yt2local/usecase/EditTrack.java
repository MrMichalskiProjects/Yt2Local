package MrMichalski.yt2local.usecase;

import java.io.IOException;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

public final class EditTrack {

    private final PlaylistWriter writer;
    private final String untitled;

    public EditTrack(PlaylistWriter writer, String untitled) {
        this.writer = writer;
        this.untitled = untitled;
    }

    public void apply(Playlist playlist, Track track, String name, String author)
            throws IOException {
        String title = name.trim().isEmpty() ? untitled : name.trim();
        String artist = author.trim().isEmpty() ? null : author.trim();
        synchronized (playlist) {
            track.rename(title, artist);
            writer.save(playlist);
        }
    }
}
