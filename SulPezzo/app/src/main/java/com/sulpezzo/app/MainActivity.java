package com.sulpezzo.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {

    static final String EXTRA_REACTIVATE = "com.sulpezzo.app.REACTIVATE";
    private static final int REQ_NOTIF = 1;

    private Store store;
    private TextView statusView;
    private LinearLayout permsBox;
    private LinearLayout listBox;
    private LinearLayout restBox;
    private EditText input;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean lastPaused;
    private final Runnable periodic = new Runnable() {
        @Override
        public void run() {
            boolean paused = store.isPaused(System.currentTimeMillis());
            if (paused != lastPaused) refreshAll();
            else statusView.setText(statusText());
            handler.postDelayed(this, 10_000);
        }
    };

    // =====================================================================
    // Ciclo di vita
    // =====================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = Store.get(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = vertical();
        int p = dp(20);
        root.setPadding(p, p, p, dp(40));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- Intestazione ---
        TextView title = text(getString(R.string.app_name), 30, true);
        root.addView(title);
        statusView = text("", 15, false);
        statusView.setAlpha(0.8f);
        statusView.setPadding(0, dp(4), 0, dp(16));
        root.addView(statusView);

        permsBox = vertical();
        root.addView(permsBox);

        // --- Aggiungi voce ---
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        input = new EditText(this);
        input.setHint("Cosa devi fare?");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        input.setOnEditorActionListener((v, actionId, event) -> {
            addFromInput();
            return true;
        });
        addRow.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button addBtn = button("Aggiungi", v -> addFromInput());
        addRow.addView(addBtn);
        root.addView(addRow);

        listBox = vertical();
        root.addView(listBox);
        restBox = vertical();
        root.addView(restBox);

        setContentView(scroll);
        setupEdgeToEdge(scroll);

        handleIntent(getIntent());
        maybeAskNotifications();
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
        refreshAll();
        OverlayService.sync(this);
        handler.removeCallbacks(periodic);
        handler.postDelayed(periodic, 10_000);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(periodic);
        super.onPause();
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

    private void setupEdgeToEdge(View content) {
        if (Build.VERSION.SDK_INT < 30) return;
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsController ic = getWindow().getInsetsController();
        if (ic != null) {
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            ic.setSystemBarsAppearance(night ? 0 : light, light);
        }
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets b = insets.getInsets(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.ime()
                    | WindowInsets.Type.displayCutout());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return WindowInsets.CONSUMED;
        });
    }

    // =====================================================================
    // Contenuto
    // =====================================================================

    private void refreshAll() {
        lastPaused = store.isPaused(System.currentTimeMillis());
        statusView.setText(statusText());
        buildPerms();
        buildList();
        buildRest();
    }

    private String statusText() {
        long now = System.currentTimeMillis();
        int n = store.todos().size();
        if (!Perms.canDrawOverlays(this)) return "⚠️ Manca il permesso per mostrare la lista sopra le altre app.";
        if (!store.isEnabled()) {
            long at = store.reminderAt();
            return "Lista spenta." + (at > 0 ? " Prossimo promemoria " + formatWhen(at) + "." : "");
        }
        if (n == 0) return "Nessuna voce: lo schermo è libero.";
        if (store.isPaused(now)) return "In pausa fino alle " + hhmm(store.pauseUntil()) + ".";
        return n == 1 ? "Lista attiva: 1 cosa da fare sullo schermo." : "Lista attiva: " + n + " cose da fare sullo schermo.";
    }

    // ---- Permessi mancanti ----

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
                    "Servono per ricordarti di riaccendere la lista quando la spegni.",
                    "Attiva", v -> askNotifications()));
        }
        if (store.aggressive() && !Perms.hasUsageAccess(this)) {
            permsBox.addView(permCard("Accesso ai dati di utilizzo",
                    "Per la modalità aggressiva: serve a capire quando apri un'app che ti distrae. "
                            + "Cerca «Sul Pezzo» nella lista e attivalo.",
                    "Apri impostazioni", v -> openSettings(
                            new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + getPackageName())),
                            new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))));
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
        LinearLayout card = card(0x33FFB300);
        card.addView(text("⚠️ " + title, 16, true));
        TextView b = text(body, 14, false);
        b.setPadding(0, dp(4), 0, dp(8));
        card.addView(b);
        card.addView(button(action, onClick));
        return card;
    }

    // ---- Lista delle voci ----

    private void addFromInput() {
        String t = input.getText().toString().trim();
        if (t.isEmpty()) return;
        store.addTodo(t);
        input.setText("");
        refreshAll();
        OverlayService.sync(this);
    }

    private void buildList() {
        listBox.removeAllViews();
        List<Store.Todo> todos = store.todos();

        listBox.addView(section("Da fare (" + todos.size() + ")"));
        if (todos.isEmpty()) {
            TextView empty = text("Niente in lista. Aggiungi qualcosa qui sopra e comparirà sullo schermo, "
                    + "sopra qualsiasi app, finché non la segni come fatta.", 14, false);
            empty.setAlpha(0.7f);
            listBox.addView(empty);
        } else {
            TextView hint = text("Tocca una voce quando l'hai fatta. Tieni premuto per spostarla, modificarla o eliminarla.", 13, false);
            hint.setAlpha(0.6f);
            hint.setPadding(0, 0, 0, dp(8));
            listBox.addView(hint);

            LinearLayout card = card(0x1A808080);
            card.setPadding(0, dp(4), 0, dp(4));
            int visible = store.maxItems();
            for (int i = 0; i < todos.size(); i++) {
                card.addView(todoRow(todos.get(i), i < visible));
            }
            listBox.addView(card);
        }

        int done = store.doneToday();
        if (done > 0) {
            TextView d = text(done == 1 ? "✓ 1 cosa fatta oggi" : "✓ " + done + " cose fatte oggi", 14, true);
            d.setTextColor(getColor(R.color.accent));
            d.setPadding(0, dp(4), 0, 0);
            listBox.addView(d);
        }
    }

    private View todoRow(Store.Todo t, boolean onScreen) {
        LinearLayout row = vertical();
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            row.setBackgroundResource(tv.resourceId);
        }
        row.addView(text(t.text, 17, false));
        if (onScreen) {
            TextView sub = text("● sullo schermo", 12, false);
            sub.setTextColor(getColor(R.color.accent));
            row.addView(sub);
        }
        row.setOnClickListener(v -> confirmDone(t));
        row.setOnLongClickListener(v -> {
            showTodoMenu(t);
            return true;
        });
        return row;
    }

    private void confirmDone(Store.Todo t) {
        new AlertDialog.Builder(this)
                .setTitle("L'hai fatta davvero?")
                .setMessage("«" + t.text + "»")
                .setPositiveButton("Sì, fatta ✓", (d, w) -> {
                    store.completeTodo(t.id);
                    toast("Ottimo! 💪");
                    refreshAll();
                    OverlayService.sync(this);
                })
                .setNegativeButton("No, torno a farla", null)
                .show();
    }

    private void showTodoMenu(Store.Todo t) {
        String[] items = {"Sposta in cima", "Modifica", "Elimina (inserita per errore)"};
        new AlertDialog.Builder(this)
                .setTitle(t.text)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        store.moveToTop(t.id);
                        refreshAll();
                        OverlayService.sync(this);
                    } else if (which == 1) {
                        editTodo(t);
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("Eliminarla senza farla?")
                                .setMessage("Usalo solo se l'hai inserita per sbaglio. Se l'hai fatta, toccala e segnala come fatta.")
                                .setPositiveButton("Elimina", (d2, w2) -> {
                                    store.removeTodo(t.id);
                                    refreshAll();
                                    OverlayService.sync(this);
                                })
                                .setNegativeButton("Annulla", null)
                                .show();
                    }
                })
                .show();
    }

    private void editTodo(Store.Todo t) {
        EditText e = new EditText(this);
        e.setText(t.text);
        e.setSelection(t.text.length());
        e.setSingleLine(true);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(e);
        new AlertDialog.Builder(this)
                .setTitle("Modifica")
                .setView(wrap)
                .setPositiveButton("Salva", (d, w) -> {
                    String s = e.getText().toString().trim();
                    if (!s.isEmpty()) {
                        store.editTodo(t.id, s);
                        refreshAll();
                        OverlayService.sync(this);
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    // ---- Controlli e impostazioni ----

    private void buildRest() {
        restBox.removeAllViews();
        long now = System.currentTimeMillis();

        // Accendi / spegni / pausa
        restBox.addView(section("Controllo"));
        LinearLayout ctl = card(0x1A808080);
        if (store.isEnabled()) {
            if (store.isPaused(now)) {
                ctl.addView(text("In pausa fino alle " + hhmm(store.pauseUntil()) + ".", 14, false));
                ctl.addView(button("Riprendi ora", v -> {
                    store.endPause();
                    refreshAll();
                    OverlayService.sync(this);
                }));
            } else {
                int left = store.pausesLeftToday();
                Button pause = button(left > 0
                        ? "Pausa di " + Store.PAUSE_MINUTES + " min (" + left + (left == 1 ? " rimasta" : " rimaste") + " oggi)"
                        : "Pause finite per oggi", v -> {
                    if (store.startPause()) {
                        toast("Pausa fino alle " + hhmm(store.pauseUntil()));
                        refreshAll();
                        OverlayService.sync(this);
                    }
                });
                pause.setEnabled(left > 0);
                ctl.addView(pause);
            }
            ctl.addView(button("Spegni la lista…", v -> showReminderChooser(false)));
        } else {
            long at = store.reminderAt();
            if (at > 0) {
                ctl.addView(text("Prossimo promemoria " + formatWhen(at)
                        + (store.reminderChosen() ? "." : " (poi ogni 4 ore, mai tra mezzanotte e le 7)."), 14, false));
            }
            ctl.addView(button("Riaccendi la lista", v -> {
                enableList();
                toast("Lista riaccesa.");
            }));
            ctl.addView(button("Cambia orario del promemoria", v -> showReminderChooser(true)));
        }
        restBox.addView(ctl);

        // Aspetto
        restBox.addView(section("Aspetto"));
        LinearLayout look = card(0x1A808080);
        look.addView(preview());
        look.addView(button("Posizione: " + Store.POS_LABELS[clampPos(store.position())], v -> chooseSingle(
                "Posizione sullo schermo", Store.POS_LABELS, clampPos(store.position()), which -> store.setPosition(which))));
        look.addView(button("Voci visibili: " + store.maxItems(), v -> chooseSingle(
                "Quante voci mostrare", new String[]{"1", "2", "3", "4", "5"}, store.maxItems() - 1,
                which -> store.setMaxItems(which + 1))));
        look.addView(button("Testo: " + Store.TEXT_SIZE_LABELS[store.textSizeIndex()], v -> chooseSingle(
                "Dimensione del testo", Store.TEXT_SIZE_LABELS, store.textSizeIndex(), which -> store.setTextSizeIndex(which))));
        restBox.addView(look);

        // Modalità aggressiva
        restBox.addView(section("Modalità aggressiva"));
        LinearLayout agg = card(0x1A808080);
        Switch sw = new Switch(this);
        sw.setText("Attiva");
        sw.setTextSize(16);
        sw.setChecked(store.aggressive());
        sw.setOnCheckedChangeListener((b, on) -> {
            store.setAggressive(on);
            refreshAll();
            OverlayService.sync(this);
        });
        agg.addView(sw);
        TextView desc = text("Quando apri un'app che ti distrae, la lista diventa grande, va al centro dello schermo "
                + "e ti ricorda che non dovresti essere lì.", 14, false);
        desc.setAlpha(0.75f);
        desc.setPadding(0, dp(4), 0, dp(4));
        agg.addView(desc);
        agg.addView(button("App che distraggono (" + countInstalledDistracting() + ")", v -> chooseApps()));
        restBox.addView(agg);

        TextView info = text("Le voci spariscono dallo schermo solo quando le segni come fatte qui. "
                + "La notifica fissa la chiede Android per tenere attivo l'overlay.", 12, false);
        info.setAlpha(0.55f);
        info.setPadding(0, dp(16), 0, 0);
        restBox.addView(info);
    }

    private View preview() {
        FrameLayout box = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF3A4A5C, 0xFFD8D8D8});
        bg.setCornerRadius(dp(12));
        box.setBackground(bg);
        box.setMinimumHeight(dp(120));
        box.setPadding(dp(8), dp(8), dp(8), dp(8));

        OutlineTextView ov = new OutlineTextView(this);
        List<Store.Todo> todos = store.todos();
        StringBuilder sb = new StringBuilder();
        int max = store.maxItems();
        if (todos.isEmpty()) {
            sb.append("• Esempio di cosa da fare");
        } else {
            for (int i = 0; i < Math.min(max, todos.size()); i++) {
                if (i > 0) sb.append('\n');
                sb.append("• ").append(todos.get(i).text);
            }
            if (todos.size() > max) sb.append("\n+").append(todos.size() - max).append(todos.size() - max == 1 ? " altra" : " altre");
        }
        int pos = clampPos(store.position());
        ov.setText(sb.toString());
        ov.setTextSizePx(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, store.textSizeSp(), getResources().getDisplayMetrics()));
        ov.setAlignment(OverlayService.alignmentFor(pos));
        ov.setAlpha(0.8f);
        int g;
        switch (pos) {
            case Store.POS_TOP_CENTER: g = Gravity.TOP | Gravity.CENTER_HORIZONTAL; break;
            case Store.POS_TOP_RIGHT: g = Gravity.TOP | Gravity.END; break;
            case Store.POS_CENTER: g = Gravity.CENTER; break;
            case Store.POS_BOTTOM_LEFT: g = Gravity.BOTTOM | Gravity.START; break;
            case Store.POS_BOTTOM_CENTER: g = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL; break;
            case Store.POS_BOTTOM_RIGHT: g = Gravity.BOTTOM | Gravity.END; break;
            default: g = Gravity.TOP | Gravity.START;
        }
        box.addView(ov, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, g));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        box.setLayoutParams(lp);
        return box;
    }

    private static int clampPos(int p) {
        return Math.max(0, Math.min(Store.POS_LABELS.length - 1, p));
    }

    private interface IntConsumer {
        void accept(int v);
    }

    private void chooseSingle(String title, String[] items, int checked, IntConsumer onPick) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(items, checked, (d, which) -> {
                    onPick.accept(which);
                    d.dismiss();
                    refreshAll();
                    OverlayService.sync(this);
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    // ---- Scelta delle app che distraggono ----

    private static final class AppEntry {
        final String pkg;
        final String label;

        AppEntry(String pkg, String label) {
            this.pkg = pkg;
            this.label = label;
        }
    }

    private List<AppEntry> launcherApps() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(main, 0);
        Set<String> seen = new HashSet<>();
        List<AppEntry> out = new ArrayList<>();
        for (ResolveInfo ri : infos) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
            out.add(new AppEntry(pkg, String.valueOf(ri.loadLabel(pm))));
        }
        return out;
    }

    private int countInstalledDistracting() {
        Set<String> chosen = store.distractingApps();
        int n = 0;
        for (AppEntry a : launcherApps()) if (chosen.contains(a.pkg)) n++;
        return n;
    }

    private void chooseApps() {
        Set<String> chosen = store.distractingApps();
        List<AppEntry> apps = launcherApps();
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
                .setTitle("App che ti distraggono")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Salva", (d, w) -> {
                    // Mantiene le app predefinite non installate, aggiorna quelle mostrate
                    Set<String> result = new HashSet<>(chosen);
                    for (int i = 0; i < apps.size(); i++) {
                        if (checked[i]) result.add(apps.get(i).pkg);
                        else result.remove(apps.get(i).pkg);
                    }
                    store.setDistractingApps(result);
                    refreshAll();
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
        refreshAll();
        OverlayService.sync(this);
        long when = store.reminderAt();
        toast("Lista spenta. Ti avviso " + formatWhen(when) + (at == 0 ? " (poi ogni 4 ore)." : "."));
    }

    private void enableList() {
        store.setEnabled(true);
        Reminders.onListEnabled(this);
        refreshAll();
        OverlayService.sync(this);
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

    private TextView text(String s, float sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView section(String s) {
        TextView t = text(s, 18, true);
        t.setPadding(0, dp(20), 0, dp(8));
        return t;
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout card(int color) {
        LinearLayout c = vertical();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(16));
        c.setBackground(bg);
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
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
        return String.format(Locale.ITALY, "il %02d/%02d alle %s", c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1, time);
    }
}
