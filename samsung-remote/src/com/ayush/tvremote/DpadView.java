package com.ayush.tvremote;

import android.content.Context;
import android.graphics.*;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** The round D-pad: a ring of four directions around OK. Holding a direction repeats it. */
class DpadView extends View {
    interface Listener { void press(int zone); }

    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ring = new RectF();
    private int pressed = Zones.NONE;

    private final Runnable repeat = new Runnable() {
        public void run() {
            if (pressed == Zones.NONE) return;
            listener.press(pressed);
            postDelayed(this, 200);
        }
    };

    DpadView(Context c, Listener listener) {
        super(c);
        this.listener = listener;
    }

    private float radius() { return Math.min(getWidth(), getHeight()) / 2f - Ui.dp(getContext(), 8); }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            pressed = Zones.at(e.getX() - getWidth() / 2f, e.getY() - getHeight() / 2f, radius());
            if (pressed == Zones.NONE) return false;
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            listener.press(pressed);
            if (pressed != Zones.OK) postDelayed(repeat, 450);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            pressed = Zones.NONE;
            removeCallbacks(repeat);
        }
        invalidate();
        return true;
    }

    @Override
    protected void onDetachedFromWindow() {
        pressed = Zones.NONE;
        removeCallbacks(repeat);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float x = getWidth() / 2f, y = getHeight() / 2f, r = radius(), inner = r * 0.42f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.RAISED);
        c.drawCircle(x, y, r, paint);
        if (pressed >= Zones.UP && pressed <= Zones.RIGHT) {
            float start = pressed == Zones.UP ? 225 : pressed == Zones.DOWN ? 45 : pressed == Zones.LEFT ? 135 : -45;
            ring.set(x - r, y - r, x + r, y + r);
            paint.setShader(new RadialGradient(x, y, r, 0x002F6BFF, 0xCC2F6BFF, Shader.TileMode.CLAMP));
            c.drawArc(ring, start, 90, true, paint);
            paint.setShader(null);
        }
        paint.setColor(pressed == Zones.OK ? Ui.ACCENT : Ui.BG);
        c.drawCircle(x, y, inner, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Ui.dp(getContext(), 1));
        paint.setColor(Ui.BORDER);
        c.drawCircle(x, y, r, paint);
        c.drawCircle(x, y, inner, paint);

        // Chevrons halfway across the ring.
        float mid = (r + inner) / 2, size = Ui.dp(getContext(), 9);
        paint.setStrokeWidth(Ui.dp(getContext(), 3));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Ui.TEXT);
        for (int i = 0; i < 4; i++) {
            c.save();
            c.rotate(i * 90, x, y);
            c.drawLine(x - size, y - mid + size / 2, x, y - mid - size / 2, paint);
            c.drawLine(x, y - mid - size / 2, x + size, y - mid + size / 2, paint);
            c.restore();
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(Ui.dp(getContext(), 20));
        c.drawText("OK", x, y - (paint.ascent() + paint.descent()) / 2, paint);
    }
}
