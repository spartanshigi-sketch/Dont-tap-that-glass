package com.sulpezzo.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Modalità "Sei sicuro?": quando apri un'app che distrae, prima di entrare ti chiede
 * se vuoi davvero. "No" ti riporta alla Home; "Sì" si sblocca dopo qualche secondo
 * e poi l'app si usa normalmente (salvo limite di tempo).
 */
@SuppressLint("ViewConstructor")
final class AskView extends FrameLayout {

    interface Listener {
        void onNo();

        void onYes();
    }

    static final int WAIT_SECONDS = 5;

    private final Listener listener;
    private final float d;
    private final TextView title;
    private final TextView items;
    private final TextView stats;
    private final TextView yes;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int secondsLeft;

    private final Runnable countdown = new Runnable() {
        @Override
        public void run() {
            secondsLeft--;
            updateYes();
            if (secondsLeft > 0) handler.postDelayed(this, 1000);
        }
    };

    AskView(Context c, Listener l) {
        super(c);
        listener = l;
        d = getResources().getDisplayMetrics().density;
        setBackgroundColor(0xF2101418);

        ScrollView scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        int side = dp(28);
        col.setPadding(side, dp(72), side, dp(72));
        scroll.addView(col, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        TextView hand = text("✋", 56, false, 0xFFFFFFFF);
        col.addView(hand);

        title = text("", 26, true, 0xFFFFFFFF);
        title.setPadding(0, dp(12), 0, dp(20));
        col.addView(title);

        TextView todoHead = text("Hai ancora da fare:", 15, false, 0xB3FFFFFF);
        col.addView(todoHead);
        items = text("", 19, true, Looks.YELLOW);
        items.setPadding(0, dp(6), 0, dp(18));
        col.addView(items);

        stats = text("", 14, false, 0xB3FFFFFF);
        stats.setPadding(0, 0, 0, dp(28));
        col.addView(stats);

        TextView no = button("No, torno al lavoro 💪", 0xFFFFD600, 0xFF111111, 0);
        no.setOnClickListener(v -> listener.onNo());
        col.addView(no, fullWidth());

        yes = button("", 0x00000000, 0xFFFFFFFF, 0x80FFFFFF);
        yes.setOnClickListener(v -> {
            if (secondsLeft <= 0) listener.onYes();
        });
        LinearLayout.LayoutParams ylp = fullWidth();
        ylp.topMargin = dp(12);
        col.addView(yes, ylp);
    }

    /** Prepara la domanda per un'app e fa ripartire l'attesa. */
    void ask(String appName, CharSequence todoText, String statsText) {
        title.setText("Vuoi davvero aprire " + appName + "?");
        items.setText(todoText);
        items.setVisibility(todoText.length() > 0 ? VISIBLE : GONE);
        stats.setText(statsText);
        stats.setVisibility(statsText.isEmpty() ? GONE : VISIBLE);
        secondsLeft = WAIT_SECONDS;
        updateYes();
        handler.removeCallbacks(countdown);
        handler.postDelayed(countdown, 1000);
    }

    void setStats(String statsText) {
        stats.setText(statsText);
        stats.setVisibility(statsText.isEmpty() ? GONE : VISIBLE);
    }

    void stop() {
        handler.removeCallbacks(countdown);
    }

    private void updateYes() {
        if (secondsLeft > 0) {
            yes.setText("Sì, entro (" + secondsLeft + ")");
            yes.setAlpha(0.45f);
        } else {
            yes.setText("Sì, entro");
            yes.setAlpha(1f);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return true; // lo sfondo si prende i tocchi: l'app sotto aspetta la risposta
    }

    private TextView text(String s, float sp, boolean bold, int color) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView button(String s, int bg, int fg, int stroke) {
        TextView b = text(s, 18, true, fg);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(28));
        if (stroke != 0) g.setStroke(dp(2), stroke);
        b.setBackground(g);
        b.setPadding(dp(16), dp(16), dp(16), dp(16));
        b.setClickable(true);
        return b;
    }

    private LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
