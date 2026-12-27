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
    private String upNext = "", upNextFor = "";
    private volatile long heard = System.currentTimeMillis();
    private final AdSkipper skipper = new AdSkipper();
    private final java.util.List<AdSkipper.Command> pending = new java.util.ArrayList<AdSkipper.Command>();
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
        r.send("getVolume", "");
        Thread actor = new Thread() { public void run() { r.act(); } };
        actor.setDaemon(true);
        actor.start();
        shared = r;
        return r;
    }

    boolean closed() { return closed; }

    /** Takes in messages from the TV such as [5,["onStateChange",{"currentTime":"12.5",...}]]. */
    synchronized void feed(String messages, long now) {
        Matcher m = Pattern.compile("\\[\\s*(\\d+)\\s*,\\s*\\[\\s*\"(\\w+)\"\\s*(?:,\\s*\\{((?:[^{}\"]++|\"(?:[^\"\\\\]++|\\\\.)*+\")*+)\\})?").matcher(messages);
        while (m.find()) {
            acked = m.group(1);
            if (now > 0) heard = now;
            String name = m.group(2), body = m.group(3) == null ? "" : m.group(3);
            if (name.equals("loungeScreenDisconnected")) closed = true;
            // The first messages describe the past: learn from them, but do nothing about them.
            if (now > 0 || !name.contains("Ad")) {
                java.util.List<AdSkipper.Command> wanted = skipper.event(name, body, now);
                if (now > 0) pending.addAll(wanted);
            }
            // The video the TV's YouTube will play next by itself.
            if (name.equals("autoplayUpNext")) {
                upNext = value(body, "videoId");
                upNextFor = videoId;
            }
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
        // The TV's side writes something at least every half minute, so long silence means a dead connection.
        if (now - heard > 70000) {
            closed = true;
            throw new IOException("Lost the connection to YouTube on the TV.");
        }
        // Ask more often while there is nothing to show.
        if (now - asked > (state(now).active ? 15000 : 4000)) {
            asked = now;
            try { send("getNowPlaying", ""); }
            catch (IOException e) {
                closed = true;
                throw e;
            }
        }
        return state(now);
    }

    /** Carries out what the skipper decides, and looks up each new video's segments. */
    private void act() {
        while (!closed) {
            java.util.List<AdSkipper.Command> todo = new java.util.ArrayList<AdSkipper.Command>();
            synchronized (this) {
                todo.addAll(pending);
                pending.clear();
            }
            todo.addAll(skipper.tick(System.currentTimeMillis()));
            for (AdSkipper.Command c : todo)
                try { send(c.name, c.arguments); } catch (IOException ignored) {}
            final String id = skipper.wanted();
            if (id.length() > 0) new Thread() {
                public void run() {
                    try { skipper.segments(id, SponsorBlock.segments(id)); } catch (Exception ignored) {}
                }
            }.start();
            try { Thread.sleep(200); } catch (InterruptedException stop) { return; }
        }
    }

    /** Only a suggestion made for the video now playing; an older one would be wrong. */
    synchronized String upNext() { return upNextFor.equals(videoId) ? upNext : ""; }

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
