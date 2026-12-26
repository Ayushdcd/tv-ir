package com.ayush.tvremote;

import java.io.*;
import java.net.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Follows and controls the TV's YouTube app the way a phone that is casting does: a connection that stays
 * open reports what is playing, however it was started. Uses YouTube's unofficial Lounge API.
 */
class YouTubeRemote implements Playback.Player {
    private static YouTubeRemote shared;
    private String screen, token, sid, session;
    private int rid = 1, ofs;
    private volatile boolean closed;
    private String videoId = "", title = "", titled = "", acked = "0";
    private int playerState;
    private String upNext = "";
    private double position, duration;
    private long updated, asked;

    /** Connects if YouTube is open on the TV; null if it is not. Never opens YouTube. */
    static synchronized YouTubeRemote open(String tvIp) throws Exception {
        String screen = YouTubeCast.runningScreenId(tvIp);
        if (screen == null) return null;
        // One connection is shared, so the TV is not joined again and again.
        if (shared != null && !shared.closed && screen.equals(shared.screen)) return shared;
        if (shared != null) shared.closed = true;
        final YouTubeRemote r = new YouTubeRemote();
        r.screen = screen;
        String[] bound = YouTubeCast.bind(screen);
        r.token = bound[0];
        r.sid = bound[1];
        r.session = bound[2];
        r.feed(bound[3], 0);
        Thread reader = new Thread() { public void run() { r.listen(); } };
        reader.setDaemon(true);
        reader.start();
        r.send("getNowPlaying", "");
        shared = r;
        return r;
    }

    boolean closed() { return closed; }

    /** Takes in messages from the TV such as [5,["onStateChange",{"currentTime":"12.5",...}]]. */
    synchronized void feed(String messages, long now) {
        Matcher m = Pattern.compile("\\[\\s*(\\d+)\\s*,\\s*\\[\\s*\"(\\w+)\"\\s*(?:,\\s*\\{([^{}]*)\\})?").matcher(messages);
        while (m.find()) {
            acked = m.group(1);
            String name = m.group(2), body = m.group(3) == null ? "" : m.group(3);
            if (name.equals("loungeScreenDisconnected")) closed = true;
            // The video the TV's YouTube will play next by itself.
            if (name.equals("autoplayUpNext")) upNext = value(body, "videoId");
            if (!name.equals("nowPlaying") && !name.equals("onStateChange")) continue;
            String id = value(body, "videoId");
            if (name.equals("nowPlaying")) {
                // An empty report means the video was closed.
                videoId = id;
                if (id.length() == 0) { playerState = 0; continue; }
            } else if (id.length() > 0) videoId = id;
            String state = value(body, "state"), at = value(body, "currentTime"), length = value(body, "duration");
            if (state.matches("-?\\d+")) playerState = Integer.parseInt(state);
            if (at.length() > 0) { position = number(at); updated = now; }
            if (number(length) > 0) duration = number(length);
        }
    }

    private static String value(String body, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(body);
        return m.find() ? m.group(1) : "";
    }

    private static double number(String s) {
        try { return Double.parseDouble(s); }
        catch (NumberFormatException e) { return 0; }
    }

    /** The latest report, with the seconds since then added while it is playing. */
    synchronized Playback.State state(long now) {
        Playback.State s = new Playback.State();
        s.playing = playerState == 1 || playerState == 3 || playerState == 1081;
        s.active = videoId.length() > 0 && (s.playing || playerState == 2);
        double at = position + (playerState == 1 && updated > 0 ? (now - updated) / 1000.0 : 0);
        s.position = (int) Math.max(0, duration > 0 ? Math.min(at, duration) : at);
        s.duration = (int) duration;
        s.videoId = videoId;
        s.title = videoId.equals(titled) && title.length() > 0 ? title : "YouTube";
        return s;
    }

    public Playback.State read() throws Exception {
        if (closed) throw new IOException("Lost the connection to YouTube on the TV.");
        long now = System.currentTimeMillis();
        String id;
        synchronized (this) { id = videoId.equals(titled) ? "" : videoId; }
        if (id.length() > 0) {
            String name = "";
            try { name = YouTubeData.title(id); } catch (Exception ignored) {}
            synchronized (this) { titled = id; title = name; }
        }
        if (now - asked > 15000) {
            asked = now;
            send("getNowPlaying", "");
        }
        return state(now);
    }

    synchronized String upNext() { return upNext; }

    void next() throws Exception { send("next", ""); }

    void previous() throws Exception { send("previous", ""); }

    public void play() throws Exception { send("play", ""); note(1); }
    public void pause() throws Exception { send("pause", ""); note(2); }
    public void stop() throws Exception { send("stopVideo", ""); note(0); }

    public void seek(int seconds) throws Exception {
        send("seekTo", "&req0_newTime=" + seconds);
        synchronized (this) { position = seconds; updated = System.currentTimeMillis(); }
    }

    /** Shows the effect of a button at once; the TV's report follows. */
    private synchronized void note(int state) {
        long now = System.currentTimeMillis();
        position = state(now).position;
        updated = now;
        playerState = state;
    }

    private synchronized void send(String command, String arguments) throws IOException {
        String body = "count=1&ofs=" + ofs++ + "&req0__sc=" + command + arguments;
        YouTubeCast.post(YouTubeCast.LOUNGE + "bc/bind?SID=" + YouTubeCast.enc(sid) + "&gsessionid=" + YouTubeCast.enc(session)
                + "&RID=" + rid++ + "&VER=8&CVER=1", body, token);
    }

    private void listen() {
        int failures = 0;
        while (!closed && failures < 3) {
            HttpURLConnection c = null;
            try {
                String after;
                synchronized (this) { after = acked; }
                c = (HttpURLConnection) new URL(YouTubeCast.LOUNGE + "bc/bind?device=REMOTE_CONTROL&VER=8&v=2&RID=rpc&CI=0&TYPE=xmlhttp"
                        + "&SID=" + YouTubeCast.enc(sid) + "&gsessionid=" + YouTubeCast.enc(session) + "&AID=" + after
                        + "&loungeIdToken=" + YouTubeCast.enc(token)).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(120000);
                if (c.getResponseCode() != 200) throw new IOException();
                // The reply arrives in parts, each preceded by its length on a line of its own.
                BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                String line;
                while (!closed && (line = in.readLine()) != null) {
                    if (!line.trim().matches("\\d{1,6}")) continue;
                    char[] part = new char[Integer.parseInt(line.trim())];
                    int got = 0, n;
                    while (got < part.length && (n = in.read(part, got, part.length - got)) >= 0) got += n;
                    feed(new String(part, 0, got), System.currentTimeMillis());
                    failures = 0;
                }
            } catch (SocketTimeoutException quiet) {
                // Nothing happened for a while; ask again.
            } catch (IOException e) {
                failures++;
                try { Thread.sleep(2000); } catch (InterruptedException stop) { break; }
            } finally { if (c != null) c.disconnect(); }
        }
        closed = true;
    }
}
