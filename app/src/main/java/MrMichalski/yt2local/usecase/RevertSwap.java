package MrMichalski.yt2local.usecase;

import java.io.IOException;

import MrMichalski.yt2local.model.FileNames;
import MrMichalski.yt2local.model.MediaTypes;
import MrMichalski.yt2local.model.Playlist;
import MrMichalski.yt2local.model.Track;

public final class RevertSwap {

    private final AudioFolder folder;
    private final PlaylistWriter writer;

    public RevertSwap(AudioFolder folder, PlaylistWriter writer) {
        this.folder = folder;
        this.writer = writer;
    }

    public void revert(Playlist playlist, Track track, SwapUndo undo) throws IOException {
        String oldName = undo.before.file;
        if (oldName == null) throw new IOException("there is no old recording to restore");

        String extension = FileNames.extensionOf(oldName, "bin");
        String restored = folder.copyFromSubfolder(Playlist.TRASH_FOLDER, undo.trashedName,
                "revert-" + System.currentTimeMillis() + "." + extension,
                MediaTypes.audio(extension));

        String current;
        synchronized (playlist) {
            current = track.file;
        }
        if (current != null && !current.equals(restored)) {
            try {
                folder.delete(current);
            } catch (IOException | RuntimeException e) {
                folder.deleteQuietly(restored);
                throw e;
            }
        }

        String finalName = folder.rename(restored, oldName);

        synchronized (playlist) {
            track.restore(undo.before);
            track.file = finalName;
            writer.save(playlist);
        }

        try {
            discard(undo);
        } catch (IOException ignored) {
        }
    }

    public void discard(SwapUndo undo) throws IOException {
        folder.deleteFromSubfolder(Playlist.TRASH_FOLDER, undo.trashedName);
    }
}
