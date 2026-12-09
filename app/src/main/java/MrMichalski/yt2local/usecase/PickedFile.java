package MrMichalski.yt2local.usecase;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.InputStream;

public interface PickedFile {

    String displayName();

    @Nullable
    String mimeType();

    String extension();

    InputStream open() throws IOException;
}
