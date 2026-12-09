package MrMichalski.yt2local.ui.track;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.AttrRes;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.EnumMap;
import java.util.Map;

import MrMichalski.yt2local.R;
import MrMichalski.yt2local.model.Track;
import MrMichalski.yt2local.model.TrackState;

final class TrackStatusBinder {

    private static final class Style {
        @StringRes final int text;
        @AttrRes final int color;
        final boolean progress;
        final boolean withError;

        Style(@StringRes int text, @AttrRes int color, boolean progress, boolean withError) {
            this.text = text;
            this.color = color;
            this.progress = progress;
            this.withError = withError;
        }
    }

    private static final Map<TrackState, Style> STYLES = new EnumMap<>(TrackState.class);

    static {
        int primary = androidx.appcompat.R.attr.colorPrimary;
        int error = androidx.appcompat.R.attr.colorError;
        int muted = com.google.android.material.R.attr.colorOnSurfaceVariant;
        STYLES.put(TrackState.DOWNLOADING,
                new Style(R.string.track_downloading, primary, true, false));
        STYLES.put(TrackState.FAILED, new Style(R.string.track_failed, error, false, true));
        STYLES.put(TrackState.MISSING, new Style(R.string.track_missing, error, false, false));
        STYLES.put(TrackState.PENDING, new Style(R.string.track_pending, muted, false, false));
    }

    private final TextView status;
    private final LinearProgressIndicator progress;

    TrackStatusBinder(TextView status, LinearProgressIndicator progress) {
        this.status = status;
        this.progress = progress;
    }

    void bind(@Nullable Track track, float percent) {
        Style style = track == null ? null : STYLES.get(track.state);
        if (style == null) {
            progress.setVisibility(View.GONE);
            status.setVisibility(View.GONE);
            return;
        }

        if (style.progress) {
            progress.setVisibility(View.VISIBLE);
            if (percent > 0f) {
                progress.setIndeterminate(false);
                progress.setProgress(Math.round(percent));
            } else {
                progress.setIndeterminate(true);
            }
        } else {
            progress.setVisibility(View.GONE);
        }

        status.setVisibility(View.VISIBLE);
        status.setText(style.withError
                ? status.getContext().getString(style.text, track.error == null ? "" : track.error)
                : status.getContext().getString(style.text));
        status.setTextColor(MaterialColors.getColor(status, style.color));
    }
}
