package com.ayush.tvremote;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.view.Gravity;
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
    static final int PICK = 2, PICK_SUBTITLE = 3, PICK_WEB = 4;

    /** What is playing now, kept so that quality and subtitles can be changed. */
    private static class Session {
        final String title;
        /** What was tapped to start it: the saved link, or the video's own address. */
        String link;
        String address;
        Map<String, String> headers;
        byte[] subtitle;
        /** Set when one audio language was chosen: the changes that hide the others. */
        List<Tracks.Patch> patches;
        int audio = -1;
        final List<String> captions = new ArrayList<String>();
        final List<String[]> qualities = new ArrayList<String[]>();
        Session(String title, String address) { this.title = title; this.address = address; this.link = address; }
    }

    private interface Action { void run() throws Exception; }

    private static volatile Session session;
    static volatile boolean downloading;
    /** The saved link whose video is being chosen. */
    private volatile String link;
    /** The title and picture of the page last opened. */
    private volatile Map<String, String> about = new HashMap<String, String>();
    private AlertDialog controls;
    private TextView heading;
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
        status.setTextColor(Ui.MUTED);
        status.setTextSize(12);
        status.setMaxLines(3);
        status.setPadding(app.dp(8), 0, 0, 0);
        top.addView(status, new LinearLayout.LayoutParams(0, -2, 2));
        button(top, "Retry", new View.OnClickListener() { public void onClick(View v) { check(); } });
        button(top, "Player", new View.OnClickListener() {
            public void onClick(View v) { if (session == null) say("Nothing is playing yet."); else player(); }
        });
        LinearLayout add = bar();
        button(add, "YouTube", new View.OnClickListener() {
            public void onClick(View v) { app.startActivity(new Intent(app, BrowseActivity.class)); }
        });
        button(add, "Web", new View.OnClickListener() { public void onClick(View v) { website(""); } });
        button(add, "URL", new View.OnClickListener() { public void onClick(View v) { addUrl(); } });
        button(add, "File", new View.OnClickListener() { public void onClick(View v) { addFile(); } });
        button(add, "Seedr", new View.OnClickListener() { public void onClick(View v) { website("https://www.seedr.cc/"); } });
        for (int i = 0; i < add.getChildCount(); i++) ((Button) add.getChildAt(i)).setTextSize(12);

        ScrollView scroll = new ScrollView(app);
        LinearLayout list = app.column();
        scroll.addView(list);
        pad.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        List<String[]> saved = library();
        LinearLayout row = null;
        for (int i = 0; i < saved.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(app);
                list.addView(row, new LinearLayout.LayoutParams(-1, app.dp(128)));
            }
            tile(row, saved.get(i));
        }
        if (saved.size() % 2 == 1) row.addView(new View(app), new LinearLayout.LayoutParams(0, -1, 1));
        check();
    }

    private LinearLayout bar() {
        LinearLayout r = new LinearLayout(app);
        pad.addView(r, new LinearLayout.LayoutParams(-1, app.dp(46)));
        return r;
    }

    private Button button(LinearLayout r, String label, View.OnClickListener l) {
        Button b = app.make(r, label, Ui.RAISED);
        b.setTextSize(14);
        if (l != null) b.setOnClickListener(haptic(l));
        return b;
    }

    private View.OnClickListener haptic(final View.OnClickListener l) {
        return new View.OnClickListener() {
            public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                l.onClick(v);
            }
        };
    }

    /** A saved video: its picture with the name under it. */
    private void tile(LinearLayout row, final String[] item) {
        LinearLayout box = app.column();
        box.setBackground(Ui.button(app, Ui.RAISED, 16));
        box.setClipToOutline(true);
        final ImageView picture = new ImageView(app);
        picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        box.addView(picture, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView name = new TextView(app);
        name.setText(item[0]);
        name.setTextColor(Color.WHITE);
        name.setTextSize(12);
        name.setMaxLines(2);
        name.setGravity(Gravity.CENTER);
        name.setPadding(app.dp(4), app.dp(2), app.dp(4), app.dp(2));
        box.addView(name, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        lp.setMargins(app.dp(4), app.dp(4), app.dp(4), app.dp(4));
        row.addView(box, lp);
        box.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                play(item[0], item[1]);
            }
        });
        box.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                new AlertDialog.Builder(app).setTitle("Remove from the list?").setMessage(item[0])
                    .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            remember(null, item[1]);
                            // A downloaded video is deleted along with its entry.
                            if (item[1].startsWith("file:")) new File(Uri.parse(item[1]).getPath()).delete();
                            show(pad);
                        }
                    })
                    .setNegativeButton("Cancel", null).show();
                return true;
            }
        });
        String id = PageVideo.youtubeId(item[1]);
        if (item[2].length() > 0 || id != null) {
            Images.show(picture, id != null ? YouTubeData.thumbnail(id) : item[2]);
            return;
        }
        if (!item[1].startsWith("content:") && !item[1].startsWith("file:")) {
            picture.setImageResource(android.R.drawable.ic_media_play);
            picture.setScaleType(ImageView.ScaleType.CENTER);
            return;
        }
        work.execute(new Runnable() {
            public void run() {
                MediaMetadataRetriever m = new MediaMetadataRetriever();
                try {
                    m.setDataSource(app, Uri.parse(item[1]));
                    Bitmap frame = m.getFrameAtTime(1000000);
                    if (frame == null) return;
                    int height = app.dp(90);
                    final Bitmap small = Bitmap.createScaledBitmap(frame,
                            Math.max(1, frame.getWidth() * height / frame.getHeight()), height, true);
                    app.runOnUiThread(new Runnable() { public void run() { picture.setImageBitmap(small); } });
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
            if (parts.length >= 2) out.add(new String[]{parts[0], parts[1], parts.length > 2 ? parts[2] : ""});
        }
        return out;
    }

    /** Adds a video to the list, or removes it if name is null. */
    private void remember(String name, String address) { remember(name, address, ""); }

    private synchronized void remember(String name, String address, String picture) {
        StringBuilder s = new StringBuilder();
        if (name != null) s.append(name.replaceAll("[\t\n]", " ")).append('\t').append(address).append('\t').append(picture).append('\n');
        int kept = 0;
        for (String[] item : library())
            if (!item[1].equals(address) && kept++ < 29) s.append(item[0]).append('\t').append(item[1]).append('\t').append(item[2]).append('\n');
        prefs.edit().putString("library", s.toString()).apply();
    }

    private void play(final String name, final String address) {
        if (tv.host().length() == 0) { say("Tap Set up TV first."); return; }
        unlessPlaying(address, new Runnable() { public void run() { open(name, address); } });
    }

    /** Shows the player if this link or video is on the TV now; otherwise carries on. */
    private void unlessPlaying(final String chosen, final Runnable otherwise) {
        final Session s = session;
        if (s == null || !(chosen.equals(s.link) || chosen.equals(s.address))) { otherwise.run(); return; }
        work.execute(new Runnable() {
            public void run() {
                String state = "";
                try { state = Dlna.state(tv.host()); } catch (Exception ignored) {}
                final boolean on = state.equals("PLAYING") || state.startsWith("PAUSED") || state.equals("TRANSITIONING");
                app.runOnUiThread(new Runnable() {
                    public void run() { if (on) player(); else otherwise.run(); }
                });
            }
        });
    }

    private void open(final String name, final String address) {
        final String id = PageVideo.youtubeId(address);
        if (id != null) {
            app.cast(id);
            work.execute(new Runnable() {
                public void run() {
                    try {
                        String title = YouTubeData.title(id);
                        if (title.length() > 0) saved(title, address, "");
                    } catch (Exception ignored) {}
                }
            });
            return;
        }
        say("Getting the video");
        work.execute(new Runnable() {
            public void run() {
                try {
                    if (address.startsWith("content:")) {
                        Session s = new Session(name, address);
                        send(s, 0);
                        return;
                    }
                    if (address.startsWith("file:")) { send(new Session(name, address), 0); return; }
                    final Map<String, String> headers = new HashMap<String, String>();
                    final Map<String, String> info = new HashMap<String, String>();
                    final List<String> found = PageVideo.find(address, headers, info);
                    about = info;
                    if (info.containsKey("title") && !found.contains(address))
                        saved(info.get("title"), address, info.containsKey("image") ? info.get("image") : "");
                    if (found.isEmpty()) {
                        say("The page hides its video. Play it here and tap the videos button.");
                        app.runOnUiThread(new Runnable() { public void run() { website(address); } });
                        return;
                    }
                    link = address;
                    if (found.size() == 1) { ask(found.get(0), found, headers, null); return; }
                    app.runOnUiThread(new Runnable() {
                        public void run() {
                            if (app.isFinishing()) return;
                            String[] names = new String[found.size()];
                            for (int i = 0; i < names.length; i++) names[i] = PageVideo.label(found.get(i));
                            new AlertDialog.Builder(app).setTitle(info.containsKey("title") ? info.get("title") : "Videos on this page")
                                .setItems(names, new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, final int i) {
                                        ask(found.get(i), found, headers, null);
                                    }
                                })
                                .setNegativeButton("Cancel", null).show();
                        }
                    });
                } catch (Exception e) {
                    // A site that turns the app away may still serve its page to the in-app web page.
                    if (address.startsWith("http") && String.valueOf(e.getMessage()).contains("403")) {
                        say("The site refused the app (403). Play the video here and tap the videos button.");
                        app.runOnUiThread(new Runnable() { public void run() { website(address); } });
                    } else say("Could not play: " + e.getMessage());
                }
            }
        });
    }

    /** Updates a saved link with what was learnt about it. */
    private void saved(String name, String address, String picture) {
        remember(name, address, picture);
        app.runOnUiThread(new Runnable() { public void run() { if (pad != null && status.isShown()) show(pad); } });
    }

    /** Asks whether to play straight away or save the video on the phone first. */
    private void ask(final String url, final List<String> others, final Map<String, String> headers, final List<String> captions) {
        app.runOnUiThread(new Runnable() {
            public void run() {
                if (app.isFinishing()) return;
                Session s = session;
                if (s != null && url.equals(s.address)) { unlessPlaying(url, new Runnable() { public void run() { prompt(); } }); return; }
                prompt();
            }
            private void prompt() {
                final boolean stream = CastServer.extension(url).equals("m3u8");
                Map<String, String> info = about;
                LinearLayout form = app.column();
                form.setPadding(app.dp(20), app.dp(8), app.dp(20), 0);
                if (info.containsKey("image")) {
                    ImageView picture = new ImageView(app);
                    picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    form.addView(picture, new LinearLayout.LayoutParams(-1, app.dp(160)));
                    Images.show(picture, info.get("image"));
                }
                final TextView words = new TextView(app);
                final String text = (PageVideo.quality(url).length() > 0 ? PageVideo.quality(url) + "  \u00B7  " : "")
                        + (stream ? "Stream. Downloading it first works on more TVs."
                        : CastServer.extension(url).toUpperCase(Locale.ROOT) + ". If it will not play now, download it first.");
                words.setText(text);
                form.addView(words);
                if (!stream) work.execute(new Runnable() {
                    public void run() {
                        try {
                            HttpURLConnection c = CastServer.connect(url, "bytes=0-0", headers);
                            String range = c.getHeaderField("Content-Range");
                            c.disconnect();
                            if (range == null || !range.matches(".*/\\d+")) return;
                            final long size = Long.parseLong(range.substring(range.indexOf('/') + 1));
                            app.runOnUiThread(new Runnable() {
                                public void run() { words.setText(size / 1000000 + " MB  \u00B7  " + text); }
                            });
                        } catch (Exception ignored) {}
                    }
                });
                new AlertDialog.Builder(app).setTitle(info.containsKey("title") ? info.get("title") : PageVideo.title(url)).setView(form)
                    .setPositiveButton("Download, then play", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) { pickQuality(url, headers); }
                    })
                    .setNegativeButton("Play now", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            work.execute(new Runnable() {
                                public void run() { start(url, others, headers, captions); }
                            });
                        }
                    }).show();
            }
        });
    }

    /** A stream can hold several qualities; choose one before downloading. */
    private void pickQuality(final String url, final Map<String, String> headers) {
        if (!CastServer.extension(url).equals("m3u8")) { download(url, url, headers); return; }
        work.execute(new Runnable() {
            public void run() {
                try {
                    final List<String[]> v = PageVideo.variants(new String(PageVideo.download(url, headers, 4000000), "UTF-8"), url);
                    if (v.size() < 2) { download(url, url, headers); return; }
                    app.runOnUiThread(new Runnable() {
                        public void run() {
                            String[] names = new String[v.size()];
                            for (int i = 0; i < names.length; i++) names[i] = v.get(i)[0];
                            new AlertDialog.Builder(app).setTitle("Quality to download").setItems(names, new DialogInterface.OnClickListener() {
                                // The master list is passed on so that separate sound is noticed.
                                public void onClick(DialogInterface d, int i) { download(i == 0 ? url : v.get(i)[1], url, headers); }
                            }).show();
                        }
                    });
                } catch (Exception e) { say("Could not download: " + e.getMessage()); }
            }
        });
    }

    private void download(final String url, final String named, final Map<String, String> headers) {
        app.runOnUiThread(new Runnable() {
            public void run() {
                if (app.isFinishing()) return;
                if (downloading) { say("One download is already running."); return; }
                downloading = true;
                final boolean[] cancelled = {false};
                final ProgressDialog box = new ProgressDialog(app);
                box.setTitle("Downloading");
                box.setMessage("Starting");
                box.setCancelable(false);
                box.setButton(DialogInterface.BUTTON_NEGATIVE, "Cancel", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { cancelled[0] = true; }
                });
                box.show();
                // The foreground service keeps the download going with the screen off.
                app.startService(new Intent(app, CastService.class));
                work.execute(new Runnable() {
                    long shown;
                    public void run() {
                        String name = PageVideo.title(named);
                        if (name.startsWith("master.") || name.startsWith("index.")) name = "video " + PageVideo.quality(url);
                        try {
                            File saved = Download.save(url, headers, folder(), name, new Download.Progress() {
                                public boolean update(final int percent, final long bytes) {
                                    if (System.currentTimeMillis() - shown > 500) {
                                        shown = System.currentTimeMillis();
                                        app.runOnUiThread(new Runnable() {
                                            public void run() {
                                                box.setMessage((percent < 0 ? "" : percent + "%  ") + bytes / 1000000 + " MB");
                                            }
                                        });
                                    }
                                    return !cancelled[0];
                                }
                            });
                            final String address = Uri.fromFile(saved).toString();
                            remember(saved.getName(), address);
                            app.runOnUiThread(new Runnable() { public void run() { if (pad != null && status.isShown()) show(pad); } });
                            send(new Session(saved.getName(), address), 0);
                        } catch (Exception e) { say("Could not download: " + e.getMessage()); }
                        finally {
                            downloading = false;
                            if (session == null) release();
                            app.runOnUiThread(new Runnable() {
                                public void run() { try { box.dismiss(); } catch (Exception ignored) {} }
                            });
                        }
                    }
                });
            }
        });
    }

    /** Downloads are kept in the app's own folder, so they do not appear in the phone's gallery. */
    private File folder() {
        File f = app.getExternalFilesDir("videos");
        return f != null ? f : new File(app.getFilesDir(), "videos");
    }

    /** Plays one of the videos a page offered. Runs on a worker thread. */
    private void start(String url, List<String> others, Map<String, String> headers, List<String> captions) {
        try {
            Session s = new Session(PageVideo.title(url), url);
            if (link != null) s.link = link;
            s.headers = headers;
            if (captions != null) s.captions.addAll(captions);
            // Other files that name a quality are offered as quality choices.
            for (String o : others)
                if (PageVideo.quality(o).length() > 0) s.qualities.add(new String[]{PageVideo.quality(o), o});
            if (s.qualities.size() < 2) s.qualities.clear();
            if (CastServer.extension(url).equals("m3u8")) {
                List<String[]> v = PageVideo.variants(new String(PageVideo.download(url, headers, 500000), "UTF-8"), url);
                if (!v.isEmpty()) {
                    s.qualities.clear();
                    s.qualities.add(new String[]{"Auto", url});
                    s.qualities.addAll(v);
                }
            }
            if (!CastServer.extension(url).equals("m3u8")) {
                // Ask the website first, so that its refusal is not reported as a TV problem.
                int code = probe(url, headers);
                // Some sites refuse the extra details but accept a plain request.
                if (code == 403 && probe(url, null) / 100 == 2) {
                    s.headers = null;
                    code = 200;
                }
                if (code != 200 && code != 206) {
                    say("The website refused the video (" + code + "). Open the page with Cast > Website instead.");
                    return;
                }
            }
            send(s, 0);
        } catch (Exception e) { say("Could not play: " + e.getMessage() + " Try Download, then play."); }
    }

    private static int probe(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection c = CastServer.connect(url, "bytes=0-0", headers);
        try { return c.getResponseCode(); }
        finally { c.disconnect(); }
    }

    /** Sends the session to the TV, continuing from `resume` seconds. Runs on a worker thread. */
    private synchronized void send(final Session s, int resume) throws Exception {
        String extension = CastServer.extension(s.address.startsWith("content:") ? s.title : s.address);
        String video, subtitle = null;
        // The TV must be given the phone's address on the network they share.
        DatagramSocket probe = new DatagramSocket();
        String own;
        try {
            probe.connect(InetAddress.getByName(tv.host()), 9);
            own = probe.getLocalAddress().getHostAddress();
        } finally { probe.close(); }
        CastServer server = CastServer.get();
        String base = "http://" + own + ":" + server.port();
        if (s.subtitle != null) subtitle = base + server.add(tv.host(), "srt", CastServer.bytes(s.subtitle));
        // A playlist points at many other files, so the TV has to fetch it itself.
        if (extension.equals("m3u8")) video = s.address;
        else {
            CastServer.Item item = source(s);
            if (s.patches != null) item = Tracks.patched(item, s.patches);
            String path = server.add(tv.host(), extension, item);
            if (subtitle != null) server.subtitle(path, subtitle);
            video = base + path;
        }
        app.startService(new Intent(app, CastService.class));
        try {
            Dlna.play(tv.host(), video, s.title, CastServer.mime(extension), subtitle);
        } catch (Exception e) {
            release();
            throw e;
        }
        session = s;
        Playback.current = new Playback.Cast(tv.host(), s.title);
        say(extension.equals("m3u8") ? "Sent a stream. Not every TV can play these." : "Playing on the TV. Keep the phone on this Wi-Fi.");
        app.runOnUiThread(new Runnable() {
            public void run() {
                player();
                CastService.askToStayAwake(app);
            }
        });
        if (resume > 0) {
            // The TV only accepts a jump once the video has started.
            for (int i = 0; i < 20 && !Dlna.state(tv.host()).equals("PLAYING"); i++) Thread.sleep(500);
            Dlna.seek(tv.host(), resume);
        }
    }

    private CastServer.Item source(Session s) {
        return s.address.startsWith("content:") || s.address.startsWith("file:")
                ? file(Uri.parse(s.address)) : CastServer.remote(s.address, s.headers);
    }

    /** Reads the languages in the file and lets one be chosen. */
    private void audio() {
        final Session s = session;
        if (CastServer.extension(s.address).equals("m3u8")) {
            say("Audio cannot be chosen for a stream. Use the original MKV or MP4 file.");
            return;
        }
        say("Reading the audio tracks");
        work.execute(new Runnable() {
            public void run() {
                try {
                    final Tracks.Found found = Tracks.scan(source(s));
                    if (found.audio.size() < 2) {
                        say(found.audio.isEmpty() ? "Audio tracks could not be read. Only MKV and MP4 files are supported."
                                : "This file has only one audio track.");
                        return;
                    }
                    app.runOnUiThread(new Runnable() {
                        public void run() {
                            if (app.isFinishing()) return;
                            String[] names = new String[found.audio.size()];
                            for (int i = 0; i < names.length; i++) names[i] = found.audio.get(i).label(i + 1);
                            new AlertDialog.Builder(app).setTitle("Audio language")
                                .setSingleChoiceItems(names, s.audio, new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int i) {
                                        d.dismiss();
                                        s.audio = i;
                                        s.patches = found.only(i);
                                        reload(s, s.address, s.subtitle);
                                    }
                                }).show();
                        }
                    });
                } catch (Exception e) { say("Audio: " + e.getMessage()); }
            }
        });
    }

    /** Sends the session again after its quality or subtitles changed, from the same place. */
    private void reload(final Session s, final String address, final byte[] subtitle) {
        say("Restarting the video where it was");
        work.execute(new Runnable() {
            public void run() {
                String before = s.address;
                byte[] old = s.subtitle;
                try {
                    int at = 0;
                    try { at = Dlna.position(tv.host())[0]; } catch (Exception ignored) {}
                    // Another file has its tracks in other places.
                    if (!address.equals(before)) { s.patches = null; s.audio = -1; }
                    s.address = address;
                    s.subtitle = subtitle;
                    send(s, at);
                } catch (Exception e) {
                    s.address = before;
                    s.subtitle = old;
                    say("Could not change it: " + e.getMessage());
                }
            }
        });
    }

    private void command(final Action action) {
        work.execute(new Runnable() {
            public void run() {
                try { action.run(); }
                catch (Exception e) { say(e.getMessage()); }
            }
        });
    }

    /** Opens the player from outside this tab, if something was cast. */
    void showPlayer() {
        if (session != null) player();
    }

    /** The player screen: seek bar, playback buttons, subtitles and quality. */
    private void player() {
        if (app.isFinishing() || session == null || (controls != null && controls.isShowing())) {
            if (controls != null && controls.isShowing()) heading.setText(session.title);
            return;
        }
        LinearLayout form = app.column();
        form.setPadding(app.dp(16), app.dp(8), app.dp(16), app.dp(8));
        heading = new TextView(app);
        heading.setText(session.title);
        heading.setMaxLines(2);
        form.addView(heading);
        final SeekBar bar = new SeekBar(app);
        form.addView(bar, new LinearLayout.LayoutParams(-1, app.dp(48)));
        final TextView time = new TextView(app);
        time.setGravity(Gravity.CENTER);
        form.addView(time);
        LinearLayout r = row(form);
        final boolean[] dragging = {false};
        final boolean[] paused = {false};
        button(r, "-10 s", new View.OnClickListener() { public void onClick(View v) { jump(bar, -10); } });
        final Button toggle = button(r, "Pause", null);
        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                final boolean resume = paused[0];
                command(new Action() {
                    public void run() throws Exception { if (resume) Dlna.resume(tv.host()); else Dlna.pause(tv.host()); }
                });
            }
        });
        button(r, "+30 s", new View.OnClickListener() { public void onClick(View v) { jump(bar, 30); } });
        r = row(form);
        button(r, "Subtitles", new View.OnClickListener() { public void onClick(View v) { subtitles(); } });
        button(r, "Quality", new View.OnClickListener() { public void onClick(View v) { quality(); } });
        button(r, "Stop", new View.OnClickListener() { public void onClick(View v) { stop(); controls.dismiss(); } });
        r = row(form);
        button(r, "Audio language", new View.OnClickListener() { public void onClick(View v) { audio(); } });

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int at, boolean user) {
                if (user) time.setText(Subtitles.clock(at) + " / " + Subtitles.clock(b.getMax()));
            }
            public void onStartTrackingTouch(SeekBar b) { dragging[0] = true; }
            public void onStopTrackingTouch(SeekBar b) {
                dragging[0] = false;
                final int at = b.getProgress();
                command(new Action() { public void run() throws Exception { Dlna.seek(tv.host(), at); } });
            }
        });
        controls = new AlertDialog.Builder(app).setTitle("Playing on TV").setView(form).setNegativeButton("Close", null).create();
        final AlertDialog shown = controls;
        final Handler ui = new Handler();
        // Asks the TV where it is, once a second, while this screen is open.
        final Runnable tick = new Runnable() {
            public void run() {
                final Runnable again = this;
                if (!shown.isShowing()) return;
                work.execute(new Runnable() {
                    public void run() {
                        int[] p = null;
                        String state = "";
                        try { p = Dlna.position(tv.host()); state = Dlna.state(tv.host()); } catch (Exception ignored) {}
                        final int[] at = p;
                        final String now = state;
                        app.runOnUiThread(new Runnable() {
                            public void run() {
                                paused[0] = now.startsWith("PAUSED");
                                toggle.setText(paused[0] ? "Play" : "Pause");
                                if (at != null && at[1] > 0 && !dragging[0]) {
                                    bar.setMax(at[1]);
                                    bar.setProgress(at[0]);
                                    time.setText(Subtitles.clock(at[0]) + " / " + Subtitles.clock(at[1]));
                                }
                                ui.postDelayed(again, 1000);
                            }
                        });
                    }
                });
            }
        };
        controls.show();
        ui.post(tick);
    }

    private void jump(SeekBar bar, int by) {
        final int to = Math.max(0, Math.min(bar.getMax(), bar.getProgress() + by));
        bar.setProgress(to);
        command(new Action() { public void run() throws Exception { Dlna.seek(tv.host(), to); } });
    }

    private void quality() {
        final Session s = session;
        if (s.qualities.isEmpty()) {
            say("This link has only one quality. For YouTube, use the TV's own settings.");
            return;
        }
        String[] names = new String[s.qualities.size()];
        for (int i = 0; i < names.length; i++) names[i] = s.qualities.get(i)[0];
        new AlertDialog.Builder(app).setTitle("Quality").setItems(names, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface d, int i) { reload(s, s.qualities.get(i)[1], s.subtitle); }
        }).show();
    }

    private void subtitles() {
        final Session s = session;
        final List<String> names = new ArrayList<String>();
        for (String c : s.captions) names.add("From the page: " + PageVideo.title(c));
        names.add("Choose a file on this phone");
        names.add("Paste a subtitle link");
        names.add("Off");
        new AlertDialog.Builder(app).setTitle("Subtitles (SRT or VTT)")
            .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int i) {
                    if (i < s.captions.size()) subtitleLink(s, s.captions.get(i));
                    else if (i == s.captions.size()) {
                        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        pick.addCategory(Intent.CATEGORY_OPENABLE);
                        pick.setType("*/*");
                        try { app.startActivityForResult(pick, PICK_SUBTITLE); }
                        catch (ActivityNotFoundException e) { say("This phone has no file picker."); }
                    } else if (i == s.captions.size() + 1) {
                        final EditText box = new EditText(app);
                        box.setHint("https://...srt");
                        new AlertDialog.Builder(app).setTitle("Subtitle link").setView(box)
                            .setPositiveButton("Use", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int w) { subtitleLink(s, box.getText().toString().trim()); }
                            })
                            .setNegativeButton("Cancel", null).show();
                    } else reload(s, s.address, null);
                }
            }).show();
    }

    private void subtitleLink(final Session s, final String url) {
        work.execute(new Runnable() {
            public void run() {
                try { useSubtitle(s, PageVideo.download(url, s.headers, 2000000)); }
                catch (Exception e) { say("Subtitles: " + e.getMessage()); }
            }
        });
    }

    private void useSubtitle(Session s, byte[] file) throws Exception {
        if (CastServer.extension(s.address).equals("m3u8")) { say("Subtitles cannot be added to a stream."); return; }
        reload(s, s.address, Subtitles.toSrt(file));
    }

    void subtitlePicked(final Uri uri) {
        final Session s = session;
        if (s == null) { say("Play the video again, then add subtitles."); return; }
        work.execute(new Runnable() {
            public void run() {
                try {
                    InputStream in = app.getContentResolver().openInputStream(uri);
                    try { useSubtitle(s, PageVideo.read(in, 2000000)); }
                    finally { in.close(); }
                } catch (Exception e) { say("Subtitles: " + e.getMessage()); }
            }
        });
    }

    void website(String url) {
        Intent i = new Intent(app, BrowserActivity.class).putExtra("url", url);
        app.startActivityForResult(i, PICK_WEB);
    }

    /** A video chosen on the website screen. */
    void webPicked(Intent data) {
        if (tv.host().length() == 0) { say("Tap Set up TV first."); return; }
        final String url = data.getStringExtra("url");
        final Map<String, String> headers = new HashMap<String, String>();
        String[][] sent = {{"Referer", "referer"}, {"User-Agent", "agent"}, {"Cookie", "cookie"}};
        for (String[] h : sent)
            if (data.getStringExtra(h[1]) != null) headers.put(h[0], data.getStringExtra(h[1]));
        headers.put("Cookie-Host", Uri.parse(url).getHost());
        link = null;
        Map<String, String> info = new HashMap<String, String>();
        if (data.getStringExtra("title") != null) info.put("title", data.getStringExtra("title"));
        about = info;
        final List<String> videos = data.getStringArrayListExtra("videos");
        final List<String> captions = data.getStringArrayListExtra("captions");
        say("Getting the video");
        work.execute(new Runnable() {
            public void run() { ask(url, videos, headers, captions); }
        });
    }

    private void stop() {
        command(new Action() {
            public void run() throws Exception {
                try { Dlna.stop(tv.host()); say("Stopped."); }
                finally { release(); }
            }
        });
    }

    private void release() {
        if (!downloading) app.startService(new Intent(app, CastService.class).setAction("stop"));
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(app);
        parent.addView(r, new LinearLayout.LayoutParams(-1, app.dp(56)));
        return r;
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
