package MrMichalski.yt2local.store;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

import java.util.ArrayList;
import java.util.List;

public final class M3uCodec {

    private M3uCodec() {
    }

    public static final class Entry {
        public final String path;
        public final int durationSec;
        public final String displayName;

        Entry(String path, int durationSec, String displayName) {
            this.path = path;
            this.durationSec = durationSec;
            this.displayName = displayName;
        }
    }

    public static String write(Playlist playlist) {
        StringBuilder sb = new StringBuilder(256);
        sb.append("#EXTM3U\n");
        if (playlist.title != null && !playlist.title.isEmpty()) {
            sb.append("#PLAYLIST:").append(oneLine(playlist.title)).append('\n');
        }
        for (Track t : playlist.tracks) {
            if (!t.isDownloaded()) continue;
            sb.append("#EXTINF:").append(t.durationSec).append(',')
                    .append(oneLine(t.displayName())).append('\n');
            sb.append(t.file).append('\n');
        }
        return sb.toString();
    }

    public static List<Entry> parse(String text) {
        List<Entry> out = new ArrayList<>();
        if (text == null) return out;

        int pendingDuration = 0;
        String pendingName = null;

        for (String rawLine : text.split("\r\n|\r|\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;

            if (line.charAt(0) == '#') {
                if (line.regionMatches(true, 0, "#EXTINF:", 0, 8)) {
                    String rest = line.substring(8);
                    int comma = rest.indexOf(',');
                    String secs = comma >= 0 ? rest.substring(0, comma) : rest;
                    pendingName = comma >= 0 ? rest.substring(comma + 1).trim() : null;
                    pendingDuration = parseDuration(secs);
                }
                continue;
            }

            out.add(new Entry(line, pendingDuration, pendingName));
            pendingDuration = 0;
            pendingName = null;
        }
        return out;
    }

    private static int parseDuration(String s) {
        try {
            double d = Double.parseDouble(s.trim());
            return d < 0 ? 0 : (int) Math.round(d);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String oneLine(String s) {
        return s.replace('\r', ' ').replace('\n', ' ');
    }
}
