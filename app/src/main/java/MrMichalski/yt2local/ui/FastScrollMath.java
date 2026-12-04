package MrMichalski.yt2local.ui;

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

    static boolean worthShowing(int range, int extent) { throw new UnsupportedOperationException(); }
    static float travel(int height, int bottomInset, int thumbHeight) { throw new UnsupportedOperationException(); }
    static float thumbTop(int offset, int range, int extent, float travel) { throw new UnsupportedOperationException(); }
    static float dragTop(float thumbTop, float touchY, int thumbHeight, float travel) { throw new UnsupportedOperationException(); }
    static Jump jump(float top, float travel, int range, int extent, int count) { throw new UnsupportedOperationException(); }
    static String label(int position) { throw new UnsupportedOperationException(); }
}
