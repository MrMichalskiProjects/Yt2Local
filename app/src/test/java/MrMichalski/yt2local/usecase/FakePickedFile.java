package MrMichalski.yt2local.usecase;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

final class FakePickedFile implements PickedFile {

    private final String name;
    private final String mime;
    private final String extension;
    private final byte[] bytes;

    FakePickedFile(String name, String mime, String extension, String content) {
        this.name = name;
        this.mime = mime;
        this.extension = extension;
        this.bytes = content.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public String displayName() {
        return name;
    }

    @Override
    public String mimeType() {
        return mime;
    }

    @Override
    public String extension() {
        return extension;
    }

    @Override
    public InputStream open() {
        return new ByteArrayInputStream(bytes);
    }
}
