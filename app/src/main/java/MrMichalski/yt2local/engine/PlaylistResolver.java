package MrMichalski.yt2local.engine;

import androidx.annotation.Nullable;

import MrMichalski.yt2local.model.SourceKey;
import MrMichalski.yt2local.model.UpstreamEntry;

import com.yausername.youtubedl_android.YoutubeDLException;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PlaylistResolver {

    private PlaylistResolver() {
    }

    public static final class Resolved {
        public String title;
        @Nullable public String playlistId;
        public String url;
        public String provider = "unknown";
        public final List<UpstreamEntry> entries = new ArrayList<>();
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
        resolved.provider = provider(root, "unknown");

        JSONArray entries = root.optJSONArray("entries");
        if (entries == null) {
            resolved.title = firstNonNull(optString(root, "title"), "Untitled");
            UpstreamEntry single = toEntry(root, resolved.provider, 1);
            if (single == null) {
                resolved.unavailableEntries++;
            } else {
                if (!single.available) resolved.unavailableEntries++;
                resolved.entries.add(single);
            }
            return resolved;
        }

        resolved.title = firstNonNull(optString(root, "title"), "Untitled playlist");
        Map<String, Integer> occurrences = new HashMap<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry == null) continue;

            String entryProvider = provider(entry, resolved.provider);
            String id = optString(entry, "id");
            String entryUrl = firstNonNull(optString(entry, "webpage_url"),
                    firstNonNull(optString(entry, "url"), null));
            String key = SourceKey.of(entryProvider, id, entryUrl);
            if (SourceKey.FILE.equals(key)) {
                resolved.unavailableEntries++;
                continue;
            }

            int occurrence = occurrences.merge(key, 1, Integer::sum);
            UpstreamEntry e = toEntry(entry, entryProvider, occurrence);
            if (e == null) {
                resolved.unavailableEntries++;
                continue;
            }
            if (!e.available) resolved.unavailableEntries++;
            resolved.entries.add(e);
        }
        return resolved;
    }

    @Nullable
    private static UpstreamEntry toEntry(JSONObject entry, String provider, int occurrence) {
        String id = optString(entry, "id");
        String webpage = firstNonNull(optString(entry, "webpage_url"),
                optString(entry, "url"));
        String url = webpage == null && "youtube".equals(provider) && id != null
                ? "https://www.youtube.com/watch?v=" + id
                : webpage;

        String key = SourceKey.of(provider, id, url);
        if (SourceKey.FILE.equals(key)) return null;

        String rawTitle = firstNonNull(optString(entry, "title"), id);
        if (rawTitle == null) rawTitle = key;

        boolean placeholder = isPlaceholder(rawTitle);

        String channel = firstNonNull(optString(entry, "channel"), optString(entry, "uploader"));
        String artistField = null;
        JSONArray artists = entry.optJSONArray("artists");
        if (artists != null && artists.length() > 0) {
            artistField = artists.optString(0, null);
        }

        String thumbnail = optString(entry, "thumbnail");
        if (thumbnail == null) {
            JSONArray thumbs = entry.optJSONArray("thumbnails");
            if (thumbs != null && thumbs.length() > 0) {
                JSONObject last = thumbs.optJSONObject(thumbs.length() - 1);
                if (last != null) thumbnail = optString(last, "url");
            }
        }

        UpstreamEntry e = new UpstreamEntry();
        e.key = key;
        e.occurrence = occurrence;
        e.title = rawTitle;
        e.channel = channel;
        e.artist = artistField;
        e.durationSec = (int) Math.round(entry.optDouble("duration", 0));
        e.url = url;
        e.thumbnail = thumbnail;
        e.available = !placeholder;
        return e;
    }

    private static boolean isPlaceholder(String title) {
        return title.equals("[Private video]") || title.equals("[Deleted video]")
                || title.equals("[Unavailable video]");
    }

    private static String provider(JSONObject o, String fallback) {
        String ieKey = optString(o, "ie_key");
        if (ieKey != null) {
            String value = beforeColon(ieKey);
            if (!value.isEmpty()) return value;
        }
        String extractor = optString(o, "extractor");
        if (extractor != null) {
            String value = beforeColon(extractor);
            if (!value.isEmpty()) return value;
        }
        return fallback;
    }

    private static String beforeColon(String value) {
        int colon = value.indexOf(':');
        if (colon >= 0) value = value.substring(0, colon);
        return value.trim().toLowerCase(Locale.US);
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
