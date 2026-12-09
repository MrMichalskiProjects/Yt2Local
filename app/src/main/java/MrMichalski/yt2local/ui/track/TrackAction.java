package MrMichalski.yt2local.ui.track;

import androidx.annotation.IdRes;
import androidx.annotation.StringRes;

import MrMichalski.yt2local.model.Track;

interface TrackAction {

    @IdRes
    int menuId();

    boolean isVisible(Track track);

    @StringRes
    int title(Track track);

    void run(TrackScreen screen, Track track);
}
