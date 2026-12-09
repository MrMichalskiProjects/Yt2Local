package MrMichalski.yt2local.usecase;

import java.io.IOException;

import MrMichalski.yt2local.model.Playlist;

public final class ForgetAudio implements AudioDisposal {

    private final AudioFolder folder;

    public ForgetAudio(AudioFolder folder) {
        this.folder = folder;
    }

    @Override
    public void dispose(String fileName) throws IOException {
        folder.moveToSubfolder(fileName, Playlist.FORGOTTEN_FOLDER);
    }
}
