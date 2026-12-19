package com.example.yumie.views;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.yumie.R;

/**
 * View cắt ảnh đại diện hình vuông hỗ trợ kéo và thu phóng hai ngón tay mượt mà,
 * hiển thị vùng xem trước hình tròn bên trong khung vuông chuẩn Phase 9.2.3.
 */
public class SquareCropImageView extends View {

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint overlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circleGuidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Matrix drawMatrix = new Matrix();
    private final float[] matrixValues = new float[9];
    private final RectF cropRect = new RectF();
    private final Path dimPath = new Path();

    private Bitmap sourceBitmap;
    private float minScale = 1f;
    private float maxScale = 4f;
    private float dp;

    private ScaleGestureDetector scaleDetector;
    private GestureDetector panDetector;

    public SquareCropImageView(Context context) {
        super(context);
        init(context);
    }

    public SquareCropImageView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public SquareCropImageView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(@NonNull Context context) {
        dp = context.getResources().getDisplayMetrics().density;

        overlayPaint.setStyle(Paint.Style.FILL);
        overlayPaint.setColor(0xA6000000);

        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(2f * dp);
        borderPaint.setColor(ContextCompat.getColor(context, R.color.yumie_primary));

        circleGuidePaint.setStyle(Paint.Style.STROKE);
        circleGuidePaint.setStrokeWidth(1.5f * dp);
        circleGuidePaint.setColor(0x99FFFFFF);

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(@NonNull ScaleGestureDetector detector) {
                if (sourceBitmap == null) {
                    return false;
                }
                float currentScale = getCurrentScale();
                float factor = detector.getScaleFactor();
                float targetScale = currentScale * factor;
                if (targetScale < minScale) {
                    factor = minScale / currentScale;
                } else if (targetScale > maxScale) {
                    factor = maxScale / currentScale;
                }
                drawMatrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                constrainToCropRect();
                invalidate();
                return true;
            }
        });

        panDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(@NonNull MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(
                    @Nullable MotionEvent e1,
                    @NonNull MotionEvent e2,
                    float distanceX,
                    float distanceY
            ) {
                if (sourceBitmap == null) {
                    return false;
                }
                drawMatrix.postTranslate(-distanceX, -distanceY);
                constrainToCropRect();
                invalidate();
                return true;
            }
        });
    }

    public void setBitmap(@Nullable Bitmap bitmap) {
        this.sourceBitmap = bitmap;
        fitBitmapToCropRect();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float side = Math.min(w, h) - 36f * dp;
        if (side < 60f * dp) {
            side = Math.min(w, h);
        }
        float left = (w - side) / 2f;
        float top = (h - side) / 2f;
        cropRect.set(left, top, left + side, top + side);
        dimPath.reset();
        dimPath.addRect(0f, 0f, w, h, Path.Direction.CW);
        dimPath.addRect(cropRect, Path.Direction.CCW);
        fitBitmapToCropRect();
    }

    private void fitBitmapToCropRect() {
        if (sourceBitmap == null || cropRect.isEmpty()) {
            return;
        }
        float bw = sourceBitmap.getWidth();
        float bh = sourceBitmap.getHeight();
        if (bw <= 0f || bh <= 0f) {
            return;
        }

        minScale = Math.max(cropRect.width() / bw, cropRect.height() / bh);
        maxScale = Math.max(minScale * 4f, minScale + 2f);

        drawMatrix.reset();
        drawMatrix.postScale(minScale, minScale);
        float scaledW = bw * minScale;
        float scaledH = bh * minScale;
        float tx = cropRect.centerX() - scaledW / 2f;
        float ty = cropRect.centerY() - scaledH / 2f;
        drawMatrix.postTranslate(tx, ty);
        constrainToCropRect();
    }

    private float getCurrentScale() {
        drawMatrix.getValues(matrixValues);
        return matrixValues[Matrix.MSCALE_X];
    }

    private void constrainToCropRect() {
        if (sourceBitmap == null || cropRect.isEmpty()) {
            return;
        }
        RectF mapped = new RectF(0f, 0f, sourceBitmap.getWidth(), sourceBitmap.getHeight());
        drawMatrix.mapRect(mapped);

        float dx = 0f;
        float dy = 0f;
        if (mapped.left > cropRect.left) {
            dx = cropRect.left - mapped.left;
        } else if (mapped.right < cropRect.right) {
            dx = cropRect.right - mapped.right;
        }
        if (mapped.top > cropRect.top) {
            dy = cropRect.top - mapped.top;
        } else if (mapped.bottom < cropRect.bottom) {
            dy = cropRect.bottom - mapped.bottom;
        }
        if (dx != 0f || dy != 0f) {
            drawMatrix.postTranslate(dx, dy);
        }
    }

    /**
     * Xuất ra Bitmap vuông kích thước outSizePx x outSizePx khớp chính xác phần ảnh nằm trong cropRect.
     */
    @Nullable
    public Bitmap exportCroppedSquareBitmap(int outSizePx) {
        if (sourceBitmap == null || sourceBitmap.isRecycled() || cropRect.isEmpty() || outSizePx <= 0) {
            return null;
        }
        Bitmap result = Bitmap.createBitmap(outSizePx, outSizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        canvas.drawColor(0xFFFFFFFF);

        float factor = outSizePx / cropRect.width();
        Matrix exportMatrix = new Matrix(drawMatrix);
        exportMatrix.postTranslate(-cropRect.left, -cropRect.top);
        exportMatrix.postScale(factor, factor);
        canvas.drawBitmap(sourceBitmap, exportMatrix, bitmapPaint);
        return result;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        if (sourceBitmap == null) {
            return false;
        }
        boolean handledScale = scaleDetector.onTouchEvent(event);
        boolean handledPan = panDetector.onTouchEvent(event);
        return handledScale || handledPan || super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (sourceBitmap != null && !sourceBitmap.isRecycled()) {
            canvas.drawBitmap(sourceBitmap, drawMatrix, bitmapPaint);
        }
        if (!cropRect.isEmpty()) {
            canvas.drawPath(dimPath, overlayPaint);
            canvas.drawRect(cropRect, borderPaint);
            canvas.drawCircle(cropRect.centerX(), cropRect.centerY(), cropRect.width() / 2f, circleGuidePaint);
        }
    }
}
