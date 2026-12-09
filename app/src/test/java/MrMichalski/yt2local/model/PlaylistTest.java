package MrMichalski.yt2local.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlaylistTest {

    private static Track track(String id) {
        Track t = new Track();
        t.id = id;
        t.title = id;
        t.origin = Origin.remote("r1", "youtube:" + id, 1, Origin.STATUS_PRESENT, "then", null);
        return t;
    }

    @Test
    public void tombstoneIsAddedOncePerRemoteEntry() {
        Playlist p = new Playlist();
        Track t = track("a");

        p.addTombstoneFor(t, "now");
        p.addTombstoneFor(t, "later");

        assertEquals(1, p.removed.size());
        assertEquals("youtube:a", p.removed.get(0).key);
        assertEquals("now", p.removed.get(0).removedAt);
    }

    @Test
    public void manualTrackGetsNoTombstone() {
        Playlist p = new Playlist();
        Track t = track("a");
        t.origin = Origin.manual("now");

        p.addTombstoneFor(t, "now");

        assertTrue(p.removed.isEmpty());
    }

    @Test
    public void neighborStopsAtEdges() {
        Playlist p = new Playlist();
        Track a = track("a");
        Track b = track("b");
        p.tracks.add(a);
        p.tracks.add(b);

        assertSame(b, p.neighbor(a, 1));
        assertSame(a, p.neighbor(b, -1));
        assertNull(p.neighbor(a, -1));
        assertNull(p.neighbor(b, 1));
        assertNull(p.neighbor(track("missing"), 1));
    }
}
