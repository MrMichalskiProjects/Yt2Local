package MrMichalski.yt2local.usecase;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;

public interface TagWriter {

    boolean supports(String extension);

    void write(File file, @Nullable String title, @Nullable String artist) throws IOException;

    void writeArtwork(File file, byte[] image, String mime) throws IOException;
}
