package MrMichalski.yt2local.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class PlaylistSyncTest {

    private static final String NOW = "2026-12-09T10:00:00Z";

    private static Playlist playlist(Remote remote, Track... tracks) {
        Playlist p = new Playlist();
        p.title = "Test";
        p.createdAt = NOW;
        p.slug = "Test";
        p.folderUri = "content://test";
        if (remote != null) p.remotes.put("r1", remote);
        p.tracks.addAll(Arrays.asList(tracks));
        return p;
    }

    private static Remote keep() {
        Remote r = new Remote();
        r.title = "Test";
        r.addedAt = NOW;
        r.onRemoved = Remote.ON_REMOVED_KEEP;
        return r;
    }

    private static Track remoteTrack(String id, String key, int occurrence, String title) {
        Track t = new Track();
        t.id = id;
        t.title = title;
        t.durationSec = 100;
        t.origin = Origin.remote("r1", key, occurrence, Origin.STATUS_PRESENT, NOW,
                new UpstreamSnapshot(title, null, 100, null, null));
        t.media = new Media(key, "https://example.com/" + id, null);
        return t;
    }

    private static Track manualTrack(String id, String title) {
        Track t = new Track();
        t.id = id;
        t.title = title;
        t.origin = Origin.manual(NOW);
        t.media = new Media(SourceKey.FILE, null, "file-" + id);
        return t;
    }

    private static UpstreamEntry entry(String key, int occurrence, String title) {
        return entry(key, occurrence, title, true);
    }

    private static UpstreamEntry entry(String key, int occurrence, String title,
                                       boolean available) {
        UpstreamEntry e = new UpstreamEntry();
        e.key = key;
        e.occurrence = occurrence;
        e.title = title;
        e.channel = null;
        e.artist = null;
        e.durationSec = 120;
        e.url = "https://example.com/" + key;
        e.available = available;
        return e;
    }

    private static List<String> ids(Playlist p) {
        List<String> out = new ArrayList<>();
        for (Track t : p.tracks) out.add(t.id);
        return out;
    }

    @Test
    public void matchesByRemoteKeyAndOccurrence() {
        Playlist p = playlist(keep(),
                remoteTrack("a", "youtube:x", 1, "Old"),
                remoteTrack("b", "youtube:y", 1, "Old B"));
        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Arrays.asList(entry("youtube:x", 1, "Artist - New"),
                        entry("youtube:y", 1, "B")), NOW);

        assertEquals(PlaylistSync.Outcome.APPLIED, r.outcome);
        assertEquals(2, r.matched);
        assertEquals(0, r.added);
        assertEquals("New", p.findById("a").title);
        assertEquals("Artist", p.findById("a").artist);
        assertEquals(NOW, p.findById("a").origin.lastSeenAt);
        assertEquals("r1", p.findById("a").origin.remote);
    }

    @Test
    public void editedFieldsSurviveAndMediaIsNotTouched() {
        Track t = remoteTrack("a", "youtube:x", 1, "Mine");
        t.edit("title");
        t.media = new Media("soundcloud:z", "https://soundcloud.com/z", null);
        Playlist p = playlist(keep(), t);

        PlaylistSync.merge(p, "r1",
                Collections.singletonList(entry("youtube:x", 1, "Artist - Upstream")), NOW);

        assertEquals("Mine", t.title);
        assertEquals("Artist", t.artist);
        assertEquals("soundcloud:z", t.media.key);
        assertTrue(t.isOverridden());
    }

    @Test
    public void duplicateUpstreamEntriesMatchByOccurrence() {
        Playlist p = playlist(keep(),
                remoteTrack("a", "youtube:x", 1, "First"),
                remoteTrack("b", "youtube:x", 2, "Second"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Arrays.asList(entry("youtube:x", 1, "T1"), entry("youtube:x", 2, "T2")), NOW);

        assertEquals(2, r.matched);
        assertEquals(0, r.added);
        assertEquals(2, p.tracks.size());
    }

    @Test
    public void tombstonedEntryIsNotReAdded() {
        Playlist p = playlist(keep(), remoteTrack("a", "youtube:a", 1, "A"));
        p.removed.add(new Tombstone("r1", "youtube:b", 1, "B", NOW));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Arrays.asList(entry("youtube:a", 1, "A"), entry("youtube:b", 1, "B")), NOW);

        assertEquals(0, r.added);
        assertEquals(1, p.tracks.size());
        assertEquals(1, p.removed.size());
    }

    @Test
    public void tombstoneIsDroppedWhenKeyLeavesUpstream() {
        Playlist p = playlist(keep(), remoteTrack("a", "youtube:a", 1, "A"));
        p.removed.add(new Tombstone("r1", "youtube:b", 1, "B", NOW));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Collections.singletonList(entry("youtube:a", 1, "A")), NOW);

        assertEquals(1, r.tombstonesDropped);
        assertEquals(0, p.removed.size());
    }

    @Test
    public void newEntryIsInsertedAfterItsPrecedingGroup() {
        Playlist p = playlist(keep(),
                remoteTrack("a", "youtube:a", 1, "A"),
                manualTrack("m", "Manual"),
                remoteTrack("b", "youtube:b", 1, "B"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Arrays.asList(entry("youtube:a", 1, "A"),
                        entry("youtube:c", 1, "C"),
                        entry("youtube:b", 1, "B")), NOW);

        assertEquals(1, r.added);
        assertEquals(Arrays.asList("a", "m", p.tracks.get(2).id, "b"), ids(p));
        assertEquals("youtube:c", p.tracks.get(2).media.key);
    }

    @Test
    public void newEntriesBeforeTheFirstUpstreamTrackGoAfterTheStartGroup() {
        Playlist p = playlist(keep(),
                manualTrack("m", "Manual"),
                remoteTrack("a", "youtube:a", 1, "A"));

        PlaylistSync.merge(p, "r1",
                Arrays.asList(entry("youtube:z", 1, "Z"), entry("youtube:a", 1, "A")), NOW);

        assertEquals(3, p.tracks.size());
        assertEquals("m", p.tracks.get(0).id);
        assertEquals("youtube:z", p.tracks.get(1).media.key);
        assertEquals("a", p.tracks.get(2).id);
    }

    @Test
    public void aBlockOfNewTracksKeepsUpstreamOrder() {
        Playlist p = playlist(keep(), remoteTrack("a", "youtube:a", 1, "A"));

        PlaylistSync.merge(p, "r1",
                Arrays.asList(entry("youtube:a", 1, "A"),
                        entry("youtube:c", 1, "C"),
                        entry("youtube:d", 1, "D")), NOW);

        assertEquals(Arrays.asList("a", p.tracks.get(1).id, p.tracks.get(2).id), ids(p));
        assertEquals("youtube:c", p.tracks.get(1).media.key);
        assertEquals("youtube:d", p.tracks.get(2).media.key);
    }

    @Test
    public void unavailableEntriesStayFlagged() {
        Playlist p = playlist(keep(), remoteTrack("a", "youtube:a", 1, "A"));

        PlaylistSync.merge(p, "r1", Collections.singletonList(
                entry("youtube:a", 1, "[Private video]", false)), NOW);

        assertTrue(p.findById("a").origin.isUnavailable());
        assertFalse(p.findById("a").origin.isPresent());
    }

    @Test
    public void goneTracksStayWhenOnRemovedIsKeep() {
        Playlist p = playlist(keep(),
                remoteTrack("a", "youtube:a", 1, "A"),
                remoteTrack("b", "youtube:b", 1, "B"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Collections.singletonList(entry("youtube:a", 1, "A")), NOW);

        assertEquals(1, r.gone);
        assertEquals(2, p.tracks.size());
        assertTrue(p.findById("b").origin.isGone());
        assertEquals(Arrays.asList("a", "b"), ids(p));
    }

    @Test
    public void goneTracksAreForgottenWhenOnRemovedIsForget() {
        Remote remote = keep();
        remote.onRemoved = Remote.ON_REMOVED_FORGET;
        Playlist p = playlist(remote,
                remoteTrack("a", "youtube:a", 1, "A"),
                manualTrack("m", "Manual"),
                remoteTrack("b", "youtube:b", 1, "B"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Collections.singletonList(entry("youtube:a", 1, "A")), NOW);

        assertEquals(1, r.forgotten);
        assertEquals(Collections.singletonList("b"), r.forgottenIds);
        assertEquals(Arrays.asList("a", "m"), ids(p));
    }

    @Test
    public void suspiciousEmptyFetchChangesNothing() {
        Playlist p = playlist(keep(), remoteTrack("a", "youtube:a", 1, "A"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Collections.emptyList(), NOW);

        assertEquals(PlaylistSync.Outcome.SUSPICIOUS, r.outcome);
        assertEquals(1, p.tracks.size());
        assertTrue(p.findById("a").origin.isPresent());
    }

    @Test
    public void suspiciousFetchIsLessThanHalfOfPresentTracks() {
        Playlist p = playlist(keep(),
                remoteTrack("a", "youtube:a", 1, "A"),
                remoteTrack("b", "youtube:b", 1, "B"),
                remoteTrack("c", "youtube:c", 1, "C"),
                remoteTrack("d", "youtube:d", 1, "D"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Collections.singletonList(entry("youtube:a", 1, "A")), NOW);

        assertEquals(PlaylistSync.Outcome.SUSPICIOUS, r.outcome);
        assertTrue(p.findById("b").origin.isPresent());
    }

    @Test
    public void halfOfPresentTracksIsEnough() {
        Playlist p = playlist(keep(),
                remoteTrack("a", "youtube:a", 1, "A"),
                remoteTrack("b", "youtube:b", 1, "B"),
                remoteTrack("c", "youtube:c", 1, "C"),
                remoteTrack("d", "youtube:d", 1, "D"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Arrays.asList(entry("youtube:a", 1, "A"), entry("youtube:b", 1, "B")), NOW);

        assertEquals(PlaylistSync.Outcome.APPLIED, r.outcome);
    }

    @Test
    public void adoptUpstreamOrderMovesGroups() {
        Playlist p = playlist(keep(),
                manualTrack("m", "Manual"),
                remoteTrack("a", "youtube:a", 1, "A"),
                remoteTrack("g", "youtube:gone", 1, "Gone"),
                remoteTrack("b", "youtube:b", 1, "B"),
                remoteTrack("c", "youtube:c", 1, "C"));

        boolean changed = PlaylistSync.adoptUpstreamOrder(p, "r1",
                Arrays.asList(entry("youtube:b", 1, "B"), entry("youtube:a", 1, "A")));

        assertTrue(changed);
        assertEquals(Arrays.asList("m", "b", "c", "a", "g"), ids(p));
    }

    @Test
    public void adoptUpstreamOrderIsANoOpWhenAlreadyOrdered() {
        Playlist p = playlist(keep(),
                remoteTrack("a", "youtube:a", 1, "A"),
                remoteTrack("b", "youtube:b", 1, "B"));

        boolean changed = PlaylistSync.adoptUpstreamOrder(p, "r1",
                Arrays.asList(entry("youtube:a", 1, "A"), entry("youtube:b", 1, "B")));

        assertFalse(changed);
    }

    @Test
    public void deletingTheTrackAboveDoesNotMoveAManualTrack() {
        Playlist p = playlist(keep(),
                remoteTrack("a", "youtube:a", 1, "A"),
                manualTrack("m", "Manual"));

        p.remove(p.findById("a"));

        assertEquals(Collections.singletonList("m"), ids(p));
    }

    @Test
    public void deletingEveryTrackAboveLeavesTheManualTrackAtTheTop() {
        Playlist p = playlist(keep(),
                remoteTrack("a", "youtube:a", 1, "A"),
                remoteTrack("b", "youtube:b", 1, "B"),
                manualTrack("m", "Manual"));

        p.remove(p.findById("a"));
        p.remove(p.findById("b"));

        assertEquals(Collections.singletonList("m"), ids(p));
    }

    @Test
    public void draggingANeighbourDoesNotMoveTheManualTrack() {
        Playlist p = playlist(keep(),
                manualTrack("m", "Manual"),
                remoteTrack("a", "youtube:a", 1, "A"),
                remoteTrack("b", "youtube:b", 1, "B"));

        p.move(1, 2);

        assertEquals(Arrays.asList("m", "b", "a"), ids(p));
    }

    @Test
    public void draggingAManualTrackKeepsItsExplicitPlacement() {
        Playlist p = playlist(keep(),
                manualTrack("m", "Manual"),
                remoteTrack("a", "youtube:a", 1, "A"),
                remoteTrack("b", "youtube:b", 1, "B"));

        p.move(0, 1);

        assertEquals(Arrays.asList("a", "m", "b"), ids(p));
    }

    @Test
    public void newlyAddedTracksAreNotMarkedGone() {
        Remote remote = keep();
        Playlist p = playlist(remote, remoteTrack("a", "youtube:a", 1, "A"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Arrays.asList(entry("youtube:a", 1, "A"), entry("youtube:b", 1, "B")), NOW);

        assertEquals(1, r.added);
        assertEquals(0, r.gone);
        assertEquals(0, r.forgotten);
        assertEquals(2, p.tracks.size());
        assertEquals(Origin.STATUS_PRESENT, p.tracks.get(1).origin.status);
        assertTrue(p.tracks.get(1).origin.isPresent());
    }

    @Test
    public void sameSizeDisjointListIsSuspiciousAndLeavesThePlaylistUntouched() {
        Remote remote = keep();
        Playlist p = playlist(remote,
                remoteTrack("a", "youtube:a", 1, "A"),
                remoteTrack("b", "youtube:b", 1, "B"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Arrays.asList(entry("youtube:c", 1, "C"), entry("youtube:d", 1, "D")), NOW);

        assertEquals(PlaylistSync.Outcome.SUSPICIOUS, r.outcome);
        assertEquals(0, r.added);
        assertEquals(2, p.tracks.size());
        assertTrue(p.findById("a").origin.isPresent());
        assertTrue(p.findById("b").origin.isPresent());
        assertNull(remote.lastSyncedAt);
    }

    @Test
    public void aTombstoneDoesNotStealAnUpstreamCopyFromALiveDuplicate() {
        Playlist p = playlist(keep(), remoteTrack("keep", "youtube:x", 2, "Kept"));
        p.removed.add(new Tombstone("r1", "youtube:x", 1, "Deleted", NOW));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Collections.singletonList(entry("youtube:x", 1, "Remaining")), NOW);

        assertEquals(0, r.gone);
        assertEquals(1, p.tracks.size());
        assertTrue(p.findById("keep").origin.isPresent());
        assertEquals(1, p.findById("keep").origin.occurrence);
    }

    @Test
    public void unavailableNewEntriesAreNotAdded() {
        Playlist p = playlist(keep(), remoteTrack("a", "youtube:a", 1, "A"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Arrays.asList(entry("youtube:a", 1, "A"),
                        entry("youtube:u", 1, "[Private video]", false)), NOW);

        assertEquals(0, r.added);
        assertEquals(1, p.tracks.size());
    }

    @Test
    public void overriddenRecordingsKeepTheirOwnDuration() {
        Track t = remoteTrack("a", "youtube:a", 1, "A");
        t.durationSec = 100;
        t.media = new Media("soundcloud:z", "https://soundcloud.com/z", null);
        Playlist p = playlist(keep(), t);

        PlaylistSync.merge(p, "r1",
                Collections.singletonList(entry("youtube:a", 1, "A")), NOW);

        assertEquals(100, t.durationSec);
    }

    @Test
    public void forceAppliesAnEmptyFetch() {
        Playlist p = playlist(keep(), remoteTrack("a", "youtube:a", 1, "A"));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Collections.emptyList(), NOW, true);

        assertEquals(PlaylistSync.Outcome.APPLIED, r.outcome);
        assertEquals(1, r.gone);
        assertTrue(p.findById("a").origin.isGone());
    }

    @Test
    public void tombstonesWithoutAnUpstreamCopyAreDropped() {
        Playlist p = playlist(keep());
        p.removed.add(new Tombstone("r1", "youtube:x", 1, "One", NOW));
        p.removed.add(new Tombstone("r1", "youtube:x", 2, "Two", NOW));

        PlaylistSync.Result r = PlaylistSync.merge(p, "r1",
                Collections.singletonList(entry("youtube:x", 1, "X")), NOW);

        assertEquals(1, r.tombstonesDropped);
        assertEquals(1, p.removed.size());
        assertEquals(1, p.removed.get(0).occurrence);
    }

    @Test
    public void adoptUpstreamOrderFindsADuplicateByItsRenumberedOccurrence() {
        Playlist p = playlist(keep(),
                remoteTrack("keep", "youtube:x", 2, "Kept"),
                remoteTrack("b", "youtube:b", 1, "B"));

        boolean changed = PlaylistSync.adoptUpstreamOrder(p, "r1",
                Arrays.asList(entry("youtube:b", 1, "B"), entry("youtube:x", 1, "X")));

        assertTrue(changed);
        assertEquals(Arrays.asList("b", "keep"), ids(p));
    }
}
