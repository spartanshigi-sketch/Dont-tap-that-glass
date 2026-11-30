package com.sulpezzo.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;

/**
 * Testo giallo con un contorno nero leggero.
 * Disegna lo stesso testo due volte: prima il contorno (stroke) nero, poi il riempimento giallo.
 */
public class OutlineTextView extends View {

    public static final int YELLOW = 0xFFFFE100;
    public static final int OUTLINE = 0xFF000000;

    private final TextPaint fill = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint stroke = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private CharSequence text = "";
    private int maxWidthPx = Integer.MAX_VALUE;
    private Layout.Alignment alignment = Layout.Alignment.ALIGN_NORMAL;
    private StaticLayout fillLayout;
    private StaticLayout strokeLayout;
    private int pad;

    public OutlineTextView(Context c) {
        super(c);
        Typeface tf = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
        fill.setTypeface(tf);
        fill.setColor(YELLOW);
        fill.setStyle(Paint.Style.FILL);

        stroke.setTypeface(tf);
        stroke.setColor(OUTLINE);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);

        setTextSizePx(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16, getResources().getDisplayMetrics()));
    }

    public void setText(CharSequence t) {
        text = t == null ? "" : t;
        invalidateLayout();
    }

    public void setTextSizePx(float px) {
        fill.setTextSize(px);
        stroke.setTextSize(px);
        float density = getResources().getDisplayMetrics().density;
        // "Contorno leggero": circa il 12% della dimensione del testo, minimo 1.5dp.
        float w = Math.max(1.5f * density, px * 0.12f);
        stroke.setStrokeWidth(w);
        pad = (int) Math.ceil(w + 2 * density);
        invalidateLayout();
    }

    public void setMaxWidthPx(int px) {
        maxWidthPx = px;
        invalidateLayout();
    }

    public void setAlignment(Layout.Alignment a) {
        alignment = a;
        invalidateLayout();
    }

    private void invalidateLayout() {
        fillLayout = null;
        strokeLayout = null;
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int avail = maxWidthPx;
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) {
            avail = Math.min(avail, MeasureSpec.getSize(widthSpec));
        }
        int inner = Math.max(1, avail - 2 * pad);
        int desired = (int) Math.ceil(Layout.getDesiredWidth(text, fill));
        int w = Math.max(1, Math.min(inner, desired));

        fillLayout = build(fill, w);
        strokeLayout = build(stroke, w);
        setMeasuredDimension(w + 2 * pad, fillLayout.getHeight() + 2 * pad);
    }

    private StaticLayout build(TextPaint p, int width) {
        return StaticLayout.Builder.obtain(text, 0, text.length(), p, width)
                .setAlignment(alignment)
                .setIncludePad(true)
                .build();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (fillLayout == null || strokeLayout == null) return;
        canvas.save();
        canvas.translate(pad, pad);
        strokeLayout.draw(canvas);
        fillLayout.draw(canvas);
        canvas.restore();
    }
}
