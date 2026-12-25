package com.ayush.tvremote;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

class YouTubeData {
    static String thumbnail(String videoId) { return "https://i.ytimg.com/vi/" + videoId + "/mqdefault.jpg"; }

    /** A video's title, which YouTube gives without an API key. */
    static String title(String videoId) throws IOException {
        String json = new String(PageVideo.download("https://www.youtube.com/oembed?format=json&url="
                + URLEncoder.encode("https://www.youtube.com/watch?v=" + videoId, "UTF-8"), null, 100000), "UTF-8");
        Matcher m = Pattern.compile("\"title\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        return m.find() ? unescape(m.group(1)) : "";
    }

    /** "PT1H2M3S" as "1:02:03". */
    static String length(String iso) {
        Matcher m = Pattern.compile("P(?:(\\d+)D)?T?(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matcher(iso);
        if (!m.matches()) return "";
        int[] n = new int[4];
        for (int i = 0; i < 4; i++) n[i] = m.group(i + 1) == null ? 0 : Integer.parseInt(m.group(i + 1));
        int seconds = n[0] * 86400 + n[1] * 3600 + n[2] * 60 + n[3];
        if (seconds == 0) return "";
        String s = Subtitles.clock(seconds);
        return seconds < 3600 ? s.substring(2).replaceAll("^0", "") : s;
    }

    static String views(long n) {
        if (n >= 1000000000L) return n / 100000000 / 10.0 + "B views";
        if (n >= 1000000) return n / 100000 / 10.0 + "M views";
        if (n >= 1000) return n / 100 / 10.0 + "K views";
        return n + " views";
    }

    static String unescape(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'u' && i + 4 < s.length()) {
                    out.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                    i += 4;
                } else out.append(n == 'n' || n == 't' ? ' ' : n);
            } else out.append(c);
        }
        return out.toString();
    }
}
