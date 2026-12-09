package MrMichalski.yt2local.usecase;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

import MrMichalski.yt2local.model.MediaTypes;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackFileState;
import MrMichalski.yt2local.store.Timestamps;
import MrMichalski.yt2local.util.Streams;

public final class SwapRecording {

    private static final String DEFAULT_EXTENSION = "m4a";

    private final AudioFolder folder;
    private final TagWriter tags;
    private final MediaProbe probe;
    private final PlaylistWriter writer;
    private final DownloadQueue queue;
    private final File scratchDir;

    public SwapRecording(AudioFolder folder, TagWriter tags, MediaProbe probe,
                         PlaylistWriter writer, DownloadQueue queue, File scratchDir) {
        this.folder = folder;
        this.tags = tags;
        this.probe = probe;
        this.writer = writer;
        this.queue = queue;
        this.scratchDir = scratchDir;
    }

    public void fromUrl(Playlist playlist, Track track, String url) {
        synchronized (playlist) {
            track.useUrl(url);
        }
        queue.enqueue(playlist, track);
    }

    @Nullable
    public SwapUndo fromFile(Playlist playlist, Track track, PickedFile source)
            throws IOException {
        String extension = source.extension().isEmpty() ? DEFAULT_EXTENSION : source.extension();
        if (!tags.supports(extension)) {
            throw new TrackException(TrackException.Reason.UNSUPPORTED_FORMAT, extension);
        }

        String title;
        String artist;
        String id;
        synchronized (playlist) {
            title = track.title;
            artist = track.artist;
            id = track.id;
        }

        Imported copy = importTagged(source, extension, title, artist, id);

        TrackFileState before;
        synchronized (playlist) {
            if (!playlist.tracks.contains(track)) {
                folder.deleteQuietly(copy.name);
                throw new IOException("the track was removed");
            }
            before = track.fileState();
        }

        String trashed = null;
        if (before.file != null && !before.file.equals(copy.name)) {
            try {
                trashed = folder.moveToSubfolder(before.file, Playlist.TRASH_FOLDER);
            } catch (IOException | RuntimeException e) {
                folder.deleteQuietly(copy.name);
                throw e;
            }
        }

        String desired;
        synchronized (playlist) {
            desired = track.fileNameFor(Math.max(playlist.tracks.indexOf(track), 0), extension);
        }
        String finalName = folder.rename(copy.name, desired);

        synchronized (playlist) {
            track.useLocalFile(finalName, copy.bytes, copy.durationSec, source.displayName(),
                    Timestamps.now());
            writer.save(playlist);
        }
        return trashed == null ? null : new SwapUndo(before, trashed);
    }

    private Imported importTagged(PickedFile source, String extension, @Nullable String title,
                                  @Nullable String artist, String id) throws IOException {
        File tagged = ScratchFiles.create(scratchDir, "swap-", extension);
        try {
            try (InputStream in = source.open()) {
                Streams.copy(in, tagged);
            }
            tags.write(tagged, title, artist);
            long bytes = tagged.length();
            int duration = probe.durationSec(tagged);
            String name = folder.importNew(tagged, "swap-" + id + "." + extension,
                    MediaTypes.audio(extension, source.mimeType()));
            return new Imported(name, bytes, duration);
        } finally {
            tagged.delete();
        }
    }

    private static final class Imported {
        final String name;
        final long bytes;
        final int durationSec;

        Imported(String name, long bytes, int durationSec) {
            this.name = name;
            this.bytes = bytes;
            this.durationSec = durationSec;
        }
    }
}
