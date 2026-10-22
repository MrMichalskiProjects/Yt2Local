package MrMichalski.yt2local.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

public class Track {

    public String videoId;

    public int order;

    public String title;
    @Nullable public String artist;

    public int durationSec;

    @Nullable public String url;

    @Nullable public String channel;

    @Nullable public String file;

    public TrackState state = TrackState.PENDING;

    @Nullable public String format;

    public long bytes;

    @Nullable public String downloadedAt;

    @Nullable public String error;

    public Track() {
    }

    public Track(String videoId, String title, @Nullable String artist, int durationSec) {
        this.videoId = videoId;
        this.title = title;
        this.artist = artist;
        this.durationSec = durationSec;
        this.url = watchUrl(videoId);
    }

    public static String watchUrl(String videoId) {
        return "https://www.youtube.com/watch?v=" + videoId;
    }

    public String displayName() {
        if (artist != null && !artist.isEmpty()) {
            return artist + " - " + title;
        }
        return title;
    }

    public String fileNameFor(int position, String extension) {
        String base = String.format(Locale.US, "%03d - %s", position + 1, displayName());
        return FileNames.sanitize(base) + "." + extension;
    }

    public boolean isDownloaded() {
        return state == TrackState.DOWNLOADED && file != null;
    }

    @NonNull
    @Override
    public String toString() {
        return "Track{" + videoId + " " + displayName() + " " + state + "}";
    }
}
