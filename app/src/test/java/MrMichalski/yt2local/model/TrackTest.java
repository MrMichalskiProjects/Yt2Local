package MrMichalski.yt2local.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TrackTest {

    private static final String KEY = "youtube:abc";
    private static final String URL = "https://www.youtube.com/watch?v=abc";

    private static Track remoteTrack() {
        Track t = new Track();
        t.id = "t1";
        t.title = "Song";
        t.durationSec = 100;
        t.origin = Origin.remote("r1", KEY, 1, Origin.STATUS_PRESENT, "then",
                new UpstreamSnapshot("Song", null, 100, URL, null));
        t.media = new Media(KEY, URL, null);
        t.file = "001 - Song.m4a";
        t.format = "140";
        t.state = TrackState.DOWNLOADED;
        return t;
    }

    @Test
    public void restoreBringsBackFileStateFromACopy() {
        Track t = remoteTrack();
        TrackFileState saved = t.fileState();

        t.media.key = "changed";
        t.useLocalFile("new.mp3", 5, 0, "new.mp3", "now");
        t.restore(saved);

        assertEquals("001 - Song.m4a", t.file);
        assertEquals("140", t.format);
        assertEquals(KEY, t.media.key);
        assertEquals(URL, t.media.url);
    }

    @Test
    public void useLocalFileKeepsDurationWhenUnknown() {
        Track t = remoteTrack();
        t.error = "old";

        t.useLocalFile("new.mp3", 5, 0, "new.mp3", "now");

        assertEquals(100, t.durationSec);
        assertNull(t.format);
        assertNull(t.error);
        assertTrue(t.media.isFile());
        assertEquals("now", t.downloadedAt);
    }

    @Test
    public void needsOriginalOnlyForFileSwappedRemoteTrack() {
        Track t = remoteTrack();
        assertFalse(t.needsOriginal());

        t.media = new Media(SourceKey.FILE, null, "mine.mp3");
        assertTrue(t.needsOriginal());
        assertTrue(t.canDownload());

        t.origin = Origin.manual("now");
        assertFalse(t.needsOriginal());
        assertFalse(t.canDownload());
    }

    @Test
    public void renameMarksBothFieldsEdited() {
        Track t = remoteTrack();

        t.rename("New", null);

        assertEquals("New", t.title);
        assertNull(t.artist);
        assertTrue(t.hasEdited("title"));
        assertTrue(t.hasEdited("artist"));
    }
}
