package MrMichalski.yt2local.ui.track;

import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

final class SwipeNavigator {

    interface Callback {
        boolean canMove(int delta);

        void onMove(int delta);
    }

    private static final int SWIPE_DP = 80;
    private static final int FALLBACK_WIDTH_DP = 320;
    private static final long OUT_MS = 160;
    private static final long IN_MS = 180;

    private final View content;
    private final Callback callback;
    private final GestureDetector detector;
    private final float density;
    private boolean animating;

    SwipeNavigator(Context ctx, View content, Callback callback) {
        this.content = content;
        this.callback = callback;
        this.density = ctx.getResources().getDisplayMetrics().density;
        this.detector = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onFling(@Nullable MotionEvent e1, @Nullable MotionEvent e2,
                                   float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;
                float dx = e2.getX() - e1.getX();
                float dy = e2.getY() - e1.getY();
                if (Math.abs(dx) < SWIPE_DP * density || Math.abs(dx) <= Math.abs(dy)) {
                    return false;
                }
                slide(dx < 0 ? 1 : -1);
                return true;
            }
        });
    }

    void onTouchEvent(MotionEvent event) {
        detector.onTouchEvent(event);
    }

    private void slide(int delta) {
        if (animating || !callback.canMove(delta)) return;
        animating = true;

        int width = content.getWidth();
        if (width <= 0) width = Math.round(FALLBACK_WIDTH_DP * density);
        float outX = delta > 0 ? -width : width;

        content.animate()
                .translationX(outX)
                .alpha(0f)
                .setDuration(OUT_MS)
                .withEndAction(() -> {
                    callback.onMove(delta);
                    content.setTranslationX(-outX);
                    content.setAlpha(0f);
                    content.animate()
                            .translationX(0f)
                            .alpha(1f)
                            .setDuration(IN_MS)
                            .withEndAction(() -> animating = false);
                });
    }
}
