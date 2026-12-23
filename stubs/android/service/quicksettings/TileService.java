package android.service.quicksettings;

/** Compile-time stand-in, for android.jar older than API 24. The phone provides the real class. */
public class TileService extends android.app.Service {
    public void onClick() {}
    public final void startActivityAndCollapse(android.content.Intent intent) {}
    public android.os.IBinder onBind(android.content.Intent intent) { return null; }
}
