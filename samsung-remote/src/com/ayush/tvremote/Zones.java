package com.ayush.tvremote;

/** Which part of the round D-pad a touch is on. */
class Zones {
    static final int NONE = 0, UP = 1, DOWN = 2, LEFT = 3, RIGHT = 4, OK = 5;

    /** x and y are measured from the centre of a pad of the given radius. */
    static int at(float x, float y, float radius) {
        double distance = Math.sqrt(x * x + y * y);
        if (distance > radius * 1.08) return NONE;
        if (distance < radius * 0.42) return OK;
        if (Math.abs(x) > Math.abs(y)) return x > 0 ? RIGHT : LEFT;
        return y > 0 ? DOWN : UP;
    }
}
