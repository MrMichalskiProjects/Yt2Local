package MrMichalski.yt2local.store;

import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;

public final class SourcesCodec {

    public static final String FORMAT = "yt2local.sources";
    public static final int VERSION = 1;

    private SourcesCodec() {
    }

    public static String write(Playlist playlist) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("format", FORMAT);
        root.put("version", VERSION);

        JSONObject meta = new JSONObject();
        meta.put("title", playlist.title);
        meta.put("provider", playlist.provider);
        putIfPresent(meta, "id", playlist.sourceId);
        putIfPresent(meta, "url", playlist.sourceUrl);
        putIfPresent(meta, "importedAt", playlist.importedAt);
        putIfPresent(meta, "lastSyncedAt", playlist.lastSyncedAt);
        root.put("playlist", meta);

        JSONObject tracks = new JSONObject();
        for (Track t : playlist.tracks) {
            JSONObject o = new JSONObject();
            o.put("order", t.order);
            o.put("title", t.title);
            putIfPresent(o, "artist", t.artist);
            o.put("durationSec", t.durationSec);
            o.put("url", t.url);
            putIfPresent(o, "channel", t.channel);
            putIfPresent(o, "file", t.file);
            o.put("state", t.state.toJson());
            putIfPresent(o, "format", t.format);
            if (t.bytes > 0) o.put("bytes", t.bytes);
            putIfPresent(o, "downloadedAt", t.downloadedAt);
            putIfPresent(o, "error", t.error);
            tracks.put(t.videoId, o);
        }
        root.put("tracks", tracks);

        return root.toString(2);
    }

    public static Playlist read(String json, String folderUri, String slug) throws JSONException {
        JSONObject root = new JSONObject(json);

        String format = root.optString("format", "");
        if (!FORMAT.equals(format)) {
            throw new JSONException("not a " + FORMAT + " file (found \"" + format + "\")");
        }
        int version = root.optInt("version", 0);
        if (version > VERSION) {
            throw new JSONException("sources file is version " + version
                    + ", this build understands up to " + VERSION);
        }

        Playlist p = new Playlist();
        p.folderUri = folderUri;
        p.slug = slug;

        JSONObject meta = root.optJSONObject("playlist");
        if (meta != null) {
            p.title = meta.optString("title", slug);
            p.provider = meta.optString("provider", "youtube");
            p.sourceId = optNullable(meta, "id");
            p.sourceUrl = optNullable(meta, "url");
            p.importedAt = meta.optString("importedAt", Timestamps.now());
            p.lastSyncedAt = optNullable(meta, "lastSyncedAt");
        } else {
            p.title = slug;
            p.importedAt = Timestamps.now();
        }

        JSONObject tracks = root.optJSONObject("tracks");
        if (tracks != null) {
            for (Iterator<String> it = tracks.keys(); it.hasNext(); ) {
                String videoId = it.next();
                JSONObject o = tracks.optJSONObject(videoId);
                if (o == null) continue;

                Track t = new Track();
                t.videoId = videoId;
                t.order = o.optInt("order", p.tracks.size());
                t.title = o.optString("title", videoId);
                t.artist = optNullable(o, "artist");
                t.durationSec = o.optInt("durationSec", 0);
                t.url = videoId.startsWith(PlaylistReconciler.LOCAL_ID_PREFIX)
                        ? null
                        : firstNonNull(optNullable(o, "url"), Track.watchUrl(videoId));
                t.channel = optNullable(o, "channel");
                t.file = optNullable(o, "file");
                t.state = TrackState.fromJson(o.optString("state", null));
                t.format = optNullable(o, "format");
                t.bytes = o.optLong("bytes", 0L);
                t.downloadedAt = optNullable(o, "downloadedAt");
                t.error = optNullable(o, "error");

                if (t.state == TrackState.DOWNLOADED && t.file == null) {
                    t.state = TrackState.PENDING;
                }
                p.tracks.add(t);
            }
        }

        p.sortByOrder();
        p.renumber();
        return p;
    }

    private static void putIfPresent(JSONObject o, String key, String value) throws JSONException {
        if (value != null && !value.isEmpty()) o.put(key, value);
    }

    private static String firstNonNull(String a, String b) {
        return a != null ? a : b;
    }

    private static String optNullable(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) return null;
        String s = o.optString(key, "");
        return s.isEmpty() ? null : s;
    }
}
