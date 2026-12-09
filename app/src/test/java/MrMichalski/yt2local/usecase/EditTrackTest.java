package MrMichalski.yt2local.usecase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

public class EditTrackTest {

    private final FakePlaylistWriter writer = new FakePlaylistWriter();
    private final EditTrack edit = new EditTrack(writer, "Untitled");
    private final Track track = Fixtures.downloadedRemoteTrack();
    private final Playlist playlist = Fixtures.playlistWith(track);

    @Test
    public void blankFieldsBecomeUntitledAndNoArtist() throws Exception {
        edit.apply(playlist, track, "  ", " ");

        assertEquals("Untitled", track.title);
        assertNull(track.artist);
        assertEquals(1, writer.saves);
    }

    @Test
    public void valuesAreTrimmedAndMarkedEdited() throws Exception {
        edit.apply(playlist, track, " New ", " Artist ");

        assertEquals("New", track.title);
        assertEquals("Artist", track.artist);
        assertTrue(track.hasEdited("title"));
        assertTrue(track.hasEdited("artist"));
    }
}
