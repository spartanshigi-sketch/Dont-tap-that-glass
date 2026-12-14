package com.sulpezzo.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Tutti i dati dell'app, salvati in SharedPreferences. */
public final class Store {

    // ---- Posizioni dell'overlay: griglia 3×3 ----
    public static final int POS_TOP_LEFT = 0;
    public static final int POS_TOP_CENTER = 1;
    public static final int POS_TOP_RIGHT = 2;
    public static final int POS_MID_LEFT = 3;
    public static final int POS_CENTER = 4;
    public static final int POS_MID_RIGHT = 5;
    public static final int POS_BOTTOM_LEFT = 6;
    public static final int POS_BOTTOM_CENTER = 7;
    public static final int POS_BOTTOM_RIGHT = 8;
    public static final String[] POS_LABELS = {
            "In alto a sinistra", "In alto al centro", "In alto a destra",
            "A metà, a sinistra", "Al centro", "A metà, a destra",
            "In basso a sinistra", "In basso al centro", "In basso a destra"
    };
    /** Le 7 posizioni della versione 1.x, nell'ordine in cui erano salvate. */
    private static final int[] OLD_POS_TO_NEW = {0, 1, 2, 4, 6, 7, 8};

    static int row(int pos) {
        return pos / 3;
    }

    static int col(int pos) {
        return pos % 3;
    }

    // ---- Dimensioni testo ----
    public static final int[] TEXT_SIZES_SP = {14, 18, 22, 27, 33, 40, 48, 60, 72};
    public static final String[] TEXT_SIZE_LABELS = {
            "Piccolo", "Normale", "Grande", "Enorme", "Gigante", "Colossale", "Titanico", "Esagerato", "Fuori di testa"};
    private static final int[] OLD_TEXT_SIZES_SP = {18, 22, 27, 33};

    // ---- Distanza dal bordo (per le posizioni in alto e in basso) ----
    /** Frazione dell'altezza dello schermo tra il bordo e il testo. */
    public static final float[] EDGE_FRACTIONS = {0f, 1f / 16, 0.125f, 0.25f, 1f / 3};
    public static final String[] EDGE_LABELS = {
            "Attaccato al bordo", "Appena staccato (1/16)", "Un po' staccato (1/8)",
            "A un quarto dello schermo", "A un terzo dello schermo"};
    private static final float[] OLD_EDGE_FRACTIONS = {0f, 0.125f, 0.25f};

    // ---- Quante voci mostrare (0 = tutte). I reminder attivi si vedono sempre. ----
    public static final int[] MAX_VISIBLE = {1, 2, 3, 5, 8, 12, 20, 0};
    public static final String[] MAX_VISIBLE_LABELS = {
            "1 (una cosa alla volta)", "2", "3", "5", "8", "12", "20", "Tutte"};

    // ---- Movimento ----
    public static final int MOTION_FIXED = 0;
    public static final int MOTION_BOUNCE = 1;
    public static final int MOTION_FADE = 2;
    public static final int MOTION_FADE_JUMP = 3;
    public static final String[] MOTION_LABELS = {
            "Ferma",
            "Rimbalza per lo schermo (tipo logo DVD)",
            "Appare e scompare (dissolvenza)",
            "Appare e scompare, ogni volta in un punto diverso"};
    public static final String[] SPEED_LABELS = {"Lenta", "Media", "Veloce"};

    // ---- Tolleranza prima della modalità aggressiva (minuti cumulativi) ----
    public static final long[] BUDGET_MS = {0, 60_000, 120_000, 300_000, 600_000, 1_200_000, 1_800_000};
    public static final boolean[] BUDGET_PER_DAY = {false, false, false, false, true, true, true};
    public static final String[] BUDGET_LABELS = {
            "Nessuna: scatta subito",
            "1 minuto ogni ora", "2 minuti ogni ora", "5 minuti ogni ora",
            "10 minuti al giorno", "20 minuti al giorno", "30 minuti al giorno"};

    // ---- Tipo di modalità aggressiva ----
    public static final int AGGR_STANDARD = 0;
    public static final int AGGR_ASK = 1;
    public static final int AGGR_SUPER = 2;
    public static final String[] AGGR_LABELS = {"Standard", "Sei sicuro?", "Super aggressiva 🚨"};
    public static final String[] AGGR_CHOICES = {
            "Standard: la lista diventa grande, al centro",
            "Sei sicuro?: ti chiede se vuoi davvero entrare; se dici sì, l'app è usabile",
            "Super aggressiva: cartelli, lampeggianti, sirena; l'app non si può usare"};

    // ---- Minuti guadagnati: ogni voce fatta aggiunge minuti alla tolleranza di oggi ----
    public static final int[] EARN_MINUTES = {0, 2, 5, 10, 15};
    public static final String[] EARN_LABELS = {"Spento", "2 minuti", "5 minuti", "10 minuti", "15 minuti"};
    /** Valgono solo le voci rimaste in lista almeno questo tempo (niente "aggiungi e spunta" per barare). */
    public static final long EARN_MIN_AGE_MS = 15 * 60_000L;

