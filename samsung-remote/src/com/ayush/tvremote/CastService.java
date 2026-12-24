package com.ayush.tvremote;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/** Keeps the phone serving the video while the screen is off or another app is open. */
public class CastService extends Service {
    private WifiManager.WifiLock wifi;
    private PowerManager.WakeLock wake;

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || "stop".equals(intent.getAction())) {
            CastServer.shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification.Builder b = new Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Sam TV Remote is casting")
                .setContentText("Keep the phone on this Wi-Fi.")
                .setOngoing(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop sharing",
                        PendingIntent.getService(this, 0, new Intent(this, CastService.class).setAction("stop"), 0x04000000));
        // Android 8 and later need a notification channel, which the build's android.jar predates.
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Class<?> channel = Class.forName("android.app.NotificationChannel");
                Object c = channel.getConstructor(String.class, CharSequence.class, int.class).newInstance("cast", "Casting", 2);
                NotificationManager.class.getMethod("createNotificationChannel", channel)
                        .invoke(getSystemService(NOTIFICATION_SERVICE), c);
                Notification.Builder.class.getMethod("setChannelId", String.class).invoke(b, "cast");
            } catch (Exception ignored) {}
        }
        startForeground(1, b.build());
        if (wifi == null) {
            wifi = ((WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE))
                    .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "cast");
            wifi.setReferenceCounted(false);
            wake = ((PowerManager) getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tvremote:cast");
            wake.setReferenceCounted(false);
        }
        wifi.acquire();
        wake.acquire(6 * 60 * 60 * 1000L);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (wifi != null) wifi.release();
        if (wake != null && wake.isHeld()) wake.release();
        super.onDestroy();
    }
}
