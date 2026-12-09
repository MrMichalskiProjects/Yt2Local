package MrMichalski.yt2local.usecase;

import java.io.File;
import java.io.IOException;

import MrMichalski.yt2local.model.FileNames;
import MrMichalski.yt2local.model.MediaTypes;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

public final class SwapCoverArt {

    private final AudioFolder folder;
    private final TagWriter tags;
    private final PlaylistWriter writer;
    private final File scratchDir;

    public SwapCoverArt(AudioFolder folder, TagWriter tags, PlaylistWriter writer,
                        File scratchDir) {
        this.folder = folder;
        this.tags = tags;
        this.writer = writer;
        this.scratchDir = scratchDir;
    }

    public void swap(Playlist playlist, Track track, ImageSource source) throws IOException {
        String file;
        String id;
        synchronized (playlist) {
            file = track.file;
            id = track.id;
        }
        if (file == null) throw new TrackException(TrackException.Reason.NOT_DOWNLOADED, "");

        String extension = FileNames.extensionOf(file, "m4a");
        if (!tags.supports(extension)) {
            throw new TrackException(TrackException.Reason.UNSUPPORTED_FORMAT, extension);
        }

        Image image = source.load();
        File tagged = ScratchFiles.create(scratchDir, "art-", extension);
        try {
            folder.copyOut(file, tagged);
            tags.writeArtwork(tagged, image.bytes, image.mime);
            long bytes = tagged.length();

            String copy = folder.importNew(tagged, "art-" + id + "." + extension,
                    MediaTypes.audio(extension));
            try {
                folder.delete(file);
            } catch (IOException | RuntimeException e) {
                folder.deleteQuietly(copy);
                throw new IOException("could not replace the audio file", e);
            }
            String finalName = folder.rename(copy, file);

            synchronized (playlist) {
                track.file = finalName;
                track.bytes = bytes;
                writer.save(playlist);
            }
        } finally {
            tagged.delete();
        }
    }
}
