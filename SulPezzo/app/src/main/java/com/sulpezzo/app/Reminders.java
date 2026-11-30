package com.sulpezzo.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Promemoria per riattivare la lista quando è spenta.
 * - Se l'utente sceglie un orario, il primo promemoria arriva a quell'ora.
 * - Altrimenti (o dopo quel primo promemoria, se la lista è ancora spenta)
 *   arriva ogni 4 ore, mai nella fascia notturna.
 */
final class Reminders {
    private Reminders() {
    }

    static final int NOTIF_ID = 2;

    /** Chiamato quando la lista viene spenta. chosenAt = 0 se l'utente non ha scelto un orario. */
    static void onListDisabled(Context c, long chosenAt) {
        Store s = Store.get(c);
        long at = chosenAt > 0 ? chosenAt : ReminderTimes.nextAutomatic(System.currentTimeMillis());
        s.setReminder(at, chosenAt > 0);
        schedule(c, at);
    }

    /** Chiamato quando la lista viene riaccesa. */
    static void onListEnabled(Context c) {
        cancel(c);
        Store.get(c).clearReminder();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIF_ID);
    }

    /** Dopo un riavvio gli allarmi vanno ri-programmati. */
    static void restore(Context c) {
        Store s = Store.get(c);
        if (s.isEnabled()) return;
        long at = s.reminderAt();
        long now = System.currentTimeMillis();
        if (at <= 0) {
            at = ReminderTimes.nextAutomatic(now);
            s.setReminder(at, false);
        }
        schedule(c, Math.max(at, now + 60_000L));
    }

    static void schedule(Context c, long at) {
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

    static void cancel(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(c));
    }

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, ReminderReceiver.class);
        return PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void showNotification(Context c) {
        Store s = Store.get(c);
        int n = s.todos().size();
        String text = n == 0
                ? "Hai qualcosa da fare? Aggiungilo e riaccendi la lista."
                : (n == 1 ? "Hai ancora 1 cosa da fare." : "Hai ancora " + n + " cose da fare.");

        PendingIntent open = PendingIntent.getActivity(c, 1,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent reactivate = PendingIntent.getActivity(c, 2,
                new Intent(c, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(MainActivity.EXTRA_REACTIVATE, true),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification notif = new Notification.Builder(c, App.CH_REMINDER)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("La tua lista è spenta")
                .setContentText(text)
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "Riaccendi ora", reactivate).build())
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .build();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            try {
                nm.notify(NOTIF_ID, notif);
            } catch (SecurityException ignored) {
                // notifiche non consentite
            }
        }
    }
}
