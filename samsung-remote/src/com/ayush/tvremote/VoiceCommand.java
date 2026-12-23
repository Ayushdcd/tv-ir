package com.ayush.tvremote;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns an English phrase into {action, argument}. */
class VoiceCommand {
    static String[] parse(String said) {
        String s = said.toLowerCase(Locale.ROOT).replaceAll("[.,!?]", " ").replaceAll("\\s+", " ").trim();
        s = s.replaceAll("\\bjio ?hot ?star\\b|\\bhot star\\b|\\bgeo hotstar\\b", "hotstar").replaceAll("\\byou tube\\b", "youtube")
                .replaceAll("^(please |hey |ok |okay )+", "").replaceAll(" please$", "");
        if (s.matches("(turn|switch|power) off( the)?( tv| television)?|(turn|switch) (the )?(tv|television) off|(tv|power) off")) return cmd("off", "");
        if (s.matches("(turn|switch|power) on( the)?( tv| television)?|(turn|switch) (the )?(tv|television) on|(tv|power) on")) return cmd("on", "");
        Matcher m = Pattern.compile("(?:(?:turn|increase|raise|decrease|reduce|lower) (?:the )?)?volume ?(up|down)?(?: by)? ?(\\w+)?(?: times| steps?)?").matcher(s);
        if (m.matches()) {
            boolean down = "down".equals(m.group(1)) || s.matches("(decrease|reduce|lower) .*");
            boolean up = "up".equals(m.group(1)) || s.matches("(increase|raise) .*");
            if (up || down) return cmd(down ? "voldown" : "volup", String.valueOf(number(m.group(2))));
        }
        if (s.matches("(un ?)?mute( the)?( tv| sound| volume)?")) return cmd("mute", "");
        if (s.matches("sleep( timer)?|set (the )?sleep timer")) return cmd("sleep", "");
        if (s.matches("(change |open )?(the )?(source|input)")) return cmd("source", "");
        if (s.matches("play|resume")) return cmd("resume", "");
        if (s.matches("pause|stop|forward|fast forward|rewind|home|back|exit")) return cmd(s.replace("fast ", ""), "");
        if (s.matches("go (home|back)")) return cmd(s.substring(3), "");
        // Keep dots for web addresses and typed text.
        String raw = said.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim().replaceAll("[.!?]+$", "");
        m = Pattern.compile("type (.+)").matcher(raw);
        if (m.matches()) return cmd("type", m.group(1));
        m = Pattern.compile("(?:go to|open) ([a-z0-9-]+(?:\\.[a-z0-9-]+)+(?:/\\S*)?)").matcher(raw);
        if (m.matches()) return cmd("url", m.group(1));
        if (s.matches("(open|start|launch)( the)?( tv| web)? (browser|internet)")) return cmd("browser", "");
        if (s.matches("(search|find) .+ (in|on)( the)? (browser|google|internet)"))
            return cmd("search_browser", s.replaceAll("^(search|find)( for)? ", "").replaceAll(" (in|on)( the)? (browser|google|internet)$", ""));
        m = Pattern.compile("(?:google|(?:search|find)(?: in| on)? (?:google|browser)(?: for)?) (.+)").matcher(s);
        if (m.matches()) return cmd("search_browser", m.group(1));
        m = Pattern.compile("(?:open|start|launch)(?: the)? (youtube|hotstar)(?: app)?").matcher(s);
        if (m.matches()) return cmd("open", m.group(1));
        m = Pattern.compile("(?:search|find)(?: for)? (.+?) (?:in|on) (youtube|hotstar)").matcher(s);
        if (m.matches()) return cmd("search_" + m.group(2), m.group(1));
        m = Pattern.compile("(?:search|find)(?: in| on)? (youtube|hotstar)(?: for)? (.+)").matcher(s);
        if (m.matches()) return cmd("search_" + m.group(1), m.group(2));
        m = Pattern.compile("play (.+?)(?: (?:in|on) youtube)?").matcher(s);
        if (m.matches()) return cmd("play", m.group(1));
        m = Pattern.compile("(?:search|find)(?: for)? (.+)").matcher(s);
        if (m.matches()) return cmd("search_youtube", m.group(1));
        return cmd("search_youtube", s);
    }

    private static String[] cmd(String a, String b) { return new String[]{a, b}; }

    private static int number(String w) {
        if (w == null) return 1;
        String[] words = {"one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"};
        for (int i = 0; i < words.length; i++) if (words[i].equals(w)) return i + 1;
        try { return Math.max(1, Math.min(20, Integer.parseInt(w))); } catch (NumberFormatException e) { return 1; }
    }
}
