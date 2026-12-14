package com.sulpezzo.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Scatta all'ora del prossimo reminder creato dall'utente. */
public class UserReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        UserReminders.onAlarm(c);
    }
}
