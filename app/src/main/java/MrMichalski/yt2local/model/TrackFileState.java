package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

public final class TrackFileState {

    @Nullable public final String file;
    public final long bytes;
    @Nullable public final String format;
    public final int durationSec;
    @Nullable public final String downloadedAt;
    public final TrackState state;
    @Nullable public final String error;
    @Nullable final Media media;

    TrackFileState(@Nullable String file, long bytes, @Nullable String format, int durationSec,
                   @Nullable String downloadedAt, TrackState state, @Nullable String error,
                   @Nullable Media media) {
        this.file = file;
        this.bytes = bytes;
        this.format = format;
        this.durationSec = durationSec;
        this.downloadedAt = downloadedAt;
        this.state = state;
        this.error = error;
        this.media = media == null ? null : media.copy();
    }
}
