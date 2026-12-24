package com.ayush.tvremote;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps the phone serving the video while the screen is off or another app is open, and puts the player's
 * controls in the notification. The video's name is left out, so it does not show on the lock screen.
 */
public class CastService extends Service {
    private final Handler ui = new Handler();
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private WifiManager.WifiLock wifi;
    private PowerManager.WakeLock wake;
    private MediaSession media;
    private boolean playing, seen, alive = true;
    private int position, duration, stopped;

    private interface Action { void run(String tv) throws Exception; }

    @Override
    public IBinder onBind(Intent i) { return null; }

    private String tv() { return getSharedPreferences("tv", MODE_PRIVATE).getString("ip", ""); }

    @Override
    public void onCreate() {
        super.onCreate();
        media = new MediaSession(this, "cast");
        media.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        media.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { jump(30); }
            @Override public void onSkipToPrevious() { jump(-10); }
            @Override public void onSeekTo(long millis) { seek((int) (millis / 1000)); }
            @Override public void onStop() { halt(); }
            @Override public void onCustomAction(String action, android.os.Bundle extras) { if (action.equals("halt")) halt(); }
        });
        media.setActive(true);
        ui.post(poll);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        String action = intent == null ? "stop" : String.valueOf(intent.getAction());
        if (action.equals("stop")) {
            finish();
            return START_NOT_STICKY;
        }
        if (action.equals("back")) jump(-10);
        else if (action.equals("forward")) jump(30);
        else if (action.equals("toggle")) { if (playing) pause(); else resume(); }
        else if (action.equals("halt")) halt();
        startForeground(1, notification());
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

    /** Asks the TV where it is every two seconds, to keep the controls right. */
    private final Runnable poll = new Runnable() {
        public void run() {
            if (!alive) return;
            command(new Action() {
                public void run(String tv) throws Exception {
                    final String state = Dlna.state(tv);
                    final int[] at = Dlna.position(tv);
                    ui.post(new Runnable() { public void run() { update(state, at); } });
                }
            });
            ui.postDelayed(this, 2000);
        }
    };

    private void update(String state, int[] at) {
        if (!alive) return;
        boolean now = state.equals("PLAYING") || state.equals("TRANSITIONING");
        if (now || state.startsWith("PAUSED")) { seen = true; stopped = 0; }
        else if (seen && ++stopped >= 15 && !CastPanel.downloading) { finish(); return; }
        position = at[0];
        boolean redraw = now != playing || at[1] != duration;
        playing = now;
        duration = at[1];
        publish();
        if (redraw) ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(1, notification());
    }

    private void publish() {
        media.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Playing on TV")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration > 0 ? duration * 1000L : -1)
                .build());
        media.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP)
                .addCustomAction("halt", "Stop", android.R.drawable.ic_menu_close_clear_cancel)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position * 1000L,
                        playing ? 1f : 0f, SystemClock.elapsedRealtime())
                .build());
    }

    private void command(final Action action) {
        if (net.isShutdown()) return;
        final String tv = tv();
        net.execute(new Runnable() {
            public void run() {
                // A missed update or press is put right by the next one.
                try { action.run(tv); } catch (Exception ignored) {}
            }
        });
    }

    private void resume() { command(new Action() { public void run(String tv) throws Exception { Dlna.resume(tv); } }); }

    private void pause() { command(new Action() { public void run(String tv) throws Exception { Dlna.pause(tv); } }); }

    private void seek(final int to) { command(new Action() { public void run(String tv) throws Exception { Dlna.seek(tv, to); } }); }

    private void jump(int by) {
        int to = Math.max(0, position + by);
        if (duration > 0) to = Math.min(duration, to);
        position = to;
        seek(to);
    }

    /** Stops the video on the TV, then stops sharing. */
    private void halt() {
        command(new Action() {
            public void run(String tv) throws Exception {
                try { Dlna.stop(tv); }
                finally { ui.post(new Runnable() { public void run() { finish(); } }); }
            }
        });
    }

    private void finish() {
        CastServer.shutdown();
        stopSelf();
    }

    private PendingIntent press(String action, int request) {
        // 0x04000000 is FLAG_IMMUTABLE.
        return PendingIntent.getService(this, request, new Intent(this, CastService.class).setAction(action), 0x04000000);
    }

    private Notification notification() {
        Notification.Builder b = new Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Playing on TV")
                .setContentText("Keep the phone on this Wi-Fi.")
                .setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0,
                        new Intent(this, MainActivity.class).putExtra("player", true), 0x04000000))
                .addAction(android.R.drawable.ic_media_rew, "-10 s", press("back", 1))
                .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        playing ? "Pause" : "Play", press("toggle", 2))
                .addAction(android.R.drawable.ic_media_ff, "+30 s", press("forward", 3))
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", press("halt", 4))
                .setStyle(new Notification.MediaStyle().setMediaSession(media.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));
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
        return b.build();
    }

    @Override
    public void onDestroy() {
        alive = false;
        ui.removeCallbacks(poll);
        net.shutdown();
        media.release();
        if (wifi != null) wifi.release();
        if (wake != null && wake.isHeld()) wake.release();
        super.onDestroy();
    }
}
