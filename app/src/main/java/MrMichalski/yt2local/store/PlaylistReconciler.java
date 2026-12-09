package MrMichalski.yt2local.store;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PlaylistReconciler {

    private static final Set<String> AUDIO_EXTENSIONS = new HashSet<>();

    static {
        AUDIO_EXTENSIONS.add("opus");
        AUDIO_EXTENSIONS.add("ogg");
        AUDIO_EXTENSIONS.add("m4a");
        AUDIO_EXTENSIONS.add("mp4");
        AUDIO_EXTENSIONS.add("webm");
        AUDIO_EXTENSIONS.add("mp3");
        AUDIO_EXTENSIONS.add("flac");
        AUDIO_EXTENSIONS.add("wav");
        AUDIO_EXTENSIONS.add("aac");
        AUDIO_EXTENSIONS.add("mka");
    }

    private PlaylistReconciler() {
    }

    public static boolean syncPresence(Playlist playlist, Set<String> filesPresent) {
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

    public static boolean adoptExternalOrder(Playlist playlist, List<M3uCodec.Entry> m3u) {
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

        int next = 0;
        for (int i = 0; i < playlist.tracks.size(); i++) {
            if (playlist.tracks.get(i).isDownloaded()) {
                playlist.tracks.set(i, fromM3u.get(next++));
            }
        }
        return true;
    }

    public static boolean m3uChanged(Playlist playlist, String m3uText) {
        if (playlist.m3uHash == null) return false;
        if (playlist.m3uHash.equals(Hash.sha256Hex(m3uText))) return false;
        return !m3uText.equals(M3uCodec.write(playlist));
    }

    public static List<String> untrackedFiles(Playlist playlist, Set<String> fileNames) {
        Set<String> known = new HashSet<>();
        for (Track t : playlist.tracks) {
            if (t.file != null) known.add(t.file);
        }

        List<String> out = new ArrayList<>();
        for (String name : fileNames) {
            if (name == null || name.indexOf('/') >= 0) continue;
            if (known.contains(name)) continue;
            if (name.endsWith(PlaylistStore.PLAYLIST_SUFFIX)) continue;
            if (name.endsWith(PlaylistStore.M3U_SUFFIX)) continue;
            if (!AUDIO_EXTENSIONS.contains(extensionOf(name))) continue;
            out.add(name);
        }
        return out;
    }

    private static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.US);
    }
}
