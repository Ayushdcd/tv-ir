package com.ayush.tvremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.net.Uri;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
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
    private boolean playing, seen, alive = true, reading;
    private int position, duration, stopped, away;
    private SharedPreferences prefs;
    private SamsungWifi tv;
    private boolean youtube;
    /** Checks in a row that got no answer at all. */
    private int lost;

    private interface Action { void run(Playback.Player player) throws Exception; }

    /** Android, and some makers more than others, stops background apps to save battery. Asks once to be spared. */
    static void askToStayAwake(final Activity app) {
        final SharedPreferences prefs = app.getSharedPreferences("tv", MODE_PRIVATE);
        PowerManager power = (PowerManager) app.getSystemService(POWER_SERVICE);
        if (Build.VERSION.SDK_INT < 23 || prefs.getBoolean("asked_battery", false) || app.isFinishing()
                || power.isIgnoringBatteryOptimizations(app.getPackageName())) return;
        prefs.edit().putBoolean("asked_battery", true).apply();
        new AlertDialog.Builder(app).setTitle("Keep playing in the background")
            .setMessage("To save battery, the phone may stop casting when this app is not on screen. Let it keep running?")
            .setPositiveButton("Allow", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    try {
                        app.startActivity(new Intent("android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
                                Uri.parse("package:" + app.getPackageName())));
                    } catch (ActivityNotFoundException ignored) {}
                }
            })
            .setNegativeButton("Not now", null).show();
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("tv", MODE_PRIVATE);
        tv = new SamsungWifi(prefs);
        SponsorBlock.load(prefs);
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
        keepAwake();
        return START_NOT_STICKY;
    }

    /** The phone only has to stay awake while it is the one sending the video. */
    private void keepAwake() {
        if (wifi == null) return;
        // Ads can only be acted on while the phone is awake and listening.
        boolean guarding = youtube && AdSkipper.enabled();
        if (CastPanel.downloading || Playback.current instanceof Playback.Cast || guarding) {
            wifi.acquire();
            wake.acquire(6 * 60 * 60 * 1000L);
        } else {
            if (wifi.isHeld()) wifi.release();
            if (wake.isHeld()) wake.release();
        }
    }

    /** Asks where the video is every two seconds, to keep the controls right. */
    private final Runnable poll = new Runnable() {
        public void run() {
            if (!alive) return;
            ui.postDelayed(this, 2000);
            if (reading) return;
            reading = true;
            if (Playback.current instanceof YouTubeRemote) youtube = true;
            else if (Playback.current != null) youtube = false;
            // Reconnect, so that skipping carries on after a break.
            final boolean rejoin = youtube && AdSkipper.enabled() && ++away % 8 == 0
                    && (Playback.current == null || ((YouTubeRemote) Playback.current).closed());
            final Playback.Player old = Playback.current;
            net.execute(new Runnable() {
                public void run() {
                    Playback.Player player = old;
                    if (rejoin) try {
                        YouTubeRemote r = YouTubeRemote.open(tv.host());
                        if (r != null) Playback.current = player = r;
                    } catch (Exception ignored) {}
                    Playback.State found = null;
                    boolean error = false;
                    try { if (player != null) found = player.read(); } catch (Exception e) { error = true; }
                    final Playback.State state = found;
                    final boolean failed = error;
                    ui.post(new Runnable() {
                        public void run() {
                            reading = false;
                            update(state, failed);
                        }
                    });
                }
            });
        }
    };

    private void update(Playback.State state, boolean failed) {
        if (!alive) return;
        keepAwake();
        if (state != null && state.active) { seen = true; stopped = 0; lost = 0; }
        else {
            boolean guarding = youtube && AdSkipper.enabled();
            // No answer is not the same as stopped: a sleeping phone or weak Wi-Fi must not end the cast.
            // The TV has to say for two minutes that nothing is playing (ten while watching for ads),
            // or be out of reach for five (ten).
            boolean over = failed ? ++lost >= (guarding ? 300 : 150) : seen && ++stopped >= (guarding ? 300 : 60);
            if (!failed) lost = 0;
            if (over && !CastPanel.downloading) finish();
            return;
        }
        position = state.position;
        boolean redraw = state.playing != playing || state.duration != duration;
        playing = state.playing;
        duration = state.duration;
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
        final Playback.Player player = Playback.current;
        if (net.isShutdown() || player == null) return;
        net.execute(new Runnable() {
            public void run() {
                // A missed press is put right by the next update.
                try { action.run(player); } catch (Exception ignored) {}
            }
        });
    }

    private void resume() { command(new Action() { public void run(Playback.Player p) throws Exception { p.play(); } }); }

    private void pause() { command(new Action() { public void run(Playback.Player p) throws Exception { p.pause(); } }); }

    private void seek(final int to) { command(new Action() { public void run(Playback.Player p) throws Exception { p.seek(to); } }); }

    private void jump(int by) {
        int to = Math.max(0, position + by);
        if (duration > 0) to = Math.min(duration, to);
        position = to;
        seek(to);
    }

    /** Stops the video on the TV, then removes the notification. */
    private void halt() {
        final Playback.Player player = Playback.current;
        if (player == null || net.isShutdown()) { finish(); return; }
        net.execute(new Runnable() {
            public void run() {
                try { player.stop(); } catch (Exception ignored) {}
                ui.post(new Runnable() { public void run() { finish(); } });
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
                .setContentText(Playback.current instanceof YouTubeRemote ? (AdSkipper.enabled() ? "YouTube: watching for ads and sponsors" : "YouTube")
                        : "Keep the phone on this Wi-Fi.")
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
