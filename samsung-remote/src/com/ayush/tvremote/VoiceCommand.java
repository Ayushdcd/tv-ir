package com.ayush.tvremote;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns an English or Malayalam phrase into {action, argument}. */
class VoiceCommand {
    static String[] parse(String said) {
        String s = said.toLowerCase(Locale.ROOT).replaceAll("[.,!?]", " ").replaceAll("\\s+", " ").trim();
        s = s.replaceAll("\\bjio ?hot ?star\\b|\\bhot star\\b|\\bgeo hotstar\\b", "hotstar").replaceAll("\\byou tube\\b", "youtube")
                .replaceAll("^(please |hey |ok |okay )+", "").replaceAll(" please$", "");
        if (s.matches(".*[\u0D00-\u0D7F].*")) return malayalam(s);
        if (s.matches("louder|turn (the )?(volume|sound) up|turn up( the)? (volume|sound)|(increase|raise)( the)? sound")) return cmd("volup", "1");
        if (s.matches("quieter|turn (the )?(volume|sound) down|turn down( the)? (volume|sound)|(decrease|reduce|lower)( the)? sound")) return cmd("voldown", "1");
        if (s.matches("(close|quit|exit|kill)( the| this)?( current)?( app| application)")) return cmd("close", "");
        Matcher c = Pattern.compile("(?:close|quit|exit|kill)(?: the)? (.+?)(?: app| application)?").matcher(s);
        if (c.matches()) return cmd("close", c.group(1).equals("this") || c.group(1).equals("it") ? "" : c.group(1));
        if (s.matches("(turn|switch|power) off( the)?( tv| television)?|(turn|switch) (the )?(tv|television) off|(tv|power) off")) return cmd("off", "");
        if (s.matches("(turn|switch|power) on( the)?( tv| television)?|(turn|switch) (the )?(tv|television) on|(tv|power) on")) return cmd("on", "");
        Matcher m = Pattern.compile("(?:(?:turn|increase|raise|decrease|reduce|lower) (?:the )?)?volume ?(up|down)?(?: by)? ?(\\w+)?(?: times| steps?)?").matcher(s);
        if (m.matches()) {
            boolean down = "down".equals(m.group(1)) || s.matches("(decrease|reduce|lower) .*");
            boolean up = "up".equals(m.group(1)) || s.matches("(increase|raise) .*");
            if (up || down) return cmd(down ? "voldown" : "volup", String.valueOf(number(m.group(2))));
        }
        Matcher n = Pattern.compile("(?:(?:go to|change to|switch to|open) )?channel(?: number)? (\\d{1,4})").matcher(s);
        if (n.matches()) return cmd("channel", n.group(1));
        n = Pattern.compile("(?:(?:go to|change to|switch to|open) )?hdmi ?([1-4])?").matcher(s);
        if (n.matches()) return cmd("hdmi", n.group(1) == null ? "1" : n.group(1));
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
        m = Pattern.compile("(?:open|start|launch)(?: the)? (.+?)(?: app| application)?").matcher(s);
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

    /** Common Malayalam commands. Anything else is taken as something to play on YouTube. */
    private static String[] malayalam(String s) {
        String t = s.replace("\u200c", "").replace("\u200d", "");
        String verb = "( ?(ചെയ്യുക|ചെയ്യൂ|ചെയ്യ്|ചെയ്തോ|ആക്കുക|ആക്കൂ|ആക്ക്))?";
        String tv = "(ടിവി|ടി വി|tv)";
        if (t.matches(tv + " (ഓഫ്|ഓഫാ)" + verb)) return cmd("off", "");
        if (t.matches(tv + " (ഓൺ|ഓണാ)" + verb)) return cmd("on", "");
        String sound = "(ശബ്ദം|ശബ്ദം ഒന്ന്|സൗണ്ട്|വോളിയം|volume)";
        Matcher m = Pattern.compile(sound + " (?:(\\S+) )?(കൂട്ടുക|കൂട്ടൂ|കൂട്ട്|കൂട്ടു|കുറയ്ക്കുക|കുറയ്ക്കൂ|കുറയ്ക്ക്|കുറക്കുക|കുറക്ക്|കുറയ്ക്കു)").matcher(t);
        if (m.matches()) return cmd(m.group(3).startsWith("കൂ") ? "volup" : "voldown", String.valueOf(number(m.group(2))));
        Matcher n = Pattern.compile("ചാനൽ (\\d{1,4})" + verb).matcher(t);
        if (n.matches()) return cmd("channel", n.group(1));
        if (t.matches("(മ്യൂട്ട്|അൺമ്യൂട്ട്)" + verb) || t.matches(sound + " ഓഫ്" + verb)) return cmd("mute", "");
        if (t.matches("(പോസ്|നിർത്തുക|നിർത്തൂ|നിർത്ത്)" + verb)) return cmd("pause", "");
        if (t.matches("പ്ലേ" + verb)) return cmd("resume", "");
        if (t.matches("ഹോം" + verb)) return cmd("home", "");
        if (t.matches("(ബാക്ക്|തിരികെ പോകുക|തിരികെ|പിന്നോട്ട്)" + verb)) return cmd("back", "");
        if (t.matches("(ഈ )?(ആപ്പ് )?(അടയ്ക്കുക|അടയ്ക്ക്|അടക്കുക|അടക്ക്|ക്ലോസ്)" + verb)) return cmd("close", "");
        m = Pattern.compile("(.+?) (?:ആപ്പ് )?(തുറക്കുക|തുറക്കൂ|തുറക്ക്|തുറക്കു|ഓപ്പൺ|അടയ്ക്കുക|അടയ്ക്ക്|അടക്കുക|അടക്ക്|ക്ലോസ്)" + verb).matcher(t);
        if (m.matches()) {
            String app = appName(m.group(1));
            boolean open = m.group(2).startsWith("തുറ") || m.group(2).equals("ഓപ്പൺ");
            return cmd(open ? "open" : "close", app.equals("ആപ്പ്") || app.equals("ഈ") ? "" : app);
        }
        return cmd("play", s);
    }

    private static String appName(String said) {
        String a = said.replace(" ", "");
        if (a.matches("യൂട്യൂബ്|യുട്യൂബ്|youtube")) return "youtube";
        if (a.matches("(ജിയോ)?ഹോട്ട്സ്റ്റാർ|hotstar")) return "hotstar";
        if (a.matches("നെറ്റ്ഫ്ലിക്സ്|netflix")) return "netflix";
        if (a.matches("(ആമസോൺ)?പ്രൈം(വീഡിയോ)?")) return "prime video";
        if (a.matches("ബ്രൗസർ")) return "browser";
        return said;
    }

    private static String[] cmd(String a, String b) { return new String[]{a, b}; }

    private static int number(String w) {
        if (w == null) return 1;
        String[] ml = {"ഒന്ന്", "രണ്ട്", "മൂന്ന്", "നാല്", "അഞ്ച്", "ആറ്", "ഏഴ്", "എട്ട്", "ഒമ്പത്", "പത്ത്"};
        for (int i = 0; i < ml.length; i++) if (ml[i].equals(w)) return i + 1;
        String[] words = {"one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"};
        for (int i = 0; i < words.length; i++) if (words[i].equals(w)) return i + 1;
        try { return Math.max(1, Math.min(25, Integer.parseInt(w))); } catch (NumberFormatException e) { return 1; }
    }
}
