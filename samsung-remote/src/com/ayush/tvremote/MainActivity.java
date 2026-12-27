package com.ayush.tvremote;

import android.app.Activity;
import android.view.inputmethod.InputMethodManager;
import android.graphics.drawable.ColorDrawable;
import android.app.Dialog;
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
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.hardware.ConsumerIrManager;
import android.os.Bundle;
import android.os.Handler;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity {
    private static final int KEY = Ui.RAISED, RED = Ui.RED;
    private final Handler handler = new Handler();
    private ConsumerIrManager ir;
    private Runnable repeating;
    private LinearLayout pad;
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private final ExecutorService video = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private SamsungWifi tv;
    private Button modeButton;
    private final Button[] segments = new Button[5];
    private LinearLayout cluster, voiceBar, media, dock;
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
        SponsorBlock.load(prefs);
        tv = new SamsungWifi(prefs);
        wifi = prefs.getBoolean("wifi", false);
        casting = new CastPanel(this, prefs, tv);
        now = new NowBar(this, tv);
        buildUi();
        if (getIntent().getBooleanExtra("player", false)) casting.showPlayer();
        typeFrom(getIntent());
    }

    private void typeFrom(Intent i) {
        String text = i.getStringExtra("type");
        if (text != null && segments[3] != null) keyboard(text, i.getIntExtra("mode", 2));
    }

    /** The casting notification was tapped. */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra("player", false)) casting.showPlayer();
        typeFrom(i);
    }

    void buildUi() {
        LinearLayout root = column();
        root.setBackgroundColor(Ui.BG);
        root.setPadding(dp(10), dp(6), dp(10), dp(8));
        root.setFitsSystemWindows(true);

        // Top bar: power, connection, input, sleep and settings.
        LinearLayout top = fixed(root, 56);
        Button power = icon(top, "\u23FB", RED, 48);
        power.setTextSize(22);
        power.setContentDescription("Power");
        power.setOnClickListener(press(0xE0E040BF));
        modeButton = make(top, "", Ui.CARD);
        modeButton.setTextSize(13);
        modeButton.setSingleLine(true);
        modeButton.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { buzz(v); connectionSheet(); } });
        status();
        Button source = icon(top, "Source", Ui.CARD, 62);
        source.setTextSize(13);
        source.setOnClickListener(press(0xE0E0807F));
        Button sleep = icon(top, "Sleep", Ui.CARD, 54);
        sleep.setTextSize(13);
        sleep.setOnClickListener(press(0xE0E0C03F));
        Button gear = icon(top, "\u2699", Ui.CARD, 44);
        gear.setTextSize(22);
        gear.setContentDescription("Settings");
        gear.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { buzz(v); settingsSheet(); } });

        now.addTo(root);

        // The centre card changes with the switcher below it.
        pad = column();
        pad.setBackground(Ui.shape(this, Ui.CARD, 28));
        pad.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams card = new LinearLayout.LayoutParams(-1, 0, 4);
        card.setMargins(dp(4), dp(4), dp(4), dp(4));
        root.addView(pad, card);

        LinearLayout switcher = fixed(root, 44);
        switcher.setBackground(Ui.shape(this, Ui.CARD, 22));
        String[] names = {"D-pad", "Touch", "123", "Type", "Cast"};
        for (int i = 0; i < names.length; i++) {
            final int mode = i;
            Button b = make(switcher, names[i], 0);
            b.setTextSize(14);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { buzz(v); switchTo(mode); } });
            segments[i] = b;
        }

        // Volume and channel rockers either side of the four everyday keys.
        cluster = new LinearLayout(this);
        root.addView(cluster, new LinearLayout.LayoutParams(-1, 0, 2.6f));
        rocker(cluster, "VOL", "+", 0xE0E0E01F, "\u2212", 0xE0E0D02F);
        LinearLayout middle = column();
        cluster.addView(middle, new LinearLayout.LayoutParams(0, -1, 2.2f));
        LinearLayout r = row(middle, 1);
        key(r, "Mute", 0xE0E0F00F, Ui.CARD, false);
        key(r, "Info", 0xE0E0F807, Ui.CARD, false);
        r = row(middle, 1);
        key(r, "Return", 0xE0E01AE5, Ui.CARD, false);
        key(r, "Home", 0xE0E09E61, Ui.CARD, false);
        rocker(cluster, "CH", "\u25B2", 0xE0E048B7, "\u25BC", 0xE0E008F7);

        voiceBar = fixed(root, 60);
        voiceBar(voiceBar);

        media = fixed(root, 50);
        key(media, "\u25C0\u25C0", 0xE0E0A25D, Ui.CARD, false);
        key(media, "\u25B6", 0xE0E0E21D, Ui.CARD, false);
        key(media, "\u275A\u275A", 0xE0E052AD, Ui.CARD, false);
        key(media, "\u25A0", 0xE0E0629D, Ui.CARD, false);
        key(media, "\u25B6\u25B6", 0xE0E012ED, Ui.CARD, false);

        dock = fixed(root, 50);
        tab(dock, "Apps", new View.OnClickListener() { public void onClick(View v) { buzz(v); showApps(); } });
        custom(dock, 0);
        custom(dock, 1);
        tab(dock, "More \u25B4", new View.OnClickListener() { public void onClick(View v) { buzz(v); moreSheet(); } });
        setContentView(root);
        switchTo(0);

        if (!wifi && (ir == null || !ir.hasIrEmitter()))
            Toast.makeText(this, "No IR blaster available on this phone", Toast.LENGTH_LONG).show();
    }

    private LinearLayout fixed(LinearLayout root, int height) {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(l, new LinearLayout.LayoutParams(-1, dp(height)));
        return l;
    }

    /** A button of a set width, in dp. */
    private Button icon(LinearLayout r, String label, int color, int width) {
        Button b = make(r, label, color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(width), dp(48));
        lp.setMargins(dp(2), dp(4), dp(2), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private View.OnClickListener press(final int code) {
        return new View.OnClickListener() {
            public void onClick(View v) {
                buzz(v);
                stopSpelling();
                routine = null;
                send(code);
            }
        };
    }

    private void rocker(LinearLayout parent, String name, String up, int upCode, String down, int downCode) {
        LinearLayout pill = column();
        pill.setBackground(Ui.shape(this, Ui.CARD, 36));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        parent.addView(pill, lp);
        key(pill, up, upCode, Ui.RAISED, true);
        TextView label = new TextView(this);
        label.setText(name);
        label.setTextColor(Ui.MUTED);
        label.setGravity(Gravity.CENTER);
        pill.addView(label, new LinearLayout.LayoutParams(-1, dp(24)));
        key(pill, down, downCode, Ui.RAISED, true);
        for (int i = 0; i < 3; i += 2) {
            Button b = (Button) pill.getChildAt(i);
            LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(-1, 0, 1);
            half.setMargins(dp(4), dp(4), dp(4), dp(4));
            b.setLayoutParams(half);
            b.setTextSize(22);
            b.setContentDescription(name + (i == 0 ? " up" : " down"));
        }
    }

    private void voiceBar(LinearLayout bar) {
        final WaveView wave = new WaveView(this);
        LinearLayout speak = new LinearLayout(this);
        speak.setGravity(Gravity.CENTER);
        speak.setBackground(Ui.button(this, Ui.ACCENT, 28));
        speak.setClickable(true);
        speak.addView(wave, new LinearLayout.LayoutParams(dp(34), dp(24)));
        TextView words = new TextView(this);
        words.setText("Speak");
        words.setTextColor(Ui.TEXT);
        words.setTextSize(19);
        words.setPadding(dp(12), 0, 0, 0);
        speak.addView(words);
        speak.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                buzz(v);
                wave.pulse();
                listen(prefs.getString("lang", "en-IN"));
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        bar.addView(speak, lp);
        final Button lang = icon(bar, prefs.getString("lang", "en-IN").equals("ml-IN") ? "\u0D2E\u0D32" : "EN", Ui.CARD, 56);
        lang.setTextColor(Ui.CYAN);
        lang.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                buzz(v);
                boolean ml = !prefs.getString("lang", "en-IN").equals("ml-IN");
                prefs.edit().putString("lang", ml ? "ml-IN" : "en-IN").apply();
                lang.setText(ml ? "\u0D2E\u0D32" : "EN");
            }
        });
    }

    /** Shows one of the five centre cards: D-pad, touchpad, numbers, typing or casting. */
    private void switchTo(int mode) {
        stopRepeat();
        hideKeyboard();
        for (int i = 0; i < segments.length; i++) {
            segments[i].setBackground(Ui.button(this, i == mode ? Ui.ACCENT : 0, 18));
            segments[i].setTextColor(i == mode ? Ui.TEXT : Ui.MUTED);
        }
        // Typing needs the room above the phone's keyboard, and the cast list needs some too.
        cluster.setVisibility(mode == 3 ? View.GONE : View.VISIBLE);
        media.setVisibility(mode == 3 ? View.GONE : View.VISIBLE);
        voiceBar.setVisibility(mode >= 3 ? View.GONE : View.VISIBLE);
        dock.setVisibility(mode >= 3 ? View.GONE : View.VISIBLE);
        if (mode == 0) showArrows();
        else if (mode == 1) showTouchpad();
        else if (mode == 2) showNumbers();
        else if (mode == 3) typingCard("", 1);
        else casting.show(pad);
        pad.setAlpha(0);
        pad.animate().alpha(1).setDuration(160);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus == null) return;
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focus.getWindowToken(), 0);
        focus.clearFocus();
    }

    /** A panel that slides up from the bottom. */
    private Dialog sheet(String heading, LinearLayout content) {
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = column();
        box.setBackground(Ui.shape(this, Ui.BG, 24));
        box.setPadding(dp(12), dp(12), dp(12), dp(20));
        TextView title = new TextView(this);
        title.setText(heading);
        title.setTextColor(Ui.MUTED);
        title.setPadding(dp(8), 0, 0, dp(8));
        box.addView(title);
        box.addView(content);
        d.setContentView(box);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(0));
        d.getWindow().setGravity(Gravity.BOTTOM);
        d.show();
        d.getWindow().setLayout(-1, -2);
        return d;
    }

    private void sheetRow(LinearLayout into, String label, final Runnable action, final Dialog[] owner) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Ui.TEXT);
        b.setBackground(Ui.button(this, Ui.CARD, 16));
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                buzz(v);
                owner[0].dismiss();
                action.run();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
        lp.setMargins(0, dp(4), 0, dp(4));
        into.addView(b, lp);
    }

    private void toggleMode() {
        stopRepeat();
        setWifi(!wifi);
        if (wifi && tv.host().length() == 0) setup();
    }

    private void connectionSheet() {
        LinearLayout content = column();
        final Dialog[] d = new Dialog[1];
        sheetRow(content, wifi ? "Switch to IR" : "Switch to Wi-Fi", new Runnable() { public void run() { toggleMode(); } }, d);
        sheetRow(content, "Retry connection", new Runnable() { public void run() { retry(); } }, d);
        sheetRow(content, "Set up TV", new Runnable() { public void run() { setup(); } }, d);
        d[0] = sheet("Connection", content);
    }

    private void settingsSheet() {
        LinearLayout content = column();
        final Dialog[] d = new Dialog[1];
        sheetRow(content, "Set up TV", new Runnable() { public void run() { setup(); } }, d);
        sheetRow(content, "Play setup (YouTube key)", new Runnable() { public void run() { playSetup(); } }, d);
        sheetRow(content, "YouTube ads and sponsors", new Runnable() { public void run() { skipSetup(); } }, d);
        sheetRow(content, "Routines", new Runnable() { public void run() { editRoutines(); } }, d);
        sheetRow(content, wifi ? "Switch to IR" : "Switch to Wi-Fi", new Runnable() { public void run() { toggleMode(); } }, d);
        d[0] = sheet("Settings", content);
    }

    /** Menu, Exit and the colour keys. Stays open, as these are often pressed in turn. */
    private void moreSheet() {
        LinearLayout content = column();
        LinearLayout r = fixed(content, 56);
        key(r, "Menu", 0xE0E058A7, Ui.CARD, false);
        key(r, "Exit", 0xE0E0B44B, Ui.CARD, false);
        r = fixed(content, 52);
        String[] names = {"Red", "Green", "Yellow", "Blue"};
        int[] codes = {0xE0E036C9, 0xE0E028D7, 0xE0E0A857, 0xE0E06897};
        int[] colours = {0xFFB23B3B, 0xFF3D8F50, 0xFFC49A36, 0xFF426FC4};
        for (int i = 0; i < 4; i++) {
            key(r, "", codes[i], colours[i], false);
            r.getChildAt(i).setContentDescription(names[i]);
        }
        sheet("More keys", content);
    }

    private void retry() {
        if (!wifi || tv.host().length() == 0) { setup(); return; }
        say("Connecting");
        net.execute(new Runnable() {
            public void run() {
                try {
                    tv.relocate();
                    tv.connect(3000, 30000);
                    irUntil = 0;
                    say("Connected");
                } catch (Exception e) { say("Could not connect: " + e.getMessage()); }
                status();
            }
        });
    }

    /** The connection pill at the top. */
    private void status() {
        runOnUiThread(new Runnable() {
            public void run() {
                if (modeButton == null) return;
                boolean ready = wifi && tv.isOpen();
                modeButton.setText(!wifi ? "\u25CF  IR" : tv.host().length() == 0 ? "\u25CB  Set up TV"
                        : ready ? "\u25CF  TV is ready" : "\u25CB  Tap to retry");
                modeButton.setTextColor(!wifi || ready ? Ui.CYAN : Ui.MUTED);
            }
        });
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
        final int[] codes = {0, 0xE0E006F9, 0xE0E08679, 0xE0E0A659, 0xE0E046B9, 0xE0E016E9};
        pad.addView(new DpadView(this, new DpadView.Listener() {
            public void press(int zone) {
                stopSpelling();
                routine = null;
                send(codes[zone]);
            }
        }), new LinearLayout.LayoutParams(-1, -1));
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
        }) {
            /** A faint grid of dots, so the pad reads as a surface. */
            @Override
            protected void onDraw(Canvas c) {
                Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
                dot.setColor(Ui.BORDER);
                float step = dp(22);
                for (float x = step / 2; x < getWidth(); x += step)
                    for (float y = step / 2; y < getHeight(); y += step) c.drawCircle(x, y, dp(1.5f), dot);
            }
        };
        // Edge to edge inside the card, with the dot grid the view draws itself.
        pad.addView(area, new LinearLayout.LayoutParams(-1, 0, 1));
        final CheckBox mouse = new CheckBox(this);
        mouse.setText("Browser pointer (Wi-Fi). Two-finger tap goes back.");
        mouse.setTextColor(Ui.MUTED);
        mouse.setTextSize(12);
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

    private void badge(final boolean fallback) {
        if (!fallback) { status(); return; }
        runOnUiThread(new Runnable() {
            public void run() {
                if (modeButton == null || !wifi) return;
                modeButton.setText("Wi-Fi (IR Fallback)");
                modeButton.setTextColor(0xFFFFB020);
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

    private void skipSetup() {
        final String[] keys = {"sponsor", "selfpromo", "interaction", "intro", "outro"};
        String[] names = {"Skip ads when YouTube allows it", "Mute ads", "Skip paid sponsor parts",
                "Skip the creator's own promotions", "Skip like and subscribe reminders", "Skip intros", "Skip end cards"};
        SponsorBlock.load(prefs);
        final boolean[] on = new boolean[names.length];
        on[0] = AdSkipper.skipAds;
        on[1] = AdSkipper.muteAds;
        for (int i = 0; i < keys.length; i++)
            on[i + 2] = ("," + AdSkipper.categories + ",").contains("," + keys[i] + ",");
        new AlertDialog.Builder(this).setTitle("YouTube (segments from SponsorBlock)")
            .setMultiChoiceItems(names, on, new DialogInterface.OnMultiChoiceClickListener() {
                public void onClick(DialogInterface d, int i, boolean checked) { on[i] = checked; }
            })
            .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    StringBuilder chosen = new StringBuilder();
                    for (int i = 0; i < keys.length; i++)
                        if (on[i + 2]) chosen.append(chosen.length() > 0 ? "," : "").append(keys[i]);
                    prefs.edit().putBoolean("sb_skip", on[0]).putBoolean("sb_mute", on[1])
                            .putString("sb_categories", chosen.toString()).apply();
                    SponsorBlock.load(prefs);
                }
            })
            .setNegativeButton("Cancel", null).show();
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
        if (segments[3] == null) {
            startActivity(new Intent(this, MainActivity.class).putExtra("type", text).putExtra("mode", mode));
            finish();
            return;
        }
        switchTo(3);
        typingCard(text, mode);
    }

    /** A chip in a set where one is chosen. */
    private Button[] chips(LinearLayout parent, String[] names) {
        LinearLayout r = fixed(parent, 44);
        Button[] out = new Button[names.length];
        for (int i = 0; i < names.length; i++) {
            out[i] = make(r, names[i], Ui.RAISED);
            out[i].setTextSize(13);
        }
        return out;
    }

    private void choose(Button[] chips, int chosen) {
        for (int i = 0; i < chips.length; i++)
            chips[i].setBackground(Ui.button(this, i == chosen ? Ui.ACCENT : Ui.RAISED, 18));
    }

    private void typingCard(String text, int mode) {
        stopRepeat();
        stopSpelling();
        pad.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        LinearLayout form = column();
        scroll.addView(form);
        pad.addView(scroll, new LinearLayout.LayoutParams(-1, -1));

        final EditText box = new EditText(this);
        box.setHint("Type on TV");
        box.setSingleLine(true);
        box.setTextColor(Ui.TEXT);
        box.setHintTextColor(Ui.MUTED);
        box.setText(text);
        box.setBackground(Ui.shape(this, Ui.BG, 16));
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setImeOptions(EditorInfo.IME_ACTION_DONE);
        form.addView(box, new LinearLayout.LayoutParams(-1, -2));

        // The actions sit right under the box, so they stay above the phone's keyboard.
        LinearLayout actions = fixed(form, 52);
        final Button type = make(actions, "Type only", Ui.RAISED);
        final Button search = make(actions, "Search", Ui.ACCENT);

        final int[] target = {mode};
        final Button[] targets = chips(form, new String[]{"YouTube Search", "TV Keyboard", "Arrow Typing"});
        choose(targets, mode - 1);
        final TextView help = new TextView(this);
        help.setTextColor(Ui.MUTED);
        help.setTextSize(12);
        help.setPadding(dp(4), dp(4), dp(4), dp(4));
        help.setText("YouTube Search works from any screen. The other two need that keyboard open on the TV.");
        final int[] delays = {180, 250, 450};
        final Button[] speeds = chips(form, new String[]{"Fast", "Normal", "Slow"});
        choose(speeds, prefs.getInt("delay", 250) == 180 ? 0 : prefs.getInt("delay", 250) == 450 ? 2 : 1);
        form.addView(help);
        for (int i = 0; i < 3; i++) {
            final int n = i;
            targets[i].setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { buzz(v); target[0] = n + 1; choose(targets, n); }
            });
            speeds[i].setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { buzz(v); prefs.edit().putInt("delay", delays[n]).apply(); choose(speeds, n); }
            });
        }

        // With the TV's own keyboard open, text appears on the TV while it is typed here.
        final Runnable live = new Runnable() {
            public void run() {
                if (box.isShown() && target[0] == 2 && tv.host().length() > 0) typeOnTv(box.getText().toString(), false);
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
        final View.OnClickListener send = new View.OnClickListener() {
            public void onClick(View v) {
                buzz(v);
                if (wifi && tv.host().length() == 0) { say("Tap Set up TV first."); return; }
                handler.removeCallbacks(live);
                submit(box.getText().toString(), target[0], v != type);
            }
        };
        type.setOnClickListener(send);
        search.setOnClickListener(send);
        box.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int action, KeyEvent event) {
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                send.onClick(search);
                hideKeyboard();
                return true;
            }
        });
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
                    status();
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
    private int retryAfter = 3000;

    private final Runnable keep = new Runnable() {
        public void run() {
            if (net.isShutdown()) return;
            net.execute(new Runnable() {
                public void run() {
                    // Only with a saved permission, so that nothing pops up on the TV unasked.
                    if (tv.host().length() == 0 || !tv.paired()) { status(); return; }
                    if (tv.isOpen()) tv.ping();
                    if (!tv.isOpen()) try { tv.connect(3000, 5000); }
                    catch (Exception e) {
                        if (tv.relocate()) try { tv.connect(3000, 5000); } catch (Exception ignored) {}
                    }
                    if (tv.isOpen()) { badge(false); irUntil = 0; }
                    status();
                }
            });
            // Try again soon after a failure, then less often.
            retryAfter = tv.isOpen() ? 3000 : Math.min(20000, retryAfter * 2);
            handler.postDelayed(this, tv.isOpen() ? 10000 : retryAfter);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(keep);
        retryAfter = 1500;
        if (wifi) {
            // The connection may have died while the phone slept.
            net.execute(new Runnable() { public void run() { tv.stillThere(); } });
            handler.post(keep);
        }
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
        make(r, label, Ui.RAISED).setOnClickListener(l);
    }

    Button make(LinearLayout r, String label, int color) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextColor(Ui.TEXT);
        btn.setTextSize(16);
        btn.setPadding(0, 0, 0, 0);
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setBackground(Ui.button(this, color, 18));
        btn.setStateListAnimator(null);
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

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
