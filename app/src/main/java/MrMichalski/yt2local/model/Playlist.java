package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Playlist {

    public String title;
    public String provider = "youtube";

    @Nullable public String sourceId;
    @Nullable public String sourceUrl;

    public String importedAt;
    @Nullable public String lastSyncedAt;

    public final List<Track> tracks = new ArrayList<>();

    public String folderUri;

    public String slug;

    public String m3uFileName() {
        return slug + ".m3u8";
    }

    public String sourcesFileName() {
        return slug + ".sources.json";
    }

    @Nullable
    public Track findByVideoId(String videoId) {
        for (Track t : tracks) {
            if (t.videoId.equals(videoId)) return t;
        }
        return null;
    }

    public void move(int from, int to) {
        if (from < 0 || to < 0 || from >= tracks.size() || to >= tracks.size() || from == to) return;
        Collections.rotate(tracks.subList(Math.min(from, to), Math.max(from, to) + 1),
                from < to ? -1 : 1);
        renumber();
    }

    public void remove(Track track) {
        tracks.remove(track);
        renumber();
    }

    public void renumber() {
        for (int i = 0; i < tracks.size(); i++) {
            tracks.get(i).order = i;
        }
    }

    public void sortByOrder() {
        Collections.sort(tracks, (a, b) -> Integer.compare(a.order, b.order));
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
}
