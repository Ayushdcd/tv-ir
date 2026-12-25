package com.ayush.tvremote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Five small bars on the Speak button that move for a moment when it is pressed. */
class WaveView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long until;

    WaveView(Context c) {
        super(c);
        paint.setColor(Ui.CYAN);
    }

    void pulse() {
        until = System.currentTimeMillis() + 1500;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float[] rest = {0.3f, 0.6f, 0.9f, 0.6f, 0.3f};
        float step = getWidth() / 5f;
        long now = System.currentTimeMillis();
        for (int i = 0; i < 5; i++) {
            float h = rest[i];
            if (now < until) h = 0.25f + 0.75f * (float) Math.abs(Math.sin(now / 130.0 + i * 0.9));
            float half = getHeight() * h / 2, left = i * step + step * 0.3f;
            c.drawRect(left, getHeight() / 2f - half, left + step * 0.4f, getHeight() / 2f + half, paint);
        }
        // Only redraws while moving, to save battery.
        if (now < until) postInvalidateDelayed(32);
    }
}
