package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

public class Origin {

    public static final String KIND_REMOTE = "remote";
    public static final String KIND_MANUAL = "manual";

    public static final String STATUS_PRESENT = "present";
    public static final String STATUS_UNAVAILABLE = "unavailable";
    public static final String STATUS_GONE = "gone";

    public String kind = KIND_MANUAL;

    @Nullable public String remote;
    @Nullable public String key;
    public int occurrence = 1;
    @Nullable public String status;
    @Nullable public String lastSeenAt;
    @Nullable public UpstreamSnapshot upstream;

    @Nullable public String addedAt;

    public Origin() {
    }

    public static Origin manual(String addedAt) {
        Origin o = new Origin();
        o.kind = KIND_MANUAL;
        o.addedAt = addedAt;
        return o;
    }

    public static Origin remote(String remote, String key, int occurrence, String status,
                                String lastSeenAt, @Nullable UpstreamSnapshot upstream) {
        Origin o = new Origin();
        o.kind = KIND_REMOTE;
        o.remote = remote;
        o.key = key;
        o.occurrence = occurrence;
        o.status = status;
        o.lastSeenAt = lastSeenAt;
        o.upstream = upstream;
        return o;
    }

    public boolean isRemote() {
        return KIND_REMOTE.equals(kind);
    }

    public boolean isManual() {
        return !isRemote();
    }

    public boolean isPresent() {
        return STATUS_PRESENT.equals(status);
    }

    public boolean isGone() {
        return STATUS_GONE.equals(status);
    }

    public boolean isUnavailable() {
        return STATUS_UNAVAILABLE.equals(status);
    }
}
