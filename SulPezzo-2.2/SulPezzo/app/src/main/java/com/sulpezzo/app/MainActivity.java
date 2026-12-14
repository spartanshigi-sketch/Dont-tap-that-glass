package com.sulpezzo.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ToggleButton;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * L'app: quattro schede in basso (Lista, Focus, Reminder, Impostazioni).
 * Le impostazioni sono divise in pagine, con "indietro" per tornare all'elenco.
 */
public class MainActivity extends Activity {

    static final String EXTRA_REACTIVATE = "com.sulpezzo.app.REACTIVATE";
    private static final int REQ_NOTIF = 1;

    private static final int TAB_LIST = 0, TAB_FOCUS = 1, TAB_REMINDERS = 2, TAB_SETTINGS = 3;
    private static final String[] TAB_LABELS = {"Lista", "Focus", "Reminder", "Impostazioni"};
    private static final int[] TAB_ICONS = {
            R.drawable.ic_nav_list, R.drawable.ic_nav_focus, R.drawable.ic_nav_bell, R.drawable.ic_nav_settings};

    /** Tipi di card. */
    private static final int CARD = 0, CARD_ACCENT = 1, CARD_WARN = 0x33FFB300;

    /** true mentre l'app è sullo schermo: serve all'overlay per nascondersi se l'app è tra le escluse. */
    private static volatile boolean visible;

    static boolean isVisible() {
        return visible;
    }

    private Store store;
    private ScrollView scroll;
    private LinearLayout page;
    private LinearLayout navBar;
    private final View[] navPills = new View[4];
    private final ImageView[] navIcons = new ImageView[4];
    private final TextView[] navLabels = new TextView[4];
    private int tab = TAB_LIST;
    /** Pagina delle impostazioni aperta (null = elenco delle categorie). */
    private String settingsPage;

    private TextView statusView;
    private LinearLayout permsBox;
    private LinearLayout listBox;
    private LinearLayout restBox;
    private LinearLayout addRow;
    private EditText input;
    /** Tempo perso oggi, calcolato a ogni aggiornamento della schermata (-1 = non disponibile). */
    private long wastedTodayMs = -1;

    // Focus
    /** Voce scelta per la prossima sessione: -1 = la prima della lista, 0 = niente in particolare. */
    private long focusPickId = -1;
    private int focusPickMinutes;
    private FocusRing ring;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private String lastPeriodicKey;
    private final Runnable periodic = new Runnable() {
        @Override
        public void run() {
            String key = periodicKey();
            if (!key.equals(lastPeriodicKey)) refreshAll();
            else if (statusView != null) statusView.setText(statusText());
            handler.postDelayed(this, 10_000);
        }
    };

    private final Runnable focusTick = new Runnable() {
        @Override
        public void run() {
            if (tab != TAB_FOCUS) return;
            long now = System.currentTimeMillis();
            Focus.finishIfDue(MainActivity.this);
            if (!store.isFocusing(now)) {
                refreshAll();
                maybeAskFocusDone();
                return;
            }
            updateRing(now);
            handler.postDelayed(this, 1000);
        }
    };

    // =====================================================================
    // Ciclo di vita
    // =====================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = Store.get(this);
        if (savedInstanceState != null) {
            tab = savedInstanceState.getInt("tab", TAB_LIST);
            settingsPage = savedInstanceState.getString("settingsPage");
            focusPickId = savedInstanceState.getLong("focusPick", -1);
        }
        focusPickMinutes = store.focusMinutesChoice();

        LinearLayout root = vertical();
        root.setBackgroundColor(Ui.BG);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        page = vertical();
        page.setPadding(dp(20), dp(4), dp(20), dp(32));
        scroll.addView(page, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        navBar = buildNav();
        root.addView(navBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        buildAddRow();

        setContentView(root);
        setupEdgeToEdge(root);

        handleIntent(getIntent());
        maybeAskNotifications();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
        out.putString("settingsPage", settingsPage);
        out.putLong("focusPick", focusPickId);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        Focus.finishIfDue(this);
        refreshAll();
        OverlayService.sync(this);
        handler.removeCallbacks(periodic);
        handler.postDelayed(periodic, 10_000);
        maybeAskFocusDone();
    }

    @Override
    protected void onPause() {
        visible = false;
        handler.removeCallbacks(periodic);
        handler.removeCallbacks(focusTick);
        OverlayService.sync(this); // uscendo dall'app la lista ricompare subito
        super.onPause();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (tab == TAB_SETTINGS && settingsPage != null) {
            openSettingsPage(null);
        } else if (tab != TAB_LIST) {
            selectTab(TAB_LIST);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        refreshAll();
    }

    private void handleIntent(Intent intent) {
        if (intent != null && intent.getBooleanExtra(EXTRA_REACTIVATE, false)) {
            intent.removeExtra(EXTRA_REACTIVATE);
            enableList();
            toast("Lista riaccesa. Al lavoro!");
        }
    }

    private void maybeAskNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !store.askedNotifications()
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            store.setAskedNotifications();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
        }
    }

