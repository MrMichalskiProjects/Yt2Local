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

    @NonNull
    @Override
    public String toString() {
        return "Track{" + id + " " + displayName() + " " + state + "}";
    }
}
