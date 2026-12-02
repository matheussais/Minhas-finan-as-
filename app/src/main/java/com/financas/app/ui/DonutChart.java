package com.financas.app.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Gráfico de pizza (rosca) animado, com o total no meio. */
public class DonutChart extends View {
    private float[] values = new float[0];
    private int[] colors = new int[0];
    private String centerTop = "", centerBottom = "";
    private float progress = 1f;
    private int selected = -1;

    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint big = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float density;

    public DonutChart(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        arc.setStyle(Paint.Style.STROKE);
        track.setStyle(Paint.Style.STROKE);
        track.setColor(0xFFEEF2F6);
        big.setTextAlign(Paint.Align.CENTER);
        big.setColor(0xFF0F172A);
        big.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        small.setTextAlign(Paint.Align.CENTER);
        small.setColor(0xFF64748B);
    }

    public void setData(float[] values, int[] colors, String centerTop, String centerBottom) {
        this.values = values;
        this.colors = colors;
        this.centerTop = centerTop;
        this.centerBottom = centerBottom;
        invalidate();
    }

    /** Destaca uma fatia (-1 = nenhuma). */
    public void highlight(int index) {
        selected = index;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(750);
        a.setInterpolator(new DecelerateInterpolator(1.6f));
        a.addUpdateListener(an -> { progress = (float) an.getAnimatedValue(); invalidate(); });
        a.start();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int size = Math.min(w, (int) (220 * density));
        setMeasuredDimension(w, size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float size = Math.min(getWidth(), getHeight());
        float stroke = size * 0.15f;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = size / 2f - stroke / 2f - 6 * density;
        rect.set(cx - r, cy - r, cx + r, cy + r);
        track.setStrokeWidth(stroke);
        canvas.drawArc(rect, 0, 360, false, track);

        float total = 0;
        for (float v : values) total += v;
        if (total > 0) {
            float gap = values.length > 1 ? 1.6f : 0f;
            float start = -90f;
            float maxSweep = 360f * progress;
            for (int i = 0; i < values.length; i++) {
                float sweep = 360f * values[i] / total;
                float drawSweep = Math.min(sweep, Math.max(0, maxSweep - (start + 90f)));
                if (drawSweep > gap) {
                    arc.setColor(colors[i % colors.length]);
                    boolean sel = i == selected;
                    arc.setStrokeWidth(sel ? stroke * 1.18f : stroke);
                    arc.setAlpha(selected >= 0 && !sel ? 110 : 255);
                    canvas.drawArc(rect, start + gap / 2f, drawSweep - gap, false, arc);
                }
                start += sweep;
            }
        }
        big.setTextSize(size * 0.105f);
        small.setTextSize(size * 0.058f);
        canvas.drawText(centerTop, cx, cy + big.getTextSize() * 0.15f, big);
        canvas.drawText(centerBottom, cx, cy + big.getTextSize() * 0.15f + small.getTextSize() * 1.6f, small);
    }
}
