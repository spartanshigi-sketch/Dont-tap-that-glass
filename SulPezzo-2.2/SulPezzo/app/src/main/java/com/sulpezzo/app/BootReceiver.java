package com.sulpezzo.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Dopo un riavvio, un aggiornamento dell'app o un cambio d'ora rimette tutto in piedi. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        boolean boot = Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a);
        boolean time = Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a);
        if (!boot && !time) return;
        if (boot) Reminders.restore(c);
        UserReminders.restore(c, time);
        Focus.restore(c);
        OverlayService.sync(c);
    }
}
