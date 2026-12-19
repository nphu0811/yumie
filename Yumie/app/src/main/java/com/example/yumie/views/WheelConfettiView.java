package com.example.yumie.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Random;

/**
 * Hiệu ứng pháo giấy nhẹ bằng Canvas + ValueAnimator khi hiển thị kết quả vòng quay.
 */
public class WheelConfettiView extends View {

    private static final int[] COLORS = new int[]{
            0xFFF97345, 0xFF4A9568, 0xFFF4A261, 0xFFE9C46A, 0xFFE76F51, 0xFF2A9D8F
    };

    private static class Particle {
        float normX;
        float startNormY;
        float speedNormY;
        float driftNormX;
        float sizeDp;
        float initialAngle;
        int color;
    }

    private final ArrayList<Particle> particles = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float progress = 1f;
    private ValueAnimator animator;

    public WheelConfettiView(Context context) {
        super(context);
        init();
    }

    public WheelConfettiView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public WheelConfettiView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        paint.setStyle(Paint.Style.FILL);
        Random rng = new Random();
        for (int i = 0; i < 28; i++) {
            Particle p = new Particle();
            p.normX = 0.08f + rng.nextFloat() * 0.84f;
            p.startNormY = -0.08f - rng.nextFloat() * 0.2f;
            p.speedNormY = 0.7f + rng.nextFloat() * 0.55f;
            p.driftNormX = (rng.nextFloat() * 2f - 1f) * 0.14f;
            p.sizeDp = 5f + rng.nextFloat() * 4f;
            p.initialAngle = rng.nextFloat() * 360f;
            p.color = COLORS[i % COLORS.length];
            particles.add(p);
        }
    }

    public void playBurst() {
        cancelBurst();
        progress = 0f;
        setVisibility(VISIBLE);
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(1400L);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(anim -> {
            progress = (float) anim.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    public void cancelBurst() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelBurst();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // Khi đặt match_parent trong FrameLayout wrap_content, tránh kéo giãn Dialog ở pass 1 (AT_MOST)
        int measuredW = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(widthMeasureSpec)
                : 0;
        int measuredH = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(heightMeasureSpec)
                : 0;
        setMeasuredDimension(measuredW, measuredH);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (progress >= 1f) {
            return;
        }
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float dp = getResources().getDisplayMetrics().density;
        int alpha = Math.max(0, Math.min(255, Math.round((1f - progress) * 235f)));

        for (int i = 0; i < particles.size(); i++) {
            Particle p = particles.get(i);
            float px = (p.normX + p.driftNormX * progress) * w;
            float py = (p.startNormY + p.speedNormY * progress) * h;
            float sz = p.sizeDp * dp;
            paint.setColor(p.color);
            paint.setAlpha(alpha);

            canvas.save();
            canvas.translate(px, py);
            canvas.rotate(p.initialAngle + progress * 240f);
            canvas.drawRect(-sz / 2f, -sz / 3f, sz / 2f, sz / 3f, paint);
            canvas.restore();
        }
    }
}
