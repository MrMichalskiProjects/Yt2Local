package MrMichalski.yt2local.usecase;

import java.io.IOException;

import MrMichalski.yt2local.model.Playlist;

public interface PlaylistWriter {

    void save(Playlist playlist) throws IOException;
}
