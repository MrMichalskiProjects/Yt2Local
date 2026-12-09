package MrMichalski.yt2local.usecase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import static java.nio.charset.StandardCharsets.UTF_8;

import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.Collections;

import MrMichalski.yt2local.model.Origin;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

public class RemoveTrackTest {

    private final FakeAudioFolder folder = new FakeAudioFolder();
    private final FakePlaylistWriter writer = new FakePlaylistWriter();
    private final RemoveTrack forget = new RemoveTrack(writer, new ForgetAudio(folder));
    private final RemoveTrack delete = new RemoveTrack(writer, new DeleteAudio(folder));
    private Track track;
    private Playlist playlist;

    @Before
    public void setUp() {
        track = Fixtures.downloadedRemoteTrack();
        playlist = Fixtures.playlistWith(track);
        folder.put(Fixtures.OLD_FILE, "old");
    }

    @Test
    public void forgetMovesAudioAddsTombstoneAndRemovesTrack() throws Exception {
        assertEquals(0, forget.remove(playlist, track));

        assertTrue(playlist.tracks.isEmpty());
        assertTrue(folder.files.isEmpty());
        assertEquals("old", new String(
                folder.subfolder(Playlist.FORGOTTEN_FOLDER).get(Fixtures.OLD_FILE), UTF_8));
        assertEquals(1, playlist.removed.size());
        assertEquals(Fixtures.KEY, playlist.removed.get(0).key);
        assertEquals(1, writer.saves);
    }

    @Test
    public void deleteRemovesAudioAndTrack() throws Exception {
        delete.remove(playlist, track);

        assertTrue(playlist.tracks.isEmpty());
        assertTrue(folder.files.isEmpty());
        assertEquals(1, playlist.removed.size());
    }

    @Test
    public void failedDeleteKeepsTrackAndAddsNoTombstone() {
        folder.undeletable.add(Fixtures.OLD_FILE);

        assertThrows(IOException.class, () -> delete.remove(playlist, track));
        assertEquals(Collections.singletonList(track), playlist.tracks);
        assertTrue(playlist.removed.isEmpty());
        assertEquals(Collections.singleton(Fixtures.OLD_FILE), folder.files.keySet());
        assertEquals(0, writer.saves);
    }

    @Test
    public void manualTrackWithoutFileIsRemovedWithoutTombstone() throws Exception {
        track.origin = Origin.manual("now");
        track.file = null;

        delete.remove(playlist, track);

        assertTrue(playlist.tracks.isEmpty());
        assertTrue(playlist.removed.isEmpty());
        assertEquals(Collections.singleton(Fixtures.OLD_FILE), folder.files.keySet());
    }
}
