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

    // ---- Posizioni dell'overlay ----
    public static final int POS_TOP_LEFT = 0;
    public static final int POS_TOP_CENTER = 1;
    public static final int POS_TOP_RIGHT = 2;
    public static final int POS_CENTER = 3;
    public static final int POS_BOTTOM_LEFT = 4;
    public static final int POS_BOTTOM_CENTER = 5;
    public static final int POS_BOTTOM_RIGHT = 6;
    public static final String[] POS_LABELS = {
            "In alto a sinistra", "In alto al centro", "In alto a destra", "Al centro",
            "In basso a sinistra", "In basso al centro", "In basso a destra"
    };

    // ---- Dimensioni testo ----
    public static final int[] TEXT_SIZES_SP = {13, 16, 20, 25};
    public static final String[] TEXT_SIZE_LABELS = {"Piccolo", "Medio", "Grande", "Enorme"};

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

        public Todo(long id, String text) {
            this.id = id;
            this.text = text;
        }
    }

    private static final String PREFS = "sulpezzo";
    private final SharedPreferences sp;

    private Store(Context c) {
        sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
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
                out.add(new Todo(o.getLong("id"), o.getString("text")));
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
        list.add(new Todo(id, text));
        saveTodos(list);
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
                list.set(i, new Todo(id, text));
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

    /** Voce completata: la toglie e aggiorna il contatore di oggi. */
    public void completeTodo(long id) {
        removeTodo(id);
        int today = dayKey(System.currentTimeMillis());
        int count = sp.getInt("doneDay", 0) == today ? sp.getInt("doneCount", 0) : 0;
        sp.edit().putInt("doneDay", today).putInt("doneCount", count + 1).apply();
    }

    public int doneToday() {
        int today = dayKey(System.currentTimeMillis());
        return sp.getInt("doneDay", 0) == today ? sp.getInt("doneCount", 0) : 0;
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
        return sp.getInt("position", POS_TOP_LEFT);
    }

    public void setPosition(int p) {
        sp.edit().putInt("position", p).apply();
    }

    public int maxItems() {
        return sp.getInt("maxItems", 3);
    }

    public void setMaxItems(int n) {
        sp.edit().putInt("maxItems", n).apply();
    }

    public int textSizeIndex() {
        return sp.getInt("textSizeIdx", 1);
    }

    public void setTextSizeIndex(int i) {
        sp.edit().putInt("textSizeIdx", i).apply();
    }

    public int textSizeSp() {
        int i = textSizeIndex();
        if (i < 0 || i >= TEXT_SIZES_SP.length) i = 1;
        return TEXT_SIZES_SP[i];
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

    public Set<String> distractingApps() {
        Set<String> s = sp.getStringSet("distracting", null);
        return s == null ? new HashSet<>(DEFAULT_DISTRACTING) : new HashSet<>(s);
    }

    public void setDistractingApps(Set<String> apps) {
        sp.edit().putStringSet("distracting", new HashSet<>(apps)).apply();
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

    static int dayKey(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        return c.get(Calendar.YEAR) * 10000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH);
    }
}
