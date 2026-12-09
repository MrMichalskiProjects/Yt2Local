package MrMichalski.yt2local.engine;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;

import MrMichalski.yt2local.usecase.TagWriter;

public final class AudioTagWriter implements TagWriter {

    @Override
    public boolean supports(String extension) {
        return AudioTags.supports(extension);
    }

    @Override
    public void write(File file, @Nullable String title, @Nullable String artist)
            throws IOException {
        try {
            AudioTags.write(file, title, artist);
        } catch (Exception | LinkageError e) {
            throw asIoException(e);
        }
    }

    @Override
    public void writeArtwork(File file, byte[] image, String mime) throws IOException {
        try {
            AudioTags.writeArtwork(file, image, mime);
        } catch (Exception | LinkageError e) {
            throw asIoException(e);
        }
    }

    private static IOException asIoException(Throwable e) {
        if (e instanceof IOException io) return io;
        String message = e.getMessage();
        return new IOException(message == null || message.trim().isEmpty()
                ? e.getClass().getSimpleName() : message, e);
    }
}
