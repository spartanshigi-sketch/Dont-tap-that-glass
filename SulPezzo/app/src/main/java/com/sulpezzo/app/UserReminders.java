package com.sulpezzo.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

/**
 * I reminder creati dall'utente (da non confondere con {@link Reminders}, che ricorda
 * di riaccendere la lista). Una sola sveglia di sistema, puntata sul prossimo reminder:
 * quando suona, i reminder arrivati all'ora compaiono sullo schermo e in una notifica.
 */
final class UserReminders {
    private UserReminders() {
    }

    private static final int NOTIF_BASE = 1000;

    /** Punta la sveglia sul prossimo reminder (o la toglie se non ce ne sono). */
    static void scheduleNext(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pending(c);
        am.cancel(pi);
        long at = Store.get(c).nextReminderAt();
        if (at <= 0) return;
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

    /** La sveglia è suonata. */
    static void onAlarm(Context c) {
        // Un paio di secondi di margine: una sveglia puntuale può arrivare con qualche millisecondo d'anticipo.
        List<Store.Reminder> fired = Store.get(c).fireDueReminders(System.currentTimeMillis() + 2000);
        notifyFired(c, fired);
        scheduleNext(c);
        OverlayService.sync(c);
    }

    /** Dopo un riavvio o un cambio d'ora: mostra quelli persi nel frattempo e ricalcola i prossimi. */
    static void restore(Context c, boolean timeChanged) {
        Store s = Store.get(c);
        long now = System.currentTimeMillis();
        notifyFired(c, s.fireDueReminders(now));
        if (timeChanged) s.recomputeReminderTimes(now);
        scheduleNext(c);
    }

    static void notifyFired(Context c, List<Store.Reminder> fired) {
        if (fired.isEmpty()) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        PendingIntent open = PendingIntent.getActivity(c, 3,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        for (Store.Reminder r : fired) {
            Notification n = new Notification.Builder(c, App.CH_USER_REMINDER)
                    .setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle("⏰ " + r.text)
                    .setContentText("Per toglierlo dallo schermo, segnalo come fatto nell'app.")
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .setCategory(Notification.CATEGORY_REMINDER)
                    .build();
            try {
                nm.notify(notifId(r.id), n);
            } catch (SecurityException ignored) {
                // notifiche non consentite: il reminder compare comunque sullo schermo
            }
        }
    }

    static void cancelNotification(Context c, long reminderId) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(notifId(reminderId));
    }

    private static int notifId(long id) {
        return NOTIF_BASE + (int) (Math.abs(id) % 1_000_000);
    }

    private static PendingIntent pending(Context c) {
        Intent i = new Intent(c, UserReminderReceiver.class);
        return PendingIntent.getBroadcast(c, 10, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
