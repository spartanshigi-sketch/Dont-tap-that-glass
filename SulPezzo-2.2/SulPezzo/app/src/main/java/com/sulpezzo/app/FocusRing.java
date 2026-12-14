package com.sulpezzo.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.View;

/** Anello del conto alla rovescia nella pagina Focus. */
public class FocusRing extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float progress; // 0..1 del tempo già passato
    private String center = "";
    private String below = "";

    public FocusRing(Context c) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(12 * d);
        track.setColor(Ui.SURFACE2);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(12 * d);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(Ui.ACCENT);
        big.setColor(Ui.TEXT);
        big.setTextAlign(Paint.Align.CENTER);
        big.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        big.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 52, getResources().getDisplayMetrics()));
        big.setFontFeatureSettings("tnum"); // cifre della stessa larghezza: il numero non balla
        small.setColor(Ui.MUTED);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14, getResources().getDisplayMetrics()));
    }

    public void set(float progress, String center, String below) {
        this.progress = Math.max(0f, Math.min(1f, progress));
        this.center = center;
        this.below = below;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int size = Math.min(MeasureSpec.getSize(w), Math.round(260 * getResources().getDisplayMetrics().density));
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(Canvas c) {
        float pad = track.getStrokeWidth();
        rect.set(pad, pad, getWidth() - pad, getHeight() - pad);
        c.drawArc(rect, 0, 360, false, track);
        // l'anello si svuota: mostra il tempo che resta
        float sweep = 360f * (1f - progress);
        if (sweep > 0.5f) c.drawArc(rect, -90, -sweep, false, arc);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        c.drawText(center, cx, cy + big.getTextSize() * 0.32f, big);
        c.drawText(below, cx, cy + big.getTextSize() * 0.32f + small.getTextSize() * 1.8f, small);
    }
}
