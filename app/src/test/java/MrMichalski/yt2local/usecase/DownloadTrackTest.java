package MrMichalski.yt2local.usecase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;

import MrMichalski.yt2local.model.Media;
import MrMichalski.yt2local.model.Origin;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.SourceKey;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;

public class DownloadTrackTest {

    private final FakeDownloadQueue queue = new FakeDownloadQueue();
    private final DownloadTrack download = new DownloadTrack(queue);
    private final Track track = Fixtures.downloadedRemoteTrack();
    private final Playlist playlist = Fixtures.playlistWith(track);

    @Test
    public void trackWithUrlIsMarkedPendingAndEnqueued() {
        track.state = TrackState.FAILED;
        track.error = "boom";

        assertTrue(download.start(playlist, track));
        assertEquals(TrackState.PENDING, track.state);
        assertNull(track.error);
        assertEquals(Collections.singletonList(track), queue.enqueued);
    }

    @Test
    public void fileSwappedRemoteTrackRedownloadsOriginalAndKeepsOldFile() {
        track.media = new Media(SourceKey.FILE, null, "mine.mp3");

        assertTrue(download.start(playlist, track));
        assertEquals(Fixtures.KEY, track.media.key);
        assertEquals(Fixtures.URL, track.media.url);
        assertTrue(track.keepPreviousFile);
        assertEquals(Collections.singletonList(track), queue.enqueued);
    }

    @Test
    public void manualFileTrackHasNothingToDownload() {
        track.origin = Origin.manual("now");
        track.media = new Media(SourceKey.FILE, null, "mine.mp3");

        assertFalse(download.start(playlist, track));
        assertEquals(TrackState.DOWNLOADED, track.state);
        assertTrue(queue.enqueued.isEmpty());
    }

    @Test
    public void cancelGoesToQueue() {
        download.cancel(playlist, track);

        assertEquals(Collections.singletonList(track), queue.cancelled);
    }
}
