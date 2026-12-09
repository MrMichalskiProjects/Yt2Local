package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

public class Media {

    public String key = SourceKey.FILE;
    @Nullable public String url;
    @Nullable public String originalName;

    public Media() {
    }

    public Media(String key, @Nullable String url, @Nullable String originalName) {
        this.key = key;
        this.url = url;
        this.originalName = originalName;
    }

    public Media copy() {
        return new Media(key, url, originalName);
    }

    public boolean isFile() {
        return SourceKey.isFile(key);
    }

    public boolean hasUrl() {
        return url != null && !url.trim().isEmpty();
    }
}
