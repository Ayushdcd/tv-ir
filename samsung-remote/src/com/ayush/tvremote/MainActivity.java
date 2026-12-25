package com.ayush.tvremote;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.wifi.WifiManager;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.speech.RecognizerIntent;
import android.net.Uri;
import java.util.ArrayList;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.ConsumerIrManager;
import android.os.Bundle;
import android.os.Handler;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity {
    private static final int BG = 0xFF121212, KEY = 0xFF25262B, RED = 0xFFC03534;
    private final Handler handler = new Handler();
    private ConsumerIrManager ir;
    private Runnable repeating;
    private LinearLayout pad;
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final ExecutorService video = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private SamsungWifi tv;
    private Button modeButton;
    private boolean wifi, busy;
    private volatile long irUntil;
    private volatile Runnable spelling;
    private Runnable routine;
    private CastPanel casting;
    private NowBar now;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        ir = (ConsumerIrManager) getSystemService(CONSUMER_IR_SERVICE);
        prefs = getSharedPreferences("tv", MODE_PRIVATE);
        tv = new SamsungWifi(prefs);
        wifi = prefs.getBoolean("wifi", false);
        casting = new CastPanel(this, prefs, tv);
        now = new NowBar(this, tv);
        buildUi();
        if (getIntent().getBooleanExtra("player", false)) casting.showPlayer();
    }

    /** The casting notification was tapped. */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra("player", false)) casting.showPlayer();
    }

    void buildUi() {
        LinearLayout root = column();
        root.setBackgroundColor(BG);
        root.setPadding(dp(8), dp(8), dp(8), dp(8));
        root.setFitsSystemWindows(true);
        now.addTo(root);

        LinearLayout r = row(root, 0.8f);
        modeButton = make(r, wifi ? "Mode: Wi-Fi" : "Mode: IR", 0xFF1C2333);
        modeButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stopRepeat();
                setWifi(!wifi);
                if (wifi && tv.host().length() == 0) setup();
            }
        });
        tab(r, "Set up TV", new View.OnClickListener() { public void onClick(View v) { setup(); } });
        tab(r, "Routines", new View.OnClickListener() { public void onClick(View v) { editRoutines(); } });
        r = row(root, 1);
        key(r, "POWER", 0xE0E040BF, RED, false);
        key(r, "Source", 0xE0E0807F, KEY, false);
        key(r, "Sleep", 0xE0E0C03F, KEY, false);

        pad = column();
        root.addView(pad, new LinearLayout.LayoutParams(-1, 0, 3.6f));
        showArrows();

        r = row(root, 0.8f);
        tab(r, "D-pad", new View.OnClickListener() { public void onClick(View v) { showArrows(); } });
        tab(r, "123", new View.OnClickListener() { public void onClick(View v) { showNumbers(); } });
        tab(r, "Keyboard", new View.OnClickListener() { public void onClick(View v) { keyboard("", 1); } });
        tab(r, "Touchpad", new View.OnClickListener() { public void onClick(View v) { showTouchpad(); } });
        tab(r, "Cast", new View.OnClickListener() { public void onClick(View v) { stopRepeat(); casting.show(pad); } });
        for (int i = 0; i < r.getChildCount(); i++) ((Button) r.getChildAt(i)).setTextSize(14);
        r = row(root, 1.2f);
        Button mic = make(r, "\uD83C\uDFA4 Speak", 0xFF2E5AAC);
        mic.setTextSize(22);
        ((LinearLayout.LayoutParams) mic.getLayoutParams()).weight = 2.4f;
        mic.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { listen(prefs.getString("lang", "en-IN")); }
        });
        final Button lang = make(r, prefs.getString("lang", "en-IN").equals("ml-IN") ? "\u0D2E\u0D32" : "EN", 0xFF1C2333);
        lang.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean ml = !prefs.getString("lang", "en-IN").equals("ml-IN");
                prefs.edit().putString("lang", ml ? "ml-IN" : "en-IN").apply();
                lang.setText(ml ? "\u0D2E\u0D32" : "EN");
            }
        });
        tab(r, "Play setup", new View.OnClickListener() { public void onClick(View v) { playSetup(); } });

        r = row(root, 1);
        key(r, "VOL +", 0xE0E0E01F, KEY, true);
        key(r, "Mute", 0xE0E0F00F, KEY, false);
        key(r, "CH \u25B2", 0xE0E048B7, KEY, true);
        r = row(root, 1);
        key(r, "VOL \u2212", 0xE0E0D02F, KEY, true);
        key(r, "Info", 0xE0E0F807, KEY, false);
        key(r, "CH \u25BC", 0xE0E008F7, KEY, true);
        r = row(root, 1);
        key(r, "Return", 0xE0E01AE5, KEY, false);
        key(r, "Home", 0xE0E09E61, KEY, false);
        key(r, "Menu", 0xE0E058A7, KEY, false);
        key(r, "Exit", 0xE0E0B44B, KEY, false);
        r = row(root, 1);
        key(r, "\u25C0\u25C0", 0xE0E0A25D, KEY, false);
        key(r, "\u25B6", 0xE0E0E21D, KEY, false);
        key(r, "\u275A\u275A", 0xE0E052AD, KEY, false);
        key(r, "\u25A0", 0xE0E0629D, KEY, false);
        key(r, "\u25B6\u25B6", 0xE0E012ED, KEY, false);
        r = row(root, 0.8f);
        tab(r, "Apps", new View.OnClickListener() { public void onClick(View v) { showApps(); } });
        custom(r, 0);
        custom(r, 1);
        r = row(root, 0.7f);
        key(r, "", 0xE0E036C9, 0xFFB23B3B, false);
        key(r, "", 0xE0E028D7, 0xFF3D8F50, false);
        key(r, "", 0xE0E0A857, 0xFFC49A36, false);
        key(r, "", 0xE0E06897, 0xFF426FC4, false);
        setContentView(root);

        if (!wifi && (ir == null || !ir.hasIrEmitter()))
            Toast.makeText(this, "No IR blaster available on this phone", Toast.LENGTH_LONG).show();
    }

    private void showApps() {
        if (tv.host().length() == 0) { say("Opening apps needs the TV on Wi-Fi. Tap Set up TV."); return; }
        say("Getting the apps on your TV");
        net.execute(new Runnable() {
            public void run() {
                List<String[]> found = new ArrayList<String[]>();
                try { found = tv.installedApps(); } catch (Exception e) { say("Wi-Fi error: " + e.getMessage()); return; }
                // Some TVs do not share their list, so offer the common ones.
                if (found.isEmpty()) {
                    String[][] common = {{SamsungWifi.YOUTUBE, "YouTube"}, {"3201907018807", "Netflix"},
                            {"3201910019365", "Prime Video"}, {"3202006021121", "JioHotstar"},
                            {"3201606009684", "Spotify"}, {"org.tizen.browser", "Internet browser"}};
                    for (String[] a : common) found.add(a);
                }
                final List<String[]> apps = found;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing()) return;
                        String[] names = new String[apps.size()];
                        for (int i = 0; i < names.length; i++) names[i] = apps.get(i)[1];
                        new AlertDialog.Builder(MainActivity.this).setTitle("Open on TV")
                            .setItems(names, new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, final int i) {
                                    net.execute(new Runnable() {
                                        public void run() {
                                            try { tv.openNamed(apps.get(i)[1]); }
                                            catch (Exception e) { say(e.getMessage()); }
                                        }
                                    });
                                }
                            })
                            .setNegativeButton("Cancel", null).show();
                    }
                });
            }
        });
    }

    /** A "+" button that the user fills with a command or routine of their own. */
    private void custom(LinearLayout r, final int slot) {
        final Button b = make(r, prefs.getString("label" + slot, "+"), 0xFF1C2333);
        b.setMaxLines(2);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                buzz(v);
                String command = prefs.getString("command" + slot, "");
                if (command.length() == 0) { editCustom(b, slot); return; }
                stopSpelling();
                routine = null;
                List<String> steps = Routines.find(prefs.getString("routines", Routines.EXAMPLE), command);
                // Commas make it a routine of its own, such as "hdmi 1, volume up 3".
                if (steps == null && command.contains(",")) steps = Routines.find("button = " + command, "button");
                if (steps != null) runRoutine(steps);
                else MainActivity.this.run(VoiceCommand.parse(command));
            }
        });
        b.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { editCustom(b, slot); return true; }
        });
    }

    private void editCustom(final Button b, final int slot) {
        LinearLayout form = column();
        form.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText label = new EditText(this);
        label.setHint("Button name, e.g. Netflix");
        label.setSingleLine(true);
        label.setText(prefs.getString("label" + slot, ""));
        form.addView(label);
        final EditText command = new EditText(this);
        command.setHint("What it does, e.g. open netflix");
        command.setSingleLine(true);
        command.setText(prefs.getString("command" + slot, ""));
        form.addView(command);
        new AlertDialog.Builder(this).setTitle("Your button").setView(form)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    String does = command.getText().toString().trim();
                    String name = label.getText().toString().trim();
                    if (does.length() == 0) name = "+";
                    else if (name.length() == 0) name = does;
                    prefs.edit().putString("command" + slot, does).putString("label" + slot, name).apply();
                    b.setText(name);
                }
            })
            .setNegativeButton("Cancel", null).show();
    }

    private void showArrows() {
        stopRepeat();
        pad.removeAllViews();
        LinearLayout r = row(pad, 1);
        gap(r); key(r, "\u25B2", 0xE0E006F9, KEY, true); gap(r);
        r = row(pad, 1);
        key(r, "\u25C0", 0xE0E0A659, KEY, true);
        key(r, "OK", 0xE0E016E9, 0xFF3A4A6B, false);
        key(r, "\u25B6", 0xE0E046B9, KEY, true);
        r = row(pad, 1);
        gap(r); key(r, "\u25BC", 0xE0E08679, KEY, true); gap(r);
    }

    private void showNumbers() {
        stopRepeat();
        pad.removeAllViews();
        int[] n = {0xE0E020DF, 0xE0E0A05F, 0xE0E0609F, 0xE0E010EF, 0xE0E0906F,
                   0xE0E050AF, 0xE0E030CF, 0xE0E0B04F, 0xE0E0708F};
        LinearLayout r = null;
        for (int i = 0; i < 9; i++) {
            if (i % 3 == 0) r = row(pad, 1);
            key(r, String.valueOf(i + 1), n[i], KEY, false);
        }
        r = row(pad, 1);
        key(r, "Guide", 0xE0E0F20D, KEY, false);
        key(r, "0", 0xE0E08877, KEY, false);
        key(r, "Pre-CH", 0xE0E0C837, KEY, false);
    }

    private void showTouchpad() {
        stopRepeat();
        pad.removeAllViews();
        final TouchpadView area = new TouchpadView(this, new TouchpadView.Listener() {
            public void gesture(int g) {
                int[] codes = {0, 0xE0E006F9, 0xE0E08679, 0xE0E0A659, 0xE0E046B9, 0xE0E016E9, 0xE0E01AE5};
                buzz(pad);
                stopSpelling();
                send(codes[g]);
            }
            public void move(final int dx, final int dy) { pointer(dx, dy, false); }
            public void click() { buzz(pad); pointer(0, 0, true); }
        });
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(KEY);
        bg.setCornerRadius(dp(24));
        area.setBackground(bg);
        pad.addView(area, new LinearLayout.LayoutParams(-1, 0, 4));
        final CheckBox mouse = new CheckBox(this);
        mouse.setText("Browser pointer (Wi-Fi). Two-finger tap goes back.");
        mouse.setTextColor(Color.WHITE);
        mouse.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) { area.pointer = on; }
        });
        pad.addView(mouse, new LinearLayout.LayoutParams(-1, -2));
    }

    private void pointer(final int dx, final int dy, final boolean click) {
        if (tv.host().length() == 0) { say("The pointer needs the TV on Wi-Fi. Tap Set up TV."); return; }
        net.execute(new Runnable() {
            public void run() {
                try { if (click) tv.clickPointer(); else tv.movePointer(dx, dy); }
                catch (Exception e) { if (click) say("Wi-Fi error: " + e.getMessage()); }
            }
        });
    }

    private void buzz(View v) { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }

    private void setWifi(boolean on) {
        wifi = on;
        prefs.edit().putBoolean("wifi", on).apply();
        irUntil = 0;
        badge(false);
    }

    /** Shows on the mode button when key presses are going over IR instead of Wi-Fi. */
    private void badge(final boolean fallback) {
        runOnUiThread(new Runnable() {
            public void run() {
                if (modeButton != null) modeButton.setText(!wifi ? "Mode: IR" : fallback ? "Wi-Fi (IR Fallback)" : "Mode: Wi-Fi");
            }
        });
    }

    /** The phone's volume buttons control the TV while the remote is open. */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN)
            return super.onKeyDown(keyCode, event);
        stopSpelling();
        send(keyCode == KeyEvent.KEYCODE_VOLUME_UP ? 0xE0E0E01F : 0xE0E0D02F);
        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return true;
        return super.onKeyUp(keyCode, event);
    }

    void openPlayer() { casting.showPlayer(); }

    void say(final String s) {
        runOnUiThread(new Runnable() {
            public void run() { Toast.makeText(MainActivity.this, s, Toast.LENGTH_LONG).show(); }
        });
    }

    void listen(String language) {
        stopRepeat();
        stopSpelling();
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, language.equals("ml-IN") ? "\u0D2A\u0D31\u0D2F\u0D42" : "Say a TV command");
        try { startActivityForResult(i, 1); }
        catch (ActivityNotFoundException e) { say("No voice input on this phone. Install or enable the Google app."); }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        if (request == CastPanel.PICK) {
            if (data.getData() != null) casting.picked(data.getData());
            return;
        }
        if (request == CastPanel.PICK_SUBTITLE) {
            if (data.getData() != null) casting.subtitlePicked(data.getData());
            return;
        }
        if (request == CastPanel.PICK_WEB) { casting.webPicked(data); return; }
        ArrayList<String> heard = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (heard == null || heard.isEmpty()) return;
        List<String> steps = Routines.find(prefs.getString("routines", Routines.EXAMPLE), heard.get(0));
        if (steps != null) runRoutine(steps);
        else run(VoiceCommand.parse(heard.get(0)));
    }

    private void runRoutine(final List<String> steps) {
        stopSpelling();
        routine = new Runnable() {
            int i = 0;
            public void run() {
                if (routine != this) return;
                if (i >= steps.size()) { routine = null; return; }
                String step = steps.get(i++);
                long pause = Routines.waitSeconds(step) * 1000L;
                if (pause < 0) {
                    String[] c = VoiceCommand.parse(step);
                    MainActivity.this.run(c);
                    // Give the step time to finish before the next one.
                    pause = c[0].startsWith("vol") ? Integer.parseInt(c[1]) * 120L + 800
                            : c[0].equals("open") ? 4000 : 1500;
                }
                handler.postDelayed(this, pause);
            }
        };
        say("Running the routine. Press any button to stop.");
        handler.post(routine);
    }

    private void editRoutines() {
        final EditText box = new EditText(this);
        box.setText(prefs.getString("routines", Routines.EXAMPLE));
        box.setMinLines(4);
        box.setGravity(Gravity.TOP);
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        new AlertDialog.Builder(this).setTitle("Routines: name = command, wait 3, command").setView(box)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { prefs.edit().putString("routines", box.getText().toString()).apply(); }
            })
            .setNegativeButton("Cancel", null).show();
    }

    private void run(String[] c) {
        String a = c[0], arg = c[1];
        boolean hasIr = ir != null && ir.hasIrEmitter();
        if (a.equals("off")) {
            if (hasIr) sendIr(0xE0E019E6); else send(0xE0E040BF);
        } else if (a.equals("on")) {
            if (hasIr) sendIr(0xE0E09966);
            else net.execute(new Runnable() {
                public void run() {
                    try { say(tv.wake() ? "Sent a wake-up signal." : "Connect to the TV once before using this."); }
                    catch (Exception e) { say(e.getMessage()); }
                }
            });
        } else if (a.equals("volup") || a.equals("voldown")) {
            List<Integer> keys = new ArrayList<Integer>();
            for (int i = Integer.parseInt(arg); i > 0; i--) keys.add(a.equals("volup") ? 0xE0E0E01F : 0xE0E0D02F);
            spell(keys, 120);
        } else if (a.equals("channel")) {
            int[] digits = {0xE0E08877, 0xE0E020DF, 0xE0E0A05F, 0xE0E0609F, 0xE0E010EF,
                    0xE0E0906F, 0xE0E050AF, 0xE0E030CF, 0xE0E0B04F, 0xE0E0708F};
            List<Integer> keys = new ArrayList<Integer>();
            for (char d : arg.toCharArray()) keys.add(digits[Character.digit(d, 10)]);
            keys.add(0xE0E016E9);
            spell(keys, 250);
        } else if (a.equals("hdmi")) {
            // Direct HDMI keys exist only over Wi-Fi.
            if (tv.host().length() == 0) say("HDMI selection needs the TV on Wi-Fi. Tap Set up TV.");
            else sendWifi("KEY_HDMI" + arg, 0);
        } else if (a.equals("mute")) send(0xE0E0F00F);
        else if (a.equals("sleep")) send(0xE0E0C03F);
        else if (a.equals("source")) send(0xE0E0807F);
        else if (a.equals("resume")) send(0xE0E0E21D);
        else if (a.equals("pause")) send(0xE0E052AD);
        else if (a.equals("stop")) send(0xE0E0629D);
        else if (a.equals("forward")) send(0xE0E012ED);
        else if (a.equals("rewind")) send(0xE0E0A25D);
        else if (a.equals("home")) send(0xE0E09E61);
        else if (a.equals("back")) send(0xE0E01AE5);
        else if (a.equals("exit")) send(0xE0E0B44B);
        else if (a.equals("open")) open(arg, null);
        else if (a.equals("close")) closeApp(arg);
        else if (a.equals("search_youtube")) youtube(arg, false);
        else if (a.equals("search_hotstar")) open("hotstar", arg);
        else if (a.equals("play")) youtube(arg, true);
        else if (a.equals("type")) typeOnTv(arg, false);
        else if (a.equals("browser")) browse(null);
        else if (a.equals("url")) browse("https://" + arg);
        else if (a.equals("search_browser")) browse("https://www.google.com/search?q=" + Uri.encode(arg));
    }

    /** Opens an app over the network, then offers to send the query to its keyboard. */
    private void open(final String app, final String query) {
        if (tv.host().length() == 0) { say("Opening apps needs the TV on Wi-Fi. Tap Set up TV."); return; }
        net.execute(new Runnable() {
            public void run() {
                try {
                    tv.openNamed(app);
                } catch (Exception e) { say(e.getMessage()); }
                if (query != null) runOnUiThread(new Runnable() {
                    public void run() { if (!isFinishing()) keyboard(query, 2); }
                });
            }
        });
    }

    private void closeApp(final String app) {
        if (tv.host().length() == 0) { say("Closing apps needs the TV on Wi-Fi. Tap Set up TV."); return; }
        net.execute(new Runnable() {
            public void run() {
                try {
                    if (app.length() > 0) tv.closeNamed(app);
                    else if (!tv.closeVisible()) {
                        // The app on screen could not be identified, so press Exit instead.
                        runOnUiThread(new Runnable() { public void run() { send(0xE0E0B44B); } });
                    }
                } catch (Exception e) { say(e.getMessage()); }
            }
        });
    }

    /** Finds videos on the phone and sends one to the TV. The TV's screen is never navigated. */
    private void youtube(final String query, final boolean playFirst) {
        stopSpelling();
        final String apiKey = prefs.getString("ytkey", "");
        if (apiKey.length() == 0 || tv.host().length() == 0) {
            Intent i = new Intent(Intent.ACTION_SEARCH);
            i.setPackage("com.google.android.youtube");
            i.putExtra(SearchManager.QUERY, query);
            try {
                startActivity(i);
                say("Pick a video, then tap Cast and choose your TV. For search inside this app, use Play setup and Set up TV.");
            } catch (ActivityNotFoundException e) { say("Add a key in Play setup, and the TV in Set up TV."); }
            return;
        }
        // Browsing results, with pictures, happens on its own screen.
        if (!playFirst) { startActivity(new Intent(this, BrowseActivity.class).putExtra("query", query)); return; }
        say("Searching YouTube");
        video.execute(new Runnable() {
            public void run() {
                try {
                    final List<String[]> found = SamsungWifi.searchYouTube(apiKey, query);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (isFinishing()) return;
                            cast(found.get(0)[0]);
                        }
                    });
                } catch (Exception e) { say(e.getMessage()); }
            }
        });
    }

    void cast(final String videoId) {
        say("Sending to the TV");
        video.execute(new Runnable() {
            public void run() {
                try {
                    YouTubeCast.play(tv.host(), videoId, new Runnable() {
                        public void run() {
                            try { tv.openApp(SamsungWifi.YOUTUBE); } catch (Exception e) { say(e.getMessage()); }
                        }
                    });
                    // Follow the video, for the seek bar and the notification.
                    YouTubeRemote remote = null;
                    try { remote = YouTubeRemote.open(tv.host()); } catch (Exception ignored) {}
                    if (remote != null) {
                        Playback.current = remote;
                        runOnUiThread(new Runnable() {
                            public void run() { startService(new Intent(MainActivity.this, CastService.class)); }
                        });
                    }
                } catch (Exception e) { say("Could not play: " + e.getMessage()); }
            }
        });
    }

    private void playSetup() {
        LinearLayout form = column();
        form.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText key = new EditText(this);
        key.setHint("YouTube Data API key");
        key.setSingleLine(true);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setText(prefs.getString("ytkey", ""));
        form.addView(key);
        new AlertDialog.Builder(this).setTitle("Play setup").setView(form)
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    prefs.edit().putString("ytkey", key.getText().toString().trim()).apply();
                }
            })
            .setNegativeButton("Cancel", null).show();
    }

    private void keyboard(String text, int mode) {
        stopRepeat();
        stopSpelling();
        if (wifi && tv.host().length() == 0) { say("Tap Set up TV first."); return; }
        LinearLayout form = column();
        form.setPadding(dp(20), dp(8), dp(20), 0);
        TextView help = new TextView(this);
        help.setText("Finding a video works from any screen. The other two need that keyboard already open on the TV.");
        form.addView(help);
        final EditText box = new EditText(this);
        box.setHint("Letters and spaces");
        box.setSingleLine(true);
        box.setText(text);
        form.addView(box);
        final RadioGroup target = new RadioGroup(this);
        String[] labels = {"Find a YouTube video", "Browser / TV keyboard", "YouTube keyboard (arrows)"};
        for (int i = 0; i < labels.length; i++) {
            RadioButton b = new RadioButton(this);
            b.setText(labels[i]);
            b.setId(i + 1);
            target.addView(b);
        }
        target.check(mode);
        form.addView(target);
        // With the TV's own keyboard open, text appears on the TV while it is typed here.
        final Runnable live = new Runnable() {
            public void run() {
                if (target.getCheckedRadioButtonId() == 2 && tv.host().length() > 0) typeOnTv(box.getText().toString(), false);
            }
        };
        box.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                handler.removeCallbacks(live);
                handler.postDelayed(live, 300);
            }
        });
        box.setImeOptions(EditorInfo.IME_ACTION_DONE);
        final int[] delays = {180, 250, 450};
        String[] names = {"Fast", "Normal", "Slow"};
        final RadioGroup speed = new RadioGroup(this);
        speed.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < delays.length; i++) {
            RadioButton b = new RadioButton(this);
            b.setText(names[i]);
            b.setId(delays[i]);
            speed.addView(b);
        }
        speed.check(prefs.getInt("delay", 250));
        speed.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup g, int id) { prefs.edit().putInt("delay", id).apply(); }
        });
        form.addView(speed);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        final AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Type on TV").setView(scroll)
            .setPositiveButton("Search", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { submit(box.getText().toString(), target.getCheckedRadioButtonId(), true); }
            })
            .setNeutralButton("Type only", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { submit(box.getText().toString(), target.getCheckedRadioButtonId(), false); }
            })
            .setNegativeButton("Cancel", null).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        box.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int action, KeyEvent event) {
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                handler.removeCallbacks(live);
                submit(box.getText().toString(), target.getCheckedRadioButtonId(), true);
                dialog.dismiss();
                return true;
            }
        });
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) { handler.removeCallbacks(live); }
        });
        box.requestFocus();
        dialog.show();
    }

    private void submit(String text, int mode, boolean search) {
        if (text.trim().length() == 0) return;
        if (mode == 1) youtube(text.trim(), false);
        else if (mode == 3) spell(YouTubeKeys.plan(text.trim(), search, (char) 0), prefs.getInt("delay", 250));
        else typeOnTv(text, search);
    }

    private void browse(final String url) {
        if (tv.host().length() == 0) { say("The browser needs the TV on Wi-Fi. Tap Set up TV."); return; }
        net.execute(new Runnable() {
            public void run() {
                try { tv.openBrowser(url); }
                catch (Exception e) { say("Could not open the browser: " + e.getMessage()); }
            }
        });
    }

    private void spell(final List<Integer> keys, final int delay) {
        stopSpelling();
        final Runnable next = new Runnable() {
            int i = 0;
            public void run() {
                if (spelling != this) return;
                if (i >= keys.size()) { spelling = null; return; }
                send(keys.get(i++));
                handler.postDelayed(this, delay);
            }
        };
        spelling = next;
        say("Working. Press any button to stop.");
        if (!wifi) { handler.post(next); return; }
        // Connect before the first press so that none are dropped.
        net.execute(new Runnable() {
            public void run() {
                try {
                    tv.connect(ir != null && ir.hasIrEmitter() && tv.paired() ? 1500 : 4000,
                            ir != null && ir.hasIrEmitter() && tv.paired() ? 1500 : 30000);
                    handler.post(next);
                } catch (Exception e) {
                    // Each press falls back to IR by itself.
                    if (ir != null && ir.hasIrEmitter()) handler.post(next);
                    else say("Wi-Fi error: " + e.getMessage());
                }
            }
        });
    }

    private void stopSpelling() {
        if (spelling != null) handler.removeCallbacks(spelling);
        spelling = null;
    }

    private void typeOnTv(final String text, final boolean done) {
        if (tv.host().length() == 0) { say("Typing needs the TV on Wi-Fi. Tap Set up TV."); return; }
        net.execute(new Runnable() {
            public void run() {
                try {
                    tv.sendText(text);
                    if (done) { Thread.sleep(600); tv.endText(); }
                } catch (Exception e) { say("Wi-Fi error: " + e.getMessage()); }
            }
        });
    }

    private void setup() {
        final EditText ip = new EditText(this);
        ip.setHint("TV IP address, e.g. 192.168.1.20");
        ip.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        ip.setText(tv.host());
        final EditText wired = new EditText(this);
        wired.setHint("Wired MAC, only if the TV uses a cable");
        wired.setSingleLine(true);
        wired.setText(prefs.getString("wiredMac", ""));
        LinearLayout form = column();
        form.setPadding(dp(20), dp(8), dp(20), 0);
        form.addView(ip);
        form.addView(wired);
        if (prefs.getString("model", "").length() > 0) {
            TextView model = new TextView(this);
            model.setText("Connected model: " + prefs.getString("model", ""));
            form.addView(model);
        }
        new AlertDialog.Builder(this).setTitle("Samsung TV on this Wi-Fi").setView(form)
            .setPositiveButton("Connect", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    prefs.edit().putString("wiredMac", wired.getText().toString().trim()).apply();
                    pair(ip.getText().toString().trim());
                }
            })
            .setNeutralButton("Find TV", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { find(); }
            })
            .setNegativeButton("Cancel", null).show();
    }

    private void find() {
        say("Searching. This takes a few seconds.");
        net.execute(new Runnable() {
            public void run() {
                // Android drops multicast replies unless this lock is held.
                WifiManager.MulticastLock lock = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE))
                        .createMulticastLock("tv-search");
                try {
                    lock.acquire();
                    final List<String[]> list = SamsungWifi.find();
                    if (list.isEmpty()) { say("No TV found. Check it is on, or type its IP."); return; }
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (isFinishing()) return;
                            String[] names = new String[list.size()];
                            for (int i = 0; i < names.length; i++) names[i] = list.get(i)[1] + "\n" + list.get(i)[0];
                            new AlertDialog.Builder(MainActivity.this).setTitle("Choose your TV")
                                .setItems(names, new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int i) { pair(list.get(i)[0]); }
                                }).show();
                        }
                    });
                } catch (Exception e) { say(e.getMessage()); }
                finally { if (lock.isHeld()) lock.release(); }
            }
        });
    }

    private void pair(final String ip) {
        setWifi(true);
        busy = true;
        say("Connecting. Press Allow on the TV if it asks.");
        net.execute(new Runnable() {
            public void run() {
                try {
                    tv.setHost(ip);
                    tv.pair();
                    say("Connected");
                } catch (Exception e) {
                    say("Could not connect: " + e.getMessage());
                } finally { done(); }
            }
        });
    }

    private void done() {
        runOnUiThread(new Runnable() { public void run() { busy = false; } });
    }

    /** POWER in Wi-Fi mode: use the connection if there is one, else Wake-on-LAN, else IR. */
    private void power() {
        if (busy) return;
        busy = true;
        net.execute(new Runnable() {
            public void run() {
                try {
                    if (tv.isOpen() || tv.reachable(1500)) { tv.sendKey("KEY_POWER"); return; }
                    boolean woke = tv.wake();
                    if (woke) {
                        say("Waking the TV");
                        long end = System.currentTimeMillis() + 5000;
                        while (System.currentTimeMillis() < end) {
                            if (tv.reachable(800)) { tv.connect(); return; }
                            Thread.sleep(400);
                        }
                    }
                    // After a wake-up try, send the "on" code: a toggle could switch a slow-starting TV off again.
                    final int code = woke ? 0xE0E09966 : 0xE0E040BF;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (ir != null && ir.hasIrEmitter()) { sendIr(code); say("No answer over Wi-Fi, so sent IR."); }
                            else say("The TV did not answer.");
                        }
                    });
                } catch (Exception e) { say("Wi-Fi error: " + e.getMessage()); }
                finally { done(); }
            }
        });
    }

    private void sendWifi(final String name, final int irCode) {
        final boolean canUseIr = irCode != 0 && ir != null && ir.hasIrEmitter();
        // After a failure, stay on IR for a while instead of making every press wait again.
        if (canUseIr && !name.equals("KEY_POWER") && !tv.isOpen() && System.currentTimeMillis() < irUntil) {
            sendIr(irCode);
            return;
        }
        if (busy) return;
        if (tv.host().length() == 0) { say("Tap Set up TV first."); return; }
        if (name.equals("KEY_POWER")) { power(); return; }
        final boolean connecting = !tv.isOpen();
        if (connecting) busy = true;
        net.execute(new Runnable() {
            public void run() {
                try {
                    if (canUseIr && tv.paired()) tv.connect(1500, 1500);
                    tv.sendKey(name);
                    badge(false);
                } catch (Exception e) {
                    if (canUseIr) {
                        irUntil = System.currentTimeMillis() + 10000;
                        badge(true);
                        runOnUiThread(new Runnable() { public void run() { sendIr(irCode); } });
                    } else say("Wi-Fi error: " + e.getMessage());
                } finally { if (connecting) done(); }
            }
        });
    }

    private static String keyName(int code) {
        switch (code) {
            case 0xE0E040BF: return "KEY_POWER";
            case 0xE0E0807F: return "KEY_SOURCE";
            case 0xE0E0C03F: return "KEY_SLEEP";
            case 0xE0E0E01F: return "KEY_VOLUP";
            case 0xE0E0D02F: return "KEY_VOLDOWN";
            case 0xE0E0F00F: return "KEY_MUTE";
            case 0xE0E048B7: return "KEY_CHUP";
            case 0xE0E008F7: return "KEY_CHDOWN";
            case 0xE0E0F807: return "KEY_INFO";
            case 0xE0E01AE5: return "KEY_RETURN";
            case 0xE0E09E61: return "KEY_HOME";
            case 0xE0E058A7: return "KEY_MENU";
            case 0xE0E0B44B: return "KEY_EXIT";
            case 0xE0E0A25D: return "KEY_REWIND";
            case 0xE0E0E21D: return "KEY_PLAY";
            case 0xE0E052AD: return "KEY_PAUSE";
            case 0xE0E0629D: return "KEY_STOP";
            case 0xE0E012ED: return "KEY_FF";
            case 0xE0E036C9: return "KEY_RED";
            case 0xE0E028D7: return "KEY_GREEN";
            case 0xE0E0A857: return "KEY_YELLOW";
            case 0xE0E06897: return "KEY_CYAN";
            case 0xE0E006F9: return "KEY_UP";
            case 0xE0E08679: return "KEY_DOWN";
            case 0xE0E0A659: return "KEY_LEFT";
            case 0xE0E046B9: return "KEY_RIGHT";
            case 0xE0E016E9: return "KEY_ENTER";
            case 0xE0E020DF: return "KEY_1";
            case 0xE0E0A05F: return "KEY_2";
            case 0xE0E0609F: return "KEY_3";
            case 0xE0E010EF: return "KEY_4";
            case 0xE0E0906F: return "KEY_5";
            case 0xE0E050AF: return "KEY_6";
            case 0xE0E030CF: return "KEY_7";
            case 0xE0E0B04F: return "KEY_8";
            case 0xE0E0708F: return "KEY_9";
            case 0xE0E08877: return "KEY_0";
            case 0xE0E0F20D: return "KEY_GUIDE";
            case 0xE0E0C837: return "KEY_PRECH";
            default: return null;
        }
    }

    private void send(int code) {
        if (wifi) sendWifi(keyName(code), code); else sendIr(code);
    }

    private void sendIr(int code) {
        if (ir == null || !ir.hasIrEmitter()) return;
        int[] p = new int[67];
        p[0] = 4500;
        p[1] = 4500;
        for (int i = 0; i < 32; i++) {
            p[2 + i * 2] = 560;
            p[3 + i * 2] = ((code >>> (31 - i)) & 1) == 1 ? 1690 : 560;
        }
        p[66] = 560;
        try { ir.transmit(38000, p); } catch (Exception e) {
            Toast.makeText(this, "IR error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void stopRepeat() {
        if (repeating != null) handler.removeCallbacks(repeating);
        repeating = null;
    }

    /** Connects quietly while the remote is open, so the first press is not slow. */
    private final Runnable keep = new Runnable() {
        public void run() {
            if (net.isShutdown()) return;
            net.execute(new Runnable() {
                public void run() {
                    // Only with a saved permission, so that nothing pops up on the TV unasked.
                    if (tv.host().length() == 0 || !tv.paired()) return;
                    if (tv.isOpen()) { tv.ping(); return; }
                    try { tv.connect(1500, 5000); badge(false); irUntil = 0; }
                    catch (Exception e) {
                        if (tv.relocate()) try { tv.connect(1500, 5000); } catch (Exception ignored) {}
                    }
                }
            });
            handler.postDelayed(this, 20000);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(keep);
        if (wifi) handler.post(keep);
        now.start();
    }

    @Override
    protected void onPause() { super.onPause(); handler.removeCallbacks(keep); now.stop(); stopRepeat(); stopSpelling(); routine = null; }

    @Override
    protected void onDestroy() { super.onDestroy();
        // Closing a TLS socket touches the network, so keep it off the main thread.
        net.execute(new Runnable() { public void run() { tv.close(); } });
        net.shutdown();
        video.shutdownNow();
    }

    void key(LinearLayout r, String label, final int code, int color, final boolean repeat) {
        final Button btn = make(r, label, color);
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                buzz(v);
                stopSpelling();
                routine = null;
                send(code);
            }
        });
        if (!repeat) return;
        btn.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                stopRepeat();
                repeating = new Runnable() {
                    public void run() {
                        if (!btn.isPressed()) { repeating = null; return; }
                        send(code);
                        handler.postDelayed(this, 200);
                    }
                };
                handler.post(repeating);
                return true;
            }
        });
    }

    private void tab(LinearLayout r, String label, View.OnClickListener l) {
        make(r, label, 0xFF1C2333).setOnClickListener(l);
    }

    Button make(LinearLayout r, String label, int color) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(17);
        btn.setPadding(0, 0, 0, 0);
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(18));
        d.setStroke(dp(1), 0xFF44464F);
        btn.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        r.addView(btn, lp);
        return btn;
    }

    private void gap(LinearLayout r) { r.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 1)); }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row(LinearLayout parent, float weight) {
        LinearLayout l = new LinearLayout(this);
        parent.addView(l, new LinearLayout.LayoutParams(-1, 0, weight));
        return l;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
