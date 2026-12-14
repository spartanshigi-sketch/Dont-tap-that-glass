package com.sulpezzo.app;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;

public class App extends Application {

    static final String CH_OVERLAY = "overlay";
    static final String CH_REMINDER = "reminder";
    static final String CH_USER_REMINDER = "userReminder";
    static final String CH_FOCUS = "focus";

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;

        NotificationChannel overlay = new NotificationChannel(
                CH_OVERLAY, "Lista in sovrimpressione", NotificationManager.IMPORTANCE_LOW);
        overlay.setDescription("Notifica fissa richiesta da Android per tenere attivo l'overlay");
        overlay.setShowBadge(false);

        NotificationChannel reminder = new NotificationChannel(
                CH_REMINDER, "Promemoria per riattivare la lista", NotificationManager.IMPORTANCE_HIGH);
        reminder.setDescription("Ti ricorda di riaccendere la lista quando l'hai spenta");

        NotificationChannel userReminder = new NotificationChannel(
                CH_USER_REMINDER, "Reminder", NotificationManager.IMPORTANCE_HIGH);
        userReminder.setDescription("I reminder che hai programmato tu, a una data e ora precise o ogni settimana");

        nm.createNotificationChannel(overlay);
        nm.createNotificationChannel(reminder);
        nm.createNotificationChannel(userReminder);

        NotificationChannel focus = new NotificationChannel(
                CH_FOCUS, "Concentrazione", NotificationManager.IMPORTANCE_HIGH);
        focus.setDescription("Ti avvisa quando finisce una sessione di concentrazione");
        nm.createNotificationChannel(focus);
    }
}
