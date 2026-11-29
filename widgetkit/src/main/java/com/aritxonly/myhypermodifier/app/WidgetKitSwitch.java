package com.aritxonly.myhypermodifier;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * A plain switch drawn by hand: rounded track, round white knob, knob moves to the right when on.
 * The platform Switch on HyperOS recolours its track oddly, so the settings pages use this instead.
 */
public class WidgetKitSwitch extends View {

    public interface OnCheckedChangeListener {
        void onCheckedChanged(WidgetKitSwitch view, boolean checked);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean checked;
    private float fraction;
    private ValueAnimator animator;
    private OnCheckedChangeListener listener;

    public WidgetKitSwitch(Context context) {
        super(context);
        trackPaint.setColor(Color.parseColor("#E1E4E9"));
        knobPaint.setColor(Color.WHITE);
        setClickable(true);
        setFocusable(true);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean value) {
        setChecked(value, true);
    }

    public void setChecked(boolean value, boolean notify) {
        if (checked == value) {
            fraction = value ? 1f : 0f;
            invalidate();
            return;
        }
        checked = value;
        animateTo(value ? 1f : 0f);
        if (notify && listener != null) listener.onCheckedChanged(this, checked);
    }

    public void setOnCheckedChangeListener(OnCheckedChangeListener value) {
        listener = value;
    }

    public void toggle() {
        setChecked(!checked);
    }

    private void animateTo(float target) {
        if (animator != null) animator.cancel();
        animator = ValueAnimator.ofFloat(fraction, target);
        animator.setDuration(160);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(animation -> {
            fraction = (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = dp(42), height = dp(26);
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float height = getHeight();
        float width = getWidth();
        float radius = height / 2f;
        trackPaint.setColor(fraction > 0.5f
                ? Color.parseColor("#2E6BEA") : Color.parseColor("#E1E4E9"));
        canvas.drawRoundRect(0, 0, width, height, radius, radius, trackPaint);

        float knobRadius = radius - dp(3);
        float padding = dp(3);
        float cx = padding + knobRadius + fraction * (width - 2 * padding - 2 * knobRadius);
        float cy = height / 2f;
        knobPaint.setShadowLayer(dp(1.5f), 0, dp(1), 0x33000000);
        canvas.drawCircle(cx, cy, knobRadius, knobPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP
                && event.getX() >= 0 && event.getX() <= getWidth()
                && event.getY() >= 0 && event.getY() <= getHeight()) {
            performClick();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        toggle();
        return super.performClick();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
