package android.view;
public class MotionEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_POINTER_DOWN = 5;
    public float getX() { return 0; }
    public float getY() { return 0; }
    public int getActionMasked() { return 0; }
    public long getEventTime() { return 0; }
    public int getPointerCount() { return 1; }
}
