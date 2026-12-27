package com.ayush.tvremote;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides, from what the TV's YouTube app reports, when to mute or skip an ad and when to jump over a
 * sponsor segment. It only decides; YouTubeRemote sends the commands. The behaviour follows the
 * iSponsorBlockTV project.
 */
class AdSkipper {
    static volatile boolean skipAds = true, muteAds = true;
    /** SponsorBlock category names, comma separated. */
    static volatile String categories = "sponsor";

    static boolean enabled() { return skipAds || muteAds || categories.length() > 0; }

    static class Command {
        final String name, arguments;
        Command(String name, String arguments) { this.name = name; this.arguments = arguments; }
        public String toString() { return name + arguments; }
    }

    private String videoId = "", segmentsFor = "";
    private List<double[]> segments = new ArrayList<double[]>();
    private double position, speed = 1;
    private long updated, mutedAt, volumeAt, skippedAdAt, skippedAt;
    private double[] skipped;
    private boolean playing, ad, muted, mutedByViewer;
    private int volume = -1, burst = -1, restore = 100;

    synchronized List<Command> event(String name, String body, long now) {
        List<Command> out = new ArrayList<Command>();
        if (name.equals("onVolumeChanged")) {
            int v = (int) number(value(body, "volume"));
            if (muted) return out;
            mutedByViewer = value(body, "muted").equals("true");
            // Before an ad the TV may fade to silence in quick steps; remember where the fade began.
            burst = now - volumeAt < 1500 ? Math.max(burst, Math.max(volume, v)) : v;
            volume = v;
            volumeAt = now;
        } else if (name.equals("onPlaybackSpeedChanged")) {
            double s = number(value(body, "playbackSpeed"));
            if (s > 0) { position = position(now); updated = now; speed = s; }
        } else if (name.equals("nowPlaying") || name.equals("onStateChange")) {
            String id = value(body, "videoId"), state = value(body, "state"), at = value(body, "currentTime");
            if (id.length() > 0 && !id.equals(videoId)) {
                videoId = id;
                position = 0;
                updated = 0;
                playing = false;
            } else if (name.equals("nowPlaying") && id.length() == 0) {
                videoId = "";
                playing = false;
            }
            if (state.equals("1")) endAd(out);
            if (state.length() > 0) playing = state.equals("1");
            // During an ad the time is the ad's, not the video's.
            if (!ad && at.length() > 0) { position = number(at); updated = now; }
        } else if (name.equals("onAdStateChange")) {
            String state = value(body, "adState"), at = value(body, "currentTime");
            if (state.equals("1082") || state.equals("-1") || state.equals("0") && !at.equals("0")) endAd(out);
            else ad(value(body, "isSkipEnabled").equals("true"), now, out);
        } else if (name.equals("adPlaying")) {
            ad(value(body, "isSkipEnabled").equals("true"), now, out);
        }
        return out;
    }

    private void ad(boolean skippable, long now, List<Command> out) {
        if (!ad) position = position(now);
        ad = true;
        if (skippable && skipAds) {
            if (now - skippedAdAt > 1000) { out.add(new Command("skipAd", "")); skippedAdAt = now; }
            unmute(out);
        } else if (muteAds && !muted && !mutedByViewer) {
            int level = now - volumeAt < 3000 ? burst : volume;
            restore = level > 0 ? level : 100;
            muted = true;
            mutedAt = now;
            out.add(volume(restore, true));
        }
    }

    private void endAd(List<Command> out) {
        if (ad) updated = 0;
        ad = false;
        unmute(out);
    }

    private void unmute(List<Command> out) {
        if (!muted) return;
        muted = false;
        out.add(volume(restore, false));
    }

    private static Command volume(int level, boolean off) {
        return new Command("setVolume", "&req0_volume=" + level + "&req0_muted=" + off);
    }

    /** The video whose segments are still to be looked up, or an empty string. */
    synchronized String wanted() {
        if (categories.length() == 0 || videoId.length() == 0 || videoId.equals(segmentsFor)) return "";
        segmentsFor = videoId;
        segments = new ArrayList<double[]>();
        return videoId;
    }

    synchronized void segments(String id, List<double[]> found) {
        if (id.equals(segmentsFor)) segments = found;
    }

    /** Called several times a second. */
    synchronized List<Command> tick(long now) {
        List<Command> out = new ArrayList<Command>();
        // Never leave the TV silent if the end of an ad was missed, or muting was switched off.
        if (muted && (!muteAds || now - mutedAt > 180000)) { ad = false; unmute(out); }
        if (ad || !playing || updated == 0 || categories.length() == 0 || !videoId.equals(segmentsFor)) return out;
        double at = position(now);
        for (double[] s : segments) {
            if (at < s[0] || at >= s[1] - 1 || s == skipped && now - skippedAt < 5000) continue;
            skipped = s;
            skippedAt = now;
            position = s[1];
            updated = now;
            out.add(new Command("seekTo", "&req0_newTime=" + s[1]));
            break;
        }
        return out;
    }

    private double position(long now) {
        return position + (playing && !ad && updated > 0 ? (now - updated) / 1000.0 * speed : 0);
    }

    private static String value(String body, String key) {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(body);
        return m.find() ? m.group(1) : "";
    }

    private static double number(String s) {
        try { return Double.parseDouble(s); }
        catch (NumberFormatException e) { return 0; }
    }
}
