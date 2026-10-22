package MrMichalski.yt2local.model;

public enum TrackState {
    PENDING,
    DOWNLOADING,
    DOWNLOADED,
    FAILED,
    MISSING;

    public String toJson() {
        return name().toLowerCase(java.util.Locale.US);
    }

    public static TrackState fromJson(String s) {
        if (s == null) return PENDING;
        try {
            return valueOf(s.toUpperCase(java.util.Locale.US));
        } catch (IllegalArgumentException e) {
            return PENDING;
        }
    }
}
