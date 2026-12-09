package MrMichalski.yt2local.usecase;

import androidx.annotation.Nullable;

import java.io.IOException;

import MrMichalski.yt2local.model.MediaTypes;

public final class Image {

    public final byte[] bytes;
    public final String mime;

    private Image(byte[] bytes, String mime) {
        this.bytes = bytes;
        this.mime = mime;
    }

    public static Image of(byte[] bytes, @Nullable String reportedMime, String name)
            throws IOException {
        if (bytes.length == 0) throw new IOException("the image is empty");
        String mime = MediaTypes.isImage(reportedMime) ? reportedMime
                : MediaTypes.imageFromName(name);
        return new Image(bytes, mime);
    }
}
