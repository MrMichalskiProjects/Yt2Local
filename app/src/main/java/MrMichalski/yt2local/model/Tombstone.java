package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

public class Tombstone {

    public String remote;
    public String key;
    public int occurrence = 1;
    @Nullable public String title;
    public String removedAt;

    public Tombstone() {
    }

    public Tombstone(String remote, String key, int occurrence, @Nullable String title,
                     String removedAt) {
        this.remote = remote;
        this.key = key;
        this.occurrence = occurrence;
        this.title = title;
        this.removedAt = removedAt;
    }

    public static Tombstone of(String remote, Origin origin, @Nullable String title, String now) {
        return new Tombstone(remote, origin.key == null ? SourceKey.FILE : origin.key,
                origin.occurrence, title, now);
    }
}
