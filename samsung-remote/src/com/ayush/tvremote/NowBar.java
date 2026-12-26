package com.ayush.tvremote;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The strip at the top of the remote: what is on the TV, with a seek bar. Hidden when nothing is playing. */
class NowBar {
    private final Activity app;
    private final SamsungWifi tv;
    private final Handler ui = new Handler();
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private LinearLayout bar;
    private ImageView picture;
    private TextView title, time;
    private SeekBar seek;
    private Button toggle;
    private Playback.State shown = new Playback.State();
    private boolean running, reading, dragging;
    private int idle = 100;
    /** The video the notification was last opened for, so that dismissing it is respected. */
    private static String notified = "";

    interface Listener { void playing(Playback.State s); }

    Listener listener;

    private interface Action { void run(Playback.Player p) throws Exception; }

    NowBar(Activity app, SamsungWifi tv) {
        this.app = app;
        this.tv = tv;
    }

    void addTo(LinearLayout root) {
        bar = new LinearLayout(app);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setVisibility(View.GONE);
        picture = new ImageView(app);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bar.addView(picture, new LinearLayout.LayoutParams(dp(64), dp(48)));
        LinearLayout middle = new LinearLayout(app);
        middle.setOrientation(LinearLayout.VERTICAL);
        title = new TextView(app);
        title.setTextColor(Color.WHITE);
        title.setSingleLine(true);
        title.setTextSize(13);
        title.setPadding(dp(12), 0, dp(4), 0);
        title.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                if (shown.videoId.length() == 0) {
                    if (app instanceof MainActivity) ((MainActivity) app).openPlayer();
                } else if (app instanceof BrowseActivity) ((BrowseActivity) app).watch(shown.videoId);
                else app.startActivity(new Intent(app, BrowseActivity.class).putExtra("video", shown.videoId));
            } });
        middle.addView(title);
        seek = new SeekBar(app);
        middle.addView(seek, new LinearLayout.LayoutParams(-1, dp(28)));
        time = new TextView(app);
        time.setTextColor(Color.LTGRAY);
        time.setTextSize(11);
        time.setPadding(dp(12), 0, 0, 0);
        middle.addView(time);
        bar.addView(middle, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout buttons = new LinearLayout(app);
        toggle = button(buttons, "\u275A\u275A");
        Button stop = button(buttons, "\u2715");
        bar.addView(buttons, new LinearLayout.LayoutParams(dp(104), dp(52)));
        root.addView(bar, new LinearLayout.LayoutParams(-1, dp(72)));

        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                final boolean pause = shown.playing;
                shown.playing = !pause;
                toggle.setText(pause ? "\u25B6" : "\u275A\u275A");
                command(new Action() { public void run(Playback.Player p) throws Exception { if (pause) p.pause(); else p.play(); } });
            }
        });
        stop.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                bar.setVisibility(View.GONE);
                command(new Action() { public void run(Playback.Player p) throws Exception { p.stop(); } });
            }
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int at, boolean user) {
                if (user) time.setText(Subtitles.clock(at) + " / " + Subtitles.clock(b.getMax()));
            }
            public void onStartTrackingTouch(SeekBar b) { dragging = true; }
            public void onStopTrackingTouch(SeekBar b) {
                dragging = false;
                final int at = b.getProgress();
                command(new Action() { public void run(Playback.Player p) throws Exception { p.seek(at); } });
            }
        });
    }

    private void command(final Action action) {
        final Playback.Player p = Playback.current;
        if (p == null) return;
        work.execute(new Runnable() {
            public void run() {
                try { action.run(p); }
                catch (final Exception e) {
                    app.runOnUiThread(new Runnable() {
                        public void run() { Toast.makeText(app, "Player: " + e.getMessage(), Toast.LENGTH_SHORT).show(); }
                    });
                }
            }
        });
    }

    private Button button(LinearLayout row, String label) {
        Button b = new Button(app);
        b.setText(label);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(0, 0, 0, 0);
        row.addView(b, new LinearLayout.LayoutParams(0, -1, 1));
        return b;
    }

    private int dp(int v) { return Math.round(v * app.getResources().getDisplayMetrics().density); }

    void start() {
        // The small Quick Settings panel has no bar.
        if (bar == null) return;
        running = true;
        idle = 100;
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    void stop() {
        running = false;
        ui.removeCallbacks(tick);
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            if (!running) return;
            ui.postDelayed(this, 1000);
            if (reading || tv.host().length() == 0) return;
            reading = true;
            work.execute(new Runnable() {
                public void run() {
                    Playback.State found = null;
                    try {
                        Playback.Player p = Playback.current;
                        if (p != null) found = p.read();
                    } catch (Exception e) {
                        if (Playback.current instanceof YouTubeRemote) Playback.current = null;
                    }
                    if (found != null && found.active) idle = 0;
                    else if (++idle >= 15) {
                        // Every so often, see whether YouTube was started on the TV itself.
                        idle = 0;
                        Playback.Player p = Playback.current;
                        boolean following = p instanceof YouTubeRemote && !((YouTubeRemote) p).closed();
                        if (!following) try {
                            YouTubeRemote r = YouTubeRemote.open(tv.host());
                            if (r != null) Playback.current = r;
                        } catch (Exception ignored) {}
                    }
                    final Playback.State state = found;
                    ui.post(new Runnable() {
                        public void run() {
                            reading = false;
                            if (running) show(state);
                        }
                    });
                }
            });
        }
    };

    private void show(Playback.State s) {
        if (s == null || !s.active) { bar.setVisibility(View.GONE); return; }
        shown = s;
        if (listener != null) listener.playing(s);
        bar.setVisibility(View.VISIBLE);
        title.setText(s.videoId.length() > 0 ? s.title + "  \u203A" : s.title);
        toggle.setText(s.playing ? "\u275A\u275A" : "\u25B6");
        boolean youtube = s.videoId.length() > 0;
        picture.setVisibility(youtube ? View.VISIBLE : View.GONE);
        if (youtube) Images.show(picture, YouTubeData.thumbnail(s.videoId));
        if (!dragging && s.duration > 0) {
            seek.setMax(s.duration);
            seek.setProgress(s.position);
            time.setText(Subtitles.clock(s.position) + " / " + Subtitles.clock(s.duration));
        }
        String key = youtube ? s.videoId : s.title;
        if (s.playing && !key.equals(notified)) {
            notified = key;
            app.startService(new Intent(app, CastService.class));
        }
    }
}
