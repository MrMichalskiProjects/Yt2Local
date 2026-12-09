package MrMichalski.yt2local.usecase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.util.Collections;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;

public class RevertSwapTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final FakeAudioFolder folder = new FakeAudioFolder();
    private final FakePlaylistWriter writer = new FakePlaylistWriter();
    private Track track;
    private Playlist playlist;
    private RevertSwap revert;
    private SwapUndo undo;

    @Before
    public void setUp() throws Exception {
        track = Fixtures.downloadedRemoteTrack();
        playlist = Fixtures.playlistWith(track);
        folder.put(Fixtures.OLD_FILE, "old");
        SwapRecording swap = new SwapRecording(folder, new FakeTagWriter(), file -> 0, writer,
                new FakeDownloadQueue(), tmp.getRoot());
        undo = swap.fromFile(playlist, track,
                new FakePickedFile("new.mp3", "audio/mpeg", "mp3", "new"));
        revert = new RevertSwap(folder, writer);
    }

    @Test
    public void revertRestoresOldRecordingAndFields() throws Exception {
        revert.revert(playlist, track, undo);

        assertEquals(Fixtures.OLD_FILE, track.file);
        assertEquals(Collections.singleton(Fixtures.OLD_FILE), folder.files.keySet());
        assertEquals("old", folder.read(Fixtures.OLD_FILE));
        assertTrue(folder.subfolder(Playlist.TRASH_FOLDER).isEmpty());
        assertEquals("140", track.format);
        assertEquals(Fixtures.KEY, track.media.key);
        assertEquals(Fixtures.URL, track.media.url);
        assertEquals(100, track.durationSec);
        assertEquals(3, track.bytes);
        assertEquals("then", track.downloadedAt);
        assertEquals(TrackState.DOWNLOADED, track.state);
    }

    @Test
    public void failedDeleteOfNewRecordingKeepsSwap() {
        String swapped = track.file;
        folder.undeletable.add(swapped);

        assertThrows(IOException.class, () -> revert.revert(playlist, track, undo));
        assertEquals(swapped, track.file);
        assertEquals(Collections.singleton(swapped), folder.files.keySet());
        assertEquals(1, folder.subfolder(Playlist.TRASH_FOLDER).size());
    }

    @Test
    public void discardDeletesTrashedCopyOnly() throws Exception {
        String swapped = track.file;

        revert.discard(undo);

        assertTrue(folder.subfolder(Playlist.TRASH_FOLDER).isEmpty());
        assertEquals(Collections.singleton(swapped), folder.files.keySet());
    }
}
