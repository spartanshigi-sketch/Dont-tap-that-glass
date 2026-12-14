package com.sulpezzo.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Random;

/**
 * Modalità super aggressiva: cartelli di pericolo che compaiono e spariscono, lampeggianti,
 * nastro giallo-nero, emoji che rimbalzano e, al centro, la lista delle cose da fare.
 * Occupa tutto lo schermo e si prende tutti i tocchi: l'app sotto non si può usare.
 * Si esce tornando alla Home (i gesti e i tasti di sistema funzionano sempre).
 *
 * Sicurezza: niente lampi stroboscopici. Tutto ciò che cambia luminosità lo fa
 * al massimo 1–2 volte al secondo (sotto la soglia di 3 al secondo delle linee guida
 * sull'epilessia fotosensibile), e il rosso di sfondo pulsa piano, senza scatti.
 */
public class ChaosView extends View {

    private static final String[] TRIANGLE_TEXT = {"ATTENZIONE", "PERICOLO", "ATTENZIONE: SCROLL"};
    private static final String[] PLATE_TEXT = {
            "VIETATO SCROLLARE", "TORNA AL LAVORO", "ZONA ROSSA", "SEI STATO AVVISATO",
            "NON QUI. NON ORA.", "CHIUDI L'APP", "USCITA → HOME", "LO SAPRÀ TUA MADRE",
            "PROCRASTINAZIONE IN CORSO", "ALLARME PRODUTTIVITÀ", "ALLONTANARSI DAL TELEFONO"};
    private static final String[] OCTAGON_TEXT = {"STOP", "ALT"};
    private static final String[] EMOJI = {"🚨", "⚠️", "⛔", "📢", "🔔", "🙅", "⏰", "🚧"};

    private static final int YELLOW = 0xFFFFD600;
    private static final int BLACK = 0xFF111111;
    private static final int RED = 0xFFE53935;

    private static final class Sign {
        int type; // 0 triangolo, 1 rombo, 2 cartello, 3 ottagono
        String text;
        float x, y, size, rot;
        long born, life;
    }

    private static final class Bouncer {
        String emoji;
        float x, y, vx, vy, size, rot, vrot;
    }

    private final Random rnd = new Random();
    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint signText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint emojiPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint listPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint footPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Matrix stripeMatrix = new Matrix();
    private BitmapShader stripeShader;
    private final Paint stripePaint = new Paint();

    private final ArrayList<Sign> signs = new ArrayList<>();
    private final ArrayList<Bouncer> bouncers = new ArrayList<>();

    private CharSequence list = "";
    private long wastedTodayMs = -1;
    private StaticLayout listLayout;
    private long startMs;
    private long lastFrame;
    private long nextSpawn;
    private boolean running;

