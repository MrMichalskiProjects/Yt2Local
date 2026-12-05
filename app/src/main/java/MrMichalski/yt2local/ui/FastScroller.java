package MrMichalski.yt2local.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import androidx.interpolator.view.animation.LinearOutSlowInInterpolator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

import java.util.Collections;

public class FastScroller extends FrameLayout {

    private static final long SHOW_MS = 150;
    private static final long HIDE_MS = 200;
    private static final long HIDE_DELAY_MS = 1500;
    private static final Interpolator SHOW_INTERPOLATOR = new LinearOutSlowInInterpolator();
    private static final Interpolator HIDE_INTERPOLATOR = new FastOutSlowInInterpolator();

    private final FrameLayout thumb;
    private final TextView bubble;
    private final Rect thumbRect = new Rect();
    private final int thumbHeight;
    private final int touchWidth;
    private final int hiddenX;
    private final Runnable hideRunnable;

    private RecyclerView recyclerView;
    private int bottomInset;
    private boolean shown;
    private boolean dragging;
    private boolean suppressed;

    private final RecyclerView.OnScrollListener scrollListener = new RecyclerView.OnScrollListener() {
        @Override
        public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
            if (dy == 0 || dragging || suppressed) return;
            int range = rv.computeVerticalScrollRange();
            int extent = rv.computeVerticalScrollExtent();
            if (!FastScrollMath.worthShowing(range, extent)) return;
            show();
            float travel = travel();
            if (travel <= 0) return;
            setThumbTop(FastScrollMath.thumbTop(rv.computeVerticalScrollOffset(), range, extent, travel));
        }

