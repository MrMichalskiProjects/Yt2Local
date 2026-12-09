package MrMichalski.yt2local.store;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import MrMichalski.yt2local.model.Media;
import MrMichalski.yt2local.model.Origin;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Remote;
import MrMichalski.yt2local.model.SourceKey;
import MrMichalski.yt2local.model.Tombstone;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.model.UpstreamSnapshot;

import org.junit.Test;

public class PlaylistCodecTest {

    @Test
    public void roundTripsEveryPartOfTheModel() throws Exception {
        Playlist p = new Playlist();
        p.title = "Chill Mix";
        p.createdAt = "2026-12-09T10:00:00Z";
        p.m3uHash = "abc123";
        p.slug = "Chill Mix";
        p.folderUri = "content://folder";

        Remote remote = new Remote();
        remote.provider = "youtube";
        remote.id = "PLxxxx";
        remote.url = "https://www.youtube.com/playlist?list=PLxxxx";
        remote.title = "Chill Mix";
        remote.addedAt = "2026-12-09T10:00:00Z";
        remote.lastSyncedAt = "2026-12-09T10:05:00Z";
        remote.onRemoved = Remote.ON_REMOVED_FORGET;
        p.remotes.put("r1", remote);

        Track a = new Track();
        a.id = "k3f9a2xq";
        a.title = "Never Gonna Give You Up";
        a.artist = "Rick Astley";
        a.durationSec = 213;
        a.edit("title");
        a.origin = Origin.remote("r1", "youtube:dQw4w9WgXcQ", 1, Origin.STATUS_PRESENT,
                "2026-12-09T10:00:00Z",
                new UpstreamSnapshot("Rick Astley - Never Gonna Give You Up", "Rick Astley",
                        213, "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "thumb"));
        a.media = new Media("youtube:dQw4w9WgXcQ", "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                null);
        a.file = "001 - Rick Astley - Never Gonna Give You Up.opus";
        a.state = TrackState.DOWNLOADED;
        a.format = "251";
        a.bytes = 3412233;
        a.downloadedAt = "2026-12-09T10:03:02Z";
        p.tracks.add(a);

        Track b = new Track();
        b.id = "p0d7m1zt";
        b.title = "Live Bootleg";
        b.artist = "Some Artist";
        b.durationSec = 380;
        b.origin = Origin.manual("2026-12-09T11:00:00Z");
        b.media = new Media(SourceKey.FILE, null, "bootleg.flac");
        b.file = "002 - Some Artist - Live Bootleg.flac";
        b.state = TrackState.DOWNLOADED;
        p.tracks.add(b);

        p.removed.add(new Tombstone("r1", "youtube:abc123", 1, "Something I deleted",
                "2026-12-09T12:00:00Z"));

        Playlist read = PlaylistCodec.read(PlaylistCodec.write(p), p.folderUri, p.slug);

        assertEquals(p.title, read.title);
        assertEquals(p.createdAt, read.createdAt);
        assertEquals(p.m3uHash, read.m3uHash);
        assertEquals(1, read.remotes.size());
        Remote rr = read.remotes.get("r1");
        assertEquals("youtube", rr.provider);
        assertEquals("PLxxxx", rr.id);
        assertEquals(Remote.ON_REMOVED_FORGET, rr.onRemoved);
        assertEquals(2, read.tracks.size());
        assertEquals("k3f9a2xq", read.tracks.get(0).id);
        assertEquals("p0d7m1zt", read.tracks.get(1).id);

        Track ra = read.tracks.get(0);
        assertEquals("Never Gonna Give You Up", ra.title);
        assertTrue(ra.hasEdited("title"));
        assertTrue(ra.origin.isRemote());
        assertEquals("r1", ra.origin.remote);
        assertEquals("youtube:dQw4w9WgXcQ", ra.origin.key);
        assertEquals(Origin.STATUS_PRESENT, ra.origin.status);
        assertEquals("Rick Astley", ra.origin.upstream.channel);
        assertEquals("thumb", ra.origin.upstream.thumbnail);
        assertEquals("youtube:dQw4w9WgXcQ", ra.media.key);
        assertEquals(TrackState.DOWNLOADED, ra.state);
        assertEquals(3412233, ra.bytes);

        Track rb = read.tracks.get(1);
        assertTrue(rb.origin.isManual());
        assertTrue(rb.media.isFile());
        assertEquals("bootleg.flac", rb.media.originalName);

        assertEquals(1, read.removed.size());
        assertEquals("youtube:abc123", read.removed.get(0).key);
    }

    @Test
    public void orderArrayOwnsPlacement() throws Exception {
        Playlist p = new Playlist();
        p.title = "x";
        p.createdAt = "now";
        Track a = new Track();
        a.id = "aaaaaaaa";
        a.title = "A";
        Track b = new Track();
        b.id = "bbbbbbbb";
        b.title = "B";
        p.tracks.add(b);
        p.tracks.add(a);

        Playlist read = PlaylistCodec.read(PlaylistCodec.write(p), "uri", "x");
        assertEquals("bbbbbbbb", read.tracks.get(0).id);
        assertEquals("aaaaaaaa", read.tracks.get(1).id);
    }

    @Test
    public void downloadingLoadsAsPending() throws Exception {
        Playlist p = new Playlist();
        p.title = "x";
        p.createdAt = "now";
        Track a = new Track();
        a.id = "aaaaaaaa";
        a.title = "A";
        a.state = TrackState.DOWNLOADING;
        p.tracks.add(a);

        Playlist read = PlaylistCodec.read(PlaylistCodec.write(p), "uri", "x");
        assertEquals(TrackState.PENDING, read.tracks.get(0).state);
    }

    @Test
    public void refusesForeignAndNewerFiles() {
        try {
            PlaylistCodec.read("{\"format\":\"yt2local.sources\",\"version\":1}", "u", "s");
            throw new AssertionError("expected a foreign format to be refused");
        } catch (Exception expected) {
        }
        try {
            PlaylistCodec.read("{\"format\":\"yt2local.playlist\",\"version\":99}", "u", "s");
            throw new AssertionError("expected a newer version to be refused");
        } catch (Exception expected) {
        }
    }

    @Test
    public void absentOptionalFieldsStayNull() throws Exception {
        Playlist p = new Playlist();
        p.title = "x";
        p.createdAt = "now";
        Track a = new Track();
        a.id = "aaaaaaaa";
        a.title = "A";
        p.tracks.add(a);

        Playlist read = PlaylistCodec.read(PlaylistCodec.write(p), "uri", "x");
        Track ra = read.tracks.get(0);
        assertNull(ra.artist);
        assertNull(ra.file);
        assertNull(ra.downloadedAt);
        assertFalse(ra.media.hasUrl());
    }
}
