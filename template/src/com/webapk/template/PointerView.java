package com.webapk.template;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Flecha dibujada encima del WebView; (x, y) es la punta. */
public class PointerView extends View {
    float x = -1, y = -1;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();

    public PointerView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        fill.setColor(Color.WHITE);
        line.setColor(Color.BLACK);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2 * d);
        arrow.lineTo(0, 24 * d);
        arrow.lineTo(6 * d, 18 * d);
        arrow.lineTo(10 * d, 27 * d);
        arrow.lineTo(14 * d, 25 * d);
        arrow.lineTo(10 * d, 17 * d);
        arrow.lineTo(17 * d, 17 * d);
        arrow.close();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (x < 0) { x = w / 2f; y = h / 2f; }
        x = Math.min(x, w - 1);
        y = Math.min(y, h - 1);
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.translate(x, y);
        canvas.drawPath(arrow, fill);
        canvas.drawPath(arrow, line);
    }
}
