package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

public class UpstreamEntry {

    public String key;
    public int occurrence = 1;
    public String title;
    @Nullable public String channel;
    @Nullable public String artist;
    public int durationSec;
    @Nullable public String url;
    @Nullable public String thumbnail;
    public boolean available = true;

    public UpstreamSnapshot snapshot() {
        return new UpstreamSnapshot(title, channel, durationSec, url, thumbnail);
    }

    public String displayTitle() {
        return TrackNaming.from(title, channel, artist).title;
    }

    @Nullable
    public String displayArtist() {
        return TrackNaming.from(title, channel, artist).artist;
    }
}
