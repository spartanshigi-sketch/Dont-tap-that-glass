package com.sulpezzo.app;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/** Colori e forme dell'interfaccia (tema scuro, accento giallo come la lista sullo schermo). */
final class Ui {
    private Ui() {
    }

    static final int BG = 0xFF0F1115;
    static final int SURFACE = 0xFF191C22;
    static final int SURFACE2 = 0xFF23272F;
    static final int LINE = 0xFF2A2E36;
    static final int TEXT = 0xFFF3F4F6;
    static final int MUTED = 0xFF9AA3AE;
    static final int ACCENT = 0xFFFFD60A;
    static final int ON_ACCENT = 0xFF14161A;
    static final int RED = 0xFFFF5A5F;
    static final int GREEN = 0xFF3DDC84;
    static final int AMBER = 0xFFFFB300;

    static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    static GradientDrawable round(int color, float radius, int strokeWidth, int strokeColor) {
        GradientDrawable g = round(color, radius);
        g.setStroke(strokeWidth, strokeColor);
        return g;
    }

    static GradientDrawable circle(int fill, int strokeWidth, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(fill);
        if (strokeWidth > 0) g.setStroke(strokeWidth, strokeColor);
        return g;
    }

    /** Effetto al tocco sopra uno sfondo (o, senza sfondo, limitato alla vista). */
    static Drawable ripple(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(0x26FFFFFF), content,
                content == null ? new ColorDrawable(Color.WHITE) : null);
    }

    /** Colore con un'altra trasparenza (alpha 0..255). */
    static int alpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
