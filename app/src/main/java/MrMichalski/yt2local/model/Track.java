package MrMichalski.yt2local.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

public class Track {

    public String id;

    public String title;
    @Nullable public String artist;

    public int durationSec;

    public final Set<String> edited = new LinkedHashSet<>();

    public Origin origin = new Origin();
    public Media media = new Media();

    @Nullable public String file;

    public TrackState state = TrackState.PENDING;

    @Nullable public String format;

    public long bytes;

    @Nullable public String downloadedAt;

    @Nullable public String error;

    public transient boolean keepPreviousFile;

    public Track() {
    }

    public boolean hasEdited(String field) {
        return edited.contains(field);
    }

    public void edit(String field) {
        edited.add(field);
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

    public boolean isOverridden() {
        return origin.isRemote() && origin.key != null && media != null
                && !origin.key.equals(media.key);
    }

    public boolean hasMediaUrl() {
        return media != null && media.hasUrl();
    }

    @Nullable
    public String originalUrl() {
        if (origin == null || !origin.isRemote()) return null;
        String url = origin.upstream == null ? null : origin.upstream.url;
        return url == null || url.trim().isEmpty() ? null : url;
    }

    public boolean canDownload() {
        return hasMediaUrl() || originalUrl() != null;
    }

    public boolean needsOriginal() {
        return isOverridden() && !hasMediaUrl() && originalUrl() != null;
    }

    public void markPending() {
        state = TrackState.PENDING;
        error = null;
    }

    public boolean prepareDownload() {
        if (!hasMediaUrl()) {
            String url = originalUrl();
            if (url == null || origin.key == null) return false;
            if (media != null && media.isFile()) keepPreviousFile = true;
            media = new Media(origin.key, url, null);
        }
        markPending();
        return true;
    }

    public void useUrl(String url) {
        media = new Media(SourceKey.normalizeUrl(url), url, null);
        markPending();
    }

    public void useLocalFile(String file, long bytes, int durationSec,
                             @Nullable String originalName, String now) {
        this.file = file;
        this.bytes = bytes;
        this.format = null;
        this.media = new Media(SourceKey.FILE, null, originalName);
        this.keepPreviousFile = false;
        if (durationSec > 0) this.durationSec = durationSec;
        this.downloadedAt = now;
        this.state = TrackState.DOWNLOADED;
        this.error = null;
    }

    public void rename(String title, @Nullable String artist) {
        this.title = title;
        this.artist = artist;
        edit("title");
        edit("artist");
    }

    public TrackFileState fileState() {
        return new TrackFileState(file, bytes, format, durationSec, downloadedAt, state, error,
                media);
    }

    public void restore(TrackFileState saved) {
        file = saved.file;
        bytes = saved.bytes;
        format = saved.format;
        durationSec = saved.durationSec;
        downloadedAt = saved.downloadedAt;
        state = saved.state;
        error = saved.error;
        media = saved.media == null ? null : saved.media.copy();
    }

    @NonNull
    @Override
    public String toString() {
        return "Track{" + id + " " + displayName() + " " + state + "}";
    }
}
