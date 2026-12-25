package com.ayush.tvremote;

import java.io.*;
import java.net.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plays a video on the TV's YouTube app the way a phone's Cast button does, so nothing depends on what
 * the TV screen shows. Uses DIAL to find the screen and YouTube's unofficial Lounge API to send the video.
 */
class YouTubeCast {
    static String LOUNGE = "https://www.youtube.com/api/lounge/";
    static int DIAL_PORT = 8080;
    static int WAIT_MS = 1500;

    static void play(String tvIp, String videoId, Runnable openYouTube) throws Exception {
        String[] bound = bind(screenId(tvIp, openYouTube));
        String body = "count=1&req0__sc=setPlaylist&req0_videoId=" + enc(videoId)
                + "&req0_currentTime=0&req0_currentIndex=-1&req0_audioOnly=false&req0_listId=";
        post(LOUNGE + "bc/bind?SID=" + enc(bound[1]) + "&gsessionid=" + enc(bound[2]) + "&RID=1&VER=8&CVER=1", body, bound[0]);
    }

    /** Joins the screen as a remote control. Returns {token, session ID, server session ID, first reply}. */
    static String[] bind(String screen) throws IOException {
        String token = match(post(LOUNGE + "pairing/get_lounge_token_batch", "screen_ids=" + enc(screen), null),
                "\"loungeToken\"\\s*:\\s*\"([^\"]+)\"");
        String bind = "device=REMOTE_CONTROL&id=aaaaaaaaaaaaaaaaaaaaaaaaaa&name=" + enc("Sam TV Remote")
                + "&mdx-version=3&pairing_type=cast&app=android-phone-13.14.55";
        String reply = post(LOUNGE + "bc/bind?RID=0&VER=8&CVER=1", bind, token);
        return new String[]{token, match(reply, "\"c\",\\s*\"([^\"]+)\""), match(reply, "\"S\",\\s*\"([^\"]+)\""), reply};
    }

    /** The screen ID if YouTube is already open on the TV, else null. */
    static String runningScreenId(String tvIp) throws IOException {
        SamsungWifi.checkLocal(tvIp);
        String xml = read(open("http://" + tvIp + ":" + DIAL_PORT + "/ws/apps/YouTube"));
        Matcher m = Pattern.compile("<screenId>([^<]+)</screenId>").matcher(xml);
        return xml.contains("<state>running</state>") && m.find() ? m.group(1) : null;
    }

    /** YouTube's screen ID. Starts the app only if it is not already running. */
    static String screenId(String tvIp, Runnable openYouTube) throws Exception {
        SamsungWifi.checkLocal(tvIp);
        String app = "http://" + tvIp + ":" + DIAL_PORT + "/ws/apps/YouTube";
        boolean opened = false;
        for (int i = 0; i < 16; i++) {
            String xml = "";
            try {
                HttpURLConnection c = open(app);
                xml = read(c);
            } catch (IOException ignored) {}
            Matcher m = Pattern.compile("<screenId>([^<]+)</screenId>").matcher(xml);
            if (xml.contains("<state>running</state>") && m.find()) return m.group(1);
            if (!opened && !xml.contains("<state>running</state>")) {
                opened = true;
                try { post(app, "", null); }
                catch (IOException e) { openYouTube.run(); }
            }
            Thread.sleep(WAIT_MS);
        }
        throw new IOException("This TV did not share YouTube's screen ID.");
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(8000);
        c.setRequestProperty("Origin", "https://www.youtube.com");
        return c;
    }

    static String post(String url, String body, String token) throws IOException {
        HttpURLConnection c = open(url);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        if (token != null) c.setRequestProperty("X-YouTube-LoungeId-Token", token);
        c.getOutputStream().write(body.getBytes("UTF-8"));
        return read(c);
    }

    private static String read(HttpURLConnection c) throws IOException {
        try {
            if (c.getResponseCode() / 100 != 2) throw new IOException("Request failed (" + c.getResponseCode() + ")");
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder s = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null && s.length() < 500000) s.append(l);
            return s.toString();
        } finally { c.disconnect(); }
    }

    private static String match(String text, String regex) throws IOException {
        Matcher m = Pattern.compile(regex).matcher(text);
        if (!m.find()) throw new IOException("YouTube's reply was not as expected.");
        return m.group(1);
    }

    static String enc(String s) throws UnsupportedEncodingException { return URLEncoder.encode(s, "UTF-8"); }
}
