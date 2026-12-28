package it.terad5100;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * Pulsante circolare che simula il grilletto del Tera D5100.
 * In modalita' compatta (pulsante piccolo sotto il mirino) mostra solo l'icona del codice a barre.
 */
public class TriggerButton extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean pressed = false;
    private boolean compact = false;
    private String subtitle = "Tocca per leggere";

    public TriggerButton(Context c) {
        super(c);
        setClickable(true);
        setFocusable(true);
        setContentDescription("Grilletto: leggi un codice");
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    }

    public void setCompact(boolean compact) {
        this.compact = compact;
        invalidate();
    }

    public void setSubtitle(String s) {
        subtitle = s;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        int size = Math.min(w, h);
        if (size <= 0) size = Ui.dp(getContext(), compact ? 100 : 210);
        setMeasuredDimension(size, size);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            pressed = true;
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            pressed = false;
            invalidate();
            if (isEnabled()) performClick();
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            pressed = false;
            invalidate();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.45f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f;
        float scale = pressed ? 0.94f : 1f;

        canvas.save();
        canvas.scale(scale, scale, cx, cy);

        // alone esterno
        paint.setShader(null);
        paint.setColor(Color.argb(38, 242, 106, 46));
        canvas.drawCircle(cx, cy, r * 0.99f, paint);

        // anello arancione
        float ringOuter = r * (compact ? 0.94f : 0.86f);
        float ringInner = r * (compact ? 0.80f : 0.79f);
        paint.setColor(pressed ? 0xFFD9561F : 0xFFF26A2E);
        canvas.drawCircle(cx, cy, ringOuter, paint);

        // corpo del pulsante con gradiente
        paint.setShader(new RadialGradient(cx, cy - ringInner * 0.25f, ringInner * 1.15f,
                new int[]{pressed ? 0xFF3A1C10 : 0xFF2C1A12, pressed ? 0xFF1E120C : 0xFF16100D, 0xFF0D0B0D},
                new float[]{0f, 0.62f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, ringInner, paint);
        paint.setShader(null);

        // bordo interno luminoso
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(r * 0.018f);
        paint.setColor(0x66FFB48A);
        canvas.drawCircle(cx, cy, ringInner - r * 0.02f, paint);
        paint.setStyle(Paint.Style.FILL);

        // icona mirino con codice a barre (piu' grande nella versione compatta, senza testo)
        float iconHalf = compact ? r * 0.40f : r * 0.20f;
        float iy = compact ? cy - r * 0.02f : cy - r * 0.17f;
        float corner = compact ? r * 0.16f : r * 0.085f;
        float stroke = compact ? r * 0.055f : r * 0.028f;
        paint.setColor(0xFFFFC49E);
        paint.setStrokeWidth(stroke);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawLine(cx - iconHalf, iy - iconHalf + corner, cx - iconHalf, iy - iconHalf, paint);
        canvas.drawLine(cx - iconHalf, iy - iconHalf, cx - iconHalf + corner, iy - iconHalf, paint);
        canvas.drawLine(cx + iconHalf - corner, iy - iconHalf, cx + iconHalf, iy - iconHalf, paint);
        canvas.drawLine(cx + iconHalf, iy - iconHalf, cx + iconHalf, iy - iconHalf + corner, paint);
        canvas.drawLine(cx + iconHalf, iy + iconHalf - corner, cx + iconHalf, iy + iconHalf, paint);
        canvas.drawLine(cx + iconHalf, iy + iconHalf, cx + iconHalf - corner, iy + iconHalf, paint);
        canvas.drawLine(cx - iconHalf + corner, iy + iconHalf, cx - iconHalf, iy + iconHalf, paint);
        canvas.drawLine(cx - iconHalf, iy + iconHalf, cx - iconHalf, iy + iconHalf - corner, paint);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStyle(Paint.Style.FILL);

        float[] bars = compact
                ? new float[]{0.062f, 0.028f, 0.044f, 0.028f, 0.070f, 0.032f, 0.050f, 0.028f, 0.040f}
                : new float[]{0.030f, 0.014f, 0.022f, 0.014f, 0.034f, 0.016f, 0.024f, 0.014f, 0.020f};
        float gap = compact ? 0.022f : 0.012f;
        float total = 0f;
        for (float b : bars) total += b * r + gap * r;
        total -= gap * r;
        float bx = cx - total / 2f;
        float bh = compact ? r * 0.23f : r * 0.115f;
        for (int i = 0; i < bars.length; i++) {
            float bw = bars[i] * r;
            if (i == 4) paint.setColor(0xFFFF9C5C); else paint.setColor(Color.WHITE);
            canvas.drawRect(bx, iy - bh, bx + bw, iy + bh, paint);
            bx += bw + gap * r;
        }
        // linea laser
        paint.setColor(0xFFF26A2E);
        if (compact) {
            canvas.drawRoundRect(new RectF(cx - iconHalf * 0.72f, iy + bh + r * 0.09f, cx + iconHalf * 0.72f, iy + bh + r * 0.14f), r * 0.028f, r * 0.028f, paint);
        } else {
            canvas.drawRoundRect(new RectF(cx - iconHalf * 0.82f, iy + bh + r * 0.045f, cx + iconHalf * 0.82f, iy + bh + r * 0.075f), r * 0.015f, r * 0.015f, paint);
        }

        if (!compact) {
            // testo
            textPaint.setColor(Color.WHITE);
            textPaint.setTextSize(r * 0.155f);
            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            canvas.drawText("GRILLETTO", cx, cy + r * 0.30f, textPaint);
            textPaint.setColor(0xFFD7B8A6);
            textPaint.setTextSize(r * 0.088f);
            textPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            canvas.drawText(subtitle, cx, cy + r * 0.43f, textPaint);
        }

        canvas.restore();
    }
}
