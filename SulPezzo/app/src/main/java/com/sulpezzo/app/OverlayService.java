package com.sulpezzo.app;

import android.annotation.SuppressLint;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.pm.PackageManager;
import android.media.AudioFocusRequest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Servizio in primo piano che disegna la lista sopra tutte le altre app.
 * Il testo non si può chiudere: sparisce solo togliendo le voci (o spegnendo la lista) dall'app.
 *
 * Cosa mostra, in ordine di priorità:
 * 1. niente, se l'app in primo piano è tra le "app escluse";
 * 2. in un'app che distrae, secondo il tipo di modalità aggressiva:
 *    - "Sei sicuro?": una domanda a tutto schermo prima di entrare; dopo il sì l'app si usa
 *      (se c'è un limite di tempo, quando finisce scatta comunque la modalità aggressiva standard);
 *    - standard / super: conto alla rovescia finché c'è tolleranza, poi la lista grande al centro
 *      oppure il caos a tutto schermo;
 * 3. la lista normale, ferma o in movimento. Nelle ore libere, in pausa o a lista spenta
 *    restano solo i reminder attivi.
 */
public class OverlayService extends Service {

    static final String ACTION_REFRESH = "com.sulpezzo.app.REFRESH";
    private static final int NOTIF_ID = 1;
    private static final long TICK_MS = 1500;
    private static final long TICK_ACTIVE_MS = 1000;
    private static final long TICK_CHAOS_MS = 700;

    private static final float[] BOUNCE_DP_PER_S = {45, 90, 180};
    /** Dissolvenza: {visibile, sfumatura, nascosto} in millisecondi, per velocità. */
    private static final long[][] FADE_MS = {{10_000, 1500, 5000}, {6000, 1000, 3000}, {3000, 600, 1500}};

    /** "Sei sicuro?": il sì vale finché non stai fuori da quell'app per più di così (es. condividere una foto). */
    private static final long CONFIRM_AWAY_MS = 20_000;

    private static final int STATE_LIST = 0, STATE_GRACE = 1, STATE_ASK = 2, STATE_AGGRESSIVE = 3, STATE_CHAOS = 4;

    private WindowManager wm;
    private OutlineTextView view;
    private WindowManager.LayoutParams lp;
    private boolean attached;
    private String lastRenderKey;
    private String lastNotifKey;
    private float maxAlpha = 0.8f;

    private ChaosView chaos;
    private WindowManager.LayoutParams chaosLp;
    private boolean chaosAttached;
    private final Siren siren = new Siren();

    // "Sei sicuro?"
    private AskView ask;
    private WindowManager.LayoutParams askLp;
    private boolean askAttached;
    private String askPkg;
    private AudioFocusRequest askFocus;
    private String askConfirmedPkg;
    private long awaySince;
    private String declinedPkg;
    private long declinedUntil;

    // Tempo perso oggi (ricalcolato ogni tanto dagli eventi di sistema)
    private long wastedMs = -1;
    private long wastedAt;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean screenOn = true;
    private BroadcastReceiver screenReceiver;
    private long tickInterval = TICK_MS;

    // App in primo piano (serve l'accesso ai dati di utilizzo)
    private String foregroundPkg;
    private long lastEventQuery;

    // Tolleranza: conteggio del tempo passato nelle app che distraggono
    private long lastTickAt;
    private boolean lastTickCounting;

    // Movimento
    private int motion = Store.MOTION_FIXED;
    private boolean absolutePos;
    private boolean animRunning;
    private boolean posReady;
    private float fx, fy, vx, vy;
    private long lastFrameAt;
    private boolean held;
    private long frozenUntil;
    private int fadePhase;
    private long phaseStart;
    private boolean wantTouchable;
    private boolean dvdColors;
    private int speed = 1;
    private final Rect area = new Rect();
    private final Random rnd = new Random();

    private static final int FADE_VISIBLE = 0, FADE_OUT = 1, FADE_HIDDEN = 2, FADE_IN = 3;

    /** Avvia, aggiorna o ferma il servizio in base allo stato attuale. */
    static void sync(Context c) {
        Store s = Store.get(c);
        Intent i = new Intent(c, OverlayService.class).setAction(ACTION_REFRESH);
        if (shouldRun(c, s)) {
            try {
                c.startForegroundService(i);
            } catch (Exception e) {
                // Android può rifiutare l'avvio dallo sfondo: riproveremo alla prossima apertura dell'app.
            }
        } else {
            c.stopService(i);
        }
    }

    static boolean shouldRun(Context c, Store s) {
        if (!Perms.canDrawOverlays(c)) return false;
        return (s.isEnabled() && !s.todos().isEmpty()) || s.hasActiveReminders()
                || s.isFocusing(System.currentTimeMillis());
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        view = new OutlineTextView(this);
        view.setOnTouchListener((v, e) -> {
            // Solo quando il testo si muove e "tieni premuto per fermarla" è attivo
            // (altrimenti la finestra non riceve tocchi).
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    held = true;
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    held = false;
                    frozenUntil = SystemClock.uptimeMillis() + 4000; // ancora 4 secondi per finire di leggere
                    break;
                default:
                    break;
            }
            return true;
        });

        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                listFlags(false, false),
                PixelFormat.TRANSLUCENT);
        lp.setTitle("SulPezzoOverlay");
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        // Da Android 12, se un overlay che lascia passare i tocchi è più opaco di questo valore,
        // i tocchi sotto vengono bloccati. Restiamo al limite (di solito 0.8).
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
                lastTickCounting = false;
                handler.removeCallbacks(tick);
                if (screenOn) {
                    handler.post(tick);
                } else {
                    stopAnimLoop();
                    hideChaos(); // a schermo spento niente sirena
                    hideAsk();
                    askConfirmedPkg = null; // alla prossima accensione si richiede
                }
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
            Notification n = buildNotification(Store.get(this), System.currentTimeMillis());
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
            if (screenOn) handler.postDelayed(this, tickInterval);
        }
    };

    // =====================================================================
    // Cosa mostrare adesso
    // =====================================================================

    private void evaluate() {
        Store s = Store.get(this);
        long now = System.currentTimeMillis();
        tickInterval = TICK_MS;

        // Reminder arrivati all'ora (se la sveglia di sistema è in ritardo, ci pensiamo noi)
        List<Store.Reminder> fired = s.fireDueReminders(now);
        if (!fired.isEmpty()) {
            UserReminders.notifyFired(this, fired);
            UserReminders.scheduleNext(this);
        }

        Focus.finishIfDue(this); // sessione di concentrazione scaduta (se la sveglia è in ritardo)

        if (!shouldRun(this, s)) {
            shutdown();
            return;
        }

        List<Store.Todo> todos = s.todos();
        List<Store.Reminder> active = s.activeReminders();
        boolean paused = s.isPaused(now);
        boolean free = s.inFreeHours(now);
        boolean listOn = s.isEnabled() && !paused && !free && !todos.isEmpty();
        updateNotification(s, now);

        // Quale app è in primo piano?
        boolean ownInFront = MainActivity.isVisible();
        String fg = null;
        if (ownInFront) {
            fg = getPackageName();
        } else if (screenOn && Perms.hasUsageAccess(this)) {
            updateForegroundApp();
            if (foregroundPkg != null && !foregroundPkg.equals(getPackageName())) fg = foregroundPkg;
        }

        long up = SystemClock.elapsedRealtime();

        // "Sei sicuro?": il sì vale finché resti in quell'app (o ne esci solo per poco)
        if (askConfirmedPkg != null) {
            if (askConfirmedPkg.equals(fg)) awaySince = 0;
            else if (awaySince == 0) awaySince = up;
            else if (up - awaySince > CONFIRM_AWAY_MS) askConfirmedPkg = null;
        }

        // App escluse: lì la lista non c'è mai
        if (fg != null && s.excludedApps().contains(fg)) {
            lastTickCounting = false;
            hideAsk();
            hideChaos();
            removeOverlay();
            return;
        }

        boolean locked = isLocked();

        // Sessione di concentrazione: sullo schermo solo la cosa su cui lavori, app che distraggono bloccate.
        // Vale anche nelle ore libere, in pausa o a lista spenta (l'hai avviata tu); le app escluse restano libere.
        if (s.isFocusing(now)) {
            lastTickCounting = false;
            hideAsk();
            tickInterval = TICK_ACTIVE_MS;
            boolean distract = screenOn && !locked && fg != null && s.distractingApps().contains(fg);
            long wasted = wastedToday(s, distract, up);
            if (distract && s.focusBlock() == Store.FOCUS_BLOCK_SUPER) {
                tickInterval = TICK_CHAOS_MS;
                removeOverlay();
                showChaos(s, buildFocusChaosText(s, active, now), wasted);
                return;
            }
            hideChaos();
            render(s, Collections.emptyList(), active, now, distract, -1, -1, buildFocusText(s, active, now, distract));
            return;
        }

        boolean inDistracting = listOn && s.aggressive() && screenOn && !locked
                && fg != null && s.distractingApps().contains(fg);

        // Tolleranza: si consuma solo mentre c'è il conto alla rovescia (minuti normali, poi quelli guadagnati)
        if (inDistracting && lastTickCounting) s.consumeTolerance(now, Math.min(up - lastTickAt, 5000));

        int mode = s.aggressiveMode();
        // Con "Sei sicuro?" e nessun limite, dopo il sì l'app è libera. Negli altri tipi "nessuna tolleranza" = subito.
        boolean hasLimit = mode != Store.AGGR_ASK || s.budgetMs() > 0;
        long left = inDistracting ? s.toleranceLeftMs(now) : 0;
        int state = STATE_LIST;
        if (inDistracting) {
            boolean declined = fg.equals(declinedPkg) && up < declinedUntil;
            boolean confirmed = mode == Store.AGGR_ASK && fg.equals(askConfirmedPkg);
            if (declined) state = STATE_LIST; // stiamo tornando alla Home
            else if (mode == Store.AGGR_ASK && !confirmed && (!hasLimit || left > 0)) state = STATE_ASK;
            else if (!hasLimit) state = STATE_LIST;
            else if (left > 0) state = STATE_GRACE;
            else state = mode == Store.AGGR_SUPER ? STATE_CHAOS : STATE_AGGRESSIVE;
        }
        lastTickCounting = state == STATE_GRACE;
        lastTickAt = up;

        long wasted = wastedToday(s, inDistracting, up);
        if (state != STATE_ASK) hideAsk();
        if (state != STATE_CHAOS) hideChaos();
        if (inDistracting) tickInterval = TICK_ACTIVE_MS;

        if (state == STATE_ASK) {
            removeOverlay();
            showAsk(s, fg, todos, active, hasLimit ? left : -1, wasted);
            return;
        }
        if (state == STATE_CHAOS) {
            tickInterval = TICK_CHAOS_MS;
            removeOverlay();
            showChaos(s, buildChaosText(s, todos, active), wasted);
            return;
        }

        List<Store.Todo> shownTodos = listOn ? todos : Collections.emptyList();
        if (shownTodos.isEmpty() && active.isEmpty()) {
            removeOverlay();
            return;
        }
        render(s, shownTodos, active, now, state == STATE_AGGRESSIVE, state == STATE_GRACE ? left : -1,
                listOn && s.showWasted() ? wasted : -1, null);
    }

    /** Tempo perso oggi, ricalcolato al massimo ogni 15 secondi (ogni minuto se non sei in un'app che distrae). */
    private long wastedToday(Store s, boolean inDistracting, long up) {
        if (!screenOn || !(s.showWasted() || s.aggressive())) return wastedMs;
        if (wastedAt != 0 && up - wastedAt < (inDistracting ? 15_000 : 60_000)) return wastedMs;
        WastedTime.Result r = WastedTime.today(this, s.distractingApps());
        wastedMs = r == null ? -1 : r.totalMs;
        wastedAt = up;
        return wastedMs;
    }

    private boolean isLocked() {
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        return km != null && km.isKeyguardLocked();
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

    // =====================================================================
    // Testo
    // =====================================================================

    /**
     * Il testo della lista, uguale per l'overlay e per l'anteprima nell'app.
     * I reminder attivi stanno sempre in cima, con il colore complementare, e non finiscono mai
     * in "+ altre N". Se uno è in modalità "solo lui", per qualche minuto si vede solo quello.
     *
     * @param graceLeftMs tolleranza rimasta (>= 0 la mostra), -1 per non mostrarla
     * @param wastedMs    tempo perso oggi (riga in fondo se almeno un minuto), -1 per non mostrarlo
     */
    static CharSequence buildText(Store s, List<Store.Todo> todos, List<Store.Reminder> active,
                                  long now, boolean aggressive, long graceLeftMs, long wastedMs) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int remColor = Looks.complementary(s.textColor());

        if (!aggressive) {
            List<Store.Reminder> takeover = new ArrayList<>();
            for (Store.Reminder r : active) if (r.isTakingOver(now)) takeover.add(r);
            if (!takeover.isEmpty()) {
                for (Store.Reminder r : takeover) line(sb, "⏰ " + r.text, remColor, 1f);
                return sb;
            }
        }

        if (aggressive) line(sb, "Non dovresti essere qui.\nHai da fare:", 0, 1f);
        if (graceLeftMs >= 0) {
            long secs = (graceLeftMs + 999) / 1000;
            line(sb, String.format(Locale.ITALY, "⏳ Ancora %d:%02d, poi basta", secs / 60, secs % 60), 0, 0.7f);
        }
        for (Store.Reminder r : active) line(sb, "⏰ " + r.text, remColor, 1f);
        appendTodos(sb, s, todos, now, s.textColor());
        if (wastedMs >= 60_000) line(sb, "⌛ Oggi: " + WastedTime.format(wastedMs) + " persi", 0, 0.7f);
        return sb;
    }

    /**
     * Le voci, con "+ altre N" in fondo se sono troppe. Le voci vecchie (se attivo) diventano
     * un po' più grandi e sfumano verso il rosso; in fondo a ognuna i giorni, es. "(3 gg)".
     */
    private static void appendTodos(SpannableStringBuilder sb, Store s, List<Store.Todo> todos, long now, int baseColor) {
        int max = s.maxVisible();
        int shown = max <= 0 ? todos.size() : Math.min(max, todos.size());
        boolean aging = s.agingLook();
        boolean days = s.showDays();
        for (int i = 0; i < shown; i++) {
            Store.Todo t = todos.get(i);
            int age = t.ageDays(now);
            int color = 0;
            float size = 1f;
            if (aging && age >= 1) {
                size = 1f + 0.08f * Math.min(age, 6);                                   // fino a +48%
                color = Looks.blend(baseColor, Looks.AGING_RED, Math.min(age, 7) / 7f * 0.85f); // rosso in una settimana
            }
            line(sb, "• " + t.text, color, size);
            if (days && age >= 1) {
                int st = sb.length();
                sb.append(" ").append(Days.shortLabel(age));
                if (color != 0) sb.setSpan(new ForegroundColorSpan(color), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new RelativeSizeSpan(0.7f), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        if (todos.size() > shown) line(sb, "+ altre " + (todos.size() - shown), 0, 0.75f);
    }

    /** Testo per il riquadro centrale della modalità super aggressiva. */
    /** Durante la concentrazione: la voce scelta e il conto alla rovescia (più i reminder, sempre visibili). */
    static CharSequence buildFocusText(Store s, List<Store.Reminder> active, long now, boolean caught) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (caught) line(sb, "Sei in concentrazione!", 0, 1f);
        String what = s.focusText();
        line(sb, "🎯 " + (what.isEmpty() ? "Concentrazione" : what), 0, 1f);
        line(sb, "⏱ " + countdown(s.focusUntil() - now) + " alla fine", 0, 0.75f);
        int remColor = Looks.complementary(s.textColor());
        for (Store.Reminder r : active) line(sb, "⏰ " + r.text, remColor, 1f);
        return sb;
    }

    static CharSequence buildFocusChaosText(Store s, List<Store.Reminder> active, long now) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        line(sb, "🚨 SEI IN CONCENTRAZIONE 🚨", 0xFFFF5252, 1.1f);
        String what = s.focusText();
        line(sb, "🎯 " + (what.isEmpty() ? "Torna a quello che stavi facendo" : what), 0, 1f);
        line(sb, "⏱ " + countdown(s.focusUntil() - now) + " alla fine", 0xFFFFFFFF, 0.85f);
        int remColor = Looks.complementary(0xFFFFD600);
        for (Store.Reminder r : active) line(sb, "⏰ " + r.text, remColor, 1f);
        return sb;
    }

    private static String countdown(long ms) {
        long secs = Math.max(0, (ms + 999) / 1000);
        return String.format(Locale.ITALY, "%d:%02d", secs / 60, secs % 60);
    }

    static CharSequence buildChaosText(Store s, List<Store.Todo> todos, List<Store.Reminder> active) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        line(sb, "🚨 NON DOVRESTI ESSERE QUI 🚨", 0xFFFF5252, 1.1f);
        line(sb, "Hai da fare:", 0xFFFFFFFF, 0.85f);
        int remColor = Looks.complementary(0xFFFFD600);
        for (Store.Reminder r : active) line(sb, "⏰ " + r.text, remColor, 1f);
        appendTodos(sb, s, todos, System.currentTimeMillis(), 0xFFFFD600);
        return sb;
    }

    private static void line(SpannableStringBuilder sb, String text, int color, float relSize) {
        if (sb.length() > 0) sb.append('\n');
        int start = sb.length();
        sb.append(text);
        if (color != 0) sb.setSpan(new ForegroundColorSpan(color), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (relSize != 1f) sb.setSpan(new RelativeSizeSpan(relSize), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Applica colore, font e contorno scelti. Usato anche dall'anteprima. */
    static void applyStyle(OutlineTextView v, Store s) {
        v.setFont(Looks.font(s.font()));
        v.setOutline(s.outlineOn(), s.outlineColor(), Looks.OUTLINE_WIDTHS[s.outlineWidthIndex()]);
        v.setFillColor(s.textColor());
    }

    // =====================================================================
    // Lista (normale o aggressiva)
    // =====================================================================

    private void render(Store s, List<Store.Todo> todos, List<Store.Reminder> active, long now,
                        boolean aggressive, long graceLeftMs, long wastedLineMs, CharSequence override) {
        CharSequence text = override != null ? override
                : buildText(s, todos, active, now, aggressive, graceLeftMs, wastedLineMs);
        int pos = aggressive ? Store.POS_CENTER : s.position();
        int base = s.textSizeSp();
        float sizeSp = aggressive ? Math.max(base, Math.min(base * 1.5f, 64f)) : base;
        float edge = s.edgeFraction();
        int newMotion = aggressive ? Store.MOTION_FIXED : s.motion();
        boolean newAbsolute = newMotion == Store.MOTION_BOUNCE || newMotion == Store.MOTION_FADE_JUMP;
        boolean touchable = newMotion != Store.MOTION_FIXED && s.holdToStop();

        String key = text + "|" + sizeSp + "|" + pos + "|" + edge + "|" + newMotion + "|" + s.motionSpeed()
                + "|" + touchable + "|" + s.dvdColors() + "|" + s.textColor() + "|" + s.font()
                + "|" + s.outlineOn() + "|" + s.outlineColor() + "|" + s.outlineWidthIndex()
                + "|" + s.agingLook() + "|" + s.showDays();
        if (attached && key.equals(lastRenderKey)) {
            ensureAnimLoop();
            return;
        }

        DisplayMetrics dm = getResources().getDisplayMetrics();
        float density = dm.density;
        boolean motionChanged = newMotion != motion;
        boolean keepDvdColor = newMotion == Store.MOTION_BOUNCE && s.dvdColors() && !motionChanged && attached;
        int dvdColor = view.getFillColor();

        view.setText(text);
        view.setTextSizePx(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, dm));
        int maxW = (int) (dm.widthPixels * (aggressive ? 0.9f : newAbsolute ? 0.7f : 0.75f));
        view.setMaxWidthPx(maxW);
        view.setAlignment(newAbsolute ? Layout.Alignment.ALIGN_CENTER : alignmentFor(pos));
        applyStyle(view, s);
        if (keepDvdColor) view.setFillColor(dvdColor);

        if (motionChanged) {
            motion = newMotion;
            posReady = false;
            fadePhase = FADE_VISIBLE;
            phaseStart = SystemClock.uptimeMillis();
            view.setAlpha(1f);
        }
        absolutePos = newAbsolute;
        wantTouchable = touchable;
        dvdColors = s.dvdColors();
        if (s.motionSpeed() != speed && posReady) {
            // velocità cambiata mentre rimbalza: stessa direzione, nuovo passo
            float f = BOUNCE_DP_PER_S[s.motionSpeed()] / BOUNCE_DP_PER_S[speed];
            vx *= f;
            vy *= f;
        }
        speed = s.motionSpeed();

        if (absolutePos) {
            // Posizione libera: angolo in alto a sinistra + coordinate calcolate da noi
            updateArea();
            view.measure(View.MeasureSpec.makeMeasureSpec(maxW, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            if (!posReady) initFreePosition(view.getMeasuredWidth(), view.getMeasuredHeight());
            clampPosition(view.getMeasuredWidth(), view.getMeasuredHeight());
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = Math.round(fx);
            lp.y = Math.round(fy);
            if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
        } else {
            lp.gravity = gravityFor(pos);
            lp.x = Store.col(pos) == 1 ? 0 : (int) (8 * density);
            int fromEdge = (int) (dm.heightPixels * edge);
            switch (Store.row(pos)) {
                case 0:
                    lp.y = Math.max(statusBarHeight() + (int) (4 * density), fromEdge);
                    break;
                case 2:
                    lp.y = Math.max((int) (72 * density), fromEdge); // mai sotto la barra di navigazione
                    break;
                default:
                    lp.y = 0;
            }
            if (Build.VERSION.SDK_INT >= 30) {
                // Come il comportamento predefinito con FLAG_LAYOUT_IN_SCREEN: si evita solo la barra di navigazione
                lp.setFitInsetsTypes(WindowInsets.Type.navigationBars() | WindowInsets.Type.captionBar());
            }
        }
        boolean hiddenPhase = motion != Store.MOTION_FIXED && motion != Store.MOTION_BOUNCE
                && (fadePhase == FADE_HIDDEN);
        lp.flags = listFlags(touchable && !hiddenPhase, absolutePos);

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
            return;
        }
        if (motion == Store.MOTION_FIXED) {
            stopAnimLoop();
            view.setAlpha(1f);
        } else {
            ensureAnimLoop();
        }
    }

    private static int listFlags(boolean touchable, boolean absolute) {
        int f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        // Toccabile solo per "tieni premuto per fermarla"; i tocchi fuori dal testo passano comunque all'app sotto.
        f |= touchable ? WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL : WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if (absolute && Build.VERSION.SDK_INT < 30) f |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        return f;
    }

    private static int gravityFor(int pos) {
        int v;
        switch (Store.row(pos)) {
            case 0: v = Gravity.TOP; break;
            case 2: v = Gravity.BOTTOM; break;
            default: v = Gravity.CENTER_VERTICAL;
        }
        int h;
        switch (Store.col(pos)) {
            case 0: h = Gravity.START; break;
            case 2: h = Gravity.END; break;
            default: h = Gravity.CENTER_HORIZONTAL;
        }
        return v | h;
    }

    static Layout.Alignment alignmentFor(int pos) {
        switch (Store.col(pos)) {
            case 1: return Layout.Alignment.ALIGN_CENTER;
            case 2: return Layout.Alignment.ALIGN_OPPOSITE;
            default: return Layout.Alignment.ALIGN_NORMAL;
        }
    }

    private int statusBarHeight() {
        @SuppressWarnings({"DiscouragedApi", "InternalInsetResource"})
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : (int) (24 * getResources().getDisplayMetrics().density);
    }

    private int navBarHeight() {
        @SuppressWarnings({"DiscouragedApi", "InternalInsetResource"})
        int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : (int) (48 * getResources().getDisplayMetrics().density);
    }

    // =====================================================================
    // Movimento: rimbalzo "alla DVD" e dissolvenza
    // =====================================================================

    /** L'area dello schermo in cui il testo può muoversi (senza barre di sistema e notch). */
    @SuppressWarnings("deprecation")
    private void updateArea() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                WindowMetrics m = wm.getCurrentWindowMetrics();
                Rect b = m.getBounds();
                Insets in = m.getWindowInsets().getInsetsIgnoringVisibility(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                area.set(in.left, in.top, b.width() - in.right, b.height() - in.bottom);
                if (area.width() > 0 && area.height() > 0) return;
            } catch (Exception ignored) {
            }
        }
        DisplayMetrics real = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(real);
        area.set(0, statusBarHeight(), real.widthPixels, real.heightPixels - navBarHeight());
    }

    private void initFreePosition(int w, int h) {
        fx = area.left + (area.width() - w) / 2f;
        fy = area.top + (area.height() - h) / 3f;
        float v = BOUNCE_DP_PER_S[speed] * getResources().getDisplayMetrics().density * 0.7071f;
        vx = rnd.nextBoolean() ? v : -v;
        vy = rnd.nextBoolean() ? v : -v;
        if (motion == Store.MOTION_FADE_JUMP) randomPosition(w, h);
        posReady = true;
    }

    private void randomPosition(int w, int h) {
        float m = 4 * getResources().getDisplayMetrics().density;
        fx = area.left + m + rnd.nextFloat() * Math.max(0, area.width() - 2 * m - w);
        fy = area.top + m + rnd.nextFloat() * Math.max(0, area.height() - 2 * m - h);
    }

    /** Tiene il testo dentro l'area. Restituisce true se ha toccato un bordo (= rimbalzo). */
    private boolean clampPosition(int w, int h) {
        float m = 4 * getResources().getDisplayMetrics().density;
        float minX = area.left + m, maxX = area.right - m - w;
        float minY = area.top + m, maxY = area.bottom - m - h;
        if (maxX < minX) minX = maxX = area.left + (area.width() - w) / 2f;
        if (maxY < minY) minY = maxY = area.top + (area.height() - h) / 2f;
        boolean bounced = false;
        if (fx < minX) { fx = minX; vx = Math.abs(vx); bounced = true; }
        if (fx > maxX) { fx = maxX; vx = -Math.abs(vx); bounced = true; }
        if (fy < minY) { fy = minY; vy = Math.abs(vy); bounced = true; }
        if (fy > maxY) { fy = maxY; vy = -Math.abs(vy); bounced = true; }
        return bounced;
    }

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!animRunning) return;
            stepMotion();
            if (animRunning) handler.postDelayed(this, motion == Store.MOTION_BOUNCE ? 33 : 40);
        }
    };

    private void ensureAnimLoop() {
        if (motion == Store.MOTION_FIXED || !attached || !screenOn || animRunning) return;
        animRunning = true;
        lastFrameAt = SystemClock.uptimeMillis();
        handler.post(frame);
    }

    private void stopAnimLoop() {
        animRunning = false;
        handler.removeCallbacks(frame);
    }

    private void stepMotion() {
        if (!attached) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - lastFrameAt) / 1000f);
        lastFrameAt = now;
        boolean frozen = held || now < frozenUntil;
        int w = view.getWidth() > 0 ? view.getWidth() : view.getMeasuredWidth();
        int h = view.getHeight() > 0 ? view.getHeight() : view.getMeasuredHeight();

        if (motion == Store.MOTION_BOUNCE) {
            if (!frozen) {
                fx += vx * dt;
                fy += vy * dt;
            }
            boolean bounced = clampPosition(w, h);
            if (bounced && !frozen && dvdColors) view.setFillColor(Looks.nextDvdColor(view.getFillColor(), rnd));
            moveWindow();
            return;
        }

        // Dissolvenza
        long[] t = FADE_MS[speed];
        long age = now - phaseStart;
        float alpha;
        if (frozen) {
            // tenuto premuto: resta ben visibile
            fadePhase = FADE_VISIBLE;
            phaseStart = now;
            alpha = 1f;
        } else {
            switch (fadePhase) {
                case FADE_OUT:
                    alpha = 1f - Math.min(1f, age / (float) t[1]);
                    if (age >= t[1]) nextPhase(FADE_HIDDEN, now);
                    break;
                case FADE_HIDDEN:
                    alpha = 0f;
                    if (age >= t[2]) {
                        if (motion == Store.MOTION_FADE_JUMP) {
                            randomPosition(w, h);
                            moveWindow();
                        }
                        nextPhase(FADE_IN, now);
                    }
                    break;
                case FADE_IN:
                    alpha = Math.min(1f, age / (float) t[1]);
                    if (age >= t[1]) nextPhase(FADE_VISIBLE, now);
                    break;
                case FADE_VISIBLE:
                default:
                    alpha = 1f;
                    if (age >= t[0]) nextPhase(FADE_OUT, now);
            }
        }
        view.setAlpha(alpha);
    }

    private void nextPhase(int phase, long now) {
        fadePhase = phase;
        phaseStart = now;
        // Quando è invisibile non deve intercettare tocchi
        boolean touch = wantTouchable && phase != FADE_HIDDEN;
        int flags = listFlags(touch, absolutePos);
        if (flags != lp.flags) {
            lp.flags = flags;
            try {
                wm.updateViewLayout(view, lp);
            } catch (Exception ignored) {
            }
        }
    }

    private void moveWindow() {
        int x = Math.round(fx), y = Math.round(fy);
        if (x == lp.x && y == lp.y) return;
        lp.x = x;
        lp.y = y;
        try {
            wm.updateViewLayout(view, lp);
        } catch (Exception ignored) {
        }
    }

    // =====================================================================
    // "Sei sicuro?"
    // =====================================================================

    private void showAsk(Store s, String pkg, List<Store.Todo> todos, List<Store.Reminder> active,
                         long leftMs, long wasted) {
        if (ask == null) {
            ask = new AskView(this, new AskView.Listener() {
                @Override
                public void onNo() {
                    Store.get(OverlayService.this).addResisted();
                    declinedPkg = askPkg;
                    declinedUntil = SystemClock.elapsedRealtime() + 4000;
                    hideAsk();
                    goHome();
                }

                @Override
                public void onYes() {
                    askConfirmedPkg = askPkg;
                    awaySince = 0;
                    lastTickCounting = false;
                    hideAsk();
                    handler.removeCallbacks(tick);
                    handler.post(tick);
                }
            });
            askLp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            askLp.setTitle("SulPezzoAsk");
            if (Build.VERSION.SDK_INT >= 28) {
                askLp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            if (Build.VERSION.SDK_INT >= 30) askLp.setFitInsetsTypes(0);
        }
        String stats = askStats(s, leftMs, wasted);
        if (askAttached && pkg.equals(askPkg)) {
            ask.setStats(stats);
            return;
        }
        askPkg = pkg;
        ask.ask(appLabel(pkg), askItems(todos, active), stats);
        if (!askAttached) {
            try {
                wm.addView(ask, askLp);
                askAttached = true;
                askFocus = Siren.pauseOthers(this); // video e musica dell'app sotto si fermano
            } catch (Exception e) {
                askAttached = false;
            }
        }
    }

    private void hideAsk() {
        if (!askAttached) return;
        ask.stop();
        try {
            wm.removeView(ask);
        } catch (Exception ignored) {
        }
        askAttached = false;
        Siren.releaseFocus(this, askFocus);
        askFocus = null;
    }

    private static CharSequence askItems(List<Store.Todo> todos, List<Store.Reminder> active) {
        StringBuilder sb = new StringBuilder();
        int max = 4, n = 0;
        for (Store.Reminder r : active) {
            if (n++ >= max) break;
            if (sb.length() > 0) sb.append('\n');
            sb.append("⏰ ").append(r.text);
        }
        for (Store.Todo t : todos) {
            if (n++ >= max) break;
            if (sb.length() > 0) sb.append('\n');
            sb.append("• ").append(t.text);
        }
        int total = todos.size() + active.size();
        if (total > max) sb.append("\n+ altre ").append(total - max);
        return sb;
    }

    private static String askStats(Store s, long leftMs, long wasted) {
        StringBuilder sb = new StringBuilder();
        if (wasted >= 60_000) sb.append("Oggi hai già perso ").append(WastedTime.format(wasted)).append(" nelle app che distraggono.");
        if (leftMs > 0) {
            long secs = (leftMs + 999) / 1000;
            if (sb.length() > 0) sb.append('\n');
            sb.append(String.format(Locale.ITALY, "Se entri hai %d:%02d, poi scatta la modalità aggressiva.", secs / 60, secs % 60));
        }
        int resisted = s.resistedToday();
        if (resisted > 0) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(resisted == 1 ? "Oggi hai già resistito 1 volta." : "Oggi hai già resistito " + resisted + " volte.");
        }
        return sb.toString();
    }

    private String appLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return "quest'app";
        }
    }

    private void goHome() {
        try {
            startActivity(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {
        }
    }

    // =====================================================================
    // Modalità super aggressiva
    // =====================================================================

    private void showChaos(Store s, CharSequence text, long wasted) {
        removeOverlay();
        if (chaos == null) {
            chaos = new ChaosView(this);
            chaosLp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    // Niente FLAG_NOT_TOUCHABLE: i tocchi li prende tutti lei, l'app sotto resta inutilizzabile.
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            chaosLp.setTitle("SulPezzoChaos");
            if (Build.VERSION.SDK_INT >= 28) {
                chaosLp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            if (Build.VERSION.SDK_INT >= 30) chaosLp.setFitInsetsTypes(0);
        }
        chaos.setList(text);
        chaos.setWastedToday(wasted);
        if (!chaosAttached) {
            try {
                wm.addView(chaos, chaosLp);
                chaosAttached = true;
                chaos.restart();
                if (s.superSound()) siren.start(this);
            } catch (Exception e) {
                chaosAttached = false;
            }
        }
    }

    private void hideChaos() {
        siren.stop();
        if (!chaosAttached) return;
        chaos.halt();
        try {
            wm.removeView(chaos);
        } catch (Exception ignored) {
        }
        chaosAttached = false;
    }

    // =====================================================================

    private void removeOverlay() {
        stopAnimLoop();
        if (attached) {
            try {
                wm.removeView(view);
            } catch (Exception ignored) {
            }
            attached = false;
        }
        held = false;
        lastRenderKey = null;
    }

    private void shutdown() {
        handler.removeCallbacks(tick);
        hideAsk();
        hideChaos();
        removeOverlay();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    // ---------------------------------------------------------------------
    // Notifica fissa
    // ---------------------------------------------------------------------

    private void updateNotification(Store s, long now) {
        String title = notificationTitle(s, now);
        if (title.equals(lastNotifKey)) return;
        lastNotifKey = title;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification(s, now));
    }

    private static String hhmm(long t) {
        return DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(t));
    }

    private String notificationTitle(Store s, long now) {
        int count = s.todos().size();
        int rem = s.activeReminders().size();
        String remPart = rem == 0 ? "" : rem == 1 ? " · 1 reminder" : " · " + rem + " reminder";
        if (s.isFocusing(now)) return "🎯 Concentrazione fino alle " + hhmm(s.focusUntil()) + remPart;
        if (!s.isEnabled()) return "Lista spenta" + remPart;
        if (s.isPaused(now)) return "In pausa fino alle " + hhmm(s.pauseUntil()) + remPart;
        if (s.inFreeHours(now)) {
            long until = FreeHours.freeUntil(now, s.freeHours());
            return (until > 0 ? "Ore libere fino alle " + hhmm(until) : "Ore libere") + remPart;
        }
        return (count == 1 ? "Hai 1 cosa da fare" : "Hai " + count + " cose da fare") + remPart;
    }

    private Notification buildNotification(Store s, long now) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder b = new Notification.Builder(this, App.CH_OVERLAY)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(notificationTitle(s, now))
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
        lastRenderKey = null; // rotazione: ricalcola larghezza, area e posizione
        handler.post(this::evaluate);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        hideAsk();
        hideChaos();
        removeOverlay();
        try {
            unregisterReceiver(screenReceiver);
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

}
