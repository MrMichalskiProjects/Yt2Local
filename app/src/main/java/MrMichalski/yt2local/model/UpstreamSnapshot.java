package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

public class UpstreamSnapshot {

    public String title;
    @Nullable public String channel;
    public int durationSec;
    @Nullable public String url;
    @Nullable public String thumbnail;

    public UpstreamSnapshot() {
    }

    public UpstreamSnapshot(String title, @Nullable String channel, int durationSec,
                            @Nullable String url, @Nullable String thumbnail) {
        this.title = title;
        this.channel = channel;
        this.durationSec = durationSec;
        this.url = url;
        this.thumbnail = thumbnail;
    }
}
