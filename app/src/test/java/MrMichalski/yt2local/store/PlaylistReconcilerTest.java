package MrMichalski.yt2local.store;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import MrMichalski.yt2local.model.Media;
import MrMichalski.yt2local.model.Origin;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.SourceKey;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

public class PlaylistReconcilerTest {

    private static Track track(String id, String file) {
        Track t = new Track();
        t.id = id;
        t.title = id;
        t.file = file;
        t.state = TrackState.DOWNLOADED;
        t.origin = Origin.manual("now");
        t.media = new Media(SourceKey.FILE, null, file);
        return t;
    }

    private static Playlist playlist(Track... tracks) {
        Playlist p = new Playlist();
        p.title = "T";
        p.createdAt = "now";
        p.tracks.addAll(Arrays.asList(tracks));
        return p;
    }

    @Test
    public void disappearedFileBecomesMissingAndComesBack() {
        Playlist p = playlist(track("a", "a.opus"));

        assertTrue(PlaylistReconciler.syncPresence(p, new HashSet<>()));
        assertEquals(TrackState.MISSING, p.tracks.get(0).state);

        assertTrue(PlaylistReconciler.syncPresence(p,
                new HashSet<>(Arrays.asList("a.opus"))));
        assertEquals(TrackState.DOWNLOADED, p.tracks.get(0).state);
    }

    @Test
    public void unchangedPresenceReportsNoChange() {
        Playlist p = playlist(track("a", "a.opus"));
        assertFalse(PlaylistReconciler.syncPresence(p,
                new HashSet<>(Arrays.asList("a.opus"))));
    }

    @Test
    public void untrackedFilesAreAudioOnlyAndExcludeKnownFiles() {
        Playlist p = playlist(track("a", "a.opus"));
        List<String> untracked = PlaylistReconciler.untrackedFiles(p, new HashSet<>(Arrays.asList(
                "a.opus",
                "b.flac",
                "notes.txt",
                "T.yt2local.json",
                "T.m3u8")));

        assertEquals(1, untracked.size());
        assertEquals("b.flac", untracked.get(0));
    }

    @Test
    public void externalOrderIsAdoptedByFileName() {
        Playlist p = playlist(track("a", "a.opus"), track("b", "b.opus"), track("c", "c.opus"));
        List<M3uCodec.Entry> entries = Arrays.asList(
                new M3uCodec.Entry("c.opus", 1, "C"),
                new M3uCodec.Entry("a.opus", 1, "A"),
                new M3uCodec.Entry("b.opus", 1, "B"));

        assertTrue(PlaylistReconciler.adoptExternalOrder(p, entries));
        assertEquals("c", p.tracks.get(0).id);
        assertEquals("a", p.tracks.get(1).id);
        assertEquals("b", p.tracks.get(2).id);
    }

    @Test
    public void staleM3uThatMissesTracksIsIgnored() {
        Playlist p = playlist(track("a", "a.opus"), track("b", "b.opus"));
        List<M3uCodec.Entry> entries =
                Arrays.asList(new M3uCodec.Entry("b.opus", 1, "B"));

        assertFalse(PlaylistReconciler.adoptExternalOrder(p, entries));
        assertEquals("a", p.tracks.get(0).id);
        assertEquals("b", p.tracks.get(1).id);
    }

    @Test
    public void hashDetectsAnExternalM3uChange() {
        Playlist p = playlist(track("a", "a.opus"));
        String m3u = M3uCodec.write(p);
        p.m3uHash = Hash.sha256Hex(m3u);
        assertFalse(PlaylistReconciler.m3uChanged(p, m3u));
        assertTrue(PlaylistReconciler.m3uChanged(p, m3u + "#EXTINF:1,X\nx.opus\n"));
    }

    @Test
    public void m3uIsUnchangedWhenItEqualsTheGeneratedExport() {
        Playlist p = playlist(track("a", "a.opus"));
        p.m3uHash = Hash.sha256Hex("a stale hash from a half-finished save");
        assertFalse(PlaylistReconciler.m3uChanged(p, M3uCodec.write(p)));
    }
}
