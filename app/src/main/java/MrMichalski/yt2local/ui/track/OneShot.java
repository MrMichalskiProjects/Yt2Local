package MrMichalski.yt2local.ui.track;

import androidx.annotation.Nullable;

final class OneShot<T> {

    private final T content;
    private boolean taken;

    OneShot(T content) {
        this.content = content;
    }

    @Nullable
    T take() {
        if (taken) return null;
        taken = true;
        return content;
    }
}
