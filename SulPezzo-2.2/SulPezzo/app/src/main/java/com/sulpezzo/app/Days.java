package com.sulpezzo.app;

import java.util.Calendar;

/** Giorni di calendario (Java puro, testabile senza Android). */
final class Days {
    private Days() {
    }

    static long startOfDay(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Quante mezzanotti ci sono tra i due istanti (ieri → 1, anche se sono passate poche ore). */
    static int between(long from, long to) {
        if (to <= from) return 0;
        // arrotondato: i giorni col cambio d'ora durano 23 o 25 ore
        return (int) Math.round((startOfDay(to) - startOfDay(from)) / 86_400_000.0);
    }

    /** "(1 g)", "(3 gg)". */
    static String shortLabel(int days) {
        return days == 1 ? "(1 g)" : "(" + days + " gg)";
    }

    /** "da ieri", "da 3 giorni". */
    static String longLabel(int days) {
        return days == 1 ? "in lista da ieri" : "in lista da " + days + " giorni";
    }
}
