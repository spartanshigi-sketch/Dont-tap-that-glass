package com.sulpezzo.app;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;

import java.util.Random;

/** Colori, font e spessori disponibili per il testo in sovrimpressione. */
final class Looks {
    private Looks() {
    }

    /** Giallo puro, il più acceso possibile (il colore di sempre). */
    static final int YELLOW = 0xFFFFFF00;

    static final int[] COLORS = {
            YELLOW, 0xFFFFFFFF, 0xFFFF9100, 0xFFFF1744, 0xFFFF4FD8,
            0xFFB388FF, 0xFF00E5FF, 0xFF2979FF, 0xFF76FF03, 0xFF000000};
    static final String[] COLOR_NAMES = {
            "Giallo", "Bianco", "Arancione", "Rosso", "Rosa",
            "Viola", "Azzurro", "Blu", "Verde", "Nero"};

    /** Colori vivaci per il rimbalzo "alla DVD". */
    static final int[] DVD_COLORS = {YELLOW, 0xFFFF1744, 0xFF00E5FF, 0xFF76FF03, 0xFFFF4FD8, 0xFFFF9100, 0xFFFFFFFF, 0xFFB388FF};

    static final String[] FONT_LABELS = {
            "Predefinito, nerissimo", "Predefinito, grassetto", "Predefinito, normale",
            "Stretto (condensed)", "Con grazie (serif)", "Macchina da scrivere",
            "Fumetto", "Corsivo", "Maiuscoletto"};

    /** Spessore del contorno come frazione della dimensione del testo. */
    static final float[] OUTLINE_WIDTHS = {0.07f, 0.12f, 0.18f, 0.25f};
    static final String[] OUTLINE_WIDTH_LABELS = {"Sottile", "Normale", "Spesso", "Spessissimo"};

    static Typeface font(int i) {
        switch (i) {
            case 1: return Typeface.DEFAULT_BOLD;
            case 2: return Typeface.DEFAULT;
            case 3: return Typeface.create("sans-serif-condensed", Typeface.BOLD);
            case 4: return Typeface.create(Typeface.SERIF, Typeface.BOLD);
            case 5: return Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
            case 6: return Typeface.create("casual", Typeface.BOLD);
            case 7: return Typeface.create("cursive", Typeface.BOLD);
            case 8: return Typeface.create("sans-serif-smallcaps", Typeface.BOLD);
            case 0:
            default:
                // Il peso più marcato disponibile (Black/900), così il colore "pesa" di più.
                return Build.VERSION.SDK_INT >= 28
                        ? Typeface.create(Typeface.DEFAULT, 900, false)
                        : Typeface.DEFAULT_BOLD;
        }
    }

    /**
     * Colore complementare (tinta opposta sulla ruota dei colori), schiarito quanto basta
     * per leggersi sopra qualsiasi app. Per bianco, grigi e nero usa un arancione acceso.
     */
    static int complementary(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        if (hsv[1] < 0.2f || hsv[2] < 0.25f) return 0xFFFF9100;
        hsv[0] = (hsv[0] + 180f) % 360f;
        hsv[1] = Math.min(hsv[1], 0.6f);
        hsv[2] = 1f;
        return Color.HSVToColor(hsv);
    }

    /** Il rosso verso cui sfumano le voci vecchie. */
    static final int AGING_RED = 0xFFFF1744;

    /** Mescola due colori: f = 0 → a, f = 1 → b. */
    static int blend(int a, int b, float f) {
        f = Math.max(0f, Math.min(1f, f));
        int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f);
        int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f);
        int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f);
        return Color.rgb(r, g, bl);
    }

    static int nextDvdColor(int current, Random rnd) {
        int c;
        do {
            c = DVD_COLORS[rnd.nextInt(DVD_COLORS.length)];
        } while (c == current);
        return c;
    }

    static String hex(int color) {
        return String.format("#%06X", color & 0xFFFFFF);
    }

    static int colorIndex(int color) {
        for (int i = 0; i < COLORS.length; i++) if ((COLORS[i] | 0xFF000000) == (color | 0xFF000000)) return i;
        return -1;
    }

    static String colorName(int color) {
        int i = colorIndex(color);
        return i >= 0 ? COLOR_NAMES[i] : hex(color);
    }
}
