package com.webapk.template;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Movie;
import android.os.SystemClock;
import android.view.View;

/** Reproduce en bucle un GIF, centrado y ajustado a la pantalla. */
@SuppressWarnings("deprecation") // Movie es la única forma de animar GIF antes de Android 9
public class LoadingView extends View {
    private final Movie movie;
    private long start;

    LoadingView(Context c, Movie movie) {
        super(c);
        this.movie = movie;
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        if (start == 0) start = now;
        int duration = movie.duration();
        movie.setTime(duration > 0 ? (int) ((now - start) % duration) : 0);
        float scale = Math.min((float) getWidth() / movie.width(), (float) getHeight() / movie.height());
        canvas.translate((getWidth() - movie.width() * scale) / 2, (getHeight() - movie.height() * scale) / 2);
        canvas.scale(scale, scale);
        movie.draw(canvas, 0, 0);
        postInvalidateOnAnimation();
    }
}
