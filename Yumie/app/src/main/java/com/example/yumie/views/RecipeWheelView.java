package com.example.yumie.views;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.example.yumie.R;
import com.example.yumie.models.Recipe;
import com.example.yumie.utils.RecipeWheelHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Custom View vòng quay Yumie vẽ hoàn toàn bằng Canvas + Paint + ValueAnimator:
 * - Không phụ thuộc thư viện ngoài.
 * - Tối ưu phối màu hài hòa Light/Dark Mode theo theme Yumie.
 * - Kim chỉ cố định phía trên (12 giờ), tâm hiển thị chữ "Yumie".
 */
public class RecipeWheelView extends View {

    public interface SpinListener {
        void onSpinFinished(int winnerIndex, Recipe winningRecipe);

        void onSpinCancelled();
    }

    // Bảng màu xen kẽ hài hòa với tone cam đất / thảo mộc của Yumie
    private static final int[] SLICE_COLORS = new int[]{
            0xFFF97345, // Terracotta Primary
            0xFFF4A261, // Warm Honey Amber
            0xFF4A9568, // Yumie Fresh Green
            0xFFE76F51, // Spiced Coral
            0xFFE6B84C, // Warm Turmeric Gold
            0xFF3A8A80, // Kitchen Sage Teal
            0xFFFB8B48, // Apricot Peach
            0xFFC84B24  // Deep Roasted Clay
    };

    private final ArrayList<Recipe> recipes = new ArrayList<>();
    private final Paint slicePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint centerTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointerStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointerShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint sliceLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private final RectF wheelRect = new RectF();
    private final Path pointerPath = new Path();
    private final Path pointerShadowPath = new Path();

    private float rotationDegrees = 0f;
    private ValueAnimator spinAnimator;
    private boolean isSpinning = false;
    private float dp;

    // Dùng chung đường cong giảm tốc tự nhiên và fallback theo đồng hồ thực khi tắt animator hệ thống
    private final Interpolator spinInterpolator = new PathInterpolator(0.16f, 0.82f, 0.28f, 1.0f);
    private boolean manualSpinRunning = false;
    private long manualSpinStartMs = 0L;
    private long manualSpinDurationMs = 0L;
    private float manualSpinStartDeg = 0f;
    private float manualSpinEndDeg = 0f;
    private int manualSpinExpectedCount = 0;
    @Nullable
    private SpinListener activeSpinListener;

    private final Runnable manualSpinRunnable = new Runnable() {
        @Override
        public void run() {
            if (!manualSpinRunning || !isSpinning) {
                return;
            }
            long elapsed = Math.max(0L, SystemClock.uptimeMillis() - manualSpinStartMs);
            float rawFraction = manualSpinDurationMs > 0L
                    ? Math.min(1f, elapsed / (float) manualSpinDurationMs)
                    : 1f;
            float eased = spinInterpolator.getInterpolation(rawFraction);
            if (rawFraction < 1f) {
                rotationDegrees = manualSpinStartDeg + (manualSpinEndDeg - manualSpinStartDeg) * eased;
                invalidate();
                postOnAnimation(this);
            } else {
                finishSpinAtTarget(manualSpinEndDeg, manualSpinExpectedCount, activeSpinListener);
            }
        }
    };

    public RecipeWheelView(Context context) {
        super(context);
        init(context);
    }