        @Override
        public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
            if (newState == RecyclerView.SCROLL_STATE_IDLE && !dragging) hideLater();
        }
    };

    public FastScroller(Context context) { this(context, null); }

    public FastScroller(Context context, AttributeSet attrs) { this(context, attrs, 0); }

    @SuppressLint("ClickableViewAccessibility")
    public FastScroller(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        float density = getResources().getDisplayMetrics().density;
        touchWidth = Math.round(48 * density);
        thumbHeight = Math.round(48 * density);
        hiddenX = touchWidth + Math.round(4 * density);
        int pad = Math.round(8 * density);

        thumb = new FrameLayout(context);
        thumb.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        View pill = new View(context);
        pill.setBackground(rounded(3 * density, androidx.appcompat.R.attr.colorPrimary));
        thumb.addView(pill, new FrameLayout.LayoutParams(
                Math.round(6 * density), LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
        addView(thumb, new FrameLayout.LayoutParams(
                touchWidth, thumbHeight, Gravity.TOP | Gravity.END));

        bubble = new TextView(context);
        bubble.setBackground(rounded(12 * density,
                com.google.android.material.R.attr.colorSurface));
        bubble.setElevation(2 * density);
        bubble.setGravity(Gravity.CENTER);
        bubble.setMinWidth(Math.round(40 * density));
        bubble.setPadding(pad, pad / 2, pad, pad / 2);
        bubble.setTextAppearance(
                com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        bubble.setVisibility(GONE);
        bubble.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        FrameLayout.LayoutParams bubbleParams = new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        bubbleParams.setMarginEnd(touchWidth + pad);
        addView(bubble, bubbleParams);

        thumb.setTranslationX(hiddenX);
        thumb.setOnTouchListener(this::onThumbTouch);
        hideRunnable = () -> {
            if (dragging || suppressed) return;
            shown = false;
            animateX(hiddenX, HIDE_MS, HIDE_INTERPOLATOR);
        };
    }

    private GradientDrawable rounded(float radius, int colorAttr) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(radius);
        shape.setColor(MaterialColors.getColor(this, colorAttr));
        return shape;
    }

    public void attachTo(RecyclerView rv) {
        detach();
        recyclerView = rv;
        rv.addOnScrollListener(scrollListener);
    }

    public void detach() {
        removeCallbacks(hideRunnable);
        if (recyclerView != null) recyclerView.removeOnScrollListener(scrollListener);
        recyclerView = null;
        dragging = false;
        bubble.setVisibility(GONE);
        reset();
    }

    public void setBottomInset(int inset) {
        bottomInset = Math.max(0, inset);
        setThumbTop(Math.max(0f, Math.min(travel(), thumb.getTranslationY())));
    }

    public void setSuppressed(boolean value) {
        suppressed = value;
        if (!value) return;
        dragging = false;
        bubble.setVisibility(GONE);
        removeCallbacks(hideRunnable);
        reset();
    }

    private void reset() {
        thumb.animate().cancel();
        thumb.setTranslationX(hiddenX);
        shown = false;
        updateGestureExclusion();
    }

    private void animateX(float x, long duration, Interpolator interpolator) {
        thumb.animate().cancel();
        thumb.animate().translationX(x).setDuration(duration)
                .setInterpolator(interpolator).start();
        updateGestureExclusion();
    }

    private void show() {
        removeCallbacks(hideRunnable);
        if (suppressed || shown) return;
        shown = true;
        animateX(0f, SHOW_MS, SHOW_INTERPOLATOR);
    }

    private void hideLater() {
        removeCallbacks(hideRunnable);
        if (suppressed) return;
        postDelayed(hideRunnable, HIDE_DELAY_MS);
    }

    private float travel() {
        return FastScrollMath.travel(getHeight(), bottomInset, thumbHeight);
    }

    private void setThumbTop(float top) {
        thumb.setTranslationY(top);
        bubble.setTranslationY(top + (thumbHeight - bubble.getHeight()) / 2f);
        updateGestureExclusion();
    }

    private void updateGestureExclusion() {
        if (Build.VERSION.SDK_INT < 29) return;
        if (!shown) {
            setSystemGestureExclusionRects(Collections.emptyList());
            return;
        }
        int top = Math.round(thumb.getTranslationY());
        thumbRect.set(getWidth() - touchWidth, top, getWidth(), top + thumbHeight);
        setSystemGestureExclusionRects(Collections.singletonList(thumbRect));
    }

    private LinearLayoutManager lm(RecyclerView rv) {
        RecyclerView.LayoutManager manager = rv.getLayoutManager();
        return manager instanceof LinearLayoutManager ? (LinearLayoutManager) manager : null;
    }

    private boolean onThumbTouch(View view, MotionEvent event) {
        RecyclerView rv = recyclerView;
        if (rv == null) return false;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                dragging = true;
                show();
                bubble.setVisibility(VISIBLE);
                LinearLayoutManager lm = lm(rv);
                int position = lm == null
                        ? RecyclerView.NO_POSITION : lm.findFirstVisibleItemPosition();
                bubble.setText(FastScrollMath.label(
                        position == RecyclerView.NO_POSITION ? 0 : position));
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                rv.stopScroll();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!dragging) return true;
                float travel = travel();
                RecyclerView.Adapter<?> adapter = rv.getAdapter();
                if (travel <= 0 || adapter == null || adapter.getItemCount() == 0) return true;

                float top = FastScrollMath.dragTop(thumb.getTranslationY(), event.getY(), thumbHeight, travel);
                setThumbTop(top);
                FastScrollMath.Jump jump = FastScrollMath.jump(top, travel,
                        rv.computeVerticalScrollRange(),
                        rv.computeVerticalScrollExtent(), adapter.getItemCount());
                if (jump == null) return true;
                LinearLayoutManager lm = lm(rv);
                if (lm != null) lm.scrollToPositionWithOffset(jump.position, jump.offset);
                bubble.setText(FastScrollMath.label(jump.position));
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return true;
                dragging = false;
                bubble.setVisibility(GONE);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                hideLater();
                return true;
            default:
                return dragging;
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (!shown) thumb.setTranslationX(hiddenX);
        updateGestureExclusion();
    }
}
