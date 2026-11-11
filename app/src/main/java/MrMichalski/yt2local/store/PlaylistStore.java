package MrMichalski.yt2local.store;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.Nullable;

import MrMichalski.yt2local.model.FileNames;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PlaylistStore {

    private static final String TAG = "PlaylistStore";

    public static final String SOURCES_SUFFIX = ".sources.json";
    public static final String M3U_SUFFIX = ".m3u8";

    private static final String MIME_JSON = "application/json";
    private static final String MIME_M3U = "audio/x-mpegurl";
    public static final String FORGOTTEN_FOLDER = "forgotten";

    private PlaylistStore() {
    }

    @Nullable
    public static String slugOf(Map<String, Uri> children) {
        for (String name : children.keySet()) {
            if (name.endsWith(SOURCES_SUFFIX)) {
                return name.substring(0, name.length() - SOURCES_SUFFIX.length());
            }
        }
        return null;
    }

    public static Playlist load(Context ctx, Uri folderDocUri) throws IOException, JSONException {
        Map<String, Uri> children = Saf.listChildren(ctx, folderDocUri);
        String slug = slugOf(children);
        if (slug == null) {
            throw new IOException("no " + SOURCES_SUFFIX + " in this folder");
        }

        Uri sourcesUri = children.get(slug + SOURCES_SUFFIX);
        Playlist playlist = SourcesCodec.read(
                Saf.readText(ctx, sourcesUri), folderDocUri.toString(), slug);

        Uri m3uUri = children.get(slug + M3U_SUFFIX);
        List<M3uCodec.Entry> entries = m3uUri == null
                ? java.util.Collections.emptyList()
                : M3uCodec.parse(Saf.readText(ctx, m3uUri));

        Set<String> audioPresent = new HashSet<>(children.keySet());
        audioPresent.remove(slug + SOURCES_SUFFIX);
        audioPresent.remove(slug + M3U_SUFFIX);

        if (PlaylistReconciler.reconcile(playlist, entries, audioPresent)) {
            Log.i(TAG, "reconciled " + slug + " against folder contents");
            save(ctx, playlist);
        }
        return playlist;
    }

    public static void save(Context ctx, Playlist playlist) throws IOException, JSONException {
        Uri folder = Uri.parse(playlist.folderUri);

        Uri sourcesUri = Saf.ensureFile(ctx, folder, playlist.sourcesFileName(), MIME_JSON);
        if (sourcesUri == null) throw new IOException("cannot create " + playlist.sourcesFileName());
        Saf.writeText(ctx, sourcesUri, SourcesCodec.write(playlist));

        Uri m3uUri = Saf.ensureFile(ctx, folder, playlist.m3uFileName(), MIME_M3U);
        if (m3uUri == null) throw new IOException("cannot create " + playlist.m3uFileName());
        Saf.writeText(ctx, m3uUri, M3uCodec.write(playlist));
    }

    public static Playlist create(Context ctx, Uri parentDocUri, String title,
                                  @Nullable String sourceId, @Nullable String sourceUrl,
                                  List<Track> tracks) throws IOException, JSONException {
        String slug = FileNames.sanitize(title);
        Uri folder = Saf.ensureFolder(ctx, parentDocUri, slug);
        if (folder == null) throw new IOException("cannot create folder " + slug);

        Playlist p = new Playlist();
        p.title = title;
        p.slug = slug;
        p.folderUri = folder.toString();
        p.sourceId = sourceId;
        p.sourceUrl = sourceUrl;
        p.importedAt = Timestamps.now();
        p.lastSyncedAt = p.importedAt;
        p.tracks.addAll(tracks);
        p.renumber();

        save(ctx, p);
        return p;
    }

    public static Uri importAudio(Context ctx, Playlist playlist, File cached, String displayName)
            throws IOException {
        Uri folder = Uri.parse(playlist.folderUri);
        return Saf.copyInto(ctx, cached, folder, displayName, mimeForExtension(
                FileNames.extensionOf(displayName, "bin")));
    }

    public static boolean deleteAudio(Context ctx, Playlist playlist, Track track) {
        if (track.file == null) return false;
        Uri folder = Uri.parse(playlist.folderUri);
        Uri doc = Saf.findChild(ctx, folder, track.file);
        return doc != null && Saf.delete(ctx, doc);
    }

    public static String forgottenPath(Playlist playlist) {
        return Saf.describeDocument(Uri.parse(playlist.folderUri)) + "/" + FORGOTTEN_FOLDER;
    }

    public static void forgetAudio(Context ctx, Playlist playlist, Track track) throws IOException {
        if (track.file == null) return;
        Uri folder = Uri.parse(playlist.folderUri);
        Uri doc = Saf.findChild(ctx, folder, track.file);
        if (doc == null) return;

        Uri forgotten = Saf.ensureFolder(ctx, folder, FORGOTTEN_FOLDER);
        if (forgotten == null) throw new IOException("could not create " + FORGOTTEN_FOLDER + "/");
        String name = Saf.uniqueName(Saf.listChildren(ctx, forgotten), track.file, null);
        Saf.Copy moved = Saf.copyNew(ctx, doc, forgotten, name,
                mimeForExtension(FileNames.extensionOf(track.file, "bin")));
        if (!Saf.delete(ctx, doc)) {
            Saf.delete(ctx, moved.uri);
            throw new IOException("could not move " + track.file + " to " + FORGOTTEN_FOLDER + "/");
        }
    }

    public static boolean deleteFolder(Context ctx, Playlist playlist) {
        return Saf.delete(ctx, Uri.parse(playlist.folderUri));
    }

    public static String mimeForExtension(String ext) {
        switch (ext) {
            case "m4a":
            case "mp4":
                return "audio/mp4";
            case "opus":
                return "audio/opus";
            case "webm":
                return "audio/webm";
            case "ogg":
                return "audio/ogg";
            case "mp3":
                return "audio/mpeg";
            case "flac":
                return "audio/flac";
            case "wav":
                return "audio/wav";
            default:
                return "application/octet-stream";
        }
    }
}