    // ---- Pausa ----
    public static final int PAUSE_MINUTES = 30;
    public static final int PAUSES_PER_DAY = 3;

    /** App che di solito fanno perdere tempo: preselezionate per la modalità aggressiva. */
    public static final Set<String> DEFAULT_DISTRACTING = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "com.instagram.android",
            "com.instagram.barcelona",          // Threads
            "com.zhiliaoapp.musically",         // TikTok
            "com.ss.android.ugc.trill",         // TikTok (alcune regioni)
            "com.google.android.youtube",
            "com.facebook.katana",
            "com.twitter.android",              // X
            "com.reddit.frontpage",
            "com.snapchat.android",
            "tv.twitch.android.app",
            "com.pinterest",
            "com.netflix.mediaclient",
            "com.amazon.avod.thirdpartyclient", // Prime Video
            "com.disney.disneyplus",
            "com.king.candycrushsaga"
    )));

    public static final class Todo {
        public final long id;
        public final String text;
        /** Quando è stata aggiunta (per le voci che invecchiano). */
        public final long created;
        /** Se è un "primo passo": il testo della voce grande da cui viene ("" altrimenti). */
        public final String stepOf;
        /** Ultima volta che l'app ha chiesto il primo passo per questa voce (0 = mai). */
        public final long stepAskedAt;

        public Todo(long id, String text, long created) {
            this(id, text, created, "", 0);
        }

        public Todo(long id, String text, long created, String stepOf, long stepAskedAt) {
            this.id = id;
            this.text = text;
            this.created = created;
            this.stepOf = stepOf == null ? "" : stepOf;
            this.stepAskedAt = stepAskedAt;
        }

        public boolean isStep() {
            return !stepOf.isEmpty();
        }

        /** Da quanti giorni di calendario è in lista (0 = aggiunta oggi). */
        public int ageDays(long now) {
            return Days.between(created, now);
        }
    }

    /** Un reminder: compare a una data e ora precise, oppure ogni settimana in certi giorni. */
    public static final class Reminder {
        public static final int ONCE = 0;
        public static final int WEEKLY = 1;
        /** Compare nella lista, con il colore complementare. */
        public static final int SHOW_INLINE = 0;
        /** Per qualche minuto copre la lista (si vede solo lui), poi resta nella lista. */
        public static final int SHOW_TAKEOVER = 1;
        public static final int[] TAKEOVER_MINUTES = {1, 5, 15, 30, 60};

        public long id;
        public String text = "";
        public int kind = ONCE;
        /** Solo ONCE: quando. */
        public long onceAt;
        /** Solo WEEKLY: giorni (lunedì = bit 0) e ora (minuti dalla mezzanotte). */
        public int days = ReminderRules.ALL_DAYS;
        public int minuteOfDay = 9 * 60;
        public int show = SHOW_INLINE;
        public int takeoverMin = 15;
        /** Prossima volta in cui scatta (0 = mai più). */
        public long nextAt;
        /** Da quando è sullo schermo (0 = non attivo). Resta finché non lo segni fatto. */
        public long activeSince;
        /** Fino a quando copre la lista (solo SHOW_TAKEOVER). */
        public long takeoverUntil;

        public boolean isActive() {
            return activeSince > 0;
        }

        public boolean isTakingOver(long now) {
            return isActive() && show == SHOW_TAKEOVER && takeoverUntil > now;
        }

        /** Prossima occorrenza dopo {@code after}, secondo le regole del reminder. */
        long computeNext(long after) {
            if (kind == ONCE) return onceAt > after ? onceAt : 0;
            return ReminderRules.nextWeekly(after, days, minuteOfDay);
        }

        public Reminder copy() {
            Reminder r = new Reminder();
            r.id = id;
            r.text = text;
            r.kind = kind;
            r.onceAt = onceAt;
            r.days = days;
            r.minuteOfDay = minuteOfDay;
            r.show = show;
            r.takeoverMin = takeoverMin;
            r.nextAt = nextAt;
            r.activeSince = activeSince;
            r.takeoverUntil = takeoverUntil;
            return r;
        }

        JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("text", text);
            o.put("kind", kind);
            o.put("onceAt", onceAt);
            o.put("days", days);
            o.put("min", minuteOfDay);
            o.put("show", show);
            o.put("takeoverMin", takeoverMin);
            o.put("nextAt", nextAt);
            o.put("activeSince", activeSince);
            o.put("takeoverUntil", takeoverUntil);
            return o;
        }

        static Reminder fromJson(JSONObject o) {
            Reminder r = new Reminder();
            r.id = o.optLong("id");
            r.text = o.optString("text", "");
            r.kind = o.optInt("kind", ONCE);
            r.onceAt = o.optLong("onceAt");
            r.days = o.optInt("days", ReminderRules.ALL_DAYS);
            r.minuteOfDay = o.optInt("min", 9 * 60);
            r.show = o.optInt("show", SHOW_INLINE);
            r.takeoverMin = o.optInt("takeoverMin", 15);
            r.nextAt = o.optLong("nextAt");
            r.activeSince = o.optLong("activeSince");
            r.takeoverUntil = o.optLong("takeoverUntil");
            return r;
        }
    }

    private static final String PREFS = "sulpezzo";
    private final SharedPreferences sp;
    private final String ownPackage;

    private Store(Context c) {
        sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        ownPackage = c.getPackageName();
    }

    public static Store get(Context c) {
        return new Store(c.getApplicationContext());
    }

    // =====================================================================
    // Voci
    // =====================================================================

    public List<Todo> todos() {
        List<Todo> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString("todos", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                long id = o.getLong("id");
                // Le voci della versione 1.x non hanno "created": l'id è l'istante in cui sono state aggiunte.
                out.add(new Todo(id, o.getString("text"), o.optLong("created", id),
                        o.optString("stepOf", ""), o.optLong("stepAskedAt", 0)));
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    private void saveTodos(List<Todo> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Todo t : list) {
                JSONObject o = new JSONObject();
                o.put("id", t.id);
                o.put("text", t.text);
                o.put("created", t.created);
                if (t.isStep()) o.put("stepOf", t.stepOf);
                if (t.stepAskedAt > 0) o.put("stepAskedAt", t.stepAskedAt);
                arr.put(o);
            }
        } catch (JSONException ignored) {
        }
        sp.edit().putString("todos", arr.toString()).apply();
    }

    public void addTodo(String text) {
        List<Todo> list = todos();
        long id = System.currentTimeMillis();
        for (Todo t : list) if (t.id >= id) id = t.id + 1;
        list.add(new Todo(id, text, System.currentTimeMillis()));
        saveTodos(list);
    }

    private long newTodoId(List<Todo> list) {
        long id = System.currentTimeMillis();
        for (Todo t : list) if (t.id >= id) id = t.id + 1;
        return id;
    }

    // ---- Primo passo ----

    /** Dopo quanti giorni in lista una voce merita la domanda "qual è il primo passo?". */
    public static final int STEP_AFTER_DAYS = 3;
    /** "Non ora" la rimanda di tanto. */
    public static final long STEP_SNOOZE_MS = 2 * 86_400_000L;

    /** La voce più vecchia che è ferma da almeno 3 giorni e per cui non abbiamo chiesto di recente (o null). */
    public Todo stepCandidate(long now) {
        Todo best = null;
        for (Todo t : todos()) {
            if (t.ageDays(now) < STEP_AFTER_DAYS) continue;
            if (t.stepAskedAt > 0 && now - t.stepAskedAt < STEP_SNOOZE_MS) continue;
            if (best == null || t.created < best.created) best = t;
        }
        return best;
    }

    /** "Non ora": non chiede più per un paio di giorni. */
    public void snoozeStep(long id) {
        List<Todo> list = todos();
        for (int i = 0; i < list.size(); i++) {
            Todo t = list.get(i);
            if (t.id == id) list.set(i, new Todo(t.id, t.text, t.created, t.stepOf, System.currentTimeMillis()));
        }
        saveTodos(list);
    }

    /** Aggiunge un passo in cima alla lista, legato alla voce grande {@code parentText}. */
    public void addStep(String parentText, String stepText, long parentId) {
        List<Todo> list = todos();
        long now = System.currentTimeMillis();
        // la voce grande non viene richiesta di nuovo per un po'
        for (int i = 0; i < list.size(); i++) {
            Todo t = list.get(i);
            if (t.id == parentId) list.set(i, new Todo(t.id, t.text, t.created, t.stepOf, now));
        }
        list.add(0, new Todo(newTodoId(list), stepText, now, parentText, 0));
        saveTodos(list);
    }

    /** La voce grande di un passo, se è ancora in lista (stesso testo). */
    public Todo findByText(String text) {
        for (Todo t : todos()) if (t.text.equals(text)) return t;
        return null;
    }

    public void removeTodo(long id) {
        List<Todo> list = todos();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == id) {
                list.remove(i);
                break;
            }
        }
        saveTodos(list);
    }

    public void editTodo(long id, String text) {
        List<Todo> list = todos();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == id) {
                Todo old = list.get(i);
                list.set(i, new Todo(id, text, old.created, old.stepOf, old.stepAskedAt));
                break;
            }
        }
        saveTodos(list);
    }

    public void moveToTop(long id) {
        List<Todo> list = todos();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == id) {
                Todo t = list.remove(i);
                list.add(0, t);
                break;
            }
        }
        saveTodos(list);
    }

    /**
     * Voce completata: la toglie, aggiorna il contatore di oggi e, se attivi, aggiunge i minuti guadagnati.
     * @return i millisecondi guadagnati (0 se nessuno)
     */
    public long completeTodo(long id) {
        long now = System.currentTimeMillis();
        long created = -1;
        for (Todo t : todos()) if (t.id == id) created = t.created;
        removeTodo(id);
        countDone();
        long earn = earnPerTodoMs();
        if (earn <= 0 || created < 0 || now - created < EARN_MIN_AGE_MS) return 0;
        sp.edit()
                .putInt("earnDay", dayKey(now))
                .putLong("earnedMs", earnedTodayMs(now) + earn)
                .putLong("earnSpentMs", earnSpentTodayMs(now))
                .apply();
        return earn;
    }

    private void countDone() {
        int today = dayKey(System.currentTimeMillis());
        int count = sp.getInt("doneDay", 0) == today ? sp.getInt("doneCount", 0) : 0;
        sp.edit().putInt("doneDay", today).putInt("doneCount", count + 1).apply();
    }

    public int doneToday() {
        int today = dayKey(System.currentTimeMillis());
        return sp.getInt("doneDay", 0) == today ? sp.getInt("doneCount", 0) : 0;
    }

    // =====================================================================
    // Reminder
    // =====================================================================

    public List<Reminder> reminders() {
        List<Reminder> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString("userRem", "[]"));
            for (int i = 0; i < arr.length(); i++) out.add(Reminder.fromJson(arr.getJSONObject(i)));
        } catch (JSONException ignored) {
        }
        return out;
    }

    private void saveReminders(List<Reminder> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Reminder r : list) arr.put(r.toJson());
        } catch (JSONException ignored) {
        }
        sp.edit().putString("userRem", arr.toString()).apply();
    }

    /** Reminder sullo schermo adesso, in ordine di comparsa. */
    public List<Reminder> activeReminders() {
        List<Reminder> out = new ArrayList<>();
        for (Reminder r : reminders()) if (r.isActive()) out.add(r);
        Collections.sort(out, (a, b) -> Long.compare(a.activeSince, b.activeSince));
        return out;
    }

    public boolean hasActiveReminders() {
        for (Reminder r : reminders()) if (r.isActive()) return true;
        return false;
    }

    /** Aggiunge o sostituisce (stesso id). Ricalcola la prossima occorrenza. */
    public void saveReminder(Reminder edited) {
        long now = System.currentTimeMillis();
        List<Reminder> list = reminders();
        Reminder r = edited.copy();
        if (r.id == 0) {
            long id = now;
            for (Reminder x : list) if (x.id >= id) id = x.id + 1;
            r.id = id;
        }
        r.nextAt = r.computeNext(now);
        boolean replaced = false;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == r.id) {
                // Se era già sullo schermo resta lì: l'utente lo toglie segnandolo fatto.
                Reminder old = list.get(i);
                r.activeSince = old.activeSince;
                r.takeoverUntil = r.show == Reminder.SHOW_TAKEOVER ? old.takeoverUntil : 0;
                list.set(i, r);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            r.activeSince = 0;
            r.takeoverUntil = 0;
            list.add(r);
        }
        saveReminders(list);
    }

    public void deleteReminder(long id) {
        List<Reminder> list = reminders();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == id) {
                list.remove(i);
                break;
            }
        }
        saveReminders(list);
    }

    /** Fatto: toglie il reminder dallo schermo. Uno singolo sparisce del tutto, uno periodico aspetta la prossima volta. */
    public void completeReminder(long id) {
        List<Reminder> list = reminders();
        for (int i = 0; i < list.size(); i++) {
            Reminder r = list.get(i);
            if (r.id != id) continue;
            if (r.kind == Reminder.ONCE && r.nextAt == 0) {
                list.remove(i);
            } else {
                r.activeSince = 0;
                r.takeoverUntil = 0;
            }
            break;
        }
        saveReminders(list);
        countDone();
    }

    /** Toglie subito la copertura (il reminder resta nella lista). */
    public void endTakeover(long id) {
        List<Reminder> list = reminders();
        for (Reminder r : list) if (r.id == id) r.takeoverUntil = 0;
        saveReminders(list);
    }

    /**
     * Fa scattare i reminder arrivati all'ora. Restituisce quelli appena scattati
     * (per la notifica). Un reminder già sullo schermo non viene duplicato.
     */
    public List<Reminder> fireDueReminders(long now) {
        List<Reminder> list = reminders();
        List<Reminder> fired = new ArrayList<>();
        boolean changed = false;
        for (Reminder r : list) {
            if (r.nextAt <= 0 || r.nextAt > now) continue;
            if (!r.isActive()) r.activeSince = r.nextAt;
            if (r.show == Reminder.SHOW_TAKEOVER) r.takeoverUntil = now + r.takeoverMin * 60_000L;
            r.nextAt = r.computeNext(now);
            fired.add(r);
            changed = true;
        }
        if (changed) saveReminders(list);
        return fired;
    }

    /** Dopo un cambio di ora o di fuso: ricalcola le prossime occorrenze. */
    public void recomputeReminderTimes(long now) {
        List<Reminder> list = reminders();
        for (Reminder r : list) {
            // Quelli "una volta" sono un istante preciso: non cambiano. Chiamare prima fireDueReminders.
            if (r.kind == Reminder.WEEKLY) r.nextAt = r.computeNext(now);
        }
        saveReminders(list);
    }

    /** Il prossimo momento in cui scatta un reminder (0 = nessuno). */
    public long nextReminderAt() {
        long best = 0;
        for (Reminder r : reminders()) {
            if (r.nextAt > 0 && (best == 0 || r.nextAt < best)) best = r.nextAt;
        }
        return best;
    }

    // =====================================================================
    // Lista accesa / spenta
    // =====================================================================

    public boolean isEnabled() {
        return sp.getBoolean("enabled", true);
    }

    public void setEnabled(boolean on) {
        SharedPreferences.Editor e = sp.edit().putBoolean("enabled", on);
        if (on) e.putLong("pauseUntil", 0);
        e.apply();
    }

    // =====================================================================
    // Aspetto
    // =====================================================================

    public int position() {
        int p = sp.getInt("pos9", -1);
        if (p < 0) {
            int old = sp.getInt("position", 0);
            p = (old >= 0 && old < OLD_POS_TO_NEW.length) ? OLD_POS_TO_NEW[old] : POS_TOP_LEFT;
        }
        return (p < 0 || p >= POS_LABELS.length) ? POS_TOP_LEFT : p;
    }

    public void setPosition(int p) {
        sp.edit().putInt("pos9", p).apply();
    }

    public float edgeFraction() {
        if (sp.contains("edgeFrac")) return sp.getFloat("edgeFrac", 0.25f);
        int i = sp.getInt("edgeIdx", 2);
        return (i < 0 || i >= OLD_EDGE_FRACTIONS.length) ? 0.25f : OLD_EDGE_FRACTIONS[i];
    }

    public int edgeIndex() {
        return nearest(EDGE_FRACTIONS, edgeFraction());
    }

    public void setEdgeIndex(int i) {
        sp.edit().putFloat("edgeFrac", EDGE_FRACTIONS[i]).apply();
    }

    public int textSizeSp() {
        if (sp.contains("textSp")) return sp.getInt("textSp", 22);
        int i = sp.getInt("textSizeIdx", 1);
        return (i < 0 || i >= OLD_TEXT_SIZES_SP.length) ? 22 : OLD_TEXT_SIZES_SP[i];
    }

    public int textSizeIndex() {
        int v = textSizeSp();
        int best = 0;
        for (int i = 0; i < TEXT_SIZES_SP.length; i++) {
            if (Math.abs(TEXT_SIZES_SP[i] - v) < Math.abs(TEXT_SIZES_SP[best] - v)) best = i;
        }
        return best;
    }

    public void setTextSizeIndex(int i) {
        sp.edit().putInt("textSp", TEXT_SIZES_SP[i]).apply();
    }

    /** Quante voci al massimo (0 = tutte). */
    public int maxVisible() {
        return sp.getInt("maxVisible", 0);
    }

    public int maxVisibleIndex() {
        int m = maxVisible();
        for (int i = 0; i < MAX_VISIBLE.length; i++) if (MAX_VISIBLE[i] == m) return i;
        return MAX_VISIBLE.length - 1;
    }

    public void setMaxVisibleIndex(int i) {
        sp.edit().putInt("maxVisible", MAX_VISIBLE[i]).apply();
    }

    public int textColor() {
        return sp.getInt("textColor", Looks.YELLOW);
    }

    public void setTextColor(int c) {
        sp.edit().putInt("textColor", c | 0xFF000000).apply();
    }

    public int font() {
        int f = sp.getInt("font", 0);
        return (f < 0 || f >= Looks.FONT_LABELS.length) ? 0 : f;
    }

    public void setFont(int f) {
        sp.edit().putInt("font", f).apply();
    }

    public boolean outlineOn() {
        return sp.getBoolean("outlineOn", true);
    }

    public void setOutlineOn(boolean on) {
        sp.edit().putBoolean("outlineOn", on).apply();
    }

    public int outlineColor() {
        return sp.getInt("outlineColor", 0xFF000000);
    }

    public void setOutlineColor(int c) {
        sp.edit().putInt("outlineColor", c | 0xFF000000).apply();
    }

    public int outlineWidthIndex() {
        int i = sp.getInt("outlineW", 1);
        return (i < 0 || i >= Looks.OUTLINE_WIDTHS.length) ? 1 : i;
    }

    public void setOutlineWidthIndex(int i) {
        sp.edit().putInt("outlineW", i).apply();
    }

    // ---- Voci che invecchiano ----

    /** Mostra in fondo a ogni voce da quanti giorni è in lista, es. "(3 gg)". */
    public boolean showDays() {
        return sp.getBoolean("showDays", true);
    }

    public void setShowDays(boolean on) {
        sp.edit().putBoolean("showDays", on).apply();
    }

    /** Le voci vecchie diventano un po' più grandi e sempre più rosse, giorno dopo giorno. */
    public boolean agingLook() {
        return sp.getBoolean("agingLook", true);
    }

    public void setAgingLook(boolean on) {
        sp.edit().putBoolean("agingLook", on).apply();
    }

    /** Riga "tempo perso oggi" sullo schermo (nell'app si vede sempre). */
    public boolean showWasted() {
        return sp.getBoolean("showWasted", true);
    }

    public void setShowWasted(boolean on) {
        sp.edit().putBoolean("showWasted", on).apply();
    }

    // ---- Movimento ----

    public int motion() {
        int m = sp.getInt("motion", MOTION_FIXED);
        return (m < 0 || m >= MOTION_LABELS.length) ? MOTION_FIXED : m;
    }

    public void setMotion(int m) {
        sp.edit().putInt("motion", m).apply();
    }

    public int motionSpeed() {
        int s = sp.getInt("motionSpeed", 1);
        return (s < 0 || s > 2) ? 1 : s;
    }

    public void setMotionSpeed(int s) {
        sp.edit().putInt("motionSpeed", s).apply();
    }

    /** Rimbalzo: cambia colore a ogni urto col bordo, come il logo DVD. */
    public boolean dvdColors() {
        return sp.getBoolean("dvdColors", false);
    }

    public void setDvdColors(boolean on) {
        sp.edit().putBoolean("dvdColors", on).apply();
    }

    /** Tenendo premuto il testo in movimento si ferma (e resta visibile). */
    public boolean holdToStop() {
        return sp.getBoolean("holdToStop", true);
    }

    public void setHoldToStop(boolean on) {
        sp.edit().putBoolean("holdToStop", on).apply();
    }

    // =====================================================================
    // Ore libere
    // =====================================================================

    public List<int[]> freeHours() {
        List<int[]> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString("freeHours", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONArray r = arr.getJSONArray(i);
                out.add(new int[]{r.getInt(0), r.getInt(1)});
            }
        } catch (JSONException ignored) {
        }
        Collections.sort(out, (a, b) -> Integer.compare(a[0], b[0]));
        return out;
    }

    public void setFreeHours(List<int[]> ranges) {
        JSONArray arr = new JSONArray();
        for (int[] r : ranges) arr.put(new JSONArray().put(r[0]).put(r[1]));
        sp.edit().putString("freeHours", arr.toString()).apply();
    }

    public boolean inFreeHours(long now) {
        return FreeHours.isFreeAt(now, freeHours());
    }

    // =====================================================================
    // App escluse: lì la lista non compare mai
    // =====================================================================

    public Set<String> excludedApps() {
        Set<String> s = sp.getStringSet("excluded", null);
        if (s == null) return new HashSet<>(Collections.singleton(ownPackage));
        return new HashSet<>(s);
    }

    public void setExcludedApps(Set<String> apps) {
        sp.edit().putStringSet("excluded", new HashSet<>(apps)).apply();
    }

    public boolean ownAppExcluded() {
        return excludedApps().contains(ownPackage);
    }

    // =====================================================================
    // Modalità aggressiva
    // =====================================================================

    public boolean aggressive() {
        return sp.getBoolean("aggressive", true);
    }

    public void setAggressive(boolean on) {
        sp.edit().putBoolean("aggressive", on).apply();
    }

    /** Standard, "Sei sicuro?" o super aggressiva. */
    public int aggressiveMode() {
        int m = sp.getInt("aggrMode", -1);
        if (m < 0) m = sp.getBoolean("superAggr", false) ? AGGR_SUPER : AGGR_STANDARD;
        return (m < 0 || m >= AGGR_LABELS.length) ? AGGR_STANDARD : m;
    }

    public void setAggressiveMode(int m) {
        sp.edit().putInt("aggrMode", m).apply();
    }

    /** Sirena e vibrazione nella modalità super aggressiva (solo con la suoneria attiva). */
    public boolean superSound() {
        return sp.getBoolean("superSound", true);
    }

    public void setSuperSound(boolean on) {
        sp.edit().putBoolean("superSound", on).apply();
    }

    public Set<String> distractingApps() {
        Set<String> s = sp.getStringSet("distracting", null);
        return s == null ? new HashSet<>(DEFAULT_DISTRACTING) : new HashSet<>(s);
    }

    public void setDistractingApps(Set<String> apps) {
        sp.edit().putStringSet("distracting", new HashSet<>(apps)).apply();
    }

    // ---- Tolleranza: minuti concessi (cumulativi) prima che scatti la modalità aggressiva ----

    public int budgetIndex() {
        int i = sp.getInt("budgetIdx", 0);
        return (i < 0 || i >= BUDGET_MS.length) ? 0 : i;
    }

    public void setBudgetIndex(int i) {
        sp.edit().putInt("budgetIdx", i).apply();
    }

    public long budgetMs() {
        return BUDGET_MS[budgetIndex()];
    }

    /** Ogni ora (o ogni giorno) i minuti ripartono da zero. */
    private long budgetBucket(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        long day = dayKey(now);
        return BUDGET_PER_DAY[budgetIndex()] ? day : day * 100 + c.get(Calendar.HOUR_OF_DAY);
    }

    public long budgetUsedMs(long now) {
        return sp.getLong("budgetKey", -1) == budgetBucket(now) ? sp.getLong("budgetUsed", 0) : 0;
    }

    /**
     * Consuma tempo concesso: prima la tolleranza normale (che si ricarica), poi i minuti guadagnati.
     */
    public void consumeTolerance(long now, long deltaMs) {
        long fromBudget = Math.min(deltaMs, budgetLeftMs(now));
        long rest = deltaMs - fromBudget;
        SharedPreferences.Editor e = sp.edit();
        if (fromBudget > 0) {
            e.putLong("budgetKey", budgetBucket(now)).putLong("budgetUsed", budgetUsedMs(now) + fromBudget);
        }
        if (rest > 0) {
            long spent = Math.min(earnedTodayMs(now), earnSpentTodayMs(now) + rest);
            e.putInt("earnDay", dayKey(now)).putLong("earnedMs", earnedTodayMs(now)).putLong("earnSpentMs", spent);
        }
        e.apply();
    }

    /** Tutto il tempo ancora concesso adesso: tolleranza normale + minuti guadagnati. */
    public long toleranceLeftMs(long now) {
        return budgetLeftMs(now) + earnedLeftMs(now);
    }

    // ---- Minuti guadagnati (si azzerano a mezzanotte) ----

    public int earnIndex() {
        int i = sp.getInt("earnIdx", 0);
        return (i < 0 || i >= EARN_MINUTES.length) ? 0 : i;
    }

    public void setEarnIndex(int i) {
        sp.edit().putInt("earnIdx", i).apply();
    }

    public long earnPerTodoMs() {
        return EARN_MINUTES[earnIndex()] * 60_000L;
    }

    public long earnedTodayMs(long now) {
        return sp.getInt("earnDay", 0) == dayKey(now) ? sp.getLong("earnedMs", 0) : 0;
    }

    private long earnSpentTodayMs(long now) {
        return sp.getInt("earnDay", 0) == dayKey(now) ? sp.getLong("earnSpentMs", 0) : 0;
    }

    public long earnedLeftMs(long now) {
        return Math.max(0, earnedTodayMs(now) - earnSpentTodayMs(now));
    }

    // ---- "Sei sicuro?": quante volte oggi hai rinunciato ad aprire un'app che distrae ----

    public int resistedToday() {
        return sp.getInt("resistDay", 0) == dayKey(System.currentTimeMillis()) ? sp.getInt("resistCount", 0) : 0;
    }

    public void addResisted() {
        sp.edit().putInt("resistDay", dayKey(System.currentTimeMillis())).putInt("resistCount", resistedToday() + 1).apply();
    }

    public long budgetLeftMs(long now) {
        return Math.max(0, budgetMs() - budgetUsedMs(now));
    }

    /** Quando la tolleranza si ricarica (inizio della prossima ora o di domani). */
    public long budgetRefillAt(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (BUDGET_PER_DAY[budgetIndex()]) {
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.add(Calendar.DAY_OF_YEAR, 1);
        } else {
            c.add(Calendar.HOUR_OF_DAY, 1);
        }
        return c.getTimeInMillis();
    }

    // =====================================================================
    // Sessione di concentrazione
    // =====================================================================

    public static final int[] FOCUS_MINUTES = {15, 25, 50, 90};
    public static final int FOCUS_BLOCK_SUPER = 0;
    public static final int FOCUS_BLOCK_BIG = 1;
    public static final String[] FOCUS_BLOCK_LABELS = {
            "Super aggressiva (cartelli, sirena, app bloccata)",
            "Lista grande al centro"};

    public boolean isFocusing(long now) {
        return sp.getLong("focusUntil", 0) > now;
    }

    public long focusUntil() {
        return sp.getLong("focusUntil", 0);
    }

    public long focusStart() {
        return sp.getLong("focusStart", 0);
    }

    /** Su cosa ti stai concentrando ("" = niente in particolare). */
    public String focusText() {
        return sp.getString("focusText", "");
    }

    public long focusTodoId() {
        return sp.getLong("focusTodo", 0);
    }

    public int focusMinutesChoice() {
        return sp.getInt("focusMin", 25);
    }

    public int focusBlock() {
        int b = sp.getInt("focusBlock", FOCUS_BLOCK_SUPER);
        return (b < 0 || b >= FOCUS_BLOCK_LABELS.length) ? FOCUS_BLOCK_SUPER : b;
    }

    public void setFocusBlock(int b) {
        sp.edit().putInt("focusBlock", b).apply();
    }

    public void startFocus(int minutes, long todoId, String text) {
        long now = System.currentTimeMillis();
        sp.edit()
                .putLong("focusStart", now)
                .putLong("focusUntil", now + minutes * 60_000L)
                .putInt("focusMin", minutes)
                .putLong("focusTodo", todoId)
                .putString("focusText", text == null ? "" : text)
                .putLong("pauseUntil", 0) // una sessione chiude la pausa
                .apply();
    }

    /**
     * Chiude la sessione. Il tempo fatto si somma a quello di oggi; conta come sessione completa
     * solo se è arrivata alla fine.
     */
    public void endFocus(boolean completed) {
        long now = System.currentTimeMillis();
        long start = focusStart();
        long end = Math.min(now, focusUntil());
        if (start <= 0) return;
        int today = dayKey(now);
        boolean same = sp.getInt("focusDay", 0) == today;
        int count = same ? sp.getInt("focusCount", 0) : 0;
        long ms = same ? sp.getLong("focusMs", 0) : 0;
        SharedPreferences.Editor e = sp.edit()
                .putInt("focusDay", today)
                .putInt("focusCount", count + (completed ? 1 : 0))
                .putLong("focusMs", ms + Math.max(0, end - start))
                .putLong("focusStart", 0)
                .putLong("focusUntil", 0);
        if (completed) e.putLong("focusEndedTodo", focusTodoId()).putString("focusEndedText", focusText());
        e.apply();
    }

    public int focusSessionsToday() {
        return sp.getInt("focusDay", 0) == dayKey(System.currentTimeMillis()) ? sp.getInt("focusCount", 0) : 0;
    }

    public long focusMsToday() {
        return sp.getInt("focusDay", 0) == dayKey(System.currentTimeMillis()) ? sp.getLong("focusMs", 0) : 0;
    }

    /** Dopo una sessione completa: la voce su cui eri (per chiederti se l'hai finita). Si legge una volta. */
    public String takeFocusEndedText() {
        String t = sp.getString("focusEndedText", "");
        sp.edit().remove("focusEndedText").remove("focusEndedTodo").apply();
        return t;
    }

    public long focusEndedTodo() {
        return sp.getLong("focusEndedTodo", 0);
    }

    // =====================================================================
    // Pausa (30 minuti, massimo 3 al giorno)
    // =====================================================================

    public long pauseUntil() {
        return sp.getLong("pauseUntil", 0);
    }

    public boolean isPaused(long now) {
        return pauseUntil() > now;
    }

    public int pausesLeftToday() {
        int today = dayKey(System.currentTimeMillis());
        int used = sp.getInt("pauseDay", 0) == today ? sp.getInt("pauseCount", 0) : 0;
        return Math.max(0, PAUSES_PER_DAY - used);
    }

    /** @return true se la pausa è partita, false se le pause di oggi sono finite. */
    public boolean startPause() {
        long now = System.currentTimeMillis();
        int today = dayKey(now);
        int used = sp.getInt("pauseDay", 0) == today ? sp.getInt("pauseCount", 0) : 0;
        if (used >= PAUSES_PER_DAY) return false;
        sp.edit()
                .putInt("pauseDay", today)
                .putInt("pauseCount", used + 1)
                .putLong("pauseUntil", now + PAUSE_MINUTES * 60_000L)
                .apply();
        return true;
    }

    public void endPause() {
        sp.edit().putLong("pauseUntil", 0).apply();
    }

    // =====================================================================
    // Promemoria per riattivare la lista
    // =====================================================================

    /** Quando arriverà il prossimo promemoria (0 = nessuno). */
    public long reminderAt() {
        return sp.getLong("reminderAt", 0);
    }

    /** true se l'orario l'ha scelto l'utente, false se è il promemoria automatico ogni 4 ore. */
    public boolean reminderChosen() {
        return sp.getBoolean("reminderChosen", false);
    }

    public void setReminder(long at, boolean chosen) {
        sp.edit().putLong("reminderAt", at).putBoolean("reminderChosen", chosen).apply();
    }

    public void clearReminder() {
        sp.edit().remove("reminderAt").remove("reminderChosen").apply();
    }

    // =====================================================================
    // Varie
    // =====================================================================

    public boolean askedNotifications() {
        return sp.getBoolean("askedNotif", false);
    }

    public void setAskedNotifications() {
        sp.edit().putBoolean("askedNotif", true).apply();
    }

    private static int nearest(float[] arr, float v) {
        int best = 0;
        for (int i = 0; i < arr.length; i++) if (Math.abs(arr[i] - v) < Math.abs(arr[best] - v)) best = i;
        return best;
    }

    static int dayKey(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH);
    }
}
