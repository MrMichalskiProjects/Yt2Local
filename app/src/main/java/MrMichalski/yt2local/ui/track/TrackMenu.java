package MrMichalski.yt2local.ui.track;

import android.view.Menu;
import android.view.MenuItem;

import androidx.annotation.Nullable;

import java.util.List;

import MrMichalski.yt2local.model.Track;

final class TrackMenu {

    private final List<TrackAction> actions;

    TrackMenu(List<TrackAction> actions) {
        this.actions = actions;
    }

    void prepare(Menu menu, @Nullable Track track) {
        for (TrackAction action : actions) {
            MenuItem item = menu.findItem(action.menuId());
            if (item == null) continue;
            item.setVisible(track != null && action.isVisible(track));
            if (track != null) item.setTitle(action.title(track));
        }
    }

    boolean dispatch(MenuItem item, @Nullable Track track, TrackScreen screen) {
        if (track == null) return false;
        for (TrackAction action : actions) {
            if (action.menuId() == item.getItemId()) {
                action.run(screen, track);
                return true;
            }
        }
        return false;
    }
}
