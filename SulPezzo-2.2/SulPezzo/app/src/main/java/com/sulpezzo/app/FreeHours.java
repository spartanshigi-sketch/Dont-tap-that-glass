package com.sulpezzo.app;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * "Ore libere": fasce orarie in cui la lista non resta sullo schermo.
 * Ogni fascia è {inizio, fine} in minuti dalla mezzanotte (0..1439).
 * Se la fine è prima dell'inizio la fascia scavalca la mezzanotte (es. 20:30–07:00).
 * Java puro, testabile senza Android.
 */
final class FreeHours {
    private FreeHours() {
    }

    static final int DAY_MIN = 24 * 60;

    /** true se il minuto del giorno cade in almeno una fascia. */
    static boolean isFree(int minuteOfDay, List<int[]> ranges) {
        for (int[] r : ranges) {
            int s = r[0], e = r[1];
            if (s == e) continue;
            if (s < e) {
                if (minuteOfDay >= s && minuteOfDay < e) return true;
            } else if (minuteOfDay >= s || minuteOfDay < e) {
                return true;
            }
        }
        return false;
    }

    static int minuteOfDay(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    static boolean isFreeAt(long t, List<int[]> ranges) {
        return !ranges.isEmpty() && isFree(minuteOfDay(t), ranges);
    }

    /**
     * Se adesso è un'ora libera, il momento in cui finisce (anche se più fasce si toccano).
     * Restituisce 0 se adesso non è un'ora libera o se le fasce coprono tutto il giorno.
     */
    static long freeUntil(long now, List<int[]> ranges) {
        if (!isFreeAt(now, ranges)) return 0;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        for (int i = 0; i < DAY_MIN; i++) {
            c.add(Calendar.MINUTE, 1);
            int m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
            if (!isFree(m, ranges)) return c.getTimeInMillis();
        }
        return 0;
    }

    static String hhmm(int minuteOfDay) {
        return String.format(Locale.ITALY, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60);
    }

    static String label(int[] r) {
        return hhmm(r[0]) + " – " + hhmm(r[1]) + (r[1] < r[0] ? " (del giorno dopo)" : "");
    }
}