    public ChaosView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        signText.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        signText.setTextAlign(Paint.Align.CENTER);
        emojiPaint.setTextAlign(Paint.Align.CENTER);
        listPaint.setTypeface(Looks.font(0));
        listPaint.setColor(YELLOW);
        footPaint.setTypeface(Typeface.DEFAULT_BOLD);
        footPaint.setColor(0xFFFFFFFF);
        footPaint.setTextAlign(Paint.Align.CENTER);
        footPaint.setTextSize(android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, 13, getResources().getDisplayMetrics()));
    }

    /** Il testo al centro: intestazione e voci (con eventuali colori per riga). */
    public void setList(CharSequence text) {
        if (TextUtils.equals(text, list)) return;
        list = text;
        listLayout = null;
        invalidate();
    }

    /** Tempo perso oggi nelle app che distraggono (-1 = non disponibile). */
    public void setWastedToday(long ms) {
        wastedTodayMs = ms;
    }

    /** Ricomincia da capo (intensità bassa che poi sale). */
    public void restart() {
        startMs = SystemClock.uptimeMillis();
        lastFrame = startMs;
        nextSpawn = startMs;
        signs.clear();
        bouncers.clear();
        running = true;
        invalidate();
    }

    public void halt() {
        running = false;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return true; // tutti i tocchi finiscono qui: l'app sotto non li riceve
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        listLayout = null;
        buildStripes();
    }

    private void buildStripes() {
        int s = Math.max(8, Math.round(28 * d));
        int[] px = new int[s * s];
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) px[y * s + x] = ((x + y) % s) < s / 2 ? BLACK : YELLOW;
        }
        Bitmap b = Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888);
        stripeShader = new BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        stripePaint.setShader(stripeShader);
    }

    // ---------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float t = (now - startMs) / 1000f;
        float k = Math.min(1f, t / 12f); // intensità: sale nei primi 12 secondi

        // Sfondo: scuro, con un rosso che pulsa piano (1 volta al secondo, senza scatti)
        c.drawColor(0xC8000000);
        int redA = (int) (30 + 30 * k + 25 * Math.sin(2 * Math.PI * t));
        c.drawColor((Math.max(0, redA) << 24) | 0xB00000);

        drawBeacons(c, w, t);
        updateAndDrawSigns(c, w, h, now, k);
        updateAndDrawBouncers(c, w, h, dt, k);
        drawPanel(c, w, h, t);
        drawBands(c, w, h, t);
        drawFooter(c, w, h, t);

        if (running) postInvalidateOnAnimation();
    }

    /** Due lampeggianti rotanti negli angoli in alto. */
    private void drawBeacons(Canvas c, int w, float t) {
        float r = 200 * d;
        float angle = (t * 216f) % 360f; // 0,6 giri al secondo
        float cy = 70 * d;
        for (int i = 0; i < 2; i++) {
            float cx = i == 0 ? 40 * d : w - 40 * d;
            float a = i == 0 ? angle : -angle;
            rect.set(cx - r, cy - r, cx + r, cy + r);
            p.setStyle(Paint.Style.FILL);
            p.setColor(i == 0 ? 0x55FF3D00 : 0x55FFAB00);
            c.drawArc(rect, a, 38, true, p);
            c.drawArc(rect, a + 180, 38, true, p);
            p.setColor(i == 0 ? 0xFFFF3D00 : 0xFFFFAB00);
            c.drawCircle(cx, cy, 16 * d, p);
            p.setColor(0xCCFFFFFF);
            c.drawCircle(cx - 5 * d, cy - 5 * d, 5 * d, p);
        }
    }

    private void updateAndDrawSigns(Canvas c, int w, int h, long now, float k) {
        // Togli quelli scaduti
        for (int i = signs.size() - 1; i >= 0; i--) {
            Sign s = signs.get(i);
            if (now - s.born > s.life) signs.remove(i);
        }
        // Aggiungine di nuovi: sempre di più, sempre più spesso
        int max = 3 + Math.round(9 * k);
        if (now >= nextSpawn && signs.size() < max) {
            signs.add(newSign(w, h, now));
            nextSpawn = now + (long) (750 - 480 * k + rnd.nextInt(250));
        }
        for (Sign s : signs) drawSign(c, s, now);
    }

    private Sign newSign(int w, int h, long now) {
        Sign s = new Sign();
        int r = rnd.nextInt(10);
        s.type = r < 3 ? 0 : r < 5 ? 1 : r < 8 ? 2 : 3;
        switch (s.type) {
            case 0: s.text = TRIANGLE_TEXT[rnd.nextInt(TRIANGLE_TEXT.length)]; break;
            case 1: s.text = "PERICOLO"; break;
            case 2: s.text = PLATE_TEXT[rnd.nextInt(PLATE_TEXT.length)]; break;
            default: s.text = OCTAGON_TEXT[rnd.nextInt(OCTAGON_TEXT.length)];
        }
        s.size = (70 + rnd.nextInt(60)) * d;
        s.x = s.size * 0.6f + rnd.nextFloat() * Math.max(1, w - s.size * 1.2f);
        s.y = 60 * d + s.size * 0.6f + rnd.nextFloat() * Math.max(1, h - 120 * d - s.size * 1.2f);
        s.rot = rnd.nextFloat() * 50 - 25;
        s.born = now;
        s.life = 1400 + rnd.nextInt(1800);
        return s;
    }

    private void drawSign(Canvas c, Sign s, long now) {
        long age = now - s.born;
        float scale;
        if (age < 220) {
            float x = age / 220f;
            scale = 1f + 2.2f * (float) Math.pow(x - 1, 3) + 1.2f * (float) Math.pow(x - 1, 2); // "pop" con rimbalzo
        } else if (age > s.life - 180) {
            scale = Math.max(0f, (s.life - age) / 180f);
        } else {
            scale = 1f;
        }
        if (scale <= 0.01f) return;
        float wobble = (float) (5 * Math.sin(age / 90.0));
        c.save();
        c.translate(s.x, s.y);
        c.rotate(s.rot + wobble);
        c.scale(scale, scale);
        float z = s.size;
        p.setStyle(Paint.Style.FILL);
        switch (s.type) {
            case 0: { // triangolo di pericolo con "!" e targhetta sotto
                path.reset();
                path.moveTo(0, -z * 0.5f);
                path.lineTo(z * 0.55f, z * 0.42f);
                path.lineTo(-z * 0.55f, z * 0.42f);
                path.close();
                p.setColor(BLACK);
                c.drawPath(path, p);
                c.save();
                c.scale(0.8f, 0.8f, 0, z * 0.12f);
                p.setColor(YELLOW);
                c.drawPath(path, p);
                c.restore();
                signText.setColor(BLACK);
                signText.setTextSize(z * 0.48f);
                c.drawText("!", 0, z * 0.32f, signText);
                plate(c, s.text, z * 0.68f, z * 0.17f, YELLOW, BLACK);
                break;
            }
            case 1: { // rombo
                path.reset();
                path.moveTo(0, -z * 0.5f);
                path.lineTo(z * 0.5f, 0);
                path.lineTo(0, z * 0.5f);
                path.lineTo(-z * 0.5f, 0);
                path.close();
                p.setColor(BLACK);
                c.drawPath(path, p);
                c.save();
                c.scale(0.86f, 0.86f);
                p.setColor(YELLOW);
                c.drawPath(path, p);
                c.restore();
                signText.setColor(BLACK);
                fitText(s.text, z * 0.62f, z * 0.15f);
                c.drawText(s.text, 0, signText.getTextSize() * 0.35f, signText);
                break;
            }
            case 2: // cartello rettangolare
                plate(c, s.text, 0, z * 0.22f, YELLOW, BLACK);
                break;
            default: { // ottagono rosso
                path.reset();
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 8 + i * Math.PI / 4;
                    float px = (float) (Math.cos(a) * z * 0.45f), py = (float) (Math.sin(a) * z * 0.45f);
                    if (i == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                path.close();
                p.setColor(0xFFFFFFFF);
                c.drawPath(path, p);
                c.save();
                c.scale(0.88f, 0.88f);
                p.setColor(RED);
                c.drawPath(path, p);
                c.restore();
                signText.setColor(0xFFFFFFFF);
                signText.setTextSize(z * 0.26f);
                c.drawText(s.text, 0, z * 0.09f, signText);
            }
        }
        c.restore();
    }

    /** Targhetta gialla bordata di nero, centrata in (0, cy). */
    private void plate(Canvas c, String text, float cy, float textSize, int bg, int fg) {
        signText.setTextSize(textSize);
        float tw = signText.measureText(text);
        float padX = textSize * 0.6f, padY = textSize * 0.45f;
        rect.set(-tw / 2 - padX, cy - textSize * 0.5f - padY, tw / 2 + padX, cy + textSize * 0.5f + padY);
        p.setColor(fg);
        c.drawRoundRect(rect, textSize * 0.25f, textSize * 0.25f, p);
        rect.inset(textSize * 0.14f, textSize * 0.14f);
        p.setColor(bg);
        c.drawRoundRect(rect, textSize * 0.2f, textSize * 0.2f, p);
        signText.setColor(fg);
        c.drawText(text, 0, cy + textSize * 0.36f, signText);
    }

    private void fitText(String text, float maxW, float size) {
        signText.setTextSize(size);
        float tw = signText.measureText(text);
        if (tw > maxW) signText.setTextSize(size * maxW / tw);
    }

    private void updateAndDrawBouncers(Canvas c, int w, int h, float dt, float k) {
        int want = 3 + Math.round(7 * k);
        while (bouncers.size() < want) {
            Bouncer b = new Bouncer();
            b.emoji = EMOJI[rnd.nextInt(EMOJI.length)];
            b.size = (34 + rnd.nextInt(26)) * d;
            b.x = rnd.nextFloat() * w;
            b.y = rnd.nextFloat() * h;
            double a = rnd.nextDouble() * 2 * Math.PI;
            float v = (160 + rnd.nextInt(220)) * d;
            b.vx = (float) Math.cos(a) * v;
            b.vy = (float) Math.sin(a) * v;
            b.vrot = rnd.nextFloat() * 360 - 180;
            bouncers.add(b);
        }
        for (Bouncer b : bouncers) {
            b.x += b.vx * dt;
            b.y += b.vy * dt;
            b.rot += b.vrot * dt;
            float m = b.size / 2;
            if (b.x < m) { b.x = m; b.vx = Math.abs(b.vx); }
            if (b.x > w - m) { b.x = w - m; b.vx = -Math.abs(b.vx); }
            if (b.y < m) { b.y = m; b.vy = Math.abs(b.vy); }
            if (b.y > h - m) { b.y = h - m; b.vy = -Math.abs(b.vy); }
            emojiPaint.setTextSize(b.size);
            c.save();
            c.rotate(b.rot, b.x, b.y);
            c.drawText(b.emoji, b.x, b.y + b.size * 0.35f, emojiPaint);
            c.restore();
        }
    }

    /** Il riquadro con la lista: bordo che alterna giallo e rosso, ogni tanto trema. */
    private void drawPanel(Canvas c, int w, int h, float t) {
        int panelW = Math.round(w * 0.86f);
        int pad = Math.round(16 * d);
        if (listLayout == null) {
            listPaint.setTextSize(Math.min(26 * d, w / 16f));
            int maxLines = Math.max(3, (int) ((h * 0.55f) / (listPaint.getFontSpacing())));
            listLayout = StaticLayout.Builder.obtain(list, 0, list.length(), listPaint, panelW - 2 * pad)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(maxLines)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build();
        }
        int panelH = listLayout.getHeight() + 2 * pad;
        float shake = 0;
        if ((t % 2.2f) < 0.35f) shake = (float) (4 * d * Math.sin(t * 2 * Math.PI * 9));
        float left = (w - panelW) / 2f + shake;
        float top = (h - panelH) / 2f;
        rect.set(left, top, left + panelW, top + panelH);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xF0000000);
        c.drawRoundRect(rect, 18 * d, 18 * d, p);
        boolean phase = ((int) (t * 2.5f)) % 2 == 0; // cambia 2,5 volte al secondo → 1,25 "lampi" al secondo
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5 * d);
        p.setColor(phase ? YELLOW : RED);
        c.drawRoundRect(rect, 18 * d, 18 * d, p);
        p.setStyle(Paint.Style.FILL);
        c.save();
        c.translate(left + pad, top + pad);
        listLayout.draw(c);
        c.restore();
    }

    /** Nastro giallo-nero che scorre in alto e in basso. */
    private void drawBands(Canvas c, int w, int h, float t) {
        if (stripeShader == null) return;
        float bh = 30 * d;
        float off = (t * 90 * d) % (56 * d);
        stripeMatrix.setTranslate(off, 0);
        stripeShader.setLocalMatrix(stripeMatrix);
        c.drawRect(0, 0, w, bh, stripePaint);
        stripeMatrix.setTranslate(-off, 0);
        stripeShader.setLocalMatrix(stripeMatrix);
        c.drawRect(0, h - bh, w, h, stripePaint);
    }

    private void drawFooter(Canvas c, int w, int h, float t) {
        int secs = (int) t;
        String wasted = String.format(Locale.ITALY, "Tempo perso qui: %d:%02d", secs / 60, secs % 60);
        if (wastedTodayMs >= 60_000) wasted += " · oggi " + WastedTime.format(wastedTodayMs);
        float y = h - 30 * d - 46 * d;
        rect.set(w * 0.08f, y - 18 * d, w * 0.92f, y + 30 * d);
        p.setColor(0xE6000000);
        c.drawRoundRect(rect, 10 * d, 10 * d, p);
        c.drawText(wasted, w / 2f, y, footPaint);
        c.drawText("Torna alla Home per far smettere tutto", w / 2f, y + 20 * d, footPaint);
    }
}
