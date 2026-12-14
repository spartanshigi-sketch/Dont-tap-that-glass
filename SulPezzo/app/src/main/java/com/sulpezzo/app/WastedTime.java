package com.sulpezzo.app;

import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * "Tempo perso": quanto sei stato oggi nelle app che distraggono.
 * Si calcola dagli eventi di sistema (serve l'accesso ai dati di utilizzo), quindi conta
 * anche quando la lista è vuota o spenta.
 */
final class WastedTime {
    private WastedTime() {
    }

    static final int RESUMED = 1; // UsageEvents.Event.ACTIVITY_RESUMED / MOVE_TO_FOREGROUND
    static final int PAUSED = 2;  // UsageEvents.Event.ACTIVITY_PAUSED / MOVE_TO_BACKGROUND

    /** Risultato: totale e dettaglio per app (in ordine, dalla peggiore). */
    static final class Result {
        long totalMs;
        final Map<String, Long> perApp = new HashMap<>();

        List<String> worstFirst() {
            List<String> out = new ArrayList<>(perApp.keySet());
            Collections.sort(out, (a, b) -> Long.compare(perApp.get(b), perApp.get(a)));
            return out;
        }
    }

    /**
     * Somma degli intervalli in primo piano, app per app (Java puro, testabile).
     * Un'app è "aperta" finché almeno una sua schermata è in primo piano.
     */
    static final class Accumulator {
        private final long dayStart;
        private final Set<String> pkgs;
        private final Map<String, Set<String>> resumed = new HashMap<>();
        private final Map<String, Long> since = new HashMap<>();
        private final Set<String> seen = new HashSet<>();
        final Result result = new Result();

        Accumulator(long dayStart, Set<String> pkgs) {
            this.dayStart = dayStart;
            this.pkgs = pkgs;
        }

        void event(String pkg, String cls, int type, long ts) {
            if (pkg == null || !pkgs.contains(pkg)) return;
            if (cls == null) cls = "";
            boolean first = seen.add(pkg);
            Set<String> open = resumed.get(pkg);
            if (open == null) {
                open = new HashSet<>();
                resumed.put(pkg, open);
            }
            if (type == RESUMED) {
                if (open.isEmpty()) since.put(pkg, ts);
                open.add(cls);
            } else if (type == PAUSED) {
                if (open.remove(cls)) {
                    if (open.isEmpty()) add(pkg, ts - since.remove(pkg));
                } else if (first) {
                    add(pkg, ts - dayStart); // era già aperta a mezzanotte
                }
            }
        }

        Result finish(long now) {
            for (Map.Entry<String, Long> e : since.entrySet()) add(e.getKey(), now - e.getValue());
            since.clear();
            return result;
        }

        private void add(String pkg, long ms) {
            if (ms <= 0) return;
            Long cur = result.perApp.get(pkg);
            result.perApp.put(pkg, (cur == null ? 0 : cur) + ms);
            result.totalMs += ms;
        }
    }

    /** Tempo perso oggi. Restituisce null se manca l'accesso ai dati di utilizzo. */
    @SuppressWarnings("deprecation")
    static Result today(Context c, Set<String> pkgs) {
        if (!Perms.hasUsageAccess(c)) return null;
        long now = System.currentTimeMillis();
        long start = Days.startOfDay(now);
        Accumulator acc = new Accumulator(start, pkgs);
        UsageStatsManager usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm == null || pkgs.isEmpty()) return acc.result;
        try {
            UsageEvents events = usm.queryEvents(start, now);
            UsageEvents.Event e = new UsageEvents.Event();
            while (events.hasNextEvent()) {
                events.getNextEvent(e);
                int t = e.getEventType();
                if (t == UsageEvents.Event.MOVE_TO_FOREGROUND || t == UsageEvents.Event.MOVE_TO_BACKGROUND) {
                    acc.event(e.getPackageName(), e.getClassName(), t, e.getTimeStamp());
                }
            }
        } catch (Exception ignored) {
        }
        return acc.finish(now);
    }

    /** "47 min", "1 h 05 min". */
    static String format(long ms) {
        long min = ms / 60_000;
        if (min < 60) return min + " min";
        return String.format(java.util.Locale.ITALY, "%d h %02d min", min / 60, min % 60);
    }
}
