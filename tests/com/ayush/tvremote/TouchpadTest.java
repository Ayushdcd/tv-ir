package com.ayush.tvremote;

public class TouchpadTest {
    private static void check(int expected, float dx, float dy, int fingers, long ms) {
        int got = TouchpadView.classify(dx, dy, fingers, ms, 24);
        if (got != expected) throw new AssertionError(dx + "," + dy + " x" + fingers + " -> " + got);
    }
    public static void main(String[] a) {
        check(TouchpadView.TAP, 3, -4, 1, 90);
        check(0, 3, 4, 1, 900);
        check(TouchpadView.UP, 10, -200, 1, 200);
        check(TouchpadView.DOWN, -30, 90, 1, 200);
        check(TouchpadView.LEFT, -150, 40, 1, 200);
        check(TouchpadView.RIGHT, 150, -40, 1, 200);
        check(TouchpadView.TWO_FINGER_TAP, 2, 2, 2, 120);
        check(0, 200, 0, 2, 120);
        System.out.println("touchpad gestures ok");
    }
}
