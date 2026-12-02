package com.financas.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Barra dividida em partes coloridas (ex.: custos fixos x gastos variáveis). */
public class SplitBar extends View {
    private float[] values = new float[0];
    private int[] colors = new int[0];
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float density;

    public SplitBar(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
    }

    public void setData(float[] values, int[] colors) {
        this.values = values;
        this.colors = colors;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), (int) (14 * density));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float h = getHeight(), w = getWidth(), rad = h / 2f;
        float total = 0;
        for (float v : values) total += v;
        p.setColor(0xFFEEF2F6);
        r.set(0, 0, w, h);
        canvas.drawRoundRect(r, rad, rad, p);
        if (total <= 0) return;
        float gap = 3 * density, x = 0;
        int n = 0;
        for (float v : values) if (v > 0) n++;
        float usable = w - gap * Math.max(0, n - 1);
        for (int i = 0; i < values.length; i++) {
            if (values[i] <= 0) continue;
            float seg = usable * values[i] / total;
            p.setColor(colors[i % colors.length]);
            r.set(x, 0, x + seg, h);
            canvas.drawRoundRect(r, rad, rad, p);
            x += seg + gap;
        }
    }
}
