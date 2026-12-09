package MrMichalski.yt2local.usecase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import static java.nio.charset.StandardCharsets.UTF_8;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.util.Collections;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.SourceKey;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;

public class SwapRecordingTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final FakeAudioFolder folder = new FakeAudioFolder();
    private final FakePlaylistWriter writer = new FakePlaylistWriter();
    private final FakeDownloadQueue queue = new FakeDownloadQueue();
    private Track track;
    private Playlist playlist;
    private SwapRecording swap;

    @Before
    public void setUp() {
        track = Fixtures.downloadedRemoteTrack();
        playlist = Fixtures.playlistWith(track);
        folder.put(Fixtures.OLD_FILE, "old");
        swap = new SwapRecording(folder, new FakeTagWriter(), file -> 123, writer, queue,
                tmp.getRoot());
    }

    private static PickedFile mp3() {
        return new FakePickedFile("new.mp3", "audio/mpeg", "mp3", "new");
    }

    @Test
    public void fromFileTrashesOldRecordingAndAttachesNewOne() throws Exception {
        SwapUndo undo = swap.fromFile(playlist, track, mp3());

        assertNotNull(undo);
        assertEquals("old", new String(
                folder.subfolder(Playlist.TRASH_FOLDER).get(undo.trashedName), UTF_8));
        assertEquals("001 - Band - Song.mp3", track.file);
        assertEquals("new|tags:Song/Band", folder.read(track.file));
        assertEquals(1, folder.files.size());
        assertEquals(SourceKey.FILE, track.media.key);
        assertEquals("new.mp3", track.media.originalName);
        assertNull(track.format);
        assertEquals(123, track.durationSec);
        assertEquals("new|tags:Song/Band".length(), track.bytes);
        assertEquals(TrackState.DOWNLOADED, track.state);
        assertEquals(1, writer.saves);
        assertEquals(Fixtures.OLD_FILE, undo.before.file);
        assertEquals("140", undo.before.format);
        assertEquals(0, tmp.getRoot().list().length);
    }

    @Test
    public void fromFileWithoutOldRecordingHasNothingToUndo() throws Exception {
        folder.files.clear();
        track.file = null;
        track.state = TrackState.PENDING;

        assertNull(swap.fromFile(playlist, track, mp3()));
        assertEquals(TrackState.DOWNLOADED, track.state);
        assertEquals("001 - Band - Song.mp3", track.file);
    }

    @Test
    public void unsupportedFormatTouchesNothing() {
        TrackException e = assertThrows(TrackException.class, () -> swap.fromFile(playlist, track,
                new FakePickedFile("clip.webm", "audio/webm", "webm", "new")));

        assertEquals(TrackException.Reason.UNSUPPORTED_FORMAT, e.reason);
        assertEquals("webm", e.detail);
        assertEquals(Collections.singleton(Fixtures.OLD_FILE), folder.files.keySet());
        assertEquals(Fixtures.OLD_FILE, track.file);
        assertEquals(0, writer.saves);
    }

    @Test
    public void failedTrashMoveKeepsOldRecordingAndDropsCopy() {
        folder.failMoves = true;

        assertThrows(IOException.class, () -> swap.fromFile(playlist, track, mp3()));
        assertEquals(Collections.singleton(Fixtures.OLD_FILE), folder.files.keySet());
        assertEquals(Fixtures.OLD_FILE, track.file);
        assertEquals("140", track.format);
        assertEquals(0, writer.saves);
    }

    @Test
    public void trackRemovedDuringSwapDropsCopy() {
        playlist.tracks.clear();

        assertThrows(IOException.class, () -> swap.fromFile(playlist, track, mp3()));
        assertEquals(Collections.singleton(Fixtures.OLD_FILE), folder.files.keySet());
    }

    @Test
    public void unknownExtensionFallsBackToM4a() throws Exception {
        swap.fromFile(playlist, track, new FakePickedFile("audio", null, "", "new"));

        assertEquals(Fixtures.OLD_FILE, track.file);
        assertEquals("new|tags:Song/Band", folder.read(Fixtures.OLD_FILE));
    }

    @Test
    public void fromUrlPointsMediaAtUrlAndEnqueues() {
        String url = "https://example.com/a.mp3";
        swap.fromUrl(playlist, track, url);

        assertEquals(url, track.media.url);
        assertEquals(SourceKey.normalizeUrl(url), track.media.key);
        assertEquals(TrackState.PENDING, track.state);
        assertEquals(Collections.singletonList(track), queue.enqueued);
    }
}
