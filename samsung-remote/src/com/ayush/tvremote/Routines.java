package com.ayush.tvremote;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** User routines, one per line: "name = command, wait 3, command". */
class Routines {
    static final String EXAMPLE = "movie night = turn on, wait 3, hdmi 1, volume down 25, volume up 10";

    private static String plain(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[.!?]", "").replaceAll("\\s+", " ").trim();
    }

    /** The steps of the routine that was spoken, or null. */
    static List<String> find(String saved, String said) {
        String wanted = plain(said).replaceAll("^(run|start|do) ", "");
        for (String line : saved.split("\n")) {
            int eq = line.indexOf('=');
            if (eq < 0 || !plain(line.substring(0, eq)).equals(wanted)) continue;
            List<String> steps = new ArrayList<String>();
            for (String step : line.substring(eq + 1).split(",")) if (step.trim().length() > 0) steps.add(step.trim());
            return steps;
        }
        return null;
    }

    /** Seconds of a "wait N" step, or -1 for any other step. */
    static int waitSeconds(String step) {
        String s = plain(step);
        return s.matches("wait \\d{1,3}( seconds?)?") ? Math.min(60, Integer.parseInt(s.split(" ")[1])) : -1;
    }
}
