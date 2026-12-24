package com.ayush.tvremote;

import java.io.UnsupportedEncodingException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns a subtitle file into what Samsung TVs read best: SRT text in UTF-8 with a byte-order mark. */
class Subtitles {
    static byte[] toSrt(byte[] file) throws UnsupportedEncodingException {
        String text;
        if (file.length > 1 && ((file[0] == -1 && file[1] == -2) || (file[0] == -2 && file[1] == -1))) {
            text = new String(file, "UTF-16");
        } else {
            try { text = Charset.forName("UTF-8").newDecoder().decode(ByteBuffer.wrap(file)).toString(); }
            catch (CharacterCodingException e) { text = new String(file, "windows-1252"); }
        }
        text = text.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
        if (text.startsWith("WEBVTT")) text = fromVtt(text);
        if (!text.contains("-->")) throw new UnsupportedEncodingException("That is not an SRT or VTT subtitle file.");
        return ("\uFEFF" + text.replace("\n", "\r\n")).getBytes("UTF-8");
    }

    private static String fromVtt(String vtt) {
        StringBuilder out = new StringBuilder();
        int number = 1;
        for (String block : vtt.split("\n{2,}")) {
            String[] lines = block.split("\n");
            for (int i = 0; i < lines.length; i++) {
                if (!lines[i].contains("-->")) continue;
                String[] times = lines[i].split("-->");
                out.append(number++).append('\n').append(time(times[0])).append(" --> ").append(time(times[1])).append('\n');
                for (int j = i + 1; j < lines.length; j++) out.append(lines[j].replaceAll("<[^>]*>", "")).append('\n');
                out.append('\n');
                break;
            }
        }
        return out.toString();
    }

    /** "01:02.500 align:start" becomes "00:01:02,500". */
    private static String time(String t) {
        String s = t.trim().split("\\s+")[0].replace('.', ',');
        return s.indexOf(':') == s.lastIndexOf(':') ? "00:" + s : s;
    }

    // Times as the TV's player writes them.
    static String clock(int s) {
        return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    static int seconds(String clock) {
        Matcher m = Pattern.compile("(\\d+):(\\d\\d):(\\d\\d)(\\..*)?").matcher(clock);
        return m.matches() ? Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3)) : 0;
    }
}