    public RecipeWheelView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public RecipeWheelView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(@NonNull Context context) {
        dp = context.getResources().getDisplayMetrics().density;

        Typeface boldType = ResourcesCompat.getFont(context, R.font.be_vietnam_pro_bold);
        Typeface semiBoldType = ResourcesCompat.getFont(context, R.font.be_vietnam_pro_semibold);

        slicePaint.setStyle(Paint.Style.FILL);

        dividerPaint.setStyle(Paint.Style.STROKE);
        dividerPaint.setStrokeWidth(2.4f * dp);
        dividerPaint.setColor(0xF5FFF9F3);

        int surfaceColor = ContextCompat.getColor(context, R.color.yumie_surface);
        int borderColor = ContextCompat.getColor(context, R.color.yumie_border);
        int primaryColor = ContextCompat.getColor(context, R.color.yumie_primary);
        int primaryDarkColor = ContextCompat.getColor(context, R.color.yumie_primary_dark);
        int textPrimaryColor = ContextCompat.getColor(context, R.color.yumie_text_primary);
        int warmSurfaceColor = ContextCompat.getColor(context, R.color.yumie_surface_warm);

        rimPaint.setStyle(Paint.Style.FILL);
        rimPaint.setColor(surfaceColor);

        rimStrokePaint.setStyle(Paint.Style.STROKE);
        rimStrokePaint.setStrokeWidth(2.5f * dp);
        rimStrokePaint.setColor(borderColor);

        rimDotPaint.setStyle(Paint.Style.FILL);
        rimDotPaint.setColor(primaryColor);

        centerBgPaint.setStyle(Paint.Style.FILL);
        centerBgPaint.setColor(surfaceColor);

        centerRingPaint.setStyle(Paint.Style.STROKE);
        centerRingPaint.setStrokeWidth(3.5f * dp);
        centerRingPaint.setColor(primaryColor);

        centerTextPaint.setColor(primaryDarkColor);
        centerTextPaint.setTextAlign(Paint.Align.CENTER);
        centerTextPaint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 15.5f, context.getResources().getDisplayMetrics()
        ));
        if (boldType != null) {
            centerTextPaint.setTypeface(boldType);
        }

        sliceLabelPaint.setColor(Color.WHITE);
        sliceLabelPaint.setTextAlign(Paint.Align.LEFT);
        sliceLabelPaint.setTextSize(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 12.2f, context.getResources().getDisplayMetrics()
        ));
        sliceLabelPaint.setShadowLayer(2.5f, 0f, 1.2f, 0x66000000);
        if (semiBoldType != null) {
            sliceLabelPaint.setTypeface(semiBoldType);
        }

        pointerPaint.setStyle(Paint.Style.FILL);
        pointerPaint.setColor(primaryDarkColor);

        pointerStrokePaint.setStyle(Paint.Style.STROKE);
        pointerStrokePaint.setStrokeWidth(2.2f * dp);
        pointerStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        pointerStrokePaint.setColor(Color.WHITE);

        pointerShadowPaint.setStyle(Paint.Style.FILL);
        pointerShadowPaint.setColor(0x33000000);

        emptyBgPaint.setStyle(Paint.Style.FILL);
        emptyBgPaint.setColor(warmSurfaceColor);

        if (isInEditMode()) {
            centerTextPaint.setColor(0xFFEA592D);
        }
        setContentDescription(textPrimaryColor != 0 ? "Vòng quay Yumie" : "Vòng quay Yumie");
    }

    public void setRecipes(@Nullable List<Recipe> list) {
        if (isSpinning) {
            return;
        }
        recipes.clear();
        if (list != null) {
            recipes.addAll(list);
        }
        invalidate();
    }

    public ArrayList<Recipe> getRecipes() {
        return new ArrayList<>(recipes);
    }

    public int getRecipeCount() {
        return recipes.size();
    }

    public float getRotationDegrees() {
        return rotationDegrees;
    }

    public void setRotationDegrees(float degrees) {
        if (!isSpinning) {
            this.rotationDegrees = RecipeWheelHelper.normalizeDegrees(degrees);
            invalidate();
        }
    }

    public boolean isSpinning() {
        return isSpinning;
    }

    /**
     * Khởi chạy animation xoay tới góc mục tiêu đã tính bằng RecipeWheelHelper.
     */
    public boolean spinToTarget(
            @NonNull RecipeWheelHelper.SpinTarget target,
            @Nullable SpinListener listener
    ) {
        if (isSpinning || recipes.size() < RecipeWheelHelper.MIN_WHEEL_ITEMS) {
            return false;
        }
        if (target.winnerIndex < 0 || target.winnerIndex >= recipes.size()) {
            return false;
        }

        isSpinning = true;
        final float startDeg = rotationDegrees;
        final float endDeg = target.targetRotationDegrees;
        final int expectedCount = recipes.size();
        final long durationMs = Math.max(RecipeWheelHelper.SPIN_MIN_DURATION_MS, target.durationMs);
        activeSpinListener = listener;

        // Nếu hệ thống/Emulator tắt animator scale (= 0), ValueAnimator sẽ nhảy thẳng tới kết thúc trong 0ms;
        // fallback bằng vòng lặp postOnAnimation theo uptimeMillis để vòng quay luôn chạy đủ 3.6–4.8 giây.
        if (!shouldUseSystemValueAnimator()) {
            manualSpinStartMs = SystemClock.uptimeMillis();
            manualSpinDurationMs = durationMs;
            manualSpinStartDeg = startDeg;
            manualSpinEndDeg = endDeg;
            manualSpinExpectedCount = expectedCount;
            manualSpinRunning = true;
            postOnAnimation(manualSpinRunnable);
            return true;
        }

        spinAnimator = ValueAnimator.ofFloat(startDeg, endDeg);
        spinAnimator.setDuration(durationMs);
        spinAnimator.setInterpolator(spinInterpolator);
        spinAnimator.addUpdateListener(anim -> {
            rotationDegrees = (float) anim.getAnimatedValue();
            invalidate();
        });
        spinAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean wasCancelled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                wasCancelled = true;
                isSpinning = false;
                spinAnimator = null;
                SpinListener pending = activeSpinListener;
                activeSpinListener = null;
                if (pending != null) {
                    pending.onSpinCancelled();
                }
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (wasCancelled) {
                    return;
                }
                finishSpinAtTarget(endDeg, expectedCount, activeSpinListener);
            }
        });
        spinAnimator.start();
        return true;
    }

    private boolean shouldUseSystemValueAnimator() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
                return false;
            }
            float scale = Settings.Global.getFloat(
                    getContext().getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1.0f
            );
            return scale >= 0.5f;
        } catch (Exception ignored) {
            return true;
        }
    }

    private void finishSpinAtTarget(
            float endDeg,
            int expectedCount,
            @Nullable SpinListener listener
    ) {
        isSpinning = false;
        spinAnimator = null;
        manualSpinRunning = false;
        activeSpinListener = null;
        rotationDegrees = RecipeWheelHelper.normalizeDegrees(endDeg);
        invalidate();
        int resolvedIndex = RecipeWheelHelper.resolveWinningIndex(rotationDegrees, expectedCount);
        if (resolvedIndex >= 0 && resolvedIndex < recipes.size()) {
            if (listener != null) {
                listener.onSpinFinished(resolvedIndex, recipes.get(resolvedIndex));
            }
        } else if (listener != null) {
            listener.onSpinCancelled();
        }
    }

    public void cancelSpin() {
        removeCallbacks(manualSpinRunnable);
        boolean hadManualSpin = manualSpinRunning;
        SpinListener pending = activeSpinListener;
        manualSpinRunning = false;

        if (spinAnimator != null) {
            ValueAnimator running = spinAnimator;
            spinAnimator = null;
            running.cancel();
            isSpinning = false;
            return;
        }

        activeSpinListener = null;
        isSpinning = false;
        if (hadManualSpin && pending != null) {
            pending.onSpinCancelled();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelSpin();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int heightMode = MeasureSpec.getMode(heightMeasureSpec);
        int heightSize = MeasureSpec.getSize(heightMeasureSpec);

        int maxAllowed = Math.round(370f * dp);
        int desired = Math.min(widthSize > 0 ? widthSize : maxAllowed, maxAllowed);
        if (heightMode != MeasureSpec.UNSPECIFIED && heightSize > 0) {
            desired = Math.min(desired, heightSize);
        }
        desired = Math.max(desired, Math.round(220f * dp));
        setMeasuredDimension(desired, desired);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        float pointerHeadRoom = 18f * dp;
        float sidePad = 10f * dp;
        float availDiameter = Math.min(width - sidePad * 2f, height - pointerHeadRoom - sidePad);
        if (availDiameter <= 40f * dp) {
            return;
        }

        float outerRadius = availDiameter / 2f;
        float cx = width / 2f;
        float cy = pointerHeadRoom + outerRadius + 2f * dp;
        float rimThickness = 11f * dp;
        float innerWheelRadius = Math.max(20f * dp, outerRadius - rimThickness);
        float centerHubRadius = Math.max(24f * dp, innerWheelRadius * 0.23f);

        // Vẽ vòng viền ngoài cố định + bóng nhẹ
        canvas.drawCircle(cx, cy + 2.5f * dp, outerRadius, pointerShadowPaint);
        canvas.drawCircle(cx, cy, outerRadius, rimPaint);
        canvas.drawCircle(cx, cy, outerRadius, rimStrokePaint);

        // Vẽ 16 chấm trang trí quanh vành bánh xe xoay theo vòng
        canvas.save();
        canvas.rotate(rotationDegrees, cx, cy);
        float dotRingRadius = innerWheelRadius + (rimThickness / 2f);
        for (int i = 0; i < 16; i++) {
            double rad = Math.toRadians(i * (360.0 / 16.0));
            float dx = cx + (float) (dotRingRadius * Math.cos(rad));
            float dy = cy + (float) (dotRingRadius * Math.sin(rad));
            rimDotPaint.setAlpha(i % 2 == 0 ? 220 : 115);
            canvas.drawCircle(dx, dy, (i % 2 == 0 ? 2.6f : 1.9f) * dp, rimDotPaint);
        }
        canvas.restore();

        wheelRect.set(
                cx - innerWheelRadius,
                cy - innerWheelRadius,
                cx + innerWheelRadius,
                cy + innerWheelRadius
        );

        int count = recipes.size();
        if (count == 0) {
            canvas.drawCircle(cx, cy, innerWheelRadius, emptyBgPaint);
        } else {
            float sweepAngle = 360f / count;
            float labelStartR = centerHubRadius + 10f * dp;
            float labelMaxWidth = Math.max(24f * dp, innerWheelRadius - labelStartR - 12f * dp);
            sliceLabelPaint.setTextSize(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    count >= 7 ? 11.2f : 12.2f,
                    getResources().getDisplayMetrics()
            ));
            Paint.FontMetrics fm = sliceLabelPaint.getFontMetrics();
            float textBaselineOffset = -(fm.ascent + fm.descent) / 2f;

            canvas.save();
            canvas.rotate(rotationDegrees, cx, cy);

            for (int i = 0; i < count; i++) {
                float startAngle = -90f + i * sweepAngle;
                slicePaint.setColor(SLICE_COLORS[i % SLICE_COLORS.length]);
                canvas.drawArc(wheelRect, startAngle, sweepAngle, true, slicePaint);
            }

            // Vẽ vạch chia mảnh sắc nét giữa các ô
            for (int i = 0; i < count; i++) {
                double rad = Math.toRadians(-90f + i * sweepAngle);
                float endX = cx + (float) (innerWheelRadius * Math.cos(rad));
                float endY = cy + (float) (innerWheelRadius * Math.sin(rad));
                canvas.drawLine(cx, cy, endX, endY, dividerPaint);
            }

            // Vẽ tên món ăn nằm gọn trong từng ô hướng tâm
            for (int i = 0; i < count; i++) {
                float midAngle = -90f + (i + 0.5f) * sweepAngle;
                String rawTitle = recipes.get(i) != null && recipes.get(i).getTitle() != null
                        ? recipes.get(i).getTitle().trim()
                        : "";
                CharSequence ellipsized = TextUtils.ellipsize(
                        rawTitle, sliceLabelPaint, labelMaxWidth, TextUtils.TruncateAt.END
                );

                canvas.save();
                float normMid = RecipeWheelHelper.normalizeDegrees(midAngle + rotationDegrees);
                boolean flipLeftSide = normMid > 90f && normMid < 270f;
                canvas.rotate(midAngle, cx, cy);
                if (flipLeftSide) {
                    // Xoay 180° để chữ ở nửa trái không bị lộn ngược khó đọc
                    canvas.rotate(180f, cx, cy);
                    float textW = sliceLabelPaint.measureText(ellipsized, 0, ellipsized.length());
                    float leftX = cx - labelStartR - textW;
                    canvas.drawText(ellipsized, 0, ellipsized.length(), leftX, cy + textBaselineOffset, sliceLabelPaint);
                } else {
                    canvas.drawText(
                            ellipsized, 0, ellipsized.length(),
                            cx + labelStartR, cy + textBaselineOffset, sliceLabelPaint
                    );
                }
                canvas.restore();
            }

            canvas.restore();
        }

        // Vẽ tâm vòng quay cố định với chữ "Yumie"
        canvas.drawCircle(cx, cy + 1.5f * dp, centerHubRadius, pointerShadowPaint);
        canvas.drawCircle(cx, cy, centerHubRadius, centerBgPaint);
        canvas.drawCircle(cx, cy, centerHubRadius - 2f * dp, centerRingPaint);
        Paint.FontMetrics hubFm = centerTextPaint.getFontMetrics();
        float hubBaseline = cy - (hubFm.ascent + hubFm.descent) / 2f;
        canvas.drawText("Yumie", cx, hubBaseline, centerTextPaint);

        // Vẽ kim chỉ cố định phía trên (12 giờ) chỉ thẳng xuống mép trên vòng quay
        drawTopPointer(canvas, cx, cy - innerWheelRadius);
    }

    private void drawTopPointer(@NonNull Canvas canvas, float cx, float wheelTopY) {
        float tipY = wheelTopY + 12f * dp;
        float baseTopY = Math.max(3f * dp, tipY - 30f * dp);
        float halfWidth = 13f * dp;

        pointerShadowPath.reset();
        pointerShadowPath.moveTo(cx, tipY + 2.5f * dp);
        pointerShadowPath.lineTo(cx - halfWidth, baseTopY + 2.5f * dp);
        pointerShadowPath.quadTo(cx, baseTopY - 4f * dp, cx + halfWidth, baseTopY + 2.5f * dp);
        pointerShadowPath.close();
        canvas.drawPath(pointerShadowPath, pointerShadowPaint);

        pointerPath.reset();
        pointerPath.moveTo(cx, tipY);
        pointerPath.lineTo(cx - halfWidth, baseTopY);
        pointerPath.quadTo(cx, baseTopY - 6f * dp, cx + halfWidth, baseTopY);
        pointerPath.close();

        canvas.drawPath(pointerPath, pointerPaint);
        canvas.drawPath(pointerPath, pointerStrokePaint);
        canvas.drawCircle(cx, baseTopY + 4.5f * dp, 3.2f * dp, pointerStrokePaint);
    }
}
