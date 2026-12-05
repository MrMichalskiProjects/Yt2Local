package MrMichalski.yt2local.ui;

import java.util.Locale;

final class FastScrollMath {

    static final class Jump {
        final int position;
        final int offset;

        Jump(int position, int offset) {
            this.position = position;
            this.offset = offset;
        }
    }

    private FastScrollMath() {
    }

    static boolean worthShowing(int range, int extent) {
        return extent > 0 && range > extent * 3;
    }

    static float travel(int height, int bottomInset, int thumbHeight) {
        return Math.max(0, height - bottomInset - thumbHeight);
    }

    static float thumbTop(int offset, int range, int extent, float travel) {
        float fraction = offset / (float) Math.max(1, range - extent);
        return Math.max(0f, Math.min(1f, fraction)) * travel;
    }

    static float dragTop(float thumbTop, float touchY, int thumbHeight, float travel) {
        return Math.max(0f, Math.min(travel, thumbTop + touchY - thumbHeight / 2f));
    }

    static Jump jump(float top, float travel, int range, int extent, int count) {
        if (travel <= 0 || range <= 0 || count <= 0) return null;
        float rowHeight = range / (float) count;
        float offset = top / travel * Math.max(0, range - extent);
        int position = Math.min(count - 1, (int) (offset / rowHeight));
        return new Jump(position, -Math.round(offset - position * rowHeight));
    }

    static String label(int position) {
        return String.format(Locale.US, "%03d", position + 1);
    }
}
