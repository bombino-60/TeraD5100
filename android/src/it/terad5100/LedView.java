package it.terad5100;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/**
 * LED di stato emulato del lettore:
 *  - base: colore fisso o lampeggiante (blu lampeggiante durante l'accoppiamento, blu fisso da accoppiato);
 *  - flash: sequenza di lampeggi verdi di conferma/errore (1, 2 o 3 volte) come da manuale.
 */
public class LedView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler handler = new Handler(Looper.getMainLooper());

    private int baseColor = 0xFF1F6F5A;
    private boolean baseBlink = false;
    private boolean baseGlow = false;

    private boolean flashing = false;
    private int flashColor = Ui.GREEN;
    private int flashRemaining = 0;
    private boolean flashLit = false;

    private boolean blinkLit = true;

    private final Runnable blinkTicker = new Runnable() {
        @Override
        public void run() {
            if (!baseBlink || flashing) return;
            blinkLit = !blinkLit;
            invalidate();
            handler.postDelayed(this, 420);
        }
    };

    private final Runnable flashTicker = new Runnable() {
        @Override
        public void run() {
            if (!flashing) return;
            if (flashLit) {
                flashLit = false;
                flashRemaining--;
                if (flashRemaining <= 0) {
                    flashing = false;
                    invalidate();
                    restartBlink();
                    return;
                }
                invalidate();
                handler.postDelayed(this, 115);
            } else {
                flashLit = true;
                invalidate();
                handler.postDelayed(this, 170);
            }
        }
    };

    public LedView(Context c) {
        super(c);
        setWillNotDraw(false);
    }

    public void setBase(int color, boolean blink, boolean glow) {
        if (baseBlink && !blink) stopBlink();
        baseColor = color;
        baseBlink = blink;
        baseGlow = glow;
        if (baseBlink) restartBlink();
        invalidate();
    }

    public void flash(int color, int times) {
        if (times <= 0) return;
        stopBlink();
        flashing = true;
        flashColor = color;
        flashRemaining = times * 2;
        flashLit = true;
        handler.removeCallbacks(flashTicker);
        invalidate();
        handler.postDelayed(flashTicker, 170);
    }

    private void stopBlink() {
        handler.removeCallbacks(blinkTicker);
        blinkLit = true;
    }

    private void restartBlink() {
        handler.removeCallbacks(blinkTicker);
        blinkLit = true;
        if (baseBlink && !flashing) handler.post(blinkTicker);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (baseBlink && !flashing) restartBlink();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        handler.removeCallbacks(blinkTicker);
        handler.removeCallbacks(flashTicker);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int color;
        boolean lit;
        boolean glow;
        if (flashing) {
            color = flashColor;
            lit = flashLit;
            glow = true;
        } else {
            color = baseColor;
            lit = !baseBlink || blinkLit;
            glow = baseGlow;
        }
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float r = Math.min(w, h) / 2f;
        float core = r * 0.50f;
        if (lit) {
            if (glow) {
                paint.setColor(Color.argb(70, Color.red(color), Color.green(color), Color.blue(color)));
                canvas.drawCircle(cx, cy, r * 0.98f, paint);
            }
            paint.setColor(color);
            canvas.drawCircle(cx, cy, core, paint);
            paint.setColor(Color.argb(110, 255, 255, 255));
            canvas.drawCircle(cx - core * 0.28f, cy - core * 0.28f, core * 0.28f, paint);
        } else {
            paint.setColor(Color.argb(56, Color.red(color), Color.green(color), Color.blue(color)));
            canvas.drawCircle(cx, cy, core, paint);
        }
    }
}
