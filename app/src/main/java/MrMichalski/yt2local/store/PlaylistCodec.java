package MrMichalski.yt2local.store;

import MrMichalski.yt2local.model.Media;
import MrMichalski.yt2local.model.Origin;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Remote;
import MrMichalski.yt2local.model.SourceKey;
import MrMichalski.yt2local.model.Tombstone;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.model.UpstreamSnapshot;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PlaylistCodec {

    public static final String FORMAT = "yt2local.playlist";
    public static final int VERSION = 1;

    private PlaylistCodec() {
    }

    public static String write(Playlist playlist) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("format", FORMAT);
        root.put("version", VERSION);

        JSONObject meta = new JSONObject();
        meta.put("title", playlist.title);
        putIfPresent(meta, "createdAt", playlist.createdAt);
        putIfPresent(meta, "m3uHash", playlist.m3uHash);
        root.put("playlist", meta);

        JSONObject remotes = new JSONObject();
        for (Map.Entry<String, Remote> e : playlist.remotes.entrySet()) {
            Remote r = e.getValue();
            JSONObject o = new JSONObject();
            o.put("provider", r.provider);
            putIfPresent(o, "id", r.id);
            putIfPresent(o, "url", r.url);
            o.put("title", r.title);
            o.put("addedAt", r.addedAt);
            putIfPresent(o, "lastSyncedAt", r.lastSyncedAt);
            o.put("onRemoved", r.onRemoved);
            remotes.put(e.getKey(), o);
        }
        root.put("remotes", remotes);

        JSONArray order = new JSONArray();
        JSONObject tracks = new JSONObject();
        for (Track t : playlist.tracks) {
            order.put(t.id);
            tracks.put(t.id, trackJson(t));
        }
        root.put("order", order);
        root.put("tracks", tracks);

        JSONArray removed = new JSONArray();
        for (Tombstone tb : playlist.removed) {
            JSONObject o = new JSONObject();
            o.put("remote", tb.remote);
            o.put("key", tb.key);
            o.put("occurrence", tb.occurrence);
            putIfPresent(o, "title", tb.title);
            o.put("removedAt", tb.removedAt);
            removed.put(o);
        }
        root.put("removed", removed);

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
            throw new JSONException("playlist file is version " + version
                    + ", this build understands up to " + VERSION);
        }

        Playlist p = new Playlist();
        p.folderUri = folderUri;
        p.slug = slug;

        JSONObject meta = root.optJSONObject("playlist");
        if (meta != null) {
            p.title = meta.optString("title", slug);
            p.createdAt = meta.optString("createdAt", Timestamps.now());
            p.m3uHash = optNullable(meta, "m3uHash");
        } else {
            p.title = slug;
            p.createdAt = Timestamps.now();
        }

        JSONObject remotes = root.optJSONObject("remotes");
        if (remotes != null) {
            for (Iterator<String> it = remotes.keys(); it.hasNext(); ) {
                String ref = it.next();
                JSONObject o = remotes.optJSONObject(ref);
                if (o == null) continue;
                Remote r = new Remote();
                r.provider = o.optString("provider", "youtube");
                r.id = optNullable(o, "id");
                r.url = optNullable(o, "url");
                r.title = o.optString("title", p.title);
                r.addedAt = o.optString("addedAt", p.createdAt);
                r.lastSyncedAt = optNullable(o, "lastSyncedAt");
                r.onRemoved = o.optString("onRemoved", Remote.ON_REMOVED_KEEP);
                p.remotes.put(ref, r);
            }
        }

        Map<String, Track> byId = new LinkedHashMap<>();
        JSONObject tracks = root.optJSONObject("tracks");
        if (tracks != null) {
            for (Iterator<String> it = tracks.keys(); it.hasNext(); ) {
                String id = it.next();
                JSONObject o = tracks.optJSONObject(id);
                if (o == null) continue;
                byId.put(id, readTrack(id, o));
            }
        }

        JSONArray order = root.optJSONArray("order");
        if (order != null) {
            for (int i = 0; i < order.length(); i++) {
                String id = order.optString(i, null);
                if (id == null) continue;
                Track t = byId.remove(id);
                if (t != null) p.tracks.add(t);
            }
        }
        p.tracks.addAll(byId.values());

        JSONArray removed = root.optJSONArray("removed");
        if (removed != null) {
            for (int i = 0; i < removed.length(); i++) {
                JSONObject o = removed.optJSONObject(i);
                if (o == null) continue;
                Tombstone tb = new Tombstone();
                tb.remote = o.optString("remote", "");
                tb.key = o.optString("key", "");
                tb.occurrence = o.optInt("occurrence", 1);
                tb.title = optNullable(o, "title");
                tb.removedAt = o.optString("removedAt", Timestamps.now());
                p.removed.add(tb);
            }
        }

        return p;
    }

    private static JSONObject trackJson(Track t) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("title", t.title);
        putIfPresent(o, "artist", t.artist);
        o.put("durationSec", t.durationSec);

        if (!t.edited.isEmpty()) {
            JSONArray edited = new JSONArray();
            for (String field : t.edited) edited.put(field);
            o.put("edited", edited);
        }

        o.put("origin", originJson(t.origin));
        o.put("media", mediaJson(t.media));
        o.put("file", fileJson(t));
        return o;
    }

    private static JSONObject originJson(Origin origin) throws JSONException {
        JSONObject o = new JSONObject();
        Origin src = origin == null ? new Origin() : origin;
        o.put("kind", src.kind);
        if (src.isRemote()) {
            o.put("remote", src.remote);
            o.put("key", src.key);
            o.put("occurrence", src.occurrence);
            putIfPresent(o, "status", src.status);
            putIfPresent(o, "lastSeenAt", src.lastSeenAt);
            if (src.upstream != null) {
                JSONObject u = new JSONObject();
                u.put("title", src.upstream.title);
                putIfPresent(u, "channel", src.upstream.channel);
                u.put("durationSec", src.upstream.durationSec);
                putIfPresent(u, "url", src.upstream.url);
                putIfPresent(u, "thumbnail", src.upstream.thumbnail);
                o.put("upstream", u);
            }
        } else {
            putIfPresent(o, "addedAt", src.addedAt);
        }
        return o;
    }

    private static JSONObject mediaJson(Media media) throws JSONException {
        Media src = media == null ? new Media() : media;
        JSONObject o = new JSONObject();
        o.put("key", src.key);
        putIfPresent(o, "url", src.url);
        putIfPresent(o, "originalName", src.originalName);
        return o;
    }

    private static JSONObject fileJson(Track t) throws JSONException {
        JSONObject o = new JSONObject();
        putIfPresent(o, "name", t.file);
        o.put("state", t.state.toJson());
        putIfPresent(o, "format", t.format);
        if (t.bytes > 0) o.put("bytes", t.bytes);
        putIfPresent(o, "downloadedAt", t.downloadedAt);
        putIfPresent(o, "error", t.error);
        return o;
    }

    private static Track readTrack(String id, JSONObject o) {
        Track t = new Track();
        t.id = id;
        t.title = o.optString("title", id);
        t.artist = optNullable(o, "artist");
        t.durationSec = o.optInt("durationSec", 0);

        JSONArray edited = o.optJSONArray("edited");
        if (edited != null) {
            for (int i = 0; i < edited.length(); i++) {
                String field = edited.optString(i, null);
                if (field != null) t.edited.add(field);
            }
        }

        t.origin = readOrigin(o.optJSONObject("origin"));
        t.media = readMedia(o.optJSONObject("media"), t.origin);

        JSONObject file = o.optJSONObject("file");
        if (file != null) {
            t.file = optNullable(file, "name");
            t.state = TrackState.fromJson(file.optString("state", null));
            t.format = optNullable(file, "format");
            t.bytes = file.optLong("bytes", 0L);
            t.downloadedAt = optNullable(file, "downloadedAt");
            t.error = optNullable(file, "error");
        }

        if (t.state == TrackState.DOWNLOADING) {
            t.state = TrackState.PENDING;
        }
        if (t.state == TrackState.DOWNLOADED && t.file == null) {
            t.state = TrackState.PENDING;
        }
        return t;
    }

    private static Origin readOrigin(JSONObject o) {
        if (o == null) return new Origin();
        Origin origin = new Origin();
        origin.kind = o.optString("kind", Origin.KIND_MANUAL);
        if (!origin.isRemote()) {
            origin.kind = Origin.KIND_MANUAL;
            origin.addedAt = optNullable(o, "addedAt");
            return origin;
        }
        origin.remote = optNullable(o, "remote");
        origin.key = optNullable(o, "key");
        origin.occurrence = o.optInt("occurrence", 1);
        origin.status = o.optString("status", Origin.STATUS_PRESENT);
        origin.lastSeenAt = optNullable(o, "lastSeenAt");

        JSONObject u = o.optJSONObject("upstream");
        if (u != null) {
            origin.upstream = new UpstreamSnapshot(
                    u.optString("title", ""),
                    optNullable(u, "channel"),
                    u.optInt("durationSec", 0),
                    optNullable(u, "url"),
                    optNullable(u, "thumbnail"));
        }
        return origin;
    }

    private static Media readMedia(JSONObject o, Origin origin) {
        Media media = new Media();
        if (o != null) {
            media.key = o.optString("key", null);
            media.url = optNullable(o, "url");
            media.originalName = optNullable(o, "originalName");
        }
        if (media.key == null || media.key.isEmpty()) {
            if (origin.isRemote() && origin.key != null) {
                media.key = origin.key;
                if (origin.upstream != null) media.url = origin.upstream.url;
            } else {
                media.key = SourceKey.FILE;
            }
        }
        return media;
    }

    private static void putIfPresent(JSONObject o, String key, String value) throws JSONException {
        if (value != null && !value.isEmpty()) o.put(key, value);
    }

    private static String optNullable(JSONObject o, String key) {
        if (!o.has(key) || o.isNull(key)) return null;
        String s = o.optString(key, "");
        return s.isEmpty() ? null : s;
    }
}
