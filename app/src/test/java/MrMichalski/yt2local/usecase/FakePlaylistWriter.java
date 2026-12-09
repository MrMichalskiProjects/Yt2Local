package MrMichalski.yt2local.usecase;

import MrMichalski.yt2local.model.Playlist;

final class FakePlaylistWriter implements PlaylistWriter {

    int saves;

    @Override
    public void save(Playlist playlist) {
        saves++;
    }
}
