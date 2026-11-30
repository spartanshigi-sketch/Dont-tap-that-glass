package com.sulpezzo.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.text.Layout;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.WindowManager;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/**
 * Servizio in primo piano che disegna la lista sopra tutte le altre app.
 * Il testo non intercetta i tocchi: non si può spostare né chiudere, sparisce
 * solo togliendo le voci (o spegnendo la lista) dall'app.
 */
public class OverlayService extends Service {

    static final String ACTION_REFRESH = "com.sulpezzo.app.REFRESH";
    private static final int NOTIF_ID = 1;
    private static final long TICK_MS = 1500;

    private WindowManager wm;
    private OutlineTextView view;
    private WindowManager.LayoutParams lp;
    private boolean attached;
    private String lastRenderKey;
    private String lastNotifKey;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean screenOn = true;
    private BroadcastReceiver screenReceiver;

    // Modalità aggressiva: ultima app vista in primo piano
    private String foregroundPkg;
    private long lastEventQuery;

    /** Avvia, aggiorna o ferma il servizio in base allo stato attuale. */
    static void sync(Context c) {
        Store s = Store.get(c);
        boolean should = s.isEnabled() && !s.todos().isEmpty() && Perms.canDrawOverlays(c);
        Intent i = new Intent(c, OverlayService.class).setAction(ACTION_REFRESH);
        if (should) {
            try {
                c.startForegroundService(i);
            } catch (Exception e) {
                // Android può rifiutare l'avvio dallo sfondo: riproveremo alla prossima apertura dell'app.
            }
        } else {
            c.stopService(i);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        view = new OutlineTextView(this);

        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.setTitle("SulPezzoOverlay");
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        // Da Android 12, se un overlay è più opaco di questo valore i tocchi
        // sotto vengono bloccati. Restiamo al limite (di solito 0.8).
        float maxAlpha = 0.8f;
        if (Build.VERSION.SDK_INT >= 31) {
            InputManager im = (InputManager) getSystemService(INPUT_SERVICE);
            if (im != null) maxAlpha = Math.min(maxAlpha, im.getMaximumObscuringOpacityForTouch());
        }
        lp.alpha = maxAlpha;

        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        screenOn = pm == null || pm.isInteractive();

        screenReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                screenOn = Intent.ACTION_SCREEN_ON.equals(intent.getAction());
                handler.removeCallbacks(tick);
                if (screenOn) handler.post(tick);
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screenReceiver, f);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!goForeground()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        lastNotifKey = null;
        lastRenderKey = null;
        handler.removeCallbacks(tick);
        handler.post(tick);
        return START_STICKY;
    }

