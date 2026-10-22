package MrMichalski.yt2local.store;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PlaylistReconciler {

    public static final String LOCAL_ID_PREFIX = "local:";

    private PlaylistReconciler() {
    }

    public static boolean reconcile(Playlist playlist, List<M3uCodec.Entry> m3u,
                                    Set<String> filesPresent) {
        boolean changed = false;
        changed |= syncPresence(playlist, filesPresent);
        changed |= adoptUnknownEntries(playlist, m3u, filesPresent);
        changed |= adoptExternalOrder(playlist, m3u);
        if (changed) {
            playlist.renumber();
        }
        return changed;
    }

    private static boolean syncPresence(Playlist playlist, Set<String> filesPresent) {
        boolean changed = false;
        for (Track t : playlist.tracks) {
            if (t.file == null) continue;
            boolean present = filesPresent.contains(t.file);
            if (t.state == TrackState.DOWNLOADED && !present) {
                t.state = TrackState.MISSING;
                changed = true;
            } else if (t.state == TrackState.MISSING && present) {
                t.state = TrackState.DOWNLOADED;
                t.error = null;
                changed = true;
            }
        }
        return changed;
    }

    private static boolean adoptUnknownEntries(Playlist playlist, List<M3uCodec.Entry> m3u,
                                               Set<String> filesPresent) {
        Set<String> known = new HashSet<>();
        for (Track t : playlist.tracks) {
            if (t.file != null) known.add(t.file);
        }

        boolean changed = false;
        for (M3uCodec.Entry e : m3u) {
            if (known.contains(e.path) || !filesPresent.contains(e.path)) continue;
            if (e.path.indexOf('/') >= 0) continue;

            Track t = new Track();
            t.videoId = LOCAL_ID_PREFIX + e.path;
            t.title = e.displayName != null ? e.displayName : stripExtension(e.path);
            t.durationSec = e.durationSec;
            t.file = e.path;
            t.state = TrackState.DOWNLOADED;
            t.order = playlist.tracks.size();
            playlist.tracks.add(t);
            known.add(e.path);
            changed = true;
        }
        return changed;
    }

    private static boolean adoptExternalOrder(Playlist playlist, List<M3uCodec.Entry> m3u) {
        Map<String, Track> byFile = new HashMap<>();
        for (Track t : playlist.tracks) {
            if (t.isDownloaded()) byFile.put(t.file, t);
        }

        List<Track> fromM3u = new ArrayList<>(byFile.size());
        for (M3uCodec.Entry e : m3u) {
            Track t = byFile.get(e.path);
            if (t != null) fromM3u.add(t);
        }

        List<Track> current = new ArrayList<>(byFile.size());
        for (Track t : playlist.tracks) {
            if (t.isDownloaded()) current.add(t);
        }

        if (fromM3u.size() != current.size() || fromM3u.equals(current)) {
            return false;
        }

        Iterator<Track> replacement = fromM3u.iterator();
        for (int i = 0; i < playlist.tracks.size(); i++) {
            if (playlist.tracks.get(i).isDownloaded()) {
                playlist.tracks.set(i, replacement.next());
            }
        }
        return true;
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }
}
