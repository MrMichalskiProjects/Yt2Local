package MrMichalski.yt2local.engine;

import androidx.annotation.Nullable;

import MrMichalski.yt2local.model.Track;

import com.yausername.youtubedl_android.YoutubeDLException;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class PlaylistResolver {

    private PlaylistResolver() {
    }

    public static final class Resolved {
        public String title;
        @Nullable public String playlistId;
        public String url;
        public final List<Track> tracks = new ArrayList<>();
        public int unavailableEntries;
    }

    public static Resolved resolve(String url) throws YoutubeDLException, InterruptedException,
            JSONException, com.yausername.youtubedl_android.YoutubeDL.CanceledException {

        YoutubeDLRequest request = new YoutubeDLRequest(url);
        request.addOption("--flat-playlist");
        request.addOption("--dump-single-json");
        request.addOption("--yes-playlist");
        request.addOption("--no-warnings");

        YoutubeDLResponse response = Ytdlp.run(request, null);
        String out = response.getOut();
        if (out == null || out.trim().isEmpty()) {
            throw new YoutubeDLException("yt-dlp returned nothing for " + url + "\n"
                    + response.getErr());
        }

        JSONObject root = new JSONObject(out.trim());
        Resolved resolved = new Resolved();
        resolved.playlistId = optString(root, "id");
        resolved.url = firstNonNull(optString(root, "webpage_url"), url);

        JSONArray entries = root.optJSONArray("entries");
        if (entries == null) {
            Track single = toTrack(root);
            resolved.title = single != null ? single.title : "Untitled";
            if (single != null) {
                resolved.tracks.add(single);
            } else {
                resolved.unavailableEntries++;
            }
            return resolved;
        }

        resolved.title = firstNonNull(optString(root, "title"), "Untitled playlist");
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry == null) continue;
            Track t = toTrack(entry);
            if (t == null) {
                resolved.unavailableEntries++;
                continue;
            }
            t.order = resolved.tracks.size();
            resolved.tracks.add(t);
        }
        return resolved;
    }

    @Nullable
    private static Track toTrack(JSONObject entry) {
        String id = optString(entry, "id");
        if (id == null) return null;

        String rawTitle = firstNonNull(optString(entry, "title"), id);
        if (rawTitle.equals("[Private video]") || rawTitle.equals("[Deleted video]")
                || rawTitle.equals("[Unavailable video]")) {
            return null;
        }

        String channel = firstNonNull(optString(entry, "channel"), optString(entry, "uploader"));
        String artistField = null;
        JSONArray artists = entry.optJSONArray("artists");
        if (artists != null && artists.length() > 0) {
            artistField = artists.optString(0, null);
        }

        TrackNaming.Named named = TrackNaming.from(rawTitle, channel, artistField);

        Track t = new Track();
        t.videoId = id;
        t.title = named.title;
        t.artist = named.artist;
        t.channel = channel;
        t.durationSec = (int) Math.round(entry.optDouble("duration", 0));
        t.url = firstNonNull(optString(entry, "webpage_url"), Track.watchUrl(id));
        return t;
    }

    @Nullable
    private static String optString(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) return null;
        String s = o.optString(key, "");
        return s.isEmpty() ? null : s;
    }

    @Nullable
    private static String firstNonNull(@Nullable String a, @Nullable String b) {
        return a != null ? a : b;
    }
}
