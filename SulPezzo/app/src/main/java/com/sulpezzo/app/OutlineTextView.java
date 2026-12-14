package com.sulpezzo.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.View;

/**
 * Testo colorato con un contorno (facoltativo).
 * Disegna lo stesso testo due volte: prima il contorno (stroke), poi il riempimento.
 * Le righe possono avere colori propri (ForegroundColorSpan): il contorno resta sempre del suo colore.
 */
public class OutlineTextView extends View {

    private final TextPaint fill = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint stroke = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private CharSequence text = "";
    private CharSequence strokeText = "";
    private int maxWidthPx = Integer.MAX_VALUE;
    private Layout.Alignment alignment = Layout.Alignment.ALIGN_NORMAL;
    private StaticLayout fillLayout;
    private StaticLayout strokeLayout;
    private int pad;
    private boolean outlineOn = true;
    private float outlineFraction = 0.12f;

    public OutlineTextView(Context c) {
        super(c);
        Typeface tf = Looks.font(0);
        fill.setTypeface(tf);
        fill.setColor(Looks.YELLOW);
        fill.setStyle(Paint.Style.FILL);

        stroke.setTypeface(tf);
        stroke.setColor(0xFF000000);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);

        setTextSizePx(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16, getResources().getDisplayMetrics()));
    }

    public void setText(CharSequence t) {
        text = t == null ? "" : t;
        strokeText = withoutColors(text);
        invalidateLayout();
    }

    /** Il contorno va disegnato senza i colori delle singole righe, altrimenti prenderebbe il loro colore. */
    private static CharSequence withoutColors(CharSequence t) {
        if (!(t instanceof Spanned)) return t;
        SpannableString s = new SpannableString(t);
        for (ForegroundColorSpan span : s.getSpans(0, s.length(), ForegroundColorSpan.class)) s.removeSpan(span);
        return s;
    }

    public void setTextSizePx(float px) {
        fill.setTextSize(px);
        stroke.setTextSize(px);
        updateStroke();
    }

    public void setFillColor(int color) {
        if (fill.getColor() == color) return;
        fill.setColor(color);
        invalidate();
    }

    public int getFillColor() {
        return fill.getColor();
    }

    public void setFont(Typeface tf) {
        fill.setTypeface(tf);
        stroke.setTypeface(tf);
        invalidateLayout();
    }

    /** Contorno acceso/spento, colore e spessore (frazione della dimensione del testo). */
    public void setOutline(boolean on, int color, float fraction) {
        outlineOn = on;
        outlineFraction = fraction;
        stroke.setColor(color);
        updateStroke();
    }

    private void updateStroke() {
        float density = getResources().getDisplayMetrics().density;
        float w = outlineOn ? Math.max(1.5f * density, fill.getTextSize() * outlineFraction) : 0f;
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

        fillLayout = build(text, fill, w);
        strokeLayout = outlineOn ? build(strokeText, stroke, w) : null;
        setMeasuredDimension(w + 2 * pad, fillLayout.getHeight() + 2 * pad);
    }

    private StaticLayout build(CharSequence t, TextPaint p, int width) {
        return StaticLayout.Builder.obtain(t, 0, t.length(), p, width)
                .setAlignment(alignment)
                .setIncludePad(true)
                .build();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (fillLayout == null) return;
        canvas.save();
        canvas.translate(pad, pad);
        if (strokeLayout != null) strokeLayout.draw(canvas);
        fillLayout.draw(canvas);
        canvas.restore();
    }
}
