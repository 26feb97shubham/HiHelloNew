package com.yalantis.ucrop.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Drawn over the cover cropper: the ratio badge in the crop frame's top-left corner and a
 * dashed circle showing where the profile photo will sit, with a small label.
 * Touches pass through (not clickable).
 */
public class CoverGuideView extends View {

    private final OverlayView overlay;
    private String ratioLabel = "";
    @Nullable private String photoLabel;

    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint circleFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();

    public CoverGuideView(@NonNull Context context, @NonNull OverlayView overlay) {
        super(context);
        this.overlay = overlay;
        setWillNotDraw(false);
        pillPaint.setColor(0xCC000000);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(sp(12));
        textPaint.setFakeBoldText(true);
        labelTextPaint.setColor(0xFFF2C46D);
        labelTextPaint.setTextSize(sp(12));
        labelTextPaint.setFakeBoldText(true);
        circlePaint.setColor(0xFFF2C46D);
        circlePaint.setStyle(Paint.Style.STROKE);
        circlePaint.setStrokeWidth(dp(1.5f));
        circlePaint.setPathEffect(new DashPathEffect(new float[]{dp(5), dp(4)}, 0));
        circleFill.setColor(0x99101014);
    }

    public void setRatioLabel(String label) {
        ratioLabel = label == null ? "" : label;
        invalidate();
    }

    public void setPhotoLabel(@Nullable String label) {
        photoLabel = label;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        RectF r = overlay.getCropViewRect();
        if (r == null || r.width() <= 0 || r.height() <= 0) {
            postInvalidateOnAnimation();
            return;
        }
        float pad = dp(8);
        // Ratio badge
        if (!ratioLabel.isEmpty()) {
            float tw = textPaint.measureText(ratioLabel);
            float h = dp(22);
            tmp.set(r.left + pad, r.top + pad, r.left + pad + tw + dp(16), r.top + pad + h);
            canvas.drawRoundRect(tmp, dp(6), dp(6), pillPaint);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            canvas.drawText(ratioLabel, tmp.left + dp(8), tmp.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
        }
        // Profile photo spot: same size / left offset as on the profile (116dp avatar,
        // 16dp from the left on a ~390dp wide cover), kept inside the frame.
        float d = r.width() * 116f / 390f;
        float cx = r.left + r.width() * 16f / 390f + d / 2f;
        float cy = r.bottom - d / 2f - r.width() * 0.05f;
        canvas.drawCircle(cx, cy, d / 2f, circleFill);
        canvas.drawCircle(cx, cy, d / 2f, circlePaint);
        if (photoLabel != null && !photoLabel.isEmpty()) {
            float tw = labelTextPaint.measureText(photoLabel);
            float h = dp(24);
            float left = cx + d / 2f + dp(10);
            float maxRight = r.right - pad;
            if (left + tw + dp(16) <= maxRight) {
                tmp.set(left, cy - h / 2f, left + tw + dp(16), cy + h / 2f);
                canvas.drawRoundRect(tmp, dp(8), dp(8), pillPaint);
                Paint.FontMetrics fm = labelTextPaint.getFontMetrics();
                canvas.drawText(photoLabel, tmp.left + dp(8), tmp.centerY() - (fm.ascent + fm.descent) / 2f, labelTextPaint);
            }
        }
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }
}
