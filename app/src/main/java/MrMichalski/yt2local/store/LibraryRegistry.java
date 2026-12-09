package MrMichalski.yt2local.store;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.Nullable;

import MrMichalski.yt2local.model.Playlist;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class LibraryRegistry {

    private static final String TAG = "LibraryRegistry";
    private static final String FILE_NAME = "library.json";
    private static final String FORMAT = "yt2local.library";
    private static final int VERSION = 1;

    public static final class Entry {
        public String folderUri;
        public String treeUri;
        public String title;
        public String slug;
        public int trackCount;
        public int downloadedCount;
        @Nullable public String lastOpenedAt;

        public Uri folder() {
            return Uri.parse(folderUri);
        }

        public Uri tree() {
            return Uri.parse(treeUri);
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final List<String> roots = new ArrayList<>();

    public List<Entry> entries() {
        return entries;
    }

    public List<String> roots() {
        return roots;
    }

    @Nullable
    public Entry find(String folderUri) {
        for (Entry e : entries) {
            if (e.folderUri.equals(folderUri)) return e;
        }
        return null;
    }

    public void rememberRoot(Uri treeUri) {
        String s = treeUri.toString();
        roots.remove(s);
        roots.add(0, s);
        while (roots.size() > 8) {
            roots.remove(roots.size() - 1);
        }
    }

    public Entry put(Playlist playlist, Uri treeUri) {
        Entry e = find(playlist.folderUri);
        if (e == null) {
            e = new Entry();
            e.folderUri = playlist.folderUri;
            entries.add(e);
        }
        e.treeUri = treeUri.toString();
        e.title = playlist.title;
        e.slug = playlist.slug;
        e.trackCount = playlist.tracks.size();
        e.downloadedCount = playlist.countDownloaded();
        return e;
    }

    public void touch(String folderUri) {
        Entry e = find(folderUri);
        if (e != null) e.lastOpenedAt = Timestamps.now();
    }

    public boolean remove(String folderUri) {
        Entry e = find(folderUri);
        return e != null && entries.remove(e);
    }

    public int prune(Context ctx) {
        int removed = 0;
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            boolean reachable;
            try {
                reachable = Saf.hasPersistedAccess(ctx, e.tree())
                        && Saf.listChildren(ctx, e.folder()).containsKey(
                                e.slug + PlaylistStore.PLAYLIST_SUFFIX);
            } catch (Exception ex) {
                reachable = false;
            }
            if (!reachable) {
                entries.remove(i);
                removed++;
            }
        }
        return removed;
    }

    public static LibraryRegistry load(Context ctx) {
        LibraryRegistry reg = new LibraryRegistry();
        File f = new File(ctx.getFilesDir(), FILE_NAME);
        if (!f.exists()) return reg;

        try {
            byte[] bytes = new byte[(int) f.length()];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                int read = 0;
                while (read < bytes.length) {
                    int n = in.read(bytes, read, bytes.length - read);
                    if (n < 0) break;
                    read += n;
                }
            }
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));

            JSONArray rootsArr = root.optJSONArray("roots");
            if (rootsArr != null) {
                for (int i = 0; i < rootsArr.length(); i++) {
                    reg.roots.add(rootsArr.getString(i));
                }
            }

            JSONArray arr = root.optJSONArray("playlists");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    Entry e = new Entry();
                    e.folderUri = o.getString("folderUri");
                    e.treeUri = o.optString("treeUri", e.folderUri);
                    e.title = o.optString("title", "");
                    e.slug = o.optString("slug", e.title);
                    e.trackCount = o.optInt("trackCount", 0);
                    e.downloadedCount = o.optInt("downloadedCount", 0);
                    e.lastOpenedAt = o.has("lastOpenedAt") ? o.optString("lastOpenedAt") : null;
                    reg.entries.add(e);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "could not read " + FILE_NAME + ", starting with an empty library", e);
            reg.entries.clear();
            reg.roots.clear();
        }
        return reg;
    }

    public void save(Context ctx) {
        try {
            JSONObject root = new JSONObject();
            root.put("format", FORMAT);
            root.put("version", VERSION);

            JSONArray rootsArr = new JSONArray();
            for (String s : roots) {
                rootsArr.put(s);
            }
            root.put("roots", rootsArr);

            JSONArray arr = new JSONArray();
            for (Entry e : entries) {
                JSONObject o = new JSONObject();
                o.put("folderUri", e.folderUri);
                o.put("treeUri", e.treeUri);
                o.put("title", e.title);
                o.put("slug", e.slug);
                o.put("trackCount", e.trackCount);
                o.put("downloadedCount", e.downloadedCount);
                if (e.lastOpenedAt != null) o.put("lastOpenedAt", e.lastOpenedAt);
                arr.put(o);
            }
            root.put("playlists", arr);

            File f = new File(ctx.getFilesDir(), FILE_NAME);
            try (OutputStream out = new FileOutputStream(f)) {
                out.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
            }
        } catch (JSONException | IOException e) {
            Log.e(TAG, "could not save " + FILE_NAME, e);
        }
    }
}
