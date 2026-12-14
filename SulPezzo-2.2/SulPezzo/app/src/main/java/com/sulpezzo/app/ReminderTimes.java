package com.sulpezzo.app;

import java.util.Calendar;

/** Calcolo degli orari dei promemoria (Java puro, testabile senza Android). */
final class ReminderTimes {
    private ReminderTimes() {
    }

    static final long INTERVAL_MS = 4 * 60 * 60_000L;
    /** Fascia di silenzio: dalle QUIET_START (incluso) alle QUIET_END (escluso). */
    static final int QUIET_START_HOUR = 0;
    static final int QUIET_END_HOUR = 7;

    static boolean isQuiet(int hour) {
        if (QUIET_START_HOUR == QUIET_END_HOUR) return false;
        if (QUIET_START_HOUR < QUIET_END_HOUR) return hour >= QUIET_START_HOUR && hour < QUIET_END_HOUR;
        return hour >= QUIET_START_HOUR || hour < QUIET_END_HOUR; // fascia a cavallo della mezzanotte
    }

    static boolean isQuietAt(long t) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(t);
        return isQuiet(cal.get(Calendar.HOUR_OF_DAY));
    }

    /** Se t cade nella fascia di silenzio, lo sposta alla fine della fascia. */
    static long outOfQuiet(long t) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(t);
        int h = cal.get(Calendar.HOUR_OF_DAY);
        if (!isQuiet(h)) return t;
        if (QUIET_START_HOUR > QUIET_END_HOUR && h >= QUIET_START_HOUR) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        cal.set(Calendar.HOUR_OF_DAY, QUIET_END_HOUR);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    /** Prossimo promemoria automatico: fra 4 ore, saltando la notte. */
    static long nextAutomatic(long from) {
        return outOfQuiet(from + INTERVAL_MS);
    }
}
