package MrMichalski.yt2local.store;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.Nullable;

import MrMichalski.yt2local.model.FileNames;
import MrMichalski.yt2local.model.Media;
import MrMichalski.yt2local.model.Origin;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Remote;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackIds;
import MrMichalski.yt2local.model.TrackNaming;
import MrMichalski.yt2local.model.TrackState;
import MrMichalski.yt2local.model.UpstreamEntry;

import org.json.JSONException;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PlaylistStore {

    private static final String TAG = "PlaylistStore";

    public static final String PLAYLIST_SUFFIX = ".yt2local.json";
    public static final String M3U_SUFFIX = ".m3u8";

    private static final String MIME_JSON = "application/json";
    private static final String MIME_M3U = "audio/x-mpegurl";
    public static final String FORGOTTEN_FOLDER = "forgotten";
    public static final String TRASH_FOLDER = "trash";

    private PlaylistStore() {
    }

    @Nullable
    public static String slugOf(Map<String, Uri> children) {
        for (String name : children.keySet()) {
            if (name.endsWith(PLAYLIST_SUFFIX)) {
                return name.substring(0, name.length() - PLAYLIST_SUFFIX.length());
            }
        }
        return null;
    }

    public static Playlist load(Context ctx, Uri folderDocUri) throws IOException, JSONException {
        Map<String, Uri> children = Saf.listChildren(ctx, folderDocUri);
        String slug = slugOf(children);
        if (slug == null) {
            throw new IOException("no " + PLAYLIST_SUFFIX + " in this folder");
        }

        Uri playlistUri = children.get(slug + PLAYLIST_SUFFIX);
        Playlist playlist = PlaylistCodec.read(
                Saf.readText(ctx, playlistUri), folderDocUri.toString(), slug);

        Uri m3uUri = children.get(slug + M3U_SUFFIX);
        String m3uText = m3uUri == null ? null : Saf.readText(ctx, m3uUri);

        Set<String> audioPresent = new HashSet<>(children.keySet());
        audioPresent.remove(slug + PLAYLIST_SUFFIX);
        audioPresent.remove(slug + M3U_SUFFIX);

        boolean presenceChanged = PlaylistReconciler.syncPresence(playlist, audioPresent);
        if (m3uText != null && PlaylistReconciler.m3uChanged(playlist, m3uText)) {
            playlist.externalM3uChange = true;
            playlist.externalM3uPaths.clear();
            for (M3uCodec.Entry e : M3uCodec.parse(m3uText)) {
                playlist.externalM3uPaths.add(e.path);
            }
        } else if (presenceChanged) {
            Log.i(TAG, "reconciled " + slug + " against folder contents");
            save(ctx, playlist);
        }
        return playlist;
    }

    public static void save(Context ctx, Playlist playlist) throws IOException, JSONException {
        Uri folder = Uri.parse(playlist.folderUri);

        String m3u = M3uCodec.write(playlist);
        playlist.m3uHash = Hash.sha256Hex(m3u);

        Uri m3uUri = Saf.ensureFile(ctx, folder, playlist.m3uFileName(), MIME_M3U);
        if (m3uUri == null) throw new IOException("cannot create " + playlist.m3uFileName());
        Saf.writeText(ctx, m3uUri, m3u);

        Uri playlistUri = Saf.ensureFile(ctx, folder, playlist.playlistFileName(), MIME_JSON);
        if (playlistUri == null) throw new IOException("cannot create " + playlist.playlistFileName());
        Saf.writeText(ctx, playlistUri, PlaylistCodec.write(playlist));

        playlist.externalM3uChange = false;
        playlist.externalM3uPaths.clear();
    }

    public static Playlist create(Context ctx, Uri parentDocUri, String title,
                                  String provider, @Nullable String remoteId,
                                  @Nullable String remoteUrl,
                                  List<UpstreamEntry> entries) throws IOException, JSONException {
        String slug = FileNames.sanitize(title);
        Uri folder = Saf.ensureFolder(ctx, parentDocUri, slug);
        if (folder == null) throw new IOException("cannot create folder " + slug);

        String now = Timestamps.now();

        Playlist p = new Playlist();
        p.title = title;
        p.slug = slug;
        p.folderUri = folder.toString();
        p.createdAt = now;

        Remote remote = new Remote();
        remote.provider = provider == null ? "unknown" : provider;
        remote.id = remoteId;
        remote.url = remoteUrl;
        remote.title = title;
        remote.addedAt = now;
        remote.lastSyncedAt = now;
        remote.onRemoved = Remote.ON_REMOVED_KEEP;
        p.remotes.put("r1", remote);

        Set<String> taken = new HashSet<>();
        for (UpstreamEntry e : entries) {
            if (!e.available) continue;
            Track t = new Track();
            t.id = TrackIds.newId(taken);
            taken.add(t.id);

            TrackNaming.Named named = TrackNaming.from(e.title, e.channel, e.artist);
            t.title = named.title;
            t.artist = named.artist;
            t.durationSec = e.durationSec;
            t.origin = Origin.remote("r1", e.key, e.occurrence,
                    e.available ? Origin.STATUS_PRESENT : Origin.STATUS_UNAVAILABLE,
                    now, e.snapshot());
            t.media = new Media(e.key, e.url, null);
            t.state = TrackState.PENDING;
            p.tracks.add(t);
        }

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
        moveToFolder(ctx, playlist, track.file, FORGOTTEN_FOLDER);
    }

    public static void trashAudio(Context ctx, Playlist playlist, String fileName)
            throws IOException {
        moveToFolder(ctx, playlist, fileName, TRASH_FOLDER);
    }

    private static void moveToFolder(Context ctx, Playlist playlist, @Nullable String fileName,
                                     String folderName) throws IOException {
        if (fileName == null) return;
        Uri folder = Uri.parse(playlist.folderUri);
        Uri doc = Saf.findChild(ctx, folder, fileName);
        if (doc == null) return;

        Uri targetFolder = Saf.ensureFolder(ctx, folder, folderName);
        if (targetFolder == null) throw new IOException("could not create " + folderName + "/");
        String name = Saf.uniqueName(Saf.listChildren(ctx, targetFolder), fileName, null);
        Saf.Copy moved = Saf.copyNew(ctx, doc, targetFolder, name,
                mimeForExtension(FileNames.extensionOf(fileName, "bin")));
        if (!Saf.delete(ctx, doc)) {
            Saf.delete(ctx, moved.uri);
            throw new IOException("could not move " + fileName + " to " + folderName + "/");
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
