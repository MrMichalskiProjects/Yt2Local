package MrMichalski.yt2local.usecase;

import java.io.IOException;
import java.io.InputStream;

import MrMichalski.yt2local.util.Streams;

public final class PickedImageSource implements ImageSource {

    private final PickedFile file;

    public PickedImageSource(PickedFile file) {
        this.file = file;
    }

    @Override
    public Image load() throws IOException {
        byte[] bytes;
        try (InputStream in = file.open()) {
            bytes = Streams.readAll(in);
        }
        return Image.of(bytes, file.mimeType(), file.displayName());
    }
}
