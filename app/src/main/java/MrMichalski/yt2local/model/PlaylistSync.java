package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PlaylistSync {

    public enum Outcome {
        APPLIED,
        SUSPICIOUS,
        NO_REMOTE
    }

    public static final class Result {
        public Outcome outcome = Outcome.APPLIED;
        public int added;
        public int matched;
        public int gone;
        public int forgotten;
        public int tombstonesDropped;
        public final List<String> forgottenIds = new ArrayList<>();

        public boolean applied() {
            return outcome == Outcome.APPLIED;
        }
    }

    private PlaylistSync() {
    }

    public static Result merge(Playlist playlist, String remoteRef, List<UpstreamEntry> upstream,
                               String now) {
        return merge(playlist, remoteRef, upstream, now, false);
    }

    public static Result merge(Playlist playlist, String remoteRef, List<UpstreamEntry> upstream,
                               String now, boolean force) {
        Result result = new Result();
        Remote remote = playlist.remotes.get(remoteRef);
        if (remote == null) {
            result.outcome = Outcome.NO_REMOTE;
            return result;
        }

        int present = playlist.countPresent(remoteRef);
        Matching matching = match(playlist, remoteRef, upstream, true);
        Map<UpstreamEntry, Track> assignments = matching.live;
        Map<UpstreamEntry, Tombstone> tombstoneAssignments = matching.tombstones;
        int matched = matching.matched;

        if (!force && (upstream.isEmpty() || matched * 2 < present)) {
            result.outcome = Outcome.SUSPICIOUS;
            return result;
        }
        result.outcome = Outcome.APPLIED;
        result.matched = matched;

        Set<String> existingIds = new HashSet<>();
        for (Track t : playlist.tracks) existingIds.add(t.id);

        Set<String> upstreamIds = new LinkedHashSet<>();
        for (Map.Entry<UpstreamEntry, Track> assignment : assignments.entrySet()) {
            Track t = assignment.getValue();
            UpstreamEntry e = assignment.getKey();
            apply(t, e, now);
            t.origin.occurrence = e.occurrence;
            upstreamIds.add(t.id);
        }
        for (Map.Entry<UpstreamEntry, Tombstone> assignment : tombstoneAssignments.entrySet()) {
            assignment.getValue().occurrence = assignment.getKey().occurrence;
        }

        String anchor = null;
        for (UpstreamEntry e : upstream) {
            Track matchedTrack = assignments.get(e);
            if (matchedTrack != null) {
                anchor = matchedTrack.id;
                continue;
            }
            if (tombstoneAssignments.containsKey(e)) continue;
            if (!e.available) continue;

            Track t = newTrack(existingIds, remoteRef, e, now);
            int at = insertPosition(playlist.tracks, anchor, upstreamIds);
            playlist.tracks.add(at, t);
            anchor = t.id;
            upstreamIds.add(t.id);
            existingIds.add(t.id);
            result.added++;
        }

        for (Track t : new ArrayList<>(playlist.tracks)) {
            if (t.origin == null || !t.origin.isRemote()
                    || !remoteRef.equals(t.origin.remote)) {
                continue;
            }
            if (upstreamIds.contains(t.id)) continue;
            if (t.origin.isGone()) continue;

            if (remote.forgetsRemoved()) {
                playlist.tracks.remove(t);
                result.forgottenIds.add(t.id);
                result.forgotten++;
            } else {
                t.origin.status = Origin.STATUS_GONE;
                result.gone++;
            }
        }

        Set<Tombstone> assignedTombstones =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        assignedTombstones.addAll(tombstoneAssignments.values());
        for (int i = playlist.removed.size() - 1; i >= 0; i--) {
            Tombstone tb = playlist.removed.get(i);
            if (remoteRef.equals(tb.remote) && !assignedTombstones.contains(tb)) {
                playlist.removed.remove(i);
                result.tombstonesDropped++;
            }
        }

        remote.lastSyncedAt = now;
        return result;
    }

    public static boolean adoptUpstreamOrder(Playlist playlist, String remoteRef,
                                             List<UpstreamEntry> upstream) {
        List<Track> current = new ArrayList<>(playlist.tracks);
        Map<UpstreamEntry, Track> byEntry = match(playlist, remoteRef, upstream, false).live;

        Set<String> upstreamIds = new HashSet<>();
        for (Track t : byEntry.values()) {
            upstreamIds.add(t.id);
        }

        Map<String, List<Track>> groups = new LinkedHashMap<>();
        List<Track> start = new ArrayList<>();
        int i = 0;
        while (i < current.size()) {
            Track t = current.get(i);
            if (upstreamIds.contains(t.id)) {
                List<Track> group = new ArrayList<>();
                group.add(t);
                i++;
                while (i < current.size() && !upstreamIds.contains(current.get(i).id)) {
                    group.add(current.get(i));
                    i++;
                }
                groups.put(t.id, group);
            } else {
                start.add(t);
                i++;
            }
        }

        List<Track> out = new ArrayList<>(current.size());
        Set<String> emitted = new HashSet<>();
        for (Track t : start) {
            if (emitted.add(t.id)) out.add(t);
        }
        for (UpstreamEntry e : upstream) {
            Track t = byEntry.get(e);
            if (t == null || !upstreamIds.contains(t.id) || !emitted.add(t.id)) continue;
            out.add(t);
            List<Track> group = groups.get(t.id);
            if (group == null) continue;
            for (Track g : group) {
                if (emitted.add(g.id)) out.add(g);
            }
        }
        for (Track t : current) {
            if (emitted.add(t.id)) out.add(t);
        }

        boolean changed = !out.equals(current);
        playlist.tracks.clear();
        playlist.tracks.addAll(out);
        return changed;
    }

    private static final class Matching {
        final Map<UpstreamEntry, Track> live = new LinkedHashMap<>();
        final Map<UpstreamEntry, Tombstone> tombstones = new LinkedHashMap<>();
        int matched;
    }

    private static Matching match(Playlist playlist, String remoteRef,
                                  List<UpstreamEntry> upstream, boolean withTombstones) {
        Matching matching = new Matching();

        Map<String, List<Track>> liveByKey = new HashMap<>();
        for (Track t : playlist.tracks) {
            if (t.origin != null && t.origin.isRemote()
                    && remoteRef.equals(t.origin.remote)) {
                liveByKey.computeIfAbsent(t.origin.key, k -> new ArrayList<>()).add(t);
            }
        }
        for (List<Track> list : liveByKey.values()) {
            list.sort((a, b) -> Integer.compare(a.origin.occurrence, b.origin.occurrence));
        }

        Map<String, List<Tombstone>> tombstonesByKey = new HashMap<>();
        if (withTombstones) {
            for (Tombstone tb : playlist.removed) {
                if (remoteRef.equals(tb.remote)) {
                    tombstonesByKey.computeIfAbsent(tb.key, k -> new ArrayList<>()).add(tb);
                }
            }
            for (List<Tombstone> list : tombstonesByKey.values()) {
                list.sort((a, b) -> Integer.compare(a.occurrence, b.occurrence));
            }
        }

        Map<String, List<UpstreamEntry>> entriesByKey = new LinkedHashMap<>();
        for (UpstreamEntry e : upstream) {
            entriesByKey.computeIfAbsent(e.key, k -> new ArrayList<>()).add(e);
        }

        for (List<UpstreamEntry> entries : entriesByKey.values()) {
            entries.sort((a, b) -> Integer.compare(a.occurrence, b.occurrence));
            List<Track> live = liveByKey.getOrDefault(entries.get(0).key,
                    java.util.Collections.emptyList());
            List<Tombstone> tombstones = tombstonesByKey.getOrDefault(entries.get(0).key,
                    java.util.Collections.emptyList());

            int liveIndex = 0;
            int tombstoneIndex = 0;
            for (UpstreamEntry e : entries) {
                if (liveIndex < live.size()) {
                    matching.live.put(e, live.get(liveIndex++));
                    matching.matched++;
                } else if (tombstoneIndex < tombstones.size()) {
                    matching.tombstones.put(e, tombstones.get(tombstoneIndex++));
                }
            }
        }
        return matching;
    }

    private static void apply(Track t, UpstreamEntry e, String now) {
        t.origin.status = e.available ? Origin.STATUS_PRESENT : Origin.STATUS_UNAVAILABLE;
        t.origin.lastSeenAt = now;
        t.origin.upstream = e.snapshot();

        TrackNaming.Named named = TrackNaming.from(e.title, e.channel, e.artist);
        if (!t.hasEdited("title")) t.title = named.title;
        if (!t.hasEdited("artist")) t.artist = named.artist;
        if (!t.hasEdited("durationSec") && !t.isOverridden()) t.durationSec = e.durationSec;
    }

    private static Track newTrack(Set<String> existingIds, String remoteRef,
                                  UpstreamEntry e, String now) {
        Track t = new Track();
        t.id = TrackIds.newId(existingIds);

        TrackNaming.Named named = TrackNaming.from(e.title, e.channel, e.artist);
        t.title = named.title;
        t.artist = named.artist;
        t.durationSec = e.durationSec;
        t.origin = Origin.remote(remoteRef, e.key, e.occurrence,
                Origin.STATUS_PRESENT, now, e.snapshot());
        t.media = new Media(e.key, e.url, null);
        t.state = TrackState.PENDING;
        return t;
    }

    private static int insertPosition(List<Track> tracks, @Nullable String anchorId,
                                      Set<String> upstreamIds) {
        int at = 0;
        if (anchorId != null) {
            for (int i = 0; i < tracks.size(); i++) {
                if (anchorId.equals(tracks.get(i).id)) {
                    at = i + 1;
                    break;
                }
            }
        }
        while (at < tracks.size() && !upstreamIds.contains(tracks.get(at).id)) {
            at++;
        }
        return at;
    }
}
