package com.yalantis.ucrop.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.NonNull;

/**
 * Drawn over the cover cropper: the ratio badge in the crop frame's top-left corner.
 * Touches pass through (not clickable).
 */
public class CoverGuideView extends View {

    private final OverlayView overlay;
    private String ratioLabel = "";

    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();

    public CoverGuideView(@NonNull Context context, @NonNull OverlayView overlay) {
        super(context);
        this.overlay = overlay;
        setWillNotDraw(false);
        pillPaint.setColor(0xCC000000);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(sp(12));
        textPaint.setFakeBoldText(true);
    }

    public void setRatioLabel(String label) {
        ratioLabel = label == null ? "" : label;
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
    }

    private float dp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }
}
