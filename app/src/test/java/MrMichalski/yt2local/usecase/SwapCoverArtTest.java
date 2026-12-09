package MrMichalski.yt2local.usecase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import static java.nio.charset.StandardCharsets.UTF_8;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.util.Collections;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

public class SwapCoverArtTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private final FakeAudioFolder folder = new FakeAudioFolder();
    private final FakePlaylistWriter writer = new FakePlaylistWriter();
    private final ImageSource png = () -> Image.of("img".getBytes(UTF_8), "image/png", "c.png");
    private Track track;
    private Playlist playlist;
    private SwapCoverArt swap;

    @Before
    public void setUp() {
        track = Fixtures.downloadedRemoteTrack();
        playlist = Fixtures.playlistWith(track);
        folder.put(Fixtures.OLD_FILE, "audio");
        swap = new SwapCoverArt(folder, new FakeTagWriter(), writer, tmp.getRoot());
    }

    @Test
    public void replacesAudioWithTaggedCopyUnderSameName() throws Exception {
        swap.swap(playlist, track, png);

        assertEquals(Fixtures.OLD_FILE, track.file);
        assertEquals(Collections.singleton(Fixtures.OLD_FILE), folder.files.keySet());
        assertEquals("audio|art:image/png", folder.read(Fixtures.OLD_FILE));
        assertEquals("audio|art:image/png".length(), track.bytes);
        assertEquals(1, writer.saves);
        assertEquals(0, tmp.getRoot().list().length);
    }

    @Test
    public void notDownloadedTrackIsRejected() {
        track.file = null;

        TrackException e = assertThrows(TrackException.class,
                () -> swap.swap(playlist, track, png));
        assertEquals(TrackException.Reason.NOT_DOWNLOADED, e.reason);
    }

    @Test
    public void unsupportedContainerIsRejectedBeforeLoadingImage() {
        track.file = "001 - Band - Song.webm";
        ImageSource mustNotLoad = () -> {
            throw new AssertionError("image loaded");
        };

        TrackException e = assertThrows(TrackException.class,
                () -> swap.swap(playlist, track, mustNotLoad));
        assertEquals(TrackException.Reason.UNSUPPORTED_FORMAT, e.reason);
    }

    @Test
    public void failedDeleteKeepsOriginalAudio() {
        folder.undeletable.add(Fixtures.OLD_FILE);

        assertThrows(IOException.class, () -> swap.swap(playlist, track, png));
        assertEquals(Collections.singleton(Fixtures.OLD_FILE), folder.files.keySet());
        assertEquals("audio", folder.read(Fixtures.OLD_FILE));
        assertEquals(3, track.bytes);
        assertEquals(0, writer.saves);
    }
}
