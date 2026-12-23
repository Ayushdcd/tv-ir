package com.ayush.bplremote;

import android.app.Activity;
import android.content.SharedPreferences;
import android.hardware.ConsumerIrManager;
import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.util.ArrayList;

public class MainActivity extends Activity {
    // {address, command}. Common NEC power codes seen on generic TV boards; none is confirmed for BPL.
    private static final int[][] QUICK = {
        {0x40,0x12},{0x00,0x1C},{0x04,0x08},{0x40,0x0A},{0x00,0x01},
        {0x00,0x0C},{0x00,0x45},{0x01,0x40},{0x80,0x1C},{0x00,0x12}
    };
    private static final int[] ADDR_FIRST = {0x00,0x40,0x04,0x01,0x80,0x02,0x08,0x20,0x10,0xFE,0xBF,0x7F};
    private static final int[] CMDS = {0x12,0x1C,0x08,0x0A,0x01,0x00,0x0C,0x0D,0x45,0x46,0x57,0x14,0x02,0x03,0x15,0x1A,0x40,0x5F,0x10,0x18};

    private final ArrayList<int[]> scan = new ArrayList<int[]>();
    private final Handler handler = new Handler();
    private ConsumerIrManager ir;
    private SharedPreferences prefs;
    private TextView status, saved;
    private int pos = 0;
    private int[] last;
    private boolean running = false;

    private final Runnable step = new Runnable() {
        public void run() {
            if (!running) return;
            if (pos >= scan.size() - 1) { running = false; status.setText("Scan finished."); return; }
            pos++;
            sendScan();
            handler.postDelayed(this, 1500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ir = (ConsumerIrManager) getSystemService(CONSUMER_IR_SERVICE);
        prefs = getSharedPreferences("ir", MODE_PRIVATE);
        buildScan();
        pos = prefs.getInt("pos", -1);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 40, 40, 80);

        status = text(root, ir != null && ir.hasIrEmitter()
                ? "IR blaster found. Point the phone's top at the TV's red light."
                : "No IR blaster available to apps on this phone.", 16);

        button(root, "POWER (saved code)", new View.OnClickListener() {
            public void onClick(View v) {
                int a = prefs.getInt("a", -1);
                if (a < 0) { status.setText("Nothing saved yet. Try step 1."); return; }
                stop();
                send(a, prefs.getInt("c", 0));
            }
        });
        saved = text(root, "", 14);
        showSaved();

        text(root, "Step 1: tap one at a time, wait 5 seconds", 18);
        for (int i = 0; i < QUICK.length; i++) {
            final int[] code = QUICK[i];
            button(root, "Try code " + (i + 1) + "  " + label(code), new View.OnClickListener() {
                public void onClick(View v) { stop(); send(code[0], code[1]); }
            });
        }

        text(root, "Step 2: if none worked, auto scan. Tap STOP as soon as the TV reacts.", 18);
        button(root, "START / RESUME SCAN", new View.OnClickListener() {
            public void onClick(View v) { if (!running) { running = true; handler.post(step); } }
        });
        button(root, "STOP", new View.OnClickListener() {
            public void onClick(View v) { stop(); }
        });
        button(root, "< Previous code", new View.OnClickListener() {
            public void onClick(View v) { stop(); if (pos > 0) pos--; else pos = 0; sendScan(); }
        });
        button(root, "Next code >", new View.OnClickListener() {
            public void onClick(View v) { stop(); if (pos < scan.size() - 1) pos++; sendScan(); }
        });
        button(root, "Restart scan from beginning", new View.OnClickListener() {
            public void onClick(View v) { stop(); pos = -1; prefs.edit().putInt("pos", -1).apply(); status.setText("Scan reset."); }
        });

        button(root, "SAVE last sent code as POWER", new View.OnClickListener() {
            public void onClick(View v) {
                if (last == null) { status.setText("Send a code first."); return; }
                prefs.edit().putInt("a", last[0]).putInt("c", last[1]).apply();
                showSaved();
            }
        });

        ScrollView sv = new ScrollView(this);
        sv.setFitsSystemWindows(true);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onPause() { super.onPause(); stop(); }

    private void stop() {
        running = false;
        handler.removeCallbacks(step);
    }

    private void buildScan() {
        boolean[] used = new boolean[256];
        for (int a : ADDR_FIRST) { used[a] = true; for (int c : CMDS) scan.add(new int[]{a, c}); }
        for (int a = 0; a < 256; a++) if (!used[a]) for (int c : CMDS) scan.add(new int[]{a, c});
    }

    private void sendScan() {
        if (pos < 0) pos = 0;
        int[] code = scan.get(pos);
        send(code[0], code[1]);
        prefs.edit().putInt("pos", pos).apply();
        status.setText("Scan " + (pos + 1) + " / " + scan.size() + "  " + label(code));
    }

    private void send(int address, int command) {
        last = new int[]{address, command};
        if (ir == null || !ir.hasIrEmitter()) { status.setText("No IR blaster available."); return; }
        int data = address | ((~address & 0xFF) << 8) | (command << 16) | ((~command & 0xFF) << 24);
        int[] p = new int[2 + 64 + 1];
        p[0] = 9000;
        p[1] = 4500;
        for (int i = 0; i < 32; i++) {
            p[2 + i * 2] = 560;
            p[3 + i * 2] = ((data >>> i) & 1) == 1 ? 1690 : 560;
        }
        p[66] = 560;
        try {
            ir.transmit(38000, p);
            status.setText("Sent " + label(last));
        } catch (Exception e) {
            status.setText("IR error: " + e.getMessage());
        }
    }

    private String label(int[] c) { return String.format("[%02X:%02X]", c[0], c[1]); }

    private void showSaved() {
        int a = prefs.getInt("a", -1);
        saved.setText(a < 0 ? "Saved: none" : "Saved: " + label(new int[]{a, prefs.getInt("c", 0)}));
    }

    private TextView text(LinearLayout root, String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setPadding(0, 24, 0, 16);
        root.addView(t);
        return t;
    }

    private void button(LinearLayout root, String s, View.OnClickListener l) {
        Button btn = new Button(this);
        btn.setText(s);
        btn.setOnClickListener(l);
        root.addView(btn);
    }
}