    private void setupEdgeToEdge(View root) {
        if (Build.VERSION.SDK_INT < 30) return;
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowInsetsController ic = getWindow().getInsetsController();
        if (ic != null) {
            // icone chiare: lo sfondo è sempre scuro
            ic.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsets.Type.ime());
            boolean keyboard = ime.bottom > bars.bottom;
            scroll.setPadding(bars.left, bars.top, bars.right, 0);
            // con la tastiera aperta la barra delle schede si nasconde
            navBar.setVisibility(keyboard ? View.GONE : View.VISIBLE);
            navBar.setPadding(bars.left, 0, bars.right, bars.bottom);
            v.setPadding(0, 0, 0, keyboard ? ime.bottom : 0);
            return WindowInsets.CONSUMED;
        });
    }

    // =====================================================================
    // Schede e pagine
    // =====================================================================

    private LinearLayout buildNav() {
        LinearLayout bar = vertical();
        bar.setBackgroundColor(Ui.SURFACE);
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        bar.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        LinearLayout row = hrow();
        row.setPadding(0, dp(8), 0, dp(10));
        for (int i = 0; i < TAB_LABELS.length; i++) {
            final int idx = i;
            LinearLayout item = vertical();
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setBackground(Ui.ripple(null));
            item.setContentDescription(TAB_LABELS[i]);
            FrameLayout pill = new FrameLayout(this);
            ImageView icon = new ImageView(this);
            icon.setImageResource(TAB_ICONS[i]);
            pill.addView(icon, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
            item.addView(pill, new LinearLayout.LayoutParams(dp(60), dp(32)));
            TextView label = text(TAB_LABELS[i], 12, false);
            label.setPadding(0, dp(4), 0, 0);
            item.addView(label);
            item.setOnClickListener(v -> selectTab(idx));
            row.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            navPills[i] = pill;
            navIcons[i] = icon;
            navLabels[i] = label;
        }
        bar.addView(row);
        return bar;
    }

    private void updateNav() {
        for (int i = 0; i < navPills.length; i++) {
            boolean sel = i == tab;
            navPills[i].setBackground(sel ? Ui.round(Ui.alpha(Ui.ACCENT, 0x33), dp(16)) : null);
            navIcons[i].setImageTintList(ColorStateList.valueOf(sel ? Ui.ACCENT : Ui.MUTED));
            navLabels[i].setTextColor(sel ? Ui.TEXT : Ui.MUTED);
            navLabels[i].setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private void selectTab(int t) {
        if (t == tab) {
            if (t == TAB_SETTINGS && settingsPage != null) openSettingsPage(null);
            else scroll.smoothScrollTo(0, 0);
            return;
        }
        tab = t;
        settingsPage = null;
        refreshAll();
        scroll.post(() -> scroll.scrollTo(0, 0));
    }

    private void openSettingsPage(String key) {
        settingsPage = key;
        refreshAll();
        scroll.post(() -> scroll.scrollTo(0, 0));
    }

    /** Cambia quando qualcosa che si vede nella schermata cambia da solo col tempo. */
    private String periodicKey() {
        long now = System.currentTimeMillis();
        return store.isPaused(now) + "|" + store.inFreeHours(now) + "|" + store.activeReminders().size()
                + "|" + store.nextReminderAt() + "|" + (store.budgetUsedMs(now) / 10_000) + "|" + store.isFocusing(now);
    }

    private void refreshAll() {
        lastPeriodicKey = periodicKey();
        int y = scroll.getScrollY();
        page.removeAllViews();
        statusView = null;
        ring = null;
        switch (tab) {
            case TAB_FOCUS:
                buildFocusPage();
                break;
            case TAB_REMINDERS:
                buildRemindersPage();
                break;
            case TAB_SETTINGS:
                buildSettingsPage();
                break;
            default:
                buildListPage();
        }
        updateNav();
        scroll.post(() -> scroll.scrollTo(0, y));
        handler.removeCallbacks(focusTick);
        if (tab == TAB_FOCUS && store.isFocusing(System.currentTimeMillis())) handler.postDelayed(focusTick, 1000);
    }

    private View header(String title, String sub) {
        LinearLayout h = vertical();
        h.setPadding(dp(2), dp(20), 0, dp(16));
        TextView t = text(title, 30, true);
        t.setLetterSpacing(-0.01f);
        h.addView(t);
        if (sub != null) {
            TextView s = text(sub, 15, false);
            s.setTextColor(Ui.MUTED);
            s.setPadding(0, dp(2), 0, 0);
            h.addView(s);
        }
        return h;
    }

    private static String todayLabel() {
        String s = new SimpleDateFormat("EEEE d MMMM", Locale.ITALY).format(new Date());
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ---- Lista ----

    private void buildListPage() {
        page.addView(header(getString(R.string.app_name), todayLabel()));
        page.addView(statusCard());
        permsBox = vertical();
        page.addView(permsBox);
        buildPerms();
        View step = stepPrompt();
        if (step != null) page.addView(step);
        detach(addRow);
        page.addView(addRow);
        listBox = vertical();
        page.addView(listBox);
        buildList();
    }

    private int statusColor(long now) {
        if (!Perms.canDrawOverlays(this)) return Ui.RED;
        if (store.isFocusing(now)) return Ui.ACCENT;
        if (!store.isEnabled()) return Ui.MUTED;
        if (store.isPaused(now) || store.inFreeHours(now)) return Ui.AMBER;
        if (store.todos().isEmpty() && store.activeReminders().isEmpty()) return Ui.MUTED;
        return Ui.GREEN;
    }

    private View statusCard() {
        long now = System.currentTimeMillis();
        LinearLayout c = card(CARD);
        LinearLayout top = hrow();
        top.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        dot.setBackground(Ui.circle(statusColor(now), 0, 0));
        top.addView(dot, new LinearLayout.LayoutParams(dp(10), dp(10)));
        statusView = text(statusText(), 15, false);
        statusView.setPadding(dp(12), 0, 0, 0);
        top.addView(statusView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.addView(top);
        if (store.ownAppExcluded() && OverlayService.shouldRun(this, store)) {
            TextView n = hint("Esci dall'app per vedere la lista sullo schermo.");
            n.setPadding(dp(22), dp(4), 0, 0);
            c.addView(n);
        }
        LinearLayout chips = hrow();
        chips.setPadding(0, dp(12), 0, 0);
        if (store.isFocusing(now)) {
            chips.addView(chip("🎯 Focus in corso", true, v -> selectTab(TAB_FOCUS)));
        } else if (store.isEnabled()) {
            if (store.isPaused(now)) {
                chips.addView(chip("Riprendi ora", true, v -> {
                    store.endPause();
                    changed();
                }));
            } else {
                int left = store.pausesLeftToday();
                TextView p = chip(left > 0 ? "Pausa " + Store.PAUSE_MINUTES + " min · " + left : "Pause finite", false, v -> {
                    if (store.startPause()) {
                        toast("Pausa fino alle " + hhmm(store.pauseUntil()));
                        changed();
                    }
                });
                p.setEnabled(left > 0);
                p.setAlpha(left > 0 ? 1f : 0.4f);
                chips.addView(p);
            }
            chips.addView(chip("Spegni…", false, v -> showReminderChooser(false)));
        } else {
            chips.addView(chip("Riaccendi", true, v -> {
                enableList();
                toast("Lista riaccesa.");
            }));
            chips.addView(chip("Promemoria…", false, v -> showReminderChooser(true)));
        }
        c.addView(chips);
        return c;
    }

    private String statusText() {
        long now = System.currentTimeMillis();
        int n = store.todos().size();
        int rem = store.activeReminders().size();
        String remPart = rem == 0 ? "" : rem == 1 ? " + 1 reminder." : " + " + rem + " reminder.";
        if (!Perms.canDrawOverlays(this)) return "Manca il permesso per mostrare la lista sopra le altre app.";
        if (store.isFocusing(now)) return "Concentrazione fino alle " + hhmm(store.focusUntil()) + "." + remPart;
        if (!store.isEnabled()) {
            long at = store.reminderAt();
            return "Lista spenta." + (at > 0 ? " Prossimo promemoria " + formatWhen(at) + "." : "") + remPart;
        }
        if (n == 0) return rem == 0 ? "Nessuna voce: lo schermo è libero." : "Sullo schermo: solo i reminder.";
        if (store.isPaused(now)) return "In pausa fino alle " + hhmm(store.pauseUntil()) + "." + remPart;
        if (store.inFreeHours(now)) {
            long until = FreeHours.freeUntil(now, store.freeHours());
            return (until > 0 ? "Ore libere fino alle " + hhmm(until) : "Ore libere") + ": la lista è nascosta." + remPart;
        }
        return (n == 1 ? "Sullo schermo: 1 cosa da fare." : "Sullo schermo: " + n + " cose da fare.") + remPart;
    }

    private void buildAddRow() {
        addRow = hrow();
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        addRow.setPadding(0, dp(4), 0, dp(4));
        input = field(new EditText(this), "Cosa devi fare?");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        input.setOnEditorActionListener((v, actionId, event) -> {
            addFromInput();
            return true;
        });
        addRow.addView(input, new LinearLayout.LayoutParams(0, dp(52), 1f));
        TextView plus = text("+", 26, true);
        plus.setTextColor(Ui.ON_ACCENT);
        plus.setGravity(Gravity.CENTER);
        plus.setBackground(Ui.ripple(Ui.round(Ui.ACCENT, dp(16))));
        plus.setContentDescription("Aggiungi");
        plus.setOnClickListener(v -> addFromInput());
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(52), dp(52));
        plp.leftMargin = dp(10);
        addRow.addView(plus, plp);
    }

    // ---- Permessi mancanti ----

    private boolean needsUsageAccess() {
        if (store.aggressive() || store.showWasted()) return true;
        for (String pkg : store.excludedApps()) if (!pkg.equals(getPackageName())) return true;
        return false;
    }

    private void buildPerms() {
        permsBox.removeAllViews();
        if (!Perms.canDrawOverlays(this)) {
            permsBox.addView(permCard("Mostra sopra le altre app",
                    "Indispensabile: senza questo permesso la lista non può comparire sullo schermo. "
                            + "Nella schermata che si apre attiva «Sul Pezzo».",
                    "Concedi", v -> openSettings(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())), null)));
        }
        if (!Perms.notificationsEnabled(this)) {
            permsBox.addView(permCard("Notifiche",
                    "Servono per i reminder e per ricordarti di riaccendere la lista quando la spegni.",
                    "Attiva", v -> askNotifications()));
        }
        if (needsUsageAccess() && !Perms.hasUsageAccess(this)) {
            permsBox.addView(permCard("Accesso ai dati di utilizzo",
                    "Serve a capire quale app stai usando: per la modalità aggressiva, le app escluse e il tempo perso. "
                            + "Cerca «Sul Pezzo» nella lista e attivalo.",
                    "Apri impostazioni", v -> openSettings(
                            new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + getPackageName())),
                            new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))));
        }
        if (Build.VERSION.SDK_INT >= 31 && !store.reminders().isEmpty()) {
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (am != null && !am.canScheduleExactAlarms()) {
                permsBox.addView(permCard("Sveglie e promemoria",
                        "Senza questo permesso i reminder possono arrivare con qualche minuto di ritardo.",
                        "Consenti", v -> openSettings(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + getPackageName())), null)));
            }
        }
        if (!Perms.ignoresBatteryOptimizations(this)) {
            permsBox.addView(permCard("Batteria",
                    "Evita che il telefono chiuda l'app per risparmiare batteria "
                            + "(succede spesso su Xiaomi, Huawei, Oppo e Samsung).",
                    "Escludi dall'ottimizzazione", v -> openSettings(
                            new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:" + getPackageName())),
                            new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))));
        }
    }

    private void askNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && (!store.askedNotifications() || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            store.setAskedNotifications();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return;
        }
        openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()), null);
    }

    private void openSettings(Intent primary, Intent fallback) {
        try {
            startActivity(primary);
        } catch (ActivityNotFoundException e) {
            if (fallback != null) {
                try {
                    startActivity(fallback);
                    return;
                } catch (ActivityNotFoundException ignored) {
                }
            }
            toast("Non riesco ad aprire le impostazioni: cercale a mano in Impostazioni › App › Sul Pezzo.");
        }
    }

    private View permCard(String title, String body, String action, View.OnClickListener onClick) {
        LinearLayout card = card(CARD_WARN);
        card.addView(text(title, 16, true));
        card.addView(hint(body));
        LinearLayout row = hrow();
        row.addView(chip(action, true, onClick));
        card.addView(row);
        return card;
    }

    // ---- Lista delle voci ----

    private void addFromInput() {
        String t = input.getText().toString().trim();
        if (t.isEmpty()) return;
        store.addTodo(t);
        input.setText("");
        changed();
    }

    /** Dopo ogni modifica: aggiorna la schermata e l'overlay. */
    private void changed() {
        refreshAll();
        OverlayService.sync(this);
    }

    private void buildList() {
        listBox.removeAllViews();
        List<Store.Todo> todos = store.todos();
        List<Store.Reminder> active = store.activeReminders();

        listBox.addView(section("Da fare · " + (todos.size() + active.size())));
        if (todos.isEmpty() && active.isEmpty()) {
            listBox.addView(emptyState("✨", "Niente in lista",
                    "Aggiungi qualcosa qui sopra: comparirà sullo schermo, sopra qualsiasi app, finché non la segni fatta."));
        } else {
            LinearLayout card = card(CARD);
            card.setPadding(0, dp(4), 0, dp(4));
            boolean first = true;
            for (Store.Reminder r : active) {
                if (!first) card.addView(divider(dp(54)));
                card.addView(activeReminderRow(r));
                first = false;
            }
            for (Store.Todo t : todos) {
                if (!first) card.addView(divider(dp(54)));
                card.addView(todoRow(t));
                first = false;
            }
            listBox.addView(card);
            TextView h = hint("Tocca una voce quando l'hai fatta · tienila premuta per le altre opzioni");
            h.setGravity(Gravity.CENTER);
            listBox.addView(h);
        }
        buildToday();
    }

    /** Il bilancio di oggi: sempre visibile nell'app. */
    private void buildToday() {
        long now = System.currentTimeMillis();
        listBox.addView(section("Oggi"));
        LinearLayout box = card(CARD);

        WastedTime.Result w = WastedTime.today(this, store.distractingApps());
        wastedTodayMs = w == null ? -1 : w.totalMs;
        int resisted = store.resistedToday();

        LinearLayout r1 = hrow();
        r1.addView(tile(String.valueOf(store.doneToday()), "Fatte"), tileParams(false));
        r1.addView(tile(w == null ? "—" : WastedTime.format(w.totalMs), "Tempo perso"), tileParams(true));
        box.addView(r1);
        LinearLayout r2 = hrow();
        r2.setPadding(0, dp(10), 0, 0);
        r2.addView(tile(WastedTime.format(store.focusMsToday()), "Focus"), tileParams(false));
        if (store.earnPerTodoMs() > 0) {
            r2.addView(tile(mmss(store.earnedLeftMs(now)), "Minuti guadagnati"), tileParams(true));
        } else {
            r2.addView(tile(String.valueOf(resisted), "Volte che hai resistito"), tileParams(true));
        }
        box.addView(r2);

        if (w == null) {
            TextView h = hint("Per il tempo perso serve l'accesso ai dati di utilizzo (Impostazioni › Permessi).");
            h.setPadding(0, dp(12), 0, 0);
            box.addView(h);
        } else if (!w.worstFirst().isEmpty()) {
            StringBuilder sb = new StringBuilder();
            List<String> worst = w.worstFirst();
            PackageManager pm = getPackageManager();
            for (int i = 0; i < Math.min(3, worst.size()); i++) {
                String pkg = worst.get(i);
                String name = pkg;
                try {
                    name = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
                } catch (Exception ignored) {
                }
                if (i > 0) sb.append("  ·  ");
                sb.append(name).append(" ").append(WastedTime.format(w.perApp.get(pkg)));
            }
            TextView h = hint(sb.toString());
            h.setPadding(0, dp(12), 0, 0);
            box.addView(h);
        }
        if (resisted > 0 && store.earnPerTodoMs() > 0) {
            box.addView(hint(resisted == 1 ? "Hai resistito 1 volta ✋" : "Hai resistito " + resisted + " volte ✋"));
        }
        box.addView(divider(0));
        box.addView(switchRow("Tempo perso anche sullo schermo", store.showWasted(), on -> {
            store.setShowWasted(on);
            changed();
        }));
        listBox.addView(box);
    }

    private View tile(String value, String label) {
        LinearLayout t = vertical();
        t.setBackground(Ui.round(Ui.SURFACE2, dp(16)));
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        TextView v = text(value, 22, true);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(v);
        TextView l = text(label, 12, false);
        l.setTextColor(Ui.MUTED);
        t.addView(l);
        return t;
    }

    private LinearLayout.LayoutParams tileParams(boolean second) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (second) p.leftMargin = dp(10);
        return p;
    }

    /** "È qui da 4 giorni: qual è il primo passo?" */
    private View stepPrompt() {
        long now = System.currentTimeMillis();
        Store.Todo t = store.stepCandidate(now);
        if (t == null) return null;
        LinearLayout c = card(CARD_ACCENT);
        c.addView(text("«" + t.text + "» è qui da " + t.ageDays(now) + " giorni", 16, true));
        c.addView(hint("Forse è troppo grande o vaga. Qual è il primo passo da 5 minuti?"));
        EditText e = field(new EditText(this), "Es. aprire il file e scrivere il titolo");
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        ep.topMargin = dp(6);
        c.addView(e, ep);
        LinearLayout row = hrow();
        row.setGravity(Gravity.END);
        row.setPadding(0, dp(12), 0, 0);
        row.addView(chip("Non ora", false, v -> {
            store.snoozeStep(t.id);
            changed();
        }));
        row.addView(chip("Aggiungi in cima", true, v -> {
            String s = e.getText().toString().trim();
            if (s.isEmpty()) {
                toast("Scrivi il primo passo.");
                return;
            }
            store.addStep(t.text, s, t.id);
            toast("Primo passo in cima alla lista.");
            changed();
        }));
        c.addView(row);
        return c;
    }

    private LinearLayout clickableRow() {
        LinearLayout row = hrow();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setBackground(Ui.ripple(null));
        return row;
    }

    private View todoRow(Store.Todo t) {
        LinearLayout row = clickableRow();
        int age = t.ageDays(System.currentTimeMillis());
        boolean old = age >= Store.STEP_AFTER_DAYS;
        View circle = new View(this);
        circle.setBackground(Ui.circle(0, dp(2), old ? Ui.RED : Ui.MUTED));
        row.addView(circle, new LinearLayout.LayoutParams(dp(22), dp(22)));
        LinearLayout col = vertical();
        col.setPadding(dp(16), 0, 0, 0);
        col.addView(text(t.text, 16, false));
        String sub = t.isStep() ? "Primo passo di «" + t.stepOf + "»" : "";
        if (age >= 1) sub += (sub.isEmpty() ? "" : " · ") + Days.longLabel(age);
        if (!sub.isEmpty()) {
            TextView st = text(sub, 13, false);
            st.setTextColor(old ? Ui.alpha(Ui.RED, 0xCC) : Ui.MUTED);
            st.setPadding(0, dp(2), 0, 0);
            col.addView(st);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setOnClickListener(v -> confirmDone(t));
        row.setOnLongClickListener(v -> {
            showTodoMenu(t);
            return true;
        });
        return row;
    }

    private View activeReminderRow(Store.Reminder r) {
        LinearLayout row = clickableRow();
        TextView icon = text("⏰", 17, false);
        icon.setGravity(Gravity.CENTER);
        row.addView(icon, new LinearLayout.LayoutParams(dp(22), ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout col = vertical();
        col.setPadding(dp(16), 0, 0, 0);
        TextView tv = text(r.text, 16, true);
        tv.setTextColor(Ui.ACCENT);
        col.addView(tv);
        TextView sub = text(r.isTakingOver(System.currentTimeMillis())
                ? "Reminder · adesso sullo schermo c'è solo lui" : "Reminder · resta finché non lo segni fatto", 13, false);
        sub.setTextColor(Ui.MUTED);
        sub.setPadding(0, dp(2), 0, 0);
        col.addView(sub);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Fatto?")
                .setMessage("«" + r.text + "»")
                .setPositiveButton("Sì, fatto ✓", (d, w) -> {
                    store.completeReminder(r.id);
                    UserReminders.cancelNotification(this, r.id);
                    UserReminders.scheduleNext(this);
                    toast("Ottimo! 💪");
                    changed();
                })
                .setNegativeButton("Non ancora", null)
                .show());
        row.setOnLongClickListener(v -> {
            showReminderMenu(r);
            return true;
        });
        return row;
    }

    private void confirmDone(Store.Todo t) {
        new AlertDialog.Builder(this)
                .setTitle("L'hai fatta davvero?")
                .setMessage("«" + t.text + "»")
                .setPositiveButton("Sì, fatta ✓", (d, w) -> doneTodo(t))
                .setNegativeButton("No, torno a farla", null)
                .show();
    }

    /** Segna fatta (già confermata). Se era un passo, chiede il prossimo. */
    private void doneTodo(Store.Todo t) {
        long earned = store.completeTodo(t.id);
        toast(earned > 0 ? "Ottimo! 💪 +" + (earned / 60_000) + " minuti guadagnati" : "Ottimo! 💪");
        changed();
        if (t.isStep()) nextStepDialog(t.stepOf);
    }

    private void nextStepDialog(String parentText) {
        Store.Todo parent = store.findByText(parentText);
        EditText e = field(new EditText(this), "Il prossimo passo");
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("E adesso?")
                .setMessage("Prossimo passo per «" + parentText + "»")
                .setView(padded(e))
                .setPositiveButton("Aggiungi", (d, w) -> {
                    String s = e.getText().toString().trim();
                    if (!s.isEmpty()) {
                        store.addStep(parentText, s, parent != null ? parent.id : 0);
                        changed();
                    }
                })
                .setNegativeButton("Per ora basta", null);
        if (parent != null) b.setNeutralButton("È finita tutta ✓", (d, w) -> doneTodo(parent));
        b.show();
    }

    private void askFirstStep(Store.Todo t) {
        EditText e = field(new EditText(this), "Il primo passo da 5 minuti");
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        new AlertDialog.Builder(this)
                .setTitle("Primo passo")
                .setMessage("Qual è la prima cosa piccola da fare per «" + t.text + "»? Va in cima alla lista.")
                .setView(padded(e))
                .setPositiveButton("Aggiungi", (d, w) -> {
                    String s = e.getText().toString().trim();
                    if (!s.isEmpty()) {
                        store.addStep(t.text, s, t.id);
                        changed();
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    private void showTodoMenu(Store.Todo t) {
        String[] items = {"Primo passo…", "Concentrati su questa", "Sposta in cima", "Modifica", "Elimina (inserita per errore)"};
        new AlertDialog.Builder(this)
                .setTitle(t.text)
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0:
                            askFirstStep(t);
                            break;
                        case 1:
                            focusPickId = t.id;
                            selectTab(TAB_FOCUS);
                            break;
                        case 2:
                            store.moveToTop(t.id);
                            changed();
                            break;
                        case 3:
                            editTodo(t);
                            break;
                        default:
                            new AlertDialog.Builder(this)
                                    .setTitle("Eliminarla senza farla?")
                                    .setMessage("Usalo solo se l'hai inserita per sbaglio. Se l'hai fatta, toccala e segnala come fatta.")
                                    .setPositiveButton("Elimina", (d2, w2) -> {
                                        store.removeTodo(t.id);
                                        changed();
                                    })
                                    .setNegativeButton("Annulla", null)
                                    .show();
                    }
                })
                .show();
    }

    private void editTodo(Store.Todo t) {
        EditText e = field(new EditText(this), null);
        e.setText(t.text);
        e.setSelection(t.text.length());
        e.setSingleLine(true);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        new AlertDialog.Builder(this)
                .setTitle("Modifica")
                .setView(padded(e))
                .setPositiveButton("Salva", (d, w) -> {
                    String s = e.getText().toString().trim();
                    if (!s.isEmpty()) {
                        store.editTodo(t.id, s);
                        changed();
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    // =====================================================================
    // Focus
    // =====================================================================

    private Store.Todo focusPick(List<Store.Todo> todos) {
        if (focusPickId == 0) return null;
        for (Store.Todo t : todos) if (t.id == focusPickId) return t;
        return todos.isEmpty() ? null : todos.get(0);
    }

    private void buildFocusPage() {
        long now = System.currentTimeMillis();
        page.addView(header("Focus", "Una cosa alla volta, il resto può aspettare"));
        if (store.isFocusing(now)) {
            LinearLayout c = card(CARD);
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.setPadding(dp(16), dp(28), dp(16), dp(22));
            ring = new FocusRing(this);
            c.addView(ring, new LinearLayout.LayoutParams(dp(240), dp(240)));
            String what = store.focusText();
            TextView item = text(what.isEmpty() ? "Concentrazione libera" : "🎯 " + what, 20, true);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, dp(22), 0, dp(2));
            c.addView(item);
            TextView until = hint("Fino alle " + hhmm(store.focusUntil()));
            until.setGravity(Gravity.CENTER);
            c.addView(until);
            page.addView(c);
            page.addView(hint("Le app che distraggono sono bloccate ("
                    + (store.focusBlock() == Store.FOCUS_BLOCK_SUPER ? "modalità super aggressiva" : "lista grande al centro")
                    + "), senza tolleranza né «Sei sicuro?». Le app escluse restano libere e i reminder compaiono lo stesso."));
            page.addView(button("Interrompi", v -> {
                long left = store.focusUntil() - System.currentTimeMillis();
                new AlertDialog.Builder(this)
                        .setTitle("Interrompere la sessione?")
                        .setMessage("Mancano " + Math.max(1, (left + 59_999) / 60_000) + " minuti. Il tempo fatto conta lo stesso.")
                        .setPositiveButton("Interrompi", (d, w) -> {
                            Focus.stop(this);
                            refreshAll();
                        })
                        .setNegativeButton("Continuo", null)
                        .show();
            }));
            updateRing(now);
        } else {
            List<Store.Todo> todos = store.todos();
            Store.Todo pick = focusPick(todos);
            LinearLayout c = card(CARD);
            c.setPadding(dp(16), dp(4), dp(16), dp(14));
            c.addView(setting("Su cosa", pick == null ? "Niente in particolare" : pick.text, v -> chooseFocusTodo(todos)));
            c.addView(divider(0));
            c.addView(label("Durata"));
            LinearLayout seg = hrow();
            for (int i = 0; i < Store.FOCUS_MINUTES.length; i++) {
                int m = Store.FOCUS_MINUTES[i];
                TextView opt = text(m + " min", 15, m == focusPickMinutes);
                opt.setGravity(Gravity.CENTER);
                opt.setPadding(0, dp(12), 0, dp(12));
                opt.setTextColor(m == focusPickMinutes ? Ui.ON_ACCENT : Ui.TEXT);
                opt.setBackground(Ui.ripple(Ui.round(m == focusPickMinutes ? Ui.ACCENT : Ui.SURFACE2, dp(12))));
                opt.setOnClickListener(v -> {
                    focusPickMinutes = m;
                    refreshAll();
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) p.leftMargin = dp(8);
                seg.addView(opt, p);
            }
            c.addView(seg);
            c.addView(divider(0));
            c.addView(setting("Se apri un'app che distrae", Store.FOCUS_BLOCK_LABELS[store.focusBlock()],
                    v -> chooseSingle("Se apri un'app che distrae", Store.FOCUS_BLOCK_LABELS, store.focusBlock(),
                            store::setFocusBlock)));
            page.addView(c);
            page.addView(primaryButton("Inizia · " + focusPickMinutes + " min", v -> {
                Focus.start(this, focusPickMinutes, pick == null ? 0 : pick.id, pick == null ? "" : pick.text);
                toast("Buon lavoro! 🎯");
                refreshAll();
            }));
            page.addView(hint("Per tutta la sessione sullo schermo c'è solo questa cosa, con il conto alla rovescia. "
                    + "Le app che distraggono sono bloccate; le app escluse restano libere."));
            if (!Perms.hasUsageAccess(this)) {
                page.addView(hint("⚠️ Senza l'accesso ai dati di utilizzo non posso bloccare le app (Impostazioni › Permessi)."));
            }
        }
        page.addView(section("Oggi"));
        LinearLayout r = hrow();
        int n = store.focusSessionsToday();
        r.addView(tile(String.valueOf(n), n == 1 ? "Sessione completa" : "Sessioni complete"), tileParams(false));
        r.addView(tile(WastedTime.format(store.focusMsToday()), "Di concentrazione"), tileParams(true));
        page.addView(r);
    }

    private void updateRing(long now) {
        if (ring == null) return;
        long total = store.focusUntil() - store.focusStart();
        long left = store.focusUntil() - now;
        ring.set(total > 0 ? 1f - left / (float) total : 1f, mmss(Math.max(0, left)), "alla fine");
    }

    private void chooseFocusTodo(List<Store.Todo> todos) {
        String[] labels = new String[todos.size() + 1];
        labels[0] = "Niente in particolare";
        Store.Todo pick = focusPick(todos);
        int checked = 0;
        for (int i = 0; i < todos.size(); i++) {
            labels[i + 1] = todos.get(i).text;
            if (pick != null && todos.get(i).id == pick.id) checked = i + 1;
        }
        new AlertDialog.Builder(this)
                .setTitle("Su cosa ti concentri?")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    focusPickId = which == 0 ? 0 : todos.get(which - 1).id;
                    d.dismiss();
                    refreshAll();
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    /** Dopo una sessione completa: "Hai finito «X»?" */
    private void maybeAskFocusDone() {
        long id = store.focusEndedTodo();
        String text = store.takeFocusEndedText();
        if (text.isEmpty()) return;
        Store.Todo t = null;
        for (Store.Todo x : store.todos()) if (x.id == id) t = x;
        if (t == null) {
            toast("Sessione finita! 🎯");
            return;
        }
        final Store.Todo done = t;
        new AlertDialog.Builder(this)
                .setTitle("Sessione finita! 🎯")
                .setMessage("Hai finito «" + done.text + "»?")
                .setPositiveButton("Sì, fatta ✓", (d, w) -> doneTodo(done))
                .setNegativeButton("Non ancora", null)
                .show();
    }

    // =====================================================================
    // Reminder
    // =====================================================================

    private void buildRemindersPage() {
        page.addView(header("Reminder", "A una data e ora precise, o ogni settimana"));
        restBox = vertical();
        page.addView(restBox);
        buildReminders();
    }

    private void buildReminders() {
        List<Store.Reminder> all = store.reminders();
        Collections.sort(all, (a, b) -> {
            long na = a.isActive() ? 0 : a.nextAt == 0 ? Long.MAX_VALUE : a.nextAt;
            long nb = b.isActive() ? 0 : b.nextAt == 0 ? Long.MAX_VALUE : b.nextAt;
            return Long.compare(na, nb);
        });
        if (all.isEmpty()) {
            restBox.addView(emptyState("⏰", "Nessun reminder",
                    "Un reminder compare sullo schermo all'ora che scegli e resta finché non lo segni fatto."));
        } else {
            LinearLayout box = card(CARD);
            box.setPadding(0, dp(4), 0, dp(4));
            boolean first = true;
            for (Store.Reminder r : all) {
                if (!first) box.addView(divider(dp(16)));
                first = false;
                LinearLayout row = clickableRow();
                LinearLayout col = vertical();
                TextView title = text(r.text, 16, true);
                if (r.isActive()) title.setTextColor(Ui.ACCENT);
                col.addView(title);
                TextView sub = text(describe(r), 13, false);
                sub.setTextColor(Ui.MUTED);
                sub.setPadding(0, dp(2), 0, 0);
                col.addView(sub);
                row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.addView(chevron());
                row.setOnClickListener(v -> editReminder(r));
                row.setOnLongClickListener(v -> {
                    showReminderMenu(r);
                    return true;
                });
                box.addView(row);
            }
            restBox.addView(box);
        }
        restBox.addView(primaryButton("+ Nuovo reminder", v -> editReminder(null)));
        restBox.addView(hint("Si vedono sempre, anche nelle ore libere, in pausa o a lista spenta, e mai in «+ altre». "
                + "Tienili premuti per eliminarli."));
    }

    private String describe(Store.Reminder r) {
        StringBuilder sb = new StringBuilder();
        if (r.kind == Store.Reminder.ONCE) sb.append("Una volta, ").append(formatWhen(r.onceAt));
        else sb.append(ReminderRules.daysLabel(r.days)).append(" alle ").append(ReminderRules.hhmm(r.minuteOfDay));
        sb.append(r.show == Store.Reminder.SHOW_TAKEOVER
                ? " · da solo per " + r.takeoverMin + " min"
                : " · nella lista");
        if (r.isActive()) sb.append("\nSullo schermo adesso");
        else if (r.nextAt > 0 && r.kind == Store.Reminder.WEEKLY) sb.append("\nProssimo: ").append(formatWhen(r.nextAt));
        return sb.toString();
    }

    private void showReminderMenu(Store.Reminder r) {
        List<String> items = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        items.add("Modifica");
        actions.add(() -> editReminder(r));
        if (r.isTakingOver(System.currentTimeMillis())) {
            items.add("Rimetti la lista (lui resta in cima)");
            actions.add(() -> {
                store.endTakeover(r.id);
                changed();
            });
        }
        items.add("Elimina il reminder");
        actions.add(() -> new AlertDialog.Builder(this)
                .setTitle("Eliminare il reminder?")
                .setMessage("«" + r.text + "»" + (r.kind == Store.Reminder.WEEKLY ? "\nNon comparirà più." : ""))
                .setPositiveButton("Elimina", (d2, w2) -> {
                    store.deleteReminder(r.id);
                    UserReminders.cancelNotification(this, r.id);
                    UserReminders.scheduleNext(this);
                    changed();
                })
                .setNegativeButton("Annulla", null)
                .show());
        new AlertDialog.Builder(this)
                .setTitle(r.text)
                .setItems(items.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .show();
    }

    /** Crea (r == null) o modifica un reminder. */
    private void editReminder(Store.Reminder existing) {
        final Store.Reminder draft;
        final Calendar date = Calendar.getInstance();
        if (existing == null) {
            draft = new Store.Reminder();
            date.add(Calendar.HOUR_OF_DAY, 1);
            draft.minuteOfDay = date.get(Calendar.HOUR_OF_DAY) * 60;
        } else {
            draft = existing.copy();
            if (draft.kind == Store.Reminder.ONCE && draft.onceAt > 0) {
                date.setTimeInMillis(draft.onceAt);
                draft.minuteOfDay = date.get(Calendar.HOUR_OF_DAY) * 60 + date.get(Calendar.MINUTE);
            }
        }

        LinearLayout form = vertical();
        form.setPadding(dp(20), dp(8), dp(20), 0);

        EditText what = field(new EditText(this), null);
        what.setHint("Cosa ti devo ricordare?");
        what.setSingleLine(true);
        what.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        what.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        what.setText(draft.text);
        form.addView(what);

        form.addView(label("Quando"));
        RadioGroup kind = new RadioGroup(this);
        RadioButton once = radio("Una volta, in una data precisa");
        RadioButton daily = radio("Ogni giorno");
        RadioButton weekly = radio("Alcuni giorni della settimana");
        kind.addView(once);
        kind.addView(daily);
        kind.addView(weekly);
        form.addView(kind);

        Button dateBtn = button("", null);
        Button timeBtn = button("", null);
        LinearLayout daysRow = new LinearLayout(this);
        daysRow.setOrientation(LinearLayout.HORIZONTAL);
        ToggleButton[] dayToggles = new ToggleButton[7];
        for (int i = 0; i < 7; i++) {
            ToggleButton tb = new ToggleButton(this);
            styleDay(tb);
            tb.setTextOn(ReminderRules.DAY_LETTER[i]);
            tb.setTextOff(ReminderRules.DAY_LETTER[i]);
            tb.setChecked((draft.days & (1 << i)) != 0);
            tb.setMinWidth(0);
            tb.setMinimumWidth(0);
            tb.setPadding(0, 0, 0, 0);
            dayToggles[i] = tb;
            daysRow.addView(tb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        form.addView(dateBtn);
        form.addView(daysRow);
        form.addView(timeBtn);

        form.addView(label("Come compare"));
        RadioGroup show = new RadioGroup(this);
        RadioButton inline = radio("Nella lista, con il colore complementare");
        RadioButton takeover = radio("Da solo, al posto della lista (per un po')");
        show.addView(inline);
        show.addView(takeover);
        form.addView(show);
        Button takeoverBtn = button("", null);
        form.addView(takeoverBtn);
        TextView note = hint("");
        form.addView(note);

        Runnable update = () -> {
            int k = kind.getCheckedRadioButtonId();
            boolean isOnce = k == once.getId();
            boolean isWeekly = k == weekly.getId();
            dateBtn.setVisibility(isOnce ? View.VISIBLE : View.GONE);
            daysRow.setVisibility(isWeekly ? View.VISIBLE : View.GONE);
            dateBtn.setText("Data: " + String.format(Locale.ITALY, "%s %02d/%02d/%d",
                    ReminderRules.DAY_SHORT[ReminderRules.dayIndex(date.get(Calendar.DAY_OF_WEEK))].toLowerCase(Locale.ITALY),
                    date.get(Calendar.DAY_OF_MONTH), date.get(Calendar.MONTH) + 1, date.get(Calendar.YEAR)));
            timeBtn.setText("Ora: " + ReminderRules.hhmm(draft.minuteOfDay));
            boolean isTakeover = show.getCheckedRadioButtonId() == takeover.getId();
            takeoverBtn.setVisibility(isTakeover ? View.VISIBLE : View.GONE);
            takeoverBtn.setText("Da solo per " + draft.takeoverMin + (draft.takeoverMin == 1 ? " minuto" : " minuti"));
            note.setText(isTakeover
                    ? "Per quei minuti sullo schermo c'è solo lui; poi torna la lista, con lui in cima, finché non lo segni fatto."
                    : "Compare in cima alla lista, in un colore diverso, finché non lo segni fatto.");
        };

        if (draft.kind == Store.Reminder.ONCE) once.setChecked(true);
        else if ((draft.days & ReminderRules.ALL_DAYS) == ReminderRules.ALL_DAYS) daily.setChecked(true);
        else weekly.setChecked(true);
        if (draft.show == Store.Reminder.SHOW_TAKEOVER) takeover.setChecked(true);
        else inline.setChecked(true);

        kind.setOnCheckedChangeListener((g, id) -> update.run());
        show.setOnCheckedChangeListener((g, id) -> update.run());
        dateBtn.setOnClickListener(v -> {
            DatePickerDialog dp = new DatePickerDialog(this, (view, y, m, d) -> {
                date.set(y, m, d);
                update.run();
            }, date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH));
            dp.getDatePicker().setMinDate(System.currentTimeMillis() - 1000);
            dp.show();
        });
        timeBtn.setOnClickListener(v -> new TimePickerDialog(this, (tp, h, min) -> {
            draft.minuteOfDay = h * 60 + min;
            update.run();
        }, draft.minuteOfDay / 60, draft.minuteOfDay % 60, true).show());
        takeoverBtn.setOnClickListener(v -> {
            int[] opts = Store.Reminder.TAKEOVER_MINUTES;
            String[] labels = new String[opts.length];
            int checked = 0;
            for (int i = 0; i < opts.length; i++) {
                labels[i] = opts[i] + (opts[i] == 1 ? " minuto" : " minuti");
                if (opts[i] == draft.takeoverMin) checked = i;
            }
            new AlertDialog.Builder(this)
                    .setTitle("Quanto resta da solo sullo schermo?")
                    .setSingleChoiceItems(labels, checked, (d, which) -> {
                        draft.takeoverMin = opts[which];
                        d.dismiss();
                        update.run();
                    })
                    .show();
        });
        update.run();

        ScrollView sv = new ScrollView(this);
        sv.addView(form);
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Nuovo reminder" : "Modifica reminder")
                .setView(sv)
                .setPositiveButton("Salva", null)
                .setNegativeButton("Annulla", null)
                .show();
        // Il pulsante "Salva" controlla i dati prima di chiudere
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String t = what.getText().toString().trim();
            if (t.isEmpty()) {
                toast("Scrivi cosa ti devo ricordare.");
                return;
            }
            draft.text = t;
            int k = kind.getCheckedRadioButtonId();
            if (k == once.getId()) {
                Calendar c = (Calendar) date.clone();
                c.set(Calendar.HOUR_OF_DAY, draft.minuteOfDay / 60);
                c.set(Calendar.MINUTE, draft.minuteOfDay % 60);
                c.set(Calendar.SECOND, 0);
                c.set(Calendar.MILLISECOND, 0);
                if (c.getTimeInMillis() <= System.currentTimeMillis() && !draft.isActive()) {
                    toast("Scegli un momento nel futuro.");
                    return;
                }
                draft.kind = Store.Reminder.ONCE;
                draft.onceAt = c.getTimeInMillis();
            } else {
                int days = ReminderRules.ALL_DAYS;
                if (k == weekly.getId()) {
                    days = 0;
                    for (int i = 0; i < 7; i++) if (dayToggles[i].isChecked()) days |= 1 << i;
                    if (days == 0) {
                        toast("Scegli almeno un giorno.");
                        return;
                    }
                }
                draft.kind = Store.Reminder.WEEKLY;
                draft.days = days;
            }
            draft.show = show.getCheckedRadioButtonId() == takeover.getId()
                    ? Store.Reminder.SHOW_TAKEOVER : Store.Reminder.SHOW_INLINE;
            store.saveReminder(draft);
            UserReminders.scheduleNext(this);
            dlg.dismiss();
            long next = store.nextReminderAt();
            toast(existing == null ? "Reminder salvato." : "Reminder aggiornato.");
            if (next > 0 && store.reminders().size() == 1) maybeAskNotifications();
            changed();
        });
    }

    // =====================================================================
    // Impostazioni: elenco delle categorie e pagine
    // =====================================================================

    private static final String[][] SETTINGS_PAGES = {
            {"look", "🎨", "Aspetto"},
            {"motion", "🌀", "Movimento"},
            {"free", "🌙", "Ore libere"},
            {"aggr", "🔥", "App che distraggono"},
            {"excluded", "🛡️", "App escluse"},
            {"perms", "🔑", "Permessi"}};

    private void buildSettingsPage() {
        if (settingsPage == null) {
            page.addView(header("Impostazioni", null));
            LinearLayout c = card(CARD);
            c.setPadding(0, dp(4), 0, dp(4));
            for (int i = 0; i < SETTINGS_PAGES.length; i++) {
                if (i > 0) c.addView(divider(dp(72)));
                String[] p = SETTINGS_PAGES[i];
                c.addView(categoryRow(p[0], p[1], p[2], settingsSummary(p[0])));
            }
            page.addView(c);
            String version = "";
            try {
                version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception ignored) {
            }
            TextView info = hint("Sul Pezzo " + version + "\nLe voci spariscono dallo schermo solo quando le segni come fatte. "
                    + "La notifica fissa la chiede Android per tenere attivo l'overlay.");
            info.setGravity(Gravity.CENTER);
            info.setPadding(dp(8), dp(16), dp(8), 0);
            page.addView(info);
            return;
        }

        TextView back = text("‹  Impostazioni", 15, true);
        back.setTextColor(Ui.ACCENT);
        back.setPadding(0, dp(16), dp(16), dp(4));
        back.setOnClickListener(v -> openSettingsPage(null));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        page.addView(back, bp);
        String title = settingsPage;
        for (String[] p : SETTINGS_PAGES) if (p[0].equals(settingsPage)) title = p[2];
        View h = header(title, null);
        h.setPadding(dp(2), dp(4), 0, dp(12));
        page.addView(h);
        restBox = vertical();
        page.addView(restBox);
        switch (settingsPage) {
            case "look":
                buildLook();
                break;
            case "motion":
                buildMotion();
                break;
            case "free":
                buildFreeHours();
                break;
            case "aggr":
                buildAggressive();
                break;
            case "excluded":
                buildExcluded();
                break;
            default:
                permsBox = restBox;
                buildPerms();
                if (restBox.getChildCount() == 0) {
                    restBox.addView(emptyState("✅", "Tutto a posto", "L'app ha tutti i permessi che le servono."));
                }
        }
    }

    private String settingsSummary(String key) {
        switch (key) {
            case "look":
                return Looks.colorName(store.textColor()) + " · " + Store.POS_LABELS[store.position()].toLowerCase(Locale.ITALY)
                        + " · " + store.textSizeSp() + " sp";
            case "motion":
                return Store.MOTION_LABELS[store.motion()];
            case "free": {
                List<int[]> r = store.freeHours();
                if (r.isEmpty()) return "Nessuna fascia";
                return FreeHours.hhmm(r.get(0)[0]) + "–" + FreeHours.hhmm(r.get(0)[1])
                        + (r.size() > 1 ? " e altre " + (r.size() - 1) : "");
            }
            case "aggr":
                return (store.aggressive() ? "Modalità " + Store.AGGR_LABELS[store.aggressiveMode()] : "Modalità aggressiva spenta")
                        + " · " + countInstalled(store.distractingApps()) + " app";
            case "excluded":
                int n = countInstalled(store.excludedApps());
                return n == 1 ? "1 app" : n + " app";
            default: {
                int missing = missingPerms();
                return missing == 0 ? "Tutto a posto" : missing == 1 ? "1 da concedere" : missing + " da concedere";
            }
        }
    }

    private int missingPerms() {
        LinearLayout keep = permsBox;
        LinearLayout tmp = vertical();
        permsBox = tmp;
        buildPerms();
        permsBox = keep;
        return tmp.getChildCount();
    }

    private View categoryRow(String key, String emoji, String title, String summary) {
        LinearLayout row = clickableRow();
        TextView icon = text(emoji, 18, false);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(Ui.round(Ui.SURFACE2, dp(12)));
        row.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout col = vertical();
        col.setPadding(dp(16), 0, dp(8), 0);
        col.addView(text(title, 16, false));
        TextView s = text(summary, 13, false);
        s.setTextColor(key.equals("perms") && !summary.equals("Tutto a posto") ? Ui.AMBER : Ui.MUTED);
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(s);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(chevron());
        row.setOnClickListener(v -> openSettingsPage(key));
        return row;
    }

    // ---- Ore libere ----

    private void buildFreeHours() {
        LinearLayout box = card(CARD);
        box.addView(hint("In queste fasce la lista sparisce dallo schermo e la modalità aggressiva è spenta. "
                + "I reminder compaiono lo stesso."));
        List<int[]> ranges = store.freeHours();
        if (ranges.isEmpty()) {
            TextView none = text("Nessuna fascia: la lista è sempre sullo schermo.", 14, false);
            none.setPadding(0, dp(6), 0, dp(6));
            box.addView(none);
        }
        for (int i = 0; i < ranges.size(); i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView t = text("🕒 " + FreeHours.label(ranges.get(i)), 16, false);
            t.setPadding(0, dp(10), 0, dp(10));
            TypedValue tv = new TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                t.setBackgroundResource(tv.resourceId);
            }
            t.setOnClickListener(v -> pickFreeRange(idx));
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView del = chip("Rimuovi", false, v -> {
                List<int[]> list = store.freeHours();
                if (idx < list.size()) list.remove(idx);
                store.setFreeHours(list);
                changed();
            });
            row.addView(del);
            box.addView(row);
        }
        box.addView(button("+ Aggiungi fascia", v -> pickFreeRange(-1)));
        restBox.addView(box);
    }

    /** idx = -1 per una fascia nuova. Si sceglie l'inizio e poi la fine. */
    private void pickFreeRange(int idx) {
        List<int[]> list = store.freeHours();
        int[] cur = idx >= 0 && idx < list.size() ? list.get(idx) : new int[]{12 * 60, 15 * 60};
        TimePickerDialog start = new TimePickerDialog(this, (tp, h, m) -> {
            int s = h * 60 + m;
            TimePickerDialog end = new TimePickerDialog(this, (tp2, h2, m2) -> {
                int e = h2 * 60 + m2;
                if (e == s) {
                    toast("Inizio e fine coincidono: scegli due orari diversi.");
                    return;
                }
                List<int[]> l = store.freeHours();
                if (idx >= 0 && idx < l.size()) l.set(idx, new int[]{s, e});
                else l.add(new int[]{s, e});
                store.setFreeHours(l);
                toast("Ore libere: " + FreeHours.label(new int[]{s, e}));
                changed();
            }, cur[1] / 60, cur[1] % 60, true);
            end.setTitle("Fine delle ore libere");
            end.show();
        }, cur[0] / 60, cur[0] % 60, true);
        start.setTitle("Inizio delle ore libere");
        start.show();
        toast("Scegli prima l'inizio, poi la fine della fascia.");
    }

    // ---- Aspetto ----

    private void buildLook() {
        LinearLayout look = card(CARD);
        look.addView(preview());
        look.addView(setting("Posizione", Store.POS_LABELS[store.position()], v -> chooseSingle(
                "Posizione sullo schermo", Store.POS_LABELS, store.position(), store::setPosition)));
        look.addView(setting("Distanza dal bordo", Store.EDGE_LABELS[store.edgeIndex()], v -> chooseSingle(
                "Distanza dal bordo (posizioni in alto e in basso)", Store.EDGE_LABELS, store.edgeIndex(),
                store::setEdgeIndex)));
        String[] sizeLabels = new String[Store.TEXT_SIZES_SP.length];
        for (int i = 0; i < sizeLabels.length; i++) {
            sizeLabels[i] = Store.TEXT_SIZE_LABELS[i] + " (" + Store.TEXT_SIZES_SP[i] + ")";
        }
        look.addView(setting("Dimensione del testo", sizeLabels[store.textSizeIndex()], v -> chooseSingle(
                "Dimensione del testo", sizeLabels, store.textSizeIndex(), store::setTextSizeIndex)));
        look.addView(setting("Voci visibili", Store.MAX_VISIBLE_LABELS[store.maxVisibleIndex()]
                        + (store.maxVisible() > 0 ? " (le altre: «+ altre N»)" : ""),
                v -> chooseSingle("Quante voci mostrare sullo schermo?", Store.MAX_VISIBLE_LABELS,
                        store.maxVisibleIndex(), store::setMaxVisibleIndex)));
        look.addView(setting("Colore del testo", Looks.colorName(store.textColor()),
                v -> chooseColor("Colore del testo", store.textColor(), store::setTextColor)));
        look.addView(setting("Font", Looks.FONT_LABELS[store.font()], v -> chooseFont()));
        look.addView(switchRow("Contorno", store.outlineOn(), on -> {
            store.setOutlineOn(on);
            changed();
        }));
        if (store.outlineOn()) {
            look.addView(setting("Colore del contorno", Looks.colorName(store.outlineColor()),
                    v -> chooseColor("Colore del contorno", store.outlineColor(), store::setOutlineColor)));
            look.addView(setting("Spessore del contorno", Looks.OUTLINE_WIDTH_LABELS[store.outlineWidthIndex()],
                    v -> chooseSingle("Spessore del contorno", Looks.OUTLINE_WIDTH_LABELS, store.outlineWidthIndex(),
                            store::setOutlineWidthIndex)));
        }
        look.addView(switchRow("Mostra da quanti giorni c'è ogni voce, es. «(3 gg)»", store.showDays(), on -> {
            store.setShowDays(on);
            changed();
        }));
        look.addView(switchRow("Le voci vecchie crescono e diventano rosse", store.agingLook(), on -> {
            store.setAgingLook(on);
            changed();
        }));
        look.addView(hint("Ogni giorno in lista una voce diventa un po' più grande e più rossa (al massimo dopo una settimana)."));
        restBox.addView(look);
    }

    private void buildMotion() {
        LinearLayout box = card(CARD);
        box.addView(hint("Un testo che si muove si nota di più: è più difficile abituarsi e smettere di vederlo."));
        int m = store.motion();
        box.addView(setting("Movimento", Store.MOTION_LABELS[m], v -> chooseSingle(
                "Movimento", Store.MOTION_LABELS, store.motion(), store::setMotion)));
        if (m != Store.MOTION_FIXED) {
            box.addView(setting("Velocità", Store.SPEED_LABELS[store.motionSpeed()], v -> chooseSingle(
                    "Velocità", Store.SPEED_LABELS, store.motionSpeed(), store::setMotionSpeed)));
            if (m == Store.MOTION_BOUNCE) {
                box.addView(switchRow("Cambia colore a ogni rimbalzo (come il logo DVD)", store.dvdColors(), on -> {
                    store.setDvdColors(on);
                    changed();
                }));
            }
            box.addView(switchRow("Tieni premuto il testo per fermarlo", store.holdToStop(), on -> {
                store.setHoldToStop(on);
                changed();
            }));
            if (store.holdToStop()) {
                box.addView(hint("Finché lo tieni premuto resta fermo e ben visibile, poi riparte dopo 4 secondi. "
                        + "In cambio, i tocchi proprio sopra il testo non arrivano all'app sotto."));
            }
        }
        restBox.addView(box);
    }

    // ---- Modalità aggressiva ----

    private void buildAggressive() {
        LinearLayout agg = card(CARD);
        agg.addView(setting("App che distraggono", countInstalled(store.distractingApps()) + " scelte",
                v -> chooseApps(false)));
        agg.addView(hint("Servono per la modalità aggressiva e per il conto del tempo perso."));
        agg.addView(switchRow("Modalità aggressiva", store.aggressive(), on -> {
            store.setAggressive(on);
            changed();
        }));
        if (!store.aggressive()) {
            restBox.addView(agg);
            return;
        }
        int mode = store.aggressiveMode();
        agg.addView(setting("Tipo", Store.AGGR_LABELS[mode], v -> chooseAggressiveMode()));
        String[] modeHelp = {
                "Quando apri un'app che ti distrae, la lista diventa grande, va al centro dello schermo "
                        + "e ti ricorda che non dovresti essere lì.",
                "Quando apri un'app che ti distrae, prima ti chiede se vuoi davvero entrare (il «sì» si sblocca dopo "
                        + AskView.WAIT_SECONDS + " secondi, e intanto i video si fermano). «No» ti riporta alla Home. "
                        + "Se dici sì, l'app si usa normalmente; se hai messo un limite di tempo, quando finisce scatta "
                        + "comunque la modalità standard.",
                "Cartelli gialli che compaiono e spariscono, nastro di pericolo, lampeggianti, "
                        + "e l'app sotto non risponde più. Più resti, peggio diventa. Si esce tornando alla Home."};
        agg.addView(hint(modeHelp[mode]));
        if (mode == Store.AGGR_SUPER) {
            agg.addView(switchRow("Sirena e vibrazione (solo con la suoneria attiva)", store.superSound(), on -> {
                store.setSuperSound(on);
                changed();
            }));
        }

        // Tolleranza (o limite, con "Sei sicuro?")
        boolean ask = mode == Store.AGGR_ASK;
        String[] budgetLabels = Store.BUDGET_LABELS.clone();
        if (ask) budgetLabels[0] = "Nessun limite: dopo il sì l'app è tua";
        long now = System.currentTimeMillis();
        String budgetValue = budgetLabels[store.budgetIndex()];
        if (store.budgetMs() > 0) {
            budgetValue += "\nTi restano " + mmss(store.budgetLeftMs(now)) + " · si ricarica "
                    + (Store.BUDGET_PER_DAY[store.budgetIndex()] ? "domani" : "alle " + hhmm(store.budgetRefillAt(now)));
        }
        agg.addView(setting(ask ? "Limite di tempo dopo il «sì»" : "Tolleranza", budgetValue, v -> chooseSingle(
                ask ? "Quanto tempo puoi restare dopo il «sì»?" : "Quanto tempo concedere prima che scatti?",
                budgetLabels, store.budgetIndex(), store::setBudgetIndex)));
        agg.addView(hint("I minuti si sommano tra tutte le app che distraggono: chiudere e riaprire non li fa ripartire. "
                + "Mentre li usi, sullo schermo c'è il conto alla rovescia."));

        // Minuti guadagnati
        String earnValue = Store.EARN_LABELS[store.earnIndex()];
        if (store.earnPerTodoMs() > 0) {
            earnValue += " per ogni voce fatta";
            long earned = store.earnedTodayMs(now);
            if (earned > 0) earnValue += "\nOggi: " + mmss(earned) + " guadagnati, " + mmss(store.earnedLeftMs(now)) + " ancora da usare";
        }
        agg.addView(setting("Minuti guadagnati", earnValue, v -> chooseSingle(
                "Quanti minuti guadagni per ogni voce fatta?", Store.EARN_LABELS, store.earnIndex(), store::setEarnIndex)));
        agg.addView(hint("Si aggiungono alla tolleranza di oggi e si usano quando quella normale è finita. "
                + "Valgono solo le voci rimaste in lista almeno " + (Store.EARN_MIN_AGE_MS / 60_000) + " minuti, "
                + "e a mezzanotte si azzerano."
                + (ask && store.budgetMs() == 0 ? " Con «Sei sicuro?» senza limite di tempo non servono." : "")));
        restBox.addView(agg);
    }

    private void chooseAggressiveMode() {
        new AlertDialog.Builder(this)
                .setTitle("Tipo di modalità aggressiva")
                .setSingleChoiceItems(Store.AGGR_CHOICES, store.aggressiveMode(), (d, which) -> {
                    d.dismiss();
                    if (which == Store.AGGR_SUPER && store.aggressiveMode() != Store.AGGR_SUPER) {
                        new AlertDialog.Builder(this)
                                .setTitle("Modalità super aggressiva")
                                .setMessage("Quando apri un'app che distrae, lo schermo si riempie di cartelli di pericolo, "
                                        + "lampeggianti e roba che si muove, e l'app sotto non si può più toccare. "
                                        + "Per farla smettere torna alla Home.\n\n"
                                        + "Ci sono luci che pulsano (lentamente, meno di 3 volte al secondo): "
                                        + "evitala se soffri di epilessia fotosensibile.")
                                .setPositiveButton("Attiva", (d2, w) -> {
                                    store.setAggressiveMode(Store.AGGR_SUPER);
                                    changed();
                                })
                                .setNegativeButton("Annulla", null)
                                .show();
                    } else {
                        store.setAggressiveMode(which);
                        changed();
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    private void buildExcluded() {
        LinearLayout box = card(CARD);
        box.addView(hint("Qui la lista non compare mai, nemmeno la modalità aggressiva: per esempio l'app della banca, "
                + "le mappe o il telefono. Questa app è esclusa di base."));
        box.addView(setting("App escluse", countInstalled(store.excludedApps()) + " scelte", v -> chooseApps(true)));
        restBox.addView(box);
    }

    /** Miniatura dello schermo del telefono, in scala, con la lista come apparirà davvero. */
    private View preview() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int boxH = dp(300);
        float scale = boxH / (float) Math.max(dm.heightPixels, 1);
        int boxW = Math.round(dm.widthPixels * scale);

        FrameLayout phone = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF3A4A5C, 0xFFB8C4CC});
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(3), 0xFF111111);
        phone.setBackground(bg);
        phone.setClipChildren(true);

        OutlineTextView ov = new OutlineTextView(this);
        List<Store.Todo> todos = store.todos();
        List<Store.Reminder> active = store.activeReminders();
        if (todos.isEmpty()) {
            long now = System.currentTimeMillis();
            todos = new ArrayList<>();
            todos.add(new Store.Todo(1, "Esempio di cosa da fare", now));
            todos.add(new Store.Todo(2, "Esempio di voce vecchia", now - 4 * 86_400_000L));
        }
        if (active.isEmpty()) {
            Store.Reminder sample = new Store.Reminder();
            sample.text = "(esempio di reminder)";
            sample.activeSince = 1;
            active = Collections.singletonList(sample);
        }
        int pos = store.position();
        boolean free = store.motion() == Store.MOTION_BOUNCE || store.motion() == Store.MOTION_FADE_JUMP;
        OverlayService.applyStyle(ov, store);
        ov.setText(OverlayService.buildText(store, todos, active, System.currentTimeMillis(), false, -1,
                store.showWasted() ? wastedTodayMs : -1));
        ov.setTextSizePx(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, store.textSizeSp(), dm) * scale);
        ov.setMaxWidthPx(Math.round(boxW * (free ? 0.7f : 0.75f)));
        ov.setAlignment(free ? android.text.Layout.Alignment.ALIGN_CENTER : OverlayService.alignmentFor(pos));
        ov.setAlpha(0.8f);

        int g;
        if (free) {
            g = Gravity.CENTER;
        } else {
            int vg = Store.row(pos) == 0 ? Gravity.TOP : Store.row(pos) == 2 ? Gravity.BOTTOM : Gravity.CENTER_VERTICAL;
            int hg = Store.col(pos) == 0 ? Gravity.START : Store.col(pos) == 2 ? Gravity.END : Gravity.CENTER_HORIZONTAL;
            g = vg | hg;
        }
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, g);
        int side = dp(4);
        int edge = Math.max(dp(6), Math.round(boxH * store.edgeFraction()));
        boolean top = !free && Store.row(pos) == 0;
        boolean bottom = !free && Store.row(pos) == 2;
        tlp.setMargins(side, top ? edge : 0, side, bottom ? edge : 0);
        phone.addView(ov, tlp);

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(boxW, boxH);
        plp.gravity = Gravity.CENTER_HORIZONTAL;
        plp.bottomMargin = dp(10);
        phone.setLayoutParams(plp);
        return phone;
    }

    private interface IntConsumer {
        void accept(int v);
    }

    private interface BoolConsumer {
        void accept(boolean v);
    }

    private void chooseSingle(String title, String[] items, int checked, IntConsumer onPick) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(items, checked, (d, which) -> {
                    onPick.accept(which);
                    d.dismiss();
                    changed();
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    /** Tavolozza di colori + colore personalizzato in esadecimale. */
    private void chooseColor(String title, int current, IntConsumer onPick) {
        LinearLayout grid = vertical();
        grid.setPadding(dp(16), dp(12), dp(16), 0);
        AlertDialog[] holder = new AlertDialog[1];
        int perRow = 5;
        LinearLayout row = null;
        for (int i = 0; i < Looks.COLORS.length; i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(row);
            }
            final int color = Looks.COLORS[i];
            LinearLayout cell = vertical();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(0, dp(6), 0, dp(6));
            View dot = new View(this);
            GradientDrawable gd = new GradientDrawable();
            gd.setShape(GradientDrawable.OVAL);
            gd.setColor(color);
            boolean sel = (color | 0xFF000000) == (current | 0xFF000000);
            gd.setStroke(dp(sel ? 4 : 2), sel ? getColor(R.color.accent) : 0xFF777777);
            dot.setBackground(gd);
            cell.addView(dot, new LinearLayout.LayoutParams(dp(40), dp(40)));
            TextView name = text(Looks.COLOR_NAMES[i], 11, sel);
            name.setGravity(Gravity.CENTER);
            cell.addView(name);
            cell.setOnClickListener(v -> {
                onPick.accept(color);
                if (holder[0] != null) holder[0].dismiss();
                changed();
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        holder[0] = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(grid)
                .setNeutralButton("Personalizzato…", (d, w) -> chooseHex(title, current, onPick))
                .setNegativeButton("Annulla", null)
                .show();
    }

    private void chooseHex(String title, int current, IntConsumer onPick) {
        EditText e = field(new EditText(this), null);
        e.setSingleLine(true);
        e.setText(Looks.hex(current));
        e.setSelection(e.getText().length());
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        new AlertDialog.Builder(this)
                .setTitle(title + " (#RRGGBB)")
                .setView(padded(e))
                .setPositiveButton("Usa", (d, w) -> {
                    String s = e.getText().toString().trim();
                    if (!s.startsWith("#")) s = "#" + s;
                    try {
                        onPick.accept(Color.parseColor(s) | 0xFF000000);
                        changed();
                    } catch (IllegalArgumentException ex) {
                        toast("Colore non valido. Esempio: #FFEE00");
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    private void chooseFont() {
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_list_item_single_choice, Looks.FONT_LABELS) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof TextView) ((TextView) v).setTypeface(Looks.font(position));
                return v;
            }
        };
        new AlertDialog.Builder(this)
                .setTitle("Font")
                .setSingleChoiceItems(adapter, store.font(), (d, which) -> {
                    store.setFont(which);
                    d.dismiss();
                    changed();
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    // ---- Scelta delle app (che distraggono / escluse) ----

    private static final class AppEntry {
        final String pkg;
        final String label;

        AppEntry(String pkg, String label) {
            this.pkg = pkg;
            this.label = label;
        }
    }

    private List<AppEntry> launcherApps(boolean includeSelf) {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(main, 0);
        Set<String> seen = new HashSet<>();
        List<AppEntry> out = new ArrayList<>();
        for (ResolveInfo ri : infos) {
            String pkg = ri.activityInfo.packageName;
            boolean self = pkg.equals(getPackageName());
            if ((self && !includeSelf) || !seen.add(pkg)) continue;
            String label = String.valueOf(ri.loadLabel(pm));
            out.add(new AppEntry(pkg, self ? label + " (questa app)" : label));
        }
        return out;
    }

    private int countInstalled(Set<String> chosen) {
        int n = 0;
        for (AppEntry a : launcherApps(true)) if (chosen.contains(a.pkg)) n++;
        return n;
    }

    /** excluded = true → app escluse, false → app che distraggono. */
    private void chooseApps(boolean excluded) {
        Set<String> chosen = excluded ? store.excludedApps() : store.distractingApps();
        Set<String> other = excluded ? store.distractingApps() : store.excludedApps();
        List<AppEntry> apps = launcherApps(excluded);
        Collections.sort(apps, (a, b) -> {
            boolean ca = chosen.contains(a.pkg), cb = chosen.contains(b.pkg);
            if (ca != cb) return ca ? -1 : 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        String[] labels = new String[apps.size()];
        boolean[] checked = new boolean[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            labels[i] = apps.get(i).label;
            checked[i] = chosen.contains(apps.get(i).pkg);
        }
        new AlertDialog.Builder(this)
                .setTitle(excluded ? "Dove la lista non deve comparire" : "App che ti distraggono")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Salva", (d, w) -> {
                    // Mantiene le app scelte ma non installate, aggiorna quelle mostrate
                    Set<String> result = new HashSet<>(chosen);
                    int clash = 0;
                    for (int i = 0; i < apps.size(); i++) {
                        if (checked[i]) {
                            result.add(apps.get(i).pkg);
                            if (other.contains(apps.get(i).pkg)) clash++;
                        } else {
                            result.remove(apps.get(i).pkg);
                        }
                    }
                    if (excluded) store.setExcludedApps(result);
                    else store.setDistractingApps(result);
                    if (clash > 0) {
                        toast(clash == 1 ? "Un'app è sia «che distrae» sia «esclusa»: vince «esclusa»."
                                : clash + " app sono sia «che distraggono» sia «escluse»: vince «escluse».");
                    }
                    changed();
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    // ---- Spegnere la lista: si deve scegliere quando essere avvisati ----

    private void showReminderChooser(boolean alreadyOff) {
        Calendar now = Calendar.getInstance();
        final List<String> labels = new ArrayList<>();
        final List<Long> times = new ArrayList<>();
        long n = now.getTimeInMillis();

        labels.add("Tra 30 minuti");
        times.add(n + 30 * 60_000L);
        labels.add("Tra 1 ora");
        times.add(n + 60 * 60_000L);
        labels.add("Tra 2 ore");
        times.add(n + 2 * 60 * 60_000L);

        Calendar evening = atHour(now, 19);
        if (evening.getTimeInMillis() - n > 60 * 60_000L) {
            labels.add("Stasera alle 19:00");
            times.add(evening.getTimeInMillis());
        }
        Calendar morning = atHour(now, 8);
        if (morning.getTimeInMillis() <= n) {
            morning.add(Calendar.DAY_OF_YEAR, 1);
            labels.add("Domattina alle 8:00");
        } else {
            labels.add("Stamattina alle 8:00");
        }
        times.add(morning.getTimeInMillis());

        labels.add("Scegli giorno e ora…");
        times.add(-1L);
        labels.add("Non scelgo: ricordamelo ogni 4 ore");
        times.add(0L);

        new AlertDialog.Builder(this)
                .setTitle(alreadyOff ? "Quando vuoi il promemoria?" : "Spegni la lista: quando ti ricordo di riaccenderla?")
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    long at = times.get(which);
                    if (at == -1L) pickDateTime(alreadyOff);
                    else disableWithReminder(at);
                })
                .setNegativeButton(alreadyOff ? "Annulla" : "Annulla, la lascio accesa", null)
                .show();
    }

    private static Calendar atHour(Calendar base, int hour) {
        Calendar c = (Calendar) base.clone();
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    private void pickDateTime(boolean alreadyOff) {
        Calendar now = Calendar.getInstance();
        DatePickerDialog dp = new DatePickerDialog(this, (view, y, m, d) -> {
            Calendar defT = Calendar.getInstance();
            defT.add(Calendar.HOUR_OF_DAY, 1);
            new TimePickerDialog(this, (tv, h, min) -> {
                Calendar c = Calendar.getInstance();
                c.set(y, m, d, h, min, 0);
                c.set(Calendar.MILLISECOND, 0);
                if (c.getTimeInMillis() <= System.currentTimeMillis()) {
                    toast("Scegli un momento nel futuro.");
                    pickDateTime(alreadyOff);
                } else {
                    disableWithReminder(c.getTimeInMillis());
                }
            }, defT.get(Calendar.HOUR_OF_DAY), 0, true).show();
        }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH));
        dp.getDatePicker().setMinDate(now.getTimeInMillis() - 1000);
        dp.show();
    }

    /** at = 0 → promemoria automatico ogni 4 ore. */
    private void disableWithReminder(long at) {
        store.setEnabled(false);
        store.endPause();
        Reminders.onListDisabled(this, at);
        changed();
        long when = store.reminderAt();
        toast("Lista spenta. Ti avviso " + formatWhen(when) + (at == 0 ? " (poi ogni 4 ore)." : "."));
    }

    private void enableList() {
        store.setEnabled(true);
        Reminders.onListEnabled(this);
        changed();
    }

    // =====================================================================
    // Utilità di interfaccia
    // =====================================================================

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout hrow() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private static void detach(View v) {
        if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
    }

    private TextView text(String s, float sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(Ui.TEXT);
        t.setLineSpacing(0, 1.1f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView hint(String s) {
        TextView t = text(s, 13, false);
        t.setTextColor(Ui.MUTED);
        t.setPadding(0, dp(6), 0, dp(8));
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, 13, true);
        t.setTextColor(Ui.MUTED);
        t.setPadding(0, dp(14), 0, dp(8));
        return t;
    }

    private TextView section(String s) {
        TextView t = text(s.toUpperCase(Locale.ITALY), 12, true);
        t.setTextColor(Ui.MUTED);
        t.setLetterSpacing(0.08f);
        t.setPadding(dp(4), dp(22), 0, dp(10));
        return t;
    }

    private View emptyState(String emoji, String title, String body) {
        LinearLayout c = card(CARD);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(24), dp(28), dp(24), dp(24));
        c.addView(text(emoji, 34, false));
        TextView t = text(title, 17, true);
        t.setPadding(0, dp(8), 0, 0);
        c.addView(t);
        TextView b = hint(body);
        b.setGravity(Gravity.CENTER);
        c.addView(b);
        return c;
    }

    private View divider(int insetLeft) {
        View d = new View(this);
        d.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.75f)));
        p.leftMargin = insetLeft;
        d.setLayoutParams(p);
        return d;
    }

    private TextView chevron() {
        TextView c = text("›", 24, false);
        c.setTextColor(Ui.MUTED);
        c.setPadding(dp(8), 0, 0, dp(2));
        return c;
    }

    private RadioButton radio(String s) {
        RadioButton r = new RadioButton(this);
        r.setId(View.generateViewId());
        r.setText(s);
        r.setTextColor(Ui.TEXT);
        r.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        r.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Ui.ACCENT, Ui.MUTED}));
        r.setPadding(dp(4), dp(8), 0, dp(8));
        return r;
    }

    /** Campo di testo arrotondato, senza la riga sotto. */
    private EditText field(EditText e, String hint) {
        e.setBackground(Ui.round(Ui.SURFACE2, dp(14)));
        e.setPadding(dp(16), dp(12), dp(16), dp(12));
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.MUTED);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        if (hint != null) e.setHint(hint);
        return e;
    }

    private View padded(View v) {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(v);
        return wrap;
    }

    /** Riga d'impostazione: nome e valore attuale a sinistra, freccia a destra. */
    private View setting(String name, String value, View.OnClickListener l) {
        LinearLayout row = hrow();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        row.setBackground(Ui.ripple(null));
        LinearLayout col = vertical();
        col.addView(text(name, 16, false));
        TextView v = text(value, 13.5f, false);
        v.setTextColor(Ui.MUTED);
        v.setPadding(0, dp(2), 0, 0);
        col.addView(v);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(chevron());
        row.setOnClickListener(l);
        return row;
    }

    private View switchRow(String label, boolean checked, BoolConsumer onChange) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        sw.setTextColor(Ui.TEXT);
        sw.setChecked(checked);
        sw.setPadding(0, dp(12), 0, dp(12));
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{Ui.ACCENT, 0xFFC4C9D0}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{Ui.alpha(Ui.ACCENT, 0x80), 0xFF3A3F48}));
        sw.setSwitchPadding(dp(16));
        sw.setOnCheckedChangeListener((b, on) -> onChange.accept(on));
        return sw;
    }

    /** Pulsante secondario, largo quanto lo spazio. */
    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Ui.TEXT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setStateListAnimator(null);
        b.setBackground(Ui.ripple(Ui.round(Ui.SURFACE2, dp(14))));
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setPadding(dp(16), dp(10), dp(16), dp(10));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(8);
        b.setLayoutParams(p);
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    /** Pulsante principale (giallo). */
    private Button primaryButton(String label, View.OnClickListener l) {
        Button b = button(label, l);
        b.setTextColor(Ui.ON_ACCENT);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setBackground(Ui.ripple(Ui.round(Ui.ACCENT, dp(16))));
        b.setMinHeight(dp(54));
        b.setMinimumHeight(dp(54));
        ((LinearLayout.LayoutParams) b.getLayoutParams()).topMargin = dp(12);
        return b;
    }

    /** Pillola piccola, per azioni rapide affiancate. */
    private TextView chip(String label, boolean primary, View.OnClickListener l) {
        TextView c = text(label, 14, true);
        c.setTextColor(primary ? Ui.ON_ACCENT : Ui.TEXT);
        c.setBackground(Ui.ripple(Ui.round(primary ? Ui.ACCENT : Ui.SURFACE2, dp(100))));
        c.setPadding(dp(14), dp(8), dp(14), dp(8));
        c.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.rightMargin = dp(8);
        c.setLayoutParams(p);
        c.setOnClickListener(l);
        return c;
    }

    /** Pulsanti dei giorni nel reminder: pieni quando scelti. */
    private void styleDay(ToggleButton tb) {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_checked},
                new InsetDrawable(Ui.ripple(Ui.round(Ui.ACCENT, dp(12))), dp(3)));
        bg.addState(new int[]{}, new InsetDrawable(Ui.ripple(Ui.round(Ui.SURFACE2, dp(12))), dp(3)));
        tb.setBackground(bg);
        tb.setStateListAnimator(null);
        tb.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Ui.ON_ACCENT, Ui.TEXT}));
        tb.setTypeface(Typeface.DEFAULT_BOLD);
        tb.setMinHeight(dp(44));
        tb.setMinimumHeight(dp(44));
    }

    private LinearLayout card(int kind) {
        LinearLayout c = vertical();
        if (kind == CARD_WARN) {
            c.setBackground(Ui.round(Ui.alpha(Ui.AMBER, 0x1F), dp(20), dp(1), Ui.alpha(Ui.AMBER, 0x55)));
        } else if (kind == CARD_ACCENT) {
            c.setBackground(Ui.round(Ui.alpha(Ui.ACCENT, 0x14), dp(20), dp(1), Ui.alpha(Ui.ACCENT, 0x45)));
        } else {
            c.setBackground(Ui.round(Ui.SURFACE, dp(20)));
        }
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private static String mmss(long ms) {
        long s = (ms + 999) / 1000;
        return String.format(Locale.ITALY, "%d:%02d", s / 60, s % 60);
    }

    private static String hhmm(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return String.format(Locale.ITALY, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    static String formatWhen(long t) {
        Calendar now = Calendar.getInstance();
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        String time = hhmm(t);
        int dT = Store.dayKey(t);
        if (dT == Store.dayKey(now.getTimeInMillis())) return "oggi alle " + time;
        now.add(Calendar.DAY_OF_YEAR, 1);
        if (dT == Store.dayKey(now.getTimeInMillis())) return "domani alle " + time;
        String day = ReminderRules.DAY_SHORT[ReminderRules.dayIndex(c.get(Calendar.DAY_OF_WEEK))].toLowerCase(Locale.ITALY);
        return String.format(Locale.ITALY, "%s %02d/%02d alle %s", day, c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, time);
    }
}
