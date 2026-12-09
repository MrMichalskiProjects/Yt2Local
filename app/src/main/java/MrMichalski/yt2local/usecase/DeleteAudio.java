package MrMichalski.yt2local.usecase;

import java.io.IOException;

public final class DeleteAudio implements AudioDisposal {

    private final AudioFolder folder;

    public DeleteAudio(AudioFolder folder) {
        this.folder = folder;
    }

    @Override
    public void dispose(String fileName) throws IOException {
        folder.delete(fileName);
    }
}