    private boolean goForeground() {
        try {
            Notification n = buildNotification(Store.get(this));
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIF_ID, n);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            evaluate();
            if (screenOn) handler.postDelayed(this, TICK_MS);
        }
    };

    /** Decide cosa mostrare adesso. */
    private void evaluate() {
        Store s = Store.get(this);
        List<Store.Todo> todos = s.todos();

        if (!s.isEnabled() || todos.isEmpty() || !Perms.canDrawOverlays(this)) {
            shutdown();
            return;
        }

        updateNotification(s, todos.size());

        if (s.isPaused(System.currentTimeMillis())) {
            removeOverlay();
            return;
        }

        boolean aggressive = false;
        if (s.aggressive() && screenOn && Perms.hasUsageAccess(this)) {
            updateForegroundApp();
            aggressive = foregroundPkg != null && s.distractingApps().contains(foregroundPkg);
        }
        render(s, todos, aggressive);
    }

    /** Legge gli ultimi eventi di sistema per sapere quale app è in primo piano. */
    @SuppressWarnings("deprecation")
    private void updateForegroundApp() {
        UsageStatsManager usm = (UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
        if (usm == null) return;
        long now = System.currentTimeMillis();
        long from = lastEventQuery == 0 ? now - 3 * 60 * 60_000L : lastEventQuery - 2000;
        try {
            UsageEvents events = usm.queryEvents(from, now);
            UsageEvents.Event e = new UsageEvents.Event();
            String pkg = null;
            while (events.hasNextEvent()) {
                events.getNextEvent(e);
                // MOVE_TO_FOREGROUND == ACTIVITY_RESUMED (valore 1)
                if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    pkg = e.getPackageName();
                }
            }
            if (pkg != null) foregroundPkg = pkg;
            lastEventQuery = now;
        } catch (Exception ignored) {
        }
    }

    private void render(Store s, List<Store.Todo> todos, boolean aggressive) {
        int max = aggressive ? Math.max(5, s.maxItems()) : s.maxItems();
        int pos = aggressive ? Store.POS_CENTER : s.position();
        float sizeSp = s.textSizeSp() * (aggressive ? 1.7f : 1f);

        StringBuilder sb = new StringBuilder();
        if (aggressive) sb.append("Non dovresti essere qui.\nHai da fare:\n");
        int shown = Math.min(max, todos.size());
        for (int i = 0; i < shown; i++) {
            if (i > 0) sb.append('\n');
            sb.append("• ").append(todos.get(i).text);
        }
        if (todos.size() > shown) {
            int more = todos.size() - shown;
            sb.append('\n').append(more == 1 ? "+1 altra" : "+" + more + " altre");
        }

        String key = sb + "|" + sizeSp + "|" + pos;
        if (attached && key.equals(lastRenderKey)) return;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        float density = dm.density;
        view.setText(sb.toString());
        view.setTextSizePx(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, dm));
        view.setMaxWidthPx((int) (dm.widthPixels * (aggressive ? 0.9f : 0.75f)));
        view.setAlignment(alignmentFor(pos));

        lp.gravity = gravityFor(pos);
        boolean centered = pos == Store.POS_TOP_CENTER || pos == Store.POS_CENTER || pos == Store.POS_BOTTOM_CENTER;
        lp.x = centered ? 0 : (int) (8 * density);
        int statusBar = statusBarHeight();
        switch (pos) {
            case Store.POS_TOP_LEFT:
            case Store.POS_TOP_CENTER:
            case Store.POS_TOP_RIGHT:
                lp.y = statusBar + (int) (4 * density);
                break;
            case Store.POS_BOTTOM_LEFT:
            case Store.POS_BOTTOM_CENTER:
            case Store.POS_BOTTOM_RIGHT:
                lp.y = (int) (72 * density); // sopra la barra di navigazione/gesture
                break;
            default:
                lp.y = 0;
        }

        try {
            if (!attached) {
                wm.addView(view, lp);
                attached = true;
            } else {
                wm.updateViewLayout(view, lp);
            }
            lastRenderKey = key;
        } catch (Exception e) {
            // Permesso revocato nel frattempo
            attached = false;
            shutdown();
        }
    }

    private static int gravityFor(int pos) {
        switch (pos) {
            case Store.POS_TOP_CENTER: return Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            case Store.POS_TOP_RIGHT: return Gravity.TOP | Gravity.END;
            case Store.POS_CENTER: return Gravity.CENTER;
            case Store.POS_BOTTOM_LEFT: return Gravity.BOTTOM | Gravity.START;
            case Store.POS_BOTTOM_CENTER: return Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            case Store.POS_BOTTOM_RIGHT: return Gravity.BOTTOM | Gravity.END;
            case Store.POS_TOP_LEFT:
            default: return Gravity.TOP | Gravity.START;
        }
    }

    static Layout.Alignment alignmentFor(int pos) {
        switch (pos) {
            case Store.POS_TOP_CENTER:
            case Store.POS_CENTER:
            case Store.POS_BOTTOM_CENTER:
                return Layout.Alignment.ALIGN_CENTER;
            case Store.POS_TOP_RIGHT:
            case Store.POS_BOTTOM_RIGHT:
                return Layout.Alignment.ALIGN_OPPOSITE;
            default:
                return Layout.Alignment.ALIGN_NORMAL;
        }
    }

    private int statusBarHeight() {
        @SuppressWarnings({"DiscouragedApi", "InternalInsetResource"})
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : (int) (24 * getResources().getDisplayMetrics().density);
    }

    private void removeOverlay() {
        if (attached) {
            try {
                wm.removeView(view);
            } catch (Exception ignored) {
            }
            attached = false;
        }
        lastRenderKey = null;
    }

    private void shutdown() {
        handler.removeCallbacks(tick);
        removeOverlay();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    // ---------------------------------------------------------------------
    // Notifica fissa
    // ---------------------------------------------------------------------

    private void updateNotification(Store s, int count) {
        long now = System.currentTimeMillis();
        String key = count + "|" + (s.isPaused(now) ? s.pauseUntil() : 0);
        if (key.equals(lastNotifKey)) return;
        lastNotifKey = key;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification(s));
    }

    private Notification buildNotification(Store s) {
        int count = s.todos().size();
        long now = System.currentTimeMillis();
        String title;
        if (s.isPaused(now)) {
            title = "In pausa fino alle " + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(s.pauseUntil()));
        } else {
            title = count == 1 ? "Hai 1 cosa da fare" : "Hai " + count + " cose da fare";
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder b = new Notification.Builder(this, App.CH_OVERLAY)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText("La lista resta sullo schermo finché non la svuoti.")
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_REMINDER);
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        lastRenderKey = null; // rotazione: ricalcola larghezza e posizione
        handler.post(this::evaluate);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        removeOverlay();
        try {
            unregisterReceiver(screenReceiver);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }
}
