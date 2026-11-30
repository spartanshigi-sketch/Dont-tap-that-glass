package com.sulpezzo.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Scatta all'orario del promemoria mentre la lista è spenta. */
public class ReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        Store s = Store.get(c);
        if (s.isEnabled()) {
            s.clearReminder();
            return;
        }
        long now = System.currentTimeMillis();
        boolean quiet = ReminderTimes.isQuietAt(now);

        long next;
        if (!s.reminderChosen() && quiet) {
            // Promemoria automatico finito (in ritardo) nella fascia notturna: niente notifica, riprova alle 7.
            next = ReminderTimes.outOfQuiet(now);
        } else {
            // Un orario scelto dall'utente viene sempre rispettato, anche di notte.
            Reminders.showNotification(c);
            next = ReminderTimes.nextAutomatic(now);
        }
        s.setReminder(next, false);
        Reminders.schedule(c, next);
    }
}
