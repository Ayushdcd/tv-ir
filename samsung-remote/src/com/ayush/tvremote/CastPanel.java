package com.ayush.tvremote;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The Cast tab: saved links and phone videos that can be played on the TV. */
class CastPanel {
    static final int PICK = 2;
    private final MainActivity app;
    private final SharedPreferences prefs;
    private final SamsungWifi tv;
    private final ExecutorService work = Executors.newCachedThreadPool();
    private LinearLayout pad;
    private TextView status;

    CastPanel(MainActivity app, SharedPreferences prefs, SamsungWifi tv) {
        this.app = app;
        this.prefs = prefs;
        this.tv = tv;
    }

    void show(LinearLayout into) {
        pad = into;
        pad.removeAllViews();
        LinearLayout top = bar();
        status = new TextView(app);
        status.setTextColor(Color.LTGRAY);
        top.addView(status, new LinearLayout.LayoutParams(0, -2, 2));
        button(top, "Retry", new View.OnClickListener() { public void onClick(View v) { check(); } });
        button(top, "Stop", new View.OnClickListener() { public void onClick(View v) { stop(); } });
        LinearLayout add = bar();
        button(add, "Add URL", new View.OnClickListener() { public void onClick(View v) { addUrl(); } });
        button(add, "Add file", new View.OnClickListener() { public void onClick(View v) { addFile(); } });

        ScrollView scroll = new ScrollView(app);
        LinearLayout list = app.column();
        scroll.addView(list);
        pad.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        List<String[]> saved = library();
        LinearLayout row = null;
        for (int i = 0; i < saved.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(app);
                list.addView(row, new LinearLayout.LayoutParams(-1, app.dp(96)));
            }
            tile(row, saved.get(i));
        }
        if (saved.size() % 2 == 1) row.addView(new View(app), new LinearLayout.LayoutParams(0, -1, 1));
        check();
    }

    private LinearLayout bar() {
        LinearLayout r = new LinearLayout(app);
        pad.addView(r, new LinearLayout.LayoutParams(-1, app.dp(48)));
        return r;
    }

    private Button button(LinearLayout r, String label, View.OnClickListener l) {
        Button b = app.make(r, label, 0xFF3A3B42);
        b.setTextSize(14);
        b.setOnClickListener(l);
        return b;
    }

    private void tile(LinearLayout row, final String[] item) {
        final Button b = button(row, item[0], new View.OnClickListener() { public void onClick(View v) { play(item[0], item[1]); } });
        b.setMaxLines(3);
        b.setPadding(app.dp(6), app.dp(4), app.dp(6), app.dp(4));
        b.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                new AlertDialog.Builder(app).setTitle("Remove from the list?").setMessage(item[0])
                    .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { remember(null, item[1]); show(pad); }
                    })
                    .setNegativeButton("Cancel", null).show();
                return true;
            }
        });
        if (!item[1].startsWith("content:")) return;
        work.execute(new Runnable() {
            public void run() {
                MediaMetadataRetriever m = new MediaMetadataRetriever();
                try {
                    m.setDataSource(app, Uri.parse(item[1]));
                    Bitmap frame = m.getFrameAtTime(1000000);
                    if (frame == null) return;
                    int height = app.dp(56);
                    final Bitmap small = Bitmap.createScaledBitmap(frame,
                            Math.max(1, frame.getWidth() * height / frame.getHeight()), height, true);
                    app.runOnUiThread(new Runnable() {
                        public void run() {
                            BitmapDrawable picture = new BitmapDrawable(app.getResources(), small);
                            picture.setBounds(0, 0, small.getWidth(), small.getHeight());
                            b.setCompoundDrawables(null, picture, null, null);
                            b.setMaxLines(1);
                        }
                    });
                } catch (Exception ignored) {
                } finally {
                    try { m.release(); } catch (Exception ignored) {}
                }
            }
        });
    }

    private void say(final String s) {
        app.runOnUiThread(new Runnable() {
            public void run() {
                if (status != null) status.setText(s);
                Toast.makeText(app, s, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void check() {
        status.setText("Checking the TV");
        final TextView line = status;
        work.execute(new Runnable() {
            public void run() {
                final boolean up = tv.host().length() > 0 && tv.reachable(2500);
                app.runOnUiThread(new Runnable() {
                    public void run() {
                        line.setText(tv.host().length() == 0 ? "Tap Set up TV first." : up ? "TV is ready."
                                : "TV is not reachable. Turn it on and check the connection.");
                    }
                });
            }
        });
    }

    private void addUrl() {
        final EditText box = new EditText(app);
        box.setHint("https://... video or web page");
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(app).setTitle("Play a link").setView(box)
            .setPositiveButton("Play", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    String url = box.getText().toString().trim();
                    if (url.length() == 0) return;
                    if (!url.matches("(?i)https?://.*")) url = "https://" + url;
                    url = url.replaceAll("\\s", "%20");
                    remember(PageVideo.title(url), url);
                    show(pad);
                    play(PageVideo.title(url), url);
                }
            })
            .setNegativeButton("Cancel", null).show();
    }

    private void addFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("video/*");
        try { app.startActivityForResult(i, PICK); }
        catch (ActivityNotFoundException e) { say("This phone has no file picker."); }
    }

    void picked(Uri uri) {
        try { app.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (SecurityException ignored) {}
        String name = "Video";
        Cursor c = app.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
        if (c != null) {
            if (c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
            c.close();
        }
        remember(name, uri.toString());
        if (pad != null) show(pad);
        play(name, uri.toString());
    }

    /** Saved videos as {name, address}, newest first. */
    private List<String[]> library() {
        List<String[]> out = new ArrayList<String[]>();
        for (String line : prefs.getString("library", "").split("\n")) {
            String[] parts = line.split("\t");
            if (parts.length == 2) out.add(parts);
        }
        return out;
    }

    /** Adds a video to the list, or removes it if name is null. */
    private void remember(String name, String address) {
        StringBuilder s = new StringBuilder();
        if (name != null) s.append(name.replaceAll("[\t\n]", " ")).append('\t').append(address).append('\n');
        int kept = 0;
        for (String[] item : library())
            if (!item[1].equals(address) && kept++ < 29) s.append(item[0]).append('\t').append(item[1]).append('\n');
        prefs.edit().putString("library", s.toString()).apply();
    }

    private void play(final String name, final String address) {
        if (tv.host().length() == 0) { say("Tap Set up TV first."); return; }
        String id = PageVideo.youtubeId(address);
        if (id != null) { app.cast(id); return; }
        say("Getting the video");
        work.execute(new Runnable() {
            public void run() {
                try {
                    if (address.startsWith("content:")) { send(name, CastServer.extension(name), file(Uri.parse(address))); return; }
                    final List<String> found = PageVideo.find(address);
                    if (found.isEmpty()) { say("No video file found on that page. It may be protected or built by scripts."); return; }
                    if (found.size() == 1) { sendLink(found.get(0)); return; }
                    app.runOnUiThread(new Runnable() {
                        public void run() {
                            if (app.isFinishing()) return;
                            String[] names = new String[found.size()];
                            for (int i = 0; i < names.length; i++) names[i] = PageVideo.title(found.get(i));
                            new AlertDialog.Builder(app).setTitle("Videos on this page")
                                .setItems(names, new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, final int i) {
                                        work.execute(new Runnable() {
                                            public void run() {
                                                try { sendLink(found.get(i)); }
                                                catch (Exception e) { say(e.getMessage()); }
                                            }
                                        });
                                    }
                                })
                                .setNegativeButton("Cancel", null).show();
                        }
                    });
                } catch (Exception e) { say("Could not play: " + e.getMessage()); }
            }
        });
    }

    private void sendLink(String url) throws Exception {
        String extension = CastServer.extension(url);
        // A playlist points at many other files, so the TV has to fetch it itself.
        if (extension.equals("m3u8")) {
            Dlna.play(tv.host(), url, PageVideo.title(url), CastServer.mime(extension));
            say("Sent a live/playlist stream. Not every TV can play these.");
            return;
        }
        send(PageVideo.title(url), extension, CastServer.remote(url));
    }

    private void send(String title, String extension, CastServer.Item item) throws Exception {
        // The TV must be given the phone's address on the network they share.
        DatagramSocket probe = new DatagramSocket();
        String own;
        try {
            probe.connect(InetAddress.getByName(tv.host()), 9);
            own = probe.getLocalAddress().getHostAddress();
        } finally { probe.close(); }
        CastServer server = CastServer.get();
        String url = "http://" + own + ":" + server.port() + server.add(tv.host(), extension, item);
        app.startService(new Intent(app, CastService.class));
        try {
            Dlna.play(tv.host(), url, title, CastServer.mime(extension));
        } catch (Exception e) {
            app.startService(new Intent(app, CastService.class).setAction("stop"));
            throw e;
        }
        say("Playing on the TV. Keep the phone on this Wi-Fi.");
    }

    private void stop() {
        work.execute(new Runnable() {
            public void run() {
                try { Dlna.stop(tv.host()); say("Stopped."); }
                catch (Exception e) { say(e.getMessage()); }
                app.startService(new Intent(app, CastService.class).setAction("stop"));
            }
        });
    }

    private CastServer.Item file(final Uri uri) {
        return new CastServer.Item() {
            public CastServer.Part open(long from, long to) throws IOException {
                AssetFileDescriptor f = app.getContentResolver().openAssetFileDescriptor(uri, "r");
                if (f == null) throw new FileNotFoundException();
                CastServer.Part p = new CastServer.Part();
                p.total = f.getLength();
                p.start = from;
                FileInputStream in = f.createInputStream();
                p.in = in;
                if (p.total < 0) p.total = in.getChannel().size();
                CastServer.skip(in, from);
                return p;
            }
        };
    }
}
