package com.ayush.tvremote;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;

/** Swipe, tap and two-finger tap; or, in pointer mode, relative mouse movement. */
class TouchpadView extends View {
    interface Listener {
        void gesture(int gesture);
        void move(int dx, int dy);
        void click();
    }

    static final int UP = 1, DOWN = 2, LEFT = 3, RIGHT = 4, TAP = 5, TWO_FINGER_TAP = 6;

    private final Listener listener;
    private final float slop;
    private float startX, startY, lastX, lastY, pendingX, pendingY;
    private long startTime, lastSent;
    private int fingers;
    private boolean moved;
    boolean pointer;

    TouchpadView(Context c, Listener listener) {
        super(c);
        this.listener = listener;
        slop = 24 * c.getResources().getDisplayMetrics().density;
    }

    /** Which gesture a finished touch was; 0 for none. */
    static int classify(float dx, float dy, int fingers, long millis, float slop) {
        boolean still = Math.abs(dx) < slop && Math.abs(dy) < slop;
        if (fingers >= 2) return still && millis < 500 ? TWO_FINGER_TAP : 0;
        if (still) return millis < 500 ? TAP : 0;
        if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? RIGHT : LEFT;
        return dy > 0 ? DOWN : UP;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                startX = lastX = x;
                startY = lastY = y;
                pendingX = pendingY = 0;
                startTime = e.getEventTime();
                fingers = 1;
                moved = false;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                fingers = Math.max(fingers, e.getPointerCount());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(x - startX) >= slop || Math.abs(y - startY) >= slop) moved = true;
                if (pointer && fingers == 1) {
                    pendingX += x - lastX;
                    pendingY += y - lastY;
                    // At most about 25 messages a second.
                    if (e.getEventTime() - lastSent >= 40 && (Math.abs(pendingX) >= 1 || Math.abs(pendingY) >= 1)) {
                        listener.move((int) pendingX, (int) pendingY);
                        pendingX -= (int) pendingX;
                        pendingY -= (int) pendingY;
                        lastSent = e.getEventTime();
                    }
                }
                lastX = x;
                lastY = y;
                return true;
            case MotionEvent.ACTION_UP:
                int g = classify(x - startX, y - startY, fingers, e.getEventTime() - startTime, slop);
                if (!pointer) { if (g != 0) listener.gesture(g); }
                else if (g == TAP && !moved) listener.click();
                else if (g == TWO_FINGER_TAP) listener.gesture(g);
                return true;
            default:
                return true;
        }
    }
}
