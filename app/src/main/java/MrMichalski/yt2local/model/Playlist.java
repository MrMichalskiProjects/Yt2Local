package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Playlist {

    public static final String FORGOTTEN_FOLDER = "forgotten";
    public static final String TRASH_FOLDER = "trash";

    public String title;

    public String createdAt;

    @Nullable public String m3uHash;

    public final Map<String, Remote> remotes = new LinkedHashMap<>();

    public final List<Tombstone> removed = new ArrayList<>();

    public final List<Track> tracks = new ArrayList<>();

    public String folderUri;

    public String slug;

    public transient boolean externalM3uChange;

    public final transient List<String> externalM3uPaths = new ArrayList<>();

    public String m3uFileName() {
        return slug + ".m3u8";
    }

    public String playlistFileName() {
        return slug + ".yt2local.json";
    }

    @Nullable
    public Track findById(String id) {
        for (Track t : tracks) {
            if (id != null && id.equals(t.id)) return t;
        }
        return null;
    }

    @Nullable
    public Remote remote(@Nullable String ref) {
        return ref == null ? null : remotes.get(ref);
    }

    @Nullable
    public Remote firstRemote() {
        return remotes.isEmpty() ? null : remotes.values().iterator().next();
    }

    @Nullable
    public String sourceUrl() {
        Remote r = firstRemote();
        return r == null ? null : r.url;
    }

    public void move(int from, int to) {
        if (from < 0 || to < 0 || from >= tracks.size() || to >= tracks.size() || from == to) return;
        Collections.rotate(tracks.subList(Math.min(from, to), Math.max(from, to) + 1),
                from < to ? -1 : 1);
    }

    public void remove(Track track) {
        tracks.remove(track);
    }

    @Nullable
    public Track neighbor(@Nullable Track track, int delta) {
        int index = tracks.indexOf(track);
        if (index < 0) return null;
        int target = index + delta;
        return target < 0 || target >= tracks.size() ? null : tracks.get(target);
    }

    public void addTombstoneFor(Track track, String now) {
        Origin o = track.origin;
        if (o == null || !o.isRemote() || o.remote == null || o.key == null) return;
        for (Tombstone tb : removed) {
            if (o.remote.equals(tb.remote) && o.key.equals(tb.key)
                    && o.occurrence == tb.occurrence) {
                return;
            }
        }
        removed.add(Tombstone.of(o.remote, o, track.title, now));
    }

    public int countDownloaded() {
        int n = 0;
        for (Track t : tracks) {
            if (t.isDownloaded()) n++;
        }
        return n;
    }

    public List<Track> pendingOrFailed() {
        List<Track> out = new ArrayList<>();
        for (Track t : tracks) {
            if (t.state == TrackState.PENDING || t.state == TrackState.FAILED
                    || t.state == TrackState.MISSING) {
                out.add(t);
            }
        }
        return out;
    }

    public int countPresent(String remoteRef) {
        int n = 0;
        for (Track t : tracks) {
            if (t.origin != null && t.origin.isRemote()
                    && remoteRef.equals(t.origin.remote) && t.origin.isPresent()) {
                n++;
            }
        }
        return n;
    }
}
