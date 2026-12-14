package com.sulpezzo.app;

import java.util.Calendar;
import java.util.Locale;

/** Calcolo degli orari dei reminder (Java puro, testabile senza Android). */
final class ReminderRules {
    private ReminderRules() {
    }

    /** Giorni della settimana come bit: lunedì = bit 0 … domenica = bit 6. */
    static final int ALL_DAYS = 0b1111111;
    static final String[] DAY_SHORT = {"Lun", "Mar", "Mer", "Gio", "Ven", "Sab", "Dom"};
    static final String[] DAY_LETTER = {"L", "M", "M", "G", "V", "S", "D"};

    /** Indice 0..6 (lunedì = 0) a partire da Calendar.DAY_OF_WEEK. */
    static int dayIndex(int calendarDayOfWeek) {
        return (calendarDayOfWeek + 5) % 7;
    }

    /**
     * Prima occorrenza strettamente dopo {@code after} in uno dei giorni indicati, all'ora indicata.
     * Restituisce 0 se nessun giorno è selezionato.
     */
    static long nextWeekly(long after, int days, int minuteOfDay) {
        if ((days & ALL_DAYS) == 0) return 0;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(after);
        for (int i = 0; i <= 7; i++) {
            Calendar d = (Calendar) c.clone();
            d.add(Calendar.DAY_OF_YEAR, i);
            d.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60);
            d.set(Calendar.MINUTE, minuteOfDay % 60);
            d.set(Calendar.SECOND, 0);
            d.set(Calendar.MILLISECOND, 0);
            if (d.getTimeInMillis() <= after) continue;
            if ((days & (1 << dayIndex(d.get(Calendar.DAY_OF_WEEK)))) != 0) return d.getTimeInMillis();
        }
        return 0;
    }

    static String hhmm(int minuteOfDay) {
        return String.format(Locale.ITALY, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60);
    }

    /** "Ogni giorno", "Lun–Ven", "Lun, Mer, Ven"… */
    static String daysLabel(int days) {
        days &= ALL_DAYS;
        if (days == ALL_DAYS) return "Ogni giorno";
        if (days == 0b0011111) return "Dal lunedì al venerdì";
        if (days == 0b1100000) return "Sabato e domenica";
        StringBuilder sb = new StringBuilder("Ogni ");
        boolean first = true;
        for (int i = 0; i < 7; i++) {
            if ((days & (1 << i)) == 0) continue;
            if (!first) sb.append(", ");
            sb.append(DAY_SHORT[i].toLowerCase(Locale.ITALY));
            first = false;
        }
        return sb.toString();
    }
}
