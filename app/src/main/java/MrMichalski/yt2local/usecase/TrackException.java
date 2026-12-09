package MrMichalski.yt2local.usecase;

import java.io.IOException;

public final class TrackException extends IOException {

    public enum Reason {
        NOT_DOWNLOADED,
        UNSUPPORTED_FORMAT,
    }

    public final Reason reason;
    public final String detail;

    public TrackException(Reason reason, String detail) {
        super(detail.isEmpty() ? reason.name() : reason.name() + ": " + detail);
        this.reason = reason;
        this.detail = detail;
    }
}
