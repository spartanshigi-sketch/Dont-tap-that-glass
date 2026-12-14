package com.sulpezzo.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Sessione di concentrazione: per 15–90 minuti sullo schermo c'è solo la cosa su cui stai lavorando,
 * con il conto alla rovescia, e le app che distraggono sono bloccate (senza tolleranza né "Sei sicuro?").
 * Le app escluse restano libere.
 */
final class Focus {
    private Focus() {
    }

    private static final int NOTIF_ID = 2;

    static void start(Context c, int minutes, long todoId, String text) {
        Store s = Store.get(c);
        s.startFocus(minutes, todoId, text);
        scheduleEnd(c, s.focusUntil());
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_ID);
        OverlayService.sync(c);
    }

    /** Interrotta a metà: il tempo fatto conta, la sessione no. */
    static void stop(Context c) {
        Store.get(c).endFocus(false);
        cancelEnd(c);
        OverlayService.sync(c);
    }

    /** Se il tempo è scaduto chiude la sessione e avvisa. Restituisce true se l'ha chiusa adesso. */
    static boolean finishIfDue(Context c) {
        Store s = Store.get(c);
        long until = s.focusUntil();
        if (until <= 0 || until > System.currentTimeMillis()) return false;
        String text = s.focusText();
        s.endFocus(true);
        notifyEnd(c, text);
        return true;
    }

    private static void notifyEnd(Context c, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        PendingIntent open = PendingIntent.getActivity(c, 4,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, App.CH_FOCUS)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("🎯 Sessione finita!")
                .setContentText(text.isEmpty() ? "Bel lavoro. Fai una pausa vera, lontano dal telefono."
                        : "Hai finito «" + text + "»? Aprimi per segnarla.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .build();
        try {
            nm.notify(NOTIF_ID, n);
        } catch (SecurityException ignored) {
        }
    }

    private static void scheduleEnd(Context c, long at) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pending(c);
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    private static void cancelEnd(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(c));
    }

    private static PendingIntent pending(Context c) {
        return PendingIntent.getBroadcast(c, 20, new Intent(c, Receiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Suona alla fine della sessione. */
    public static class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent intent) {
            finishIfDue(c);
            OverlayService.sync(c);
        }
    }

    /** Dopo un riavvio: chiude una sessione scaduta o rimette la sveglia di fine. */
    static void restore(Context c) {
        if (!finishIfDue(c)) {
            long until = Store.get(c).focusUntil();
            if (until > 0) scheduleEnd(c, until);
        }
    }
}
