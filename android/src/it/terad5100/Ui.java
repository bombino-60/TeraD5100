package it.terad5100;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Piccoli helper di stile per l'interfaccia dell'emulatore TeraD5100. */
final class Ui {
    private Ui() {}

    static final int BG = 0xFF0A1020;
    static final int PANEL = 0xFF121B30;
    static final int PANEL_2 = 0xFF1A2540;
    static final int PANEL_3 = 0xFF0B1322;
    static final int STROKE = 0xFF243252;
    static final int TEXT = 0xFFE8EEF9;
    static final int MUTED = 0xFF93A0B8;
    static final int DIM = 0xFF64708A;
    static final int ORANGE = 0xFFF26A2E;
    static final int ORANGE_DARK = 0xFF8F3A12;
    static final int AMBER = 0xFFF5B841;
    static final int GREEN = 0xFF34D399;
    static final int RED = 0xFFF87171;
    static final int BLUE = 0xFF60A5FA;
    static final int YELLOW = 0xFFFBBF24;
    static final int PURPLE = 0xFFA78BFA;

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable rounded(int fill, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable roundedStroke(int fill, int strokeColor, float strokePx, float radiusPx) {
        GradientDrawable g = rounded(fill, radiusPx);
        g.setStroke(Math.max(1, Math.round(strokePx)), strokeColor);
        return g;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        v.setLineSpacing(dp(c, 1.5f), 1.08f);
        return v;
    }

    static TextView mono(Context c, String s, float sp, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        v.setTypeface(Typeface.create("monospace", bold ? Typeface.BOLD : Typeface.NORMAL));
        v.setLineSpacing(dp(c, 1.5f), 1.08f);
        return v;
    }

    static TextView pill(Context c, String s, int color) {
        TextView v = text(c, s, 11.5f, color, true);
        v.setPadding(dp(c, 9), dp(c, 3), dp(c, 9), dp(c, 3));
        v.setBackground(rounded((color & 0x00FFFFFF) | 0x24000000, dp(c, 20)));
        v.setAllCaps(false);
        return v;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout panel(Context c) {
        LinearLayout p = column(c);
        p.setBackground(roundedStroke(PANEL, STROKE, dp(c, 1), dp(c, 16)));
        p.setPadding(dp(c, 16), dp(c, 14), dp(c, 16), dp(c, 14));
        return p;
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams base, Context c, float left, float top, float right, float bottom) {
        base.setMargins(dp(c, left), dp(c, top), dp(c, right), dp(c, bottom));
        return base;
    }

    static View spacer(Context c, float dp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, dp)));
        return v;
    }

    static View hspacer(Context c, float dp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, dp), 1, 1f));
        return v;
    }

    static TextView button(Context c, String label, int bg, int fg) {
        TextView v = text(c, label, 13.5f, fg, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        v.setBackground(rounded(bg, dp(c, 11)));
        v.setClickable(true);
        v.setFocusable(true);
        return v;
    }

    static TextView outlineButton(Context c, String label, int fg) {
        TextView v = text(c, label, 13.5f, fg, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        v.setBackground(roundedStroke(PANEL_2, STROKE, dp(c, 1), dp(c, 11)));
        v.setClickable(true);
        v.setFocusable(true);
        return v;
    }

    static int statusColor(String status) {
        if (status == null) return MUTED;
        switch (status) {
            case "DELIVERED": return GREEN;
            case "FAILED": return RED;
            case "CONFIG": return BLUE;
            case "CONFIG_ERROR": return RED;
            case "STORED": return YELLOW;
            case "MEMORY_FULL": return RED;
            case "IGNORED": return MUTED;
            case "PENDING": return AMBER;
            default: return MUTED;
        }
    }

    static String statusLabel(String status) {
        if (status == null) return "";
        switch (status) {
            case "DELIVERED": return "TRASMESSO AL PC";
            case "FAILED": return "TRASMISSIONE NON RIUSCITA";
            case "CONFIG": return "COMANDO DI CONFIGURAZIONE";
            case "CONFIG_ERROR": return "COMANDO NON VALIDO";
            case "STORED": return "MEMORIZZATO IN FLASH";
            case "MEMORY_FULL": return "MEMORIA PIENA";
            case "IGNORED": return "LETTURA IGNORATA";
            case "PENDING": return "TRASMISSIONE IN CORSO…";
            default: return status;
        }
    }
}
